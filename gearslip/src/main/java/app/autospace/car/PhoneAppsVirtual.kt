package app.autospace.car

import android.content.ComponentName
import android.content.Context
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
 * Ceilings, labelled in the UI as well as here: Shizuku must be
 * installed, running and granted (it stops at every reboot until
 * started again); DRM and secure-window apps (banking, some
 * video) show black; the phone keyboard (IME) may not appear on
 * the virtual display; rotation and resize are best-effort — the
 * display is created at the car frame's size and resized with
 * the surface, and a portrait-only app stays portrait inside it.
 */

/** The Settings label; pinned to the stored key by test. */
const val PHONE_APPS_VIRTUAL_LABEL = "Phone apps on car screen (experimental)"

/** Shizuku's own package, named in the manifest queries so its presence is visible. */
const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"

/** Where the spike stands before any app is picked. Pure, so every state is testable. */
enum class PhoneAppsVirtualState {
    /** The setting is off; nothing Shizuku-related has been touched. */
    OFF,

    /** Shizuku is not installed on the phone. */
    SHIZUKU_MISSING,

    /** Shizuku is installed but its service is not running. */
    SHIZUKU_STOPPED,

    /** Shizuku is running but AutoSpace has not been granted. */
    NEEDS_GRANT,

    /** Granted: the picker may open. */
    READY,
}

/** The state decision, in one place: off wins, then missing, stopped, grant, ready. */
fun phoneAppsVirtualState(
    enabled: Boolean,
    shizukuInstalled: Boolean,
    shizukuRunning: Boolean,
    granted: Boolean,
): PhoneAppsVirtualState = when {
    !enabled -> PhoneAppsVirtualState.OFF
    !shizukuInstalled -> PhoneAppsVirtualState.SHIZUKU_MISSING
    !shizukuRunning -> PhoneAppsVirtualState.SHIZUKU_STOPPED
    !granted -> PhoneAppsVirtualState.NEEDS_GRANT
    else -> PhoneAppsVirtualState.READY
}

/**
 * Virtual-display flags. PUBLIC, PRESENTATION and OWN_CONTENT_ONLY
 * are the public SDK constants; the rest are @SystemApi values
 * from the platform DisplayManager, spelled as shifts so the
 * numbers stay auditable. TRUSTED is the load-bearing one: only a
 * trusted display may show system decorations, take input
 * without a user touch on it, and host another app's activity —
 * and only a privileged caller (the shell user, through Shizuku)
 * may create one. SHOULD_SHOW_SYSTEM_DECORATIONS does nothing
 * without TRUSTED. OWN_DISPLAY_GROUP and OWN_FOCUS keep the
 * phone app's focus and IME decisions off the phone's own
 * display group.
 */
object VirtualDisplayFlags {
    const val PUBLIC = 1 shl 0
    const val PRESENTATION = 1 shl 1
    const val OWN_CONTENT_ONLY = 1 shl 3
    const val CAN_SHOW_WITH_INSECURE_KEYGUARD = 1 shl 5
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
            CAN_SHOW_WITH_INSECURE_KEYGUARD or SUPPORTS_TOUCH or
            ROTATES_WITH_CONTENT or DESTROY_CONTENT_ON_REMOVAL or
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

/** Live Shizuku answers, each guarded: calling Shizuku with no binder throws. */
object ShizukuStatus {
    fun installed(context: Context): Boolean = runCatching {
        context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
        true
    }.getOrDefault(false)

    fun running(): Boolean = runCatching { Shizuku.pingBinder() }.getOrDefault(false)

    fun granted(): Boolean = running() && runCatching {
        Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    }.getOrDefault(false)

    fun state(context: Context, enabled: Boolean): PhoneAppsVirtualState =
        phoneAppsVirtualState(enabled, installed(context), running(), granted())
}

/**
 * The app-process half: binds the shell UserService and speaks
 * the parcel protocol to it. One session at a time; every call
 * is guarded so a dead Shizuku or a denied grant reads as an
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

    private fun args(context: Context): Shizuku.UserServiceArgs =
        Shizuku.UserServiceArgs(
            ComponentName(context.packageName, PhoneAppsVirtualService::class.java.name),
        )
            .daemon(false)
            .tag("autospace-phone-apps-virtual")
            .version(1)
            .processNameSuffix("phoneapps")

    /** Binds the shell service; [onResult] gets null on success or the failure in words. */
    fun bind(context: Context, onResult: (String?) -> Unit) {
        if (binder != null) {
            onResult(null)
            return
        }
        if (!ShizukuStatus.running()) {
            onResult("Shizuku is not running.")
            return
        }
        if (!ShizukuStatus.granted()) {
            onResult("Shizuku has not granted AutoSpace yet.")
            return
        }
        val conn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                binder = service
                GearslipLog.i("phone apps: shell service connected")
                onResult(if (service == null) "Shizuku returned no service." else null)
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
                onResult("Could not start the Shizuku service: ${it.message}")
            }
    }

    /** Creates the trusted display over [surface]; returns an error in words, or null. */
    fun createDisplay(width: Int, height: Int, densityDpi: Int, surface: Surface): String? {
        val target = binder ?: return "The Shizuku service is not connected."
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
                error ?: "The virtual display was refused."
            }
        } catch (t: Throwable) {
            "Creating the virtual display failed: ${t.message}"
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    /** Launches [component] (package/class) on the virtual display. */
    fun launch(component: String): String? {
        val target = binder ?: return "The Shizuku service is not connected."
        if (displayId < 0) return "There is no virtual display yet."
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeString(component)
            target.transact(PhoneAppsVirtualProtocol.LAUNCH, data, reply, 0)
            val ok = reply.readInt() == 1
            val error = reply.readString()
            if (ok) null else error ?: "The app did not launch on the car display."
        } catch (t: Throwable) {
            "Launching on the car display failed: ${t.message}"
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
            try {
                data.writeInt(action)
                data.writeFloat(x)
                data.writeFloat(y)
                data.writeLong(downTime)
                data.writeLong(eventTime)
                target.transact(PhoneAppsVirtualProtocol.TOUCH, data, null, IBinder.FLAG_ONEWAY)
            } catch (t: Throwable) {
                GearslipLog.e("phone apps: touch forward failed", t)
            } finally {
                data.recycle()
            }
        }
    }

    /** Forwards one key (Back from the rail and the head unit). */
    fun key(keyCode: Int) {
        val target = binder ?: return
        if (displayId < 0) return
        touchExecutor.execute {
            val data = Parcel.obtain()
            try {
                data.writeInt(keyCode)
                target.transact(PhoneAppsVirtualProtocol.KEY, data, null, IBinder.FLAG_ONEWAY)
            } catch (t: Throwable) {
                GearslipLog.e("phone apps: key forward failed", t)
            } finally {
                data.recycle()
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
        if (conn != null && ShizukuStatus.running()) {
            runCatching { Shizuku.unbindUserService(args(context), conn, true) }
        }
    }
}
