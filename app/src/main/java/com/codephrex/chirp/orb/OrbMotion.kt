package com.codephrex.chirp.orb

internal data class OrbMotionEnvelope(val speed: Float, val audioGain: Float)
internal object OrbMotion {
    fun envelope(state: OrbState): OrbMotionEnvelope = when (state) {
        OrbState.IDLE -> OrbMotionEnvelope(.65f, 0f)
        OrbState.TRANSMITTING -> OrbMotionEnvelope(1.2f, 1f)
        OrbState.RECEIVING -> OrbMotionEnvelope(1.1f, 1f)
        OrbState.CONNECTED -> OrbMotionEnvelope(.9f, 0f)
        OrbState.TRANSITION -> OrbMotionEnvelope(.7f, 0f)
        OrbState.BUSY -> OrbMotionEnvelope(.5f, 0f)
        OrbState.DND -> OrbMotionEnvelope(.2f, 0f)
        OrbState.OFFLINE -> OrbMotionEnvelope(.03f, 0f)
        OrbState.ERROR -> OrbMotionEnvelope(1.5f, 0f)
    }
}
