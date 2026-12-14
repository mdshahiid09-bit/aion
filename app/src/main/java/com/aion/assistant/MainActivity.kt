package com.aion.assistant

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aion.assistant.core.ai.ChatTemplateFormatter
import com.aion.assistant.core.ai.LlamaEngine
import com.aion.assistant.core.ai.ModelEngineState
import com.aion.assistant.core.backup.BackupManager
import com.aion.assistant.core.backup.BackupPreview
import com.aion.assistant.core.commands.LocalCommandRouter
import com.aion.assistant.core.device.DeviceHealthMonitor
import com.aion.assistant.core.memory.MemoryRetriever
import com.aion.assistant.core.models.ModelCatalog
import com.aion.assistant.core.models.ModelDownloadManager
import com.aion.assistant.core.updater.InAppUpdater
import com.aion.assistant.core.updater.ReleaseInfo
import com.aion.assistant.core.voice.OfflineVoiceController
import com.aion.assistant.data.db.AionDatabase
import com.aion.assistant.data.db.ConversationEntity
import com.aion.assistant.data.db.MemoryEntity
import com.aion.assistant.data.db.MessageEntity
import com.aion.assistant.data.prefs.UserPrefsRepository
import com.aion.assistant.data.prefs.UserProfileSettings
import com.aion.assistant.ui.theme.AionOrb
import com.aion.assistant.ui.theme.AionTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File

enum class AionDestination(val label: String) {
    CHAT("AI Chat"),
    BRAIN("AI Brain & Models"),
    MEMORY("Memory & Profile"),
    VOICE("Voice Studio"),
    COMMANDS("Command Center"),
    SETTINGS("Settings & Updates")
}

class MainActivity : ComponentActivity() {
    private lateinit var voiceController: OfflineVoiceController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as AionApp
        voiceController = OfflineVoiceController(this)

        setContent {
            val settings by app.prefs.settingsFlow.collectAsState(initial = UserProfileSettings())
            LaunchedEffect(settings.selectedVoiceName, settings.ttsSpeed, settings.ttsPitch) {
                voiceController.applyConfig(settings.selectedVoiceName, settings.ttsSpeed, settings.ttsPitch)
            }
            AionTheme(darkTheme = settings.darkTheme) {
                AionRootApp(
                    db = app.database,
                    prefs = app.prefs,
                    engine = app.llamaEngine,
                    modelManager = app.modelManager,
                    voice = voiceController,
                    settings = settings
                )
            }
        }
    }

    override fun onDestroy() {
        voiceController.shutdown()
        super.onDestroy()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AionRootApp(
    db: AionDatabase,
    prefs: UserPrefsRepository,
    engine: LlamaEngine,
    modelManager: ModelDownloadManager,
    voice: OfflineVoiceController,
    settings: UserProfileSettings
) {
    var currentDest by remember { mutableStateOf(AionDestination.CHAT) }
    var activeConversationId by remember { mutableStateOf<Long?>(null) }
    var drawerSearch by remember { mutableStateOf("") }
    val conversations by db.chatDao().observeConversations().collectAsState(initial = emptyList())
    val engineState by engine.state.collectAsState()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    // Ensure at least one active conversation
    LaunchedEffect(conversations) {
        if (activeConversationId == null && conversations.isNotEmpty()) {
            activeConversationId = conversations.first().id
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(modifier = Modifier.width(300.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("AION v2.0", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    FilledTonalButton(onClick = {
                        scope.launch {
                            val id = db.chatDao().insertConversation(ConversationEntity(title = "New Chat"))
                            activeConversationId = id
                            currentDest = AionDestination.CHAT
                            drawerState.close()
                        }
                    }) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("New")
                    }
                }
                HorizontalDivider()

                // Navigation Hubs
                AionDestination.entries.forEach { dest ->
                    NavigationDrawerItem(
                        label = { Text(dest.label) },
                        selected = currentDest == dest,
                        onClick = {
                            currentDest = dest
                            scope.launch { drawerState.close() }
                        },
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
                    )
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                Text(
                    "Conversation History",
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )
                OutlinedTextField(
                    value = drawerSearch,
                    onValueChange = { drawerSearch = it },
                    placeholder = { Text("Search chats...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
                )

                val filtered = conversations.filter {
                    drawerSearch.isBlank() || it.title.contains(drawerSearch, ignoreCase = true)
                }
                LazyColumn(modifier = Modifier.weight(1f)) {
                    items(filtered, key = { it.id }) { conv ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            NavigationDrawerItem(
                                label = { Text(conv.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                selected = currentDest == AionDestination.CHAT && activeConversationId == conv.id,
                                onClick = {
                                    activeConversationId = conv.id
                                    currentDest = AionDestination.CHAT
                                    scope.launch { drawerState.close() }
                                },
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = {
                                scope.launch {
                                    db.chatDao().deleteConversation(conv.id)
                                    if (activeConversationId == conv.id) activeConversationId = null
                                }
                            }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete chat", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    ) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(currentDest.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            val subtitle = when (val s = engineState) {
                                is ModelEngineState.Unloaded -> "Offline • No Model Loaded"
                                is ModelEngineState.Loading -> "Loading ${s.modelName}..."
                                is ModelEngineState.Ready -> "Ready • ${s.modelName}"
                                is ModelEngineState.Generating -> "Generating • ${s.modelName}"
                                is ModelEngineState.Error -> "Engine Error"
                            }
                            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                            Icon(Icons.Default.Menu, contentDescription = "Menu")
                        }
                    },
                    actions = {
                        IconButton(onClick = { currentDest = AionDestination.BRAIN }) {
                            Icon(Icons.Default.Memory, contentDescription = "Models")
                        }
                    }
                )
            }
        ) { padding ->
            Box(modifier = Modifier.padding(padding).fillMaxSize()) {
                when (currentDest) {
                    AionDestination.CHAT -> ChatScreen(
                        db = db,
                        engine = engine,
                        voice = voice,
                        settings = settings,
                        conversationId = activeConversationId,
                        onConversationCreated = { activeConversationId = it },
                        onOpenModels = { currentDest = AionDestination.BRAIN },
                        onToast = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                    )
                    AionDestination.BRAIN -> BrainModelsScreen(
                        engine = engine,
                        modelManager = modelManager,
                        prefs = prefs,
                        settings = settings,
                        onToast = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                    )
                    AionDestination.MEMORY -> MemoryProfileScreen(
                        db = db,
                        prefs = prefs,
                        settings = settings,
                        onToast = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                    )
                    AionDestination.VOICE -> VoiceStudioScreen(
                        voice = voice,
                        prefs = prefs,
                        settings = settings,
                        onToast = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                    )
                    AionDestination.COMMANDS -> CommandCenterScreen(
                        onToast = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                    )
                    AionDestination.SETTINGS -> SettingsScreen(
                        db = db,
                        prefs = prefs,
                        settings = settings,
                        onToast = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                    )
                }
            }
        }
    }
}

// ==============================================================================
// SCREEN 1: STREAMING AI CHAT (REAL LLAMA.CPP + MEMORY RAG + LOCAL COMMANDS)
// ==============================================================================

@Composable
fun ChatScreen(
    db: AionDatabase,
    engine: LlamaEngine,
    voice: OfflineVoiceController,
    settings: UserProfileSettings,
    conversationId: Long?,
    onConversationCreated: (Long) -> Unit,
    onOpenModels: () -> Unit,
    onToast: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val engineState by engine.state.collectAsState()
    val isListening by voice.isListening.collectAsState()
    val messages by remember(conversationId) {
        if (conversationId != null) db.chatDao().observeMessages(conversationId)
        else kotlinx.coroutines.flow.flowOf(emptyList())
    }.collectAsState(initial = emptyList())

    var inputText by remember { mutableStateOf("") }
    var generationJob by remember { mutableStateOf<Job?>(null) }
    val listState = rememberLazyListState()

    val micPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            voice.startListening(
                onResult = { spoken -> inputText = spoken },
                onError = { err -> onToast(err) }
            )
        } else {
            onToast("Microphone permission required for offline voice input.")
        }
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.size - 1)
    }

    fun sendPrompt(textToSend: String) {
        val trimmed = textToSend.trim()
        if (trimmed.isEmpty()) return
        inputText = ""

        generationJob?.cancel()
        generationJob = scope.launch {
            val convId = conversationId ?: db.chatDao().insertConversation(
                ConversationEntity(title = trimmed.take(36))
            ).also { onConversationCreated(it) }

            if (messages.isEmpty()) {
                db.chatDao().renameConversation(convId, trimmed.take(36))
            }

            db.chatDao().insertMessage(MessageEntity(conversationId = convId, role = "user", content = trimmed))
            db.chatDao().touchConversation(convId)

            // 1. Check Offline Local Command Router first
            val cmdResult = LocalCommandRouter.tryExecute(context, trimmed)
            if (cmdResult.handled) {
                db.chatDao().insertMessage(
                    MessageEntity(conversationId = convId, role = "assistant", content = cmdResult.response, modelName = "Offline Command Engine")
                )
                if (settings.autoSpeakReplies) voice.speak(cmdResult.response)
                return@launch
            }

            // 2. Auto-extract Long-Term Memory if relevant
            MemoryRetriever.autoExtractAndSave(db.memoryDao(), trimmed)?.let { onToast(it) }

            // 3. Check if native GGUF model is loaded
            if (engineState !is ModelEngineState.Ready) {
                db.chatDao().insertMessage(
                    MessageEntity(
                        conversationId = convId,
                        role = "assistant",
                        content = "No offline GGUF model is currently loaded. Open 'AI Brain & Models' to download a Tier 1 model (e.g. Qwen 2.5 0.5B) or import a local .gguf file.",
                        modelName = "System"
                    )
                )
                return@launch
            }

            val historyBefore = db.chatDao().getMessages(convId).dropLast(1)
            val relevantMemories = MemoryRetriever.retrieveRelevant(db.memoryDao(), trimmed, limit = 5)
            val formatted = ChatTemplateFormatter.buildPrompt(
                architecture = engine.currentArchitecture(),
                modelName = engine.currentModelName(),
                profile = settings,
                memories = relevantMemories,
                history = historyBefore,
                userMessage = trimmed
            )

            val assistantMsgId = db.chatDao().insertMessage(
                MessageEntity(conversationId = convId, role = "assistant", content = "", modelName = engine.currentModelName())
            )

            val buffer = StringBuilder()
            val startMs = System.currentTimeMillis()
            var tokenCount = 0

            try {
                engine.generateStream(formattedPrompt = formatted).collect { tok ->
                    buffer.append(tok)
                    tokenCount++
                    val elapsed = ((System.currentTimeMillis() - startMs) / 1000f).coerceAtLeast(0.1f)
                    db.chatDao().updateMessageContent(assistantMsgId, buffer.toString(), tokenCount / elapsed)
                }
                val finalReply = buffer.toString().trim()
                if (finalReply.isEmpty()) {
                    db.chatDao().updateMessageContent(assistantMsgId, "(Generation stopped)")
                } else if (settings.autoSpeakReplies) {
                    voice.speak(finalReply)
                }
            } catch (e: Exception) {
                db.chatDao().updateMessageContent(assistantMsgId, buffer.toString() + "\n[Error: ${e.message}]")
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (engineState is ModelEngineState.Unloaded || engineState is ModelEngineState.Error) {
            Surface(color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (engineState is ModelEngineState.Error) (engineState as ModelEngineState.Error).message
                        else "Load an offline GGUF model to chat",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onOpenModels) { Text("Load Model") }
                }
            }
        }

        if (messages.isEmpty()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                    AionOrb(size = 110.dp, isActive = engineState is ModelEngineState.Ready, reducedMotion = settings.reducedMotion)
                    Spacer(Modifier.height(16.dp))
                    Text("Namaste ${settings.userName}", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "100% Offline AI Brain • Long-Term Memory • Local Commands (/battery, /storage, /time, /open settings, /remind 5 Tea)",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(messages, key = { it.id }) { msg ->
                    val isUser = msg.role == "user"
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
                    ) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (isUser) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.widthIn(max = 310.dp)
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = msg.content.ifEmpty { "..." },
                                    color = if (isUser) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                                )
                                if (!isUser && msg.modelName.isNotBlank()) {
                                    Spacer(Modifier.height(6.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            text = if (msg.tokensPerSec > 0f) "${msg.modelName} • ${"%.1f".format(msg.tokensPerSec)} tok/s" else msg.modelName,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        IconButton(onClick = {
                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            cm.setPrimaryClip(ClipData.newPlainText("AION", msg.content))
                                            onToast("Copied")
                                        }, modifier = Modifier.size(22.dp)) {
                                            Icon(Icons.Default.ContentCopy, contentDescription = "Copy", modifier = Modifier.size(14.dp))
                                        }
                                        IconButton(onClick = { voice.speak(msg.content) }, modifier = Modifier.size(22.dp)) {
                                            Icon(Icons.Default.VolumeUp, contentDescription = "Speak", modifier = Modifier.size(14.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Input Bar
        Surface(tonalElevation = 4.dp, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.padding(10.dp).fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                IconButton(onClick = {
                    if (isListening) voice.stopListening()
                    else micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }) {
                    Icon(
                        if (isListening) Icons.Default.MicOff else Icons.Default.Mic,
                        contentDescription = "Voice Input",
                        tint = if (isListening) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                    )
                }
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    placeholder = { Text(if (isListening) "Listening..." else "Message AION or /command...") },
                    modifier = Modifier.weight(1f),
                    maxLines = 4
                )
                if (engineState is ModelEngineState.Generating) {
                    IconButton(onClick = { engine.stopGeneration() }) {
                        Icon(Icons.Default.Stop, contentDescription = "Stop", tint = MaterialTheme.colorScheme.error)
                    }
                } else {
                    IconButton(onClick = { sendPrompt(inputText) }) {
                        Icon(Icons.Default.Send, contentDescription = "Send", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

// ==============================================================================
// SCREEN 2: AI BRAIN & IN-APP MODEL MANAGER (RESUMABLE + LOCAL GGUF IMPORT)
// ==============================================================================

@Composable
fun BrainModelsScreen(
    engine: LlamaEngine,
    modelManager: ModelDownloadManager,
    prefs: UserPrefsRepository,
    settings: UserProfileSettings,
    onToast: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val health = remember { DeviceHealthMonitor.readSnapshot(context) }
    val engineState by engine.state.collectAsState()
    val downloadProgress by modelManager.activeDownload.collectAsState()
    val installed by modelManager.installedModels.collectAsState()

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val res = modelManager.importLocalGguf(uri, "imported_${System.currentTimeMillis()}.gguf")
                res.onSuccess { onToast("Imported ${it.name} (${it.sizeMb} MB)") }
                    .onFailure { onToast("Import failed: ${it.message}") }
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Live Hardware & RAM Guard", fontWeight = FontWeight.Bold)
                    Text("RAM: ${health.availableRamMb} MB free / ${health.totalRamMb} MB total (${health.cpuCores} cores)")
                    Text("Storage: ${"%.1f".format(health.freeStorageGb)} GB free / ${"%.1f".format(health.totalStorageGb)} GB")
                    Text("Recommended: ${health.recommendedTier}", color = MaterialTheme.colorScheme.primary)
                    if (engineState is ModelEngineState.Ready) {
                        Spacer(Modifier.height(6.dp))
                        Button(onClick = { scope.launch { engine.unloadModel(); onToast("Model unloaded — RAM freed") } }) {
                            Text("Unload Active Model")
                        }
                    }
                }
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Installed Local Models (${installed.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                OutlinedButton(onClick = { importLauncher.launch(arrayOf("*/*")) }) {
                    Text("Import .gguf")
                }
            }
        }

        if (installed.isEmpty()) {
            item { Text("No local GGUF models installed yet. Download one below or import from phone storage.", style = MaterialTheme.typography.bodySmall) }
        } else {
            items(installed, key = { it.filePath }) { mod ->
                val isLoaded = (engineState as? ModelEngineState.Ready)?.modelPath == mod.filePath
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(mod.name, fontWeight = FontWeight.Bold)
                        Text("${mod.sizeMb} MB • SHA-256: ${mod.sha256Short}", style = MaterialTheme.typography.bodySmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                enabled = !isLoaded && engineState !is ModelEngineState.Loading,
                                onClick = {
                                    scope.launch {
                                        prefs.setLastLoadCrashed(true)
                                        val res = engine.loadModel(mod.filePath, mod.name, settings.lowMemoryMode)
                                        prefs.setLastLoadCrashed(false)
                                        res.onSuccess {
                                            prefs.setActiveModel(mod.filePath, mod.name)
                                            onToast("Loaded ${mod.name} (arch: $it)")
                                        }.onFailure {
                                            onToast(it.message ?: "Load failed")
                                        }
                                    }
                                }
                            ) { Text(if (isLoaded) "Active" else "Load Brain") }
                            OutlinedButton(onClick = {
                                scope.launch {
                                    if (isLoaded) engine.unloadModel()
                                    modelManager.deleteModel(mod.filePath)
                                    onToast("Deleted ${mod.name}")
                                }
                            }) { Text("Delete") }
                        }
                    }
                }
            }
        }

        item {
            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
            Text("Verified GGUF Model Catalog", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }

        items(ModelCatalog.models, key = { it.id }) { item ->
            val alreadyInstalled = installed.any { it.name == item.fileName }
            val activeDl = downloadProgress?.takeIf { it.modelId == item.id }
            val ramWarning = health.totalRamMb < item.minRamMb

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("${item.name} (${item.quantization})", fontWeight = FontWeight.Bold)
                    Text("${item.family} • ${item.sizeMb} MB • ${item.license}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    Text("Languages: ${item.languages}", style = MaterialTheme.typography.bodySmall)
                    Text(item.description, style = MaterialTheme.typography.bodySmall)
                    if (ramWarning) {
                        Text("Hardware Warning: Needs ~${item.minRamMb} MB total RAM for comfort.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                    }
                    if (activeDl != null) {
                        val pct = if (activeDl.totalBytes > 0) (activeDl.bytesDownloaded.toFloat() / activeDl.totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
                        LinearProgressIndicator(progress = { pct }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
                        Text(
                            activeDl.error ?: "${(pct * 100).toInt()}% • ${"%.1f".format(activeDl.speedMbps)} MB/s ${if (activeDl.isPaused) "(Paused)" else ""}",
                            style = MaterialTheme.typography.labelSmall
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (activeDl.isPaused || activeDl.error != null) {
                                Button(onClick = { modelManager.startOrResumeDownload(item) }) { Text("Resume") }
                            } else {
                                OutlinedButton(onClick = { modelManager.pauseDownload() }) { Text("Pause") }
                            }
                            TextButton(onClick = { modelManager.cancelDownload(item) }) { Text("Cancel") }
                        }
                    } else if (!alreadyInstalled) {
                        Button(onClick = { modelManager.startOrResumeDownload(item) }) {
                            Text("Download (${item.sizeMb} MB)")
                        }
                    } else {
                        Text("Installed Locally ✓", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

// ==============================================================================
// SCREEN 3: LONG-TERM MEMORY & PERSONAL PROFILE / PERSONALITY
// ==============================================================================

@Composable
fun MemoryProfileScreen(
    db: AionDatabase,
    prefs: UserPrefsRepository,
    settings: UserProfileSettings,
    onToast: (String) -> Unit
) {
    var tab by remember { mutableIntStateOf(0) }
    val memories by db.memoryDao().observeAll().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()

    var memInput by remember { mutableStateOf("") }
    var memCategory by remember { mutableStateOf("Personal") }
    var memSearch by remember { mutableStateOf("") }

    var name by remember(settings.userName) { mutableStateOf(settings.userName) }
    var lang by remember(settings.languageMode) { mutableStateOf(settings.languageMode) }
    var tone by remember(settings.responseTone) { mutableStateOf(settings.responseTone) }
    var instructions by remember(settings.customInstructions) { mutableStateOf(settings.customInstructions) }

    Column(modifier = Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = tab) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Long-Term Memory (${memories.size})") })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Profile & Personality") })
        }

        if (tab == 0) {
            Column(modifier = Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = memSearch,
                    onValueChange = { memSearch = it },
                    label = { Text("Search memories...") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = memInput,
                        onValueChange = { memInput = it },
                        label = { Text("Add permanent memory ($memCategory)") },
                        modifier = Modifier.weight(1f)
                    )
                    Button(onClick = {
                        val t = memInput.trim()
                        if (t.isNotEmpty()) {
                            scope.launch {
                                db.memoryDao().insert(
                                    MemoryEntity(
                                        category = memCategory,
                                        content = t,
                                        keywords = MemoryRetriever.extractKeywords(t).joinToString(","),
                                        importance = 4
                                    )
                                )
                                memInput = ""
                                onToast("Memory saved locally")
                            }
                        }
                    }) { Text("Save") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Personal", "Project", "Preference", "Goal").forEach { cat ->
                        FilterChip(selected = memCategory == cat, onClick = { memCategory = cat }, label = { Text(cat) })
                    }
                }
                val filtered = memories.filter {
                    memSearch.isBlank() || it.content.contains(memSearch, ignoreCase = true) || it.category.contains(memSearch, ignoreCase = true)
                }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(filtered, key = { it.id }) { mem ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Row(modifier = Modifier.padding(12.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${mem.category} • Importance ${mem.importance}/5", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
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
        } else {
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Your Name / Nickname") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = lang, onValueChange = { lang = it }, label = { Text("Language (Hinglish / English / Hindi)") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = tone, onValueChange = { tone = it }, label = { Text("Tone (Casual / Formal / Technical)") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = instructions, onValueChange = { instructions = it }, label = { Text("Custom System Instructions") }, modifier = Modifier.fillMaxWidth(), minLines = 3)
                Button(onClick = {
                    scope.launch {
                        prefs.updateProfile(name, lang, tone, instructions)
                        onToast("Profile & Personality saved")
                    }
                }) { Text("Save Personality") }
            }
        }
    }
}

// ==============================================================================
// SCREEN 4: OFFLINE VOICE STUDIO
// ==============================================================================

@Composable
fun VoiceStudioScreen(
    voice: OfflineVoiceController,
    prefs: UserPrefsRepository,
    settings: UserProfileSettings,
    onToast: (String) -> Unit
) {
    val ttsReady by voice.ttsReady.collectAsState()
    val voices by voice.voices.collectAsState()
    val scope = rememberCoroutineScope()
    var speed by remember(settings.ttsSpeed) { mutableFloatStateOf(settings.ttsSpeed) }
    var pitch by remember(settings.ttsPitch) { mutableFloatStateOf(settings.ttsPitch) }

    LazyColumn(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Auto-Speak AI Replies (Offline TTS)")
                Switch(checked = settings.autoSpeakReplies, onCheckedChange = { scope.launch { prefs.setAutoSpeak(it) } })
            }
            Text("Speaking Speed: ${"%.2f".format(speed)}x")
            Slider(value = speed, onValueChange = { speed = it }, valueRange = 0.6f..1.8f, onValueChangeFinished = {
                scope.launch { prefs.setVoiceConfig(settings.selectedVoiceName, speed, pitch) }
            })
            Text("Voice Pitch: ${"%.2f".format(pitch)}x")
            Slider(value = pitch, onValueChange = { pitch = it }, valueRange = 0.6f..1.6f, onValueChangeFinished = {
                scope.launch { prefs.setVoiceConfig(settings.selectedVoiceName, speed, pitch) }
            })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = ttsReady, onClick = {
                    voice.speak("Namaste ${settings.userName}, main AION hoon. Mera offline voice engine ready hai.")
                }) { Text("Preview Voice") }
                OutlinedButton(onClick = { voice.stopSpeaking() }) { Text("Stop") }
            }
            Spacer(Modifier.height(8.dp))
            Text("Available Offline Local Voices (${voices.size})", fontWeight = FontWeight.Bold)
        }

        items(voices, key = { it.name }) { v ->
            val selected = settings.selectedVoiceName == v.name
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.padding(12.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(v.label, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                        Text(v.name, style = MaterialTheme.typography.labelSmall)
                    }
                    Button(onClick = {
                        scope.launch {
                            prefs.setVoiceConfig(v.name, speed, pitch)
                            voice.applyConfig(v.name, speed, pitch)
                            voice.speak("Voice selected.")
                            onToast("Selected ${v.label}")
                        }
                    }) { Text(if (selected) "Selected" else "Use") }
                }
            }
        }
    }
}

// ==============================================================================
// SCREEN 5: OFFLINE COMMAND CENTER & LOCAL REMINDERS
// ==============================================================================

@Composable
fun CommandCenterScreen(onToast: (String) -> Unit) {
    val context = LocalContext.current
    val health = remember { DeviceHealthMonitor.readSnapshot(context) }
    var appQuery by remember { mutableStateOf("") }
    var reminderText by remember { mutableStateOf("") }
    var reminderMins by remember { mutableStateOf("5") }

    val notifPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("100% Offline Device Telemetry", fontWeight = FontWeight.Bold)
                Text("Battery: ${health.batteryPercent}% (${if (health.isCharging) "Charging" else "Discharging"})")
                Text("Free RAM: ${health.availableRamMb} MB / ${health.totalRamMb} MB")
                Text("Free Storage: ${"%.1f".format(health.freeStorageGb)} GB")
                Text("Local Time: ${health.currentTimeFormatted}")
            }
        }

        Text("Quick Offline Settings", fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { LocalCommandRouter.openSettings(context, Settings.ACTION_SETTINGS) }) { Text("Settings") }
            OutlinedButton(onClick = { LocalCommandRouter.openSettings(context, Settings.ACTION_WIFI_SETTINGS) }) { Text("Wi-Fi") }
            OutlinedButton(onClick = { LocalCommandRouter.openSettings(context, Settings.ACTION_BLUETOOTH_SETTINGS) }) { Text("Bluetooth") }
        }

        Text("Launch Installed App (Offline)", fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(value = appQuery, onValueChange = { appQuery = it }, label = { Text("App name (e.g. Calculator)") }, modifier = Modifier.weight(1f))
            Button(onClick = {
                val res = LocalCommandRouter.launchAppByName(context, appQuery)
                onToast(if (res != null) "Opened $res" else "App not found")
            }) { Text("Open") }
        }

        Text("Schedule Offline Local Reminder", fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = reminderMins, onValueChange = { reminderMins = it }, label = { Text("Mins") }, modifier = Modifier.width(90.dp))
            OutlinedTextField(value = reminderText, onValueChange = { reminderText = it }, label = { Text("Reminder message") }, modifier = Modifier.weight(1f))
        }
        Button(onClick = {
            if (Build.VERSION.SDK_INT >= 33) notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            val m = reminderMins.toIntOrNull() ?: 5
            if (reminderText.isNotBlank()) {
                LocalCommandRouter.scheduleReminder(context, m, reminderText.trim())
                onToast("Offline reminder set for $m min(s)")
                reminderText = ""
            }
        }) { Text("Set Local Reminder") }
    }
}

// ==============================================================================
// SCREEN 6: SETTINGS, SAF BACKUP & RESTORE, IN-APP GITHUB UPDATER
// ==============================================================================

@Composable
fun SettingsScreen(
    db: AionDatabase,
    prefs: UserPrefsRepository,
    settings: UserProfileSettings,
    onToast: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var ghOwner by remember(settings.githubOwner) { mutableStateOf(settings.githubOwner) }
    var ghRepo by remember(settings.githubRepo) { mutableStateOf(settings.githubRepo) }
    var latestRelease by remember { mutableStateOf<ReleaseInfo?>(null) }
    var updateProgress by remember { mutableStateOf<Float?>(null) }
    var pendingRestore by remember { mutableStateOf<BackupPreview?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            scope.launch {
                val res = BackupManager.exportToUri(context, uri, db, prefs)
                onToast(res.getOrElse { "Export failed: ${it.message}" })
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val res = BackupManager.inspectBackupUri(context, uri)
                res.onSuccess { pendingRestore = it }
                    .onFailure { onToast("Invalid backup: ${it.message}") }
            }
        }
    }

    if (pendingRestore != null) {
        val prev = pendingRestore!!
        AlertDialog(
            onDismissRequest = { pendingRestore = null },
            title = { Text("Confirm Restore (v${prev.version})") },
            text = {
                Text("This backup contains ${prev.conversationsCount} chats, ${prev.messagesCount} messages, and ${prev.memoriesCount} memories. Existing local data will be replaced. Continue?")
            },
            confirmButton = {
                Button(onClick = {
                    pendingRestore = null
                    scope.launch {
                        val res = BackupManager.restoreFromPreview(prev, db, prefs)
                        onToast(res.getOrElse { "Restore failed: ${it.message}" })
                    }
                }) { Text("Restore") }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestore = null }) { Text("Cancel") }
            }
        )
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Appearance & 4GB RAM Performance", fontWeight = FontWeight.Bold)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Dark Theme")
            Switch(checked = settings.darkTheme, onCheckedChange = { scope.launch { prefs.setTheme(it) } })
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Low-Memory Mode (Recommended for 4GB RAM)")
            Switch(checked = settings.lowMemoryMode, onCheckedChange = { scope.launch { prefs.setLowMemory(it) } })
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Reduced Motion")
            Switch(checked = settings.reducedMotion, onCheckedChange = { scope.launch { prefs.setReducedMotion(it) } })
        }

        HorizontalDivider()
        Text("Local Backup & Restore (SAF)", fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { exportLauncher.launch("aion_backup_${System.currentTimeMillis()}.json") }) { Text("Export Backup") }
            OutlinedButton(onClick = { importLauncher.launch(arrayOf("application/json", "*/*")) }) { Text("Import & Restore") }
        }

        HorizontalDivider()
        Text("In-App GitHub Release Updater", fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = ghOwner, onValueChange = { ghOwner = it }, label = { Text("GitHub Username") }, modifier = Modifier.weight(1f), singleLine = true)
            OutlinedTextField(value = ghRepo, onValueChange = { ghRepo = it }, label = { Text("Repo") }, modifier = Modifier.width(110.dp), singleLine = true)
        }
        Button(onClick = {
            scope.launch {
                prefs.setGithubRepo(ghOwner, ghRepo)
                val res = InAppUpdater.checkLatestRelease(ghOwner, ghRepo)
                res.onSuccess {
                    latestRelease = it
                    onToast("Latest release: ${it.tagName}")
                }.onFailure { onToast("Update check failed: ${it.message}") }
            }
        }) { Text("Check for In-App Update") }

        latestRelease?.let { rel ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Available: ${rel.tagName} (Installed: v${BuildConfig.VERSION_NAME})", fontWeight = FontWeight.Bold)
                    if (updateProgress != null) {
                        LinearProgressIndicator(progress = { updateProgress!! }, modifier = Modifier.fillMaxWidth())
                    }
                    if (!rel.apkDownloadUrl.isNullOrBlank()) {
                        Button(onClick = {
                            scope.launch {
                                updateProgress = 0.01f
                                val res = InAppUpdater.downloadUpdateApk(context, rel.apkDownloadUrl) { p -> updateProgress = p }
                                updateProgress = null
                                res.onSuccess { apk -> InAppUpdater.installDownloadedApk(context, apk) }
                                    .onFailure { onToast("Download failed: ${it.message}") }
                            }
                        }) { Text("Download & Install Update") }
                    }
                }
            }
        }

        HorizontalDivider()
        Text("About AION", fontWeight = FontWeight.Bold)
        Text("AION v${BuildConfig.VERSION_NAME} • Package: ${BuildConfig.APPLICATION_ID}", style = MaterialTheme.typography.bodySmall)
        Text("100% Offline-First Personal AI Assistant • Native llama.cpp (ARM64) • Zero Cloud AI APIs • Zero Telemetry.", style = MaterialTheme.typography.bodySmall)
    }
}
