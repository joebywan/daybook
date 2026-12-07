package com.joebywan.daybook.stats

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The report, exactly as the receiver (`stats/apps-script/`) validates it: schema 1. A request that breaks it is dropped
 * there without a word, so `StatsPayloadTest` checks what this builds with a checker of its own.
 */
@Serializable
data class StatsReport(
    val schema: Int = Stats.SCHEMA,
    val install: String,
    val app: String,
    val platform: String,
    val store: String,
    val send: SendInfo,
    val plays: List<PlayRow>,
    val ui: List<UiRow>,
    val errors: List<ErrorRow>,
)

/** The device and settings at the moment of sending (the `sends` tab). Nothing that identifies the device. */
@Serializable
data class SendInfo(
    val language: String,
    val screen: String,
    val look: String,
    val dark: Boolean,
    val reducedMotion: Boolean,
    val fontScale: String,
    val reminder: Boolean,
    val streak: Int,
    val levels: Int,
    val trainingPassed: Int,
)

/** One board that ended: solved, lost, or abandoned (opened and not solved when the day it was last played ended). */
@Serializable
data class PlayRow(
    val game: String,
    val seq: Int,
    val puzzle: String,
    val tier: String,
    val mode: String,
    val board: String,
    val played: String,
    val hour: Int,
    val result: String,
    val seconds: Int,
    val moves: Int,
    val hints: Int,
    val fallbacks: Int,
    val taught: String,
    val undos: Int,
    val restarts: Int,
    val first: Boolean,
    val walkthrough: String,
    val three: Boolean,
    val from: String,
    val next: String,
    val shared: Boolean,
)

/** How often an [event] (`Stats.UI_EVENTS`) happened on one finished local [date]. */
@Serializable
data class UiRow(val date: String, val event: String, val count: Int)

/** An uncaught exception: when ([at], UTC to the second), the puzzle on screen if any, and the trace. */
@Serializable
data class ErrorRow(val at: String, val puzzle: String, val trace: String)

internal val ReportJson = Json { encodeDefaults = true }

/** One request's worth: how many of each queue it takes from the front, and its [body]. */
data class StatsBatch(val plays: Int, val ui: Int, val errors: Int, val body: String)

object StatsPayload {

    /**
     * The first request's worth of the queues: at most [Stats.MAX_PLAYS] plays, [Stats.MAX_UI] UI rows and
     * [Stats.MAX_ERRORS] errors, halved (the longest first) until the encoded body is within [Stats.BODY_BUDGET_BYTES]. Null when
     * there is nothing to send. What is left goes in the next request.
     */
    fun batch(
        install: String,
        app: String,
        platform: String,
        store: String,
        send: SendInfo,
        plays: List<PlayRow>,
        ui: List<UiRow>,
        errors: List<ErrorRow>,
    ): StatsBatch? {
        var p = minOf(plays.size, Stats.MAX_PLAYS)
        var u = minOf(ui.size, Stats.MAX_UI)
        var e = minOf(errors.size, Stats.MAX_ERRORS)
        while (p + u + e > 0) {
            val body = ReportJson.encodeToString(
                StatsReport(
                    install = install, app = app, platform = platform, store = store, send = send,
                    plays = plays.take(p), ui = ui.take(u), errors = errors.take(e).map { it.copy(trace = it.trace.take(Stats.MAX_TRACE)) },
                )
            )
            if (body.encodeToByteArray().size <= Stats.BODY_BUDGET_BYTES) return StatsBatch(p, u, e, body)
            when {
                p >= u && p > 0 -> p /= 2
                u > 0 -> u /= 2
                else -> e -= 1
            }
        }
        return null
    }

    /** [body] laid out for reading, for Settings' "What's sent". */
    fun readable(body: String): String =
        runCatching { PrettyJson.encodeToString(Json.parseToJsonElement(body)) }.getOrDefault(body)

    private val PrettyJson = Json { prettyPrint = true }
}
