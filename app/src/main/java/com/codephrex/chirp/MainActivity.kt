package com.codephrex.chirp

import android.Manifest
import android.content.pm.PackageManager
import android.view.MotionEvent
import androidx.activity.result.contract.ActivityResultContracts
import com.codephrex.chirp.orb.MicCapture
import android.app.ActivityManager
import android.content.Context
import android.opengl.GLSurfaceView
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.codephrex.chirp.orb.LiquidRenderer
import com.codephrex.chirp.orb.OrbState
import com.codephrex.chirp.orb.AndroidOrbHaptics

class MainActivity : ComponentActivity() {
    private var surface: GLSurfaceView? = null
    private var resumed = false
    private var renderer: LiquidRenderer? = null
    private val mic by lazy { MicCapture(applicationContext) }
    private val haptics by lazy { AndroidOrbHaptics(applicationContext) }
    private val preferences by lazy { getSharedPreferences("orb_preferences", MODE_PRIVATE) }
    private var hapticsEnabled by mutableStateOf(true)
    private var hapticIntensity by mutableStateOf(70)
    private var feedbackState = OrbState.IDLE

    private fun feedback(next: OrbState) {
        val previous = feedbackState
        feedbackState = next
        renderer?.visualState = next
        haptics.transition(previous, next, resumed && hapticsEnabled, hapticIntensity)
    }

    private var held by mutableStateOf(false)
    private var previewGeneration = 0L
    private var audioStatus by mutableStateOf("Hold orb to preview local audio")
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        audioStatus = if (granted) "Permission granted; hold orb again" else "Microphone permission denied"
    }

    private fun beginPreview() {
        if (!resumed || held || failure != null) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            permission.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        val target = renderer ?: return
        val generation = ++previewGeneration
        held = true
        feedback(OrbState.TRANSMITTING)
        target.previewActive = true
        audioStatus = "Local microphone preview • not transmitting"
        if (!mic.start({ frame ->
            runOnUiThread {
                if (generation == previewGeneration && held && resumed && renderer === target) {
                    target.audio = LiquidRenderer.Audio(frame.amplitude, frame.low, frame.mid, frame.high)
                }
            }
        }, { reason ->
            runOnUiThread {
                if (generation == previewGeneration && held && !isDestroyed) {
                    endPreview()
                    feedback(OrbState.ERROR)
                    audioStatus = reason
                }
            }
        })) {
            endPreview()
            feedback(OrbState.BUSY)
            audioStatus = "Microphone busy; release and try again"
        }
    }

    private fun endPreview() {
        ++previewGeneration
        held = false
        mic.stop()
        renderer?.previewActive = false
        feedback(OrbState.IDLE)
        renderer?.audio = LiquidRenderer.Audio()
        audioStatus = "Hold orb to preview local audio"
    }
    private var failure by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        hapticsEnabled = preferences.getBoolean("haptics_enabled", true)
        hapticIntensity = preferences.getInt("haptic_intensity", 70).coerceIn(1, 100)
        val manager = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val supported = manager.deviceConfigurationInfo.reqGlEsVersion >= 0x30000
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                primary = Color(0xFF00D9FF), background = Color(0xFF020711),
                surface = Color(0xFF020711), onBackground = Color(0xFFF2F7FF),
                onSurface = Color(0xFFF2F7FF)
            )) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Column(Modifier.fillMaxSize().systemBarsPadding()) {
                    Text("Chirp! Orb Laboratory", modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.headlineSmall)
                    Text(audioStatus, modifier = Modifier.padding(horizontal = 16.dp).semantics { liveRegion = LiveRegionMode.Polite })
                    if (supported && failure == null) {
                        Button(
                            onClick = { if (held) endPreview() else beginPreview() },
                            modifier = Modifier.padding(horizontal = 16.dp),
                            enabled = failure == null
                        ) {
                            Text(if (held) "Stop local audio preview" else "Start local audio preview")
                        }
                    }
                    Row(Modifier.padding(horizontal = 16.dp)) {
                        Text("Orb vibration", modifier = Modifier.weight(1f))
                        Switch(checked = hapticsEnabled, onCheckedChange = {
                            hapticsEnabled = it
                            preferences.edit().putBoolean("haptics_enabled", it).apply()
                            if (!it) haptics.cancel()
                        })
                    }
                    Text("Vibration intensity: $hapticIntensity% (supported hardware)", modifier = Modifier.padding(horizontal = 16.dp))
                    Slider(value = hapticIntensity.toFloat(), onValueChange = {
                        hapticIntensity = it.toInt().coerceIn(1, 100)
                    }, onValueChangeFinished = {
                        preferences.edit().putInt("haptic_intensity", hapticIntensity).apply()
                    }, valueRange = 1f..100f, enabled = hapticsEnabled,
                        modifier = Modifier.padding(horizontal = 16.dp))
                    Text("Only devices with amplitude control honour this; others pulse at their fixed strength.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 16.dp))
                    if (!supported) {
                        Text("OpenGL ES 3.0 is required for this preview.")
                    } else {
                        AndroidView(
                            modifier = Modifier.fillMaxWidth().weight(1f),
                            factory = { context ->
                                GLSurfaceView(context).apply {
                                    setEGLContextClientVersion(3)
                                    setEGLConfigChooser(8, 8, 8, 8, 16, 0)
                                    val liquid = LiquidRenderer { reason ->
                                        runOnUiThread { if (!isDestroyed) { endPreview(); failure = reason } }
                                    }
                                    renderer = liquid
                                    setRenderer(liquid)
                                    contentDescription = "Liquid orb local microphone preview"
                                    setOnTouchListener { _, event ->
                                        when (event.actionMasked) {
                                            MotionEvent.ACTION_DOWN -> beginPreview()
                                            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL,
                                            MotionEvent.ACTION_POINTER_UP -> endPreview()
                                        }
                                        true
                                    }
                                    renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
                                    surface = this
                                    if (!resumed) onPause()
                                }
                            }
                        )
                        failure?.let { Text("Renderer error: " + it, color = MaterialTheme.colorScheme.error) }
                    }
                    Text("Visual fidelity and physical-device performance are not yet validated.", modifier = Modifier.padding(16.dp))
                }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        surface?.onResume()
    }

    override fun onPause() {
        resumed = false
        endPreview()
        haptics.cancel()
        surface?.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        endPreview()
        renderer = null
        surface = null
        super.onDestroy()
    }
}
