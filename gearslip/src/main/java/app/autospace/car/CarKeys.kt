package app.autospace.car

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import app.autospace.GearslipLog
import app.autospace.call.CallUiState
import app.autospace.call.CarCalls
import app.autospace.mirror.PhoneMirror
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

/**
 * The car's own buttons: steering wheel, rotary knob, D-pad and the hard keys around the screen.
 *
 * The head unit sends Android keycodes as they are, so the numbers here are android.view.KeyEvent's.
 * Media, voice and call keys act straight away. Keys that move around the car UI (back, home, the
 * knob) need a [CarNavigator], which only [CarUi] has, so they go out on [screenKeys]. Focus keys
 * (D-pad, knob turns, OK) become real key events on the car's display through [focusSink], where
 * Compose moves focus between buttons the same way it would with a keyboard.
 */
object CarKeys {

    /** A key that changes which screen is showing. */
    enum class ScreenKey { BACK, HOME, MAP, MEDIA, PHONE }

    private val _screenKeys = MutableSharedFlow<ScreenKey>(extraBufferCapacity = 8)
    val screenKeys: SharedFlow<ScreenKey> = _screenKeys

    private val _focusMoves = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** A knob turn or D-pad press, so controls that hide when left alone can come back. */
    val focusMoves: SharedFlow<Unit> = _focusMoves

    /** Delivers an Android key event to the car display; set while the car UI is showing. */
    @Volatile var focusSink: ((keyCode: Int, down: Boolean) -> Unit)? = null

    /**
     * Hardware NEXT/PREVIOUS routing while the video player screen is up, set by
     * [VideoPlayerScreen] while it is composed and cleared before its player is released
     * (see that screen's DisposableEffect). Non-null means the player screen is the
     * current screen, so a hardware NEXT/PREVIOUS is a video seek, NOT a music track skip.
     * The handler returns true when it consumed the press — INCLUDING the safe no-op when
     * the player is not ready (not yet prepared, error state, no media loaded): a press
     * inside the player must never fall through to skipping a music track, which would be
     * the wrong action while the user is watching video. Null everywhere else means
     * music track skip behaviour is exactly as before. The handler reads
     * [CarSettings.playerSkipSec] live at press time, so a setting change alters the
     * very next press; nothing here caches the skip amount.
     */
    @Volatile var videoSeekHandler: ((forward: Boolean) -> Boolean)? = null

    /** True when the video player screen consumed a hardware NEXT/PREVIOUS as a seek. */
    private fun videoSeek(forward: Boolean): Boolean {
        val consumed = videoSeekHandler?.invoke(forward) == true
        if (consumed) GearslipLog.i("keys: video player hardware seek ${if (forward) "forward" else "back"}")
        return consumed
    }

    private var appContext: Context? = null
    private val main = Handler(Looper.getMainLooper())

    fun init(context: Context) { appContext = context.applicationContext }

    /**
     * Every key worth asking the head unit for. The binding request lists what the head unit
     * offered; when it offers nothing (some units leave the list empty and send keys anyway),
     * this is what's asked for instead.
     */
    val WANTED = listOf(
        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE,
        KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_MEDIA_STOP,
        KeyEvent.KEYCODE_SEARCH, KeyEvent.KEYCODE_VOICE_ASSIST,
        KeyEvent.KEYCODE_CALL, KeyEvent.KEYCODE_ENDCALL,
        KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_HOME,
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT,
        KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER,
        KEYCODE_ROTARY_CONTROLLER, KEYCODE_MEDIA, KEYCODE_NAVIGATION, KEYCODE_TEL,
    )

    /**
     * One key edge from the head unit. Most keys act on the press; focus keys pass both edges on,
     * so a held D-pad key repeats the way it would anywhere else. Returns false for a key nothing
     * here knows, for the caller to log.
     */
    fun onKey(keyCode: Int, down: Boolean, longPress: Boolean): Boolean {
        // Phase 9 mirror immersive, second exit path: while mirroring,
        // CarUi is not projected (the mirror owns the encoder surface)
        // and its BACK handler is not running, so a head-unit BACK
        // would otherwise do nothing and trap the driver in the mirror.
        // BACK during mirroring therefore EXITS the mirror (it is not
        // relayed to the phone app — phone back is the phone's own
        // on-screen back button, reached by touch). This swallows no
        // phone tap at all: it is a hardware key, not a touch, and it
        // works in both Fit and Fill, unlike the corner/letterbox taps.
        // The other exits are unchanged: Fill's GL exit button
        // (top-right corner, tap on finger-up), Fit's letterbox-bar
        // tap, and the phone notification's Stop action.
        if (down && keyCode == KeyEvent.KEYCODE_BACK && PhoneMirror.active.value) {
            GearslipLog.i("mirror: head-unit BACK exits mirroring")
            PhoneMirror.requestStop()
            return true
        }
        if (keyCode in FOCUS_KEYS) {
            _focusMoves.tryEmit(Unit)
            focusSink?.invoke(keyCode, down)
            return true
        }
        if (!down) return keyCode in WANTED
        // r242: while a phone app runs on the car display, the
        // steering-wheel media keys go to that app, not the car
        // media app behind it.
        mediaKeyForPhoneApp(keyCode, PhoneAppsRunningState.running.value)?.let { key ->
            PhoneAppsVirtualClient.key(key)
            return true
        }
        val media = CarServices.media
        when (keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> CarServices.userTogglePlay()
            KeyEvent.KEYCODE_MEDIA_PLAY -> if (!media.now.value.playing) CarServices.userTogglePlay()
            KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.KEYCODE_MEDIA_STOP -> if (media.now.value.playing) CarServices.userTogglePlay()
            KeyEvent.KEYCODE_MEDIA_NEXT -> if (!videoSeek(true)) media.next()
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> if (!videoSeek(false)) media.previous()
            KeyEvent.KEYCODE_SEARCH, KeyEvent.KEYCODE_VOICE_ASSIST -> voice()
            KeyEvent.KEYCODE_CALL -> call()
            KeyEvent.KEYCODE_ENDCALL -> endCall()
            KeyEvent.KEYCODE_BACK -> screen(ScreenKey.BACK)
            KeyEvent.KEYCODE_HOME -> screen(ScreenKey.HOME)
            KEYCODE_NAVIGATION -> screen(ScreenKey.MAP)
            KEYCODE_MEDIA -> screen(ScreenKey.MEDIA)
            KEYCODE_TEL -> screen(ScreenKey.PHONE)
            else -> return false
        }
        if (longPress) GearslipLog.i("keys: long press on $keyCode")
        return true
    }

    /** A turn of the rotary knob: each click moves focus one step, like Tab or Shift+Tab. */
    fun onRotate(delta: Int) {
        val sink = focusSink ?: return
        _focusMoves.tryEmit(Unit)
        val code = if (delta > 0) KeyEvent.KEYCODE_TAB else KEYCODE_SHIFT_TAB
        repeat(kotlin.math.abs(delta).coerceAtMost(MAX_ROTARY_STEPS)) {
            sink(code, true)
            sink(code, false)
        }
    }

    /**
     * The voice key: answers the message on screen if there is one, otherwise starts the
     * assistant.
     */
    private fun voice() = main.post {
        if (!VoiceReply.onVoiceKey()) CarAssistant.start()
    }

    /** Answers a ringing call; with nothing ringing, opens the phone screen. */
    private fun call() = main.post {
        val context = appContext ?: return@post
        if (CarCalls.state.value is CallUiState.Ringing) CarCalls.answer(context) else screen(ScreenKey.PHONE)
    }

    private fun endCall() = main.post {
        if (CarCalls.state.value is CallUiState.Ringing) CarCalls.decline()
        else GearslipLog.i("keys: end call pressed with no ringing call; hanging up needs the dialer")
    }

    private fun screen(key: ScreenKey) { _screenKeys.tryEmit(key) }

    // aap_protobuf's KeyCode.proto: car-only keys past the end of Android's own range.
    const val KEYCODE_ROTARY_CONTROLLER = 65536
    const val KEYCODE_MEDIA = 65537
    const val KEYCODE_NAVIGATION = 65538
    const val KEYCODE_TEL = 65540

    /** Stands in for Shift+Tab: the sink sends Tab with the shift meta state. */
    const val KEYCODE_SHIFT_TAB = -KeyEvent.KEYCODE_TAB

    private const val MAX_ROTARY_STEPS = 5

    private val FOCUS_KEYS = setOf(
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT,
        KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER,
    )
}
