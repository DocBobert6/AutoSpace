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
 * r235: auto-immersive fullscreen. Any open app or surface expands
 * to fill the display after an idle stretch (default 8 seconds;
 * Off / 5 / 8 / 10 in Settings, under Appearance): the rail, the
 * Meridian pill and the content inset fade away, an Exit fullscreen
 * pill stays reachable, head-unit BACK restores the chrome, and any
 * touch restores it too and restarts the idle count.
 *
 * It never fires, and an active immersive exits at once, while:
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

    @Volatile
    var lastTouchMs: Long = System.currentTimeMillis()
        private set

    /** Any touch: chrome back, idle count restarted. */
    fun touch() {
        lastTouchMs = System.currentTimeMillis()
        immersiveFlow.value = false
    }

    fun enter() { immersiveFlow.value = true }

    fun exit() { immersiveFlow.value = false }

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
    // Bottom-end, clear of the phone-apps rail (start side) and
    // of centred app navigation along the bottom edge (r240:
    // centred, it overlapped the virtual display dock).
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomEnd) {
        GsButton(
            onClick = onExit,
            tone = GsTone.Neutral,
            modifier = Modifier.padding(end = 24.dp, bottom = 24.dp),
        ) {
            Icon(Icons.Filled.FullscreenExit, null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("Exit fullscreen")
        }
    }
}
