package com.joebywan.daybook.core

/**
 * A message from the developer, shown once over whatever screen the app opens on (`ui/NoticeDialog.kt`).
 *
 * To post one, edit [current] and merge: it ships with the next release, inside the app (a notice is never fetched).
 * Give each new message a new [Message.id]; a player sees an id once, then never again. Null shows nothing.
 */
object Notice {

    /**
     * The break reminder (`ui/play/RestPrompt.kt`, 1.55): what it does and where to turn it off. An announcement, not a
     * request for thoughts, so it has no feedback button or address ([Message.feedback]). It replaced "About stats".
     */
    val current: Message? = Message(
        id = "2026-12-break-reminder",
        title = "A nudge to take a break",
        body = """
            After about half an hour of puzzles, Daybook will now suggest a short break when you finish one: look up, stretch, and have a drink of water.

            If you'd like, it can walk you through a two-minute screen break: look far away, a few slow blinks, shoulder rolls, a stretch. Or tap Not now and carry on. It asks at most once every half hour, and a few minutes away from the app starts the count again.

            Don't want it? Tap Don't ask again, or turn off Break reminder in Settings. You can also take a screen break from Settings any time.
        """.trimIndent(),
        feedback = false,
    )

    const val FEEDBACK_EMAIL = "daybookfeedback@knowhowit.com.au"

    /** [feedback]: offer Send feedback and show the address; false for a notice that only tells. */
    data class Message(val id: String, val title: String, val body: String, val feedback: Boolean = true)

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
