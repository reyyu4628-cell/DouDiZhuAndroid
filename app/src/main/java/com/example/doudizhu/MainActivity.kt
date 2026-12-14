package com.example.doudizhu

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.content.pm.ActivityInfo
import android.view.Gravity
import android.view.View
import android.widget.*
import kotlin.random.Random

data class Card(val rank:Int, val suit:String) {
    fun label():String = when(rank) { 15->"2"; 17->"小王"; 18->"大王"; 14->"A"; 13->"K"; 12->"Q"; 11->"J"; else->rank.toString() }
    fun display():String = if(rank>=17) label() else "${label()}$suit"
    val red:Boolean get() = suit=="♥" || suit=="♦" || rank==18
}
data class Move(val cards:List<Card>, val type:Int, val power:Int) {
    val title:String get() = when(type) {
        1->"单张";2->"对子";3->"三张";4->"三带一";5->"三带二";6->"顺子";7->"连对"
        8->"飞机（单翅膀）";9->"飞机（双翅膀）";10->"四带二";11->"四带两对";12->"炸弹";13->"王炸";else->"牌型"
    }
}

object Rules {
    fun classify(cards:List<Card>):Move? {
        if(cards.isEmpty()) return null
        val counts=cards.groupingBy{it.rank}.eachCount()
        val ranks=counts.keys.sorted(); val n=cards.size
        if(n==1) return Move(cards,1,ranks[0])
        if(n==2 && ranks==listOf(17,18)) return Move(cards,13,99)
        if(n==2 && counts.size==1) return Move(cards,2,ranks[0])
        if(n==3 && counts.size==1) return Move(cards,3,ranks[0])
        if(n==4 && counts.size==1) return Move(cards,12,ranks[0])
        val tripleRank=counts.entries.firstOrNull{it.value==3}?.key
        if(n==4 && tripleRank!=null && counts.size==2) return Move(cards,4,tripleRank)
        // 本项目的特殊规则：三带二的两张牌不要求成对，可以是任意两张。
        if(n==5 && tripleRank!=null && counts[tripleRank]==3) return Move(cards,5,tripleRank)
        if(n>=5 && counts.size==n && ranks.last()<=14 && consecutive(ranks)) return Move(cards,6,ranks.last())
        if(n>=6 && n%2==0 && counts.size==n/2 && counts.values.all{it==2} && ranks.last()<=14 && consecutive(ranks)) return Move(cards,7,ranks.last())

        // 飞机：连续三张为主体；翅膀可以是任意单牌，也可以是任意数量的散牌，不要求对子。
        for(coreCount in 2..6) {
            val wingCount=n-coreCount*3
            if(wingCount!=coreCount && wingCount!=coreCount*2) continue
            for(start in 3..(14-coreCount+1)) {
                val core=(start until start+coreCount).toSet()
                if(core.all{(counts[it] ?: 0)>=3}) {
                    val rest=cards.filter{it.rank !in core}
                    if(rest.size==wingCount) return Move(cards,if(wingCount==coreCount) 8 else 9,start+coreCount-1)
                }
            }
        }
        // 四带二：两张任意牌；四带两对：另外两组对子。
        val quad=counts.entries.firstOrNull{it.value==4}?.key
        if(quad!=null && n==6) return Move(cards,10,quad)
        if(quad!=null && n==8) {
            val rest=counts.filterKeys{it!=quad}
            if(rest.size==2 && rest.values.all{it==2}) return Move(cards,11,quad)
        }
        return null
    }
    private fun consecutive(r:List<Int>) = r.size>=2 && r.zipWithNext().all{it.second==it.first+1}
    fun beats(a:Move,b:Move?):Boolean {
        if(b==null) return true
        if(a.type==13) return b.type!=13
        if(b.type==13) return false
        if(a.type==12) return b.type!=12 || a.power>b.power
        if(b.type==12) return false
        return a.type==b.type && a.cards.size==b.cards.size && a.power>b.power
    }
    fun combinations(hand:List<Card>):List<Move> {
        val out=mutableListOf<Move>(); val n=hand.size
        if(n>20) return out
        for(mask in 1 until (1 shl n)) {
            val size=Integer.bitCount(mask)
            if(size>12) continue
            val cs=hand.indices.filter{mask and (1 shl it)!=0}.map{hand[it]}
            classify(cs)?.let{out.add(it)}
        }
        return out.distinctBy{it.cards.sortedWith(compareBy<Card>{c->c.rank}.thenBy{c->c.suit}).joinToString{c->"${c.rank}${c.suit}"}}
    }
}

class MainActivity:Activity() {
    private val hands=arrayOf(mutableListOf<Card>(),mutableListOf<Card>(),mutableListOf<Card>())
    private val names=arrayOf("你","AI甲","AI乙")
    private val bottom=mutableListOf<Card>()
    private var landlord=-1; private var turn=0; private var firstCaller=0; private var callStage=0; private var callResponses=0; private var called=false
    private var multiplier=1; private var baseScore=10; private var lastMove:Move?=null; private var lastPlayer=-1; private var passes=0
    private val selected=mutableSetOf<Int>(); private var finished=false; private var goodHandPrepared=false; private val money=intArrayOf(100000,100000,100000)
    private val history=mutableListOf<Pair<Int,Move>>()
    private lateinit var root:LinearLayout; private lateinit var status:TextView; private lateinit var tableHistory:LinearLayout
    private lateinit var handRow:LinearLayout; private lateinit var actionRow:LinearLayout; private lateinit var moneyText:TextView

    override fun onCreate(savedInstanceState:Bundle?) { super.onCreate(savedInstanceState); requestedOrientation=ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE; newRound() }
    private fun dp(v:Int)=(v*resources.displayMetrics.density).toInt()
    private fun bg(color:Int,stroke:Int=Color.TRANSPARENT):GradientDrawable=GradientDrawable().apply{setColor(color);cornerRadius=dp(7).toFloat();setStroke(dp(1),stroke)}
    private fun makeText(s:String,size:Float,color:Int=Color.WHITE,bold:Boolean=false):TextView=TextView(this).apply{text=s;textSize=size;setTextColor(color);gravity=Gravity.CENTER;if(bold)typeface=Typeface.DEFAULT_BOLD}
    private fun button(s:String,action:()->Unit)=Button(this).apply{text=s;textSize=13f;isAllCaps=false;setOnClickListener{action()}}
    private fun newRound() {
        hands.forEach{it.clear()};bottom.clear();selected.clear();history.clear()
        val deck=mutableListOf<Card>();for(s in listOf("♠","♥","♣","♦"))for(r in 3..15)deck.add(Card(r,s));deck.add(Card(17,""));deck.add(Card(18,""));deck.shuffle()
        repeat(51){hands[it%3].add(deck[it])};bottom.addAll(deck.takeLast(3));hands.forEach{it.sortByDescending{c->c.rank}}
        landlord=-1;turn=Random.nextInt(3);firstCaller=turn;callStage=0;callResponses=0;called=false;goodHandPrepared=false;multiplier=1;lastMove=null;lastPlayer=-1;passes=0;finished=false
        render();if(turn!=0)postAi()
    }
    private fun newRoundWithBomb() {
        newRound()
        val rank=(3..15).firstOrNull{r->hands[0].count{it.rank==r}<4 && hands.drop(1).sumOf{h->h.count{it.rank==r}}>=4-hands[0].count{it.rank==r}} ?: return
        while(hands[0].count{it.rank==rank}<4) {
            val from=(1..2).first{p->hands[p].any{it.rank==rank}}
            val wanted=hands[from].first{it.rank==rank};val exchange=hands[0].first{it.rank!=rank}
            hands[from].remove(wanted);hands[from].add(exchange);hands[0].remove(exchange);hands[0].add(wanted)
        }
        hands.forEach{it.sortByDescending{c->c.rank}};goodHandPrepared=true;render()
    }
    private fun render() {
        root=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(10),dp(6),dp(10),dp(6));background=GradientDrawable(GradientDrawable.Orientation.TL_BR,intArrayOf(Color.rgb(12,55,82),Color.rgb(13,103,73),Color.rgb(7,52,57)))}
        setContentView(root)
        val header=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
        header.addView(makeText("单机斗地主",20f,Color.WHITE,true),LinearLayout.LayoutParams(0,dp(34),1f))
        moneyText=makeText("资金  你：${money[0]}   AI甲：${money[1]}   AI乙：${money[2]}",12f,Color.rgb(235,224,166));header.addView(moneyText)
        root.addView(header)
        status=makeText(if(landlord<0)"轮到：${names[turn]}  ·  ${if(called)"抢地主" else "叫地主"}" else "地主：${names[landlord]}    倍数：${multiplier}x    轮到：${names[turn]}",14f,Color.YELLOW,true)
        root.addView(status,LinearLayout.LayoutParams(-1,dp(30)))

        val playArea=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER;layoutParams=LinearLayout.LayoutParams(-1,0,1f)}
        playArea.addView(playerPanel(1),LinearLayout.LayoutParams(dp(112),-1))
        val center=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER;setPadding(dp(8),0,dp(8),0)}
        center.addView(makeText("桌面出牌记录",12f,Color.rgb(206,224,218),true),LinearLayout.LayoutParams(-1,dp(22)))
        val scroll=ScrollView(this).apply{setFillViewport(false)}
        tableHistory=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;gravity=Gravity.TOP}
        scroll.addView(tableHistory);center.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
        playArea.addView(center,LinearLayout.LayoutParams(0,-1,1f))
        playArea.addView(playerPanel(2),LinearLayout.LayoutParams(dp(112),-1));root.addView(playArea)
        val handLabel=makeText("我的手牌（点击选择，选中的牌会上移）",11f,Color.rgb(220,230,226));handLabel.gravity=Gravity.LEFT or Gravity.CENTER_VERTICAL
        root.addView(handLabel,LinearLayout.LayoutParams(-1,dp(20)))
        val handScroll=HorizontalScrollView(this).apply{isHorizontalScrollBarEnabled=false;clipChildren=false;clipToPadding=false}
        handRow=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.BOTTOM;clipChildren=false;clipToPadding=false}
        handScroll.addView(handRow);root.addView(handScroll,LinearLayout.LayoutParams(-1,dp(100)))
        hands[0].forEachIndexed{idx,c->handRow.addView(cardView(c,idx in selected,dp(62),dp(88)){if(idx in selected)selected.remove(idx)else selected.add(idx);render()})}
        actionRow=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER;setPadding(0,dp(3),0,0)}
        if(landlord<0) {
            actionRow.addView(button(if(called)"抢地主" else "叫地主"){if(turn==0)userCall(true)})
            actionRow.addView(button("不叫"){if(turn==0)userCall(false)})
            actionRow.addView(button("换手好牌"){if(turn==0 && !called && !goodHandPrepared)newRoundWithBomb()})
        } else {
            actionRow.addView(button("出牌"){if(turn==0)userPlay()})
            actionRow.addView(button("不出"){if(turn==0)pass()})
            actionRow.addView(button("清空选择"){selected.clear();render()})
            actionRow.addView(button("记牌器"){showCounter()})
        }
        actionRow.addView(button("重新开局"){newRound()});root.addView(actionRow)
        renderHistory()
    }
    private fun playerPanel(p:Int):View {
        val panel=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER;background=bg(if(turn==p)Color.rgb(38,91,77) else Color.argb(75,0,0,0),if(turn==p)Color.rgb(255,210,80) else Color.argb(70,255,255,255));setPadding(dp(4),dp(4),dp(4),dp(4))}
        panel.addView(makeText(if(landlord==p)"♛ 地主" else if(landlord>=0)"农民" else "玩家",11f,Color.rgb(247,216,125),true))
        panel.addView(makeText(if(p==1)"🐼" else "🦊",30f))
        panel.addView(makeText(names[p],14f,Color.WHITE,true))
        panel.addView(makeText("${hands[p].size} 张",13f,Color.WHITE))
        panel.addView(makeText("${money[p]} 分",10f,Color.rgb(242,220,153)))
        return panel
    }
    private fun cardView(c:Card,isSelected:Boolean,w:Int,h:Int,onClick:(()->Unit)?=null):View {
        val v=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;gravity=Gravity.TOP or Gravity.CENTER_HORIZONTAL;background=bg(Color.rgb(250,249,243),if(isSelected)Color.rgb(255,194,45) else Color.rgb(194,202,205));setPadding(dp(3),dp(4),dp(3),dp(2));if(onClick!=null)setOnClickListener{onClick()};translationY=if(isSelected)-dp(13).toFloat() else 0f}
        val color=if(c.red)Color.rgb(194,35,43) else Color.rgb(25,31,39)
        v.addView(makeText(c.label(),if(c.rank>=17)12f else 20f,color,true),LinearLayout.LayoutParams(-1,dp(28)))
        v.addView(makeText(if(c.rank>=17)"★" else c.suit,if(c.rank>=17)15f else 23f,color,true),LinearLayout.LayoutParams(-1,0,1f))
        v.layoutParams=LinearLayout.LayoutParams(w,h).apply{rightMargin=-dp(17);leftMargin=dp(1);bottomMargin=dp(3)}
        return v
    }
    private fun renderHistory() {
        tableHistory.removeAllViews()
        if(history.isEmpty()){tableHistory.addView(makeText("等待出牌…",15f,Color.rgb(224,235,230)));return}
        history.forEach{(p,m)->
            val row=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;setPadding(dp(4),dp(2),dp(4),dp(2))}
            row.addView(makeText("${names[p]} · ${m.title}",11f,if(p==0)Color.rgb(255,224,133) else Color.WHITE,true),LinearLayout.LayoutParams(dp(112),-2))
            val cards=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
            m.cards.sortedByDescending{it.rank}.forEach{c->cards.addView(cardView(c,false,dp(28),dp(42)))}
            row.addView(cards);tableHistory.addView(row)
        }
        tableHistory.post{(tableHistory.parent as? ScrollView)?.fullScroll(View.FOCUS_DOWN)}
    }
    private fun userCall(yes:Boolean) { if(turn==0 && landlord<0) resolveCall(0,yes) }
    private fun resolveCall(player:Int,yes:Boolean) {
        if(yes) {
            if(landlord>=0 && landlord!=player) multiplier*=2
            landlord=player;called=true
        }
        callResponses++;callStage=callResponses
        if(callResponses>=3) {
            if(landlord<0) { newRound(); return }
            hands[landlord].addAll(bottom);hands[landlord].sortByDescending{it.rank};turn=landlord
            render();if(turn!=0)postAi()
        } else {
            turn=(firstCaller+callResponses)%3
            render();if(turn!=0)postAi()
        }
    }
    private fun aiCall() {
        val p=turn
        resolveCall(p,hands[p].any{it.rank>=17})
    }
    private fun postAi(){if(finished)return;root.postDelayed({if(landlord<0)aiCall()else if(turn!=0)aiPlay()},550)}
    private fun userPlay(){val cs=selected.mapNotNull{hands[0].getOrNull(it)};val m=Rules.classify(cs)?:run{toast("牌型不合法");return};if(!Rules.beats(m,lastMove)){toast("你的牌不能大过上家");return};applyMove(0,m)}
    private fun aiPlay(){val p=turn;val opts=Rules.combinations(hands[p]).filter{Rules.beats(it,lastMove)};val chosen=if(lastMove==null||lastPlayer==p)opts.minByOrNull{it.cards.size*100+it.power}else opts.filter{it.type!=12&&it.type!=13}.minByOrNull{it.power}?:opts.minByOrNull{it.power};if(chosen==null){pass();return};applyMove(p,chosen)}
    private fun applyMove(player:Int,m:Move){hands[player].removeAll(m.cards.toSet());history.add(player to m);lastMove=m;lastPlayer=player;passes=0;if(m.type==12||m.type==13)multiplier*=2;selected.clear();if(hands[player].isEmpty()){finish(player);return};turn=(player+1)%3;render();if(turn!=0)postAi()}
    private fun pass(){if(turn !in 0..2)return;passes++;if(passes>=2){turn=lastPlayer;lastMove=null;passes=0}else turn=(turn+1)%3;render();if(turn!=0)postAi()}
    private fun finish(winner:Int){finished=true;val landlordWon=winner==landlord;val amount=baseScore*multiplier;if(landlordWon){for(i in 0..2)if(i!=landlord){money[landlord]+=amount;money[i]-=amount}}else{for(i in 0..2)if(i!=landlord){money[i]+=amount;money[landlord]-=amount}};for(i in 1..2)if(money[i]<=0)money[i]+=10000;render();AlertDialog.Builder(this).setTitle(if(landlordWon)"地主获胜" else "农民获胜").setMessage("本局倍数：${multiplier}x\n结算金额：$amount\n你的资金：${money[0]}").setPositiveButton("再来一局"){_,_->newRound()}.show()}
    private fun showCounter(){val ranks=(3..15).toList()+listOf(17,18);val all=hands.flatMap{it}+bottom;val msg=ranks.reversed().joinToString("\n"){r->val label=when(r){15->"2";17->"小王";18->"大王";14->"A";13->"K";12->"Q";11->"J";else->r.toString()};"$label：${all.count{it.rank==r}} / ${if(r>=17)1 else 4}"};AlertDialog.Builder(this).setTitle("记牌器（未打出 / 总数）").setMessage(msg).setPositiveButton("关闭",null).show()}
    private fun toast(s:String)=Toast.makeText(this,s,Toast.LENGTH_SHORT).show()
}
