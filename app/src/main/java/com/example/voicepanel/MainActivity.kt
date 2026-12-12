package com.example.voicepanel

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : ComponentActivity() {

    private var status by mutableStateOf("Ready")
    private lateinit var live: LiveMic

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        live = LiveMic { msg -> runOnUiThread { status = msg } }
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                VoicePanel(live = live, status = status, onStatus = { status = it })
            }
        }
    }

    override fun onDestroy() {
        live.stop()
        super.onDestroy()
    }
}

@Composable
fun VoicePanel(live: LiveMic, status: String, onStatus: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var preset by remember { mutableStateOf(Preset.DEEP) }
    var micOn by remember { mutableStateOf(false) }
    var fileUri by remember { mutableStateOf<Uri?>(null) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }

    LaunchedEffect(preset) { live.ratio = preset.ratio }

    DisposableEffect(Unit) {
        onDispose {
            live.stop()
            player?.release()
        }
    }

    fun startMic() {
        live.start()
        micOn = true
        onStatus("Mic on - ${preset.label}")
    }

    val micPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startMic() else onStatus("Microphone permission denied")
    }

    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            fileUri = uri
            onStatus("File selected")
        }
    }

    fun toggleMic() {
        when {
            micOn -> {
                live.stop()
                micOn = false
                onStatus("Mic off")
            }
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED -> startMic()
            else -> micPermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    fun processFile() {
        val uri = fileUri ?: return
        onStatus("Processing...")
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: error("Cannot open the file")
                    val processed = WavProcessor.process(bytes, preset.ratio)
                    val file = File(context.getExternalFilesDir(null), "voice_${System.currentTimeMillis()}.wav")
                    file.writeBytes(processed)
                    file
                }
            }
            result.onSuccess { file ->
                try {
                    player?.release()
                    player = MediaPlayer().apply {
                        setDataSource(file.absolutePath)
                        prepare()
                        start()
                    }
                    onStatus("Playing ${file.name}")
                } catch (e: Exception) {
                    onStatus("Playback failed: ${e.message}")
                }
            }.onFailure { onStatus("Error: ${it.message}") }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF2A0F4F), Color(0xFF0B3C5D), Color(0xFF0F5E4A))
                )
            )
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, top = 48.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            "Voice Panel",
            style = MaterialTheme.typography.headlineMedium,
            color = Color.White,
            fontWeight = FontWeight.Bold
        )

        Panel("Voice Preset") {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Preset.entries.forEach { p ->
                    FilterChip(
                        selected = preset == p,
                        onClick = { preset = p },
                        label = { Text(p.label) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        Panel("Live Microphone") {
            Text(
                "Speak and hear your changed voice. Use headphones to avoid feedback.",
                color = Color.White.copy(alpha = 0.8f)
            )
            Button(
                onClick = { toggleMic() },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (micOn) Color(0xFFE53935) else Color(0xFF43A047)
                )
            ) {
                Text(if (micOn) "Stop Mic" else "Start Mic")
            }
        }

        Panel("Audio File (WAV)") {
            Text(
                fileUri?.lastPathSegment ?: "No file selected",
                color = Color.White.copy(alpha = 0.8f)
            )
            OutlinedButton(
                onClick = { filePicker.launch(arrayOf("audio/wav", "audio/x-wav", "audio/wave")) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Pick WAV File", color = Color.White)
            }
            Button(
                onClick = { processFile() },
                enabled = fileUri != null,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF8E24AA))
            ) {
                Text("Apply ${preset.label} and Play")
            }
            OutlinedButton(
                onClick = {
                    player?.release()
                    player = null
                    onStatus("Playback stopped")
                },
                enabled = player != null,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Stop Playback", color = Color.White)
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color.Black.copy(alpha = 0.3f))
        ) {
            Text(
                status,
                modifier = Modifier.padding(16.dp),
                color = Color.White
            )
        }
    }
}

@Composable
private fun Panel(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.12f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleLarge,
                color = Color.White,
                fontWeight = FontWeight.SemiBold
            )
            content()
        }
    }
}
