package com.example.doudizhu

import android.app.Activity
import android.app.AlertDialog
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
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
        14 -> "飞机不带翅膀"; else -> "牌型"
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
        if (n == 3 && counts.size == 1 && tripleBare) return Move(cards, 3, ranks[0])
        if (n == 4 && counts.size == 1) return Move(cards, 12, ranks[0])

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
            if (wingCount == 0 && airplaneBare) {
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
            candidate.type == 13 -> previous.type != 13
            previous.type == 13 -> false
            candidate.type == 12 -> previous.type != 12 || candidate.power > previous.power
            previous.type == 12 -> false
            else -> candidate.type == previous.type && candidate.cards.size == previous.cards.size && candidate.power > previous.power
        }}
}
