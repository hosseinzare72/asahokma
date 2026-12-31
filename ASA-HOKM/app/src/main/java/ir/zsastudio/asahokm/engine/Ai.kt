package ir.zsastudio.asahokm.engine

import kotlin.random.Random

/**
 * ASA HOKM — Android AI (5 levels). Port of shared-engine/ai.js.
 * Uses ONLY public information: own hand + played cards + hand sizes +
 * inferred voids. Level 4 (elite) Monte-Carlo samples hidden hands that are
 * consistent with public information and rolls out with the pro heuristic.
 * It never reads opponents' actual hands.
 */
object AiPlayer {
    val LEVEL_NAMES_FA = listOf("مبتدی", "معمولی", "حرفه‌ای", "استاد", "نخبه")
    private val RANDOM_RATE = listOf(0.75, 0.25, 0.08, 0.02, 0.0)
    private val NOISE = listOf(8.0, 5.0, 2.2, 0.9, 0.0)

    fun legalFromPublic(pub: GameState, seat: Int): List<String> {
        val hand = pub.hands[seat]
        val plays = pub.currentTrick?.plays ?: emptyList()
        if (plays.isEmpty()) return hand.toList()
        val led = suitOf(plays[0].cardId)
        val follow = hand.filter { suitOf(it) == led }
        return if (follow.isNotEmpty()) follow else hand.toList()
    }

    private fun playedCards(pub: GameState): Set<String> {
        val s = mutableSetOf<String>()
        for (t in pub.tricks) for (p in t.plays) s.add(p.cardId)
        pub.currentTrick?.plays?.forEach { s.add(it.cardId) }
        return s
    }

    private fun inferredVoids(pub: GameState): List<Set<Char>> {
        val voids = MutableList(4) { mutableSetOf<Char>() }
        for (t in pub.tricks) for (p in t.plays) if (suitOf(p.cardId) != t.ledSuit) voids[p.seat].add(t.ledSuit)
        return voids
    }

    private fun scoreMove(pub: GameState, seat: Int, cardId: String, level: Int): Double {
        val trump = pub.trumpSuit
        val suitCounts = mutableMapOf<Char, Int>()
        for (c in pub.hands[seat]) suitCounts[suitOf(c)] = (suitCounts[suitOf(c)] ?: 0) + 1
        var score = -valueOf(cardId) * 0.15
        val plays = pub.currentTrick?.plays ?: emptyList()
        val hand = pub.hands[seat]

        if (plays.isEmpty()) {
            val strongInSuit = hand.filter { suitOf(it) == suitOf(cardId) }.sumOf { valueOf(it) }
            score += strongInSuit * 0.35 + (suitCounts[suitOf(cardId)] ?: 0) * 2.2
            if (valueOf(cardId) == 14) score += 9
            if (valueOf(cardId) == 13) score += 5
            if (trump != null && suitOf(cardId) == trump) {
                val trumpCount = suitCounts[trump] ?: 0
                score += if (level >= 3) (trumpCount * 4 - (14 - valueOf(cardId))).toDouble() else -14.0
            } else score += if (level >= 2) 6.0 else 2.0
            if (valueOf(cardId) <= 5 && (suitCounts[suitOf(cardId)] ?: 0) == 1) score -= 8
            return score
        }

        val ledSuit = suitOf(plays[0].cardId)
        val currentWinner = trickWinnerSeat(plays, trump)!!
        val partnerWinning = currentWinner % 2 == seat % 2
        val trickIndex = pub.tricks.size
        val lateTrick = trickIndex >= 9
        val wouldWin = trickWinnerSeat(plays + Play(seat, cardId), trump) == seat

        if (partnerWinning) {
            score -= valueOf(cardId) * 0.5
            if (suitOf(cardId) == trump) score -= 30
            if (suitOf(cardId) != ledSuit) score += (4 - (suitCounts[suitOf(cardId)] ?: 0)) * 2.0
            return score
        }
        if (wouldWin) {
            score += 42.0
            if (lateTrick) score += 14.0
            if (suitOf(cardId) == trump && ledSuit != trump) score -= 10
            score -= valueOf(cardId) * 0.9
            val counts = mutableListOf(0, 0)
            for (t in pub.tricks) counts[t.winnerTeam]++
            if (counts[1 - (seat % 2)] == 0 && trickIndex >= 5) score += 25
            return score
        }
        score -= valueOf(cardId) * 0.45
        if (suitOf(cardId) == trump) score -= 34
        if (suitOf(cardId) != ledSuit) score += (4 - (suitCounts[suitOf(cardId)] ?: 0)) * 2.4
        if (valueOf(cardId) == 14 && suitOf(cardId) != trump) score -= 12
        return score
    }

    private fun masterAdjustment(pub: GameState, seat: Int, cardId: String): Double {
        val played = playedCards(pub)
        var remainingInSuit = 0
        for (s in SUITS) for (r in RANKS) {
            val id = "$r${s.id}"
            if (s.id == suitOf(cardId) && id !in played && id !in pub.hands[seat]) remainingInSuit++
        }
        var adj = 0.0
        val plays = pub.currentTrick?.plays ?: emptyList()
        if (plays.isNotEmpty()) {
            val winnerSeat = trickWinnerSeat(plays, pub.trumpSuit)!!
            val winCard = plays.first { it.seat == winnerSeat }.cardId
            if (suitOf(winCard) == suitOf(cardId) && remainingInSuit == 0 && valueOf(cardId) > valueOf(winCard)) adj -= 6
            val myTrumps = pub.hands[seat].count { suitOf(it) == pub.trumpSuit }
            if (suitOf(cardId) == pub.trumpSuit && myTrumps == 1 && pub.tricks.size < 9) adj -= 10
        } else {
            val voids = inferredVoids(pub)
            val opponentsVoid = (0..3).count { it != seat && it % 2 != seat % 2 && suitOf(cardId) in voids[it] }
            adj -= opponentsVoid * 4
        }
        return adj
    }

    private fun heuristicChoose(pub: GameState, seat: Int, legal: List<String>, level: Int): String {
        var best = legal[0]; var bestScore = Double.NEGATIVE_INFINITY
        for (c in legal) {
            val s = scoreMove(pub, seat, c, level)
            if (s > bestScore) { bestScore = s; best = c }
        }
        return best
    }

    fun chooseCard(pub: GameState, seat: Int, level: Int, rng: Random = Random.Default): String? {
        val legal = legalFromPublic(pub, seat)
        if (legal.isEmpty()) return null
        if (legal.size == 1) return legal[0]
        val lv = level.coerceIn(0, 4)
        if (lv == 4) return eliteChoose(pub, seat, legal, rng)
        if (rng.nextDouble() < RANDOM_RATE[lv]) return legal[rng.nextInt(legal.size)]
        var best = legal[0]; var bestScore = Double.NEGATIVE_INFINITY
        for (c in legal) {
            var s = scoreMove(pub, seat, c, lv) + (rng.nextDouble() * 2 - 1) * NOISE[lv]
            if (lv >= 3) s += masterAdjustment(pub, seat, c)
            if (s > bestScore) { bestScore = s; best = c }
        }
        return best
    }

    private fun eliteChoose(pub: GameState, seat: Int, legal: List<String>, rng: Random): String {
        val played = playedCards(pub)
        val own = pub.hands[seat].toSet()
        val unknown = createDeck().filter { it !in own && it !in played }
        val sizes = (pub.handCountsView ?: pub.hands.map { it.size }).mapIndexed { i, n -> if (i == seat) 0 else n }
        val voids = inferredVoids(pub)
        val inPlayCount = sizes.sum()
        val sims = if (inPlayCount > 24) 14 else 36
        val wins = legal.associateWith { 0.0 }.toMutableMap()

        repeat(sims) {
            var pool = unknown.toMutableList()
            val sampled: MutableList<MutableList<String>> = MutableList(4) { mutableListOf() }
            sampled[seat] = pub.hands[seat].toMutableList()
            for (s in 0..3) {
                if (s == seat) continue
                var need = sizes[s]
                val allowed = pool.filter { suitOf(it) !in voids[s] }.shuffled(rng)
                val take = allowed.take(need)
                sampled[s].addAll(take)
                pool = pool.filter { it !in take }.toMutableList()
                need -= take.size
                if (need > 0) {
                    val rest = pool.take(need)
                    sampled[s].addAll(rest)
                    pool = pool.filter { it !in rest }.toMutableList()
                }
            }
            for (cand in legal) {
                try {
                    val st = HokmGame.deepCopy(pub)
                    st.hands = sampled.map { it.toMutableList() }.toMutableList()
                    st.handCountsView = null
                    st.phase = "playing"
                    st.undealt = pool.toMutableList()
                    val g = HokmGame(st)
                    g.playCard(seat, cand)
                    var guard = 0
                    while (g.state.phase == "playing" && guard++ < 60) {
                        val cur = g.state.currentPlayer!!
                        val pub2 = g.publicStateFor(cur)
                        val lm = g.legalMoves(cur)
                        if (lm.isEmpty()) break
                        g.playCard(cur, heuristicChoose(pub2, cur, lm, 2))
                    }
                    val myTeam = seat % 2
                    val res = g.state.lastHandResult
                    val teamTricks = res?.tricks?.get(myTeam) ?: 0
                    val winner = g.state.winnerTeam ?: res?.winnerTeam
                    val value = (if (winner == myTeam) 2.0 else 0.0) + teamTricks * 0.01
                    wins[cand] = (wins[cand] ?: 0.0) + value
                } catch (e: Exception) {
                    // inconsistent sample; skip
                }
            }
        }
        return wins.maxByOrNull { it.value }?.key ?: legal[0]
    }

    fun chooseTrump(pub: GameState, seat: Int, level: Int, rng: Random = Random.Default): Char? {
        val hand = pub.hands[seat]
        val suits = hand.map { suitOf(it) }.distinct()
        if (suits.isEmpty()) return null
        val lv = level.coerceIn(0, 4)
        if (lv == 0 && rng.nextDouble() < 0.6) return suits[rng.nextInt(suits.size)]
        var best = suits[0]; var bestScore = Double.NEGATIVE_INFINITY
        val noise = listOf(16.0, 9.0, 4.0, 1.5, 0.5)[lv]
        for (s in suits) {
            val inSuit = hand.filter { suitOf(it) == s }
            var score = inSuit.size * 14.0 + inSuit.sumOf { valueOf(it) }
            if (inSuit.any { valueOf(it) == 14 }) score += 9
            if (inSuit.any { valueOf(it) == 13 }) score += 5
            score += (rng.nextDouble() * 2 - 1) * noise
            if (score > bestScore) { bestScore = score; best = s }
        }
        return best
    }
}
