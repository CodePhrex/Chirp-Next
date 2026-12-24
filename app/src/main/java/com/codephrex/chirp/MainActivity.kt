package com.codephrex.chirp

import android.app.ActivityManager
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.result.contract.ActivityResultContracts
import com.codephrex.chirp.orb.MicrophoneCapture
import android.content.Context
import android.opengl.GLSurfaceView
import android.os.Bundle
import kotlinx.coroutines.delay
import android.view.Choreographer
import android.view.MotionEvent
import android.view.HapticFeedbackConstants
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.codephrex.chirp.orb.LiquidRenderer
import com.codephrex.chirp.orb.OrbState

private val ChirpColors = darkColorScheme(
    primary = Color(0xFF006CFF),
    onPrimary = Color(0xFFF2F7FF),
    secondary = Color(0xFF9BDFFF),
    tertiary = Color(0xFF00D9FF),
    background = Color(0xFF020711),
    onBackground = Color(0xFFF2F7FF),
    surface = Color(0xFF04152C),
    onSurface = Color(0xFFF2F7FF)
)

class MainActivity : ComponentActivity() {
    private var renderer: LiquidRenderer? = null
    private var surface: GLSurfaceView? = null
    private var resumed = false
    private val microphone by lazy { MicrophoneCapture(this) }
    private var liveMic by mutableStateOf(false)
    private var micStatus by mutableStateOf("Microphone off")
    private val micPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) liveMic = false
        micStatus = if (granted) "Permission granted; hold orb to preview" else "Microphone permission denied"
    }
    private fun stopMic() {
        microphone.stop()
        renderer?.audio = LiquidRenderer.Audio()
    }
    private fun startMic(engine: LiquidRenderer) {
        if (!liveMic || !resumed) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        val started = microphone.start({ frame ->
            if (engine.touching) engine.audio = LiquidRenderer.Audio(frame.amplitude, frame.low, frame.mid, frame.high)
        }, { reason -> runOnUiThread { micStatus = reason } })
        micStatus = if (started) "Local microphone preview" else "Microphone busy; retry"
    }
    private var failure by mutableStateOf<String?>(null)

    private var targetFps = 30
    private var lastRequest = 0L
    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!resumed) return
            val interval = 1_000_000_000L / targetFps
            if (frameTimeNanos - lastRequest >= interval - 1_000_000L) {
                surface?.requestRender()
                lastRequest = frameTimeNanos
            }
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val manager = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val supported = manager.deviceConfigurationInfo.reqGlEsVersion >= 0x30000
        setContent {
            MaterialTheme(colorScheme = ChirpColors) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background,
                    contentColor = MaterialTheme.colorScheme.onBackground) {
                Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 16.dp)) {
                    var destination by remember { mutableStateOf("Chirp") }
                    // Controls scroll below the orb rather than consuming its render height.
                    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                        .padding(top = 12.dp, bottom = 8.dp)) {
                    if (destination == "Chirp") {
                    Text("Chirp!", style = MaterialTheme.typography.headlineLarge)
                    Text("SIGNATURE COLLECTION / AQUA", color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.labelMedium)
                    Text("Hold orb to preview illumination", style = MaterialTheme.typography.bodySmall)
                    var selected by remember { mutableStateOf(OrbState.IDLE) }
                    var amplitude by remember { mutableStateOf(0f) }
                    var fps by remember { mutableStateOf(30) }
                    var diagnostics by remember { mutableStateOf(LiquidRenderer.Diagnostics()) }
                    LaunchedEffect(Unit) {
                        while (true) {
                            diagnostics = renderer?.diagnostics ?: LiquidRenderer.Diagnostics()
                            delay(1000)
                        }
                    }
                    var haptics by rememberSaveable { mutableStateOf(true) }
                    val hapticsEnabled = rememberUpdatedState(haptics)
                    var expanded by remember { mutableStateOf(false) }
                    if (!supported) {
                        Text("OpenGL ES 3.0 is required for this preview.")
                    } else {
                        Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                        AndroidView(
                            modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth().aspectRatio(1f),
                            onRelease = { view ->
                                renderer?.touching = false
                                stopMic()
                                view.onPause()
                                if (surface === view) { surface = null; renderer = null }
                            },
                            factory = { context ->
                                GLSurfaceView(context).apply {
                                    setEGLContextClientVersion(3)
                                    setEGLConfigChooser(8, 8, 8, 8, 16, 0)
                                    val engine = LiquidRenderer { reason ->
                                        runOnUiThread { if (!isDestroyed) failure = reason }
                                    }
                                    renderer = engine
                                    engine.state = selected
                                    engine.audio = LiquidRenderer.Audio(amplitude)
                                    setRenderer(engine)
                                    renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
                                    setOnTouchListener { view, event ->
                                        when (event.actionMasked) {
                                            MotionEvent.ACTION_DOWN -> {
                                                val w = view.width.toFloat()
                                                val h = view.height.toFloat()
                                                val eye = 4.5f * maxOf(1f, h / w.coerceAtLeast(1f))
                                                val radius = h / (2f * kotlin.math.tan(Math.toRadians(20.0)).toFloat() *
                                                    kotlin.math.sqrt(eye * eye - 1f))
                                                val dx = event.x - w / 2f
                                                val dy = event.y - h / 2f
                                                engine.touching = dx * dx + dy * dy <= radius * radius
                                                if (engine.touching && hapticsEnabled.value) view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                                if (engine.touching) engine.touchOrigin = LiquidRenderer.TouchOrigin(dx/radius, -dy/radius, System.nanoTime())
                                                if (engine.touching) startMic(engine)
                                                engine.touching
                                            }
                                            MotionEvent.ACTION_MOVE -> true
                                            MotionEvent.ACTION_UP -> { val wasHeld = engine.touching; engine.touching = false; stopMic(); if (wasHeld) { if (hapticsEnabled.value) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); view.performClick() }; true }
                                            MotionEvent.ACTION_CANCEL -> { engine.touching = false; stopMic(); true }
                                            else -> true
                                        }
                                    }
                                    contentDescription = "Aqua orb. Hold to preview illumination; no transmission."
                                    surface = this
                                    if (!resumed) onPause()
                                }
                            }
                        )
                        }
                        Box {
                            OutlinedButton(onClick = { expanded = true }) { Text("Simulated state: " + selected.name) }
                            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                                OrbState.values().forEach { item ->
                                    DropdownMenuItem(text = { Text(item.name) }, onClick = {
                                        selected = item
                                        renderer?.state = item
                                        expanded = false
                                    })
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(30, 60).forEach { rate ->
                                FilterChip(selected = fps == rate, onClick = {
                                    fps = rate
                                    targetFps = rate
                                }, label = { Text("$rate FPS target") })
                            }
                        }
                        Text("GPU: " + diagnostics.gpu, style = MaterialTheme.typography.bodySmall)
                        Text("Pipeline: " + diagnostics.pipeline, style = MaterialTheme.typography.bodySmall)
                        Text("Draw callbacks/s: " + diagnostics.fps.toInt() + " / target " + fps, style = MaterialTheme.typography.bodySmall)
                        Row { Switch(checked = haptics, onCheckedChange = { haptics = it }); Text("Touch haptics", Modifier.padding(12.dp)) }
                        Row { Switch(checked = liveMic, onCheckedChange = { enabled ->
                            liveMic = enabled
                            if (!enabled) { stopMic(); micStatus = "Microphone off" }
                            else if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) micPermission.launch(Manifest.permission.RECORD_AUDIO)
                            else micStatus = "Hold orb to preview microphone"
                        }); Text("Local microphone preview", Modifier.padding(12.dp)) }
                        Text(micStatus, style = MaterialTheme.typography.bodySmall)
                        Text("Simulated voice amplitude")
                        Slider(value = amplitude, enabled = !liveMic, onValueChange = {
                            amplitude = it
                            renderer?.audio = LiquidRenderer.Audio(it)
                        })
                        failure?.let { Text("Renderer error: " + it, color = MaterialTheme.colorScheme.error) }
                    }
                    Text("Visual fidelity and physical-device performance are not yet validated.", style = MaterialTheme.typography.bodySmall)
                    } else {
                        Text(destination, style = MaterialTheme.typography.headlineLarge)
                        Text("Preview destination — functionality not implemented.")
                    }
                    }
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        listOf("Home", "Chirp", "Recent", "Channels").forEach { item ->
                            NavigationBarItem(selected = destination == item, onClick = { destination = item }, icon = { Text(when(item) { "Home" -> "⌂"; "Chirp" -> "◉"; "Recent" -> "◷"; else -> "≋" }) }, label = { Text(item) })
                        }
                    }
                }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        surface?.onResume()
        lastRequest = 0L
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    override fun onPause() {
        resumed = false
        renderer?.touching = false
        stopMic()
        Choreographer.getInstance().removeFrameCallback(frameCallback)
        surface?.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        stopMic()
        surface = null
        renderer = null
        super.onDestroy()
    }
}
