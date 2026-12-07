package com.joebywan.daybook.core

/**
 * A message from the developer, shown once over whatever screen the app opens on (`ui/NoticeDialog.kt`).
 *
 * To post one, edit [current] and merge: it ships with the next release, inside the app (a notice is never fetched).
 * Give each new message a new [Message.id]; a player sees an id once, then never again. Null shows nothing.
 */
object Notice {

    /**
     * What changed when the app began sending puzzle stats (`docs/stats-reporting.md`, "Draft notice"). It replaced
     * "Thinking about stats", which promised a tap-to-send button and no internet access. A player who is asked
     * (`StatsMode.ASK`) meets Home's card after it, so the words fit both.
     */
    val current: Message? = Message(
        id = "2026-12-about-stats",
        title = "About stats",
        body = """
            Daybook now sends a few numbers about the puzzles you play: which ones, how long they took, whether you finished, and how many hints you used. It's so I can see which puzzles people enjoy and which daily boards are too hard.

            There's no name, account or location in it, and nothing you type. You can see exactly what's sent, or turn it off, in Settings. The game still works completely offline.

            Thanks to everyone who wrote in about the idea. If you have thoughts, I'd still like to hear them.
        """.trimIndent(),
    )

    const val FEEDBACK_EMAIL = "daybookfeedback@knowhowit.com.au"

    data class Message(val id: String, val title: String, val body: String)

    /** A mailto link with the notice's title as the subject, so replies sort themselves. */
    fun feedbackLink(message: Message): String = "mailto:$FEEDBACK_EMAIL?subject=" + percentEncode("Daybook: ${message.title}")

    /** RFC 3986 percent-encoding of UTF-8 bytes. Hand-rolled: `java.net.URLEncoder` is not on the web (and writes `+`). */
    internal fun percentEncode(text: String): String = buildString {
        for (byte in text.encodeToByteArray()) {
            val b = byte.toInt() and 0xFF
            val c = b.toChar()
            if (b < 0x80 && (c.isLetterOrDigit() || c in "-._~")) append(c)
            else append('%').append(b.toString(16).uppercase().padStart(2, '0'))
        }
    }
}
