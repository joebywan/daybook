package com.joebywan.daybook.stats

import com.joebywan.daybook.ui.play.NextKind
import com.joebywan.daybook.ui.play.NextOption

/**
 * Analytics (`docs/stats-reporting.md`): what the app records about the puzzles played and sends to the developer's Google
 * Sheet. The rules that must not be broken:
 *
 * - [ENDPOINT] empty means nothing is ever sent: no request at all.
 * - Consent is decided once ([StatsMode.decide]) and only the player ever moves it towards sending.
 * - The payload ([StatsPayload]) is a contract shared with the receiver in `stats/apps-script/`, which drops a request
 *   that breaks it without a word: change both together, and the schema number with them.
 */
object Stats {

    /** The Apps Script web app's URL (deployed 2026-12-07; redeploy as a new version of the same deployment to keep it). Empty: sending is off and the app makes no network request at all. */
    const val ENDPOINT = "https://script.google.com/macros/s/AKfycbwoOZHSqNFUcQLZDMyuvSb5MVpQtdItVdkP0GUxBmDAx_P1zqfeEPjMm__5PhF6Bp-8/exec"

    const val SCHEMA = 1

    /** The receiver's limits per request. */
    const val MAX_BODY_BYTES = 64 * 1024

    /** What a request is held to, measured on its encoded bytes: under [MAX_BODY_BYTES] with room to spare. */
    const val BODY_BUDGET_BYTES = 60 * 1024
    const val MAX_PLAYS = 200
    const val MAX_UI = 200
    const val MAX_ERRORS = 5
    const val MAX_TRACE = 8000

    /** The longest `taught` the receiver takes, in characters. */
    const val MAX_TAUGHT = 4000

    /** What waits on the device: the oldest plays go first when there are more. */
    const val QUEUE_PLAYS = 500

    /** Nothing is sent twice within this long. */
    const val SEND_GAP_MS = 10L * 60 * 1000

    /** The UI events the app counts; the receiver holds the same list, so a new one is added to both. */
    val UI_EVENTS: List<String> = listOf(
        "mode-daily", "mode-random", "mode-levels", "mode-training", "tier-tap", "tier-swipe", "archive", "stats",
        "techniques", "settings", "rules-sheet", "guide-link", "hint", "show-me", "walkthrough-replay", "training-start",
        "training-pass", "levels-screen", "reminder-opened",
    )

    /** How a board was opened (a play row's `from`). */
    val FROM: List<String> = listOf(
        "home", "three", "next-puzzle", "easier-daily", "harder-daily", "random", "another", "easier", "harder", "archive",
        "level", "next-in-level", "calendar", "resume",
    )

    /** What the finish frame was left by (a play row's `next`); blank unless solved. */
    val NEXT: List<String> = listOf(
        "next-puzzle", "easier-daily", "harder-daily", "random", "another", "easier", "harder", "next-in-level",
        "next-level", "done", "home", "left",
    )

    /** The `next` value of a finish-frame button ([NextOption] from `nextOptions` and `levelNextOptions`). */
    fun nextOf(option: NextOption): String = when (option.kind) {
        NextKind.TODAY -> "next-puzzle"
        NextKind.DAILY -> if (option.label.startsWith("Easier")) "easier-daily" else "harder-daily"
        NextKind.RANDOM -> when {
            option.label.startsWith("Another") -> "another"
            option.label.startsWith("Easier") -> "easier"
            option.label.startsWith("Harder") -> "harder"
            else -> "random"
        }
        NextKind.LEVEL -> if (option.puzzleId != null) "next-in-level" else "next-level"
        NextKind.DONE -> if (option.label == "Home") "home" else "done"
    }

    /**
     * The `from` of the board a finish-frame button opens: its `next`, except that a whole next level (which has no `from`
     * of its own) counts as going on in the levels.
     */
    fun fromOf(option: NextOption): String = nextOf(option).let { if (it == "next-level") "next-in-level" else it }
}

/**
 * Who sends: `stats_mode`, a launch preference. [ON] is a default (a new Play or web player, told on the welcome);
 * [ASK] waits for Home's one card; [YES] and [NO] are the player's own answers.
 */
enum class StatsMode(val key: String) {
    ON("on"), ASK("ask"), YES("yes"), NO("no");

    val sends: Boolean get() = this == ON || this == YES

    companion object {
        fun of(stored: String?): StatsMode? = entries.firstOrNull { it.key == stored }

        /**
         * The mode the first launch of the analytics build stores, and every launch after keeps: a stored mode is never
         * changed here, so nothing the app detects later (Play taking over updates of an F-Droid install) can move a player
         * towards sending. Only a new player from Play or the web starts [ON]; one who [hasPlayed] before this build, or
         * came from anywhere else or nowhere known, is asked.
         */
        fun decide(stored: StatsMode?, hasPlayed: Boolean, source: InstallSource): StatsMode = when {
            stored != null -> stored
            hasPlayed -> ASK
            source == InstallSource.PLAY || source == InstallSource.WEB -> ON
            else -> ASK
        }
    }
}

/** Where the app came from, as the report's `store` says it: anything but Play on Android is `fdroid`. */
enum class InstallSource(val key: String) {
    PLAY("play"), FDROID("fdroid"), WEB("web");

    companion object {
        /** From Android's installer package: only Google Play's counts as Play; anything else, or none, is not. */
        fun ofInstaller(installer: String?): InstallSource = if (installer == "com.android.vending") PLAY else FDROID
    }
}

/** A version 4 UUID, lower case, from 16 random [bytes] (the install ID). */
fun uuidV4(bytes: ByteArray): String {
    require(bytes.size == 16)
    val b = bytes.copyOf()
    b[6] = ((b[6].toInt() and 0x0f) or 0x40).toByte()
    b[8] = ((b[8].toInt() and 0x3f) or 0x80).toByte()
    val hex = b.joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
    return "${hex.substring(0, 8)}-${hex.substring(8, 12)}-${hex.substring(12, 16)}-${hex.substring(16, 20)}-${hex.substring(20)}"
}

/** 16 random hex digits (a board's game id). */
fun gameIdOf(bytes: ByteArray): String = bytes.take(8).joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }

/** The report's `app`: the version name's leading `1.54.412`, without the commit or anything after a space; always three numbers. */
fun appVersionOf(name: String): String {
    val parts = name.trim().substringBefore(' ').substringBefore('(').split('.').map { p -> p.filter(Char::isDigit).take(7) }
    // The receiver wants three numbers: a local build's `1.53` (no run number) becomes `1.53.0`.
    return (parts + listOf("0", "0", "0")).take(3).joinToString(".") { it.ifEmpty { "0" } }
}

/** A trace as it is kept: led by the build it happened on, within the report's limit. */
fun crashTrace(app: String, trace: String): String = "build $app\n$trace".take(Stats.MAX_TRACE)

/** The report's `fontScale`. */
fun fontScaleOf(scale: Float): String = when {
    scale <= 1.15f -> "1.0"
    scale <= 1.45f -> "1.3"
    else -> "larger"
}

/** The report's `screen`, by the window's shorter and longer side in dp. */
fun screenOf(widthDp: Float, heightDp: Float): String {
    val short = minOf(widthDp, heightDp)
    return when {
        short < 600f -> "phone"
        widthDp >= 840f && widthDp > heightDp -> "wide"
        else -> "tablet"
    }
}

/** The report's `language`: the device's two or three letter language code, or `und`. */
fun languageOf(tag: String): String {
    val lang = tag.substringBefore('-').substringBefore('_').lowercase()
    return if (lang.length in 2..3 && lang.all { it in 'a'..'z' }) lang else "und"
}
