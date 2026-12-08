package com.joebywan.daybook

import com.joebywan.daybook.core.Notice
import org.junit.Assert.assertEquals
import org.junit.Test

class NoticeTest {

    /** Against the JDK's encoder, which writes '+' for a space and leaves '*' alone where RFC 3986 encodes it. */
    @Test
    fun percentEncodingMatchesTheJdk() {
        val text = "Daybook: thoughts & \"stats\" — ça va? 100%/*~"
        val jdk = java.net.URLEncoder.encode(text, "UTF-8").replace("+", "%20").replace("*", "%2A").replace("%7E", "~")
        assertEquals(jdk, Notice.percentEncode(text))
    }

    @Test
    fun feedbackLinkCarriesTheTitle() {
        val link = Notice.feedbackLink(Notice.Message("x", "Hi there", ""))
        assertEquals("mailto:daybookfeedback@knowhowit.com.au?subject=Daybook%3A%20Hi%20there", link)
    }

    /** The break reminder's notice only tells: no Send feedback, no address, and its words match what the app does. */
    @Test
    fun theBreakNoticeAsksForNothing() {
        val n = Notice.current!!
        assertEquals("2026-12-break-reminder", n.id)
        assertEquals(false, n.feedback)
        for (s in listOf("@", "feedback", "hear", "thoughts")) assertEquals(s, false, n.body.contains(s, ignoreCase = true))
        for (s in listOf("half an hour", "Not now", "Don't ask again", "Break reminder", "drink of water")) {
            assertEquals(s, true, n.body.contains(s))
        }
        assertEquals(true, Notice.Message("x", "y", "z").feedback)
    }
}
