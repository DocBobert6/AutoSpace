package app.autospace.car

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.autospace.car.theme.GsButton
import app.autospace.car.theme.GsTone
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * r235: auto-immersive fullscreen, scoped by r241 (Robert:
 * fullscreen is for apps, phone apps and the video player, not
 * the map on the main page). An eligible opened app surface —
 * see [autoImmersiveSurfaceEligible] for the explicit list —
 * expands to fill the display after an idle stretch (default 8 seconds;
 * Off / 5 / 8 / 10 in Settings, under Appearance): the rail, the
 * Meridian pill and the content inset fade away, an Exit fullscreen
 * pill stays reachable, head-unit BACK restores the chrome, and any
 * touch restores it too and restarts the idle count.
 *
 * Home and its map, the Apps launcher, Dashboard, Weather,
 * Vehicle data, Settings, Messages and Notifications are never
 * eligible: the rail and pill stay on the main page. It also
 * never fires, and an active immersive exits at once, while:
 * the car keyboard is up, Settings or any dialog or sheet is open,
 * navigation guidance has a maneuver card to show, or a passenger
 * gate is unanswered. The gate always outranks immersive: the
 * gate opening exits immersive first, so the question is never
 * covered and BACK still answers it exactly as before. Immersive
 * opens nothing by itself, so while driving it only ever expands
 * a surface that is already open and already allowed while moving.
 * Leaving a surface clears immersive; a surface never starts
 * immersive, it only earns it after the idle stretch.
 */
enum class AutoImmersiveDelay(val seconds: Int, val label: String) {
    OFF(0, "Off"),
    SEC5(5, "5 seconds"),
    SEC8(8, "8 seconds"),
    SEC10(10, "10 seconds");

    companion object {
        /** Stored value back to a choice; anything unknown is the 8-second default. */
        fun fromStored(stored: String?): AutoImmersiveDelay =
            entries.firstOrNull { it.name == stored } ?: SEC8
    }
}

/**
 * r241: the explicit surface eligibility list, default deny.
 * Eligible: the video player, the media app, a templated app
 * (Browse), and the opened built-in apps Browser, Screen
 * sharing, Phone apps, Phone, Games and Bookshelf. Denied:
 * Home (the map main page), Apps, Dashboard, Weather, Vehicle
 * data, Settings (screen and app id alike), Messages,
 * Notifications, and any unknown app id. The exhaustive `when`
 * over the sealed [CarScreen] means a future screen cannot
 * become eligible by accident — it must be decided here.
 * Manual immersive (browser, games, player controls) is a
 * separate state and is untouched by this list.
 */
fun autoImmersiveSurfaceEligible(screen: CarScreen): Boolean = when (screen) {
    is CarScreen.VideoPlayer -> true
    CarScreen.Media -> true
    CarScreen.Browse -> true
    is CarScreen.App -> screen.id in setOf("web", "phone", "phoneapps", "dialer", "games", "books")
    CarScreen.Home -> false
    CarScreen.Apps -> false
    CarScreen.Dashboard -> false
    CarScreen.Weather -> false
    CarScreen.VehicleData -> false
    CarScreen.Settings -> false
    is CarScreen.Messages -> false
    is CarScreen.Notifications -> false
}

/**
 * The pure trigger: fire only after the full idle stretch on an
 * eligible surface with no blocker up. Every exception is a term
 * here, so the rule is unit-testable without Compose or a clock.
 */
fun autoImmersiveShouldFire(
    delay: AutoImmersiveDelay,
    idleMs: Long,
    surfaceEligible: Boolean,
    keyboardUp: Boolean,
    settingsOrDialogOpen: Boolean,
    maneuverNeeded: Boolean,
    gateUnanswered: Boolean,
    alreadyImmersive: Boolean,
): Boolean =
    delay != AutoImmersiveDelay.OFF &&
        idleMs >= delay.seconds * 1000L &&
        surfaceEligible &&
        !keyboardUp &&
        !settingsOrDialogOpen &&
        !maneuverNeeded &&
        !gateUnanswered &&
        !alreadyImmersive

/** True while any blocker forbids immersive, firing or staying. */
fun autoImmersiveBlocked(
    surfaceEligible: Boolean,
    keyboardUp: Boolean,
    settingsOrDialogOpen: Boolean,
    maneuverNeeded: Boolean,
    gateUnanswered: Boolean,
): Boolean =
    !surfaceEligible || keyboardUp || settingsOrDialogOpen || maneuverNeeded || gateUnanswered

object AutoImmersiveState {
    private val immersiveFlow = MutableStateFlow(false)
    val immersive: StateFlow<Boolean> = immersiveFlow.asStateFlow()

    private val browserGateFlow = MutableStateFlow(false)
    val browserGateOpen: StateFlow<Boolean> = browserGateFlow.asStateFlow()

    private val playerGateFlow = MutableStateFlow(false)
    val playerGateOpen: StateFlow<Boolean> = playerGateFlow.asStateFlow()

    private val browserSheetFlow = MutableStateFlow(false)
    val browserSheetOpen: StateFlow<Boolean> = browserSheetFlow.asStateFlow()

    private val phoneAppsGateFlow = MutableStateFlow(false)
    val phoneAppsGateOpen: StateFlow<Boolean> = phoneAppsGateFlow.asStateFlow()

    private val summonedFlow = MutableStateFlow(false)

    /**
     * r242: chrome deliberately summoned over a running phone
     * app (edge swipe or tab, BACK, knob) while immersive stays
     * on underneath. The rail and the Exit fullscreen pill show
     * while this is true and fade together after the fade delay
     * untouched; touching the app itself never sets it.
     */
    val chromeSummoned: StateFlow<Boolean> = summonedFlow.asStateFlow()

    @Volatile
    var lastTouchMs: Long = System.currentTimeMillis()
        private set

    /** Any touch: chrome back, idle count restarted. */
    fun touch() {
        lastTouchMs = System.currentTimeMillis()
        immersiveFlow.value = false
        summonedFlow.value = false
    }

    /**
     * r242: a touch on the hosted phone app. Before immersive
     * it restarts the idle count like any activity; once chrome
     * is hidden it does nothing at all, so using the app can
     * never resurrect the chrome over it.
     */
    fun contentTouch() {
        if (!immersiveFlow.value) lastTouchMs = System.currentTimeMillis()
    }

    /** Deliberate summon: chrome and exit pill back over the app, immersive kept. */
    fun summonChrome() {
        lastTouchMs = System.currentTimeMillis()
        summonedFlow.value = true
    }

    /** The summoned chrome fades again; immersive underneath is untouched. */
    fun fadeChrome() { summonedFlow.value = false }

    fun enter() {
        immersiveFlow.value = true
        summonedFlow.value = false
    }

    fun exit() {
        immersiveFlow.value = false
        summonedFlow.value = false
    }

    fun setBrowserGateOpen(open: Boolean) { browserGateFlow.value = open }

    fun setPlayerGateOpen(open: Boolean) { playerGateFlow.value = open }

    fun setBrowserSheetOpen(open: Boolean) { browserSheetFlow.value = open }

    fun setPhoneAppsGateOpen(open: Boolean) { phoneAppsGateFlow.value = open }
}

/**
 * The idle driver, file-level so the CarUi method ceiling is
 * untouched. Polls four times a second; a blocker appearing exits
 * immersive in the same pass that would have fired it, so a gate,
 * keyboard, sheet or maneuver card never sits under hidden chrome.
 */
@Composable
fun AutoImmersiveDriver(
    delayChoice: AutoImmersiveDelay,
    surfaceEligible: Boolean,
    keyboardUp: Boolean,
    settingsOrDialogOpen: Boolean,
    maneuverNeeded: Boolean,
    gateUnanswered: Boolean,
) {
    val immersive by AutoImmersiveState.immersive.collectAsState()
    LaunchedEffect(
        delayChoice, surfaceEligible, keyboardUp,
        settingsOrDialogOpen, maneuverNeeded, gateUnanswered, immersive,
    ) {
        while (true) {
            val blocked = autoImmersiveBlocked(
                surfaceEligible, keyboardUp, settingsOrDialogOpen, maneuverNeeded, gateUnanswered,
            )
            if (blocked) {
                if (AutoImmersiveState.immersive.value) AutoImmersiveState.exit()
            } else if (
                autoImmersiveShouldFire(
                    delayChoice,
                    System.currentTimeMillis() - AutoImmersiveState.lastTouchMs,
                    surfaceEligible, keyboardUp, settingsOrDialogOpen,
                    maneuverNeeded, gateUnanswered,
                    AutoImmersiveState.immersive.value,
                )
            ) {
                AutoImmersiveState.enter()
            }
            delay(250)
        }
    }
}

/** Chrome fade: the rail and pill fade out and back, never pop. */
@Composable
fun AutoImmersiveChromeFade(visible: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = fadeIn(),
        exit = fadeOut(),
    ) { content() }
}

/** The way back, always reachable while immersive. */
@Composable
fun AutoImmersiveExitPill(onExit: () -> Unit) {
    // Top-end, clear of the phone-apps rail (start side) and of
    // the virtual display's navigation dock along the bottom
    // edge (r240: bottom-centred, it overlapped that dock).
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopEnd) {
        GsButton(
            onClick = onExit,
            tone = GsTone.Neutral,
            modifier = Modifier.padding(end = 24.dp, top = 24.dp),
        ) {
            Icon(Icons.Filled.FullscreenExit, null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("Exit fullscreen")
        }
    }
}
