package app.autospace.car

import android.app.ActivityOptions
import android.content.AttributionSource
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.os.Binder
import android.os.Build
import android.os.Parcel
import android.os.Process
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
 * r238, the owner-identity fix: this process runs as the
 * shell user (uid 2000), but the Context Shizuku hands the
 * constructor still carries AutoSpace's package name. The
 * display service derives the virtual display's owner package
 * from that context and checks it against the calling uid, so
 * creating the display as "app.autospace" from uid 2000 was
 * refused every time ("SecurityException: packageName must
 * match the owner uid", beta.28 on device). Every system call
 * here therefore goes through a context that names the shell's
 * own package, com.android.shell — the package uid 2000
 * belongs to — for display creation, activity launch and
 * input injection alike. Resize and release act on the
 * VirtualDisplay token itself and carry no package.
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

    @Volatile private var cachedShellContext: Context? = null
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
                    reply?.writeString(injectTouch(action, x, y, downTime, eventTime))
                    true
                }
                PhoneAppsVirtualProtocol.KEY -> {
                    reply?.writeString(injectKey(data.readInt()))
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
            if (reply != null) {
                val stage = when (code) {
                    PhoneAppsVirtualProtocol.CREATE_DISPLAY -> PhoneAppsStage.CREATE
                    PhoneAppsVirtualProtocol.LAUNCH -> PhoneAppsStage.LAUNCH
                    PhoneAppsVirtualProtocol.TOUCH,
                    PhoneAppsVirtualProtocol.KEY -> PhoneAppsStage.INJECT
                    else -> null
                }
                if (stage != null) {
                    runCatching {
                        reply.setDataPosition(0)
                        if (code == PhoneAppsVirtualProtocol.CREATE_DISPLAY) reply.writeInt(-1)
                        if (code == PhoneAppsVirtualProtocol.LAUNCH) reply.writeInt(0)
                        reply.writeString(
                            phoneAppsStageError(
                                stage, "${t.javaClass.simpleName}: ${t.message}",
                            ),
                        )
                    }
                }
            }
            true
        }
    }

    /**
     * The context every system call in this process must use
     * (r238): one that names com.android.shell, the package of
     * the uid this process actually runs as. A real shell
     * package context is preferred — its package, op package
     * and attribution are the shell's throughout, including
     * inside startActivity, which reads the calling package
     * from the context it is called on. If the platform will
     * not hand one out, a wrapper that answers to the shell's
     * name stands in (see [ShellContext]); the display manager
     * is then built directly on the wrapper, because
     * getSystemService would delegate to the base context and
     * name AutoSpace again.
     */
    private fun shellContext(): Context? {
        cachedShellContext?.let { return it }
        val base = context ?: systemContext() ?: return null
        val resolved = runCatching { base.createPackageContext(SHELL_PACKAGE, 0) }
            .onFailure { Log.e(TAG, "shell package context refused, wrapping instead", it) }
            .getOrElse { ShellContext(base) }
        Log.i(
            TAG,
            "shell identity: uid ${Process.myUid()} package ${resolved.packageName} " +
                "op ${resolved.opPackageName}",
        )
        cachedShellContext = resolved
        return resolved
    }

    /** Fallback base when Shizuku used the no-arg constructor. */
    private fun systemContext(): Context? = runCatching {
        val activityThread = Class.forName("android.app.ActivityThread")
        val thread = activityThread.getMethod("currentActivityThread").invoke(null)
            ?: return null
        activityThread.getMethod("getSystemContext").invoke(thread) as? Context
    }.onFailure { Log.e(TAG, "no system context in the shell process", it) }
        .getOrNull()

    /**
     * Answers to the shell's package name (r238 fallback). Only
     * used when a real shell package context is refused; the
     * display manager is constructed on this wrapper directly
     * so the owner package it reports is the shell's.
     */
    private class ShellContext(base: Context) : ContextWrapper(base) {
        override fun getPackageName(): String = SHELL_PACKAGE
        override fun getOpPackageName(): String = SHELL_PACKAGE
        override fun getAttributionSource(): AttributionSource =
            AttributionSource.Builder(Process.myUid()).setPackageName(SHELL_PACKAGE).build()
        override fun getApplicationContext(): Context = this
    }

    /**
     * The display manager bound to the shell identity: through
     * the shell package context normally, or built on the
     * wrapper directly (its constructor is hidden; this shell
     * process has no hidden-API restrictions).
     */
    private fun displayManager(shell: Context): DisplayManager? =
        if (shell is ShellContext) {
            runCatching {
                DisplayManager::class.java
                    .getDeclaredConstructor(Context::class.java)
                    .apply { isAccessible = true }
                    .newInstance(shell)
            }.onFailure { Log.e(TAG, "display manager on shell wrapper refused", it) }
                .getOrNull()
        } else {
            shell.getSystemService(DisplayManager::class.java)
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
        fun fail(detail: String): Pair<Int, String?> =
            -1 to phoneAppsStageError(PhoneAppsStage.CREATE, detail)
        val shell = shellContext() ?: return fail("The shell service has no context.")
        if (surface == null || !surface.isValid) return fail("The car surface is not ready.")
        if (width <= 0 || height <= 0) return fail("The car frame has no size yet.")
        releaseDisplay()
        val manager = displayManager(shell)
            ?: return fail("No display service in the shell process.")
        val display = try {
            manager.createVirtualDisplay(
                "AutoSpace phone apps",
                width,
                height,
                densityDpi.coerceIn(120, 640),
                surface,
                VirtualDisplayFlags.forSdk(Build.VERSION.SDK_INT),
            )
        } catch (t: Throwable) {
            Log.e(TAG, "createVirtualDisplay refused", t)
            return fail("${t.javaClass.simpleName}: ${t.message}")
        } ?: return fail("The platform refused the virtual display.")
        virtualDisplay = display
        displayId = display.display.displayId
        Log.i(TAG, "virtual display $displayId at ${width}x$height")
        return displayId to null
    }

    private fun launch(component: String): String? {
        fun fail(detail: String): String =
            phoneAppsStageError(PhoneAppsStage.LAUNCH, detail)
        // Launched as the shell (r238): startActivity names the
        // calling package from its context, and that package
        // must belong to this process's uid, exactly as for
        // display creation.
        val shell = shellContext() ?: return fail("The shell service has no context.")
        if (displayId < 0) return fail("There is no virtual display yet.")
        val name = ComponentName.unflattenFromString(component)
            ?: return fail("That app has no launchable screen.")
        // r243, defence in depth: the app process refuses the
        // default home launcher before creating the display, and
        // the shell refuses it again here, so no caller (picker,
        // shortcut, voice) can force the home task onto this
        // display and crash the launcher. See phoneAppHomeRefusal.
        val homeLabel = runCatching {
            shell.packageManager
                .getApplicationLabel(
                    shell.packageManager.getApplicationInfo(name.packageName, 0),
                ).toString()
        }.getOrDefault(name.packageName)
        phoneAppHomeRefusal(homeLabel, defaultHomePackage(shell) == name.packageName)
            ?.let { return fail(it) }
        val intent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setComponent(name)
            .addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED,
            )
        val options = ActivityOptions.makeBasic().setLaunchDisplayId(displayId)
        val direct = runCatching { shell.startActivity(intent, options.toBundle()) }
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
        val shellResult = runCatching {
            val process = ProcessBuilder(*command).redirectErrorStream(true).start()
            val output = process.inputStream.bufferedReader().readText()
            val exit = process.waitFor()
            if (exit == 0 && !output.contains("Error")) null
            else "am start said: ${output.trim().take(200)}"
        }
        val fallbackError = shellResult.getOrElse {
            "Direct launch failed (${direct.exceptionOrNull()?.message}); " +
                "shell launch failed (${it.message})."
        } ?: shellResult.getOrNull()
        return fallbackError?.let { fail(it) }
    }

    /** Returns a stage-named error (r238), or null when the touch landed. */
    private fun injectTouch(
        action: Int, x: Float, y: Float, downTime: Long, eventTime: Long,
    ): String? {
        if (displayId < 0) {
            return phoneAppsStageError(PhoneAppsStage.INJECT, "There is no virtual display yet.")
        }
        val now = SystemClock.uptimeMillis()
        val event = MotionEvent.obtain(
            if (downTime > 0) downTime else now,
            if (eventTime > 0) eventTime else now,
            action,
            x,
            y,
            0,
        )
        return try {
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            setEventDisplayId(event) ?: inject(event)
        } finally {
            event.recycle()
        }
    }

    /** Returns a stage-named error (r238), or null when the key landed. */
    private fun injectKey(keyCode: Int): String? {
        if (displayId < 0) {
            return phoneAppsStageError(PhoneAppsStage.INJECT, "There is no virtual display yet.")
        }
        val now = SystemClock.uptimeMillis()
        for (action in intArrayOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            val event = KeyEvent(now, now, action, keyCode, 0)
            event.source = InputDevice.SOURCE_KEYBOARD
            val error = setEventDisplayId(event) ?: inject(event)
            if (error != null) return error
        }
        return null
    }

    /**
     * InputEvent.setDisplayId is hidden from the SDK; in this
     * shell process there are no hidden-API restrictions, so
     * reflection reaches it. Without the display id the event
     * would land on the phone's own screen.
     */
    private fun setEventDisplayId(event: InputEvent): String? =
        runCatching {
            val method = InputEvent::class.java.getMethod("setDisplayId", Int::class.javaPrimitiveType)
            method.invoke(event, displayId)
            null
        }.onFailure { Log.e(TAG, "setDisplayId refused", it) }
            .getOrElse {
                phoneAppsStageError(
                    PhoneAppsStage.INJECT,
                    "setDisplayId refused (${it.javaClass.simpleName}: ${it.message})",
                )
            }

    /**
     * InputManager.injectInputEvent is likewise hidden; mode 0 is
     * the platform's async injection, so a slow app cannot stall
     * the touch thread.
     */
    private fun inject(event: InputEvent): String? {
        // Injected as the shell (r238), like creation and launch:
        // the input service is reached through the shell-identity
        // context, not the AutoSpace-package context Shizuku gave us.
        val shell = shellContext()
            ?: return phoneAppsStageError(
                PhoneAppsStage.INJECT, "The shell service has no context.",
            )
        return runCatching {
            val manager = shell.getSystemService(Context.INPUT_SERVICE)
                ?: error("no input service")
            try {
                val method = manager.javaClass.getMethod(
                    "injectInputEvent",
                    InputEvent::class.java,
                    Int::class.javaPrimitiveType,
                )
                method.invoke(manager, event, 0)
            } catch (missing: NoSuchMethodException) {
                // Newer platforms keep injection on InputManagerGlobal.
                val globalClass = Class.forName("android.hardware.input.InputManagerGlobal")
                val global = globalClass.getMethod("getInstance").invoke(null)
                    ?: error("no input manager")
                globalClass.getMethod(
                    "injectInputEvent",
                    InputEvent::class.java,
                    Int::class.javaPrimitiveType,
                ).invoke(global, event, 0)
            }
            null
        }.onFailure { Log.e(TAG, "injectInputEvent refused", it) }
            .getOrElse {
                val cause = (it as? java.lang.reflect.InvocationTargetException)
                    ?.targetException ?: it
                phoneAppsStageError(
                    PhoneAppsStage.INJECT,
                    "injectInputEvent refused (${cause.javaClass.simpleName}: ${cause.message})",
                )
            }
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
