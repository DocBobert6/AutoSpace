package app.autospace.car

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r242 phone-apps UX bundle: chrome summon rules, exit-pill
 * visibility, shortcut and voice resolution, recents, media
 * keys, per-app choices, and the Home-never-immersive pin
 * re-walked beside the new maneuver-card exception.
 */
class PhoneAppsUxTest {

    @Test
    fun contentTouchNeverSummonsChrome() {
        assertFalse(chromeSummonApplies(ChromeSummonSource.CONTENT_TOUCH))
        for (source in listOf(
            ChromeSummonSource.EDGE_SWIPE,
            ChromeSummonSource.EDGE_TAB,
            ChromeSummonSource.BACK,
            ChromeSummonSource.KNOB,
            ChromeSummonSource.RAIL_USE,
        )) {
            assertTrue(source.name, chromeSummonApplies(source))
        }
        assertEquals(4, PHONE_APPS_CHROME_FADE_SEC)
        assertTrue(PHONE_APPS_SLIVER_WIDTH_DP <= 8f)
        assertTrue(PHONE_APPS_SLIVER_ALPHA < 0.5f)
    }

    @Test
    fun exitPillHiddenUntilSummonedOverPhoneApp() {
        // Hidden chrome over Twitch: no pill over the chat.
        assertFalse(exitPillVisible(immersive = true, summoned = false, phoneAppsRunning = true))
        assertTrue(exitPillVisible(immersive = true, summoned = true, phoneAppsRunning = true))
        assertFalse(exitPillVisible(immersive = false, summoned = true, phoneAppsRunning = true))
        // Other surfaces keep the always-reachable pill.
        assertTrue(exitPillVisible(immersive = true, summoned = false, phoneAppsRunning = false))
    }

    @Test
    fun homeNeverEligibleAndManeuverCardRidesOverPhoneApps() {
        assertFalse(autoImmersiveSurfaceEligible(CarScreen.Home))
        assertTrue(autoImmersiveSurfaceEligible(CarScreen.App("phoneapps")))
        assertTrue(maneuverBlocksImmersive(maneuverNeeded = true, phoneAppsRunning = false))
        assertFalse(maneuverBlocksImmersive(maneuverNeeded = true, phoneAppsRunning = true))
        assertFalse(maneuverBlocksImmersive(maneuverNeeded = false, phoneAppsRunning = true))
    }

    @Test
    fun shortcutLaunchesOnlyWhenReady() {
        assertEquals(
            ShortcutLaunch.LAUNCH,
            shortcutLaunchDecision(PhoneAppsVirtualState.READY),
        )
        for (state in listOf(
            PhoneAppsVirtualState.OFF,
            PhoneAppsVirtualState.PROVIDER_MISSING,
            PhoneAppsVirtualState.PROVIDER_STOPPED,
            PhoneAppsVirtualState.NEEDS_GRANT,
        )) {
            assertEquals(state.name, ShortcutLaunch.GUIDANCE, shortcutLaunchDecision(state))
            val words = shortcutGuidance("Twitch", state, PrivilegeProvider.SHEVERY)
            assertTrue(state.name, words.contains("Twitch"))
        }
        assertTrue(
            shortcutGuidance("Twitch", PhoneAppsVirtualState.PROVIDER_STOPPED, PrivilegeProvider.SHEVERY)
                .contains("Compatibility Stubs"),
        )
        assertEquals("phoneapp:tv.twitch.android.app", PHONE_APP_PREFIX + "tv.twitch.android.app")
    }

    @Test
    fun recentsNewestFirstNoRepeatsCapped() {
        assertEquals(listOf("a"), phoneAppsRecentsAfter(emptyList(), "a"))
        assertEquals(listOf("b", "a"), phoneAppsRecentsAfter(listOf("a"), "b"))
        assertEquals(listOf("a", "b"), phoneAppsRecentsAfter(listOf("b", "a"), "a"))
        val many = (1..10).map { "pkg$it" }
        assertEquals(8, phoneAppsRecentsAfter(many, "new").size)
        assertEquals("new", phoneAppsRecentsAfter(many, "new").first())
    }

    @Test
    fun mediaKeysForwardOnlyWhilePhoneAppRuns() {
        for (key in listOf(
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            KeyEvent.KEYCODE_MEDIA_PLAY,
            KeyEvent.KEYCODE_MEDIA_PAUSE,
            KeyEvent.KEYCODE_MEDIA_NEXT,
            KeyEvent.KEYCODE_MEDIA_PREVIOUS,
            KeyEvent.KEYCODE_MEDIA_STOP,
        )) {
            assertEquals(key, mediaKeyForPhoneApp(key, phoneAppsRunning = true))
            assertNull(mediaKeyForPhoneApp(key, phoneAppsRunning = false))
        }
        assertNull(mediaKeyForPhoneApp(KeyEvent.KEYCODE_BACK, phoneAppsRunning = true))
        assertNull(mediaKeyForPhoneApp(KeyEvent.KEYCODE_VOLUME_UP, phoneAppsRunning = true))
    }

    @Test
    fun voicePhoneAppResolutionCarWinsExact() {
        val car = listOf("Browser", "Phone", "Spotify", "Settings")
        val phone = listOf("Twitch", "YouTube", "Spotify", "Phone")
        // No car version: the phone app opens.
        assertEquals("Twitch", voicePhoneAppMatch(car, phone, "twitch"))
        assertEquals("YouTube", voicePhoneAppMatch(car, phone, "youtube"))
        // Exact car match wins over the same phone app.
        assertNull(voicePhoneAppMatch(car, phone, "spotify"))
        assertNull(voicePhoneAppMatch(car, phone, "phone"))
        // Fuzzy phone match with no car match at all.
        assertEquals("Twitch", voicePhoneAppMatch(car, phone, "twit"))
        // Nothing matches.
        assertNull(voicePhoneAppMatch(car, phone, "netflix"))
        assertNull(voicePhoneAppMatch(car, phone, ""))
    }

    @Test
    fun perAppChoicesDefaultsAndRoundTrip() {
        val defaults = PhoneAppPrefs()
        assertEquals(PhoneAppDensity.STANDARD, defaults.density)
        assertFalse(defaults.startImmersive)
        assertEquals(320, phoneAppDensityDpi(320, defaults))
        assertEquals(
            272,
            phoneAppDensityDpi(320, PhoneAppPrefs(PhoneAppDensity.COMPACT, startImmersive = true)),
        )
        assertEquals(
            368,
            phoneAppDensityDpi(320, PhoneAppPrefs(PhoneAppDensity.LARGE)),
        )
        val prefs = mapOf(
            "tv.twitch.android.app" to PhoneAppPrefs(PhoneAppDensity.LARGE, startImmersive = true),
            "com.google.android.youtube" to PhoneAppPrefs(PhoneAppDensity.COMPACT),
        )
        assertEquals(prefs, decodePhoneAppPrefs(encodePhoneAppPrefs(prefs)))
        assertEquals(emptyMap<String, PhoneAppPrefs>(), decodePhoneAppPrefs(""))
        assertEquals(emptyMap<String, PhoneAppPrefs>(), decodePhoneAppPrefs("garbage"))
        assertEquals(PhoneAppDensity.STANDARD, PhoneAppDensity.fromStored("bogus"))
        // Cycle order: Compact -> Standard -> Large -> Compact.
        assertEquals(PhoneAppDensity.STANDARD, PhoneAppDensity.COMPACT.next())
        assertEquals(PhoneAppDensity.LARGE, PhoneAppDensity.STANDARD.next())
        assertEquals(PhoneAppDensity.COMPACT, PhoneAppDensity.LARGE.next())
    }

    @Test
    fun firstRunCardNamesTheCeilings() {
        val text = phoneAppsFirstRunText()
        assertTrue(text.contains("Shevery"))
        assertTrue(text.contains("Compatibility Stubs"))
        assertTrue(text.contains("DRM"))
        assertTrue(text.contains("black"))
        assertTrue(text.contains("keyboard"))
        assertTrue(text.contains("does not need to stay on"))
    }
}
