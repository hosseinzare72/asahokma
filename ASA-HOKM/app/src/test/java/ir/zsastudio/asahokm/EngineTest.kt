package ir.zsastudio.asahokm

import ir.zsastudio.asahokm.engine.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class EngineTest {
    private fun players() = listOf(
        PlayerCfg("you", "شما", isHuman = true),
        PlayerCfg("a1", "AI1", isAI = true, aiLevel = 2),
        PlayerCfg("a2", "AI2", isAI = true, aiLevel = 2),
        PlayerCfg("a3", "AI3", isAI = true, aiLevel = 2),
    )

    private fun started(seed: String, hakem: Int = 0): HokmGame {
        val g = HokmGame(players(), Rules(firstHakemSeat = hakem))
        g.startMatch(seed)
        return g
    }

    private fun withTrump(seed: String): HokmGame {
        val g = started(seed)
        val h = g.state.hakemIndex
        g.selectTrump(h, suitOf(g.state.hands[h][0]))
        return g
    }

    private fun playOut(g: HokmGame, level: Int, seed: Int) {
        val rng = Random(seed)
        var guard = 0
        while (g.state.phase == "playing" && guard++ < 300) {
            val seat = g.state.currentPlayer!!
            val card = AiPlayer.chooseCard(g.publicStateFor(seat), seat, level, rng)!!
            g.playCard(seat, card)
        }
    }

    @Test fun deck52Unique() {
        val d = createDeck()
        assertEquals(52, d.size)
        assertEquals(52, d.toSet().size)
        for (s in SUITS) assertEquals(13, d.count { suitOf(it) == s.id })
    }

    @Test fun firstDealFiveEach() {
        val g = started("seed-a", hakem = 2)
        assertEquals("trump_selection", g.state.phase)
        assertEquals(2, g.state.hakemIndex)
        assertTrue(g.state.hands.all { it.size == 5 })
        assertEquals(32, g.state.undealt.size)
    }

    @Test fun onlyHakemSelectsTrumpFromFirstFive() {
        val g = started("seed-b")
        assertThrows(HokmException::class.java) { g.selectTrump(1, suitOf(g.state.hands[0][0])) }
        val missing = SUITS.map { it.id }.firstOrNull { s -> g.state.hands[0].none { suitOf(it) == s } }
        if (missing != null) assertThrows(HokmException::class.java) { g.selectTrump(0, missing) }
    }

    @Test fun afterTrump13EachAllUnique() {
        val g = withTrump("seed-c")
        val all = g.state.hands.flatten()
        assertEquals(52, all.size)
        assertEquals(52, all.toSet().size)
        assertEquals("playing", g.state.phase)
        assertEquals(g.state.hakemIndex, g.state.currentPlayer)
    }

    @Test fun followSuitEnforced() {
        val g = withTrump("seed-d")
        val leader = g.state.currentPlayer!!
        val ledCard = g.state.hands[leader][0]
        g.playCard(leader, ledCard)
        val next = g.state.currentPlayer!!
        val ledSuit = suitOf(ledCard)
        val legal = g.legalMoves(next)
        if (g.state.hands[next].any { suitOf(it) == ledSuit }) {
            assertTrue(legal.all { suitOf(it) == ledSuit })
        }
        val illegal = g.state.hands[next].firstOrNull { it !in legal }
        if (illegal != null) assertThrows(HokmException::class.java) { g.playCard(next, illegal) }
    }

    @Test fun outOfTurnRejected() {
        val g = withTrump("seed-e")
        val notTurn = (g.state.currentPlayer!! + 1) % 4
        assertThrows(HokmException::class.java) { g.playCard(notTurn, g.state.hands[notTurn][0]) }
    }

    @Test fun trickWinnerLogic() {
        val plays = listOf(Play(0, "KH"), Play(1, "AH"), Play(2, "2H"), Play(3, "QS"))
        assertEquals(1, trickWinnerSeat(plays, 'C'))
        assertEquals(3, trickWinnerSeat(plays, 'S'))
        val trumpBattle = listOf(Play(0, "9D"), Play(1, "AS"), Play(2, "KS"), Play(3, "AD"))
        assertEquals(1, trickWinnerSeat(trumpBattle, 'S'))
    }

    @Test fun fullHandAndScoring() {
        for (seed in listOf("s1", "s2", "s3", "s4", "s5")) {
            val g = withTrump(seed)
            playOut(g, 2, seed.length * 7)
            assertTrue(g.state.phase == "hand_complete" || g.state.phase == "match_complete")
            assertEquals(13, g.state.tricks.size)
            val r = g.state.lastHandResult!!
            assertEquals(13, r.tricks[0] + r.tricks[1])
            assertTrue(r.tricks[r.winnerTeam] >= 7)
            when (r.kind) {
                "normal" -> assertEquals(1, r.points)
                "kut_hakem" -> { assertEquals(0, r.tricks[1 - r.winnerTeam]); assertEquals(2, r.points) }
                "kut_against_hakem" -> { assertEquals(0, r.tricks[1 - r.winnerTeam]); assertEquals(3, r.points) }
            }
        }
    }

    @Test fun matchToTargetThenLocked() {
        val g = HokmGame(players(), Rules(targetScore = 3, firstHakemSeat = 0))
        g.startMatch("match-seed")
        val rng = Random(99)
        var guard = 0
        while (g.state.phase != "match_complete" && guard++ < 30) {
            when (g.state.phase) {
                "trump_selection" -> {
                    val h = g.state.hakemIndex
                    g.selectTrump(h, AiPlayer.chooseTrump(g.publicStateFor(h), h, 2, rng)!!)
                }
                "hand_complete" -> g.nextHand("match-seed-next-$guard")
                else -> playOut(g, 2, 1000 + guard)
            }
        }
        assertEquals("match_complete", g.state.phase)
        assertTrue(g.state.scores[g.state.winnerTeam!!] >= 3)
        assertThrows(HokmException::class.java) { g.playCard(0, "AS") }
    }

    @Test fun publicStateHidesOthers() {
        val g = withTrump("leak-seed")
        val pub = g.publicStateFor(0)
        assertTrue(pub.hands[0].isNotEmpty())
        for (i in 1..3) assertTrue(pub.hands[i].isEmpty())
        assertEquals("", pub.handSeed)
        assertEquals(g.state.hands[1].size, pub.handCountsView!![1])
    }

    @Test fun serializeRoundTrip() {
        val g = withTrump("save-seed")
        g.playCard(g.state.currentPlayer!!, g.legalMoves(g.state.currentPlayer!!)[0])
        val restored = HokmGame.fromJson(g.serialize())
        assertEquals(g.state.hands.map { it.toList() }, restored.state.hands.map { it.toList() })
        playOut(restored, 1, 3)
        assertEquals(13, restored.state.tricks.size)
    }

    @Test fun sameSeedSameDeal() {
        val a = withTrump("deterministic")
        val b = withTrump("deterministic")
        assertEquals(a.state.hands.map { it.toList() }, b.state.hands.map { it.toList() })
    }

    @Test fun allAiLevelsCompleteHandLegally() {
        for (level in 0..4) {
            val g = withTrump("ai-$level")
            val rng = Random(7)
            var guard = 0
            while (g.state.phase == "playing" && guard++ < 300) {
                val seat = g.state.currentPlayer!!
                val card = AiPlayer.chooseCard(g.publicStateFor(seat), seat, level, rng)!!
                assertTrue("level $level illegal $card", card in g.legalMoves(seat))
                g.playCard(seat, card)
            }
            assertEquals("level $level", 13, g.state.tricks.size)
        }
    }

    @Test fun aiTrumpFromFirstFive() {
        val rng = Random(1)
        repeat(30) { i ->
            val g = started("trump-$i", hakem = i % 4)
            val h = g.state.hakemIndex
            val suit = AiPlayer.chooseTrump(g.publicStateFor(h), h, i % 5, rng)!!
            assertTrue(g.state.hands[h].any { suitOf(it) == suit })
        }
    }
}
