package app.autospace.car

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r231: keyboard field identity, fullscreen takeover decision, and
 * navigation-card rules. The probe-side classification itself is
 * pinned by the node harness over probe.js pure helpers; these pin
 * the shell-side decisions that consume its reports.
 */
class BrowserR231Test {

    private val field = BrowserFieldState(3, "f1:2", "text", "hello")
    private val password = BrowserFieldState(3, "f1:3", "password", "")

    @Test
    fun backgroundTabFocusNeverApplies() {
        assertTrue(fieldFocusApplies(3, 3))
        assertFalse(fieldFocusApplies(3, 4))
        assertFalse(fieldFocusApplies(-1, 3))
    }

    @Test
    fun blurClosesOnlyForCurrentField() {
        assertTrue(fieldBlurCloses(field, 3, "f1:2"))
        // A late blur from the previous field cannot cancel a fresh focus.
        assertFalse(fieldBlurCloses(field, 3, "f1:1"))
        assertFalse(fieldBlurCloses(field, 4, "f1:2"))
        assertFalse(fieldBlurCloses(null, 3, "f1:2"))
    }

    @Test
    fun pageValueSyncAppliesOnlyToCurrentNonPasswordField() {
        assertTrue(fieldValueApplies(field, 3, "f1:2"))
        assertFalse(fieldValueApplies(field, 3, "f1:9"))
        assertFalse(fieldValueApplies(password, 3, "f1:3"))
        assertTrue(password.masked)
        assertFalse(field.masked)
    }

    @Test
    fun dateTimeFamilyHints() {
        assertEquals("Date: YYYY-MM-DD", fieldFormatHint("date"))
        assertEquals("Time: HH:MM", fieldFormatHint("time"))
        assertEquals("Month: YYYY-MM", fieldFormatHint("month"))
        assertEquals("Week: YYYY-Www", fieldFormatHint("week"))
        assertEquals(
            "Date and time: YYYY-MM-DDTHH:MM",
            fieldFormatHint("datetime-local"),
        )
        assertNull(fieldFormatHint("text"))
        assertNull(fieldFormatHint("password"))
    }

    @Test
    fun takeoverDirectUrlDefaultOn() {
        assertTrue(
            fullscreenTakeoverApplies(
                globalOn = true, siteOff = false,
                url = "https://example.com/movie.mp4",
                drm = false, registeredUrls = emptyList(),
            ),
        )
        assertTrue(
            fullscreenTakeoverApplies(
                globalOn = true, siteOff = false,
                url = "https://example.com/live.m3u8?token=1",
                drm = false, registeredUrls = emptyList(),
            ),
        )
    }

    @Test
    fun takeoverFallsBackInPage() {
        // Setting off, per-site off, DRM, blob/MSE, and unplayable
        // URLs all stay in the page with picture-fit only.
        assertFalse(
            fullscreenTakeoverApplies(false, false, "https://e.com/a.mp4", false, emptyList()),
        )
        assertFalse(
            fullscreenTakeoverApplies(true, true, "https://e.com/a.mp4", false, emptyList()),
        )
        assertFalse(
            fullscreenTakeoverApplies(true, false, "https://e.com/a.mp4", true, emptyList()),
        )
        assertFalse(
            fullscreenTakeoverApplies(true, false, "blob:https://e.com/123", false, emptyList()),
        )
        assertFalse(
            fullscreenTakeoverApplies(true, false, "https://e.com/watch", false, emptyList()),
        )
        assertFalse(
            fullscreenTakeoverApplies(true, false, "", false, emptyList()),
        )
    }

    @Test
    fun takeoverUsesMediaNetRegistryUrl() {
        // A manifest the finder registered counts even without a
        // media extension in its path.
        assertTrue(
            fullscreenTakeoverApplies(
                globalOn = true, siteOff = false,
                url = "https://cdn.example.com/stream/abc",
                drm = false,
                registeredUrls = listOf("https://cdn.example.com/stream/abc"),
            ),
        )
    }

    @Test
    fun navCardVisibilityAndDragGate() {
        assertTrue(navCardVisible(navigating = true, fullscreenVideo = true))
        assertFalse(navCardVisible(navigating = false, fullscreenVideo = true))
        assertFalse(navCardVisible(navigating = true, fullscreenVideo = false))
        assertTrue(navCardDragApplies(moving = false))
        assertFalse(navCardDragApplies(moving = true))
    }

    @Test
    fun navCardOffsetClampsToFrame() {
        // Default anchor is bottom right: offsets only move left/up.
        assertEquals(
            0f to 0f,
            clampNavCardOffset(50f, 50f, 1000f, 600f, 300f, 132f),
        )
        assertEquals(
            -676f to -444f,
            clampNavCardOffset(-900f, -900f, 1000f, 600f, 300f, 132f),
        )
        assertEquals(
            -100f to -50f,
            clampNavCardOffset(-100f, -50f, 1000f, 600f, 300f, 132f),
        )
    }

    @Test
    fun switchCarriesRateAndVolumeOnce() {
        VideoPositionSync.clear()
        VideoPositionSync.setSwitch("https://e.com/a.mp4", 42_000L, 1.5f, 0.4f)
        assertEquals(1.5f to 0.4f, VideoPositionSync.consumeSwitchRateVolume("https://e.com/a.mp4"))
        assertEquals(null to null, VideoPositionSync.consumeSwitchRateVolume("https://e.com/a.mp4"))
        assertEquals(42_000L, VideoPositionSync.consumeSwitch("https://e.com/a.mp4"))
        VideoPositionSync.clear()
    }

    @Test
    fun takeoverStateConsumesOnceForItsUrl() {
        BrowserTakeoverState.clear()
        BrowserTakeoverState.begin(7, "https://e.com/a.mp4", 1.25f, 0.8f)
        assertTrue(BrowserTakeoverState.active)
        assertNull(BrowserTakeoverState.consumeFor("https://e.com/other.mp4"))
        assertEquals(
            Triple(7, 1.25f, 0.8f),
            BrowserTakeoverState.consumeFor("https://e.com/a.mp4"),
        )
        assertFalse(BrowserTakeoverState.active)
    }
}
