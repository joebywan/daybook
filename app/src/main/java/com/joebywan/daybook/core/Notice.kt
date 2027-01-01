package com.joebywan.daybook.core

/**
 * A message from the developer, shown once over whatever screen the app opens on (`ui/NoticeDialog.kt`).
 *
 * To post one, edit [current] and merge: it ships with the next release, inside the app (a notice is never fetched).
 * Give each new message a new [Message.id]; a player sees an id once, then never again. Null shows nothing.
 */
object Notice {

    /**
     * Leaving a puzzle out of Levels (issue #613, 1.56): where to do it, that another puzzle takes its place and that
     * Settings brings it back, with a line each for the Nonogram zoom button and the Drag hand setting in the same
     * release. It asks whether leaving out helps, so it keeps the feedback button. It replaced the break reminder's.
     */
    val current: Message? = Message(
        id = "2027-01-levels-leave-out",
        title = "Leave a puzzle out of Levels",
        body = """
            Is there a puzzle you don't enjoy that keeps turning up in Levels? You can now leave it out. In Levels, tap the small circle in the corner of a puzzle you haven't solved yet, and another puzzle takes its place.

            Changed your mind? Settings has Puzzles in Levels, where you can bring it back or leave out others.

            Also new: big Nonogram boards have a zoom button in the corner, and Settings has a Drag hand choice, so the count shown while you drag stays clear of your hand.

            I'd like to hear whether leaving puzzles out makes Levels better for you.
        """.trimIndent(),
        feedback = true,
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
