package app.autospace.car

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.autospace.notify.CarMotion

/**
 * r234: the browser passenger gate, restored. The Gecko rewrite
 * (r229) dropped the gate wiring from the browser shell while its
 * header comment kept claiming "the same driving gates", so
 * browsing — and page video — while moving showed no warning at
 * all. This composable is the whole wiring, kept file-level so
 * the WebApp method ceiling is untouched: WebApp emits it last,
 * so the dialog draws above the page, the chrome, fullscreen and
 * every sheet.
 *
 * Rules, exactly as the gate has always run (see PassengerGate):
 * per browser entry while moving, again on a parked-to-moving
 * transition while the browser is open, never persisted, no
 * don't-ask-again, a stop closes an unanswered gate but does not
 * clear a passenger allowance, "Yes" closes the browser (the
 * caller's [onDriving]), "I'm a passenger" allows browsing until
 * this browser session ends. The page keeps playing behind the
 * dialog until it is answered — nothing here pauses it.
 *
 * Motion is fed poll by poll into [PassengerGateTrigger]: the
 * shared 1 s [CarMotion.movingFlow] emits every second even when
 * the answer is unchanged, which is what the sustained-motion
 * streak counts. Collecting it as state instead would conflate
 * equal values and starve the streak — the gate would never open.
 * While a car keyboard is up the gate defers until typing ends
 * (r47), never dropping the requirement.
 *
 * [onGateOpenChanged] reports the open state so the caller can
 * route BACK to "Yes" while the gate is up.
 */
@Composable
fun BrowserPassengerGate(
    typingActive: () -> Boolean,
    onDriving: () -> Unit,
    onGateOpenChanged: (Boolean) -> Unit,
    reportGate: (Boolean) -> Unit = AutoImmersiveState::setBrowserGateOpen,
) {
    val trigger = remember { PassengerGateTrigger() }
    var gateOpen by remember { mutableStateOf(false) }
    var passengerAllowed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        CarMotion.movingFlow.collect { moving ->
            when (trigger.onPoll(moving, typingActive(), passengerAllowed)) {
                GateSignal.OPEN -> gateOpen = true
                GateSignal.CLOSE -> gateOpen = false
                GateSignal.NONE -> Unit
            }
        }
    }
    SideEffect { onGateOpenChanged(gateOpen) }
    // r235: an unanswered gate blocks auto-immersive and exits it,
    // so the question is never covered and stays reachable.
    SideEffect { reportGate(gateOpen) }
    DisposableEffect(Unit) { onDispose { reportGate(false) } }
    if (gateOpen) {
        PassengerGateDialog(
            onDriving = {
                gateOpen = false
                onDriving()
            },
            onPassenger = {
                passengerAllowed = true
                gateOpen = false
            },
        )
    }
}
