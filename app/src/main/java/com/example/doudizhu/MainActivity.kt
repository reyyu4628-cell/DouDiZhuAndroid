package com.example.doudizhu

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.*
import kotlin.random.Random

data class Card(val rank:Int, val suit:String) {
    fun label():String = when(rank) { 15->"2"; 17->"小王"; 18->"大王"; 14->"A"; 13->"K"; 12->"Q"; 11->"J"; 10->"10"; else->rank.toString() }
    fun display():String = if(rank>=17) label() else suit+label()
}
data class Move(val cards:List<Card>, val type:Int, val power:Int) // type: 1 single,2 pair,3 triple,4 triple+1,5 triple+2,6 straight,7 pair run,8 bomb,9 rocket

object Rules {
    fun classify(cards:List<Card>):Move? {
        if(cards.isEmpty()) return null
        val sorted=cards.sortedBy{it.rank}
        val counts=sorted.groupingBy{it.rank}.eachCount()
        val ranks=counts.keys.sorted()
        val n=cards.size
        if(n==1) return Move(cards,1,ranks.last())
        if(n==2 && ranks==listOf(17,18)) return Move(cards,9,99)
        if(n==2 && counts.size==1) return Move(cards,2,ranks[0])
        if(n==3 && counts.size==1) return Move(cards,3,ranks[0])
        if(n==4 && counts.size==1) return Move(cards,8,ranks[0])
        if(n==4 && counts.values.sorted()==listOf(1,3)) return Move(cards,4,counts.filterValues{it==3}.keys.first())
        if(n==5 && counts.values.sorted()==listOf(2,3)) return Move(cards,5,counts.filterValues{it==3}.keys.first())
        if(n>=5 && counts.size==n && ranks.last()<=14 && consecutive(ranks)) return Move(cards,6,ranks.last())
        if(n>=6 && n%2==0 && counts.size==n/2 && counts.values.all{it==2} && ranks.last()<=14 && consecutive(ranks)) return Move(cards,7,ranks.last())
        return null
    }
    private fun consecutive(r:List<Int>) = r.size>=2 && r.zipWithNext().all{it.second==it.first+1}
    fun beats(a:Move,b:Move?):Boolean {
        if(b==null) return true
        if(a.type==9) return b.type!=9
        if(b.type==9) return false
        if(a.type==8) return b.type!=8 || a.power>b.power
        if(b.type==8) return false
        return a.type==b.type && a.cards.size==b.cards.size && a.power>b.power
    }
    fun combinations(hand:List<Card>):List<Move> {
        val out=mutableListOf<Move>()
        val n=hand.size
        for(mask in 1 until (1 shl n)) {
            if(Integer.bitCount(mask)>12) continue
            val cs=hand.indices.filter{mask and (1 shl it)!=0}.map{hand[it]}
            classify(cs)?.let{out.add(it)}
        }
        return out.distinctBy{it.cards.sortedBy{c->c.rank}.joinToString{c->"${c.rank}${c.suit}"}}
    }
}
class MainActivity:Activity() {
    private val hands= arrayOf(mutableListOf<Card>(),mutableListOf<Card>(),mutableListOf<Card>())
    private val names=arrayOf("你","AI甲","AI乙")
    private var bottom= mutableListOf<Card>()
    private var landlord=-1
    private var turn=0
    private var firstCaller=0
    private var callStage=0
    private var called=false
    private var multiplier=1
    private var baseScore=10
    private var lastMove:Move?=null
    private var lastPlayer=-1
    private var passes=0
    private var selected= mutableSetOf<Int>()
    private var finished=false
    private var goodHand=false
    private val money= intArrayOf(100000,100000,100000)
    private lateinit var root:LinearLayout
    private lateinit var status:TextView
    private lateinit var table:TextView
    private lateinit var cardsBox:LinearLayout
    private lateinit var moneyText:TextView
    private lateinit var actionBox:LinearLayout

    override fun onCreate(savedInstanceState:Bundle?) { super.onCreate(savedInstanceState); newRound() }
    private fun dp(v:Int)= (v*resources.displayMetrics.density).toInt()
    private fun btn(text:String, action:()->Unit):Button = Button(this).apply { this.text=text; textSize=13f; setOnClickListener{action()} }
    private fun newRound() {
        hands.forEach{it.clear()}; bottom.clear(); selected.clear()
        val deck= mutableListOf<Card>()
        val suits=listOf("♠","♥","♣","♦")
        for(s in suits) for(r in 3..15) deck.add(Card(r,s))
        deck.add(Card(17,"")); deck.add(Card(18,""))
        deck.shuffle()
        repeat(51){ hands[it%3].add(deck[it]) }
        bottom.addAll(deck.takeLast(3))
        hands.forEach{it.sortByDescending{c->c.rank}}
        landlord=-1; turn=Random.nextInt(3); firstCaller=turn; callStage=0; called=false
        multiplier=1; lastMove=null; lastPlayer=-1; passes=0; finished=false
        render()
        if(turn!=0) postAi()
    }
    private fun render() {
        root=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL; setPadding(dp(10),dp(8),dp(10),dp(8)); setBackgroundColor(Color.rgb(12,105,65))}
        setContentView(root)
        val title=TextView(this).apply{text="单机斗地主"; textSize=24f; setTextColor(Color.WHITE); typeface=Typeface.DEFAULT_BOLD; gravity=Gravity.CENTER}
        root.addView(title)
        moneyText=TextView(this).apply{setTextColor(Color.WHITE);textSize=13f;gravity=Gravity.CENTER}
        root.addView(moneyText)
        status=TextView(this).apply{setTextColor(Color.YELLOW);textSize=16f;gravity=Gravity.CENTER;setPadding(0,dp(8),0,dp(8))}
        root.addView(status)
        table=TextView(this).apply{setTextColor(Color.WHITE);textSize=15f;gravity=Gravity.CENTER;setPadding(0,dp(8),0,dp(8))}
        root.addView(table)
        val ai=TextView(this).apply {
            text="AI甲：${hands[1].size}张        AI乙：${hands[2].size}张"
            setTextColor(Color.WHITE); gravity=Gravity.CENTER; textSize=16f
        }; root.addView(ai)
        val bottomText: String = bottom.map { card: Card -> card.display() }.joinToString(" ")
        val log=TextView(this).apply {
            text = if (landlord < 0) "底牌：？？？" else "底牌：" + bottomText
            setTextColor(Color.LTGRAY); gravity=Gravity.CENTER; textSize=13f
        }; root.addView(log)
        val scroll=ScrollView(this)
        cardsBox=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
        scroll.addView(cardsBox)
        root.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
        hands[0].forEachIndexed{idx,c->
            val b=Button(this).apply{
                text=c.display(); textSize=14f; isAllCaps=false
                setTextColor(if(c.suit=="♥"||c.suit=="♦"||c.rank==18) Color.RED else Color.BLACK)
                setBackgroundColor(if(idx in selected) Color.YELLOW else Color.WHITE)
                setOnClickListener{ if(idx in selected) selected.remove(idx) else selected.add(idx); render() }
            }
            cardsBox.addView(b,LinearLayout.LayoutParams(-1,dp(38)).apply{bottomMargin=dp(2)})
        }
        actionBox=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER}
        root.addView(actionBox)
        if(landlord<0) {
            actionBox.addView(btn(if(called) "抢地主" else "叫地主"){if(turn==0) userCall(true)})
            actionBox.addView(btn("不叫"){if(turn==0) userCall(false)})
            actionBox.addView(btn("换手好牌"){if(turn==0 && callStage==0 && !called) {goodHand=true; newRoundWithBomb() }})
        } else {
            actionBox.addView(btn("出牌"){if(turn==0) userPlay()})
            actionBox.addView(btn("不出"){if(turn==0) pass()})
            actionBox.addView(btn("记牌器"){showCounter()})
        }
        actionBox.addView(btn("重新开局"){newRound()})
        status.text=if(landlord<0) "轮到：${names[turn]}  |  ${if(callStage==0)"叫地主" else "抢地主"}" else "地主：${names[landlord]}  |  当前倍数：${multiplier}x  |  轮到：${names[turn]}"
        table.text=lastMove?.let{"上家出牌：${lastMove!!.cards.joinToString(" "){c->c.display()}}"} ?: "等待首出"
        moneyText.text="资金  你：${money[0]}    AI甲：${money[1]}    AI乙：${money[2]}"
    }
    private fun newRoundWithBomb() {
        newRound()
        // Move all four physical cards of one rank into the player's hand,
        // exchanging the same number of cards back to the AI hands.
        val rank = (3..15).firstOrNull { r ->
            (hands[0] + hands[1] + hands[2]).count { it.rank == r } == 4
        } ?: 3
        val needed = 4 - hands[0].count { it.rank == rank }
        repeat(needed) {
            val from = (1..2).firstOrNull { p -> hands[p].any { it.rank == rank } } ?: return@repeat
            val wanted = hands[from].first { it.rank == rank }
            val exchange = hands[0].firstOrNull { it.rank != rank } ?: return@repeat
            hands[from].remove(wanted)
            hands[from].add(exchange)
            hands[0].remove(exchange)
            hands[0].add(wanted)
        }
        hands.forEach { it.sortByDescending { c -> c.rank } }
        render()
    }
    private fun userCall(yes:Boolean) {
        if(turn!=0 || landlord>=0) return
        if(yes) { if(!called){landlord=0; called=true; hands[0].addAll(bottom); multiplier=1; turn=1} else {landlord=0; multiplier*=2; hands[0].addAll(bottom);turn=1}; }
        else { called=true; nextCall() }
        if(landlord>=0) {turn=landlord; render(); if(turn!=0) postAi() } else {render(); if(turn!=0) postAi()}
    }
    private fun nextCall() {
        callStage=1
        turn=(turn+1)%3
        if(turn==firstCaller) { newRound(); return }
    }
    private fun aiCall() {
        val hasKing=hands[turn].any{it.rank>=17}
        if(!called) {
            if(hasKing) {landlord=turn; called=true; hands[turn].addAll(bottom); turn= (turn+1)%3}
            else {called=true; nextCall()}
        } else {
            if(hasKing && landlord!=turn) {landlord=turn; multiplier*=2; hands[turn].addAll(bottom); turn=(turn+1)%3}
            else {turn=(turn+1)%3}
        }
        if(landlord>=0 && callStage==0) callStage=1
        render()
        if(landlord<0 || turn!=0) postAi()
        else if(landlord>=0) { turn=landlord; render() }
    }
    private fun postAi() {
        if(finished) return
        root.postDelayed({
            if(landlord<0) aiCall()
            else if(turn!=0) aiPlay()
        },650)
    }
    private fun userPlay() {
        val cs=selected.mapNotNull{hands[0].getOrNull(it)}
        val m=Rules.classify(cs) ?: run{toast("牌型不合法");return}
        if(!Rules.beats(m,lastMove)){toast("你的牌不能大过上家");return}
        applyMove(0,m)
    }
    private fun aiPlay() {
        val hand=hands[turn]
        val options=Rules.combinations(hand).filter{Rules.beats(it,lastMove)}
        val chosen=if(lastMove==null || lastPlayer==turn) options.minByOrNull{it.cards.size*100+it.power}
            else options.filter{it.type!=8 && it.type!=9}.minByOrNull{it.power} ?: options.minByOrNull{it.power}
        if(chosen==null) {pass();return}
        applyMove(turn,chosen)
    }
    private fun applyMove(player:Int,m:Move) {
        hands[player].removeAll(m.cards.toSet())
        lastMove=m;lastPlayer=player;passes=0
        if(m.type==8 || m.type==9) multiplier*=2
        selected.clear()
        if(hands[player].isEmpty()) { finish(player); return }
        turn=(player+1)%3
        render()
        if(turn!=0) postAi()
    }
    private fun pass() {
        if(turn!=0 && turn !in 1..2) return
        passes++
        if(passes>=2) {turn=lastPlayer;lastMove=null;passes=0}
        else turn=(turn+1)%3
        render()
        if(turn!=0) postAi()
    }
    private fun finish(winner:Int) {
        finished=true
        val landlordWon=if(winner==landlord) true else false
        val amount=baseScore*multiplier
        if(landlordWon) {
            for(i in 0..2) if(i!=landlord) {money[landlord]+=amount;money[i]-=amount}
        } else {
            for(i in 0..2) if(i!=landlord) {money[i]+=amount;money[landlord]-=amount}
        }
        for(i in 1..2) if(money[i]<=0) money[i]+=10000
        render()
        AlertDialog.Builder(this).setTitle(if(landlordWon)"地主获胜" else "农民获胜")
            .setMessage("本局倍数：${multiplier}x\n结算金额：$amount\n你的资金：${money[0]}")
            .setPositiveButton("再来一局"){_,_->newRound()}.show()
    }
    private fun showCounter() {
        val ranks=(3..15).toList()+listOf(17,18)
        val all= mutableListOf<Card>()
        hands.forEach{all.addAll(it)}; all.addAll(bottom)
        val msg=ranks.reversed().joinToString("\n"){r->
            val label=when(r){15->"2";17->"小王";18->"大王";14->"A";13->"K";12->"Q";11->"J";else->r.toString()}
            val total=if(r>=17)1 else 4
            "$label：${all.count{it.rank==r}} / $total"
        }
        AlertDialog.Builder(this).setTitle("记牌器（剩余 / 总数）").setMessage(msg).setPositiveButton("关闭",null).show()
    }
    private fun toast(s:String)=Toast.makeText(this,s,Toast.LENGTH_SHORT).show()
}
