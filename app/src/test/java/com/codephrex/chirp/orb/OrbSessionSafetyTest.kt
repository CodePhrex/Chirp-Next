package com.codephrex.chirp.orb

import org.junit.Assert.*
import org.junit.Test

class OrbSessionSafetyTest {
    private val ready = OrbModel(state = OrbState.CONNECTED, connected = true, permitted = true)

    @Test fun staleGrantAfterReleaseCannotStartCapture() {
        val press = OrbReducer.reduce(ready, OrbEvent.Press)
        assertTrue(press.requestFloor)
        val release = OrbReducer.reduce(press.model, OrbEvent.Release)
        val stale = OrbReducer.reduce(release.model, OrbEvent.FloorGranted(press.model.session))
        assertFalse(stale.startCapture)
        assertFalse(stale.model.held)
    }

    @Test fun permissionRevocationStopsActiveCapture() {
        val press = OrbReducer.reduce(ready, OrbEvent.Press)
        val active = OrbReducer.reduce(press.model, OrbEvent.FloorGranted(press.model.session))
        assertTrue(active.startCapture)
        val revoked = OrbReducer.reduce(active.model, OrbEvent.Permission(false))
        assertTrue(revoked.stopCapture)
        assertFalse(revoked.model.permitted)
        assertFalse(revoked.model.held)
    }

    @Test fun disabledHapticsSuppressActivation() {
        val press = OrbReducer.reduce(ready.copy(haptics = false), OrbEvent.Press)
        val active = OrbReducer.reduce(press.model, OrbEvent.FloorGranted(press.model.session))
        assertTrue(active.startCapture)
        assertEquals(Haptic.NONE, active.haptic)
    }
}
