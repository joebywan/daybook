package com.joebywan.daybook.stats

import androidx.compose.runtime.staticCompositionLocalOf
import com.joebywan.daybook.data.KeyValueStore
import com.joebywan.daybook.ui.home.LaunchPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/** What the screen knows about a board when it opens: everything a play row says that is not counted during play. */
data class BoardInfo(
    /** The board's save key (`savedGameKey`), which identifies it across visits. */
    val key: String,
    val puzzle: String,
    val tier: String,
    /** `daily`, `archive`, `random` or `level`. */
    val mode: String,
    /** The board's date, the level's number, or blank for a random board. */
    val board: String,
    /** How it was opened (`Stats.FROM`). */
    val from: String,
    /** One of the player's Today's three that day. */
    val three: Boolean,
)

/** The counts a board carries in its saved game, read when it is played and when it ends. */
data class BoardCounts(
    val seconds: Int,
    val moves: Int,
    val hints: Int,
    val fallbacks: Int,
    val taught: List<String>,
    val undos: Int,
    val restarts: Int,
)

/**
 * A board opened and not yet reported, kept until its row is final: an open or abandoned board, so that a later solve
 * keeps its [game] id and its row says how it was opened, or a solved one whose finish frame has not been left.
 */
@Serializable
internal data class OpenBoard(
    val key: String,
    val game: String,
    val seq: Int,
    val puzzle: String,
    val tier: String,
    val mode: String,
    val board: String,
    val from: String,
    val three: Boolean,
    val first: Boolean,
    val walkthrough: String = "none",
    val seconds: Int = 0,
    val moves: Int = 0,
    val hints: Int = 0,
    val fallbacks: Int = 0,
    val taught: List<String> = emptyList(),
    val undos: Int = 0,
    val restarts: Int = 0,
    /** The local date and hour it was last played on (or ended, once [state] is solved). */
    val played: String,
    val hour: Int,
    /** `open`, `abandoned` (its row is sent) or `solved` (waiting for the finish frame to be left). */
    val state: String = OPEN,
    val shared: Boolean = false,
    /** A lost row was sent: one per game, however often it is tried again. */
    val lost: Boolean = false,
) {
    fun counted(c: BoardCounts) = copy(
        seconds = c.seconds, moves = c.moves, hints = c.hints, fallbacks = c.fallbacks, taught = c.taught, undos = c.undos,
        restarts = c.restarts,
    )

    fun row(result: String, next: String = "") = PlayRow(
        game = game, seq = seq, puzzle = puzzle, tier = tier, mode = mode, board = board, played = played, hour = hour,
        result = result, seconds = seconds, moves = moves, hints = hints, fallbacks = fallbacks, taught = taughtOf(taught),
        undos = undos, restarts = restarts, first = first, walkthrough = walkthrough, three = three, from = from, next = next,
        shared = shared,
    )

    companion object {
        const val OPEN = "open"
        const val ABANDONED = "abandoned"
        const val SOLVED = "solved"
    }
}

/**
 * A row's `taught`: the technique ids in order, joined by commas, kept to [Stats.MAX_TAUGHT] characters (the earliest
 * kept) and to ids the receiver accepts (lower case letters, digits, `-` and `_`).
 */
internal fun taughtOf(ids: List<String>): String {
    val out = StringBuilder()
    for (id in ids) {
        if (id.isEmpty() || !id.all { it in 'a'..'z' || it in '0'..'9' || it == '-' || it == '_' }) continue
        if (out.length + id.length + 1 > Stats.MAX_TAUGHT) break
        if (out.isNotEmpty()) out.append(',')
        out.append(id)
    }
    return out.toString()
}

/** An uncaught exception kept by the platform until the next launch, [millis] since the epoch. */
data class CrashReport(val millis: Long, val puzzle: String, val trace: String)

/** The clock the recorder reads, behind an interface so tests can set the day. */
interface StatsClock {
    fun today(): LocalDate
    fun hour(): Int
    fun millis(): Long
}

/**
 * Everything analytics keeps and sends (`docs/stats-reporting.md`). One per process ([shared]); every change goes through
 * one queue, in the order it was asked for, so a finish-frame button recorded just before the screen changes is never
 * overtaken by the sweep that the change starts.
 *
 * Rows are queued only while the player's mode sends ([StatsMode.sends]); the open boards are kept either way, since they
 * are what gives a board one game id from its first visit to its solve. Nothing here reaches the network unless
 * [endpoint] is set.
 */
class StatsRecorder internal constructor(
    private val progress: KeyValueStore,
    launch: KeyValueStore,
    private val clock: StatsClock,
    private val random: (Int) -> ByteArray,
    private val post: suspend (url: String, body: String) -> Boolean,
    private val endpoint: String,
    private val platform: String,
    private val app: String,
    scope: CoroutineScope?,
) {
    internal val prefs = LaunchPreferences(launch)

    private val jobs = Channel<suspend () -> Unit>(Channel.UNLIMITED)

    init {
        scope?.launch { for (job in jobs) runCatching { job() } }
    }

    private fun later(job: suspend () -> Unit) {
        jobs.trySend(job)
    }

    // The screens' side: each call is queued and returns at once.

    fun opened(info: BoardInfo, first: Boolean, resumed: Boolean) = later { open(info, first, resumed) }
    fun played(key: String, counts: BoardCounts) = later { progress(key, counts) }
    fun solved(key: String, counts: BoardCounts) = later { solve(key, counts) }
    fun lost(key: String, counts: BoardCounts) = later { lose(key, counts) }
    fun walkthrough(key: String, finished: Boolean) = later { walk(key, finished) }
    fun shared(key: String) = later { share(key) }
    fun left(key: String, next: String) = later { leave(key, next) }
    fun leftAll() = later { finishLeft(except = null) }
    fun event(name: String) = later { count(name) }
    fun sweepDays() = later { sweep() }
    fun crashes(reports: List<CrashReport>) = later { reports.forEach { crash(it) } }
    fun send(info: suspend () -> SendInfo, store: String) = later { sendNow(info(), store) }
    fun setMode(mode: StatsMode) = later { mode(mode) }
    fun resetId() = later { reset() }

    // The work itself, internal for tests.

    internal suspend fun sends(): Boolean = prefs.statsMode.first()?.sends == true

    internal suspend fun open(info: BoardInfo, first: Boolean, resumed: Boolean) {
        finishLeft(except = info.key)
        val today = clock.today().toString()
        val hour = clock.hour()
        val all = boards()
        val known = all.firstOrNull { it.key == info.key }
        val entry = when {
            known != null && known.state != OpenBoard.SOLVED -> known.copy(played = today, hour = hour)
            known != null -> return
            else -> OpenBoard(
                key = info.key, game = gameIdOf(random(8)), seq = nextSeq(), puzzle = info.puzzle, tier = info.tier,
                mode = info.mode, board = info.board, from = if (resumed) "resume" else info.from, three = info.three,
                first = first, played = today, hour = hour,
            )
        }
        saveBoards(all.filter { it.key != info.key } + entry)
    }

    internal suspend fun progress(key: String, counts: BoardCounts) = update(key) {
        if (it.state == OpenBoard.SOLVED) it else it.counted(counts).copy(played = clock.today().toString(), hour = clock.hour())
    }

    internal suspend fun solve(key: String, counts: BoardCounts) = update(key) {
        it.counted(counts).copy(played = clock.today().toString(), hour = clock.hour(), state = OpenBoard.SOLVED)
    }

    internal suspend fun lose(key: String, counts: BoardCounts) {
        val entry = boards().firstOrNull { it.key == key } ?: return
        if (entry.lost || entry.state == OpenBoard.SOLVED) return
        val ended = entry.counted(counts).copy(played = clock.today().toString(), hour = clock.hour(), lost = true)
        queue(listOf(ended.row("lost")))
        update(key) { ended }
    }

    internal suspend fun walk(key: String, finished: Boolean) = update(key) {
        it.copy(walkthrough = if (finished || it.walkthrough == "finished") "finished" else "skipped")
    }

    internal suspend fun share(key: String) = update(key) { it.copy(shared = true) }

    /** The finish frame of [key] left by a button: its row goes, with [next]. */
    internal suspend fun leave(key: String, next: String) {
        val all = boards()
        val entry = all.firstOrNull { it.key == key && it.state == OpenBoard.SOLVED } ?: return
        queue(listOf(entry.row("solved", next)))
        saveBoards(all - entry)
    }

    /** Every solved board but [except] whose frame was left without a button (back, or the app closed): `left`. */
    internal suspend fun finishLeft(except: String?) {
        val all = boards()
        val done = all.filter { it.state == OpenBoard.SOLVED && it.key != except }
        if (done.isEmpty()) return
        queue(done.map { it.row("solved", "left") })
        saveBoards(all - done.toSet())
    }

    /**
     * Boards last played on a day that has ended and not solved: abandoned, sent once each (a later solve sends its own
     * row with the same game id). Abandoned boards are forgotten after [FORGET_DAYS], and at most [KEEP_BOARDS] are kept.
     */
    internal suspend fun sweep() {
        val today = clock.today()
        val all = boards()
        val gone = all.filter { it.state == OpenBoard.OPEN && LocalDate.parse(it.played) < today }
        val kept = all.map { if (it in gone) it.copy(state = OpenBoard.ABANDONED) else it }
            .filter { it.state != OpenBoard.ABANDONED || today.toEpochDays() - LocalDate.parse(it.played).toEpochDays() <= FORGET_DAYS }
            .sortedBy { it.played }
            .takeLast(KEEP_BOARDS)
        if (gone.isNotEmpty()) queue(gone.map { it.row("abandoned") })
        if (kept != all) saveBoards(kept)
    }

    internal suspend fun count(name: String) {
        if (name !in Stats.UI_EVENTS || !sends()) return
        val key = "${clock.today()}|$name"
        val counts = uiCounts()
        val next = counts + (key to (counts[key] ?: 0) + 1)
        progress.putString(KEY_UI, Store.encodeToString(UiMap, next.entries.sortedBy { it.key }.takeLast(KEEP_UI).associate { it.toPair() }))
    }

    internal suspend fun crash(report: CrashReport) {
        if (!sends()) return
        val row = ErrorRow(utcStamp(report.millis), report.puzzle, report.trace.take(Stats.MAX_TRACE))
        progress.putString(KEY_ERRORS, Store.encodeToString(ErrorList, (errors() + row).takeLast(Stats.MAX_ERRORS)))
    }

    internal suspend fun mode(mode: StatsMode) {
        prefs.setStatsMode(mode)
        // Off stops sending at once: what was waiting goes too.
        if (!mode.sends) clearQueues()
    }

    internal suspend fun reset() {
        prefs.setStatsInstall("")
        prefs.setStatsLastReport("")
    }

    /**
     * Sends what is waiting, in requests within the receiver's limits, if the mode sends, [endpoint] is set, something
     * waits and nothing went in the last [Stats.SEND_GAP_MS]. A request that fails keeps its rows for next time and says
     * nothing; one that succeeds takes them off the queues. UI counts go only for days that have ended.
     */
    internal suspend fun sendNow(info: SendInfo, store: String) {
        if (endpoint.isEmpty() || !sends()) return
        val now = clock.millis()
        val last = prefs.statsLastSent.first()
        if (last != null && now - last in 0 until Stats.SEND_GAP_MS) return
        val today = clock.today().toString()
        repeat(MAX_REQUESTS) {
            val plays = plays()
            val ui = uiCounts().entries.mapNotNull { (k, n) ->
                val date = k.substringBefore('|')
                if (date >= today) null else UiRow(date, k.substringAfter('|'), n)
            }
            val errors = errors()
            if (plays.isEmpty() && ui.isEmpty() && errors.isEmpty()) return
            val install = prefs.statsInstall.first()?.takeIf { it.isNotEmpty() }
                ?: uuidV4(random(16)).also { prefs.setStatsInstall(it) }
            val batch = StatsPayload.batch(install, app, platform, store, info, plays, ui, errors) ?: return
            prefs.setStatsLastSent(now)
            if (!post(endpoint, batch.body)) return
            prefs.setStatsLastReport(batch.body)
            savePlays(plays().drop(batch.plays))
            val sentUi = ui.take(batch.ui).map { "${it.date}|${it.event}" }.toSet()
            progress.putString(KEY_UI, Store.encodeToString(UiMap, uiCounts().filterKeys { it !in sentUi }))
            progress.putString(KEY_ERRORS, Store.encodeToString(ErrorList, errors().drop(batch.errors)))
        }
    }

    // Storage.

    private suspend fun queue(rows: List<PlayRow>) {
        if (rows.isEmpty() || !sends()) return
        savePlays((plays() + rows).takeLast(Stats.QUEUE_PLAYS))
    }

    private suspend fun clearQueues() {
        savePlays(emptyList())
        progress.putString(KEY_UI, Store.encodeToString(UiMap, emptyMap()))
        progress.putString(KEY_ERRORS, Store.encodeToString(ErrorList, emptyList()))
    }

    private suspend fun update(key: String, change: (OpenBoard) -> OpenBoard) {
        val all = boards()
        val entry = all.firstOrNull { it.key == key } ?: return
        val changed = change(entry)
        if (changed != entry) saveBoards(all.map { if (it.key == key) changed else it })
    }

    private suspend fun nextSeq(): Int {
        val n = (progress.string(KEY_SEQ).first()?.toIntOrNull() ?: 0) + 1
        progress.putString(KEY_SEQ, n.toString())
        return n
    }

    internal suspend fun boards(): List<OpenBoard> = read(KEY_OPEN, BoardList)
    internal suspend fun plays(): List<PlayRow> = read(KEY_PLAYS, PlayList)
    internal suspend fun errors(): List<ErrorRow> = read(KEY_ERRORS, ErrorList)
    internal suspend fun uiCounts(): Map<String, Int> =
        progress.string(KEY_UI).first()?.let { runCatching { Store.decodeFromString(UiMap, it) }.getOrNull() }.orEmpty()

    private suspend fun <T> read(key: String, serializer: kotlinx.serialization.KSerializer<List<T>>): List<T> =
        progress.string(key).first()?.let { runCatching { Store.decodeFromString(serializer, it) }.getOrNull() }.orEmpty()

    private suspend fun saveBoards(all: List<OpenBoard>) = progress.putString(KEY_OPEN, Store.encodeToString(BoardList, all))
    private suspend fun savePlays(all: List<PlayRow>) = progress.putString(KEY_PLAYS, Store.encodeToString(PlayList, all))

    companion object {
        // Keys in the progress file, so the web's backup carries them. Never rename.
        internal const val KEY_OPEN = "stats_open"
        internal const val KEY_PLAYS = "stats_plays"
        internal const val KEY_UI = "stats_ui"
        internal const val KEY_ERRORS = "stats_errors"
        internal const val KEY_SEQ = "stats_seq"

        internal const val FORGET_DAYS = 120
        internal const val KEEP_BOARDS = 400
        internal const val KEEP_UI = 500
        internal const val MAX_REQUESTS = 5

        private val Store = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        private val BoardList = ListSerializer(OpenBoard.serializer())
        private val PlayList = ListSerializer(PlayRow.serializer())
        private val ErrorList = ListSerializer(ErrorRow.serializer())
        private val UiMap = MapSerializer(String.serializer(), Int.serializer())

        private var instance: StatsRecorder? = null

        /**
         * The process's one recorder, made on first use with the two files it keeps its data in. Its work runs on a scope of
         * its own, so a screen going away (a write on the way out included) never cancels what it asked for.
         */
        fun shared(
            progress: KeyValueStore,
            launch: KeyValueStore,
            clock: StatsClock,
            random: (Int) -> ByteArray,
            post: suspend (String, String) -> Boolean,
            platform: String,
            app: String,
        ): StatsRecorder = instance ?: StatsRecorder(
            progress, launch, clock, random, post, Stats.ENDPOINT, platform, app, CoroutineScope(SupervisorJob() + Dispatchers.Default),
        ).also { instance = it }

        /** [millis] as `YYYY-MM-DDTHH:MM:SSZ`. */
        fun utcStamp(millis: Long): String {
            val secs = millis.floorDiv(1000L)
            val day = LocalDate.fromEpochDays(secs.floorDiv(86_400L))
            val s = secs.mod(86_400L).toInt()
            fun two(n: Int) = n.toString().padStart(2, '0')
            return "${day}T${two(s / 3600)}:${two(s / 60 % 60)}:${two(s % 60)}Z"
        }
    }
}

/** The app's recorder, provided by `DaybookApp`; null where nothing is recorded (previews, tests, the walkthrough). */
val LocalStats = staticCompositionLocalOf<StatsRecorder?> { null }

/** What the play screen tells analytics about its one board; null where nothing is recorded. */
class BoardTrack(
    /** The board is on screen: [first], the player's first board of the puzzle; [resumed], a saved game picked up again. */
    val opened: (first: Boolean, resumed: Boolean) -> Unit,
    val played: (BoardCounts) -> Unit,
    val solved: (BoardCounts) -> Unit,
    val lost: (BoardCounts) -> Unit,
    /** The walkthrough was closed on this board: [finished] on its last frame, else skipped. */
    val walkthrough: (finished: Boolean) -> Unit,
    /** A share card was opened from the finish frame. */
    val shared: () -> Unit,
    /** A UI event (`Stats.UI_EVENTS`). */
    val event: (String) -> Unit,
)
