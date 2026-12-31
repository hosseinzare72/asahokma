package ir.zsastudio.asahokm.engine

import com.google.gson.Gson
import kotlin.random.Random

/**
 * ASA HOKM — Kotlin rules engine (Android port of shared-engine/engine.js).
 * Ruleset v1 is identical to documentation/03-RULES.md. Pure JVM code:
 * no Android APIs, so it is fully unit-testable (see EngineTest).
 */

data class SuitDef(val id: Char, val symbol: String, val fa: String, val red: Boolean)

val SUITS = listOf(
    SuitDef('S', "♠", "پیک", false),
    SuitDef('H', "♥", "دل", true),
    SuitDef('D', "♦", "خشت", true),
    SuitDef('C', "♣", "گشنیز", false),
)
val SUIT_BY_ID: Map<Char, SuitDef> = SUITS.associateBy { it.id }
val RANKS = listOf("2", "3", "4", "5", "6", "7", "8", "9", "10", "J", "Q", "K", "A")
val RANK_VALUE: Map<String, Int> = RANKS.mapIndexed { i, r -> r to (i + 2) }.toMap()

fun rankOf(cardId: String): String = cardId.dropLast(1)
fun suitOf(cardId: String): Char = cardId.last()
fun valueOf(cardId: String): Int = RANK_VALUE.getValue(rankOf(cardId))
fun createDeck(): MutableList<String> {
    val deck = mutableListOf<String>()
    for (s in SUITS) for (r in RANKS) deck.add("$r${s.id}")
    return deck
}

fun seedFromString(str: String): Int {
    var h = 2166136261.toInt()
    for (c in str) { h = h xor c.code; h *= 16777619 }
    return h
}

fun shuffleDeck(deck: List<String>, rng: Random): MutableList<String> {
    val a = deck.toMutableList()
    for (i in a.size - 1 downTo 1) {
        val j = rng.nextInt(i + 1)
        val t = a[i]; a[i] = a[j]; a[j] = t
    }
    return a
}

fun sortHand(cards: List<String>, trumpSuit: Char?): List<String> {
    val order = if (trumpSuit != null) listOf(trumpSuit) + SUITS.map { it.id }.filter { it != trumpSuit }
                else SUITS.map { it.id }
    return cards.sortedWith(compareBy({ order.indexOf(suitOf(it)) }, { -valueOf(it) }))
}

data class Play(val seat: Int, val cardId: String)
data class CompletedTrick(val plays: List<Play>, val winnerSeat: Int, val winnerTeam: Int, val ledSuit: Char)
data class HandResult(val winnerTeam: Int, val points: Int, val kind: String, val tricks: List<Int>, val hakemIndex: Int, val trumpSuit: Char?)
data class PlayerCfg(val id: String, val name: String, val isHuman: Boolean = false, val isAI: Boolean = false, val aiLevel: Int = 2)
data class Rules(
    var targetScore: Int = 7,
    var normalPoints: Int = 1,
    var kutByHakemTeam: Int = 2,
    var kutAgainstHakemTeam: Int = 3,
    var hakemRotation: String = "nextPlayer", // nextPlayer | winnerTeam
    var firstHakemSeat: Int = -1,               // -1 = random from seed
)

class GameState {
    var phase: String = "trump_selection" // trump_selection | playing | hand_complete | match_complete
    var hakemIndex: Int = 0
    var trumpSuit: Char? = null
    var handNumber: Int = 1
    var scores: MutableList<Int> = mutableListOf(0, 0)
    var hands: MutableList<MutableList<String>> = MutableList(4) { mutableListOf() }
    var undealt: MutableList<String> = mutableListOf()
    var currentTrick: TrickState? = null
    var tricks: MutableList<CompletedTrick> = mutableListOf()
    var currentPlayer: Int? = null
    var lastHandResult: HandResult? = null
    var winnerTeam: Int? = null
    var rules: Rules = Rules()
    var players: MutableList<PlayerCfg> = mutableListOf()
    var matchId: String = "match"
    var seed: String = ""
    var handSeed: String = ""
    var historySize: Int = 0
    /** Only set on masked copies handed to AI / UI observers. */
    @Transient var handCountsView: MutableList<Int>? = null
}

class TrickState(var leader: Int) {
    var plays: MutableList<Play> = mutableListOf()
}

class HokmException(val code: String, message: String) : Exception(message)

fun trickWinnerSeat(plays: List<Play>, trumpSuit: Char?): Int? {
    if (plays.isEmpty()) return null
    val ledSuit = suitOf(plays[0].cardId)
    var best = plays[0]
    for (p in plays.drop(1)) {
        val cardTrump = trumpSuit != null && suitOf(p.cardId) == trumpSuit
        val bestTrump = trumpSuit != null && suitOf(best.cardId) == trumpSuit
        when {
            cardTrump && !bestTrump -> best = p
            !cardTrump && bestTrump -> { }
            cardTrump && bestTrump -> if (valueOf(p.cardId) > valueOf(best.cardId)) best = p
            suitOf(p.cardId) == ledSuit && suitOf(best.cardId) != ledSuit -> best = p
            suitOf(p.cardId) == ledSuit && suitOf(best.cardId) == ledSuit && valueOf(p.cardId) > valueOf(best.cardId) -> best = p
        }
    }
    return best.seat
}

class HokmGame(var state: GameState) {
    constructor(players: List<PlayerCfg>, rules: Rules = Rules(), matchId: String = "match-${System.currentTimeMillis()}") : this(GameState()) {
        state.players = players.toMutableList()
        state.rules = rules
        state.matchId = matchId
    }

    fun startMatch(seed: String) {
        state.seed = seed
        state.scores = mutableListOf(0, 0)
        state.handNumber = 1
        state.winnerTeam = null
        state.lastHandResult = null
        val rng = Random(seedFromString(seed))
        state.hakemIndex = if (state.rules.firstHakemSeat in 0..3) state.rules.firstHakemSeat else rng.nextInt(4)
        dealHand(seed)
    }

    private fun dealHand(baseSeed: String) {
        val st = state
        st.handSeed = "$baseSeed#hand${st.handNumber}"
        st.undealt = shuffleDeck(createDeck(), Random(seedFromString(st.handSeed)))
        st.hands = MutableList(4) { mutableListOf() }
        st.tricks = mutableListOf()
        st.currentTrick = null
        st.trumpSuit = null
        st.phase = "trump_selection"
        st.currentPlayer = st.hakemIndex
        // 5 cards each, one-by-one clockwise starting left of hakem.
        repeat(5) {
            for (k in 1..4) {
                val seat = (st.hakemIndex + k) % 4
                st.hands[seat].add(st.undealt.removeAt(st.undealt.size - 1))
            }
        }
        st.historySize++
    }

    fun selectTrump(seat: Int, suitId: Char) {
        val st = state
        if (st.phase != "trump_selection") throw HokmException("WRONG_PHASE", "خال حکم فقط در مرحله انتخاب حکم قابل تعیین است")
        if (seat != st.hakemIndex) throw HokmException("NOT_HAKEM", "فقط حاکم می‌تواند خال حکم را انتخاب کند")
        if (suitId !in SUIT_BY_ID) throw HokmException("BAD_SUIT", "خال نامعتبر است")
        if (st.hands[seat].none { suitOf(it) == suitId }) throw HokmException("SUIT_NOT_IN_HAND", "حاکم باید خالی را انتخاب کند که در پنج کارت اولش دارد")
        st.trumpSuit = suitId
        while (st.undealt.isNotEmpty()) {
            for (k in 1..4) {
                if (st.undealt.isEmpty()) break
                val s = (st.hakemIndex + k) % 4
                st.hands[s].add(st.undealt.removeAt(st.undealt.size - 1))
            }
        }
        st.hands = st.hands.map { sortHand(it, suitId).toMutableList() }.toMutableList()
        st.phase = "playing"
        st.currentTrick = TrickState(st.hakemIndex)
        st.currentPlayer = st.hakemIndex
        st.historySize++
    }

    fun legalMoves(seat: Int): List<String> {
        val st = state
        if (st.phase != "playing") return emptyList()
        val trick = st.currentTrick ?: return emptyList()
        val hand = st.hands[seat]
        if (trick.plays.isEmpty()) return hand.toList()
        val ledSuit = suitOf(trick.plays[0].cardId)
        val follow = hand.filter { suitOf(it) == ledSuit }
        return if (follow.isNotEmpty()) follow else hand.toList()
    }

    fun playCard(seat: Int, cardId: String) {
        val st = state
        if (st.phase != "playing") throw HokmException("WRONG_PHASE", "بازی در این مرحله انجام نمی‌شود")
        if (seat != st.currentPlayer) throw HokmException("NOT_YOUR_TURN", "نوبت این بازیکن نیست")
        if (cardId !in st.hands[seat]) throw HokmException("CARD_NOT_IN_HAND", "این کارت در دست بازیکن نیست")
        if (cardId !in legalMoves(seat)) throw HokmException("MUST_FOLLOW_SUIT", "باید از خال خواسته‌شده پیروی شود")
        st.hands[seat].remove(cardId)
        val trick = st.currentTrick!!
        trick.plays.add(Play(seat, cardId))
        st.historySize++
        if (trick.plays.size == 4) {
            val winnerSeat = trickWinnerSeat(trick.plays, st.trumpSuit)!!
            val winnerTeam = winnerSeat % 2
            st.tricks.add(CompletedTrick(trick.plays.toList(), winnerSeat, winnerTeam, suitOf(trick.plays[0].cardId)))
            if (st.tricks.size == 13) {
                finishHand()
            } else {
                st.currentTrick = TrickState(winnerSeat)
                st.currentPlayer = winnerSeat
            }
        } else {
            st.currentPlayer = (seat + 1) % 4
        }
    }

    private fun finishHand() {
        val st = state
        val counts = mutableListOf(0, 0)
        for (t in st.tricks) counts[t.winnerTeam]++
        val winnerTeam = if (counts[0] > counts[1]) 0 else 1
        val hakemTeam = st.hakemIndex % 2
        val loserTricks = counts[1 - winnerTeam]
        var points = st.rules.normalPoints
        var kind = "normal"
        if (loserTricks == 0) {
            kind = if (winnerTeam == hakemTeam) "kut_hakem" else "kut_against_hakem"
            points = if (winnerTeam == hakemTeam) st.rules.kutByHakemTeam else st.rules.kutAgainstHakemTeam
        }
        st.scores[winnerTeam] += points
        st.lastHandResult = HandResult(winnerTeam, points, kind, counts.toList(), st.hakemIndex, st.trumpSuit)
        st.currentTrick = null
        st.currentPlayer = null
        if (st.scores[winnerTeam] >= st.rules.targetScore) {
            st.phase = "match_complete"
            st.winnerTeam = winnerTeam
        } else {
            st.phase = "hand_complete"
        }
    }

    fun nextHand(newSeed: String) {
        val st = state
        if (st.phase != "hand_complete") throw HokmException("WRONG_PHASE", "دست بعدی فقط پس از پایان دست قبلی شروع می‌شود")
        val lastWinnerTeam = st.lastHandResult!!.winnerTeam
        if (st.rules.hakemRotation == "winnerTeam") {
            val hakemTeam = st.hakemIndex % 2
            st.hakemIndex = if (lastWinnerTeam == hakemTeam) st.hakemIndex else (st.hakemIndex + 1) % 4
        } else {
            st.hakemIndex = (st.hakemIndex + 1) % 4
        }
        st.handNumber++
        st.lastHandResult = null
        dealHand(newSeed)
    }

    fun tricksWon(): List<Int> {
        val c = mutableListOf(0, 0)
        for (t in state.tricks) c[t.winnerTeam]++
        return c
    }

    /** Deep copy where only [seat]'s hand is visible (AI / observer safety). */
    fun publicStateFor(seat: Int): GameState {
        val copy = deepCopy(state)
        copy.handCountsView = state.hands.map { it.size }.toMutableList()
        copy.hands = state.hands.mapIndexed { i, h -> if (i == seat) h.toMutableList() else mutableListOf() }.toMutableList()
        copy.undealtCountHidden()
        copy.seed = ""
        copy.handSeed = ""
        return copy
    }

    private fun GameState.undealtCountHidden() { undealt = mutableListOf() }

    fun serialize(): String = GsonInstance.toJson(state)
    fun deepCopyState(): GameState = deepCopy(state)

    companion object {
        val GsonInstance = Gson()
        fun deepCopy(st: GameState): GameState = GsonInstance.fromJson(GsonInstance.toJson(st), GameState::class.java)
        fun fromState(st: GameState): HokmGame = HokmGame(deepCopy(st))
        fun fromJson(json: String): HokmGame = HokmGame(GsonInstance.fromJson(json, GameState::class.java))
    }
}
