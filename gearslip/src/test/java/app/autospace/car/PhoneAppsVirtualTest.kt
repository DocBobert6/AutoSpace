package app.autospace.car

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r236/r237/r238 phone-apps experiment: the provider and state
 * decisions, the trusted display flags, touch mapping, and the
 * label/key/reader pin. The shell legs themselves (display
 * creation, launch, input) are device checks; what is pinned
 * here is every decision the app process makes before asking
 * Shevery or Shizuku for anything.
 */
class PhoneAppsVirtualTest {

    @Test
    fun `provider decision prefers Shevery when both installed`() {
        assertEquals(PrivilegeProvider.NONE, privilegeProvider(sheveryInstalled = false, shizukuInstalled = false))
        assertEquals(PrivilegeProvider.SHEVERY, privilegeProvider(sheveryInstalled = true, shizukuInstalled = false))
        assertEquals(PrivilegeProvider.SHIZUKU, privilegeProvider(sheveryInstalled = false, shizukuInstalled = true))
        // Both installed: Shevery is the named provider (r237 default).
        assertEquals(PrivilegeProvider.SHEVERY, privilegeProvider(sheveryInstalled = true, shizukuInstalled = true))
        assertEquals("com.hamondev.shevery", SHEVERY_PACKAGE)
        assertEquals("moe.shizuku.privileged.api", SHIZUKU_PACKAGE)
    }

    @Test
    fun `off wins over every provider state`() {
        assertEquals(
            PhoneAppsVirtualState.OFF,
            phoneAppsVirtualState(enabled = false, provider = PrivilegeProvider.SHEVERY, binderRunning = true, granted = true),
        )
        assertEquals(
            PhoneAppsVirtualState.OFF,
            phoneAppsVirtualState(enabled = false, provider = PrivilegeProvider.NONE, binderRunning = false, granted = false),
        )
    }

    @Test
    fun `neither installed is missing and names both options`() {
        assertEquals(
            PhoneAppsVirtualState.PROVIDER_MISSING,
            phoneAppsVirtualState(enabled = true, provider = PrivilegeProvider.NONE, binderRunning = false, granted = false),
        )
        val guidance = providerMissingGuidance()
        assertTrue(guidance.contains("Shevery"))
        assertTrue(guidance.contains("Shizuku"))
        assertTrue(guidance.contains("Compatibility Stubs"))
    }

    @Test
    fun `shevery only stopped asks for compatibility stubs`() {
        val provider = privilegeProvider(sheveryInstalled = true, shizukuInstalled = false)
        assertEquals(
            PhoneAppsVirtualState.PROVIDER_STOPPED,
            phoneAppsVirtualState(enabled = true, provider = provider, binderRunning = false, granted = false),
        )
        val guidance = providerStoppedGuidance(provider)
        assertTrue(guidance.contains("Shevery"))
        assertTrue(guidance.contains("Compatibility Stubs"))
        assertTrue(guidance.contains("recheck"))
    }

    @Test
    fun `shevery ready and grant label names shevery`() {
        val provider = privilegeProvider(sheveryInstalled = true, shizukuInstalled = false)
        assertEquals(
            PhoneAppsVirtualState.NEEDS_GRANT,
            phoneAppsVirtualState(enabled = true, provider = provider, binderRunning = true, granted = false),
        )
        assertEquals(
            PhoneAppsVirtualState.READY,
            phoneAppsVirtualState(enabled = true, provider = provider, binderRunning = true, granted = true),
        )
        assertEquals("Grant in Shevery", providerGrantLabel(provider))
    }

    @Test
    fun `shizuku only keeps the shizuku words`() {
        val provider = privilegeProvider(sheveryInstalled = false, shizukuInstalled = true)
        assertEquals(
            PhoneAppsVirtualState.PROVIDER_STOPPED,
            phoneAppsVirtualState(enabled = true, provider = provider, binderRunning = false, granted = false),
        )
        assertEquals(
            PhoneAppsVirtualState.READY,
            phoneAppsVirtualState(enabled = true, provider = provider, binderRunning = true, granted = true),
        )
        assertEquals("Grant in Shizuku", providerGrantLabel(provider))
        assertTrue(providerStoppedGuidance(provider).contains("Shizuku"))
    }

    @Test
    fun `display flags carry trusted decorations and touch`() {
        val flags = VirtualDisplayFlags.forSdk(35)
        assertTrue(flags and VirtualDisplayFlags.VIRTUAL_DISPLAY_FLAG_TRUSTED != 0)
        // r240: decorations kept at Robert's word — back within
        // the app and system navigation stay reachable.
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
    fun `flags obey display manager validation rules`() {
        // r239: beta.29 device evidence — PUBLIC plus
        // CAN_SHOW_WITH_INSECURE_KEYGUARD (1 shl 5,
        // SHOW_WHEN_LOCKED_INSECURE, private-only) throws
        // IllegalArgumentException at create. Every rule the
        // platform checks for this set, pinned:
        for (sdk in listOf(31, 34, 35, 37)) {
            val flags = VirtualDisplayFlags.forSdk(sdk)
            assertTrue(flags and VirtualDisplayFlags.PUBLIC != 0)
            assertEquals(0, flags and (1 shl 5))
            // ALWAYS_UNLOCKED only valid off the default group.
            if (flags and VirtualDisplayFlags.ALWAYS_UNLOCKED != 0) {
                assertTrue(flags and VirtualDisplayFlags.OWN_DISPLAY_GROUP != 0)
            }
            // Decorations and own focus require TRUSTED.
            if (flags and VirtualDisplayFlags.SHOULD_SHOW_SYSTEM_DECORATIONS != 0 ||
                flags and VirtualDisplayFlags.OWN_FOCUS != 0
            ) {
                assertTrue(flags and VirtualDisplayFlags.VIRTUAL_DISPLAY_FLAG_TRUSTED != 0)
            }
            // Landscape lock (r240): no rotates-with-content (1 shl 7).
            assertEquals(0, flags and VirtualDisplayFlags.ROTATES_WITH_CONTENT)
            // Own content only, never auto-mirror (1 shl 4); not secure (1 shl 2).
            assertEquals(0, flags and (1 shl 4))
            assertEquals(0, flags and (1 shl 2))
        }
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

    @Test
    fun `shell identity names the shell package and uid`() {
        // r238: the UserService runs as uid 2000, so its system
        // calls must name com.android.shell, not AutoSpace.
        assertEquals("com.android.shell", SHELL_PACKAGE)
        assertEquals(2000, SHELL_UID)
    }

    @Test
    fun `stage errors name the leg that failed`() {
        assertEquals(
            "Could not create the car display (create): SecurityException: packageName must match the owner uid",
            phoneAppsStageError(
                PhoneAppsStage.CREATE,
                "SecurityException: packageName must match the owner uid",
            ),
        )
        assertTrue(
            phoneAppsStageError(PhoneAppsStage.LAUNCH, "refused")
                .startsWith("Could not launch the app on the car display (launch): "),
        )
        assertTrue(
            phoneAppsStageError(PhoneAppsStage.INJECT, "refused")
                .startsWith("Could not send input to the car display (inject): "),
        )
        assertTrue(
            phoneAppsStageError(PhoneAppsStage.BIND, null).endsWith("no reason given"),
        )
        // Already stage-named by the shell half: never wrapped twice.
        val named = phoneAppsStageError(PhoneAppsStage.CREATE, "refused")
        assertEquals(named, phoneAppsStageError(PhoneAppsStage.CREATE, named))
    }

    @Test
    fun `default home launcher is refused with a labelled message`() {
        // r243 (Robert, beta.33): Otto Launcher is the default HOME
        // and crashed when forced onto the car display. The refusal
        // names the app and the reason; every other app launches.
        val refusal = phoneAppHomeRefusal("Otto Launcher", isDefaultHome = true)
        assertTrue(refusal!!.startsWith("Otto Launcher is your home launcher"))
        assertTrue(refusal.contains("cannot open as a phone app here"))
        assertTrue(refusal.contains("crashes the launcher"))
        assertNull(phoneAppHomeRefusal("Twitch", isDefaultHome = false))
        assertNull(phoneAppHomeRefusal("Some Other Launcher", isDefaultHome = false))
    }
}
