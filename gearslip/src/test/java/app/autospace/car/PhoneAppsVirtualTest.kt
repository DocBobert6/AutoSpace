package app.autospace.car

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r236 phone-apps experiment: the state decision, the trusted
 * display flags, touch mapping, and the label/key/reader pin.
 * The shell legs themselves (display creation, launch, input)
 * are device checks; what is pinned here is every decision the
 * app process makes before asking Shizuku for anything.
 */
class PhoneAppsVirtualTest {

    @Test
    fun `off wins over every Shizuku state`() {
        assertEquals(
            PhoneAppsVirtualState.OFF,
            phoneAppsVirtualState(enabled = false, shizukuInstalled = true, shizukuRunning = true, granted = true),
        )
        assertEquals(
            PhoneAppsVirtualState.OFF,
            phoneAppsVirtualState(enabled = false, shizukuInstalled = false, shizukuRunning = false, granted = false),
        )
    }

    @Test
    fun `missing stopped and ungranted are distinct honest states`() {
        assertEquals(
            PhoneAppsVirtualState.SHIZUKU_MISSING,
            phoneAppsVirtualState(enabled = true, shizukuInstalled = false, shizukuRunning = false, granted = false),
        )
        assertEquals(
            PhoneAppsVirtualState.SHIZUKU_STOPPED,
            phoneAppsVirtualState(enabled = true, shizukuInstalled = true, shizukuRunning = false, granted = false),
        )
        assertEquals(
            PhoneAppsVirtualState.NEEDS_GRANT,
            phoneAppsVirtualState(enabled = true, shizukuInstalled = true, shizukuRunning = true, granted = false),
        )
        assertEquals(
            PhoneAppsVirtualState.READY,
            phoneAppsVirtualState(enabled = true, shizukuInstalled = true, shizukuRunning = true, granted = true),
        )
    }

    @Test
    fun `display flags carry trusted decorations and touch`() {
        val flags = VirtualDisplayFlags.forSdk(35)
        assertTrue(flags and VirtualDisplayFlags.VIRTUAL_DISPLAY_FLAG_TRUSTED != 0)
        assertTrue(flags and VirtualDisplayFlags.SHOULD_SHOW_SYSTEM_DECORATIONS != 0)
        assertTrue(flags and VirtualDisplayFlags.SUPPORTS_TOUCH != 0)
        assertTrue(flags and VirtualDisplayFlags.PUBLIC != 0)
        assertTrue(flags and VirtualDisplayFlags.OWN_CONTENT_ONLY != 0)
        assertTrue(flags and VirtualDisplayFlags.OWN_DISPLAY_GROUP != 0)
        assertTrue(flags and VirtualDisplayFlags.OWN_FOCUS != 0)
        // The trusted bit is the platform value, not a guess.
        assertEquals(1 shl 10, VirtualDisplayFlags.VIRTUAL_DISPLAY_FLAG_TRUSTED)
    }

    @Test
    fun `own focus is not sent to older platforms`() {
        val flags = VirtualDisplayFlags.forSdk(31)
        assertEquals(0, flags and VirtualDisplayFlags.OWN_FOCUS)
        assertTrue(flags and VirtualDisplayFlags.VIRTUAL_DISPLAY_FLAG_TRUSTED != 0)
    }

    @Test
    fun `touch mapping scales and clamps into the display`() {
        assertEquals(400f to 240f, mapVirtualTouch(400f, 240f, 800, 480, 800, 480))
        assertEquals(799f to 479f, mapVirtualTouch(900f, 900f, 800, 480, 800, 480))
        assertEquals(0f to 0f, mapVirtualTouch(-5f, -5f, 800, 480, 800, 480))
        assertEquals(400f to 240f, mapVirtualTouch(200f, 120f, 400, 240, 800, 480))
        assertEquals(0f to 0f, mapVirtualTouch(10f, 10f, 0, 0, 800, 480))
    }

    @Test
    fun `label key and default stay pinned together`() {
        assertEquals("Phone apps on car screen (experimental)", PHONE_APPS_VIRTUAL_LABEL)
        assertEquals("car_phone_apps_virtual", CarSettings.KEY_PHONE_APPS_VIRTUAL)
        // Default off: a fresh process reads false until the
        // stored value is loaded, and the stored default is false.
        assertEquals(false, CarSettings.phoneAppsVirtual.value)
    }

    @Test
    fun `ceilings name DRM keyboard and the gate`() {
        val ceilings = phoneAppsVirtualCeilings()
        assertTrue(ceilings.contains("DRM"))
        assertTrue(ceilings.contains("keyboard"))
        assertTrue(ceilings.contains("passenger"))
    }
}
