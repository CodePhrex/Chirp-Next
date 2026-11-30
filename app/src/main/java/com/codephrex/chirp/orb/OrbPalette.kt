package com.codephrex.chirp.orb

internal data class OrbTint(val r: Float, val g: Float, val b: Float)
internal object OrbPalette {
    fun tint(state: OrbState): OrbTint = when (state) {
        OrbState.IDLE -> OrbTint(0f, .42f, 1f)
        OrbState.TRANSMITTING -> OrbTint(0f, .85f, 1f)
        OrbState.RECEIVING -> OrbTint(.61f, .87f, 1f)
        OrbState.CONNECTED -> OrbTint(.08f, .48f, 1f)
        OrbState.TRANSITION -> OrbTint(.25f, .65f, 1f)
        OrbState.BUSY -> OrbTint(1f, .55f, .08f)
        OrbState.DND -> OrbTint(.42f, .18f, .75f)
        OrbState.OFFLINE -> OrbTint(.08f, .12f, .18f)
        OrbState.ERROR -> OrbTint(1f, .08f, .12f)
    }
}
