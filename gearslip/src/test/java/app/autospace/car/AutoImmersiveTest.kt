package app.autospace.car

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r235 auto-immersive: the pure trigger, every exception, and the
 * setting wiring pinned label to key to reader. The Settings row
 * reads "Auto-immersive fullscreen" (CarSettingsScreen), writes
 * through CarSettings.setAutoImmersiveDelay to the stored key
 * below, and CarUi reads CarSettings.autoImmersiveDelay into
 * AutoImmersiveDriver; these pin the values that chain carries.
 */
class AutoImmersiveTest {

    private fun fire(
        delay: AutoImmersiveDelay = AutoImmersiveDelay.SEC8,
        idleMs: Long = 8_000,
        eligible: Boolean = true,
        keyboard: Boolean = false,
        dialog: Boolean = false,
        maneuver: Boolean = false,
        gate: Boolean = false,
        already: Boolean = false,
    ) = autoImmersiveShouldFire(delay, idleMs, eligible, keyboard, dialog, maneuver, gate, already)

    @Test
    fun firesAfterIdleOnEligibleSurface() {
        assertTrue(fire())
        assertFalse(fire(idleMs = 7_999))
        assertTrue(fire(delay = AutoImmersiveDelay.SEC5, idleMs = 5_000))
        assertFalse(fire(delay = AutoImmersiveDelay.SEC10, idleMs = 9_999))
        assertTrue(fire(delay = AutoImmersiveDelay.SEC10, idleMs = 10_000))
    }

    @Test
    fun offNeverFires() {
        assertFalse(fire(delay = AutoImmersiveDelay.OFF, idleMs = 600_000))
    }

    @Test
    fun everyExceptionBlocks() {
        assertFalse(fire(eligible = false))
        assertFalse(fire(keyboard = true))
        assertFalse(fire(dialog = true))
        assertFalse(fire(maneuver = true))
        assertFalse(fire(gate = true))
        assertFalse(fire(already = true))
    }

    @Test
    fun blockedMirrorsExceptions() {
        assertFalse(autoImmersiveBlocked(true, false, false, false, false))
        assertTrue(autoImmersiveBlocked(false, false, false, false, false))
        assertTrue(autoImmersiveBlocked(true, true, false, false, false))
        assertTrue(autoImmersiveBlocked(true, false, true, false, false))
        assertTrue(autoImmersiveBlocked(true, false, false, true, false))
        assertTrue(autoImmersiveBlocked(true, false, false, false, true))
    }

    @Test
    fun settingWiringPinned() {
        assertEquals("car_auto_immersive_delay", CarSettings.KEY_AUTO_IMMERSIVE)
        assertEquals(
            listOf("Off", "5 seconds", "8 seconds", "10 seconds"),
            AutoImmersiveDelay.entries.map { it.label },
        )
        assertEquals(listOf(0, 5, 8, 10), AutoImmersiveDelay.entries.map { it.seconds })
        // Default is 8 seconds, including for missing or unknown stored values.
        assertEquals(AutoImmersiveDelay.SEC8, AutoImmersiveDelay.fromStored(null))
        assertEquals(AutoImmersiveDelay.SEC8, AutoImmersiveDelay.fromStored(""))
        assertEquals(AutoImmersiveDelay.SEC8, AutoImmersiveDelay.fromStored("bogus"))
        assertEquals(AutoImmersiveDelay.OFF, AutoImmersiveDelay.fromStored("OFF"))
        assertEquals(AutoImmersiveDelay.SEC5, AutoImmersiveDelay.fromStored("SEC5"))
        assertEquals(AutoImmersiveDelay.SEC10, AutoImmersiveDelay.fromStored("SEC10"))
    }

    // r241 (Robert): fullscreen is for apps, phone apps and the
    // video player — never the map on the main page.
    @Test
    fun homeMapNeverEligible() {
        assertFalse(autoImmersiveSurfaceEligible(CarScreen.Home))
        // And the trigger cannot fire there however long the idle.
        assertFalse(fire(eligible = autoImmersiveSurfaceEligible(CarScreen.Home), idleMs = 600_000))
        assertTrue(autoImmersiveBlocked(autoImmersiveSurfaceEligible(CarScreen.Home), false, false, false, false))
    }

    @Test
    fun eligibleAppSurfaces() {
        assertTrue(autoImmersiveSurfaceEligible(CarScreen.VideoPlayer(listOf("u"), listOf(null), 0)))
        assertTrue(autoImmersiveSurfaceEligible(CarScreen.Media))
        assertTrue(autoImmersiveSurfaceEligible(CarScreen.Browse))
        for (id in listOf("web", "phone", "phoneapps", "dialer", "games", "books")) {
            assertTrue(id, autoImmersiveSurfaceEligible(CarScreen.App(id)))
        }
    }

    @Test
    fun deniedSurfaces() {
        assertFalse(autoImmersiveSurfaceEligible(CarScreen.Apps))
        assertFalse(autoImmersiveSurfaceEligible(CarScreen.Dashboard))
        assertFalse(autoImmersiveSurfaceEligible(CarScreen.Weather))
        assertFalse(autoImmersiveSurfaceEligible(CarScreen.VehicleData))
        assertFalse(autoImmersiveSurfaceEligible(CarScreen.Settings))
        assertFalse(autoImmersiveSurfaceEligible(CarScreen.Messages("com.example")))
        assertFalse(autoImmersiveSurfaceEligible(CarScreen.Notifications()))
        // Settings opened as an app, and any unknown app id, deny by default.
        assertFalse(autoImmersiveSurfaceEligible(CarScreen.App("settings")))
        assertFalse(autoImmersiveSurfaceEligible(CarScreen.App("unknown-app")))
        assertFalse(autoImmersiveSurfaceEligible(CarScreen.App("")))
    }
}
