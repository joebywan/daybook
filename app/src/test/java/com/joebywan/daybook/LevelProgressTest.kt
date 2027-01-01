package com.joebywan.daybook

import com.joebywan.daybook.core.Levels
import com.joebywan.daybook.data.KeyValueStore
import com.joebywan.daybook.data.LevelProgress
import com.joebywan.daybook.data.LevelSolve
import com.joebywan.daybook.data.ProgressStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Where the player stands in the levels, derived from the `levels` and `level_solves` sets. */
class LevelProgressTest {

    /** Entries written as `"n|25"` are from before deal 2, so these default to deal 1. */
    private fun solves(level: Int, count: Int = Levels.SIZE, deal: Int = 1) =
        Levels.plan(level, 25, deal).take(count).map { LevelSolve(level, it.puzzleId, 60, 0).encode() }.toSet()

    @Test
    fun `a fresh install is on level 1 with nothing done`() {
        val p = LevelProgress.FRESH
        assertEquals(1, p.current)
        assertTrue(p.done.isEmpty())
        assertTrue(p.isUnlocked(1))
        assertFalse(p.isUnlocked(2))
        assertEquals(Levels.plan(1), p.plan(1))
    }

    @Test
    fun `in the middle of a level`() {
        val p = LevelProgress.of(setOf("1|25"), solves(1, 2))
        assertEquals(1, p.current)
        assertEquals(Levels.plan(1, 25, 1).take(2).map { it.puzzleId }.toSet(), p.solved(1))
        assertTrue(p.done.isEmpty())
    }

    @Test
    fun `a level just done opens the next`() {
        val p = LevelProgress.of(setOf("1|25"), solves(1))
        assertEquals(setOf(1), p.done)
        assertEquals(2, p.current)
        assertTrue(p.isUnlocked(1))
        assertTrue(p.isUnlocked(2))
        assertFalse(p.isUnlocked(3))
    }

    @Test
    fun `replaying a done level leaves the current level where it is`() {
        val p = LevelProgress.of(setOf("1|25", "2|25", "3|25"), solves(1) + solves(2) + solves(3, 1) + solves(1, 2))
        assertEquals(setOf(1, 2), p.done)
        assertEquals(3, p.current)
    }

    @Test
    fun `an opened level keeps its pool size and bad entries are skipped`() {
        val p = LevelProgress.of(setOf("4|25", "junk", "5|", "6|999", "x|25"), setOf("1|sudoku|x|0", "2|kings|5"))
        assertEquals(mapOf(4 to 25), p.opened)
        assertEquals(1, p.deal)
        assertEquals(25, p.poolSize(4))
        assertEquals(Levels.POOL.size, p.poolSize(9))
        assertTrue(p.solves.isEmpty())
        assertEquals(4, p.current)
    }

    @Test
    fun `an entry from before deal 2 plans with deal 1, a new one with its stored deal`() {
        val old = LevelProgress.of(setOf("1|25", "2|25"), emptySet())
        assertEquals(1, old.deal)
        assertEquals(Levels.plan(2, 25, 1), old.plan(2))
        assertEquals("a level not yet opened keeps the player's deal", Levels.plan(3, 25, 1), old.plan(3))
        val new = LevelProgress.of(setOf("1|25|2"), emptySet())
        assertEquals(2, new.deal)
        assertEquals(Levels.plan(1, 25, 2), new.plan(1))
        assertEquals(Levels.LATEST, LevelProgress.FRESH.deal)
        val bad = LevelProgress.of(setOf("1|25|9", "2|25|x", "3|25|2|1|1"), emptySet()) // four fields read since the swaps (issue #613); five do not
        assertTrue(bad.opened.isEmpty())
    }

    @Test
    fun `a solve round-trips its encoding`() {
        val s = LevelSolve(14, "kings", 125, 2)
        assertEquals("14|kings|125|2", s.encode())
        assertEquals(s, LevelSolve.decode(s.encode()))
    }

    private class MemoryStore : KeyValueStore {
        val sets = MutableStateFlow<Map<String, Set<String>>>(emptyMap())
        override fun stringSet(key: String): Flow<Set<String>> = sets.map { it[key].orEmpty() }
        override suspend fun updateStringSet(key: String, transform: (Set<String>) -> Set<String>) {
            sets.value = sets.value + (key to transform(sets.value[key].orEmpty()))
        }
        override fun string(key: String): Flow<String?> = MutableStateFlow(null)
        override suspend fun putString(key: String, value: String) = Unit
    }

    @Test
    fun `the store opens once and records a level's board once`() = runBlocking {
        val kv = MemoryStore()
        val store = ProgressStore(kv)
        assertEquals(Levels.plan(1, Levels.POOL.size, Levels.LATEST), store.openLevel(1))
        assertEquals(setOf("1|${Levels.POOL.size}|${Levels.LATEST}"), kv.sets.value["levels"])
        kv.sets.value = kv.sets.value + ("levels" to setOf("1|25")) // as if opened by an older build
        assertEquals(Levels.plan(1, 25, 1), store.openLevel(1))
        assertEquals(setOf("1|25"), kv.sets.value["levels"])
        val board = Levels.plan(1, 25, 1).first().puzzleId
        assertTrue(store.recordLevelSolve(LevelSolve(1, board, 40, 1)))
        assertFalse("a re-solve records nothing", store.recordLevelSolve(LevelSolve(1, board, 20, 0)))
        assertEquals(setOf("1|$board|40|1"), kv.sets.value["level_solves"])
        for (b in Levels.plan(1, 25, 1).drop(1)) store.recordLevelSolve(LevelSolve(1, b.puzzleId, 30, 0))
        val p = store.levelProgress.first()
        assertEquals(setOf(1), p.done)
        assertEquals(2, p.current)
    }

    @Test
    fun `a player who opened levels before deal 2 keeps deal 1, so levels 1-5 still deal every starter once`() = runBlocking {
        val kv = MemoryStore()
        kv.sets.value = mapOf("levels" to setOf("1|25", "2|25", "3|25"))
        val store = ProgressStore(kv)
        assertEquals(Levels.plan(4, Levels.POOL.size, 1), store.openLevel(4))
        assertEquals(setOf("1|25", "2|25", "3|25", "4|${Levels.POOL.size}"), kv.sets.value["levels"])
        val p = store.levelProgress.first()
        val starters = (1..5).flatMap { n -> p.plan(n).map { it.puzzleId } }
        assertEquals(Levels.POOL.take(Levels.STARTER).sorted(), starters.sorted())
    }

    @Test
    fun `a new player keeps the latest deal on every level they open`() = runBlocking {
        val kv = MemoryStore()
        val store = ProgressStore(kv)
        for (n in 1..3) store.openLevel(n)
        val size = Levels.POOL.size
        val d = Levels.LATEST
        assertEquals(setOf("1|$size|$d", "2|$size|$d", "3|$size|$d"), kv.sets.value["levels"])
    }

    // Leaving puzzles out (issue #613).

    private val size = Levels.POOL.size
    private val deal = Levels.LATEST
    private fun ids(p: LevelProgress, level: Int) = p.plan(level).map { it.puzzleId }

    @Test
    fun `a four-field entry plans with its swaps and round-trips, older entries read as before`() {
        val base = Levels.plan(1, size, deal)
        val out = base[1].puzzleId
        val swap = Levels.swapsFor(base, setOf(out), Levels.POOL).single()
        val raw = LevelProgress.entry(1, size, deal, listOf(swap))
        assertEquals("1|$size|$deal|$out>${swap.id}:${swap.tier.name.first()}", raw)
        val p = LevelProgress.of(setOf(raw), emptySet())
        assertEquals(mapOf(1 to size), p.opened)
        assertEquals(listOf(swap), p.swaps[1])
        assertEquals(base.map { if (it.puzzleId == out) swap.id else it.puzzleId }, ids(p, 1))
        assertEquals(null, p.board(1, out))
        assertEquals(swap.tier, p.board(1, swap.id)!!.difficulty)
        // Two and three fields: exactly as written before, and as planned before.
        assertEquals("1|25", LevelProgress.entry(1, 25, 1))
        assertEquals("1|$size|2", LevelProgress.entry(1, size, 2))
        assertEquals(Levels.plan(1, 25, 1), LevelProgress.of(setOf("1|25"), emptySet(), setOf(out)).plan(1))
        assertEquals(base, LevelProgress.of(setOf("1|$size|$deal"), emptySet(), setOf(out)).plan(1))
        // An old deal-1 level gets its deal written out, so the fourth field is always the swaps.
        assertEquals("1|25|1|${swap.encode()}", LevelProgress.entry(1, 25, 1, listOf(swap)))
        assertEquals(1, LevelProgress.of(setOf("1|25|1|${swap.encode()}"), emptySet()).deal)
    }

    @Test
    fun `a fourth field that does not read does not lose the level`() {
        val base = Levels.plan(1, size, deal)
        val swap = Levels.swapsFor(base, setOf(base[0].puzzleId), Levels.POOL).single()
        for (bad in listOf("junk", "", "a>b:S", "${base[0].puzzleId}>${base[1].puzzleId}:S", "kings>pipes:Q,,>")) {
            val p = LevelProgress.of(setOf("1|$size|$deal|$bad"), emptySet())
            assertEquals(bad, mapOf(1 to size), p.opened)
            assertEquals(bad, base, p.plan(1))
        }
        // The good swap beside a bad one still counts.
        assertEquals(swap.id, LevelProgress.of(setOf("1|$size|$deal|junk,${swap.encode()}"), emptySet()).plan(1)[0].puzzleId)
        assertTrue("five fields is still not an entry", LevelProgress.of(setOf("1|$size|$deal|x|y"), emptySet()).opened.isEmpty())
    }

    @Test
    fun `a level not yet opened shows today's list, an opened or done one never moves with it`() {
        val base = Levels.plan(1, size, deal)
        val out = base[2].puzzleId
        assertFalse(out in ids(LevelProgress.of(emptySet(), emptySet(), setOf(out)), 1))
        val allSolved = base.map { LevelSolve(1, it.puzzleId, 60, 0).encode() }.toSet()
        for (list in listOf(emptySet(), setOf(out), base.map { it.puzzleId }.toSet())) {
            val p = LevelProgress.of(setOf("1|$size|$deal"), allSolved, list)
            assertEquals(setOf(1), p.done)
            assertEquals(2, p.current)
            assertEquals(base, p.plan(1))
        }
    }

    @Test
    fun `leaving out swaps the current level's unsolved board and leaves solved boards and done levels alone`() = runBlocking {
        val kv = MemoryStore()
        val store = ProgressStore(kv)
        val one = store.openLevel(1)
        for (b in one) store.recordLevelSolve(LevelSolve(1, b.puzzleId, 30, 0))
        val two = store.openLevel(2)
        store.recordLevelSolve(LevelSolve(2, two[0].puzzleId, 30, 0))
        val levelOne = kv.sets.value["levels"]!!.single { it.startsWith("1|") }

        // An unsolved board of the current level: swapped at once, and stored on the level.
        assertTrue(store.leaveOut(two[1].puzzleId))
        var p = store.levelProgress.first()
        assertEquals(setOf(two[1].puzzleId), p.leftOut)
        assertFalse(two[1].puzzleId in ids(p, 2))
        assertEquals(listOf(two[0], two[2], two[3], two[4]), p.plan(2).filter { it in two })
        assertEquals(1, p.swaps[2]!!.size)
        assertEquals("one entry a level", 2, kv.sets.value["levels"]!!.size)
        assertTrue(levelOne in kv.sets.value["levels"]!!)

        // A board solved in the level stays, and so does a puzzle of a finished level.
        assertTrue(store.leaveOut(two[0].puzzleId))
        assertTrue(store.leaveOut(one[0].puzzleId))
        p = store.levelProgress.first()
        assertTrue(two[0].puzzleId in ids(p, 2))
        assertEquals(one, p.plan(1))
        assertEquals(setOf(1), p.done)
        assertEquals(2, p.current)

        // Asked twice, nothing more happens.
        val before = kv.sets.value
        assertTrue(store.leaveOut(two[1].puzzleId))
        assertEquals(before, kv.sets.value)

        // Bringing back takes it off the list and nothing else: the level keeps its replacement.
        val plan = p.plan(2)
        store.bringBack(two[1].puzzleId)
        p = store.levelProgress.first()
        assertFalse(two[1].puzzleId in p.leftOut)
        assertEquals(plan, p.plan(2))
        assertEquals(before["levels"], kv.sets.value["levels"])

        // Finishing the swapped level finishes it, and the next one is dealt without what is still left out.
        for (b in plan) store.recordLevelSolve(LevelSolve(2, b.puzzleId, 30, 0))
        p = store.levelProgress.first()
        assertEquals(setOf(1, 2), p.done)
        val three = store.openLevel(3)
        assertEquals(store.levelProgress.first().plan(3), three)
        assertTrue(three.none { it.puzzleId in store.levelProgress.first().leftOut })
        assertEquals(Levels.SIZE, three.map { it.puzzleId }.toSet().size)
    }

    @Test
    fun `a level opened with puzzles left out stores its swaps, and one opened with none is written as it always was`() = runBlocking {
        val kv = MemoryStore()
        val store = ProgressStore(kv)
        val base = Levels.plan(1, size, deal)
        assertTrue(store.leaveOut(base[0].puzzleId)) // before the level is opened: the list alone
        assertTrue(kv.sets.value["levels"].orEmpty().isEmpty())
        val shown = store.levelProgress.first().plan(1)
        assertEquals("what Home shows is what opens", shown, store.openLevel(1))
        assertFalse(base[0].puzzleId in shown.map { it.puzzleId })
        assertEquals(4, kv.sets.value["levels"]!!.single().split("|").size)
        store.bringBack(base[0].puzzleId)
        assertEquals("brought back after the level opened: it keeps its swap", shown, store.levelProgress.first().plan(1))
        store.openLevel(2) // nothing is left out now
        assertTrue("2|$size|$deal" in kv.sets.value["levels"]!!)
    }

    @Test
    fun `the store refuses to leave fewer than ten in, and ids the pool never held`() = runBlocking {
        val kv = MemoryStore()
        val store = ProgressStore(kv)
        val spare = Levels.POOL.take(Levels.POOL.size - Levels.MIN_IN)
        for (id in spare) assertTrue(id, store.leaveOut(id))
        assertFalse(store.leaveOut(Levels.POOL.last()))
        assertFalse(store.leaveOut("test-quartets"))
        assertEquals(spare.toSet(), kv.sets.value["levels_left_out"])
        assertTrue("already out: still yes", store.leaveOut(spare.first()))
        store.bringBack(spare.first())
        assertTrue(store.leaveOut(Levels.POOL.last()))
    }
}
