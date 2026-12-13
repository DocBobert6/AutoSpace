package app.autospace.car

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r229: field sync moved into the Gecko probe content script
 * (field-focus / field-blur native messages, set-field /
 * submit-field / blur-field port messages in probe.js) — the
 * WebView FOCUS_TRACKING_JS bridge is gone with the engine. The
 * JVM suite cannot run the content script, so this pins the
 * shell-side pure half that replaced the reader WebView:
 * readerParagraphs turns probe-sanitized HTML into paragraphs.
 */
class BrowserFieldSyncTest {

    @Test
    fun readerParagraphsSplitsBlocksAndStripsTags() {
        val html = "<h1>Title</h1><p>First <em>para</em>.</p>" +
            "<p>Second &amp; last.</p><ul><li>One</li><li>Two</li></ul>"
        assertEquals(
            listOf("Title", "First para.", "Second & last.", "One", "Two"),
            readerParagraphs(html),
        )
    }

    @Test
    fun readerParagraphsDropsBlankBlocks() {
        assertTrue(readerParagraphs("<p>  </p><p></p>").isEmpty())
        assertEquals(listOf("Only"), readerParagraphs("<p>Only</p>"))
    }
}
