package com.joebywan.daybook

import com.joebywan.daybook.core.Difficulty
import com.joebywan.daybook.core.LevelBoard
import com.joebywan.daybook.core.LevelSpread
import com.joebywan.daybook.core.Levels
import org.junit.Assert.assertFalse
import com.joebywan.daybook.core.SeedHash
import com.joebywan.daybook.core.LevelSwap
import com.joebywan.daybook.core.PuzzleRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The level plan (`core/Levels.kt`). The curve, the window and the pool are written out here rather than read
 * from [Levels], so a change there that quietly loosens its own rule cannot pass.
 */
class LevelsTest {

    /**
     * The pool levels shipped with, copied (Lamps came after). Appending to [Levels.POOL] is fine; anything else changes
     * opened levels. The pins below are at this size: every level opened with it keeps planning exactly so.
     */
    private val pinnedPool = listOf(
        "sudoku", "kings", "mambo", "pipes", "shikaku", "mosaic", "sets", "atoms", "snap", "lits",
        "tower", "words", "nonogram", "inequality", "chess", "tents", "regions", "cages", "target",
        "cipher", "wordwheel", "tally", "sand", "pointers", "dominoes",
    )

    /** Deal 2's gentlest-first order, copied: `PuzzleOrder.GENTLEST` on 2026-10-25. It must never change. */
    private val pinnedGentle = listOf(
        "pointers", "pipes", "snap", "sudoku", "words", "sand", "wordwheel", "target", "nonogram", "kings",
        "mambo", "mosaic", "sets", "tower", "inequality", "tents", "regions",
        "tally", "shikaku", "atoms", "lits", "chess", "cages", "cipher", "dominoes",
    )

    /** The deals dealt from decks from level 1. Deal 3 plans levels 1-100 by difficulty instead (its own tests below). */
    private val deals = 1..2

    /** Every puzzle deal 3 ranks, copied: its levels 1-100 draw on these 31. */
    private val ranked = pinnedPool + listOf("mines", "lamps", "codeword", "pearls", "whoswho", "mini")

    /** Puzzles that do not exist yet, appended to see what a bigger pool does. */
    private val future = pinnedPool + (1..35).map { "future$it" }

    private fun ids(plan: List<LevelBoard>) = plan.map { it.puzzleId }

    @Test
    fun `the pool starts with today's list and holds every registered puzzle`() {
        assertEquals(pinnedPool, Levels.POOL.take(pinnedPool.size))
        assertEquals(Levels.POOL.size, Levels.POOL.toSet().size)
        val missing = PuzzleRegistry.all.map { it.id }.filter { it !in Levels.POOL }
        assertTrue("not in Levels.POOL: $missing", missing.isEmpty())
    }

    @Test
    fun `levels 1 to 5 use only puzzles with a walkthrough`() {
        for (deal in deals) {
            val starters = (1..5).flatMap { ids(Levels.plan(it, Levels.POOL.size, deal)) }
            for (id in starters + Levels.POOL.take(Levels.STARTER)) {
                assertTrue("$id has no walkthrough", PuzzleRegistry.byId(id)!!.tutorial.isNotEmpty())
            }
            assertEquals("deal $deal: levels 1-5 deal the starter puzzles once each", Levels.POOL.take(Levels.STARTER).sorted(), starters.sorted())
        }
        for (id in (1..5).flatMap { ids(Levels.plan(it, Levels.POOL.size, 3)) }) {
            assertTrue("$id has no walkthrough", PuzzleRegistry.byId(id)!!.tutorial.isNotEmpty())
        }
    }

    @Test
    fun `deal 2 is frozen and deals the gentlest first`() {
        assertEquals(pinnedGentle, Levels.GENTLE)
        assertEquals(Levels.POOL.take(Levels.STARTER).sorted(), pinnedGentle.sorted())
        fun level(n: Int) = ids(Levels.plan(n, Levels.POOL.size, 2))
        assertEquals("levels 1-2 are the gentlest ten", pinnedGentle.take(10).toSet(), (level(1) + level(2)).toSet())
        assertTrue("level 3 is from the gentlest 17", level(3).all { pinnedGentle.indexOf(it) < 17 })
    }

    /** Pinned at [pinnedPool]'s size: a plan is a function of the pool size, and a puzzle appended later opens new levels at its own. */
    @Test
    fun `the plans of levels 1 to 50 are pinned for each deal`() {
        // Pinned at the pool of 25: a level opened then keeps that plan however the pool grows (the test below).
        fun got(deal: Int) = (1..50).map { n -> Levels.plan(n, pinnedPool.size, deal).joinToString(" ") { "${it.puzzleId}/${it.difficulty.name[0]}" } }
        assertEquals(GOLDEN, got(1))
        assertEquals(GOLDEN_2, got(2))
        assertEquals(3, Levels.LATEST)
        assertEquals("the default is the latest deal", Levels.plan(7, Levels.POOL.size, Levels.LATEST), Levels.plan(7))
        assertEquals(
            listOf(-3215747372223080039L, 6085545774054540416L, -4480082772839746525L, -8359627411479413995L, 7328236594175289981L),
            Levels.plan(1, pinnedPool.size, 1).map { it.seed },
        )
        assertEquals(
            listOf(7688255564085075123L, -4094480006933299752L, -224227637783284087L, -7924503025723838927L, 6766780658332473636L),
            Levels.plan(500, pinnedPool.size, 1).map { it.seed },
        )
    }

    @Test
    fun `appending to the pool never changes a plan at an older pool size`() {
        for (deal in deals) for (n in 1..500) {
            val today = Levels.plan(n, pinnedPool.size, deal)
            assertEquals("level $n", today, Levels.plan(n, future.take(pinnedPool.size), deal))
            assertEquals("level $n", today, Levels.plan(n, Levels.POOL.take(pinnedPool.size), deal))
        }
    }

    @Test
    fun `every level is five different puzzles and none from the level before`() {
        for (deal in deals) for (size in pinnedPool.size..future.size) {
            val pool = future.take(size)
            var before = emptyList<String>()
            for (n in 1..500) {
                val now = ids(Levels.plan(n, pool, deal))
                assertEquals("pool $size level $n: $now", Levels.SIZE, now.toSet().size)
                assertTrue("pool $size level $n repeats ${now.intersect(before.toSet())}", now.none { it in before })
                assertTrue(now.all { it in pool })
                before = now
            }
        }
    }

    @Test
    fun `tiers follow the curve for levels 1 to 500`() {
        fun curve(n: Int): Triple<Int, Int, Int> = when (n) {
            in 1..5 -> Triple(5, 0, 0)
            in 6..15 -> Triple(4, 1, 0)
            in 16..30 -> Triple(3, 2, 0)
            in 31..50 -> Triple(2, 2, 1)
            in 51..80 -> Triple(1, 3, 1)
            else -> Triple(0, 3, 2)
        }
        for (deal in Levels.LATEST downTo 1) for (n in (if (deal == 3) 101 else 1)..500) {
            val tiers = Levels.plan(n, Levels.POOL.size, deal).map { it.difficulty }
            val got = Triple(tiers.count { it == Difficulty.STANDARD }, tiers.count { it == Difficulty.HARD }, tiers.count { it == Difficulty.EXPERT })
            assertEquals("deal $deal level $n", curve(n), got)
        }
    }

    @Test
    fun `every puzzle appears in any ten levels in a row`() {
        for (deal in deals) {
            val plans = (1..510).map { ids(Levels.plan(it, pinnedPool.size, deal)) }
            for (start in 0..500) {
                val seen = plans.subList(start, start + 10).flatten().toSet()
                assertEquals("levels ${start + 1}-${start + 10} miss ${pinnedPool - seen}", pinnedPool.toSet(), seen)
            }
            // A bigger pool stretches the window to about 2 * size / 5 levels (see Levels).
            for (size in listOf(26, 30, 40, 60)) {
                val pool = future.take(size)
                val window = (2 * size + Levels.SIZE - 1) / Levels.SIZE + 1
                val big = (1..300 + window).map { ids(Levels.plan(it, pool, deal)) }
                for (start in 5..300) {
                    val seen = big.subList(start, start + window).flatten().toSet()
                    assertEquals("pool $size, $window levels from ${start + 1}", pool.toSet(), seen)
                }
            }
        }
    }

    @Test
    fun `seeds are the level's own and never a daily board of the same puzzle and tier`() {
        val daily = HashSet<Long>()
        for (id in pinnedPool) for (tier in Difficulty.entries) for (d in 0 until 365) {
            daily += daySeed(d, id, tier)
        }
        val boards = (1..365).flatMap { Levels.plan(it) }
        assertTrue(boards.none { it.seed in daily })
        assertEquals("level seeds are all different", boards.size, boards.map { it.seed }.toSet().size)
    }

    @Test
    fun `a plan is cheap at level 500`() {
        repeat(1000) { Levels.plan(500 + it) } // warm up
        val began = System.nanoTime()
        repeat(10_000) { Levels.plan(1 + it % 1000) }
        val micros = (System.nanoTime() - began) / 10_000 / 1000.0
        println("Levels.plan: $micros us a plan")
        assertTrue("a plan took $micros us", micros < 1000)
    }

    @Test
    fun `the summary names the tiers`() {
        fun of(vararg t: Difficulty) = Levels.summary(t.map { LevelBoard("x", it, 0L) })
        val (s, h, e) = Difficulty.entries
        assertEquals("All Standard", of(s, s, s, s, s))
        assertEquals("Mostly Standard, one Hard", of(s, h, s, s, s))
        assertEquals("Mostly Standard, two Hard", of(h, s, s, h, s))
        assertEquals("Two Standard, two Hard, one Expert", of(e, s, h, s, h))
        assertEquals("Mostly Hard, one Standard, one Expert", of(h, s, h, e, h))
        assertEquals("Mostly Hard, two Expert", of(h, e, h, e, h))
        assertEquals("Mostly Hard, one Standard, one Expert", Levels.summary(Levels.plan(60, pinnedPool.size, 1)))
    }

    /** Deal 3's learning order, copied: `PuzzleOrder.GENTLEST` on 2026-10-26. It must never change. */
    private val pinnedLearn = listOf(
        "pointers", "pipes", "snap", "sudoku", "words", "sand", "wordwheel", "mini", "target", "nonogram", "mines",
        "kings", "mambo", "mosaic", "sets", "inequality", "tents", "lamps", "regions", "tally",
        "shikaku", "atoms", "lits", "chess", "cages", "cipher", "dominoes", "codeword", "pearls", "whoswho", "tower",
    )

    /** Deal 3's pool, and that pool with puzzles that do not exist yet appended. */
    private val future3 = ranked + (1..35).map { "future$it" }

    @Test
    fun `deal 3's plans are pinned`() {
        fun got(levels: IntRange) = levels.map { n -> Levels.plan(n, ranked, 3).joinToString(" ") { "${it.puzzleId}/${it.difficulty.name[0]}" } }
        assertEquals(GOLDEN_3, got(1..50))
        assertEquals(GOLDEN_3_TURN, got(98..103))
        assertEquals(Levels.plan(40, ranked.size, 3), Levels.plan(40, ranked, 3))
    }

    @Test
    fun `deal 3 keeps every level five puzzles, none from the level before, at any later pool size`() {
        for (size in ranked.size..future3.size) {
            val pool = future3.take(size)
            var before = emptyList<String>()
            for (n in 1..400) {
                val plan = Levels.plan(n, pool, 3)
                if (n <= Levels.SPREAD_LEVELS) assertEquals("pool $size level $n", Levels.plan(n, ranked, 3), plan)
                val now = ids(plan)
                assertEquals("pool $size level $n: $now", Levels.SIZE, now.toSet().size)
                assertTrue("pool $size level $n repeats ${now.intersect(before.toSet())}", now.none { it in before })
                assertTrue(now.all { it in pool })
                before = now
            }
        }
    }

    /** Levels 1-100 of deal 3, read against the measured scores (`LevelSpread`, generated; `docs/LEVELS_SPEC.md`). */
    @Test
    fun `deal 3 rises smoothly, mixes tiers and brings every puzzle in early`() {
        val levels = (1..100).map { Levels.plan(it, ranked, 3) }
        val score = { b: LevelBoard -> LevelSpread.SCORE.getValue(b.puzzleId)[b.difficulty.ordinal] }
        val mean = levels.map { l -> l.sumOf(score) / 5.0 }
        val lo = pinnedLearn.take(5).sumOf { LevelSpread.SCORE.getValue(it)[0] } / 5.0
        val hi = LevelSpread.SCORE.values.map { it[2] }.sortedDescending().take(5).sum() / 5.0
        for ((i, m) in mean.withIndex()) {
            val target = lo + (hi - lo) * i / 99.0
            assertTrue("level ${i + 1}: mean $m, target $target", kotlin.math.abs(m - target) < 100)
        }
        val tens = mean.chunked(10).map { it.average() }
        assertTrue("ten-level means rise: $tens", tens.zipWithNext().all { (a, b) -> b > a + 25 })
        val mixed = levels.count { l -> l.map { it.difficulty }.toSet().size > 1 }
        assertTrue("levels mixing tiers: $mixed", mixed >= 20)
        assertEquals(pinnedLearn, Levels.LEARN)
        assertEquals(ranked.sorted(), pinnedLearn.sorted())
        for (n in 1..5) for (b in levels[n - 1]) {
            assertTrue("level $n: ${b.puzzleId} is not among the 15 quickest to learn", b.puzzleId in pinnedLearn.take(15))
            assertEquals("level $n: ${b.puzzleId}", Difficulty.STANDARD, b.difficulty)
        }
        val first = ranked.associateWith { id -> levels.indexOfFirst { l -> l.any { it.puzzleId == id } } + 1 }
        assertTrue("every puzzle by level 15: $first", first.values.all { it in 1..15 })
        for (id in ranked) {
            val at = levels.indices.filter { n -> levels[n].any { it.puzzleId == id } }
            val gap = (at + 100).zipWithNext().maxOf { (a, b) -> b - a }
            assertTrue("$id is away $gap levels in a row", gap <= 15)
        }
        // After the spread, the decks: every puzzle in about 2 * poolSize / 5 levels, as deals 1 and 2.
        val window = (2 * ranked.size + Levels.SIZE - 1) / Levels.SIZE + 1
        val after = (101..400 + window).map { ids(Levels.plan(it, ranked, 3)) }
        for (start in 0..300) assertEquals("levels ${start + 101}+", ranked.toSet(), after.subList(start, start + window).flatten().toSet())
    }

    private companion object {
        val GOLDEN_3 = listOf(
            "pointers/S target/S pipes/S sudoku/S wordwheel/S",
            "kings/S sand/S snap/S nonogram/S words/S",
            "target/S pipes/S sudoku/S mambo/S wordwheel/S",
            "kings/S sand/S snap/S nonogram/S mini/S",
            "sets/S target/S sudoku/S wordwheel/S words/S",
            "mines/S pipes/S mambo/S nonogram/S mini/S",
            "mosaic/S target/S sudoku/S wordwheel/S words/S",
            "tents/S inequality/S mambo/S nonogram/S mini/S",
            "lamps/S tally/S regions/S wordwheel/S words/S",
            "atoms/S shikaku/S pipes/S sudoku/S mambo/S",
            "chess/S lits/S nonogram/S cages/S words/S",
            "cipher/S dominoes/S wordwheel/S mini/S pointers/H",
            "codeword/S pipes/S sudoku/S shikaku/H tents/H",
            "whoswho/S pearls/S nonogram/S words/S atoms/H",
            "target/S mambo/S cages/S tower/S chess/H",
            "sets/S pipes/S wordwheel/S cipher/H pointers/H",
            "sand/S snap/S mini/S atoms/H shikaku/H",
            "pearls/S mambo/S tower/S dominoes/H codeword/H",
            "sets/S nonogram/S words/S pointers/H kings/H",
            "wordwheel/S cages/S chess/H mini/S target/H",
            "pipes/S sudoku/S atoms/H cipher/H mines/H",
            "regions/S mambo/S shikaku/H dominoes/H mosaic/H",
            "nonogram/S wordwheel/S tower/S pointers/H inequality/H",
            "pearls/S words/S chess/H lamps/H tally/H",
            "cages/S mini/S atoms/H cipher/H shikaku/H",
            "regions/S dominoes/H codeword/H tents/H lits/H",
            "mambo/S tower/S mines/H sets/H target/H",
            "words/S chess/H shikaku/H pointers/H kings/H",
            "nonogram/S mini/S atoms/H sand/H whoswho/H",
            "cages/S cipher/H dominoes/H codeword/H tents/H",
            "tower/S chess/H mines/H sets/H sudoku/H",
            "words/S shikaku/H target/H kings/H snap/H",
            "mini/S pointers/H sand/H lits/H whoswho/H",
            "tower/S cipher/H dominoes/H sudoku/H tally/H",
            "chess/H codeword/H mines/H sets/H lamps/H",
            "atoms/H shikaku/H pointers/H tents/H pipes/H",
            "mini/S target/H kings/H lits/H mosaic/H",
            "chess/H cipher/H sand/H inequality/H wordwheel/H",
            "shikaku/H dominoes/H mines/H sets/H pearls/H",
            "codeword/H tents/H snap/H whoswho/H mosaic/H",
            "cipher/H pointers/H target/H sudoku/H regions/H",
            "atoms/H lits/H lamps/H tally/H mambo/H",
            "sets/H kings/H sand/H pipes/H pearls/H",
            "codeword/H mines/H whoswho/H inequality/H nonogram/H",
            "tents/H snap/H mosaic/H wordwheel/H cages/H",
            "target/H lits/H lamps/H pipes/H mini/H",
            "sand/H sudoku/H tally/H words/H tower/H",
            "snap/H whoswho/H inequality/H pearls/H regions/H",
            "kings/H mosaic/H mambo/H cages/H nonogram/H",
            "dominoes/H sets/H wordwheel/H mini/H chess/E",
        )

        /** Levels 98-103: the spread's end, then deck 1 on the curve. */
        val GOLDEN_3_TURN = listOf(
            "target/E cipher/E inequality/E cages/E mini/E",
            "sand/E wordwheel/E tally/E whoswho/E regions/E",
            "sets/E words/E tower/E lamps/E pearls/E",
            "sand/E regions/H mosaic/H pointers/E tally/H",
            "pearls/E words/H tents/H nonogram/H sets/E",
            "codeword/E tower/E snap/H whoswho/H cages/H",
        )


        /**
         * Deal 2: levels 1-5 differ. Deck 1 on is shuffled as in deal 1 and its repair reads deck 0's last ten, which
         * could differ; today neither deal's tail clashes with deck 1's start, so levels 6 on are deal 1's.
         */
        val GOLDEN_2 by lazy {
            listOf(
                "kings/S sudoku/S nonogram/S words/S snap/S",
                "pointers/S pipes/S target/S sand/S wordwheel/S",
                "tents/S tower/S sets/S regions/S mambo/S",
                "dominoes/S shikaku/S tally/S lits/S inequality/S",
                "mosaic/S chess/S cages/S cipher/S atoms/S",
            ) + GOLDEN.drop(5)
        }

        val GOLDEN = listOf(
            "tower/S snap/S regions/S sets/S nonogram/S",
            "sand/S chess/S lits/S sudoku/S dominoes/S",
            "shikaku/S cipher/S cages/S words/S wordwheel/S",
            "mambo/S mosaic/S tally/S kings/S inequality/S",
            "tents/S pipes/S target/S atoms/S pointers/S",
            "kings/H wordwheel/S snap/S sets/S mambo/S",
            "tower/S words/S sudoku/S pipes/S cipher/H",
            "tally/S pointers/S tents/H lits/S nonogram/S",
            "cages/S sand/H dominoes/S mosaic/S target/S",
            "atoms/S shikaku/S inequality/S regions/S chess/H",
            "nonogram/S words/S mambo/S lits/H mosaic/S",
            "atoms/S snap/S sets/H target/S cages/S",
            "tower/S kings/H tents/S tally/S dominoes/S",
            "shikaku/S wordwheel/S inequality/S pipes/H cipher/S",
            "sand/S pointers/S sudoku/H regions/S chess/S",
            "tents/H kings/H wordwheel/S pipes/S atoms/S",
            "sets/S sudoku/S lits/H mambo/S mosaic/H",
            "cages/S target/H nonogram/S cipher/H snap/S",
            "sand/S tally/S dominoes/H words/S chess/H",
            "shikaku/S regions/H tower/S inequality/H pointers/S",
            "cipher/S sudoku/H lits/S tents/H wordwheel/S",
            "words/S shikaku/S nonogram/H target/S pointers/H",
            "regions/S sand/H inequality/S chess/S dominoes/H",
            "mambo/S sets/H snap/H pipes/S mosaic/S",
            "atoms/H tally/S cages/S kings/S tower/H",
            "chess/S target/H nonogram/S wordwheel/S snap/H",
            "pipes/S mambo/S cipher/S kings/H tally/H",
            "pointers/H mosaic/S atoms/S cages/H sand/S",
            "words/H lits/S tower/H dominoes/S shikaku/S",
            "tents/H sudoku/S sets/S regions/S inequality/H",
            "lits/H cipher/E mambo/S sand/H tally/S",
            "sudoku/H sets/H inequality/S atoms/E tents/S",
            "target/S nonogram/H pipes/S mosaic/E dominoes/H",
            "snap/S regions/H chess/H wordwheel/E pointers/S",
            "shikaku/S words/H kings/E tower/S cages/H",
            "target/S tents/H atoms/E sets/S cipher/H",
            "regions/H nonogram/H tower/S shikaku/E pointers/S",
            "mambo/S kings/E sudoku/S inequality/H cages/H",
            "dominoes/H words/E sand/H pipes/S mosaic/S",
            "tally/S chess/E wordwheel/H snap/S lits/H",
            "sudoku/H shikaku/E dominoes/H inequality/S tents/S",
            "chess/H wordwheel/E cages/H words/S mosaic/S",
            "tally/H pointers/S target/S regions/H pipes/E",
            "snap/E tower/H mambo/S sets/H atoms/S",
            "kings/S cipher/H nonogram/H lits/E sand/S",
            "mosaic/S cages/H inequality/H target/S chess/E",
            "kings/S sand/H nonogram/H snap/S cipher/E",
            "tally/E dominoes/S words/H mambo/S lits/H",
            "tower/S pipes/H atoms/E tents/S wordwheel/H",
            "regions/H shikaku/S sets/E sudoku/S pointers/H",
        )
    }

    // Leaving puzzles out (issue #613): a swap laid over a plan, never part of it.

    private fun board(id: String, tier: Difficulty, level: Int = 7) = LevelBoard(id, tier, SeedHash.level(level, id, tier))

    private fun swappedIds(boards: List<LevelBoard>, leftOut: Set<String>, pool: List<String> = Levels.POOL) =
        Levels.swapped(7, boards, Levels.swapsFor(boards, leftOut, pool)).map { it.puzzleId to it.difficulty }

    /** Scores copied by hand from `LevelSpread` for the boards these examples turn on; a regenerated table must fail here, not pass quietly. */
    @Test
    fun `a left-out board gives way to the nearest score, worked by hand`() {
        val level = listOf(board("target", Difficulty.STANDARD), board("kings", Difficulty.HARD), board("mambo", Difficulty.EXPERT), board("atoms", Difficulty.STANDARD), board("lits", Difficulty.HARD))
        // Target Standard is 221. Nearest: sets Standard 215 (6 away), then pipes Standard 228 (7).
        assertEquals("sets" to Difficulty.STANDARD, swappedIds(level, setOf("target"))[0])
        assertEquals("pipes" to Difficulty.STANDARD, swappedIds(level, setOf("target", "sets"))[0])
        // The rest of the level is untouched, in place.
        assertEquals(level.drop(1).map { it.puzzleId to it.difficulty }, swappedIds(level, setOf("target")).drop(1))
        // Shikaku Standard is 136: pointers Standard 138 (2). Without pointers, tents and Who's Who Standard are both
        // 132 (4): the earlier in the pool, tents.
        val shikaku = listOf(board("shikaku", Difficulty.STANDARD)) + level.drop(1)
        assertEquals("pointers" to Difficulty.STANDARD, swappedIds(shikaku, setOf("shikaku"))[0])
        assertEquals("tents" to Difficulty.STANDARD, swappedIds(shikaku, setOf("shikaku", "pointers"))[0])
        // Never a higher tier: mini Standard is 364 and chess Hard 350 is nearest (14), but the replacement is tower Standard 333 (31).
        val mini = listOf(board("mini", Difficulty.STANDARD)) + level.drop(1)
        assertEquals("tower" to Difficulty.STANDARD, swappedIds(mini, setOf("mini"))[0])
        // A lower tier may be nearer: chess Expert is 642, mini Hard 634 (8), ahead of every Expert (the next gentlest is pointers, 718).
        val chess = listOf(board("chess", Difficulty.EXPERT)) + level.drop(1)
        assertEquals("mini" to Difficulty.HARD, swappedIds(chess, setOf("chess"))[0])
        // A replacement already in the level is never taken: with sets in the level, target goes to pipes.
        val withSets = listOf(level[0], board("sets", Difficulty.HARD)) + level.drop(2)
        assertEquals("pipes" to Difficulty.STANDARD, swappedIds(withSets, setOf("target"))[0])
        // Two left out in one level get two different replacements.
        val two = swappedIds(listOf(board("target", Difficulty.STANDARD), board("sets", Difficulty.STANDARD)) + level.drop(2), setOf("target", "sets"))
        // Target takes pipes (228, 7 away), so sets (215) takes the next nearest to itself: snap 209 (6), ahead of sand 206 (9).
        assertEquals(listOf("pipes", "snap"), two.take(2).map { it.first })
    }

    @Test
    fun `a puzzle with no score keeps its tier and takes the first unscored puzzle, else the first of the pool`() {
        val level = listOf(board("loop", Difficulty.HARD), board("sudoku", Difficulty.STANDARD), board("kings", Difficulty.HARD), board("mambo", Difficulty.EXPERT), board("atoms", Difficulty.STANDARD))
        assertEquals("hexwords" to Difficulty.HARD, swappedIds(level, setOf("loop"))[0])
        assertEquals("dwindle" to Difficulty.HARD, swappedIds(level, setOf("loop", "hexwords"))[0])
        // No unscored puzzle left: the first of the pool not in the level.
        val unscored = Levels.POOL.drop(ranked.size).toSet()
        assertEquals("pipes" to Difficulty.HARD, swappedIds(level, unscored)[0])
        // A scored board with only unscored candidates keeps its tier too.
        assertEquals("hexwords" to Difficulty.STANDARD, swappedIds(level, ranked.toSet() - setOf("kings", "mambo", "atoms"))[1])
        // Nothing to take its place: the board stays.
        assertEquals(level.map { it.puzzleId }, swappedIds(level, Levels.POOL.toSet()).map { it.first })
    }

    @Test
    fun `a swapped level never holds a left-out puzzle or the same puzzle twice, and is the same every time`() {
        val lists = listOf(
            setOf("target"), setOf("target", "sudoku"), Levels.POOL.filterIndexed { i, _ -> i % 3 == 0 }.toSet(),
            Levels.POOL.drop(5).take(Levels.POOL.size - Levels.MIN_IN).toSet(), Levels.POOL.takeLast(Levels.POOL.size - Levels.MIN_IN).toSet(),
        )
        for (deal in 1..Levels.LATEST) for (level in (1..130) + listOf(500, 9_999)) {
            val plan = Levels.plan(level, Levels.POOL.size, deal)
            assertTrue("nothing left out, nothing swapped", Levels.swapsFor(plan, emptySet(), Levels.POOL).isEmpty())
            assertEquals(plan, Levels.swapped(level, plan, emptyList()))
            for (out in lists) {
                val swaps = Levels.swapsFor(plan, out, Levels.POOL)
                val got = Levels.swapped(level, plan, swaps)
                assertTrue("deal $deal level $level: ${ids(got)}", ids(got).none { it in out })
                assertEquals("deal $deal level $level: ${ids(got)}", Levels.SIZE, ids(got).toSet().size)
                assertTrue(ids(got).all { it in Levels.POOL })
                for (b in got) assertEquals(SeedHash.level(level, b.puzzleId, b.difficulty), b.seed)
                assertEquals("boards not left out stay where they were", plan.filter { it.puzzleId !in out }, got.filter { it in plan })
                // The same from a set built in another order, and through the stored text.
                assertEquals(swaps, Levels.swapsFor(plan, out.toList().reversed().toSet(), Levels.POOL))
                assertEquals(swaps, LevelSwap.decodeAll(swaps.joinToString(",") { it.encode() }))
                // A board solved already is kept, whatever the list says.
                val kept = plan.first().puzzleId
                assertEquals(kept, Levels.swapped(level, plan, Levels.swapsFor(plan, out, Levels.POOL, setOf(kept))).first().puzzleId)
            }
        }
    }

    @Test
    fun `no swap ever raises a board's tier`() {
        val lists = listOf(
            setOf("target"), setOf("mini"), setOf("target", "sudoku", "mini", "chess"), Levels.POOL.filterIndexed { i, _ -> i % 2 == 0 }.toSet(),
            Levels.POOL.filterIndexed { i, _ -> i % 3 != 0 }.toSet(), Levels.POOL.drop(5).take(Levels.POOL.size - Levels.MIN_IN).toSet(),
            Levels.POOL.takeLast(Levels.POOL.size - Levels.MIN_IN).toSet(),
        )
        var swaps = 0
        for (level in 1..Levels.SPREAD_LEVELS) {
            val plan = Levels.plan(level, Levels.POOL.size, 3)
            for (out in lists) for (s in Levels.swapsFor(plan, out, Levels.POOL)) {
                val was = plan.first { it.puzzleId == s.out }.difficulty
                assertTrue("level $level: ${s.out} $was gave way to ${s.id} ${s.tier}", s.tier <= was)
                swaps++
            }
        }
        assertTrue("the lists must bite: $swaps swaps", swaps > 500)
    }

    @Test
    fun `the floor keeps ten puzzles in`() {
        assertTrue(Levels.canLeaveOut(emptySet()))
        assertTrue(Levels.canLeaveOut(Levels.POOL.take(Levels.POOL.size - Levels.MIN_IN - 1).toSet()))
        assertFalse(Levels.canLeaveOut(Levels.POOL.take(Levels.POOL.size - Levels.MIN_IN).toSet()))
        assertTrue("an id the pool never held counts for nothing", Levels.canLeaveOut(setOf("gone", "also-gone")))
    }

    @Test
    fun `a swap round-trips its text and a bad one is dropped`() {
        assertEquals("cages>pipes:S", LevelSwap("cages", "pipes", Difficulty.STANDARD).encode())
        assertEquals(
            listOf(LevelSwap("cages", "pipes", Difficulty.STANDARD), LevelSwap("target", "snap", Difficulty.HARD), LevelSwap("mini", "chess", Difficulty.EXPERT)),
            LevelSwap.decodeAll("cages>pipes:S,target>snap:H,junk,mini>chess:E,cages>nowhere:S,cages>cages:S,kings>pipes:X,kings>pipes,>pipes:S,"),
        )
    }
}
