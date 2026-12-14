package app.autospace.car

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** r232 pure-logic coverage: settings inventory, ETP, De-AMP,
 * stay-here, custom filter URL, force zoom, copy URL, bookmarks
 * HTML, overlay media pick. No Android, no Compose. */
class BrowserR232Test {

    @Test
    fun settingsInventoryIdsUniqueAndTakeoverPairOnOnePage() {
        val ids = BROWSER_SETTINGS_INVENTORY.map { it.first }
        assertEquals(ids.size, ids.toSet().size)
        val pages = BROWSER_SETTINGS_INVENTORY.toMap()
        assertEquals(
            BrowserSettingsCategory.PAGE, pages["fullscreenTakeoverGlobal"],
        )
        assertEquals(
            pages["fullscreenTakeoverGlobal"], pages["fullscreenTakeoverSite"],
        )
        assertEquals(
            pages["videoPopupGlobal"], pages["videoPopupSite"],
        )
    }

    @Test
    fun settingsCategoryOrderIsTheMenuOrder() {
        assertEquals(
            listOf(
                BrowserSettingsCategory.THIS_SITE,
                BrowserSettingsCategory.PRIVACY,
                BrowserSettingsCategory.PAGE,
                BrowserSettingsCategory.DOWNLOADS,
                BrowserSettingsCategory.SEARCH,
                BrowserSettingsCategory.LIBRARY,
                BrowserSettingsCategory.BROWSER,
            ),
            BrowserSettingsCategory.values().toList(),
        )
        assertTrue(
            BrowserSettingsCategory.values().all {
                it.title.isNotBlank() && it.description.isNotBlank()
            },
        )
    }

    @Test
    fun etpDefaultsStrictAndParsesStored() {
        assertEquals("strict", etpLevelFromStored(null))
        assertEquals("strict", etpLevelFromStored("junk"))
        assertEquals("strict", etpLevelFromStored("strict"))
        assertEquals("basic", etpLevelFromStored("basic"))
        assertEquals("off", etpLevelFromStored("off"))
        assertEquals("Strict", etpLevelLabel("strict"))
        assertEquals("Basic", etpLevelLabel("basic"))
        assertEquals("Off", etpLevelLabel("off"))
    }

    @Test
    fun deAmpCacheAndViewerForms() {
        assertEquals(
            "https://www.example.com/news/story",
            deAmpUrl(
                "https://www-google-com.cdn.ampproject.org/c/s/" +
                    "www.example.com/news/story",
            ),
        )
        assertEquals(
            "https://example.com/a",
            deAmpUrl("https://example-com.cdn.ampproject.org/v/s/example.com/a"),
        )
        assertEquals(
            "https://example.com/a",
            deAmpUrl("https://www.google.com/amp/s/example.com/a"),
        )
    }

    @Test
    fun deAmpPublisherFormsAndTracking() {
        assertEquals(
            "https://example.com/news/story",
            deAmpUrl("https://example.com/news/story/amp"),
        )
        assertEquals(
            "https://example.com/news/story",
            deAmpUrl("https://example.com/news/story/amp/"),
        )
        assertEquals(
            "https://example.com/news/story?id=7",
            deAmpUrl("https://example.com/news/story?amp=1&id=7"),
        )
        assertEquals(
            "https://example.com/news/story",
            deAmpUrl("https://example.com/news/story?output=amp"),
        )
        assertEquals(
            "https://example.com/news/story?id=7",
            deAmpUrl(
                "https://example.com/news/story/amp?amp_js_v=1&id=7",
            ),
        )
    }

    @Test
    fun deAmpNonMisfiresAndIdempotent() {
        assertNull(deAmpUrl("https://example.com/amp"))
        assertNull(deAmpUrl("https://example.com/amp/story"))
        assertNull(deAmpUrl("https://example.com/news/story"))
        val once = deAmpUrl("https://example.com/news/story/amp")
        assertEquals("https://example.com/news/story", once)
        assertNull(deAmpUrl(once!!))
        assertEquals(
            "https://example.com/news/story/amp",
            deAmpIfEnabled("https://example.com/news/story/amp", false),
        )
    }

    @Test
    fun stayHereSuppressesAsk() {
        assertTrue(externalSchemeAskNeeded("example.com", emptySet()))
        assertFalse(
            externalSchemeAskNeeded("example.com", setOf("example.com")),
        )
        assertTrue(externalSchemeAskNeeded("", setOf("example.com")))
    }

    @Test
    fun customFilterListUrlValidation() {
        assertTrue(
            customFilterListUrlValid("https://lists.example.com/rules.txt"),
        )
        assertFalse(customFilterListUrlValid("http://lists.example.com/r.txt"))
        assertFalse(customFilterListUrlValid("https://localhost/rules.txt"))
        assertFalse(customFilterListUrlValid("not a url"))
        assertFalse(customFilterListUrlValid(""))
    }

    @Test
    fun forceZoomViewportRewrite() {
        assertEquals(
            "width=device-width, initial-scale=1, user-scalable=yes",
            forceZoomViewportContent(
                "width=device-width, initial-scale=1, " +
                    "maximum-scale=1, user-scalable=no",
            ),
        )
        assertEquals(
            "user-scalable=yes", forceZoomViewportContent(""),
        )
        assertEquals(
            "width=device-width, user-scalable=yes",
            forceZoomViewportContent(
                "width=device-width, minimum-scale=0.5",
            ),
        )
    }

    @Test
    fun copyPageUrlAppliesOnlyToWebPages() {
        assertTrue(copyPageUrlApplies("https://example.com/", false))
        assertTrue(copyPageUrlApplies("http://example.com/", false))
        assertFalse(copyPageUrlApplies("about:blank", false))
        assertFalse(copyPageUrlApplies("https://example.com/", true))
    }

    @Test
    fun bookmarksHtmlRoundTrip() {
        val bookmarks = listOf(
            SavedPage("https://example.com/", "Example & Co"),
            SavedPage("https://news.example.org/a?b=1", "News"),
        )
        val html = bookmarksToHtml(bookmarks)
        assertEquals(bookmarks, bookmarksFromHtml(html))
    }

    @Test
    fun bookmarksImportParsesAndDedupes() {
        val html = """
            <DL><p>
            <DT><A HREF="https://a.example.com/">A</A>
            <DT><A HREF="https://a.example.com/">A again</A>
            <DT><A HREF="javascript:alert(1)">Bad</A>
            <DT><A HREF='https://b.example.com/'>B &amp; C</A>
            </DL>
        """.trimIndent()
        val parsed = bookmarksFromHtml(html)
        assertEquals(2, parsed.size)
        assertEquals("B & C", parsed[1].title)
        val merged = mergeImportedBookmarks(
            listOf(SavedPage("https://a.example.com/", "Kept")),
            parsed,
            cap = 200,
        )
        assertEquals(2, merged.size)
        assertEquals("Kept", merged[0].title)
        val capped = mergeImportedBookmarks(
            listOf(SavedPage("https://a.example.com/", "A")),
            parsed,
            cap = 1,
        )
        assertEquals(1, capped.size)
    }

    @Test
    fun overlayMediaPickThroughTransparentOnly() {
        val video = HitStackEntry(
            "video", transparent = false, mediaUrl = "https://x.example.com/v.mp4",
        )
        assertEquals(
            "https://x.example.com/v.mp4",
            mediaUnderTransparentOverlay(
                listOf(
                    HitStackEntry("div", transparent = true, mediaUrl = null),
                    HitStackEntry("div", transparent = true, mediaUrl = null),
                    video,
                ),
            ),
        )
        assertNull(
            mediaUnderTransparentOverlay(
                listOf(HitStackEntry("div", transparent = false, mediaUrl = null), video),
            ),
        )
        assertNull(
            mediaUnderTransparentOverlay(
                listOf(
                    HitStackEntry(
                        "video", transparent = false,
                        mediaUrl = "blob:https://x.example.com/1",
                    ),
                ),
            ),
        )
        assertNull(mediaUnderTransparentOverlay(emptyList()))
    }
}
