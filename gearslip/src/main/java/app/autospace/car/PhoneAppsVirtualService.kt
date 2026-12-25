package app.autospace.car

import android.app.ActivityOptions
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.os.Binder
import android.os.Build
import android.os.Parcel
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.InputEvent
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface

/**
 * r236: the shell half of phone-apps-on-car-screen. Shizuku
 * starts this class in a process running as the shell user
 * (uid 2000, or root where Shizuku is root-backed), which is
 * what may create a trusted virtual display and inject input
 * into it — an ordinary app process may do neither. The class
 * is instantiated by name by the Shizuku server, so its name is
 * kept in the R8 rules and the bind carries a stable tag.
 *
 * It speaks a small hand-written parcel protocol (see
 * [PhoneAppsVirtualProtocol]) instead of AIDL: four calls do not
 * need a generated interface, and the protocol stays readable in
 * one file on each side. Nothing here touches AutoSpace's own
 * data; the process is not a normal app process and most
 * Context APIs do not work in it, so it uses only the display,
 * input and activity-start paths the mechanism needs.
 */
class PhoneAppsVirtualService : Binder {

    private val context: Context?

    constructor() {
        context = null
    }

    constructor(context: Context) {
        this.context = context
    }

    @Volatile private var virtualDisplay: VirtualDisplay? = null
    @Volatile private var displayId: Int = -1

    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
        return try {
            when (code) {
                PhoneAppsVirtualProtocol.CREATE_DISPLAY -> {
                    val width = data.readInt()
                    val height = data.readInt()
                    val densityDpi = data.readInt()
                    val surface = readSurface(data)
                    val result = createDisplay(width, height, densityDpi, surface)
                    reply?.writeInt(result.first)
                    reply?.writeString(result.second)
                    true
                }
                PhoneAppsVirtualProtocol.LAUNCH -> {
                    val component = data.readString().orEmpty()
                    val error = launch(component)
                    reply?.writeInt(if (error == null) 1 else 0)
                    reply?.writeString(error)
                    true
                }
                PhoneAppsVirtualProtocol.TOUCH -> {
                    val action = data.readInt()
                    val x = data.readFloat()
                    val y = data.readFloat()
                    val downTime = data.readLong()
                    val eventTime = data.readLong()
                    injectTouch(action, x, y, downTime, eventTime)
                    true
                }
                PhoneAppsVirtualProtocol.KEY -> {
                    injectKey(data.readInt())
                    true
                }
                PhoneAppsVirtualProtocol.RELEASE_DISPLAY -> {
                    releaseDisplay()
                    true
                }
                PhoneAppsVirtualProtocol.RESIZE_DISPLAY -> {
                    val width = data.readInt()
                    val height = data.readInt()
                    val densityDpi = data.readInt()
                    runCatching { virtualDisplay?.resize(width, height, densityDpi) }
                    true
                }
                PhoneAppsVirtualProtocol.PING -> {
                    reply?.writeInt(android.os.Process.myUid())
                    true
                }
                PhoneAppsVirtualProtocol.DESTROY -> {
                    releaseDisplay()
                    // A UserService process is not killed for us.
                    System.exit(0)
                    true
                }
                else -> super.onTransact(code, data, reply, flags)
            }
        } catch (t: Throwable) {
            Log.e(TAG, "transact $code failed", t)
            if (reply != null && (code == PhoneAppsVirtualProtocol.CREATE_DISPLAY ||
                    code == PhoneAppsVirtualProtocol.LAUNCH)
            ) {
                runCatching {
                    reply.setDataPosition(0)
                    reply.writeInt(if (code == PhoneAppsVirtualProtocol.CREATE_DISPLAY) -1 else 0)
                    reply.writeString("${t.javaClass.simpleName}: ${t.message}")
                }
            }
            true
        }
    }

    private fun readSurface(data: Parcel): Surface? =
        if (Build.VERSION.SDK_INT >= 33) {
            data.readParcelable(Surface::class.java.classLoader, Surface::class.java)
        } else {
            @Suppress("DEPRECATION")
            data.readParcelable(Surface::class.java.classLoader)
        }

    private fun createDisplay(
        width: Int,
        height: Int,
        densityDpi: Int,
        surface: Surface?,
    ): Pair<Int, String?> {
        val ctx = context ?: return -1 to "The Shizuku service has no context."
        if (surface == null || !surface.isValid) return -1 to "The car surface is not ready."
        if (width <= 0 || height <= 0) return -1 to "The car frame has no size yet."
        releaseDisplay()
        val manager = ctx.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
            ?: return -1 to "No display service in the Shizuku process."
        val display = manager.createVirtualDisplay(
            "AutoSpace phone apps",
            width,
            height,
            densityDpi.coerceIn(120, 640),
            surface,
            VirtualDisplayFlags.forSdk(Build.VERSION.SDK_INT),
        ) ?: return -1 to "The platform refused the virtual display."
        virtualDisplay = display
        displayId = display.display.displayId
        Log.i(TAG, "virtual display $displayId at ${width}x$height")
        return displayId to null
    }

    private fun launch(component: String): String? {
        val ctx = context ?: return "The Shizuku service has no context."
        if (displayId < 0) return "There is no virtual display yet."
        val name = ComponentName.unflattenFromString(component)
            ?: return "That app has no launchable screen."
        val intent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setComponent(name)
            .addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED,
            )
        val options = ActivityOptions.makeBasic().setLaunchDisplayId(displayId)
        val direct = runCatching { ctx.startActivity(intent, options.toBundle()) }
        if (direct.isSuccess) return null
        // Fallback: the shell's own activity manager command, which
        // takes the display id directly. Both failures are reported
        // in words so a device check can name which leg refused.
        val command = arrayOf(
            "am", "start", "--display", displayId.toString(),
            "-a", Intent.ACTION_MAIN,
            "-c", Intent.CATEGORY_LAUNCHER,
            "-n", name.flattenToString(),
        )
        val shell = runCatching {
            val process = ProcessBuilder(*command).redirectErrorStream(true).start()
            val output = process.inputStream.bufferedReader().readText()
            val exit = process.waitFor()
            if (exit == 0 && !output.contains("Error")) null
            else "am start said: ${output.trim().take(200)}"
        }
        return shell.getOrElse {
            "Direct launch failed (${direct.exceptionOrNull()?.message}); " +
                "shell launch failed (${it.message})."
        } ?: shell.getOrNull()
    }

    private fun injectTouch(action: Int, x: Float, y: Float, downTime: Long, eventTime: Long) {
        if (displayId < 0) return
        val now = SystemClock.uptimeMillis()
        val event = MotionEvent.obtain(
            if (downTime > 0) downTime else now,
            if (eventTime > 0) eventTime else now,
            action,
            x,
            y,
            0,
        )
        try {
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            setEventDisplayId(event)
            inject(event)
        } finally {
            event.recycle()
        }
    }

    private fun injectKey(keyCode: Int) {
        if (displayId < 0) return
        val now = SystemClock.uptimeMillis()
        for (action in intArrayOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            val event = KeyEvent(now, now, action, keyCode, 0)
            event.source = InputDevice.SOURCE_KEYBOARD
            setEventDisplayId(event)
            inject(event)
        }
    }

    /**
     * InputEvent.setDisplayId is hidden from the SDK; in this
     * shell process there are no hidden-API restrictions, so
     * reflection reaches it. Without the display id the event
     * would land on the phone's own screen.
     */
    private fun setEventDisplayId(event: InputEvent) {
        runCatching {
            val method = InputEvent::class.java.getMethod("setDisplayId", Int::class.javaPrimitiveType)
            method.invoke(event, displayId)
        }.onFailure { Log.e(TAG, "setDisplayId refused", it) }
    }

    /**
     * InputManager.injectInputEvent is likewise hidden; mode 0 is
     * the platform's async injection, so a slow app cannot stall
     * the touch thread.
     */
    private fun inject(event: InputEvent) {
        val ctx = context ?: return
        runCatching {
            val manager = ctx.getSystemService(Context.INPUT_SERVICE)
                ?: error("no input service")
            val method = manager.javaClass.getMethod(
                "injectInputEvent",
                InputEvent::class.java,
                Int::class.javaPrimitiveType,
            )
            method.invoke(manager, event, 0)
        }.onFailure { Log.e(TAG, "injectInputEvent refused", it) }
    }

    private fun releaseDisplay() {
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        displayId = -1
    }

    private companion object {
        const val TAG = "PhoneAppsVirtual"
    }
}
