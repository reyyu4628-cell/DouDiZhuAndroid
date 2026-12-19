package com.example.doudizhu

import android.app.Activity
import android.app.AlertDialog
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.view.animation.DecelerateInterpolator
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import kotlin.random.Random

data class Card(val rank: Int, val suit: String) {
    fun label(): String = when (rank) {
        15 -> "2"; 18 -> "大王"; 17 -> "小王"; 14 -> "A"; 13 -> "K"; 12 -> "Q"; 11 -> "J"
        else -> rank.toString()
    }
    val red: Boolean get() = suit == "♥" || suit == "♦" || rank == 18
}

data class Move(val cards: List<Card>, val type: Int, val power: Int) {
    val title: String get() = when (type) {
        1 -> "单张"; 2 -> "对子"; 3 -> "三不带"; 4 -> "三带一"; 5 -> "三带二"; 6 -> "顺子"; 7 -> "连对"
        8 -> "飞机带单牌"; 9 -> "飞机带双牌"; 10 -> "四带二"; 11 -> "四带两对"; 12 -> "炸弹"; 13 -> "王炸"
        14 -> "飞机不带翅膀"; 15 -> "五十K"; 16 -> "超级五十K"; 17 -> "赖个小皮"; else -> "牌型"
    }
}

object Rules {
    fun classify(cards: List<Card>, tripleBare: Boolean = true, airplaneBare: Boolean = true): Move? {
        if (cards.isEmpty()) return null
        val counts = cards.groupingBy { it.rank }.eachCount()
        val ranks = counts.keys.sorted()
        val n = cards.size
        if (n == 1) return Move(cards, 1, ranks[0])
        if (n == 2 && ranks == listOf(17, 18)) return Move(cards, 13, 99)
        if (n == 2 && counts.size == 1) return Move(cards, 2, ranks[0])
        if (n == 3 && counts.size == 1) return Move(cards, 3, ranks[0])
        if (n == 4 && counts.size == 1) return Move(cards, 12, ranks[0])
        // 五十K：5、10、K 各一张；同花色大于杂花色，但低于任何四张炸弹。
        if (n == 3 && counts.size == 3 && counts.keys == setOf(5, 10, 13)) {
            val suits = cards.map { it.suit }.distinct()
            // 杂花五十K最低；同花依次为黑桃、红桃、梅花、方块。
            val power = if (suits.size != 1) 1 else when (suits.first()) {
                "♠" -> 5
                "♥" -> 4
                "♣" -> 3
                "♦" -> 2
                else -> 1
            }
            return Move(cards, 15, power)
        }

        // 超级五十K：三个5、三个10、三个K，共9张；大于王炸。
        if (n == 9 && counts[5] == 3 && counts[10] == 3 && counts[13] == 3 && counts.size == 3) {
            return Move(cards, 16, 100)
        }

        val tripleRank = counts.entries.firstOrNull { it.value == 3 }?.key
        if (n == 4 && tripleRank != null && counts.size == 2) return Move(cards, 4, tripleRank)
        // 特殊规则：三带二的两张牌不要求是对子。
        if (n == 5 && tripleRank != null) return Move(cards, 5, tripleRank)
        if (n >= 5 && counts.size == n && ranks.last() <= 14 && consecutive(ranks)) return Move(cards, 6, ranks.last())
        if (n >= 6 && n % 2 == 0 && counts.size == n / 2 && counts.values.all { it == 2 } && ranks.last() <= 14 && consecutive(ranks)) {
            return Move(cards, 7, ranks.last())
        }

        // N连飞机：主体为连续N组三张；翅膀允许任意N张或2N张牌，不要求对子。
        for (coreCount in 2..6) {
            val wingCount = n - coreCount * 3
            if (wingCount == 0) {
                for (start in 3..(14 - coreCount + 1)) {
                    val core = (start until start + coreCount).toSet()
                    if (core.all { (counts[it] ?: 0) >= 3 }) {
                        val coreCards = core.flatMap { rank -> cards.filter { it.rank == rank }.take(3) }
                        if (cards.size - coreCards.size == 0) return Move(cards, 14, start + coreCount - 1)
                    }
                }
            }
            if (wingCount != coreCount && wingCount != coreCount * 2) continue
            for (start in 3..(14 - coreCount + 1)) {
                val core = (start until start + coreCount).toSet()
                if (core.all { (counts[it] ?: 0) >= 3 }) {
                    val coreCards = core.flatMap { rank -> cards.filter { it.rank == rank }.take(3) }
                    val rest = cards.filter { it !in coreCards }
                    if (coreCards.size == coreCount * 3 && rest.size == wingCount) {
                        return Move(cards, if (wingCount == coreCount) 8 else 9, start + coreCount - 1)
                    }
                }
            }
        }

        val quad = counts.entries.firstOrNull { it.value == 4 }?.key
        if (quad != null && n == 6) return Move(cards, 10, quad)
        if (quad != null && n == 8) {
            val rest = counts.filterKeys { it != quad }
            if (rest.size == 2 && rest.values.all { it == 2 }) return Move(cards, 11, quad)
        }
        return null
    }

    private fun consecutive(ranks: List<Int>) = ranks.size >= 2 && ranks.zipWithNext().all { it.second == it.first + 1 }

    fun beats(candidate: Move, previous: Move?): Boolean {
        return when {
            previous == null -> true
            candidate.type == 16 -> previous.type != 16
            previous.type == 16 -> false
            candidate.type == 13 -> previous.type != 13
            previous.type == 13 -> false
            candidate.type == 17 -> previous.type !in listOf(12, 13, 16, 17) ||
                (previous.type == 17 && candidate.power > previous.power)
            previous.type == 17 -> false
            candidate.type == 12 -> previous.type != 12 && previous.type != 13 || (previous.type == 12 && candidate.power > previous.power)
            previous.type == 12 -> false
            candidate.type == 15 -> previous.type != 12 && previous.type != 13 && (previous.type != 15 || candidate.power > previous.power)
            previous.type == 15 -> false
            else -> candidate.type == previous.type && candidate.cards.size == previous.cards.size && candidate.power > previous.power
        }
    }

    // 按牌型生成候选，不再枚举 2^手牌数 个子集，避免 AI 思考时做百万级无效判断。
    private fun <T> choose(items: List<T>, count: Int, limit: Int = 120): List<List<T>> {
        if (count < 0 || count > items.size) return emptyList()
        if (count == 0) return listOf(emptyList())
        val result = mutableListOf<List<T>>()
        fun walk(start: Int, picked: MutableList<T>) {
            if (result.size >= limit) return
            if (picked.size == count) { result.add(picked.toList()); return }
            val needed = count - picked.size
            for (i in start..items.size - needed) {
                picked.add(items[i]); walk(i + 1, picked); picked.removeAt(picked.lastIndex)
                if (result.size >= limit) return
            }
        }
        walk(0, mutableListOf())
        return result
    }

    fun candidates(hand: List<Card>, tripleBare: Boolean, airplaneBare: Boolean): List<Move> {
        val out = LinkedHashMap<String, Move>()
        fun add(cards: List<Card>) {
            val move = classify(cards, tripleBare, airplaneBare) ?: return
            val key = cards.map { "${it.rank}${it.suit}" }.sorted().joinToString("|")
            out.putIfAbsent(key, move)
        }
        val byRank = hand.groupBy { it.rank }.mapValues { it.value.sortedBy { c -> c.suit } }

        // 单张、对子、三张和炸弹。
        hand.forEach { add(listOf(it)) }
        if (byRank[17]?.isNotEmpty() == true && byRank[18]?.isNotEmpty() == true) {
            add(listOf(byRank.getValue(17).first(), byRank.getValue(18).first()))
        }
        byRank.values.forEach { group ->
            if (group.size >= 2) add(group.take(2))
            if (group.size >= 3) add(group.take(3))
            if (group.size == 4) add(group)
        }

        // 五十K候选：5、10、K 各一张，允许杂花色或同花色。
        val fives = byRank[5].orEmpty(); val tens = byRank[10].orEmpty(); val kings = byRank[13].orEmpty()
        for (five in fives) for (ten in tens) for (king in kings) add(listOf(five, ten, king))
        // 超级五十K候选：5、10、K 各三张。
        if (fives.size >= 3 && tens.size >= 3 && kings.size >= 3) {
            choose(fives, 3, 20).forEach { fs ->
                choose(tens, 3, 20).forEach { ts ->
                    choose(kings, 3, 20).forEach { ks -> add(fs + ts + ks) }
                }
            }
        }

        // 三带一、三带二；翅膀按任意单张组合处理。
        byRank.values.filter { it.size >= 3 }.forEach { group ->
            val core = group.take(3)
            val rest = hand.filterNot { it in core }
            choose(rest, 1, 80).forEach { add(core + it) }
            choose(rest, 2, 120).forEach { add(core + it) }
        }

        // 顺子：同点数有多张时选一张即可，避免产生只因花色不同的重复候选。
        for (length in 5..12) for (start in 3..(15 - length)) {
            val ranks = (start until start + length).toList()
            if (ranks.all { byRank[it]?.isNotEmpty() == true }) {
                add(ranks.map { byRank.getValue(it).first() })
            }
        }

        // 连对：每个点数取两张。
        for (length in 3..10) for (start in 3..(15 - length)) {
            val ranks = (start until start + length).toList()
            if (ranks.all { (byRank[it]?.size ?: 0) >= 2 }) {
                add(ranks.flatMap { byRank.getValue(it).take(2) })
            }
        }

        // N 连飞机，可不带、带 N 张或 2N 张任意翅膀。
        for (coreCount in 2..6) for (start in 3..(15 - coreCount)) {
            val ranks = (start until start + coreCount).toList()
            if (!ranks.all { (byRank[it]?.size ?: 0) >= 3 }) continue
            val core = ranks.flatMap { byRank.getValue(it).take(3) }
            if (airplaneBare) add(core)
            val rest = hand.filterNot { it in core }
            choose(rest, coreCount, 100).forEach { add(core + it) }
            choose(rest, coreCount * 2, 140).forEach { add(core + it) }
        }

        // 四带二、四带两对。
        byRank.values.filter { it.size == 4 }.forEach { quad ->
            val rest = hand.filterNot { it in quad }
            choose(rest, 2, 120).forEach { add(quad + it) }
            val pairRanks = byRank.filter { (rank, cards) -> rank != quad.first().rank && cards.size >= 2 }.values.toList()
            for (i in pairRanks.indices) for (j in i + 1 until pairRanks.size) {
                add(quad + pairRanks[i].take(2) + pairRanks[j].take(2))
            }
        }
        return out.values.toList()
    }
}

class MainActivity : Activity() {
    private enum class Phase { CALL, ROB, CONFIRM, PLAY, FINISHED }

    private val hands = arrayOf(mutableListOf<Card>(), mutableListOf<Card>(), mutableListOf<Card>())
    private val names = arrayOf("你", "AI甲", "AI乙")
    private val bottom = mutableListOf<Card>()
    private var phase = Phase.CALL
    private var landlord = -1
    private var turn = 0
    private var firstCaller = 0
    private var callAttempts = 0
    private var caller = -1
    private var robOrder = emptyList<Int>()
    private var robIndex = 0
    private var lastRobber = -1
    private var robCount = 0
    private val bidLabels = arrayOfNulls<String>(3)
    private var multiplier = 1
    private var bottomMultiplierApplied = false
    private val multiplierEvents = mutableListOf<String>()
    private var roundFinishing = false
    private val baseScore = 100
    private var lastMove: Move? = null
    private var lastPlayer = -1
    private var passes = 0
    private val selected = mutableSetOf<Card>()
    private data class HandPile(val id: Int, val cards: MutableList<Card>)
    private val handPiles = mutableListOf<HandPile>()
    private var nextPileId = 1
    private val pileColors = intArrayOf(
        Color.rgb(70, 145, 235), Color.rgb(190, 105, 220),
        Color.rgb(45, 175, 145), Color.rgb(225, 145, 55),
        Color.rgb(220, 90, 110), Color.rgb(125, 155, 65)
    )
    private var finished = false
    private var goodHandPrepared = false
    private var laiPiUsed = false
    private var aiScheduled = false
    private var roundSerial = 0
    private val money = intArrayOf(100000, 100000, 100000)
    private data class HistoryEntry(val player: Int, val move: Move?) // move=null 表示不出
    private val history = mutableListOf<HistoryEntry>()
    private val dragVisited = mutableSetOf<Int>()
    private var handDragging = false

    private lateinit var root: LinearLayout
    private lateinit var status: TextView
    private lateinit var tableHistory: LinearLayout
    private lateinit var handRow: LinearLayout
    private lateinit var handScrollView: HorizontalScrollView
    private lateinit var actionRow: LinearLayout
    private lateinit var moneyText: TextView
    private lateinit var bottomRow: LinearLayout
    // 将界面重建延后到当前触摸/布局流程结束后，并合并同一帧内的重复刷新。
    private var renderPosted = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        title = "超级五十K"
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_FULLSCREEN
            or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY)
        newRound()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun bg(color: Int, stroke: Int = Color.TRANSPARENT): GradientDrawable = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(7).toFloat(); setStroke(dp(1), stroke)
    }
    private fun makeText(s: String, size: Float, color: Int = Color.WHITE, bold: Boolean = false): TextView = TextView(this).apply {
        text = s; textSize = size; setTextColor(color); gravity = Gravity.CENTER
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }
    private fun button(s: String, action: () -> Unit) = Button(this).apply {
        text = s; textSize = 12f; isAllCaps = false; minHeight = dp(38); setPadding(dp(8), 0, dp(8), 0)
        setOnClickListener { action() }
    }

    private fun newRound() {
        roundSerial++
        hands.forEach { it.clear() }; bottom.clear(); selected.clear(); history.clear()
        handPiles.clear(); nextPileId = 1
        bidLabels.fill(null)
        val deck = mutableListOf<Card>()
        for (s in listOf("♠", "♥", "♣", "♦")) for (r in 3..15) deck.add(Card(r, s))
        deck.add(Card(17, "")); deck.add(Card(18, "")); deck.shuffle()
        repeat(51) { hands[it % 3].add(deck[it]) }
        bottom.addAll(deck.takeLast(3))
        hands.forEach { it.sortWith(cardComparator) }
        landlord = -1; turn = Random.nextInt(3); firstCaller = turn; callAttempts = 0; caller = -1
        robOrder = emptyList(); robIndex = 0; lastRobber = -1; robCount = 0
        phase = Phase.CALL; multiplier = 1; bottomMultiplierApplied = false; multiplierEvents.clear(); roundFinishing = false; lastMove = null; lastPlayer = -1; passes = 0
        finished = false; goodHandPrepared = false; laiPiUsed = false; aiScheduled = false
        render(); scheduleAi()
    }

    private val cardComparator = compareByDescending<Card> { it.rank }.thenBy { it.suit }

    private fun newRoundWithBomb() {
        if ((phase != Phase.CALL && phase != Phase.ROB) || turn != 0) return

        // 在真实牌之间随机交换，搜索同时满足“真实炸弹 + 特殊牌型”的手牌，优先增加王的数量。
        fun hasRealBomb(hand: List<Card>): Boolean = hand.groupingBy { it.rank }.eachCount().values.any { it == 4 } ||
            (hand.any { it.rank == 17 } && hand.any { it.rank == 18 })
        fun hasSpecial(hand: List<Card>): Boolean {
            val c = hand.groupingBy { it.rank }.eachCount()
            if (c.values.any { it == 3 }) return true // 三带
            val singles = c.filterValues { it >= 1 }.keys.filter { it <= 14 }.sorted()
            if (singles.size >= 5 && singles.zipWithNext().any { it.second == it.first + 1 }) {
                var run = 1
                for (i in 1 until singles.size) { run = if (singles[i] == singles[i-1] + 1) run + 1 else 1; if (run >= 5) return true }
            }
            val pairs = c.filterValues { it >= 2 }.keys.filter { it <= 14 }.sorted()
            var run = 1
            for (i in 1 until pairs.size) { run = if (pairs[i] == pairs[i-1] + 1) run + 1 else 1; if (run >= 3) return true }
            val triples = c.filterValues { it >= 3 }.keys.filter { it <= 14 }.sorted()
            run = 1
            for (i in 1 until triples.size) { run = if (triples[i] == triples[i-1] + 1) run + 1 else 1; if (run >= 2) return true }
            return false
        }
        val original = hands.map { it.toMutableList() }
        // 将有效方案按王的数量分桶：王越多，抽中概率越高，但不把王设为硬性条件。
        // 权重 0王:1、1王:5、2王:2；因此有王的方案明显更容易被选中，仍可能一张王都没有。
        val candidatesByKings = Array(3) { mutableListOf<List<List<Card>>>() }
        repeat(7000) {
            val trial = original.map { it.toMutableList() }
            repeat(Random.nextInt(2, 7)) {
                val opponent = Random.nextInt(1, 3)
                if (trial[0].isNotEmpty() && trial[opponent].isNotEmpty()) {
                    val a = Random.nextInt(trial[0].size); val b = Random.nextInt(trial[opponent].size)
                    val temp = trial[0][a]; trial[0][a] = trial[opponent][b]; trial[opponent][b] = temp
                }
            }
            if (hasRealBomb(trial[0]) && hasSpecial(trial[0])) {
                val kings = trial[0].count { it.rank == 17 || it.rank == 18 }.coerceIn(0, 2)
                candidatesByKings[kings].add(trial.map { it.toList() })
            }
        }

        // 额外构造超级五十K候选：每个点数5/10/K各取三张，必要时真实交换补齐。
        // 只有满足原有“真正炸弹 + 特殊牌型”条件的候选才可入选。
        val superCandidates = mutableListOf<List<List<Card>>>()
        repeat(1600) {
            val trial = original.map { it.toMutableList() }
            val wanted = mutableSetOf<Card>()
            val bombRank = listOf(5, 10, 13).random()
            for (rank in listOf(5, 10, 13)) {
                val suits = listOf("♠", "♥", "♣", "♦").shuffled()
                wanted.addAll(suits.take(if (rank == bombRank) 4 else 3).map { Card(rank, it) })
            }
            val missing = wanted.filter { it !in trial[0] }
            var possible = true
            for (target in missing) {
                val owner = (1..2).firstOrNull { target in trial[it] }
                val give = trial[0].indices.filter { trial[0][it] !in wanted }
                if (owner == null || give.isEmpty()) { possible = false; break }
                val outIndex = give.random()
                val inIndex = trial[owner].indexOf(target)
                val temp = trial[0][outIndex]
                trial[0][outIndex] = target
                trial[owner][inIndex] = temp
            }
            if (possible && hasRealBomb(trial[0]) && hasSpecial(trial[0]) &&
                trial[0].count { it.rank == 5 } >= 3 && trial[0].count { it.rank == 10 } >= 3 && trial[0].count { it.rank == 13 } >= 3) {
                superCandidates.add(trial.map { it.toList() })
            }
        }
        val getSuperFiftyK = superCandidates.isNotEmpty() && Random.nextInt(100) < 10
        if (getSuperFiftyK) {
            val best = superCandidates.random()
            hands.forEachIndexed { i, hand -> hand.clear(); hand.addAll(best[i]) }
            hands.forEach { it.sortWith(cardComparator) }
            bidLabels.fill(null); landlord = -1; caller = -1; callAttempts = 0
            robOrder = emptyList(); robIndex = 0; lastRobber = -1; robCount = 0
            phase = Phase.CALL
            turn = when (Random.nextInt(4)) { 0, 1 -> 0; 2 -> 1; else -> 2 }; firstCaller = turn
            lastMove = null; lastPlayer = -1; passes = 0; goodHandPrepared = true
            selected.clear(); handPiles.clear(); laiPiUsed = false
            render(); scheduleAi(); toast("好运！获得超级五十K")
            return
        }

        val availableBuckets = candidatesByKings.indices.filter { candidatesByKings[it].isNotEmpty() }
        if (availableBuckets.isEmpty()) { toast("本次未能同时换出炸弹和特殊牌型，请重试"); return }
        val weights = intArrayOf(1, 5, 2)
        val totalWeight = availableBuckets.sumOf { weights[it] }
        var ticket = Random.nextInt(totalWeight)
        var chosenKings = availableBuckets.first()
        for (bucket in availableBuckets) {
            ticket -= weights[bucket]
            if (ticket < 0) { chosenKings = bucket; break }
        }
        // 在选中的王数量档位内随机抽取，不总是挑选同一类最优手牌。
        val best = candidatesByKings[chosenKings].random()

        hands.forEachIndexed { i, hand -> hand.clear(); hand.addAll(best[i]) }
        hands.forEach { it.sortWith(cardComparator) }

        // 换牌后重新进行叫地主流程，起始玩家重新随机，不沿用之前的叫牌结果。
        bidLabels.fill(null)
        landlord = -1; caller = -1; callAttempts = 0
        robOrder = emptyList(); robIndex = 0; lastRobber = -1; robCount = 0
        phase = Phase.CALL
        // 换手好牌后：你先叫50%，AI甲25%，AI乙25%。
        turn = when (Random.nextInt(4)) { 0, 1 -> 0; 2 -> 1; else -> 2 }; firstCaller = turn
        lastMove = null; lastPlayer = -1; passes = 0
        goodHandPrepared = true
        selected.clear()
        render(); scheduleAi()
    }

    // 已理牌的牌堆显示在手牌最前端；未分组的牌仍保持原始手牌顺序。
    private fun displayedUserHand(): List<Card> {
        val grouped = handPiles.flatMap { it.cards }.toSet()
        return handPiles.flatMap { it.cards } + hands[0].filterNot { it in grouped }
    }

    private fun pileFor(card: Card): HandPile? = handPiles.firstOrNull { card in it.cards }

    private fun organizeSelected() {
        if (phase == Phase.FINISHED) return
        val display = displayedUserHand()
        val cards = selected.filter { it in display }.distinct()
        if (cards.isEmpty()) {
            toast("请先提起要理牌的手牌")
            return
        }

        // 若当前选中的正好是一整摞已理牌，则解除分组，恢复到原手牌位置。
        val existing = handPiles.firstOrNull { pile ->
            pile.cards.size == cards.size && pile.cards.toSet() == cards.toSet()
        }
        if (existing != null) {
            handPiles.remove(existing)
            selected.clear()
            refreshHandOnly()
            toast("已解除理牌")
            return
        }

        // 将选中的牌组成新牌堆；若选择了旧牌堆中的部分牌，则先拆开旧堆，
        // 再把当前选中的牌作为新堆，其余牌回到未分组区域。
        handPiles.removeAll { pile -> pile.cards.any { it in cards } }
        handPiles.add(0, HandPile(nextPileId++, cards.toMutableList()))
        selected.clear()
        refreshHandOnly()
        toast("已理成一摞")
    }

    private fun toggleHandCardSelection(card: Card, display: List<Card>) {
        val pile = pileFor(card)
        if (pile == null) {
            if (card in selected) selected.remove(card) else selected.add(card)
            return
        }
        val pileHasLiftedCards = pile.cards.any { it in selected }
        if (!pileHasLiftedCards) {
            // 首次点击牌堆：整摞提起。
            selected.addAll(pile.cards)
        } else {
            // 牌堆已经提起或部分放下：逐张切换，允许连续放下多张。
            if (card in selected) selected.remove(card) else selected.add(card)
        }
    }

    private fun render() {
        if (renderPosted || isFinishing) return
        renderPosted = true
        window.decorView.post {
            renderPosted = false
            if (!isFinishing) renderNow()
        }
    }

    private fun renderNow() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(8), dp(3), dp(8), dp(3))
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(8, 56, 78), Color.rgb(0, 104, 77), Color.rgb(5, 48, 53)))
        }
        setContentView(root)
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        header.addView(makeText("超级五十K", 18f, Color.WHITE, true), LinearLayout.LayoutParams(0, dp(30), 1f))
        moneyText = makeText("资金  你：${money[0]}   AI甲：${money[1]}   AI乙：${money[2]}", 10f, Color.rgb(235, 224, 166))
        header.addView(moneyText); root.addView(header)

        val phaseText = when (phase) {
            Phase.CALL -> "叫地主阶段 · 当前倍数：${multiplier}倍 · 轮到 ${names[turn]}"
            Phase.ROB -> "抢地主阶段 · 当前倍数：${multiplier}倍 · 轮到 ${names[turn]}"
            Phase.CONFIRM -> "最后确认 · 当前倍数：${multiplier}倍 · ${names[caller]} 是否继续当地主？"
            Phase.PLAY -> "地主：${names[landlord]}    本局倍数：${multiplier}倍    轮到：${names[turn]}"
            Phase.FINISHED -> "本局结束 · 最终倍数：${multiplier}倍"
        }
        status = makeText(phaseText, 13f, Color.YELLOW, true)
        root.addView(status, LinearLayout.LayoutParams(-1, dp(25)))

        val board = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; layoutParams = LinearLayout.LayoutParams(-1, 0, 1f) }
        board.addView(playerPanel(1), LinearLayout.LayoutParams(dp(86), -1))
        val center = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(dp(5), 0, dp(5), 0) }
        center.addView(makeText("本局出牌记录（按顺序）", 13f, Color.rgb(235, 245, 238), true), LinearLayout.LayoutParams(-1, dp(25)))
        val scroll = ScrollView(this).apply { isFillViewport = false; isVerticalScrollBarEnabled = false }
        tableHistory = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.TOP; setPadding(0, dp(2), 0, dp(2)) }
        scroll.addView(tableHistory); center.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        center.addView(makeText("底牌", 10f, Color.rgb(237, 221, 160), true), LinearLayout.LayoutParams(-1, dp(13)))
        bottomRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        if (landlord < 0) {
            repeat(3) { bottomRow.addView(cardBack(dp(34), dp(48))) }
        } else {
            bottom.forEach { card ->
                val played = history.any { entry -> entry.move?.cards?.contains(card) == true }
                val item = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
                val face = cardView(card, false, dp(34), dp(48), overlap = false)
                if (played) face.alpha = 0.38f
                item.addView(face)
                item.addView(makeText(if (played) "已出" else "未出", 7f,
                    if (played) Color.rgb(255, 190, 90) else Color.rgb(220, 235, 226), true))
                bottomRow.addView(item, LinearLayout.LayoutParams(dp(38), dp(55)))
            }
        }
        if (landlord >= 0) {
            val bottomEvents = multiplierEvents.filter { it.startsWith("底牌：") }
            if (bottomEvents.isNotEmpty()) bottomRow.addView(makeText(bottomEvents.joinToString("\n"), 8f, Color.rgb(255, 220, 130), true), LinearLayout.LayoutParams(0, -1, 1f))
        }
        center.addView(bottomRow, LinearLayout.LayoutParams(-1, dp(56)))
        board.addView(center, LinearLayout.LayoutParams(0, -1, 1f))
        board.addView(playerPanel(2), LinearLayout.LayoutParams(dp(86), -1)); root.addView(board)

        val userBid = if (phase != Phase.PLAY && phase != Phase.FINISHED) bidLabels[0]?.let { " · $it" } ?: "" else ""
        val handLabel = makeText("我的手牌  ${hands[0].size} 张（点击或滑动选牌）$userBid", 10f, Color.rgb(220, 235, 226))
        handLabel.gravity = Gravity.LEFT or Gravity.CENTER_VERTICAL
        root.addView(handLabel, LinearLayout.LayoutParams(-1, dp(17)))
        handScrollView = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; clipChildren = false; clipToPadding = false; isFillViewport = true }
        handRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER or Gravity.BOTTOM; clipChildren = false; clipToPadding = false }
        handScrollView.addView(handRow, LinearLayout.LayoutParams(-1, dp(72)))
        root.addView(handScrollView, LinearLayout.LayoutParams(-1, dp(76)))
        renderHandCards()

        actionRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(0, dp(1), 0, 0) }
        when (phase) {
            Phase.CALL -> {
                actionRow.addView(button("叫地主") { if (turn == 0) resolveCall(0, true) })
                actionRow.addView(button("不叫") { if (turn == 0) resolveCall(0, false) })
                actionRow.addView(button("换手好牌") { if (turn == 0) newRoundWithBomb() })
            }
            Phase.ROB -> {
                actionRow.addView(button("抢地主") { if (turn == 0) resolveRob(0, true) })
                actionRow.addView(button("不抢") { if (turn == 0) resolveRob(0, false) })
                actionRow.addView(button("换手好牌") { if (turn == 0) newRoundWithBomb() })
            }
            Phase.CONFIRM -> {
                if (caller == 0) {
                    actionRow.addView(button("继续当地主") { confirmCaller(true) })
                    actionRow.addView(button("不当地主") { confirmCaller(false) })
                } else actionRow.addView(makeText("等待 ${names[caller]} 最后确认…", 12f, Color.YELLOW))
            }
            Phase.PLAY -> {
                actionRow.addView(button("出牌") { if (turn == 0) userPlay() })
                if (lastMove != null && lastPlayer != 0) actionRow.addView(button("不出") { if (turn == 0) pass(0) })
                if (!laiPiUsed) actionRow.addView(button("赖个小皮") { useLaiPi() }.apply { isEnabled = turn == 0 })
                actionRow.addView(button("清空") { selected.clear(); render() })
                actionRow.addView(button("记牌器") { showCounter() })
            }
            Phase.FINISHED -> actionRow.addView(button("重新开局") { newRound() })
        }
        if (phase != Phase.FINISHED) actionRow.addView(button("理牌") { organizeSelected() })
        if (phase != Phase.FINISHED) actionRow.addView(button("重开") { newRound() })
        root.addView(actionRow)
        renderHistory()
    }

    // 只重绘手牌区域，不重建整张牌桌，避免出牌记录和中间区域闪烁。
    private fun refreshHandOnly() {
        if (!::handRow.isInitialized || isFinishing) return
        renderHandCards()
    }

    private fun renderHandCards() {
        if (!::handRow.isInitialized) return
        handRow.removeAllViews()
        val displayHand = displayedUserHand()
        displayHand.forEachIndexed { idx, card ->
            val pile = pileFor(card)
            val pileColor = pile?.let { pileColors[(it.id - 1) % pileColors.size] }
            val view = cardView(card, card in selected, dp(48), dp(68), onClick = null, pileColor = pileColor)
            view.setOnTouchListener { _, event ->
                when (event.actionMasked) {
                    android.view.MotionEvent.ACTION_DOWN -> {
                        handScrollView.requestDisallowInterceptTouchEvent(true)
                        handDragging = true
                        dragVisited.clear()
                        dragVisited.add(idx)
                        toggleHandCardSelection(card, displayHand)
                        updateHandCardVisuals(displayHand)
                        true
                    }
                    android.view.MotionEvent.ACTION_MOVE -> {
                        if (handDragging) {
                            val loc = IntArray(2); handRow.getLocationOnScreen(loc)
                            val x = event.rawX - loc[0]
                            val hit = (0 until handRow.childCount).minByOrNull { i ->
                                val child = handRow.getChildAt(i)
                                kotlin.math.abs(x - (child.left + child.right) / 2f)
                            }
                            if (hit != null && dragVisited.add(hit)) {
                                displayHand.getOrNull(hit)?.let { toggleHandCardSelection(it, displayHand) }
                                updateHandCardVisuals(displayHand)
                            }
                        }
                        true
                    }
                    android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                        handDragging = false
                        handScrollView.requestDisallowInterceptTouchEvent(false)
                        true
                    }
                    else -> true
                }
            }
            handRow.addView(view)
        }
    }

    private fun updateHandCardVisuals(displayHand: List<Card>) {
        for (i in 0 until handRow.childCount) {
            val child = handRow.getChildAt(i)
            val card = displayHand.getOrNull(i) ?: continue
            val pile = pileFor(card)
            val pileColor = pile?.let { pileColors[(it.id - 1) % pileColors.size] }
            child.translationY = if (card in selected) -dp(10).toFloat() else 0f
            child.background = bg(Color.rgb(250, 249, 243),
                if (card in selected) Color.rgb(255, 188, 37) else pileColor ?: Color.rgb(190, 199, 202))
        }
    }

    private fun playerPanel(p: Int): View {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            background = bg(if (turn == p) Color.rgb(34, 91, 76) else Color.argb(65, 0, 0, 0), if (turn == p) Color.rgb(255, 211, 79) else Color.argb(70, 255, 255, 255))
            setPadding(dp(3), dp(2), dp(3), dp(2))
        }
        panel.addView(makeText(if (landlord == p) "♛ 地主" else if (landlord >= 0) "农民" else "玩家", 10f, Color.rgb(247, 216, 125), true))
        panel.addView(makeText(if (p == 1) "🐼" else "🦊", 25f))
        panel.addView(makeText(names[p], 12f, Color.WHITE, true))
        panel.addView(makeText("剩余 ${hands[p].size} 张", 11f, Color.rgb(236, 244, 237)))
        panel.addView(makeText("${money[p]} 分", 9f, Color.rgb(242, 220, 153)))
        val bid = bidLabels[p]
        if (bid != null && phase != Phase.PLAY && phase != Phase.FINISHED) {
            panel.addView(makeText(bid, 11f, Color.YELLOW, true))
        }
        return panel
    }

    private fun cardBack(w: Int, h: Int): View = View(this).apply {
        background = GradientDrawable().apply {
            setColor(Color.rgb(38, 82, 126)); cornerRadius = dp(4).toFloat(); setStroke(dp(1), Color.rgb(204, 220, 226))
        }
        layoutParams = LinearLayout.LayoutParams(w, h).apply { leftMargin = dp(2); rightMargin = dp(2) }
    }

    private fun cardView(card: Card, isSelected: Boolean, w: Int, h: Int,
                         overlap: Boolean = true, onClick: (() -> Unit)? = null,
                         pileColor: Int? = null): View {
        val color = if (card.red) Color.rgb(196, 31, 43) else Color.rgb(28, 35, 42)
        val view = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            background = bg(Color.rgb(250, 249, 243),
                if (isSelected) Color.rgb(255, 188, 37) else pileColor ?: Color.rgb(190, 199, 202))
            setPadding(dp(2), dp(2), dp(2), dp(1))
            translationY = if (isSelected) -dp(10).toFloat() else 0f
            if (onClick != null) setOnClickListener { onClick() }
        }
        view.addView(makeText(card.label(), if (card.rank >= 17) 9f else 15f, color, true), LinearLayout.LayoutParams(-1, dp(22)))
        view.addView(makeText(if (card.rank >= 17) "★" else card.suit, if (card.rank >= 17) 12f else 18f, color, true), LinearLayout.LayoutParams(-1, 0, 1f))
        view.layoutParams = LinearLayout.LayoutParams(w, h).apply {
            rightMargin = if (overlap) -dp(16) else dp(2)
            leftMargin = dp(1); bottomMargin = dp(2)
        }
        return view
    }

    private fun renderHistory() {
        tableHistory.removeAllViews()
        if (history.isEmpty()) {
            tableHistory.addView(makeText(if (phase == Phase.PLAY) "等待出牌…" else "等待叫牌完成…", 13f, Color.rgb(224, 235, 230)))
            return
        }
        history.forEachIndexed { index, entry ->
            val player = entry.player
            val move = entry.move
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(3), dp(2), dp(3), dp(2))
                minimumHeight = dp(62)
                background = if (index % 2 == 0) bg(Color.argb(35, 255, 255, 255)) else bg(Color.argb(12, 0, 0, 0))
            }
            row.addView(makeText("${index + 1}. ${names[player]}\n${move?.title ?: "不出（过）"}", 10f,
                if (player == 0) Color.rgb(255, 224, 133) else Color.WHITE, true),
                LinearLayout.LayoutParams(dp(76), -2))
            if (move == null) {
                row.addView(makeText("过", 18f, Color.rgb(255, 210, 110), true), LinearLayout.LayoutParams(0, dp(48), 1f))
                tableHistory.addView(row, LinearLayout.LayoutParams(-1, dp(62)))
                return@forEachIndexed
            }
            val cards = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                clipChildren = false
                clipToPadding = false
            }
            move.cards.sortedWith(cardComparator).forEach { c ->
                cards.addView(cardView(c, false, dp(29), dp(41), overlap = false))
            }
            val cardScroll = HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = true
                clipChildren = false
                clipToPadding = false
                addView(cards)
            }
            row.addView(cardScroll, LinearLayout.LayoutParams(0, dp(54), 1f))
            tableHistory.addView(row, LinearLayout.LayoutParams(-1, dp(62)))
        }
        tableHistory.post { (tableHistory.parent as? ScrollView)?.fullScroll(View.FOCUS_DOWN) }
    }

    private fun resolveCall(player: Int, yes: Boolean) {
        if (phase != Phase.CALL || player != turn) return
        bidLabels[player] = if (yes) "叫地主" else "不叫"
        if (yes) {
            caller = player
            robOrder = listOf((player + 2) % 3, (player + 1) % 3)
            robIndex = 0; lastRobber = -1; robCount = 0
            phase = Phase.ROB; turn = robOrder[0]
        } else {
            callAttempts++
            if (callAttempts >= 3) {
                render()
                val currentRound = roundSerial
                window.decorView.postDelayed({ if (currentRound == roundSerial && !isFinishing) newRound() }, 900)
                return
            }
            turn = (player + 2) % 3
        }
        render(); scheduleAi()
    }

    private fun resolveRob(player: Int, yes: Boolean) {
        if (phase != Phase.ROB || player != turn) return
        bidLabels[player] = if (yes) "抢地主" else "不抢"
        if (yes) { lastRobber = player; robCount++; multiplier *= 2; multiplierEvents.add("${names[player]}抢地主 ×2"); toast("${names[player]}抢地主，当前${multiplier}倍") }
        robIndex++
        if (robIndex < robOrder.size) {
            turn = robOrder[robIndex]
        } else if (robCount == 0) {
            finishBidding(caller)
            return
        } else {
            phase = Phase.CONFIRM; turn = caller
        }
        render(); scheduleAi()
    }

    private fun confirmCaller(keep: Boolean) {
        if (phase != Phase.CONFIRM || turn != caller) return
        bidLabels[caller] = if (keep) "确定地主" else "放弃地主"
        finishBidding(if (keep) caller else lastRobber)
    }

    private fun finishBidding(winner: Int) {
        landlord = winner
        hands[landlord].addAll(bottom)
        hands[landlord].sortWith(cardComparator)
        applyBottomMultipliers()
        phase = Phase.PLAY
        turn = landlord
        bidLabels.fill(null)
        render(); scheduleAi()
    }

    private fun aiCallOrRob() {
        val player = turn
        val hasKing = hands[player].any { it.rank == 17 || it.rank == 18 }
        when (phase) {
            Phase.CALL -> resolveCall(player, hasKing)
            Phase.ROB -> resolveRob(player, hasKing)
            Phase.CONFIRM -> confirmCaller(hasKing)
            Phase.PLAY -> aiPlay()
            else -> Unit
        }
    }

    private fun scheduleAi() {
        if (turn == 0 || phase == Phase.FINISHED || aiScheduled) return
        aiScheduled = true
        val currentRound = roundSerial
        val delay = Random.nextLong(1100, 1901)
        window.decorView.postDelayed({
            if (currentRound != roundSerial || isFinishing) return@postDelayed
            aiScheduled = false
            if (turn != 0 && phase != Phase.FINISHED) aiCallOrRob()
        }, delay)
    }

    private fun userPlay() {
        val display = displayedUserHand()
        val cards = selected.filter { it in display }
        val move = Rules.classify(cards, true, true) ?: run { toast("牌型不合法"); return }
        if (!Rules.beats(move, lastMove)) { toast("你的牌不能大过上家"); return }
        applyMove(0, move)
    }

    // 每局一次：任意三张实际手牌临时作为杂花五十K使用。
    private fun useLaiPi() {
        if (phase != Phase.PLAY || turn != 0 || laiPiUsed) return
        val display = displayedUserHand()
        val cards = selected.filter { it in display }.distinct()
        if (cards.size != 3) { toast("请先选择恰好三张牌"); return }
        val virtualMove = Move(cards, 17, 1)
        if (!Rules.beats(virtualMove, lastMove)) { toast("这三张牌作为五十K仍然压不过上家"); return }
        laiPiUsed = true
        applyMove(0, virtualMove)
        toast("赖个小皮已使用")
    }

    private fun sameTeam(a: Int, b: Int): Boolean =
        a == b || (landlord >= 0 && (a == landlord) == (b == landlord))

    // 只根据自己手牌、公开出牌和公开剩余张数推断；不会读取队友或对手的隐藏手牌。
    private fun aiHandCost(cards: List<Card>): Double {
        if (cards.isEmpty()) return 0.0
        val counts = cards.groupingBy { it.rank }.eachCount()
        var cost = cards.size * 10.0
        counts.forEach { (rank, count) ->
            cost += when (count) {
                1 -> 5.0
                2 -> 1.2
                3 -> -1.0
                else -> -3.5
            }
            // 高点数单牌有控制价值，尽量留到关键时刻。
            if (count == 1) cost -= rank * 0.035
        }
        val singles = counts.filterValues { it >= 1 }.keys.sorted()
        var run = 1
        for (i in 1 until singles.size) {
            if (singles[i] == singles[i - 1] + 1 && singles[i] <= 14) run++
            else { if (run >= 5) cost -= (run - 4) * 1.8; run = 1 }
        }
        if (run >= 5) cost -= (run - 4) * 1.8
        val pairRanks = counts.filterValues { it >= 2 }.keys.sorted()
        run = 1
        for (i in 1 until pairRanks.size) {
            if (pairRanks[i] == pairRanks[i - 1] + 1 && pairRanks[i] <= 14) run++
            else { if (run >= 3) cost -= (run - 2) * 2.2; run = 1 }
        }
        if (run >= 3) cost -= (run - 2) * 2.2
        return cost
    }

    private fun aiSplitPenalty(before: List<Card>, after: List<Card>): Double {
        val old = before.groupingBy { it.rank }.eachCount()
        val now = after.groupingBy { it.rank }.eachCount()
        var penalty = 0.0
        old.forEach { (rank, count) ->
            val left = now[rank] ?: 0
            if (count >= 2 && left == 1) penalty += 7.0
            if (count >= 3 && left == 2) penalty += 2.5
            if (count == 4 && left == 3) penalty += 2.0
        }
        return penalty
    }

    // 估算一手牌被未知对手压制的风险。只使用自己手牌和公开已出牌，不读取任何隐藏手牌。
    private fun aiHigherCardRisk(move: Move, unseen: List<Card>): Double {
        val higher = when (move.type) {
            1 -> unseen.count { it.rank > move.power }
            2 -> unseen.groupingBy { it.rank }.eachCount().count { (rank, count) -> rank > move.power && count >= 2 }
            3 -> unseen.groupingBy { it.rank }.eachCount().count { (rank, count) -> rank > move.power && count >= 3 }
            12 -> unseen.groupingBy { it.rank }.eachCount().count { (rank, count) -> rank > move.power && count == 4 }
            15 -> {
                val fives = unseen.filter { it.rank == 5 }
                val tens = unseen.filter { it.rank == 10 }
                val kings = unseen.filter { it.rank == 13 }
                var stronger = 0
                for (five in fives) for (ten in tens) for (king in kings) {
                    val suits = listOf(five.suit, ten.suit, king.suit).distinct()
                    val power = if (suits.size != 1) 1 else when (suits.first()) {
                        "♠" -> 5; "♥" -> 4; "♣" -> 3; "♦" -> 2; else -> 1
                    }
                    if (power > move.power) stronger++
                }
                stronger
            }
            else -> 0
        }
        val divisor = when (move.type) { 1 -> 5.0; 2 -> 2.2; 3 -> 1.5; 12 -> 1.0; else -> 3.0 }
        return (higher / divisor).coerceAtMost(8.0)
    }

    private fun aiBombCost(move: Move, urgent: Boolean): Double = when (move.type) {
        // 仍然珍惜大炸弹，但不再把“保留炸弹”看得高于争取收益。
        16 -> if (urgent) 28.0 else 62.0
        13 -> if (urgent) 12.0 else 31.0
        12 -> if (urgent) 7.0 else 19.0
        15 -> if (urgent) 0.8 else 2.5
        else -> 0.0
    }

    // 炸弹不仅用于保命，也能主动提高本局倍数。只在压制对手时计入收益，避免炸队友。
    private fun aiMultiplierReward(move: Move, urgent: Boolean, canFinish: Boolean): Double {
        val base = when (move.type) {
            16 -> 70.0   // 超级五十K：×16
            13 -> 34.0   // 王炸：×4
            12 -> 14.0   // 四张炸弹：×2
            15 -> 11.0   // 五十K：×2
            else -> 0.0
        }
        if (base == 0.0) return 0.0
        val urgencyFactor = if (urgent || canFinish) 1.45 else 1.0
        val highMultiplierCaution = if (multiplier >= 8) 0.72 else 1.0
        return base * urgencyFactor * highMultiplierCaution
    }

    private fun aiPlay() {
        val player = turn
        val handSnapshot = hands[player].toList()
        val previousSnapshot = lastMove
        val lastPlayerSnapshot = lastPlayer
        val nextPlayer = (player + 2) % 3
        val previousPlayerCards = if (lastPlayerSnapshot in 0..2) hands[lastPlayerSnapshot].size else 17
        val nextPlayerCards = hands[nextPlayer].size // 公开剩余张数
        val previousIsTeammate = previousSnapshot != null && lastPlayerSnapshot >= 0 &&
            lastPlayerSnapshot != player && sameTeam(player, lastPlayerSnapshot)
        val nextIsTeammate = sameTeam(player, nextPlayer)
        val played = history.flatMap { it.move?.cards ?: emptyList() }
        val fullDeck = buildList {
            for (suit in listOf("♠", "♥", "♣", "♦")) for (rank in 3..15) add(Card(rank, suit))
            add(Card(17, "")); add(Card(18, ""))
        }
        val unseen = fullDeck.filterNot { it in handSnapshot || it in played }
        val handCostBefore = aiHandCost(handSnapshot)

        aiScheduled = true
        Thread {
            val all = Rules.candidates(handSnapshot, true, true)
            val legal = all.filter { Rules.beats(it, previousSnapshot) }
            val leading = previousSnapshot == null || lastPlayerSnapshot == player
            val opponentAboutToFinish = !nextIsTeammate && nextPlayerCards <= 2
            val opponentLeaderAboutToFinish = previousSnapshot != null &&
                lastPlayerSnapshot in 0..2 && !sameTeam(player, lastPlayerSnapshot) && previousPlayerCards <= 2
            val urgent = opponentAboutToFinish || opponentLeaderAboutToFinish

            val chosen: Move? = if (leading) {
                // 领出时优先减少整手牌的后续难度，而不是只追求一次出最多张。
                legal.minByOrNull { move ->
                    val left = handSnapshot.filterNot { it in move.cards }
                    val bombPenalty = aiBombCost(move, false)
                    val shapePenalty = when (move.type) {
                        1 -> 2.4
                        2 -> 1.0
                        3, 4, 5, 6, 7, 8, 9, 10, 11, 14 -> -1.8
                        else -> 0.0
                    }
                    val highCardCost = when (move.type) {
                        1 -> move.power * 0.07
                        2, 3 -> move.power * 0.035
                        else -> move.power * 0.012
                    }
                    val controlValue = if (move.type in 12..13) -3.0 else 0.0
                    aiHandCost(left) + aiSplitPenalty(handSnapshot, left) + bombPenalty +
                        shapePenalty + highCardCost + controlValue
                }
            } else {
                // 跟牌时把“过牌”也当作一个真实候选，与压队友、压对手的收益进行比较。
                val passScore = handCostBefore + when {
                    previousIsTeammate && !urgent -> -5.0 // 队友领牌且后手安全，优先把机会留给队友
                    previousIsTeammate && urgent -> 13.0  // 对手马上可能走完，不能无条件放行
                    nextIsTeammate && !opponentLeaderAboutToFinish -> -3.5 // 下家是队友，让队友有机会接管
                    opponentLeaderAboutToFinish -> 18.0
                    else -> 0.0
                }

                val scored = legal.map { move ->
                    val left = handSnapshot.filterNot { it in move.cards }
                    val split = aiSplitPenalty(handSnapshot, left)
                    val remaining = aiHandCost(left)
                    val risk = aiHigherCardRisk(move, unseen)
                    val highCardCost = when (move.type) {
                        1 -> move.power * 0.045
                        2, 3 -> move.power * 0.025
                        12, 13 -> move.power * 0.01
                        else -> move.power * 0.008
                    }
                    val canFinish = left.isEmpty()
                    val takesControl = if (canFinish) -1000.0 else -2.0
                    val blocksThreat = if (urgent) -16.0 else 0.0
                    val cutsOffTeammate = if (previousIsTeammate) 10.0 else 0.0
                    val letsTeammateRespond = if (nextIsTeammate && !urgent) 7.0 else 0.0
                    val bombPenalty = aiBombCost(move, urgent || canFinish)
                    val multiplierReward = if (previousIsTeammate) 0.0
                        else aiMultiplierReward(move, urgent, canFinish)
                    val value = remaining + split + risk + highCardCost + bombPenalty - multiplierReward +
                        takesControl + blocksThreat + cutsOffTeammate + letsTeammateRespond
                    move to value
                }

                val best = scored.minByOrNull { it.second }
                if (best == null || best.second >= passScore) {
                    null
                } else {
                    val improvement = passScore - best.second
                    // 不设“队友出牌绝不接”的硬规则；只在收益足够时截胡。
                    if (!urgent && !previousIsTeammate && improvement < 3.0) null
                    else best.first
                }
            }
            runOnUiThread {
                aiScheduled = false
                if (phase != Phase.PLAY || turn != player) return@runOnUiThread
                if (chosen == null) pass(player) else applyMove(player, chosen)
            }
        }.start()
    }

    private fun applyMove(player: Int, move: Move) {
        hands[player].removeAll(move.cards.toSet())
        if (player == 0) {
            handPiles.forEach { pile -> pile.cards.removeAll(move.cards.toSet()) }
            handPiles.removeAll { it.cards.isEmpty() }
        }
        history.add(HistoryEntry(player, move))
        lastMove = move; lastPlayer = player; passes = 0
        val multiplierEvent = when (move.type) {
            16 -> { multiplier *= 16; "超级五十K ×16".also { multiplierEvents.add(it) } }
            13 -> { multiplier *= 4; "王炸 ×4".also { multiplierEvents.add(it) } }
            12 -> { multiplier *= 2; "炸弹 ×2".also { multiplierEvents.add(it) } }
            15 -> { multiplier *= 2; "五十K ×2".also { multiplierEvents.add(it) } }
            17 -> { multiplier *= 2; "赖个小皮 ×2".also { multiplierEvents.add(it) } }
            else -> null
        }
        if (multiplierEvent != null) toast("${names[player]}打出${multiplierEvent}，当前${multiplier}倍")
        if (player == 0) selected.clear()
        if (hands[player].isEmpty()) { finish(player); return }
        turn = (player + 2) % 3 // 出牌方向：逆时针
        render(); scheduleAi()
    }

    private fun pass(player: Int) {
        if (phase != Phase.PLAY || player != turn) return
        if (lastMove == null || lastPlayer == player) { toast("拿到牌权必须出牌，不能不出"); return }
        history.add(HistoryEntry(player, null))
        passes++
        if (passes >= 2) {
            turn = lastPlayer; lastMove = null; passes = 0
        } else turn = (player + 2) % 3
        render(); scheduleAi()
    }

    private fun finish(winner: Int) {
        phase = Phase.FINISHED
        finished = true
        val before = money.copyOf()
        val landlordWon = winner == landlord
        val landlordPlayed = history.count { it.player == landlord && it.move != null }
        val farmersPlayed = (0..2).filter { it != landlord }.sumOf { farmer ->
            history.count { it.player == farmer && it.move != null }
        }
        val spring = landlordWon && farmersPlayed == 0
        val antiSpring = !landlordWon && landlordPlayed == 1
        if (spring || antiSpring) { multiplier *= 2; multiplierEvents.add(if (spring) "春天 ×2" else "反春 ×2") }
        val amount = baseScore * multiplier
        val roundDelta = IntArray(3)
        if (landlordWon) {
            roundDelta[landlord] = amount * 2
            for (p in 0..2) if (p != landlord) roundDelta[p] = -amount
        } else {
            roundDelta[landlord] = -amount * 2
            for (p in 0..2) if (p != landlord) roundDelta[p] = amount
        }
        for (p in 0..2) money[p] += roundDelta[p]
        val refill = IntArray(3)
        for (p in 1..2) {
            if (money[p] <= 0) {
                money[p] += 10000
                refill[p] = 10000
            }
        }
        // 先完成牌桌界面刷新，再叠加特效；否则异步 render() 可能覆盖刚添加的动画层。
        render()
        if (spring || antiSpring) {
            val effectLabel = if (spring) "春天！ ×2" else "反春！ ×2"
            window.decorView.post {
                if (!isFinishing) {
                    showSpringEffect(effectLabel) {
                        showSettlement(winner, amount, before, roundDelta, refill)
                    }
                }
            }
        } else {
            showSettlement(winner, amount, before, roundDelta, refill)
        }
    }

    private fun showSpringEffect(label: String, onFinished: () -> Unit) {
        val effect = TextView(this).apply {
            text = label
            textSize = 42f
            setTextColor(Color.rgb(255, 225, 90))
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = bg(Color.argb(235, 8, 48, 42), Color.rgb(255, 205, 65))
            alpha = 0f
            scaleX = 0.55f
            scaleY = 0.55f
            elevation = dp(20).toFloat()
            setPadding(dp(36), dp(18), dp(36), dp(18))
        }
        val overlay = FrameLayout(this).apply {
            setBackgroundColor(Color.argb(145, 0, 0, 0))
            addView(effect, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        }
        addContentView(overlay, ViewGroup.LayoutParams(-1, -1))
        val anim = AnimatorSet().apply {
            playTogether(
                ObjectAnimator.ofFloat(effect, View.ALPHA, 0f, 1f, 1f, 0f).setDuration(950),
                ObjectAnimator.ofFloat(effect, View.SCALE_X, 0.55f, 1.12f, 1f, 1.18f).setDuration(950),
                ObjectAnimator.ofFloat(effect, View.SCALE_Y, 0.55f, 1.12f, 1f, 1.18f).setDuration(950)
            )
            interpolator = DecelerateInterpolator()
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    (overlay.parent as? android.view.ViewGroup)?.removeView(overlay)
                    onFinished()
                }
            })
        }
        anim.start()
    }

    private fun applyBottomMultipliers() {
        if (bottomMultiplierApplied) return
        bottomMultiplierApplied = true
        if (bottom.size != 3) return
        val values = bottom.map { card -> when (card.rank) { 14 -> 1; 15 -> 2; 11 -> 11; 12 -> 12; 13 -> 13; else -> card.rank } }
        val sorted = values.sorted()
        val isFiftyK = bottom.map { it.rank }.toSet() == setOf(5, 10, 13)
        val sameSuit = bottom.map { it.suit }.distinct().size == 1 && bottom.none { it.rank >= 17 }
        val consecutive = sorted[1] == sorted[0] + 1 && sorted[2] == sorted[1] + 1
        if (isFiftyK) {
            val factor = if (sameSuit) 3 else 2
            multiplier *= factor
            multiplierEvents.add("底牌：${if (sameSuit) "同花五十K" else "五十K"} ×$factor")
        } else if (consecutive) {
            val factor = if (sameSuit) 3 else 2
            multiplier *= factor
            multiplierEvents.add("底牌：${if (sameSuit) "同花顺" else "三张连续点数"} ×$factor")
        } else if (sameSuit) {
            multiplier *= 2
            multiplierEvents.add("底牌：三张同花 ×2")
        }
        if (bottom.map { it.rank }.distinct().size == 1) {
            multiplier *= 2
            multiplierEvents.add("底牌：三张相同点数 ×2")
        }
        val kings = bottom.count { it.rank == 17 || it.rank == 18 }
        if (kings > 0) {
            val factor = 1 shl kings
            multiplier *= factor
            multiplierEvents.add("底牌：${if (kings == 1) "一个王" else "两个王"} ×$factor")
        }
    }

    private fun showSettlement(winner: Int, amount: Int, before: IntArray,
                               roundDelta: IntArray, refill: IntArray) {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(8))
            background = bg(Color.rgb(8, 56, 50), Color.rgb(190, 160, 80))
        }
        panel.addView(makeText(if (winner == landlord) "地主获胜" else "农民获胜", 23f,
            Color.rgb(255, 215, 90), true), LinearLayout.LayoutParams(-1, dp(42)))
        panel.addView(makeText("地主：${names[landlord]}    本局倍数：${multiplier}倍    底分：${baseScore}",
            14f, Color.WHITE, true), LinearLayout.LayoutParams(-1, dp(34)))
        if (multiplierEvents.isNotEmpty()) {
            panel.addView(makeText("倍数明细：${multiplierEvents.joinToString("、")}", 10f, Color.rgb(255, 220, 135)), LinearLayout.LayoutParams(-1, -2))
        }
        panel.addView(makeText("本局结算金额：${amount}分（地主一方合计承担/获得 ${amount * 2} 分）",
            12f, Color.rgb(225, 235, 228)), LinearLayout.LayoutParams(-1, dp(30)))
        panel.addView(makeText("玩家        本局输赢        结算前资金        结算后资金", 11f,
            Color.rgb(255, 220, 135), true), LinearLayout.LayoutParams(-1, dp(30)))
        for (p in 0..2) {
            val delta = roundDelta[p]
            val deltaText = if (delta >= 0) "+$delta" else delta.toString()
            val finalText = money[p].toString()
            val role = if (p == landlord) "地主" else "农民"
            val line = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(4), dp(3), dp(4), dp(3))
                background = bg(if (p == winner) Color.argb(55, 255, 210, 80) else Color.argb(25, 255, 255, 255))
            }
            line.addView(makeText("${names[p]}($role)", 11f, Color.WHITE, true), LinearLayout.LayoutParams(0, dp(34), 1.15f))
            line.addView(makeText("$deltaText 分", 11f,
                if (delta >= 0) Color.rgb(125, 235, 160) else Color.rgb(255, 130, 130), true),
                LinearLayout.LayoutParams(0, dp(34), 1f))
            line.addView(makeText(before[p].toString(), 10f, Color.WHITE), LinearLayout.LayoutParams(0, dp(34), 1f))
            line.addView(makeText(finalText, 10f, Color.WHITE, true), LinearLayout.LayoutParams(0, dp(34), 1f))
            panel.addView(line, LinearLayout.LayoutParams(-1, dp(40)))
            if (refill[p] > 0) {
                panel.addView(makeText("${names[p]} 资金不足，系统补充 ${refill[p]} 分", 10f,
                    Color.rgb(255, 210, 120)), LinearLayout.LayoutParams(-1, dp(22)))
            }
        }
        panel.addView(makeText("本局胜方：${if (winner == landlord) "地主方" else "农民方"}（${names[winner]}率先出完手牌）",
            11f, Color.rgb(225, 235, 228)), LinearLayout.LayoutParams(-1, dp(30)))
        val scroll = ScrollView(this).apply { isFillViewport = true; addView(panel) }
        AlertDialog.Builder(this)
            .setTitle("牌局结算")
            .setView(scroll)
            .setCancelable(false)
            .setPositiveButton("再来一局") { _, _ -> newRound() }
            .setNegativeButton("返回桌面") { _, _ -> showRemainingHands() }
            .show()
    }

    private fun showRemainingHands() {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setBackgroundColor(Color.rgb(18, 49, 45))
        }
        for (p in 0..2) {
            val role = if (p == landlord) "地主" else "农民"
            content.addView(makeText("${names[p]}（$role）· 剩余 ${hands[p].size} 张",
                14f, Color.rgb(255, 210, 110), true), LinearLayout.LayoutParams(-1, dp(30)))
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                clipChildren = false
                clipToPadding = false
            }
            hands[p].sortedWith(cardComparator).forEach { card ->
                row.addView(cardView(card, false, dp(38), dp(54), overlap = false),
                    LinearLayout.LayoutParams(dp(40), dp(56)).apply { rightMargin = dp(2) })
            }
            if (hands[p].isEmpty()) {
                content.addView(makeText("已出完手牌", 12f, Color.WHITE), LinearLayout.LayoutParams(-1, dp(30)))
            } else {
                val cardScroll = HorizontalScrollView(this).apply {
                    isHorizontalScrollBarEnabled = true
                    clipChildren = false
                    clipToPadding = false
                    addView(row)
                }
                content.addView(cardScroll, LinearLayout.LayoutParams(-1, dp(62)))
            }
            content.addView(View(this), LinearLayout.LayoutParams(-1, dp(10)))
        }
        val scroll = ScrollView(this).apply { isFillViewport = true; addView(content) }
        val dialog = AlertDialog.Builder(this)
            .setTitle("本局剩余手牌公开")
            .setView(scroll)
            .setPositiveButton("返回桌面", null)
            .create()
        dialog.setOnShowListener {
            dialog.window?.setBackgroundDrawableResource(android.R.color.background_dark)
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(Color.rgb(0, 150, 130))
        }
        dialog.show()
    }

    private fun showCounter() {
        val ranks = (3..15).toList() + listOf(17, 18)
        val played = history.flatMap { it.move?.cards ?: emptyList() }
        // 54 张牌扣除自己的当前手牌和所有已公开打出的牌，显示其余玩家尚未打出的牌。
        // 此结果只在用户点击记牌器时计算，不传给 AI 决策。
        val fullDeck = buildList {
            for (suit in listOf("♠", "♥", "♣", "♦")) for (rank in 3..15) add(Card(rank, suit))
            add(Card(17, "")); add(Card(18, ""))
        }
        val remaining = fullDeck.filterNot { it in hands[0] || it in played }
        val message = ranks.reversed().joinToString("\n") { rank ->
            val label = when (rank) { 15 -> "2"; 18 -> "大王"; 17 -> "小王"; 14 -> "A"; 13 -> "K"; 12 -> "Q"; 11 -> "J"; else -> rank.toString() }
            "$label：${remaining.count { it.rank == rank }} / ${if (rank >= 17) 1 else 4}"
        }
        AlertDialog.Builder(this).setTitle("记牌器（其他玩家未出 / 总数）").setMessage(message).setPositiveButton("关闭", null).show()
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
}
