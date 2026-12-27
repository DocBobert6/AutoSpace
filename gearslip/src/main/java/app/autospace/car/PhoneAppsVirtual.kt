package app.autospace.car

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import android.os.Parcel
import android.view.Surface
import app.autospace.GearslipLog
import java.util.concurrent.Executors
import rikka.shizuku.Shizuku

/**
 * r236: phone apps on the car screen, experimental and off by
 * default. The mechanism is the one AnyAuto (GitMag/AnyAuto,
 * GPL-3.0) proved: a second half of the app runs through Shizuku
 * with the shell user's rights, creates a trusted virtual display
 * at car size that ordinary phone apps can open on, and sends
 * input to it; the display draws straight into a surface the car
 * UI already owns, with no video encoding in between. This is a
 * clean-room implementation of that mechanism from the public
 * Android and Shizuku APIs — no AnyAuto code is copied (see
 * NOTICE.md). AutoSpace differs from AnyAuto in the host: there
 * is no Car App Library surface here, the car UI is AutoSpace's
 * own projected frame, so the virtual display renders into a
 * SurfaceView inside that frame.
 *
 * r237: Shevery is supported as well as Shizuku, by the legacy
 * route: Shevery's Compatibility Stubs deliver the same legacy
 * Shizuku binder through the ${applicationId}.shizuku provider
 * already declared, so the proven UserService below is reused
 * unchanged. Shevery's native API would need its own Maven repo,
 * provider and permission and is unproven here, so it is not
 * used. Either provider may deliver the binder; Shevery is
 * preferred for naming and guidance when both are installed.
 *
 * r238: the shell half must name the shell's own package.
 * The UserService process runs as the shell user (uid 2000)
 * but the Context Shizuku hands it still carries AutoSpace's
 * package, and the platform refuses a virtual display whose
 * owner package does not belong to the calling uid
 * ("packageName must match the owner uid" — every launch on
 * beta.28). The service therefore resolves a com.android.shell
 * package context and uses that identity for display
 * creation, activity launch and input injection alike; see
 * PhoneAppsVirtualService. Failures now name their stage
 * (create / launch / inject) instead of surfacing a raw
 * exception as the only text.
 *
 * Ceilings, labelled in the UI as well as here: Shevery or
 * Shizuku must be installed, running and granted (it stops at
 * every reboot until started again); DRM and secure-window apps
 * (banking, some
 * video) show black; the phone keyboard (IME) may not appear on
 * the virtual display; rotation and resize are best-effort — the
 * display is created at the car frame's size and resized with
 * the surface, and a portrait-only app stays portrait inside it.
 */

/** The Settings label; pinned to the stored key by test. */
const val PHONE_APPS_VIRTUAL_LABEL = "Phone apps on car screen (experimental)"

/** Shizuku's own package, named in the manifest queries so its presence is visible. */
const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"

/** Shevery's package, likewise named in the manifest queries (r237). */
const val SHEVERY_PACKAGE = "com.hamondev.shevery"

/**
 * The shell user's own package (r238). The UserService process
 * runs as uid [SHELL_UID], so every system-service call it makes
 * must name this package, not AutoSpace's, or the platform
 * rejects it for an owner-uid mismatch.
 */
const val SHELL_PACKAGE = "com.android.shell"

/** The shell user's uid, which the UserService process runs as. */
const val SHELL_UID = 2000

/** Which leg of a phone-app launch failed (r238 diagnostics). */
enum class PhoneAppsStage { BIND, CREATE, LAUNCH, INJECT }

/**
 * A failure in words, naming its stage first (r238): the driver
 * and a device report can tell a display that never created
 * from an app that would not launch or input that never landed,
 * instead of reading a bare exception message.
 */
fun phoneAppsStageError(stage: PhoneAppsStage, detail: String?): String {
    val clean = detail?.trim()?.takeIf { it.isNotEmpty() } ?: "no reason given"
    // Already stage-named by the shell half: do not wrap twice.
    if (clean.contains("(${stage.name.lowercase()})")) return clean
    return when (stage) {
        PhoneAppsStage.BIND ->
            "Could not start the shell service (bind): $clean"
        PhoneAppsStage.CREATE ->
            "Could not create the car display (create): $clean"
        PhoneAppsStage.LAUNCH ->
            "Could not launch the app on the car display (launch): $clean"
        PhoneAppsStage.INJECT ->
            "Could not send input to the car display (inject): $clean"
    }
}

/**
 * r243: the default home launcher cannot open as a phone app.
 * Its activity is already the home task root on the phone, and
 * Android runs it as the home screen (idle screen and dock) for
 * a trusted display with system decorations. Forcing that same
 * single-task home activity onto the car display with an
 * explicit NEW_TASK launch asks the system to move or duplicate
 * the home task on a landscape display the portrait-locked
 * launcher never asked for, and the launcher dies (Robert,
 * beta.33: "Crashes trying to open Otto Launcher", his default
 * HOME; no AutoSpace Java trace was filed, which fits the crash
 * being the launcher's or the system's, not AutoSpace's). The
 * honest answer is a labelled refusal before any display is
 * created, never a forced launch. A launcher that is not the
 * default home is an ordinary app here and launches normally.
 * Pure, so the decision is pinned by test.
 */
fun phoneAppHomeRefusal(label: String, isDefaultHome: Boolean): String? =
    if (!isDefaultHome) {
        null
    } else {
        "$label is your home launcher, so it cannot open as a phone app here. " +
            "Android already runs it as the home screen for this display, and " +
            "forcing a second copy onto the car display crashes the launcher. " +
            "Pick another app; your home screen stays where it is."
    }

/**
 * The package of the default HOME activity, or null when none is
 * set (the resolver stub answers "android" then) or the query
 * itself refuses. Guarded with runCatching, which catches
 * Throwable, so a package-manager failure reads as "not the home
 * launcher" and the launch legs keep their own stage errors.
 * Needs the MAIN/HOME queries entry in the manifest for package
 * visibility in the app process; the shell process sees all.
 */
fun defaultHomePackage(context: Context): String? = runCatching {
    val intent = Intent(Intent.ACTION_MAIN)
        .addCategory(Intent.CATEGORY_HOME)
        .addCategory(Intent.CATEGORY_DEFAULT)
    context.packageManager
        .resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        ?.activityInfo?.packageName
        ?.takeIf { it != "android" }
}.getOrNull()

/**
 * Which privilege provider the phone has (r237). SHEVERY and
 * SHIZUKU both deliver the legacy binder this feature speaks;
 * NONE means neither app is installed.
 */
enum class PrivilegeProvider(val displayName: String) {
    SHEVERY("Shevery"),
    SHIZUKU("Shizuku"),
    NONE("Shevery or Shizuku"),
}

/**
 * The provider decision, pure: Shevery is preferred when both
 * are installed (the default Robert's own phone needs), then
 * Shizuku, then neither.
 */
fun privilegeProvider(sheveryInstalled: Boolean, shizukuInstalled: Boolean): PrivilegeProvider =
    when {
        sheveryInstalled -> PrivilegeProvider.SHEVERY
        shizukuInstalled -> PrivilegeProvider.SHIZUKU
        else -> PrivilegeProvider.NONE
    }

/** The grant button names the actual provider (r237). */
fun providerGrantLabel(provider: PrivilegeProvider): String =
    "Grant in ${provider.displayName}"

/**
 * Guidance when a provider is installed but no binder arrived.
 * For Shevery the missing piece is usually its Compatibility
 * Stubs switch, which is what delivers the legacy binder.
 */
fun providerStoppedGuidance(provider: PrivilegeProvider): String = when (provider) {
    PrivilegeProvider.SHEVERY ->
        "Shevery is installed but AutoSpace has not received its binder. " +
            "Start Shevery on the phone, enable Compatibility Stubs in " +
            "Shevery Settings (the legacy Shizuku apps support), then recheck. " +
            "After a reboot Shevery needs starting again."
    PrivilegeProvider.SHIZUKU ->
        "Shizuku is installed but its service is stopped. Open Shizuku " +
            "on the phone and start it — after a reboot it needs starting " +
            "again — then recheck."
    PrivilegeProvider.NONE ->
        "Install Shevery or Shizuku on the phone, start it, then recheck."
}

/** Guidance when neither provider is installed: both options named (r237). */
fun providerMissingGuidance(): String =
    "This experiment runs phone apps on a car-sized display created " +
        "through Shevery or Shizuku, with the shell user's rights. " +
        "Install Shevery (and enable Compatibility Stubs in its Settings) " +
        "or Shizuku on the phone, start it, then come back. No root is needed."

/** Where the spike stands before any app is picked. Pure, so every state is testable. */
enum class PhoneAppsVirtualState {
    /** The setting is off; no provider has been touched. */
    OFF,

    /** Neither Shevery nor Shizuku is installed on the phone. */
    PROVIDER_MISSING,

    /** A provider is installed but its binder has not arrived. */
    PROVIDER_STOPPED,

    /** The binder is live but AutoSpace has not been granted. */
    NEEDS_GRANT,

    /** Granted: the picker may open. */
    READY,
}

/** The state decision, in one place: off wins, then missing, stopped, grant, ready. */
fun phoneAppsVirtualState(
    enabled: Boolean,
    provider: PrivilegeProvider,
    binderRunning: Boolean,
    granted: Boolean,
): PhoneAppsVirtualState = when {
    !enabled -> PhoneAppsVirtualState.OFF
    provider == PrivilegeProvider.NONE -> PhoneAppsVirtualState.PROVIDER_MISSING
    !binderRunning -> PhoneAppsVirtualState.PROVIDER_STOPPED
    !granted -> PhoneAppsVirtualState.NEEDS_GRANT
    else -> PhoneAppsVirtualState.READY
}

/**
 * Virtual-display flags. PUBLIC, PRESENTATION and OWN_CONTENT_ONLY
 * are the public SDK constants; the rest are @SystemApi values
 * from the platform DisplayManager, spelled as shifts so the
 * numbers stay auditable. Audited flag by flag against
 * DisplayManagerService validation (r239, after beta.29 device
 * evidence): PUBLIC (other apps may launch here; without it the
 * display is private to its owner), PRESENTATION (presentation
 * category), OWN_CONTENT_ONLY (never mirror the phone; excludes
 * AUTO_MIRROR), SUPPORTS_TOUCH (injected touches land),
 * DESTROY_CONTENT_ON_REMOVAL
 * (no orphaned tasks), SHOULD_SHOW_SYSTEM_DECORATIONS (status
 * bar and navigation dock kept at Robert's word, r240: back
 * within the app and system navigation must stay reachable;
 * inert without TRUSTED), TRUSTED (load-bearing: decorations,
 * input without a touch on the display, hosting another app's
 * activity; only a privileged caller may create one),
 * OWN_DISPLAY_GROUP (own group, which ALWAYS_UNLOCKED requires:
 * it is only valid off the default group), ALWAYS_UNLOCKED
 * (car display stays usable while the phone is locked), and
 * OWN_FOCUS on API 34+ (own focus; requires TRUSTED).
 * Deliberately absent: CAN_SHOW_WITH_INSECURE_KEYGUARD
 * (1 shl 5, SHOW_WHEN_LOCKED_INSECURE) is private-display-only
 * and mutually exclusive with PUBLIC — sending both threw
 * "Public display must not be marked as
 * SHOW_WHEN_LOCKED_INSECURE" on device (beta.29); locked-phone
 * use comes from ALWAYS_UNLOCKED instead. SECURE is absent, so
 * DRM/secure windows stay black, as the UI states.
 * ROTATES_WITH_CONTENT is deliberately absent (r240): the
 * display is created at the car frame's landscape size and
 * stays landscape; a portrait-locked app letterboxes inside
 * it instead of rotating the car display.
 * Decorations geometry (r240): the display is created at the
 * surface's exact size beside the rail, so the status bar and
 * dock occupy their own bands inside that rect and the app
 * receives the matching insets; our own chrome (rail, exit
 * pill) is kept clear of those bands instead of removing the
 * decorations.
 */
object VirtualDisplayFlags {
    const val PUBLIC = 1 shl 0
    const val PRESENTATION = 1 shl 1
    const val OWN_CONTENT_ONLY = 1 shl 3
    const val SUPPORTS_TOUCH = 1 shl 6
    const val ROTATES_WITH_CONTENT = 1 shl 7
    const val DESTROY_CONTENT_ON_REMOVAL = 1 shl 8
    const val SHOULD_SHOW_SYSTEM_DECORATIONS = 1 shl 9
    const val VIRTUAL_DISPLAY_FLAG_TRUSTED = 1 shl 10
    const val OWN_DISPLAY_GROUP = 1 shl 11
    const val ALWAYS_UNLOCKED = 1 shl 12
    const val OWN_FOCUS = 1 shl 14

    /** The flag set for [sdkInt]; newer flags are only sent where the platform knows them. */
    fun forSdk(sdkInt: Int): Int {
        var flags = PUBLIC or PRESENTATION or OWN_CONTENT_ONLY or
            SUPPORTS_TOUCH or DESTROY_CONTENT_ON_REMOVAL or
            SHOULD_SHOW_SYSTEM_DECORATIONS or VIRTUAL_DISPLAY_FLAG_TRUSTED or
            OWN_DISPLAY_GROUP or ALWAYS_UNLOCKED
        if (sdkInt >= 34) flags = flags or OWN_FOCUS
        return flags
    }
}

/**
 * Maps a touch in the surface view to virtual-display pixels.
 * The surface view and the display are created at the same size,
 * so this is normally the identity; the scale-and-clamp keeps a
 * resize race (surface changed, display not yet) from sending
 * touches outside the app.
 */
fun mapVirtualTouch(
    x: Float,
    y: Float,
    viewWidth: Int,
    viewHeight: Int,
    displayWidth: Int,
    displayHeight: Int,
): Pair<Float, Float> {
    if (viewWidth <= 0 || viewHeight <= 0 || displayWidth <= 0 || displayHeight <= 0) {
        return 0f to 0f
    }
    val mappedX = (x * displayWidth / viewWidth).coerceIn(0f, (displayWidth - 1).toFloat())
    val mappedY = (y * displayHeight / viewHeight).coerceIn(0f, (displayHeight - 1).toFloat())
    return mappedX to mappedY
}

/** Binder transaction codes shared with [PhoneAppsVirtualService]. */
object PhoneAppsVirtualProtocol {
    const val CREATE_DISPLAY = 1
    const val LAUNCH = 2
    const val TOUCH = 3
    const val KEY = 4
    const val RELEASE_DISPLAY = 5
    const val RESIZE_DISPLAY = 6
    const val PING = 7

    /** Shizuku's destroy transaction for a UserService; the process must exit itself. */
    const val DESTROY = 16777115
}

/**
 * Live provider answers, each guarded: calling the legacy API
 * with no binder throws. The binder itself is provider-neutral —
 * Shizuku, or Shevery's Compatibility Stubs, delivers it through
 * the same .shizuku provider — so ping/grant go through the
 * Shizuku client either way (r237).
 */
object PrivilegeStatus {
    private fun packageInstalled(context: Context, packageName: String): Boolean = runCatching {
        context.packageManager.getPackageInfo(packageName, 0)
        true
    }.getOrDefault(false)

    fun sheveryInstalled(context: Context): Boolean = packageInstalled(context, SHEVERY_PACKAGE)

    fun shizukuInstalled(context: Context): Boolean = packageInstalled(context, SHIZUKU_PACKAGE)

    fun provider(context: Context): PrivilegeProvider =
        privilegeProvider(sheveryInstalled(context), shizukuInstalled(context))

    fun running(): Boolean = runCatching { Shizuku.pingBinder() }.getOrDefault(false)

    fun granted(): Boolean = running() && runCatching {
        Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    }.getOrDefault(false)

    fun state(context: Context, enabled: Boolean): PhoneAppsVirtualState =
        phoneAppsVirtualState(enabled, provider(context), running(), granted())
}

/**
 * The app-process half: binds the shell UserService and speaks
 * the parcel protocol to it. One session at a time; every call
 * is guarded so a dead provider or a denied grant reads as an
 * honest error string, never a crash.
 */
object PhoneAppsVirtualClient {

    private val touchExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "phone-apps-virtual-touch").apply { isDaemon = true }
    }

    @Volatile private var binder: IBinder? = null
    @Volatile private var connection: ServiceConnection? = null
    @Volatile var displayId: Int = -1
        private set
    @Volatile var displayWidth: Int = 0
        private set
    @Volatile var displayHeight: Int = 0
        private set

    /**
     * Set by the running-app screen (r238): called once per
     * distinct inject failure so a refused touch or key is
     * visible in the UI, not only in the log.
     */
    @Volatile var onInjectError: ((String) -> Unit)? = null

    @Volatile private var lastInjectError: String? = null

    private fun reportInjectError(error: String?) {
        if (error.isNullOrEmpty()) {
            lastInjectError = null
            return
        }
        val named = phoneAppsStageError(PhoneAppsStage.INJECT, error)
        if (named == lastInjectError) return
        lastInjectError = named
        GearslipLog.e("phone apps: $named")
        onInjectError?.invoke(named)
    }

    private fun args(context: Context): Shizuku.UserServiceArgs =
        Shizuku.UserServiceArgs(
            ComponentName(context.packageName, PhoneAppsVirtualService::class.java.name),
        )
            .daemon(false)
            .tag("autospace-phone-apps-virtual")
            .version(2)
            .processNameSuffix("phoneapps")

    /** Binds the shell service; [onResult] gets null on success or the failure in words. */
    fun bind(context: Context, onResult: (String?) -> Unit) {
        if (binder != null) {
            onResult(null)
            return
        }
        val providerName = PrivilegeStatus.provider(context).displayName
        if (!PrivilegeStatus.running()) {
            onResult("$providerName is not running.")
            return
        }
        if (!PrivilegeStatus.granted()) {
            onResult("$providerName has not granted AutoSpace yet.")
            return
        }
        val conn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                binder = service
                GearslipLog.i("phone apps: shell service connected")
                onResult(if (service == null) "The shell service did not start." else null)
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                binder = null
                displayId = -1
                GearslipLog.i("phone apps: shell service disconnected")
            }
        }
        connection = conn
        runCatching { Shizuku.bindUserService(args(context), conn) }
            .onFailure {
                connection = null
                onResult("Could not start the shell service: ${it.message}")
            }
    }

    /** Creates the trusted display over [surface]; returns an error in words, or null. */
    fun createDisplay(width: Int, height: Int, densityDpi: Int, surface: Surface): String? {
        val target = binder
            ?: return phoneAppsStageError(PhoneAppsStage.CREATE, "The shell service is not connected.")
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInt(width)
            data.writeInt(height)
            data.writeInt(densityDpi)
            data.writeParcelable(surface, 0)
            target.transact(PhoneAppsVirtualProtocol.CREATE_DISPLAY, data, reply, 0)
            val id = reply.readInt()
            val error = reply.readString()
            if (id >= 0 && error.isNullOrEmpty()) {
                displayId = id
                displayWidth = width
                displayHeight = height
                null
            } else {
                phoneAppsStageError(
                    PhoneAppsStage.CREATE, error ?: "The virtual display was refused.",
                )
            }
        } catch (t: Throwable) {
            phoneAppsStageError(
                PhoneAppsStage.CREATE, "${t.javaClass.simpleName}: ${t.message}",
            )
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    /** Launches [component] (package/class) on the virtual display. */
    fun launch(component: String): String? {
        val target = binder
            ?: return phoneAppsStageError(PhoneAppsStage.LAUNCH, "The shell service is not connected.")
        if (displayId < 0) {
            return phoneAppsStageError(PhoneAppsStage.LAUNCH, "There is no virtual display yet.")
        }
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeString(component)
            target.transact(PhoneAppsVirtualProtocol.LAUNCH, data, reply, 0)
            val ok = reply.readInt() == 1
            val error = reply.readString()
            if (ok) {
                lastInjectError = null
                null
            } else {
                phoneAppsStageError(
                    PhoneAppsStage.LAUNCH, error ?: "The app did not launch on the car display.",
                )
            }
        } catch (t: Throwable) {
            phoneAppsStageError(
                PhoneAppsStage.LAUNCH, "${t.javaClass.simpleName}: ${t.message}",
            )
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    /** Forwards one touch, in display pixels, preserving order on its own thread. */
    fun touch(action: Int, x: Float, y: Float, downTime: Long, eventTime: Long) {
        val target = binder ?: return
        if (displayId < 0) return
        touchExecutor.execute {
            val data = Parcel.obtain()
            val reply = Parcel.obtain()
            try {
                data.writeInt(action)
                data.writeFloat(x)
                data.writeFloat(y)
                data.writeLong(downTime)
                data.writeLong(eventTime)
                target.transact(PhoneAppsVirtualProtocol.TOUCH, data, reply, 0)
                reportInjectError(reply.readString())
            } catch (t: Throwable) {
                reportInjectError("${t.javaClass.simpleName}: ${t.message}")
            } finally {
                data.recycle()
                reply.recycle()
            }
        }
    }

    /** Forwards one key (Back from the rail and the head unit). */
    fun key(keyCode: Int) {
        val target = binder ?: return
        if (displayId < 0) return
        touchExecutor.execute {
            val data = Parcel.obtain()
            val reply = Parcel.obtain()
            try {
                data.writeInt(keyCode)
                target.transact(PhoneAppsVirtualProtocol.KEY, data, reply, 0)
                reportInjectError(reply.readString())
            } catch (t: Throwable) {
                reportInjectError("${t.javaClass.simpleName}: ${t.message}")
            } finally {
                data.recycle()
                reply.recycle()
            }
        }
    }

    fun resize(width: Int, height: Int, densityDpi: Int) {
        val target = binder ?: return
        if (displayId < 0 || width <= 0 || height <= 0) return
        if (width == displayWidth && height == displayHeight) return
        displayWidth = width
        displayHeight = height
        touchExecutor.execute {
            val data = Parcel.obtain()
            try {
                data.writeInt(width)
                data.writeInt(height)
                data.writeInt(densityDpi)
                target.transact(PhoneAppsVirtualProtocol.RESIZE_DISPLAY, data, null, IBinder.FLAG_ONEWAY)
            } catch (t: Throwable) {
                GearslipLog.e("phone apps: resize failed", t)
            } finally {
                data.recycle()
            }
        }
    }

    /** Releases the display but keeps the shell service bound for the next pick. */
    fun releaseDisplay() {
        val target = binder
        displayId = -1
        if (target == null) return
        touchExecutor.execute {
            val data = Parcel.obtain()
            try {
                target.transact(PhoneAppsVirtualProtocol.RELEASE_DISPLAY, data, null, IBinder.FLAG_ONEWAY)
            } catch (t: Throwable) {
                GearslipLog.e("phone apps: release failed", t)
            } finally {
                data.recycle()
            }
        }
    }

    /** Releases the display and unbinds; the shell process exits on destroy. */
    fun shutdown(context: Context) {
        releaseDisplay()
        val conn = connection
        connection = null
        binder = null
        if (conn != null && PrivilegeStatus.running()) {
            runCatching { Shizuku.unbindUserService(args(context), conn, true) }
        }
    }
}
