package app.autospace.car

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r234 passenger-gate restoration: the pure decisions every gate
 * surface shares. The browser gate itself is wired in
 * BrowserPassengerGate (poll-fed PassengerGateTrigger, covered by
 * PassengerGateTriggerTest); these pin the player/mini decision
 * and the resume-prompt ordering that buried the gate.
 */
class PassengerGateWiringTest {

    @Test
    fun gateOpensOnlyWhileMovingUnanswered() {
        // Entry while moving, nobody has answered: ask.
        assertTrue(playerGateShouldOpen(moving = true, passengerAllowed = false, driverAnswered = false))
        // Parked: never ask.
        assertFalse(playerGateShouldOpen(moving = false, passengerAllowed = false, driverAnswered = false))
        // Passenger allowance holds across stops and re-starts:
        // moving again does not re-ask.
        assertFalse(playerGateShouldOpen(moving = true, passengerAllowed = true, driverAnswered = false))
        // Driver answered Yes for this moving stretch: audio-only,
        // no re-ask until a stop lapses the answer.
        assertFalse(playerGateShouldOpen(moving = true, passengerAllowed = false, driverAnswered = true))
    }

    @Test
    fun resumePromptNeverCoversGate() {
        // The offline-library case: fresh open while moving, saved
        // position pending, gate open — prompt waits.
        assertFalse(resumePromptVisible(resumePending = true, hasError = false, gateOpen = true))
        // Gate answered: the prompt follows.
        assertTrue(resumePromptVisible(resumePending = true, hasError = false, gateOpen = false))
        // No saved position, or an error screen: no prompt either way.
        assertFalse(resumePromptVisible(resumePending = false, hasError = false, gateOpen = false))
        assertFalse(resumePromptVisible(resumePending = true, hasError = true, gateOpen = false))
    }
}
