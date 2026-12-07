package com.joebywan.daybook

import com.joebywan.daybook.data.KeyValueStore
import com.joebywan.daybook.stats.BoardCounts
import com.joebywan.daybook.stats.BoardInfo
import com.joebywan.daybook.stats.InstallSource
import com.joebywan.daybook.stats.SendInfo
import com.joebywan.daybook.stats.Stats
import com.joebywan.daybook.stats.StatsClock
import com.joebywan.daybook.stats.StatsMode
import com.joebywan.daybook.stats.StatsRecorder
import com.joebywan.daybook.ui.home.LaunchPreferences
import com.joebywan.daybook.ui.home.statsOfferDue
import com.joebywan.daybook.ui.play.NextKind
import com.joebywan.daybook.ui.play.levelNextOptions
import com.joebywan.daybook.ui.play.nextOptions
import com.joebywan.daybook.core.Difficulty
import com.joebywan.daybook.core.LevelBoard
import com.joebywan.daybook.data.Completion
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class StatsRecorderTest {

    private class MemoryStore : KeyValueStore {
        val strings = MutableStateFlow<Map<String, String>>(emptyMap())
        override fun stringSet(key: String): Flow<Set<String>> = MutableStateFlow(emptySet())
        override suspend fun updateStringSet(key: String, transform: (Set<String>) -> Set<String>) = Unit
        override fun string(key: String): Flow<String?> = strings.map { it[key] }
        override suspend fun putString(key: String, value: String) {
            strings.value = strings.value + (key to value)
        }
    }

    private class Clock : StatsClock {
        var day = LocalDate(2026, 12, 7)
        var h = 9
        var ms = 1_000_000_000_000L
        override fun today() = day
        override fun hour() = h
        override fun millis() = ms
    }

    private class Rig(mode: StatsMode? = StatsMode.ON, endpoint: String = "https://example.invalid/exec") {
        val progress = MemoryStore()
        val launch = MemoryStore()
        val clock = Clock()
        val posted = mutableListOf<String>()
        var accept = true
        val random = Random(7)
        val recorder = StatsRecorder(
            progress, launch, clock, { random.nextBytes(it) }, { _, body -> if (accept) posted += body; accept },
            endpoint, "android", "1.54.412", null,
        )

        init {
            if (mode != null) runBlocking { LaunchPreferences(launch).setStatsMode(mode) }
        }
    }

    private val info = BoardInfo("sudoku|HARD|42", "sudoku", "HARD", "daily", "2026-12-07", "home", three = true)
    private val counts = BoardCounts(seconds = 100, moves = 20, hints = 2, fallbacks = 1, taught = listOf("naked-pair"), undos = 3, restarts = 1)
    private val send = SendInfo("en", "phone", "arcade", false, false, "1.0", false, 1, 1, 0)

    @Test
    fun consentIsDecidedOnceAndNeverEscalated() {
        // A new player from Play or the web is on; anyone else, or anyone who has played, is asked.
        assertEquals(StatsMode.ON, StatsMode.decide(null, hasPlayed = false, source = InstallSource.PLAY))
        assertEquals(StatsMode.ON, StatsMode.decide(null, hasPlayed = false, source = InstallSource.WEB))
        assertEquals(StatsMode.ASK, StatsMode.decide(null, hasPlayed = false, source = InstallSource.FDROID))
        for (source in InstallSource.entries) assertEquals(StatsMode.ASK, StatsMode.decide(null, hasPlayed = true, source = source))
        // Stored is kept whatever is detected later: Play taking over an F-Droid install never moves ask or no to on.
        for (stored in StatsMode.entries) for (source in InstallSource.entries) for (played in listOf(false, true)) {
            assertEquals(stored, StatsMode.decide(stored, played, source))
        }
        assertEquals(InstallSource.PLAY, InstallSource.ofInstaller("com.android.vending"))
        for (other in listOf(null, "org.fdroid.fdroid", "com.google.android.packageinstaller", "")) {
            assertEquals(InstallSource.FDROID, InstallSource.ofInstaller(other))
        }
    }

    @Test
    fun aPlayerAlreadyWelcomedWithNothingPlayedIsAskedNotDefaultedOn() = runBlocking {
        val prefs = LaunchPreferences(MemoryStore())
        prefs.setWelcomed()
        prefs.settleStatsMode({ false }, { InstallSource.PLAY })
        assertEquals(StatsMode.ASK, prefs.statsMode.first())
    }

    @Test
    fun aNewPlayPlayerNotYetWelcomedIsDefaultedOn() = runBlocking {
        val prefs = LaunchPreferences(MemoryStore())
        prefs.settleStatsMode({ false }, { InstallSource.PLAY })
        assertEquals(StatsMode.ON, prefs.statsMode.first())
    }

    @Test
    fun settlingWritesOnceAndALaterInstallerChangesNothing() = runBlocking {
        val launch = MemoryStore()
        val prefs = LaunchPreferences(launch)
        prefs.settleStatsMode({ false }, { InstallSource.FDROID })
        assertEquals(StatsMode.ASK, prefs.statsMode.first())
        prefs.settleStatsMode({ false }, { InstallSource.PLAY })
        assertEquals("Play taking over updates does not turn it on", StatsMode.ASK, prefs.statsMode.first())
        prefs.setStatsMode(StatsMode.NO)
        prefs.settleStatsMode({ false }, { InstallSource.PLAY })
        assertEquals(StatsMode.NO, prefs.statsMode.first())
    }

    @Test
    fun theCardAsksOnlyAnAskingPlayerWhoHasSolved() {
        val solve = Completion("sudoku", Difficulty.STANDARD, null, 10, 0)
        assertTrue(statsOfferDue(StatsMode.ASK, listOf(solve)))
        assertFalse(statsOfferDue(StatsMode.ASK, emptyList()))
        for (m in listOf(null, StatsMode.ON, StatsMode.YES, StatsMode.NO)) assertFalse(statsOfferDue(m, listOf(solve)))
    }

    @Test
    fun aBoardLeftOvernightIsAbandonedOnceAndItsLaterSolveKeepsTheGame() = runBlocking {
        val r = Rig()
        r.recorder.open(info, first = true, resumed = false)
        r.recorder.progress(info.key, counts)
        r.recorder.sweep()
        assertTrue("not yet: the day has not ended", r.recorder.plays().isEmpty())
        r.clock.day = LocalDate(2026, 12, 8)
        r.recorder.sweep()
        r.recorder.sweep()
        val abandoned = r.recorder.plays().single()
        assertEquals("abandoned", abandoned.result)
        assertEquals("2026-12-07", abandoned.played)
        assertEquals("", abandoned.next)
        assertEquals(3, abandoned.undos)
        assertTrue(abandoned.first && abandoned.three)
        // Back the next day: the same game, solved, and its frame left by a button.
        r.clock.h = 21
        r.recorder.open(info, first = false, resumed = true)
        r.recorder.solve(info.key, counts.copy(seconds = 300))
        r.recorder.share(info.key)
        r.recorder.leave(info.key, "harder-daily")
        val (first, second) = r.recorder.plays()
        assertEquals(first.game, second.game)
        assertEquals("solved", second.result)
        assertEquals("harder-daily", second.next)
        assertEquals(21, second.hour)
        assertTrue(second.shared)
        assertEquals("the row keeps how the board was first opened", "home", second.from)
        assertTrue(r.recorder.boards().isEmpty())
    }

    @Test
    fun aFrameLeftWithoutAButtonIsLeftAndNewBoardsCountUp() = runBlocking {
        val r = Rig()
        r.recorder.open(info, first = false, resumed = false)
        r.recorder.solve(info.key, counts)
        // A rotation reopens the same board: nothing is sent, and the row waits.
        r.recorder.open(info, first = false, resumed = false)
        assertTrue(r.recorder.plays().isEmpty())
        val other = info.copy(key = "kings|STANDARD|1", puzzle = "kings", tier = "STANDARD", mode = "random", board = "", from = "another")
        r.recorder.open(other, first = false, resumed = true)
        val row = r.recorder.plays().single()
        assertEquals("left", row.next)
        assertEquals(1, row.seq)
        assertEquals("resume", r.recorder.boards().single().from)
        assertEquals(2, r.recorder.boards().single().seq)
    }

    @Test
    fun aLostBoardIsOneRowHoweverOftenItIsRetried() = runBlocking {
        val r = Rig()
        r.recorder.open(info, first = false, resumed = false)
        r.recorder.lose(info.key, counts)
        r.recorder.lose(info.key, counts)
        assertEquals(listOf("lost"), r.recorder.plays().map { it.result })
        r.recorder.solve(info.key, counts)
        r.recorder.leave(info.key, "done")
        assertEquals(listOf("lost", "solved"), r.recorder.plays().map { it.result })
    }

    @Test
    fun nothingIsQueuedUnlessTheModeSendsAndOffClearsTheQueue() = runBlocking {
        for (mode in listOf(StatsMode.ASK, StatsMode.NO, null)) {
            val r = Rig(mode)
            r.recorder.open(info, first = false, resumed = false)
            r.recorder.solve(info.key, counts)
            r.recorder.leave(info.key, "done")
            r.recorder.count("hint")
            assertTrue(r.recorder.plays().isEmpty() && r.recorder.uiCounts().isEmpty())
        }
        val r = Rig(StatsMode.YES)
        r.recorder.open(info, first = false, resumed = false)
        r.recorder.solve(info.key, counts)
        r.recorder.leave(info.key, "done")
        r.recorder.count("hint")
        assertEquals(1, r.recorder.plays().size)
        r.recorder.mode(StatsMode.NO)
        assertTrue(r.recorder.plays().isEmpty() && r.recorder.uiCounts().isEmpty())
    }

    @Test
    fun anEmptyEndpointSendsNothing() = runBlocking {
        val r = Rig(endpoint = "")
        r.recorder.open(info, first = false, resumed = false)
        r.recorder.solve(info.key, counts)
        r.recorder.leave(info.key, "done")
        r.recorder.sendNow(send, "play")
        assertTrue(r.posted.isEmpty())
        assertEquals(1, r.recorder.plays().size)
        assertEquals("the shipped endpoint is empty until the receiver is deployed", true, Stats.ENDPOINT.isEmpty() || Stats.ENDPOINT.startsWith("https://script.google.com/"))
    }

    @Test
    fun sendingSplitsClearsWhatWentAndWaitsTenMinutes() = runBlocking {
        val r = Rig()
        repeat(450) { i ->
            val b = info.copy(key = "k$i")
            r.recorder.open(b, first = false, resumed = false)
            r.recorder.solve(b.key, counts)
            r.recorder.leave(b.key, "done")
        }
        r.recorder.count("hint")
        r.recorder.count("hint")
        r.clock.day = LocalDate(2026, 12, 8)
        r.recorder.count("stats")
        r.accept = false
        r.recorder.sendNow(send, "play")
        assertEquals("a failure keeps everything", 450, r.recorder.plays().size)
        r.accept = true
        r.recorder.sendNow(send, "play")
        assertTrue("throttled", r.posted.isEmpty())
        r.clock.ms += Stats.SEND_GAP_MS
        r.recorder.sendNow(send, "play")
        assertEquals(450, r.posted.sumOf { (Json.parseToJsonElement(it) as JsonObject)["plays"].let { p -> (p as JsonArray).size } })
        assertTrue(r.posted.all { it.toByteArray().size <= 64 * 1024 })
        assertTrue(r.recorder.plays().isEmpty())
        // Only the finished day's counts went; today's waits for its day to end.
        val ui = r.posted.flatMap { (Json.parseToJsonElement(it) as JsonObject)["ui"] as JsonArray }.map { it as JsonObject }
        assertEquals(listOf("2026-12-07|hint|2"), ui.map { "${it["date"]!!.jsonPrimitive.content}|${it["event"]!!.jsonPrimitive.content}|${it["count"]!!.jsonPrimitive.content}" })
        assertEquals(setOf("2026-12-08|stats"), r.recorder.uiCounts().keys)
        // One install ID for all of it, and the last report is kept for Settings.
        val ids = r.posted.map { (Json.parseToJsonElement(it) as JsonObject)["install"]!!.jsonPrimitive.content }.toSet()
        assertEquals(1, ids.size)
        val prefs = LaunchPreferences(r.launch)
        assertEquals(r.posted.last(), prefs.statsLastReport.first())
        r.recorder.reset()
        assertEquals("", prefs.statsInstall.first())
    }

    @Test
    fun unknownEventsAreNotCountedAndCrashesKeepTheLastFive() = runBlocking {
        val r = Rig()
        r.recorder.count("made-up")
        assertTrue(r.recorder.uiCounts().isEmpty())
        repeat(7) { r.recorder.crash(com.joebywan.daybook.stats.CrashReport(1_765_100_043_000L + it, "sudoku", "boom $it")) }
        assertEquals((2..6).map { "boom $it" }, r.recorder.errors().map { it.trace })
        assertEquals("2025-12-07T09:34:03Z", r.recorder.errors().first().at)
    }

    @Test
    fun finishFrameButtonsMapToTheContract() {
        val daily = nextOptions(daily = true, tier = Difficulty.HARD, doneTiers = emptySet(), today = "kings")
        assertEquals(listOf("next-puzzle", "easier-daily", "random", "harder-daily", "done"), daily.map(Stats::nextOf))
        val random = nextOptions(daily = false, tier = Difficulty.HARD, doneTiers = emptySet())
        assertEquals(listOf("another", "easier", "harder", "done"), random.map(Stats::nextOf))
        val plan = listOf(LevelBoard("sudoku", Difficulty.STANDARD, 1L), LevelBoard("kings", Difficulty.STANDARD, 2L))
        assertEquals(listOf("next-in-level", "home"), levelNextOptions(3, plan, emptySet(), "sudoku", 3).map(Stats::nextOf))
        val last = levelNextOptions(3, plan, setOf("kings"), "sudoku", 3)
        assertEquals(NextKind.LEVEL, last.first().kind)
        assertEquals(listOf("next-level", "home"), last.map(Stats::nextOf))
        assertEquals("next-in-level", Stats.fromOf(last.first()))
        for (o in daily + random + last) {
            assertTrue(Stats.nextOf(o) in Stats.NEXT)
            if (o.kind != NextKind.DONE) assertTrue(Stats.fromOf(o) in Stats.FROM)
        }
    }
}
