package com.aion.assistant

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aion.assistant.core.device.DeviceHealthMonitor
import com.aion.assistant.data.db.MemoryEntity
import com.aion.assistant.ui.theme.AionTheme
import kotlinx.coroutines.launch
import java.util.Locale

enum class AionDestination(val label: String) {
    CHAT("AI Chat"),
    BRAIN("AI Brain & Models"),
    MEMORY("Memory & Profile"),
    VOICE("Voice Studio"),
    COMMANDS("Command Center"),
    SETTINGS("Settings & Updates")
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val db = (application as AionApp).database
        setContent {
            var darkTheme by remember { mutableStateOf(true) }
            AionTheme(darkTheme = darkTheme) {
                AionRootScreen(
                    db = db,
                    darkTheme = darkTheme,
                    onToggleTheme = { darkTheme = !darkTheme }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AionRootScreen(
    db: com.aion.assistant.data.db.AionDatabase,
    darkTheme: Boolean,
    onToggleTheme: () -> Unit
) {
    var currentDest by remember { mutableStateOf(AionDestination.CHAT) }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet {
                Text(
                    "AION Offline AI",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(20.dp)
                )
                HorizontalDivider()
                AionDestination.entries.forEach { dest ->
                    NavigationDrawerItem(
                        label = { Text(dest.label) },
                        selected = currentDest == dest,
                        onClick = {
                            currentDest = dest
                            scope.launch { drawerState.close() }
                        },
                        modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
                    )
                }
            }
        }
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(currentDest.label) },
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                            Icon(Icons.Default.Menu, contentDescription = "Menu")
                        }
                    }
                )
            }
        ) { padding ->
            Box(modifier = Modifier.padding(padding).fillMaxSize()) {
                when (currentDest) {
                    AionDestination.CHAT -> ChatPlaceholderScreen()
                    AionDestination.BRAIN -> BrainModelsScreen()
                    AionDestination.MEMORY -> MemoryScreen(db)
                    AionDestination.VOICE -> VoiceStudioScreen()
                    AionDestination.COMMANDS -> CommandCenterScreen()
                    AionDestination.SETTINGS -> SettingsScreen(darkTheme, onToggleTheme)
                }
            }
        }
    }
}

@Composable
fun ChatPlaceholderScreen() {
    Column(
        modifier = Modifier.fillMaxSize().padding(20.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Model Status: No GGUF Model Loaded", fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text("Offline Mode Ready. Part 2 mein native llama.cpp engine connect hoga aur real local inference chalega.")
            }
        }
        Text(
            "AION v1.0.0 — Part 1 Foundation Build",
            style = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
fun BrainModelsScreen() {
    val context = LocalContext.current
    val snapshot = remember { DeviceHealthMonitor.readSnapshot(context) }
    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Live Device Hardware Guard", fontWeight = FontWeight.Bold)
                Text("Total RAM: ${snapshot.totalRamMb} MB | Free: ${snapshot.availableRamMb} MB")
                Text("Free Storage: ${"%.1f".format(snapshot.freeStorageGb)} GB / ${"%.1f".format(snapshot.totalStorageGb)} GB")
                Text("Recommended: ${snapshot.recommendedTier}", color = MaterialTheme.colorScheme.primary)
            }
        }
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Curated 4GB-Safe GGUF Catalog (Part 3)", fontWeight = FontWeight.Bold)
                Text("• Qwen2.5-0.5B-Instruct (Q4_K_M) ~400 MB")
                Text("• Llama-3.2-1B-Instruct (Q4_K_M) ~780 MB")
                Text("• Qwen2.5-1.5B-Instruct (Q4_K_M) ~1.1 GB")
            }
        }
    }
}

@Composable
fun MemoryScreen(db: com.aion.assistant.data.db.AionDatabase) {
    val memories by db.memoryDao().observeAll().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var newMemoryText by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = newMemoryText,
                onValueChange = { newMemoryText = it },
                label = { Text("Add permanent memory") },
                modifier = Modifier.weight(1f)
            )
            Button(onClick = {
                val trimmed = newMemoryText.trim()
                if (trimmed.isNotEmpty()) {
                    scope.launch {
                        db.memoryDao().insert(MemoryEntity(category = "Personal", content = trimmed))
                        newMemoryText = ""
                    }
                }
            }) { Text("Save") }
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(memories, key = { it.id }) { mem ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(12.dp).fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(mem.category, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            Text(mem.content)
                        }
                        IconButton(onClick = { scope.launch { db.memoryDao().delete(mem) } }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun VoiceStudioScreen() {
    val context = LocalContext.current
    var tts by remember { mutableStateOf<TextToSpeech?>(null) }
    var ttsReady by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        val engine = TextToSpeech(context) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
        }
        engine.language = Locale("en", "IN")
        tts = engine
        onDispose { engine.shutdown() }
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Offline Voice Preview (Android TTS Fallback)", fontWeight = FontWeight.Bold)
        Button(
            enabled = ttsReady,
            onClick = {
                tts?.speak("Namaste, main AION hoon. Offline voice system taiyaar hai.", TextToSpeech.QUEUE_FLUSH, null, "aion_preview")
            }
        ) {
            Text(if (ttsReady) "Test Offline Voice" else "Initializing TTS...")
        }
    }
}

@Composable
fun CommandCenterScreen() {
    val context = LocalContext.current
    val snapshot = remember { DeviceHealthMonitor.readSnapshot(context) }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("100% Offline Local Commands", fontWeight = FontWeight.Bold)
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Battery: ${snapshot.batteryPercent}% (${if (snapshot.isCharging) "Charging" else "Not Charging"})")
                Text("Time: ${snapshot.currentTimeFormatted}")
                Text("Free Storage: ${"%.1f".format(snapshot.freeStorageGb)} GB")
            }
        }
        Button(onClick = {
            context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }) {
            Text("Open Android Settings")
        }
    }
}

@Composable
fun SettingsScreen(darkTheme: Boolean, onToggleTheme: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Dark Theme")
            Switch(checked = darkTheme, onCheckedChange = { onToggleTheme() })
        }
        HorizontalDivider()
        Text("In-App Updater: Ready for GitHub Releases (Part 3)", style = MaterialTheme.typography.bodyMedium)
        Text("Package: com.aion.assistant | Version: 1.0.0", style = MaterialTheme.typography.bodySmall)
    }
}
