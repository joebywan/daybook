package com.joebywan.daybook

import com.joebywan.daybook.core.PuzzleRegistry
import com.joebywan.daybook.stats.ErrorRow
import com.joebywan.daybook.stats.PlayRow
import com.joebywan.daybook.stats.SendInfo
import com.joebywan.daybook.stats.Stats
import com.joebywan.daybook.stats.StatsPayload
import com.joebywan.daybook.stats.UiRow
import com.joebywan.daybook.stats.appVersionOf
import com.joebywan.daybook.stats.uuidV4
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

/**
 * The report against the receiver's contract (`docs/stats-reporting.md`; `stats/apps-script/Code.gs` validates the same and
 * drops a report that breaks it without a word). The checker here is written from the contract, not from the app's data
 * classes or lists, so the two cannot share a mistake; and every request a big queue is split into stays under 64 KB.
 */
class StatsPayloadTest {

    private val send = SendInfo("en", "phone", "arcade", false, false, "1.0", true, 4, 7, 12)

    private fun play(i: Int, taught: String = "quota,what-if", result: String = "solved", next: String = "done") = PlayRow(
        game = "%016x".format(i.toLong() * 7919 + 1), seq = i, puzzle = PuzzleRegistry.all[i % PuzzleRegistry.all.size].id,
        tier = listOf("STANDARD", "HARD", "EXPERT")[i % 3], mode = listOf("daily", "archive", "random", "level")[i % 4],
        board = listOf("2026-12-07", "2026-11-30", "", "12")[i % 4], played = "2026-12-07", hour = i % 24, result = result,
        seconds = 402, moves = 61, hints = 3, fallbacks = 1, taught = taught, undos = 4, restarts = 0, first = i == 0,
        walkthrough = "none", three = false, from = "home", next = if (result == "solved") next else "", shared = false,
    )

    @Test
    fun everyRequestOfAHeavyQueueKeepsTheContractAndItsSize() {
        val id = uuidV4(Random(1).nextBytes(16))
        // The longest a taught string can be, and the longest traces, full of characters JSON escapes.
        val longTaught = (0 until 2000).map { "technique-$it" }
        val taught = com.joebywan.daybook.stats.taughtOf(longTaught)
        assertTrue(taught.length in 3900..Stats.MAX_TAUGHT)
        var plays = (0 until 500).map { play(it, taught) }
        var ui = (0 until 450).map { UiRow("2026-12-0${1 + it % 6}", Stats.UI_EVENTS[it % Stats.UI_EVENTS.size], 1 + it) }
        var errors = (0 until 5).map { ErrorRow("2026-12-07T09:14:03Z", "sudoku", "at x\t\"q\"\n\u0001é".repeat(2000).take(Stats.MAX_TRACE)) }
        var requests = 0
        while (true) {
            val batch = StatsPayload.batch(id, "1.54.412", "android", "play", send, plays, ui, errors) ?: break
            requests++
            assertTrue("request $requests is ${batch.body.toByteArray().size} bytes", batch.body.toByteArray(Charsets.UTF_8).size <= 64 * 1024)
            assertTrue(batch.plays + batch.ui + batch.errors > 0)
            check(batch.body)
            plays = plays.drop(batch.plays); ui = ui.drop(batch.ui); errors = errors.drop(batch.errors)
        }
        assertTrue(plays.isEmpty() && ui.isEmpty() && errors.isEmpty())
        assertTrue("split into several requests: $requests", requests > 3)
    }

    @Test
    fun anOrdinaryReportFitsInOne() {
        val batch = StatsPayload.batch(
            uuidV4(Random(2).nextBytes(16)), appVersionOf("1.54.412"), "web", "web", send,
            (0 until 40).map { play(it, result = listOf("solved", "abandoned", "lost")[it % 3]) },
            listOf(UiRow("2026-12-06", "hint", 3)), emptyList(),
        )!!
        assertEquals(40, batch.plays)
        check(batch.body)
    }

    @Test
    fun versionsAreAlwaysThreeNumbers() {
        assertEquals("1.54.412", appVersionOf("1.54.412"))
        assertEquals("1.51.392", appVersionOf("1.51.392 +1 (abc1234)"))
        assertEquals("1.53.0", appVersionOf("1.53 (local)"))
        assertEquals("build 1.55.453\nboom", com.joebywan.daybook.stats.crashTrace("1.55.453", "boom"))
        assertEquals(Stats.MAX_TRACE, com.joebywan.daybook.stats.crashTrace("1.55.453", "x".repeat(9000)).length)
        assertEquals("0.1.0", appVersionOf("0.1.0"))
    }

    @Test
    fun installIdsAreVersionFourUuids() {
        repeat(200) { assertTrue(UUID.matches(uuidV4(Random(it).nextBytes(16)))) }
    }

    // The checker: the contract, written out on its own.

    private val UUID = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$")
    private val DATE = Regex("^20[2-9][0-9]-(0[1-9]|1[0-2])-(0[1-9]|[12][0-9]|3[01])$")
    private val PLAY_KEYS = setOf(
        "game", "seq", "puzzle", "tier", "mode", "board", "played", "hour", "result", "seconds", "moves", "hints", "fallbacks",
        "taught", "undos", "restarts", "first", "walkthrough", "three", "from", "next", "shared",
    )
    private val FROM = setOf(
        "home", "three", "next-puzzle", "easier-daily", "harder-daily", "random", "another", "easier", "harder", "archive",
        "level", "next-in-level", "calendar", "resume",
    )
    private val NEXT = setOf(
        "next-puzzle", "easier-daily", "harder-daily", "random", "another", "easier", "harder", "next-in-level", "next-level",
        "done", "home", "left", "",
    )
    private val EVENTS = setOf(
        "mode-daily", "mode-random", "mode-levels", "mode-training", "tier-tap", "tier-swipe", "archive", "stats", "techniques",
        "settings", "rules-sheet", "guide-link", "hint", "show-me", "walkthrough-replay", "training-start", "training-pass",
        "levels-screen", "reminder-opened",
    )

    private fun check(body: String) {
        val o = Json.parseToJsonElement(body) as JsonObject
        assertEquals(setOf("schema", "install", "app", "platform", "store", "send", "plays", "ui", "errors"), o.keys)
        assertEquals(1, o.int("schema"))
        assertTrue(UUID.matches(o.str("install")))
        assertTrue(Regex("^\\d{1,4}\\.\\d{1,4}\\.\\d{1,7}$").matches(o.str("app")))
        assertTrue(o.str("platform") in setOf("android", "web"))
        assertTrue(o.str("store") in setOf("play", "fdroid", "web"))
        val s = o["send"] as JsonObject
        assertEquals(
            setOf("language", "screen", "look", "dark", "reducedMotion", "fontScale", "reminder", "streak", "levels", "trainingPassed"),
            s.keys,
        )
        assertTrue(Regex("^[a-z]{2,3}$").matches(s.str("language")))
        assertTrue(s.str("screen") in setOf("phone", "tablet", "wide"))
        assertTrue(s.str("look") in setOf("classic", "arcade"))
        assertTrue(s.str("fontScale") in setOf("1.0", "1.3", "larger"))
        listOf("dark", "reducedMotion", "reminder").forEach { s.bool(it) }
        listOf("streak", "levels", "trainingPassed").forEach { assertTrue(s.int(it) >= 0) }
        val ids = (PuzzleRegistry.all + PuzzleRegistry.lab).map { it.id }.toSet()
        val plays = o["plays"] as JsonArray
        val ui = o["ui"] as JsonArray
        val errors = o["errors"] as JsonArray
        assertTrue(plays.size <= 200 && ui.size <= 200 && errors.size <= 5)
        for (e in plays) {
            val r = e as JsonObject
            assertEquals(PLAY_KEYS, r.keys)
            assertTrue(Regex("^[0-9a-f]{16}$").matches(r.str("game")))
            assertTrue(r.str("puzzle") in ids)
            assertTrue(r.str("tier") in setOf("STANDARD", "HARD", "EXPERT"))
            assertTrue(r.str("mode") in setOf("daily", "archive", "random", "level"))
            val board = r.str("board")
            assertTrue(board, board.isEmpty() || DATE.matches(board) || Regex("^[1-9][0-9]{0,5}$").matches(board))
            assertTrue(DATE.matches(r.str("played")))
            assertTrue(r.int("hour") in 0..23)
            assertTrue(r.str("result") in setOf("solved", "abandoned", "lost"))
            listOf("seq", "seconds", "moves", "hints", "fallbacks", "undos", "restarts").forEach { assertTrue(r.int(it) >= 0) }
            val taught = r.str("taught")
            assertTrue(taught.length <= 4000 && Regex("^([a-z0-9_-]+(,[a-z0-9_-]+)*)?$").matches(taught))
            listOf("first", "three", "shared").forEach { r.bool(it) }
            assertTrue(r.str("walkthrough") in setOf("finished", "skipped", "none"))
            assertTrue(r.str("from") in FROM)
            assertTrue(r.str("next") in NEXT)
            if (r.str("result") != "solved") assertEquals("", r.str("next"))
        }
        for (e in ui) {
            val r = e as JsonObject
            assertEquals(setOf("date", "event", "count"), r.keys)
            assertTrue(DATE.matches(r.str("date")) && r.str("event") in EVENTS && r.int("count") >= 1)
        }
        for (e in errors) {
            val r = e as JsonObject
            assertEquals(setOf("at", "puzzle", "trace"), r.keys)
            assertTrue(Regex("^\\d{4}-\\d{2}-\\d{2}T([01]\\d|2[0-3]):[0-5]\\d:[0-5]\\dZ$").matches(r.str("at")))
            assertTrue(r.str("puzzle").isEmpty() || r.str("puzzle") in ids)
            assertTrue(r.str("trace").length <= 8000)
        }
    }

    private fun JsonObject.prim(k: String): JsonPrimitive = (this[k] as? JsonPrimitive) ?: error("$k missing")
    private fun JsonObject.str(k: String): String = prim(k).also { assertTrue("$k is a string", it.isString) }.content
    private fun JsonObject.int(k: String): Int = prim(k).also { assertTrue("$k is a number", !it.isString) }.intOrNull ?: error("$k not an int")
    private fun JsonObject.bool(k: String): Boolean = prim(k).also { assertTrue("$k is a boolean", !it.isString) }.booleanOrNull ?: error("$k not a boolean")

    // The receiver's own lists, when its file is in the tree (its PR may land after this one).

    private fun receiverList(begin: String, end: String): List<String>? {
        val file = listOf(File("../stats/apps-script/Code.gs"), File("stats/apps-script/Code.gs")).firstOrNull { it.exists() } ?: return null
        val lines = file.readLines()
        val from = lines.indexOfFirst { it.trim() == "// BEGIN $begin" }
        val to = lines.indexOfFirst { it.trim() == "// END $end" }
        if (from < 0 || to < from) error("Code.gs has no $begin block")
        return lines.subList(from + 1, to).mapNotNull { Regex("^\\s*\"([^\"]+)\",?\\s*$").find(it)?.groupValues?.get(1) }
    }

    @Test
    fun theReceiverKnowsEveryPuzzle() {
        val ids = receiverList("PUZZLE IDS", "PUZZLE IDS")
        assumeTrue("stats/apps-script/Code.gs is not in this tree", ids != null)
        assertEquals((PuzzleRegistry.all + PuzzleRegistry.lab).map { it.id }.sorted(), ids!!.sorted())
    }

    @Test
    fun theReceiverKnowsEveryUiEvent() {
        val events = receiverList("UI EVENTS", "UI EVENTS")
        assumeTrue("stats/apps-script/Code.gs is not in this tree", events != null)
        assertEquals(Stats.UI_EVENTS.sorted(), events!!.sorted())
        assertEquals(EVENTS, Stats.UI_EVENTS.toSet())
        assertEquals(FROM, Stats.FROM.toSet())
        assertEquals(NEXT, Stats.NEXT.toSet() + "")
    }

}
