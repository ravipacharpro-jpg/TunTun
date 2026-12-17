package ai.onecore.feature.chat

import ai.onecore.core.design.ModuleInstallAction
import ai.onecore.core.design.TunTunMarkdownText
import ai.onecore.core.design.TunTunTokens
import ai.onecore.core.design.decodeSampledBitmap
import ai.onecore.core.orchestrator.AgentKind
import ai.onecore.core.orchestrator.AgentStep
import ai.onecore.core.orchestrator.AppReleaseInfo
import ai.onecore.core.orchestrator.BridgeCatalog
import ai.onecore.core.orchestrator.BridgeProcessManager
import ai.onecore.core.orchestrator.ChatHistoryRepository
import ai.onecore.core.orchestrator.ChatMessage
import ai.onecore.core.orchestrator.ChatSegment
import ai.onecore.core.orchestrator.ChatSessionSummary
import ai.onecore.core.orchestrator.CustomAgentManager
import ai.onecore.core.orchestrator.CustomAgentProfile
import ai.onecore.core.orchestrator.DynamicIslandPrefs
import ai.onecore.core.orchestrator.ManagedModuleId
import ai.onecore.core.orchestrator.ManagedModuleInfo
import ai.onecore.core.orchestrator.ModelOption
import ai.onecore.core.orchestrator.ModuleInstallState
import ai.onecore.core.orchestrator.ModuleManager
import ai.onecore.core.orchestrator.TunTunAgentService
import ai.onecore.core.orchestrator.TunTunAppUpdater
import ai.onecore.core.orchestrator.TunTunOrchestrator
import ai.onecore.core.orchestrator.OpenCodeCommand
import ai.onecore.core.orchestrator.OpenCodeIntegration
import ai.onecore.core.orchestrator.OrchestratorEvent
import ai.onecore.core.orchestrator.PendingPermission
import ai.onecore.core.orchestrator.PendingQuestion
import ai.onecore.core.orchestrator.QuestionOption
import ai.onecore.core.orchestrator.TaskStepState
import ai.onecore.core.vault.CapabilityManifest
import ai.onecore.core.vault.GitHubSignInSheet
import ai.onecore.core.vault.TokenRequestPayload
import ai.onecore.core.vault.TokenRequestSheet
import ai.onecore.core.vault.VaultRepository
import ai.onecore.feature.browser.ObscuraBrowserSheet
import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.Density
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import java.io.File

private data class AttachedUpload(
    val name: String,
    val localPath: String,
    val mimeType: String,
)

private fun isImageUpload(upload: AttachedUpload): Boolean {
    if (upload.mimeType.startsWith("image/", ignoreCase = true)) return true
    val lower = upload.name.lowercase()
    return lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") || lower.endsWith(".webp") || lower.endsWith(".gif")
}

private fun truncateFileName(name: String, maxLen: Int = 22): String {
    if (name.length <= maxLen) return name
    val dot = name.lastIndexOf('.')
    return if (dot in 1 until name.length - 1 && name.length - dot <= 6) {
        val ext = name.substring(dot)
        val keep = (maxLen - ext.length - 3).coerceAtLeast(4)
        "${name.take(keep)}...$ext"
    } else {
        "${name.take(maxLen - 3)}..."
    }
}

/** Small Meta-style "9:41 AM" label for message bubbles. */
private fun formatMessageTime(timestampMs: Long): String {
    if (timestampMs <= 0L) return ""
    return runCatching {
        java.text.SimpleDateFormat("h:mm a", java.util.Locale.getDefault())
            .format(java.util.Date(timestampMs))
    }.getOrDefault("")
}

/** One row of OpenCode's Ctrl+P command palette, mirrored inside the app menu. */
private data class OpenCodePaletteAction(
    val id: String,
    val title: String,
    val category: String,
    val slash: String? = null,
)

/** Same actions OpenCode lists in its command palette, grouped the way OpenCode groups them. */
private fun openCodePaletteActions(hasVariants: Boolean): List<OpenCodePaletteAction> = buildList {
    add(OpenCodePaletteAction("session.list", "Switch session", "Session", "sessions"))
    add(OpenCodePaletteAction("session.new", "New session", "Session", "new"))
    add(OpenCodePaletteAction("session.clear", "Clear session", "Session", "clear"))
    add(OpenCodePaletteAction("open.menu", "Open session or project", "Session", "open"))
    add(OpenCodePaletteAction("model.list", "Switch model", "Agent", "models"))
    add(OpenCodePaletteAction("agent.list", "Switch agent", "Agent", "agents"))
    add(OpenCodePaletteAction("usage.show", "View usage", "Agent", "usage"))
    add(OpenCodePaletteAction("mcp.list", "MCP servers", "Agent", "mcps"))
    add(OpenCodePaletteAction("variant.cycle", "Variant cycle", "Agent"))
    if (hasVariants) add(OpenCodePaletteAction("variant.list", "Switch model variant", "Agent", "variants"))
    add(OpenCodePaletteAction("provider.connect", "Connect an integration", "Integration", "connect"))
    add(OpenCodePaletteAction("opencode.settings", "Open settings", "System", "settings"))
    add(OpenCodePaletteAction("opencode.status", "View status", "System", "status"))
    add(OpenCodePaletteAction("opencode.update", "Update OpenCode", "System", "update"))
    add(OpenCodePaletteAction("server.pair", "Pair device", "System", "pair"))
    add(OpenCodePaletteAction("service.restart", "Restart service", "System", "restart"))
    add(OpenCodePaletteAction("location.reload", "Reload configuration", "System", "reload"))
    add(OpenCodePaletteAction("opencode.debug", "View debug info", "System", "debug"))
    add(OpenCodePaletteAction("theme.switch", "Switch theme", "System", "themes"))
    add(OpenCodePaletteAction("help.show", "Help", "System", "help"))
    add(OpenCodePaletteAction("docs.open", "Open docs", "System"))
    add(OpenCodePaletteAction("app.exit", "Exit the app", "System", "exit"))
}

/** Slash commands that open an app section instead of being sent to the engine. */
private data class ClientSlashAction(
    val triggers: List<String>,
    val title: String,
    val actionId: String,
)

private val ClientSlashActions = listOf(
    ClientSlashAction(listOf("model", "models"), "Switch model", "model.list"),
    ClientSlashAction(listOf("agent", "agents"), "Switch agent", "agent.list"),
    ClientSlashAction(listOf("usage"), "View usage", "usage.show"),
    ClientSlashAction(listOf("connect", "login", "auth"), "Connect an integration", "provider.connect"),
    ClientSlashAction(listOf("reload"), "Reload configuration", "location.reload"),
    ClientSlashAction(listOf("restart"), "Restart service", "service.restart"),
    ClientSlashAction(listOf("sessions", "resume", "continue"), "Switch session", "session.list"),
    ClientSlashAction(listOf("new"), "New session", "session.new"),
    ClientSlashAction(listOf("clear"), "Clear session", "session.clear"),
    ClientSlashAction(listOf("open", "projects", "project"), "Open session or project", "open.menu"),
    ClientSlashAction(listOf("settings"), "Open settings", "opencode.settings"),
    ClientSlashAction(listOf("status"), "View status", "opencode.status"),
    ClientSlashAction(listOf("themes", "theme"), "Switch theme", "theme.switch"),
    ClientSlashAction(listOf("variants", "variant", "thinking", "effort"), "Switch model variant", "variant.list"),
    ClientSlashAction(listOf("help"), "Help", "help.show"),
    ClientSlashAction(listOf("debug"), "View debug info", "opencode.debug"),
    ClientSlashAction(listOf("exit", "quit", "q"), "Exit the app", "app.exit"),
)

private data class SlashSuggestion(
    val trigger: String,
    val aliases: List<String> = emptyList(),
    val title: String,
    val description: String = "",
    val actionId: String? = null,
) {
    fun matches(query: String): Boolean {
        if (query.isBlank()) return true
        return (listOf(trigger) + aliases).any { it.contains(query, ignoreCase = true) } ||
            title.contains(query, ignoreCase = true)
    }
}

private val FallbackOpenCodeCommands = listOf(
    OpenCodeCommand("init", "Create or update AGENTS.md"),
    OpenCodeCommand("compact", "Compact the current session"),
    OpenCodeCommand("share", "Share this session"),
    OpenCodeCommand("undo", "Undo the last change"),
    OpenCodeCommand("redo", "Redo the last undone change"),
    OpenCodeCommand("review", "Review the current changes"),
)

/** Mirrors OpenCode's "/" menu: app actions first, then the engine's own commands. */
private fun buildSlashSuggestions(serverCommands: List<OpenCodeCommand>): List<SlashSuggestion> {
    val result = mutableListOf<SlashSuggestion>()
    val seen = mutableSetOf<String>()
    ClientSlashActions.forEach { action ->
        val primary = action.triggers.first()
        action.triggers.forEach { seen.add(it) }
        result.add(
            SlashSuggestion(
                trigger = primary,
                aliases = action.triggers.drop(1),
                title = action.title,
                actionId = action.actionId,
            )
        )
    }
    (serverCommands.ifEmpty { FallbackOpenCodeCommands }).forEach { command ->
        if (seen.add(command.name)) {
            result.add(
                SlashSuggestion(
                    trigger = command.name,
                    title = command.description.ifBlank { "Run /${command.name}" },
                    description = command.description,
                )
            )
        }
    }
    return result
}

private fun clientSlashActionFor(name: String): ClientSlashAction? =
    ClientSlashActions.firstOrNull { action -> action.triggers.any { it.equals(name, ignoreCase = true) } }

/** Returns (name, arguments) for "/name args", or null when the text is not a slash command. */
private fun parseSlashInput(text: String): Pair<String, String>? {
    val trimmed = text.trim()
    if (!trimmed.startsWith("/") || trimmed.contains('\n')) return null
    val body = trimmed.removePrefix("/")
    val separator = body.indexOfFirst { it.isWhitespace() }
    val name = if (separator == -1) body else body.substring(0, separator)
    if (name.isBlank()) return null
    val args = if (separator == -1) "" else body.substring(separator + 1).trim()
    return name to args
}

private class AgentTabState(
    initialSessionId: String,
    initialModel: ModelOption? = null,
) {
    var currentSessionId by mutableStateOf(initialSessionId)
    var chatRemoteSessionId by mutableStateOf<String?>(null)
    var activeRemoteSessionId by mutableStateOf<String?>(null)
    val messages = mutableStateListOf<ChatMessage>()
    val liveSteps = mutableStateListOf<AgentStep>()
    val liveSegments = mutableStateListOf<ChatSegment>()
    var isRunning by mutableStateOf(false)
    var streamingText by mutableStateOf("")
    var displayedStreamText by mutableStateOf("")
    var runError by mutableStateOf<String?>(null)
    var retryPrompt by mutableStateOf<String?>(null)
    var imageGenProgress by mutableStateOf<Pair<Int, String>?>(null)
    var activeRunJob: Job? = null
    val queuedPrompts = mutableStateListOf<Triple<String, String, String?>>()
    var pendingQuestion by mutableStateOf<PendingQuestion?>(null)
    var questionSending by mutableStateOf(false)
    var questionError by mutableStateOf<String?>(null)
    var pendingPermission by mutableStateOf<PendingPermission?>(null)
    var permissionSending by mutableStateOf(false)
    var selectedModel by mutableStateOf<ModelOption?>(initialModel)
    var availableModels by mutableStateOf<List<ModelOption>>(emptyList())
    var modelsLoading by mutableStateOf(false)
    var contextUsage by mutableStateOf<Pair<Int, Int>?>(null)
    var editingIndex by mutableStateOf<Int?>(null)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TunTunChatScreen(
    vault: VaultRepository,
    bridge: BridgeProcessManager,
    moduleManager: ModuleManager,
    historyRepo: ChatHistoryRepository? = null,
    orchestrator: TunTunOrchestrator = remember(bridge) { TunTunOrchestrator(bridge) },
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val resolvedHistoryRepo = historyRepo ?: remember(context) { ChatHistoryRepository(context.applicationContext) }
    val manifest by vault.manifest.collectAsState()
    val moduleInfos by moduleManager.modules.collectAsState()
    val savedSessions by resolvedHistoryRepo.sessions.collectAsState()
    var activeAgent by remember { mutableStateOf(AgentKind.OPENCODE) }
    var reasoningLevel by remember { mutableStateOf("Auto") }
    var agentMode by remember { mutableStateOf("build") }
    var availableIntegrations by remember { mutableStateOf<List<OpenCodeIntegration>>(emptyList()) }
    var showModelSheet by remember { mutableStateOf(false) }
    var showControlMenu by remember { mutableStateOf(false) }
    var controlCommands by remember { mutableStateOf<List<OpenCodeCommand>>(emptyList()) }
    var controlCommandsLoading by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf(TextFieldValue("")) }
    val composerFocus = remember { FocusRequester() }
    val attachedFiles = remember { mutableStateListOf<AttachedUpload>() }

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    var showSettingsSheet by remember { mutableStateOf(false) }
    var settingsInitialCategory by remember { mutableStateOf<String?>(null) }
    var sessionMenuId by remember { mutableStateOf<String?>(null) }
    var renameTarget by remember { mutableStateOf<ChatSessionSummary?>(null) }
    var renameDraft by remember { mutableStateOf("") }
    var showContextDialog by remember { mutableStateOf(false) }
    var showSetupSheet by remember { mutableStateOf(false) }
    var showObscuraSheet by remember { mutableStateOf(false) }
    var showGitHubSignIn by remember { mutableStateOf(false) }
    var pendingTokenRequest by remember { mutableStateOf<TokenRequestPayload?>(null) }
    val customAgentManager = remember(bridge) { CustomAgentManager(bridge) }
    var customAgents by remember { mutableStateOf(customAgentManager.loadAgents()) }
    var activeCustomAgent by remember { mutableStateOf<CustomAgentProfile?>(null) }

    // Shared text from other apps / tuntun:// links fills the composer instead of getting lost.
    LaunchedEffect(Unit) {
        val sharePrefs = context.getSharedPreferences("tuntun_prefs", Context.MODE_PRIVATE)
        val shared = sharePrefs.getString("pending_share_text", null)
        if (!shared.isNullOrBlank()) {
            input = TextFieldValue(shared)
            sharePrefs.edit().remove("pending_share_text").apply()
            runCatching { composerFocus.requestFocus() }
        }
    }

    val uiPrefs = remember(context) { context.getSharedPreferences("onecore_ui", android.content.Context.MODE_PRIVATE) }
    var chatFontScale by remember { mutableFloatStateOf(uiPrefs.getFloat("font_scale", 1.0f)) }
    var themeMode by remember { mutableStateOf(uiPrefs.getString("theme_mode", "default") ?: "default") }
    var selectedVoiceName by remember { mutableStateOf(uiPrefs.getString("tts_voice_name", "") ?: "") }
    var speechRate by remember { mutableFloatStateOf(uiPrefs.getFloat("tts_speech_rate", 0.90f)) }
    var voiceAutoSend by remember { mutableStateOf(uiPrefs.getBoolean("voice_auto_send", false)) }
    var pendingVoiceSend by remember { mutableStateOf(false) }
    val tabStates = remember { androidx.compose.runtime.mutableStateMapOf<String, AgentTabState>() }
    val bridgeAuthCache = remember { androidx.compose.runtime.mutableStateMapOf<AgentKind, BridgeAuthStatus>() }
    val veniceController = remember { VeniceBridgeController() }
    var veniceMounted by remember { mutableStateOf(false) }
    var veniceAlwaysOn by remember { mutableStateOf(uiPrefs.getBoolean(PREF_VENICE_ALWAYS_ON, false)) }
    var venicePendingCmd by remember { mutableStateOf<String?>(null) }
    var voiceCallActive by remember { mutableStateOf(false) }
    var talkerThinking by remember { mutableStateOf(false) }
    var talkerSpeaking by remember { mutableStateOf(false) }
    var talkerLastLine by remember { mutableStateOf("") }
    val talkerHistory = remember { mutableStateListOf<TalkerTurn>() }
    var neuralPlayer by remember { mutableStateOf<android.media.MediaPlayer?>(null) }
    val rootView = androidx.compose.ui.platform.LocalView.current

    fun tabKeyFor(kind: AgentKind, custom: CustomAgentProfile?): String =
        custom?.id?.let { "custom:$it" } ?: kind.id

    fun restoreModelFor(kind: AgentKind, custom: CustomAgentProfile?): ModelOption? {
        if (custom != null) {
            val m = custom.defaultModel.ifBlank { custom.models.firstOrNull().orEmpty() }
            return if (m.isNotBlank()) ModelOption("custom:${custom.id}", m, m, isFree = true, supportsReasoning = false) else null
        }
        if (kind == AgentKind.VENICE) return null
        val suffix = if (kind == AgentKind.OPENCODE) "" else "_${kind.id}"
        val savedPid = uiPrefs.getString("sel_model_provider$suffix", null) ?: return null
        if (savedPid.startsWith("custom:")) return null
        if (kind == AgentKind.CODEX && savedPid != "codex") return null
        if (kind == AgentKind.ANTIGRAVITY && savedPid != "antigravity") return null
        if (kind == AgentKind.OPENCODE && (savedPid == "codex" || savedPid == "antigravity")) return null
        val savedId = uiPrefs.getString("sel_model_id$suffix", null) ?: return null
        val savedName = uiPrefs.getString("sel_model_name$suffix", null) ?: savedId
        return ModelOption(
            providerId = savedPid,
            modelId = savedId,
            displayName = savedName,
            isFree = uiPrefs.getBoolean("sel_model_free$suffix", true),
            supportsReasoning = uiPrefs.getBoolean("sel_model_reason$suffix", false),
        )
    }

    fun getOrCreateTab(kind: AgentKind, custom: CustomAgentProfile?): AgentTabState {
        val key = tabKeyFor(kind, custom)
        return tabStates.getOrPut(key) {
            AgentTabState(
                initialSessionId = resolvedHistoryRepo.newSessionId(),
                initialModel = restoreModelFor(kind, custom),
            )
        }
    }

    val currentTab = getOrCreateTab(activeAgent, activeCustomAgent)
    val messages = currentTab.messages
    val liveSteps = currentTab.liveSteps
    val liveSegments = currentTab.liveSegments
    val queuedPrompts = currentTab.queuedPrompts
    DisposableEffect(context) {
        val voiceCmdReceiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val cmd = intent?.getStringExtra(DynamicIslandPrefs.EXTRA_COMMAND)?.trim().orEmpty()
                if (cmd.isNotEmpty()) {
                    input = TextFieldValue(cmd)
                    pendingVoiceSend = true
                }
            }
        }
        val filter = IntentFilter(DynamicIslandPrefs.ACTION_VOICE_AGENT_COMMAND)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(voiceCmdReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            context.registerReceiver(voiceCmdReceiver, filter)
        }
        onDispose { runCatching { context.unregisterReceiver(voiceCmdReceiver) } }
    }
    var agentAccessMode by remember { mutableStateOf(uiPrefs.getString("agent_access_mode", "full") ?: "full") }
    var pendingActionPopup by remember { mutableStateOf<Triple<String, String, String?>?>(null) }

    BackHandler(
        enabled = showSettingsSheet || showSetupSheet || showObscuraSheet || showGitHubSignIn || showContextDialog || drawerState.isOpen,
    ) {
        when {
            showGitHubSignIn -> showGitHubSignIn = false
            showObscuraSheet -> showObscuraSheet = false
            showSetupSheet -> showSetupSheet = false
            showSettingsSheet -> showSettingsSheet = false
            showContextDialog -> showContextDialog = false
            drawerState.isOpen -> scope.launch { drawerState.close() }
        }
    }
    var pendingTokenRemoval by remember { mutableStateOf<Pair<String, String>?>(null) }
    var pendingAppUpdate by remember { mutableStateOf<AppReleaseInfo?>(null) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    var cachedUpdateApk by remember { mutableStateOf<File?>(null) }
    var updateDownloadPct by remember { mutableStateOf<Int?>(null) }
    var freeBuffInstalling by remember { mutableStateOf(false) }
    var freeBuffStatus by remember { mutableStateOf<String?>(null) }
    var isOnline by remember { mutableStateOf(true) }

    DisposableEffect(context) {
        val cm = context.getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        fun refreshOnline() {
            val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
            isOnline = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        }
        refreshOnline()
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { isOnline = true }
            override fun onLost(network: Network) { refreshOnline() }
        }
        runCatching {
            cm?.registerNetworkCallback(
                NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build(),
                cb,
            )
        }
        onDispose {
            runCatching { cm?.unregisterNetworkCallback(cb) }
        }
    }

    // Self-heal the local bridge whenever the device comes back online.
    LaunchedEffect(isOnline) {
        if (isOnline) {
            runCatching { bridge.ensureStarted() }
            bridge.warmOpenCodeAsync()
        }
    }

    LaunchedEffect(Unit) {
        val rel = TunTunAppUpdater.checkForUpdate(context)
        if (rel != null) {
            val cached = withContext(Dispatchers.IO) { TunTunAppUpdater.getCachedApk(context, rel) }
            pendingAppUpdate = rel
            cachedUpdateApk = cached
            val dismissedAt = uiPrefs.getLong("dismissed_update_at", 0L)
            if (rel.publishedAtMs > dismissedAt || cached != null) {
                showUpdateDialog = true
            }
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    val currentScope = rememberCoroutineScope()
    DisposableEffect(lifecycleOwner, pendingAppUpdate?.publishedAtMs) {
        val observer = LifecycleEventObserver { _, event ->
            val rel = pendingAppUpdate
            if (event == Lifecycle.Event.ON_RESUME && rel != null) {
                currentScope.launch {
                    val installedAt = withContext(Dispatchers.IO) {
                        TunTunAppUpdater.getInstalledUpdateTimeMs(context)
                    }
                    if (rel.publishedAtMs <= installedAt + 60_000L) {
                        pendingAppUpdate = null
                        cachedUpdateApk = null
                        showUpdateDialog = false
                    } else {
                        cachedUpdateApk = withContext(Dispatchers.IO) {
                            TunTunAppUpdater.getCachedApk(context, rel)
                        }
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        getOrCreateTab(AgentKind.OPENCODE, null)
        reasoningLevel = uiPrefs.getString("reasoning_level", "Auto") ?: "Auto"
        agentMode = uiPrefs.getString("agent_mode", "build") ?: "build"

        val dismissed = uiPrefs.getBoolean("setup_dismissed", false)
        val hasCore = moduleManager.isInstalled(ManagedModuleId.LINUX_ENV) && moduleManager.isInstalled(ManagedModuleId.OPENCODE)
        if (!dismissed && !hasCore) {
            settingsInitialCategory = "modules"
            showSettingsSheet = true
        }
    }

    LaunchedEffect(Unit) {
        if (moduleManager.isInstalled(ManagedModuleId.OPENCODE)) {
            val openCodeTab = getOrCreateTab(AgentKind.OPENCODE, null)
            BridgeCatalog.warmUpOpenCode(bridge)
            val m = BridgeCatalog.fetchOpenCodeModels(bridge)
            if (m.isNotEmpty()) {
                openCodeTab.availableModels = m
                openCodeTab.selectedModel?.let { current ->
                    val fresh = m.firstOrNull { it.providerId == current.providerId && it.modelId == current.modelId }
                    if (fresh != null) {
                        openCodeTab.selectedModel = fresh
                    }
                }
            }
            val integ = BridgeCatalog.fetchOpenCodeIntegrations(bridge)
            if (integ.isNotEmpty()) availableIntegrations = integ
        }
    }

    val listState = rememberLazyListState()
    val haptics = LocalHapticFeedback.current
    val clipboard = LocalClipboardManager.current

    fun importSelectedUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        scope.launch(Dispatchers.IO) {
            val uploadDir = File(bridge.workspaceDir, "uploads").apply { mkdirs() }
            uris.forEach { uri ->
                runCatching {
                    val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
                    var displayName = "file_${System.currentTimeMillis()}"
                    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                        if (c.moveToFirst()) {
                            val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            if (idx >= 0) displayName = c.getString(idx) ?: displayName
                        }
                    }
                    val safeName = displayName.replace(Regex("[^A-Za-z0-9._-]"), "_")
                    val dest = File(uploadDir, safeName)
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        dest.outputStream().use { output -> input.copyTo(output) }
                    }
                    withContext(Dispatchers.Main) {
                        if (attachedFiles.none { it.localPath == dest.absolutePath }) {
                            attachedFiles.add(AttachedUpload(name = displayName, localPath = dest.absolutePath, mimeType = mime))
                        }
                    }
                }
            }
        }
    }

    val filePickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris -> importSelectedUris(uris) }

    val galleryPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris -> importSelectedUris(uris) }

    val cameraPreviewLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicturePreview()
    ) { bitmap ->
        if (bitmap != null) {
            scope.launch(Dispatchers.IO) {
                val saved = saveCameraBitmapToUploadFile(bitmap, bridge)
                if (saved != null) {
                    withContext(Dispatchers.Main) {
                        attachedFiles.add(
                            AttachedUpload(
                                name = saved.name,
                                localPath = saved.absolutePath,
                                mimeType = "image/jpeg",
                            )
                        )
                        talkerLastLine = "Camera photo shared (${saved.name})"
                    }
                }
            }
        }
    }

    var onVoiceCallSpeechResult by remember { mutableStateOf<((String) -> Unit)?>(null) }
    var onVoiceCallSilenceRetry by remember { mutableStateOf<(() -> Unit)?>(null) }
    var onSwitchAgentForTalker by remember { mutableStateOf<((AgentKind, CustomAgentProfile?) -> Unit)?>(null) }
    var isVoiceListening by remember { mutableStateOf(false) }
    var voiceRms by remember { mutableFloatStateOf(0f) }
    var voiceBaseText by remember { mutableStateOf("") }

    val speechRecognizer = remember(context) {
        if (SpeechRecognizer.isRecognitionAvailable(context)) {
            SpeechRecognizer.createSpeechRecognizer(context.applicationContext)
        } else null
    }

    DisposableEffect(speechRecognizer) {
        speechRecognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {
                voiceRms = ((rmsdB + 2f) / 10f).coerceIn(0.05f, 1f)
            }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {
                isVoiceListening = false
                voiceRms = 0f
            }
            override fun onError(error: Int) {
                isVoiceListening = false
                voiceRms = 0f
                if (voiceCallActive &&
                    (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) &&
                    !talkerThinking &&
                    !talkerSpeaking
                ) {
                    onVoiceCallSilenceRetry?.invoke()
                }
            }
            override fun onResults(results: Bundle?) {
                val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()
                isVoiceListening = false
                voiceRms = 0f
                if (!spoken.isNullOrBlank()) {
                    if (voiceCallActive) {
                        onVoiceCallSpeechResult?.invoke(spoken)
                    } else {
                        val merged = if (voiceBaseText.isBlank()) spoken else "${voiceBaseText.trimEnd()} $spoken"
                        input = TextFieldValue(text = merged, selection = TextRange(merged.length))
                        if (voiceAutoSend) {
                            pendingVoiceSend = true
                        }
                    }
                }
            }
            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()
                if (!partial.isNullOrBlank()) {
                    if (voiceCallActive) {
                        talkerLastLine = partial
                    } else {
                        val merged = if (voiceBaseText.isBlank()) partial else "${voiceBaseText.trimEnd()} $partial"
                        input = TextFieldValue(text = merged, selection = TextRange(merged.length))
                    }
                }
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        onDispose {
            runCatching { speechRecognizer?.destroy() }
        }
    }

    fun startInlineListening() {
        val sr = speechRecognizer ?: return
        voiceBaseText = input.text
        val langTag = java.util.Locale.getDefault().toLanguageTag().ifBlank { "en-IN" }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, langTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, langTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L)
        }
        isVoiceListening = true
        voiceRms = 0.25f
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        runCatching { sr.startListening(intent) }.onFailure {
            isVoiceListening = false
            voiceRms = 0f
        }
    }

    val audioPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startInlineListening()
    }

    fun launchVoiceInput() {
        if (isVoiceListening) {
            runCatching { speechRecognizer?.stopListening() }
            isVoiceListening = false
            voiceRms = 0f
            return
        }
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            startInlineListening()
        } else {
            audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    var speakingMessageId by remember { mutableStateOf<String?>(null) }
    var ttsReady by remember { mutableStateOf(false) }
    var enInVoices by remember { mutableStateOf<List<String>>(emptyList()) }
    var hiInVoices by remember { mutableStateOf<List<String>>(emptyList()) }
    val tts = remember(context) {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                engine?.language = java.util.Locale("en", "IN")
                val all = runCatching { engine?.voices?.toList().orEmpty() }.getOrDefault(emptyList())
                enInVoices = all
                    .filter { it.locale.language == "en" && it.locale.country == "IN" && it.isNetworkConnectionRequired }
                    .ifEmpty { all.filter { it.locale.language == "en" && it.locale.country == "IN" && it.quality >= 400 } }
                    .ifEmpty { all.filter { it.locale.language == "en" && it.locale.country == "IN" } }
                    .sortedByDescending { it.quality }
                    .map { it.name }
                hiInVoices = all
                    .filter { it.locale.language == "hi" && it.locale.country == "IN" && it.isNetworkConnectionRequired }
                    .ifEmpty { all.filter { it.locale.language == "hi" && it.locale.country == "IN" && it.quality >= 400 } }
                    .ifEmpty { all.filter { it.locale.language == "hi" && it.locale.country == "IN" } }
                    .sortedByDescending { it.quality }
                    .map { it.name }
                engine?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) {
                        if (speakingMessageId == utteranceId) speakingMessageId = null
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        if (speakingMessageId == utteranceId) speakingMessageId = null
                    }
                })
                ttsReady = true
            }
        }
        engine
    }

    DisposableEffect(tts) {
        onDispose {
            runCatching { neuralPlayer?.stop(); neuralPlayer?.release() }
            neuralPlayer = null
            runCatching { tts.stop(); tts.shutdown() }
        }
    }

    fun toggleSpeak(messageId: String, rawText: String, previewVoiceName: String? = null) {
        if (previewVoiceName == null && speakingMessageId == messageId) {
            tts.stop()
            speakingMessageId = null
            return
        }
        if (!ttsReady) return
        val clean = rawText
            .replace(Regex("```[\\s\\S]*?```"), " code snippet ")
            .replace("`", "")
            .replace("**", "")
            .replace("#", "")
            .trim()
        if (clean.isBlank()) return
        speakingMessageId = messageId

        val targetName = previewVoiceName ?: selectedVoiceName
        val allVoices = runCatching { tts.voices?.toList().orEmpty() }.getOrDefault(emptyList())
        val exactVoice = targetName.takeIf { it.isNotBlank() }?.let { n -> allVoices.firstOrNull { it.name == n } }
        if (exactVoice != null) {
            runCatching {
                tts.language = exactVoice.locale
                tts.voice = exactVoice
            }
        } else {
            val hasHindi = Regex("[\\u0900-\\u097F]").containsMatchIn(clean)
            val fallbackLocale = if (hasHindi) java.util.Locale("hi", "IN") else java.util.Locale("en", "IN")
            runCatching { tts.language = fallbackLocale }
            val fallbackName = if (hasHindi) hiInVoices.firstOrNull() else enInVoices.firstOrNull()
            fallbackName?.let { fn -> allVoices.firstOrNull { it.name == fn } }?.let { fv ->
                runCatching { tts.voice = fv }
            }
        }
        tts.setSpeechRate(speechRate)
        tts.setPitch(1.0f)
        tts.speak(clean, TextToSpeech.QUEUE_FLUSH, null, messageId)
    }

    fun speakTalkerReply(rawText: String) {
        val clean = rawText
            .replace(Regex("```[\\s\\S]*?```"), " code snippet ")
            .replace("`", "")
            .replace("**", "")
            .replace("#", "")
            .trim()
        if (clean.isBlank()) return
        talkerLastLine = clean
        talkerSpeaking = true
        scope.launch {
            val neuralFile = withContext(Dispatchers.IO) {
                synthesizeNeuralSpeechFile(context, vault, clean)
            }
            if (neuralFile != null && voiceCallActive) {
                runCatching { tts.stop() }
                speakingMessageId = null
                runCatching { neuralPlayer?.stop(); neuralPlayer?.release() }
                neuralPlayer = playNeuralAudioFile(neuralFile) {
                    scope.launch(Dispatchers.Main) {
                        runCatching { neuralPlayer?.release() }
                        neuralPlayer = null
                        talkerSpeaking = false
                        if (voiceCallActive && !isVoiceListening && !talkerThinking) {
                            delay(260L)
                            if (voiceCallActive && !isVoiceListening && !talkerThinking) {
                                launchVoiceInput()
                            }
                        }
                    }
                }
            } else if (voiceCallActive) {
                // Fallback to Android neural TTS; LaunchedEffect below handles completion & mic re-arm.
                val uttId = "talker-${System.currentTimeMillis()}"
                toggleSpeak(uttId, clean)
            } else {
                talkerSpeaking = false
            }
        }
    }

    fun handleTalkerSpoken(spoken: String) {
        if (!voiceCallActive || spoken.isBlank()) return
        talkerHistory.add(TalkerTurn(isUser = true, text = spoken))
        while (talkerHistory.size > 16) talkerHistory.removeAt(0)
        talkerThinking = true
        talkerLastLine = "Thinking..."
        scope.launch {
            val attachedPaths = attachedFiles.map { it.localPath }
            val decision = withContext(Dispatchers.IO) {
                queryTalkerAssistant(
                    context = context,
                    bridge = bridge,
                    vault = vault,
                    activeAgent = activeAgent,
                    history = talkerHistory.toList(),
                    userSpeech = spoken,
                    attachedPaths = attachedPaths,
                )
            }
            talkerThinking = false
            if (!voiceCallActive) return@launch
            if (decision.spokenReply.isNotBlank()) {
                talkerHistory.add(TalkerTurn(isUser = false, text = decision.spokenReply))
                while (talkerHistory.size > 16) talkerHistory.removeAt(0)
                speakTalkerReply(decision.spokenReply)
            } else if (!isVoiceListening) {
                delay(300L)
                if (voiceCallActive) launchVoiceInput()
            }
            val task = decision.taskToSend
            if (!task.isNullOrBlank()) {
                val targetAgent = decision.switchAgent ?: activeAgent
                if (targetAgent != activeAgent || activeCustomAgent != null) {
                    onSwitchAgentForTalker?.invoke(targetAgent, null)
                }
                input = TextFieldValue(task, TextRange(task.length))
                pendingVoiceSend = true
            }
        }
    }

    onVoiceCallSpeechResult = { spoken -> handleTalkerSpoken(spoken) }
    onVoiceCallSilenceRetry = {
        scope.launch {
            delay(350L)
            if (voiceCallActive && !talkerThinking && !talkerSpeaking && !isVoiceListening) {
                startInlineListening()
            }
        }
    }

    fun toggleVoiceCall() {
        if (voiceCallActive) {
            voiceCallActive = false
            talkerThinking = false
            talkerSpeaking = false
            runCatching { speechRecognizer?.stopListening() }
            isVoiceListening = false
            voiceRms = 0f
            runCatching { neuralPlayer?.stop(); neuralPlayer?.release() }
            neuralPlayer = null
            runCatching { tts.stop() }
            speakingMessageId = null
        } else {
            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            voiceCallActive = true
            talkerLastLine = "Listening... bolke discuss karein"
            if (granted) {
                if (!isVoiceListening) startInlineListening()
            } else {
                audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    // Re-arm mic when fallback Android TTS finishes speaking during Live Talker Voice Call.
    LaunchedEffect(voiceCallActive, talkerSpeaking, speakingMessageId, talkerThinking, isVoiceListening) {
        if (voiceCallActive && talkerSpeaking && speakingMessageId == null && neuralPlayer == null) {
            talkerSpeaking = false
            if (!talkerThinking && !isVoiceListening) {
                delay(280L)
                if (voiceCallActive && !talkerThinking && !isVoiceListening) {
                    launchVoiceInput()
                }
            }
        }
    }

    fun loadModels(forAgent: AgentKind = activeAgent, forCustom: CustomAgentProfile? = activeCustomAgent) {
        val targetTab = getOrCreateTab(forAgent, forCustom)
        targetTab.modelsLoading = true
        scope.launch {
            when {
                forCustom != null -> {}
                forAgent == AgentKind.CODEX -> {
                    targetTab.availableModels = fetchCodexModels(context)
                }
                forAgent == AgentKind.ANTIGRAVITY -> {
                    targetTab.availableModels = fetchAgyModels(context)
                }
                forAgent == AgentKind.VENICE -> {
                    targetTab.availableModels = listOf(
                        ModelOption("venice", "venice-agent", "Venice Agent (No Login)", isFree = true, supportsReasoning = false),
                    )
                }
                else -> {
                    val m = BridgeCatalog.fetchOpenCodeModels(bridge)
                    if (m.isNotEmpty()) {
                        targetTab.availableModels = m
                        targetTab.selectedModel?.let { current ->
                            val fresh = m.firstOrNull { it.providerId == current.providerId && it.modelId == current.modelId }
                            if (fresh != null) {
                                targetTab.selectedModel = fresh
                            }
                        }
                    }
                    val integ = BridgeCatalog.fetchOpenCodeIntegrations(bridge)
                    if (integ.isNotEmpty()) availableIntegrations = integ
                }
            }
            targetTab.modelsLoading = false
        }
    }

    fun switchAgent(kind: AgentKind, custom: CustomAgentProfile?) {
        val currentKey = tabKeyFor(activeAgent, activeCustomAgent)
        val targetKey = tabKeyFor(kind, custom)
        if (currentKey == targetKey && activeAgent == kind) return

        // Non-destructive switch: each agent tab keeps its own isolated AgentTabState,
        // so background runs keep streaming/finishing strictly inside their own tab.
        val prevTab = getOrCreateTab(activeAgent, activeCustomAgent)
        val snapSessionId = prevTab.currentSessionId
        val snapAgent = activeAgent
        val snapMessages = prevTab.messages.toList()
        val snapRemoteId = prevTab.chatRemoteSessionId
        val snapCustomId = activeCustomAgent?.id
        if (snapMessages.isNotEmpty()) {
            scope.launch {
                runCatching {
                    resolvedHistoryRepo.saveSession(snapSessionId, snapAgent, snapMessages, snapRemoteId, customAgentId = snapCustomId)
                }
            }
        }

        activeCustomAgent = custom
        activeAgent = kind
        val nextTab = getOrCreateTab(kind, custom)
        if (custom == null && nextTab.availableModels.isEmpty() && !nextTab.modelsLoading) {
            runCatching { loadModels(kind, null) }
        }
    }
    onSwitchAgentForTalker = { kind, custom -> switchAgent(kind, custom) }

    LaunchedEffect(currentTab.isRunning, drawerState.isOpen, showSettingsSheet) {
        if (!currentTab.isRunning) {
            customAgents = customAgentManager.loadAgents()
        }
    }

    val imeBottomPx = WindowInsets.ime.getBottom(LocalDensity.current)
    LaunchedEffect(imeBottomPx) {
        // Keyboard opening shrinks the list viewport. Force the newest content above the IME,
        // even if a scroll was in progress, so the reply never sits under the keyboard.
        if (imeBottomPx > 0) {
            val total = listState.layoutInfo.totalItemsCount
            if (total > 0) listState.scrollToItem(total - 1, 100_000)
        }
    }

    // Pixel-based "near bottom" check. Index-based checks kept following the stream while the
    // user was already scrolling up inside the last item, which made the list jitter/vibrate.
    fun chatListNearBottom(thresholdPx: Int = 96): Boolean {
        val info = listState.layoutInfo
        val last = info.visibleItemsInfo.lastOrNull() ?: return true
        val distancePx = (last.offset + last.size) - info.viewportEndOffset
        return distancePx >= -thresholdPx
    }

    LaunchedEffect(messages.size) {
        if (messages.isEmpty() || listState.isScrollInProgress) return@LaunchedEffect
        val total = listState.layoutInfo.totalItemsCount
        val userJustSent = messages.lastOrNull()?.isUser == true
        if (total > 0 && (chatListNearBottom() || userJustSent)) {
            listState.animateScrollToItem(total - 1, 100_000)
        }
    }

    LaunchedEffect(currentTab, messages.size, currentTab.displayedStreamText.length / 8, liveSteps.size, liveSegments.size, liveSegments.lastOrNull(), currentTab.isRunning) {
        if (!currentTab.isRunning || listState.isScrollInProgress) return@LaunchedEffect
        val total = listState.layoutInfo.totalItemsCount
        // Follow the stream only while the user is still genuinely at the bottom.
        if (total > 0 && chatListNearBottom()) {
            listState.scrollToItem(total - 1, 100_000)
        }
    }

    LaunchedEffect(currentTab, currentTab.streamingText, currentTab.isRunning) {
        if (!currentTab.isRunning || currentTab.streamingText.isEmpty()) {
            currentTab.displayedStreamText = ""
            return@LaunchedEffect
        }
        if (currentTab.displayedStreamText.length > currentTab.streamingText.length || !currentTab.streamingText.startsWith(currentTab.displayedStreamText)) {
            currentTab.displayedStreamText = currentTab.streamingText
            return@LaunchedEffect
        }
        while (currentTab.displayedStreamText.length < currentTab.streamingText.length) {
            val remaining = currentTab.streamingText.length - currentTab.displayedStreamText.length
            val step = (remaining / 4).coerceIn(2, 14)
            currentTab.displayedStreamText = currentTab.streamingText.take(currentTab.displayedStreamText.length + step)
            delay(14L)
        }
    }

    fun runVeniceCommandAndContinue(cmd: String) {
        val vTab = getOrCreateTab(AgentKind.VENICE, null)
        val step = AgentStep(title = cmd.lines().firstOrNull()?.take(72) ?: cmd, detail = "Running in TunTun terminal...", state = TaskStepState.RUNNING)
        vTab.liveSteps.add(step)
        vTab.isRunning = true
        scope.launch {
            val resultText = withContext(Dispatchers.IO) {
                runVeniceTerminalCommand(context, bridge, vault, cmd)
            }
            val idx = vTab.liveSteps.indexOfFirst { it.id == step.id }
            val doneStep = step.copy(
                state = TaskStepState.COMPLETED,
                detail = "$ $cmd\n\n$resultText",
            )
            if (idx >= 0) vTab.liveSteps[idx] = doneStep else vTab.liveSteps.add(doneStep)
            resolvedHistoryRepo.saveSession(vTab.currentSessionId, AgentKind.VENICE, vTab.messages.toList())
            veniceController.sendPrompt("[Terminal Output]\n```text\n$resultText\n```", includeToolPreamble = false)
        }
    }

    LaunchedEffect(veniceController) {
        veniceController.onDeltaCallback = { delta ->
            val vTab = getOrCreateTab(AgentKind.VENICE, null)
            val incoming = delta.trim()
            val current = vTab.streamingText.trim()
            if (incoming.isNotBlank() && (current.isBlank() || incoming.startsWith(current) || incoming.length >= current.length)) {
                vTab.streamingText = incoming
            }
        }
        veniceController.onCompleteCallback = { finalText ->
            val vTab = getOrCreateTab(AgentKind.VENICE, null)
            val cleanFinal = finalText.trim()
            if (cleanFinal.isNotBlank()) {
                val trackedSteps = vTab.liveSteps.toList()
                vTab.liveSteps.clear()
                vTab.streamingText = ""
                vTab.displayedStreamText = ""
                val alreadyAdded = vTab.messages.lastOrNull()?.let { !it.isUser && it.text.trim() == cleanFinal } == true
                if (!alreadyAdded) {
                    vTab.messages.add(
                        ChatMessage(
                            isUser = false,
                            agent = AgentKind.VENICE,
                            text = cleanFinal,
                            steps = trackedSteps,
                        )
                    )
                }
                vTab.isRunning = false
                scope.launch {
                    resolvedHistoryRepo.saveSession(vTab.currentSessionId, AgentKind.VENICE, vTab.messages.toList())
                }
                val cmd = extractShellCommandFromReply(cleanFinal)
                if (cmd != null) {
                    if (veniceAlwaysOn) {
                        runVeniceCommandAndContinue(cmd)
                    } else {
                        venicePendingCmd = cmd
                    }
                } else if (vTab.queuedPrompts.isNotEmpty()) {
                    val next = vTab.queuedPrompts.removeAt(0)
                    dispatchPrompt(next.first, next.second, next.third, bypassLimitedCheck = true, alreadyAddedToChat = false, targetTab = vTab, targetAgent = AgentKind.VENICE, targetCustomAgent = null)
                }
            } else {
                vTab.isRunning = false
                if (vTab.queuedPrompts.isNotEmpty()) {
                    val next = vTab.queuedPrompts.removeAt(0)
                    dispatchPrompt(next.first, next.second, next.third, bypassLimitedCheck = true, alreadyAddedToChat = false, targetTab = vTab, targetAgent = AgentKind.VENICE, targetCustomAgent = null)
                }
            }
        }
        veniceController.onErrorCallback = { errMsg ->
            val vTab = getOrCreateTab(AgentKind.VENICE, null)
            vTab.isRunning = false
            vTab.streamingText = ""
            vTab.displayedStreamText = ""
            vTab.runError = errMsg
            if (vTab.queuedPrompts.isNotEmpty()) {
                val next = vTab.queuedPrompts.removeAt(0)
                dispatchPrompt(next.first, next.second, next.third, bypassLimitedCheck = true, alreadyAddedToChat = false, targetTab = vTab, targetAgent = AgentKind.VENICE, targetCustomAgent = null)
            }
        }
    }

    LaunchedEffect(activeAgent, activeCustomAgent) {
        if (activeAgent == AgentKind.VENICE && activeCustomAgent == null) {
            veniceMounted = true
        }
    }

    fun startNewChat(targetTab: AgentTabState = currentTab) {
        targetTab.activeRunJob?.cancel()
        targetTab.activeRunJob = null
        targetTab.activeRemoteSessionId = null
        targetTab.chatRemoteSessionId = null
        targetTab.isRunning = false
        targetTab.streamingText = ""
        targetTab.displayedStreamText = ""
        targetTab.editingIndex = null
        targetTab.messages.clear()
        targetTab.liveSteps.clear()
        targetTab.liveSegments.clear()
        targetTab.queuedPrompts.clear()
        targetTab.pendingQuestion = null
        targetTab.questionSending = false
        targetTab.questionError = null
        targetTab.pendingPermission = null
        targetTab.permissionSending = false
        targetTab.runError = null
        targetTab.retryPrompt = null
        targetTab.imageGenProgress = null
        targetTab.currentSessionId = resolvedHistoryRepo.newSessionId()
        if (activeAgent == AgentKind.VENICE && activeCustomAgent == null) {
            venicePendingCmd = null
            veniceController.resetSession()
        }
    }

    fun openSavedSession(session: ChatSessionSummary) {
        scope.launch {
            val loaded = resolvedHistoryRepo.loadMessages(session.id)
            val targetCustom = if (session.customAgentId != null) {
                customAgents.firstOrNull { it.id == session.customAgentId }
            } else {
                null
            }
            val targetTab = getOrCreateTab(session.agent, targetCustom)
            targetTab.activeRunJob?.cancel()
            targetTab.activeRunJob = null
            targetTab.isRunning = false
            targetTab.messages.clear()
            targetTab.messages.addAll(loaded)
            targetTab.liveSteps.clear()
            targetTab.liveSegments.clear()
            targetTab.streamingText = ""
            targetTab.displayedStreamText = ""
            targetTab.pendingQuestion = null
            targetTab.questionSending = false
            targetTab.questionError = null
            targetTab.pendingPermission = null
            targetTab.permissionSending = false
            targetTab.runError = null
            targetTab.retryPrompt = null
            targetTab.imageGenProgress = null
            targetTab.currentSessionId = session.id
            targetTab.chatRemoteSessionId = session.remoteSessionId
            targetTab.activeRemoteSessionId = null
            activeAgent = session.agent
            activeCustomAgent = targetCustom
            if (targetCustom == null && targetTab.availableModels.isEmpty() && !targetTab.modelsLoading) {
                loadModels(session.agent, null)
            }
        }
    }

    fun stopCurrentGeneration(targetTab: AgentTabState = currentTab, targetAgent: AgentKind = activeAgent, targetCustomId: String? = activeCustomAgent?.id) {
        targetTab.queuedPrompts.clear()
        targetTab.activeRunJob?.cancel()
        targetTab.activeRunJob = null
        if (targetAgent == AgentKind.VENICE) {
            veniceController.stopGeneration()
        } else {
            orchestrator.abortSession(targetTab.activeRemoteSessionId)
        }
        targetTab.activeRemoteSessionId = null
        if (targetTab.streamingText.isNotBlank() || targetTab.liveSegments.isNotEmpty()) {
            targetTab.messages.add(
                ChatMessage(
                    isUser = false,
                    agent = targetAgent,
                    text = targetTab.streamingText,
                    steps = targetTab.liveSteps.toList(),
                    segments = targetTab.liveSegments.toList(),
                )
            )
            val sid = targetTab.currentSessionId
            val snapshot = targetTab.messages.toList()
            scope.launch { resolvedHistoryRepo.saveSession(sid, targetAgent, snapshot, customAgentId = targetCustomId) }
        }
        targetTab.streamingText = ""
        targetTab.displayedStreamText = ""
        targetTab.liveSteps.clear()
        targetTab.liveSegments.clear()
        targetTab.pendingQuestion = null
        targetTab.questionSending = false
        targetTab.questionError = null
        targetTab.pendingPermission = null
        targetTab.permissionSending = false
        targetTab.isRunning = false
    }

    fun dispatchPrompt(
        promptToAgent: String,
        displayPrompt: String = promptToAgent,
        userImagePath: String? = null,
        bypassLimitedCheck: Boolean = false,
        alreadyAddedToChat: Boolean = false,
        commandName: String? = null,
        commandText: String = "",
        targetTab: AgentTabState = currentTab,
        targetAgent: AgentKind = activeAgent,
        targetCustomAgent: CustomAgentProfile? = activeCustomAgent,
    ) {
        if (promptToAgent.isEmpty()) return
        if (!bypassLimitedCheck && agentAccessMode == "limited") {
            val lower = promptToAgent.lowercase()
            val needsConfirm = listOf("/sdcard", "/data", "rm ", "delete ", "install ", "git push", "bash ", "shell ").any { lower.contains(it) }
            if (needsConfirm) {
                pendingActionPopup = Triple(promptToAgent, displayPrompt, userImagePath)
                return
            }
        }
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        val runTab = targetTab
        val runAgent = targetAgent
        val runCustomAgent = targetCustomAgent
        val runModel = runTab.selectedModel
        runTab.runError = null
        runTab.retryPrompt = null
        if (runTab.isRunning && !alreadyAddedToChat) {
            // Freeze the in-flight answer before the new user bubble so the order stays
            // reply -> user -> next reply (never user -> old reply continuing underneath).
            if (runTab.streamingText.isNotBlank() || runTab.liveSegments.isNotEmpty() || runTab.liveSteps.isNotEmpty()) {
                val frozenSegments = if (runTab.liveSegments.isNotEmpty()) {
                    runTab.liveSegments.toList()
                } else {
                    buildList {
                        if (runTab.liveSteps.isNotEmpty()) add(ChatSegment.Steps(runTab.liveSteps.toList()))
                        if (runTab.streamingText.isNotBlank()) add(ChatSegment.Text(runTab.streamingText.trim()))
                    }
                }
                runTab.messages.add(
                    ChatMessage(
                        isUser = false,
                        agent = runAgent,
                        text = runTab.streamingText.trim(),
                        steps = runTab.liveSteps.toList(),
                        segments = frozenSegments,
                    )
                )
                runTab.streamingText = ""
                runTab.displayedStreamText = ""
                runTab.liveSteps.clear()
                runTab.liveSegments.clear()
            }
            // AntiGem-style steering: a message typed mid-run goes straight into the live OpenCode
            // session (delivered before the next model call) instead of waiting in a local queue.
            val steerSession = runTab.activeRemoteSessionId ?: runTab.chatRemoteSessionId
            if (runAgent == AgentKind.OPENCODE && runCustomAgent == null && !steerSession.isNullOrBlank()) {
                val steeredMsg = ChatMessage(isUser = true, agent = runAgent, text = displayPrompt, imagePath = userImagePath)
                runTab.messages.add(steeredMsg)
                scope.launch {
                    val sent = orchestrator.steer(steerSession, promptToAgent)
                    if (sent.isFailure) {
                        runTab.messages.removeAll { it.id == steeredMsg.id }
                        // Keep the message instead of losing it when the live run cannot take it.
                        runTab.queuedPrompts.add(Triple(promptToAgent, displayPrompt, userImagePath))
                    }
                }
                return
            }
            runTab.queuedPrompts.add(Triple(promptToAgent, displayPrompt, userImagePath))
            return
        }
        val editIdx = runTab.editingIndex
        if (editIdx != null && editIdx in runTab.messages.indices) {
            while (runTab.messages.size > editIdx) {
                runTab.messages.removeAt(runTab.messages.lastIndex)
            }
            runTab.editingIndex = null
        }
        if (!alreadyAddedToChat) {
            runTab.messages.add(ChatMessage(isUser = true, agent = runAgent, text = displayPrompt, imagePath = userImagePath))
        }
        runTab.liveSteps.clear()
        runTab.liveSegments.clear()
        runTab.streamingText = ""
        runTab.displayedStreamText = ""
        runTab.activeRemoteSessionId = null
        runTab.isRunning = true
        val sessionIdForRun = runTab.currentSessionId
        runTab.activeRunJob = scope.launch {
            TunTunAgentService.start(context, "${runModel?.displayName ?: runAgent.displayName} · ${agentMode.replaceFirstChar { it.uppercase() }}")
            try {
                resolvedHistoryRepo.saveSession(sessionIdForRun, runAgent, runTab.messages.toList(), customAgentId = runCustomAgent?.id)
                val recalled = resolvedHistoryRepo.findRelevantSnippets(promptToAgent, excludeSessionId = sessionIdForRun)
                val effectivePrompt = if (recalled.isNotEmpty()) {
                    "[Background memory from past chats:\n${recalled.joinToString("\n")}\n]\n\n$promptToAgent"
                } else {
                    promptToAgent
                }
                if (runAgent == AgentKind.VENICE && runCustomAgent == null) {
                    veniceMounted = true
                    veniceController.sendPrompt(effectivePrompt)
                    return@launch
                }
                val activeFlow = if (runCustomAgent != null) {
                    customAgentManager.runPrompt(runCustomAgent, effectivePrompt, runModel, agentMode) { vault.getToken(it) }
                } else {
                    orchestrator.dispatch(runAgent, effectivePrompt, manifest, runModel, reasoningLevel, agentMode, runTab.chatRemoteSessionId, commandName = commandName, commandText = commandText) { vault.getToken(it) }
                }
                try {
                activeFlow.collect { event ->
                    when (event) {
                        is OrchestratorEvent.SessionStarted -> {
                            runTab.activeRemoteSessionId = event.sessionId
                            runTab.chatRemoteSessionId = event.sessionId
                        }
                        is OrchestratorEvent.StepUpdate -> {
                            val idx = runTab.liveSteps.indexOfFirst { it.id == event.step.id }
                            // Keep each step in the same phase it first appeared in: tools that ran
                            // before any text stay above the reply, later ones appear below it.
                            val phase = if (idx >= 0) {
                                runTab.liveSteps[idx].phase
                            } else if (runTab.streamingText.isNotBlank()) {
                                1
                            } else {
                                0
                            }
                            val step = event.step.copy(phase = phase)
                            if (idx >= 0) runTab.liveSteps[idx] = step else runTab.liveSteps.add(step)
                        }
                        is OrchestratorEvent.ContentDelta -> {
                            // A run can produce several assistant blocks. The orchestrator normally sends the
                            // full accumulated text, but if it sends a fresh block, keep the earlier text too —
                            // otherwise the previous answer vanishes as soon as a new message arrives.
                            val incoming = event.text.trim()
                            val current = runTab.streamingText.trim()
                            if (incoming.isNotBlank()) {
                                runTab.streamingText = when {
                                    current.isBlank() -> incoming
                                    incoming.startsWith(current) -> incoming
                                    current.startsWith(incoming) -> current
                                    incoming.endsWith(current) -> incoming
                                    current.endsWith(incoming) -> current
                                    else -> "$current\n\n$incoming"
                                }
                            }
                        }
                        is OrchestratorEvent.TimelineUpdate -> {
                            runTab.liveSegments.clear()
                            runTab.liveSegments.addAll(event.segments)
                        }
                        is OrchestratorEvent.ImageProgress -> {
                            runTab.imageGenProgress = event.percent to event.status
                        }
                        is OrchestratorEvent.NeedsToken -> {
                            pendingTokenRequest = TokenRequestPayload(
                                requestId = "${event.provider}-${System.currentTimeMillis()}",
                                provider = event.provider,
                                accountLabel = "default",
                                reason = event.reason,
                                scopes = listOf("api"),
                            )
                        }
                        is OrchestratorEvent.QuestionAsked -> {
                            runTab.pendingQuestion = event.question
                            runTab.questionSending = false
                            runTab.questionError = null
                        }
                        is OrchestratorEvent.QuestionClosed -> {
                            if (event.formId.isBlank() || runTab.pendingQuestion?.formId == event.formId) {
                                runTab.pendingQuestion = null
                            }
                            runTab.questionSending = false
                        }
                        is OrchestratorEvent.PermissionAsked -> {
                            runTab.pendingPermission = event.permission
                            runTab.permissionSending = false
                        }
                        is OrchestratorEvent.PermissionClosed -> {
                            if (event.permissionId.isBlank() || runTab.pendingPermission?.permissionId == event.permissionId) {
                                runTab.pendingPermission = null
                            }
                            runTab.permissionSending = false
                        }
                        is OrchestratorEvent.Completed -> {
                            runTab.pendingQuestion = null
                            runTab.questionSending = false
                            runTab.pendingPermission = null
                            runTab.permissionSending = false
                            // Carry the phase each step had on screen into the stored message, so
                            // before/after-text cards keep their order after the live feed disappears.
                            val trackedSteps = runTab.liveSteps.toList()
                            val trackedSegments = runTab.liveSegments.toList()
                            runTab.liveSteps.clear()
                            runTab.liveSegments.clear()
                            val streamed = runTab.streamingText.trim()
                            runTab.streamingText = ""
                            runTab.displayedStreamText = ""
                            runTab.imageGenProgress = null
                            runTab.activeRemoteSessionId = null
                            // Never drop text that was already on screen if the final message arrives empty.
                            val baseMessage = if (event.finalMessage.text.isBlank() && streamed.isNotBlank()) {
                                event.finalMessage.copy(text = streamed)
                            } else {
                                event.finalMessage
                            }
                            val finalMessage = baseMessage.copy(
                                steps = if (baseMessage.steps.isEmpty() && trackedSteps.isNotEmpty()) trackedSteps else baseMessage.steps,
                                segments = if (baseMessage.segments.isEmpty() && trackedSegments.isNotEmpty()) trackedSegments else baseMessage.segments,
                            )
                            runTab.messages.add(finalMessage)
                            resolvedHistoryRepo.saveSession(sessionIdForRun, runAgent, runTab.messages.toList(), customAgentId = runCustomAgent?.id)
                            runTab.isRunning = false
                        }
                    }
                }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    // Keep whatever the model already streamed instead of dropping it on a broken stream.
                    val partial = runTab.streamingText.trim()
                    if (partial.isNotBlank() || runTab.liveSegments.isNotEmpty()) {
                        runTab.messages.add(
                            ChatMessage(
                                isUser = false,
                                agent = runAgent,
                                text = partial,
                                steps = runTab.liveSteps.toList(),
                                segments = runTab.liveSegments.toList(),
                            )
                        )
                        resolvedHistoryRepo.saveSession(sessionIdForRun, runAgent, runTab.messages.toList(), customAgentId = runCustomAgent?.id)
                    }
                    runTab.streamingText = ""
                    runTab.displayedStreamText = ""
                    runTab.retryPrompt = promptToAgent
                    runTab.runError = t.message?.takeIf { it.isNotBlank() }
                        ?: "The connection dropped before the reply finished. Tap Retry to send it again."
                }
            } finally {
                TunTunAgentService.start(context, "OpenCode Workspace active")
                if (runAgent != AgentKind.VENICE) {
                    runTab.liveSteps.clear()
                    runTab.liveSegments.clear()
                    runTab.isRunning = false
                }
                runTab.imageGenProgress = null
                runTab.activeRemoteSessionId = null
                if (runTab.queuedPrompts.isNotEmpty()) {
                    val next = runTab.queuedPrompts.removeAt(0)
                    dispatchPrompt(
                        next.first,
                        next.second,
                        next.third,
                        bypassLimitedCheck = true,
                        alreadyAddedToChat = false,
                        targetTab = runTab,
                        targetAgent = runAgent,
                        targetCustomAgent = runCustomAgent,
                    )
                }
            }
        }
    }

    fun showToast(message: String) {
        android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT).show()
    }

    fun exportChatMarkdown() {
        if (messages.isEmpty()) {
            showToast("Nothing to export yet")
            return
        }
        val markdown = buildString {
            append("# TunTun chat export\n\n")
            messages.forEach { m ->
                append("## ").append(if (m.isUser) "You" else m.agent.displayName).append("\n\n")
                append(m.text.trim()).append("\n\n")
            }
        }
        val share = Intent(Intent.ACTION_SEND).apply {
            type = "text/markdown"
            putExtra(Intent.EXTRA_SUBJECT, "TunTun chat export")
            putExtra(Intent.EXTRA_TEXT, markdown)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching {
            context.startActivity(Intent.createChooser(share, "Export chat").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure { showToast("No app available to share text") }
    }

    fun openSettings(category: String? = null) {
        settingsInitialCategory = category
        showSettingsSheet = true
    }

    /**
     * Runs one item of OpenCode's Ctrl+P command palette (mirrored in the Menu sheet and the
     * "/" suggestions) using this app's own screens.
     */
    fun handlePaletteAction(actionId: String) {
        showControlMenu = false
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        when (actionId) {
            "session.list", "open.menu" -> {
                focusManager.clearFocus()
                keyboardController?.hide()
                scope.launch { drawerState.open() }
            }
            "session.new", "session.clear" -> startNewChat()
            "model.list" -> {
                showModelSheet = true
                if (activeCustomAgent == null) loadModels(activeAgent)
            }
            "agent.list" -> {
                val selectable = AgentKind.entries.filter { it != AgentKind.CUSTOM }
                val current = selectable.indexOf(activeAgent).coerceAtLeast(0)
                if (selectable.isNotEmpty()) {
                    val next = selectable[(current + 1) % selectable.size]
                    switchAgent(next, null)
                }
            }
            "usage.show" -> {
                val sid = currentTab.chatRemoteSessionId
                if (sid.isNullOrBlank()) {
                    showToast("Send a message first to start a session")
                } else {
                    scope.launch {
                        val usage = runCatching { orchestrator.sessionUsage(sid) }.getOrNull()
                        if (usage == null) {
                            showToast("Usage is not available yet")
                        } else {
                            showToast("Context ${usage.first} / ${usage.second} tokens")
                        }
                    }
                }
            }
            "mcp.list" -> openSettings("mcp")
            "variant.cycle" -> {
                val options = when {
                    currentTab.selectedModel?.variants?.isNotEmpty() == true -> listOf("Auto") + currentTab.selectedModel!!.variants
                    currentTab.selectedModel?.supportsReasoning == true -> listOf("Auto", "Low", "Medium", "High")
                    else -> emptyList()
                }
                if (options.isEmpty()) {
                    showToast("This model has no variants")
                } else {
                    val idx = options.indexOf(reasoningLevel).coerceAtLeast(0)
                    reasoningLevel = options[(idx + 1) % options.size]
                    uiPrefs.edit().putString("reasoning_level", reasoningLevel).apply()
                    showToast("Variant: $reasoningLevel")
                }
            }
            "variant.list" -> {
                showModelSheet = true
                if (activeCustomAgent == null) loadModels(activeAgent)
            }
            "provider.connect" -> openSettings("accounts")
            "opencode.settings" -> openSettings()
            "opencode.status" -> showToast(
                if (isOnline) "OpenCode bridge: online" else "OpenCode bridge: offline"
            )
            "opencode.update" -> scope.launch {
                val rel = TunTunAppUpdater.checkForUpdate(context)
                if (rel != null) {
                    val cached = withContext(Dispatchers.IO) { TunTunAppUpdater.getCachedApk(context, rel) }
                    pendingAppUpdate = rel
                    cachedUpdateApk = cached
                    showUpdateDialog = true
                } else {
                    showToast("TunTun is up to date")
                }
            }
            "server.pair" -> openSettings("sync")
            "service.restart", "location.reload" -> {
                bridge.restartOpenCodeAsync()
                showToast("Restarting OpenCode bridge...")
            }
            "opencode.debug" -> openSettings("permissions")
            "theme.switch" -> openSettings()
            "help.show", "docs.open" -> {
                runCatching {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse("https://opencode.ai/docs"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
            }
            "app.exit" -> (context as? android.app.Activity)?.finish()
            else -> showToast("Coming soon")
        }
    }

    fun sendCurrentMessage() {
        val rawText = input.text.trim()
        if (rawText.isEmpty() && attachedFiles.isEmpty()) return
        if (attachedFiles.isEmpty()) {
            // Typing a client command like "/models" opens the matching screen, like OpenCode.
            val parsed = parseSlashInput(rawText)
            val client = parsed?.let { clientSlashActionFor(it.first) }
            if (client != null) {
                input = TextFieldValue("")
                handlePaletteAction(client.actionId)
                return
            }
        }
        var engineCommand: Pair<String, String>? = null
        if (attachedFiles.isEmpty() && !currentTab.isRunning && activeAgent == AgentKind.OPENCODE && activeCustomAgent == null) {
            // Known engine commands such as "/init" run through OpenCode's command endpoint.
            val parsed = parseSlashInput(rawText)
            if (parsed != null && clientSlashActionFor(parsed.first) == null) {
                val known = controlCommands.any { it.name.equals(parsed.first, ignoreCase = true) } ||
                    FallbackOpenCodeCommands.any { it.name.equals(parsed.first, ignoreCase = true) }
                if (known) engineCommand = parsed
            }
        }
        val files = attachedFiles.toList()
        attachedFiles.clear()
        input = TextFieldValue("")
        val fullPrompt = if (files.isEmpty()) {
            rawText
        } else {
            val header = files.joinToString("\n") { "[Attached ${it.mimeType}: ${it.localPath}]" }
            if (rawText.isEmpty()) "Analyze the attached files:\n$header" else "$header\n\n$rawText"
        }
        val firstImage = files.firstOrNull { isImageUpload(it) }?.localPath
        val nonImageFiles = files.filterNot { isImageUpload(it) }
        val displayPrompt = when {
            files.isEmpty() -> rawText
            firstImage != null && nonImageFiles.isEmpty() -> rawText
            else -> {
                val shortNames = nonImageFiles.ifEmpty { files }.joinToString(", ") { truncateFileName(it.name) }
                if (rawText.isEmpty()) "Attached: $shortNames" else "Attached: $shortNames\n$rawText"
            }
        }
        dispatchPrompt(
            fullPrompt,
            displayPrompt,
            firstImage,
            commandName = engineCommand?.first,
            commandText = engineCommand?.second ?: "",
        )
    }

    LaunchedEffect(pendingVoiceSend) {
        if (pendingVoiceSend) {
            pendingVoiceSend = false
            sendCurrentMessage()
        }
    }

    // The command palette comes from the engine, so refresh it whenever the menu opens.
    LaunchedEffect(showControlMenu) {
        if (!showControlMenu) return@LaunchedEffect
        if (activeCustomAgent != null || activeAgent != AgentKind.OPENCODE) {
            controlCommands = emptyList()
            return@LaunchedEffect
        }
        controlCommandsLoading = true
        controlCommands = runCatching { orchestrator.listCommands() }.getOrDefault(emptyList())
        controlCommandsLoading = false
    }

    // "/" at the start of the composer opens the command list, matching OpenCode.
    val slashQuery: String? = input.text.let { text ->
        if (text.startsWith("/") && !text.contains('\n') && text.drop(1).none { it.isWhitespace() }) {
            text.drop(1)
        } else {
            null
        }
    }
    LaunchedEffect(slashQuery) {
        if (slashQuery == null) return@LaunchedEffect
        if (controlCommands.isNotEmpty() || controlCommandsLoading) return@LaunchedEffect
        if (activeCustomAgent != null || activeAgent != AgentKind.OPENCODE) return@LaunchedEffect
        controlCommandsLoading = true
        controlCommands = runCatching { orchestrator.listCommands() }.getOrDefault(emptyList())
        controlCommandsLoading = false
    }
    val slashSuggestions = remember(slashQuery, controlCommands) {
        slashQuery?.let { query ->
            buildSlashSuggestions(controlCommands).filter { it.matches(query) }.take(9)
        } ?: emptyList()
    }

    // Refresh the context meter when a run finishes (or when the remote session changes).
    LaunchedEffect(currentTab, currentTab.chatRemoteSessionId, currentTab.isRunning) {
        val sid = currentTab.chatRemoteSessionId
        if (sid.isNullOrBlank()) {
            currentTab.contextUsage = null
        } else if (!currentTab.isRunning) {
            currentTab.contextUsage = runCatching { orchestrator.sessionUsage(sid) }.getOrNull()
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = MaterialTheme.colorScheme.surface,
                modifier = Modifier.widthIn(max = 300.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Surface(
                            shape = TunTunTokens.Radii.Pill,
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                            modifier = Modifier.size(40.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = "T",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "TunTun",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "AI workspace",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(modifier = Modifier.height(2.dp))

                    NavigationDrawerItem(
                        label = { Text("New Chat") },
                        icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                        selected = false,
                        onClick = {
                            startNewChat()
                            scope.launch { drawerState.close() }
                        },
                        colors = NavigationDrawerItemDefaults.colors(unselectedContainerColor = Color.Transparent),
                    )

                    NavigationDrawerItem(
                        label = { Text("Commands") },
                        icon = { Icon(Icons.Rounded.Terminal, contentDescription = null) },
                        selected = false,
                        onClick = {
                            focusManager.clearFocus()
                            keyboardController?.hide()
                            scope.launch { drawerState.close() }
                            showControlMenu = true
                            if (activeCustomAgent == null) loadModels(activeAgent)
                        },
                        colors = NavigationDrawerItemDefaults.colors(unselectedContainerColor = Color.Transparent),
                    )

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "AGENTS",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                        AgentKind.entries.filter { it != AgentKind.CUSTOM }.forEach { kind ->
                            NavigationDrawerItem(
                                label = { Text(kind.displayName) },
                                icon = { Icon(Icons.Rounded.Hub, contentDescription = null) },
                                selected = activeCustomAgent == null && kind == activeAgent,
                                onClick = {
                                    switchAgent(kind, null)
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    scope.launch { drawerState.close() }
                                },
                            )
                        }
                        customAgents.forEach { custom ->
                            NavigationDrawerItem(
                                label = { Text(custom.displayName) },
                                icon = { Icon(Icons.Rounded.Hub, contentDescription = null) },
                                selected = activeCustomAgent?.id == custom.id,
                                onClick = {
                                    switchAgent(AgentKind.CUSTOM, custom)
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    scope.launch { drawerState.close() }
                                },
                            )
                        }

                        val filteredSessions = savedSessions.filter { s ->
                            val ca = activeCustomAgent
                            if (ca != null) {
                                s.agent == AgentKind.CUSTOM && s.customAgentId == ca.id
                            } else {
                                s.agent == activeAgent && s.customAgentId == null
                            }
                        }
                        if (filteredSessions.isNotEmpty()) {
                            Text(
                                text = "HISTORY",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                            filteredSessions.forEach { session ->
                                NavigationDrawerItem(
                                    label = {
                                        Text(
                                            text = session.title,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                    icon = {
                                        Icon(
                                            if (session.pinned) Icons.Rounded.PushPin else Icons.Rounded.ChatBubbleOutline,
                                            contentDescription = null,
                                        )
                                    },
                                    selected = session.id == currentTab.currentSessionId && messages.isNotEmpty(),
                                    onClick = {
                                        openSavedSession(session)
                                        scope.launch { drawerState.close() }
                                    },
                                    badge = {
                                        Box {
                                            IconButton(
                                                onClick = { sessionMenuId = session.id },
                                                modifier = Modifier.size(28.dp),
                                            ) {
                                                Icon(
                                                    Icons.Rounded.MoreVert,
                                                    contentDescription = "Chat options",
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            }
                                            DropdownMenu(
                                                expanded = sessionMenuId == session.id,
                                                onDismissRequest = { sessionMenuId = null },
                                            ) {
                                                DropdownMenuItem(
                                                    text = { Text(if (session.pinned) "Unpin" else "Pin to top") },
                                                    leadingIcon = {
                                                        Icon(
                                                            Icons.Rounded.PushPin,
                                                            contentDescription = null,
                                                            modifier = Modifier.size(18.dp),
                                                        )
                                                    },
                                                    onClick = {
                                                        sessionMenuId = null
                                                        scope.launch { resolvedHistoryRepo.setPinned(session.id, !session.pinned) }
                                                    },
                                                )
                                                DropdownMenuItem(
                                                    text = { Text("Rename") },
                                                    leadingIcon = {
                                                        Icon(
                                                            Icons.Rounded.Edit,
                                                            contentDescription = null,
                                                            modifier = Modifier.size(18.dp),
                                                        )
                                                    },
                                                    onClick = {
                                                        sessionMenuId = null
                                                        renameTarget = session
                                                        renameDraft = session.title
                                                    },
                                                )
                                                DropdownMenuItem(
                                                    text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                                                    leadingIcon = {
                                                        Icon(
                                                            Icons.Rounded.Close,
                                                            contentDescription = null,
                                                            tint = MaterialTheme.colorScheme.error,
                                                            modifier = Modifier.size(18.dp),
                                                        )
                                                    },
                                                    onClick = {
                                                        sessionMenuId = null
                                                        scope.launch { resolvedHistoryRepo.deleteSession(session.id) }
                                                    },
                                                )
                                            }
                                        }
                                    },
                                    colors = NavigationDrawerItemDefaults.colors(unselectedContainerColor = Color.Transparent),
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    NavigationDrawerItem(
                        label = { Text("Backup chats") },
                        icon = { Icon(Icons.Rounded.InsertDriveFile, contentDescription = null) },
                        selected = false,
                        onClick = {
                            scope.launch {
                                drawerState.close()
                                val outFile = withContext(Dispatchers.IO) {
                                    runCatching {
                                        val dir = File(bridge.homeDir, "workspace/backups").apply { mkdirs() }
                                        val file = File(dir, "tuntun_backup_${System.currentTimeMillis()}.json")
                                        val rootArr = org.json.JSONArray()
                                        savedSessions.forEach { s ->
                                            val msgs = resolvedHistoryRepo.loadMessages(s.id)
                                            val msgArr = org.json.JSONArray()
                                            msgs.forEach { m ->
                                                msgArr.put(
                                                    org.json.JSONObject()
                                                        .put("id", m.id)
                                                        .put("isUser", m.isUser)
                                                        .put("text", m.text)
                                                )
                                            }
                                            rootArr.put(
                                                org.json.JSONObject()
                                                    .put("id", s.id)
                                                    .put("title", s.title)
                                                    .put("agent", s.agent.id)
                                                    .put("pinned", s.pinned)
                                                    .put("messages", msgArr)
                                            )
                                        }
                                        file.writeText(rootArr.toString(2))
                                        file
                                    }.getOrNull()
                                }
                                if (outFile != null) {
                                    showToast("Backed up ${savedSessions.size} chats -> ${outFile.name}")
                                } else {
                                    showToast("Chat backup failed")
                                }
                            }
                        },
                        colors = NavigationDrawerItemDefaults.colors(unselectedContainerColor = Color.Transparent),
                    )

                    NavigationDrawerItem(
                        label = { Text("Settings") },
                        icon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                        selected = false,
                        onClick = {
                            scope.launch { drawerState.close() }
                            showSettingsSheet = true
                        },
                        colors = NavigationDrawerItemDefaults.colors(unselectedContainerColor = Color.Transparent),
                    )
                }
            }
        },
    ) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                Column {
                    TunTunTopBar(
                        activeAgent = activeAgent,
                        activeCustomAgent = activeCustomAgent,
                        selectedModel = currentTab.selectedModel,
                        reasoningLevel = reasoningLevel,
                        agentMode = agentMode,
                        isOnline = isOnline,
                        contextUsage = currentTab.contextUsage,
                        onContextClick = { showContextDialog = true },
                        onToggleAgentMode = {
                            agentMode = if (agentMode == "build") "plan" else "build"
                            uiPrefs.edit().putString("agent_mode", agentMode).apply()
                        },
                        onOpenMenu = {
                            focusManager.clearFocus()
                            keyboardController?.hide()
                            scope.launch { drawerState.open() }
                        },
                        onOpenModels = {
                            showModelSheet = true
                            if (activeCustomAgent == null) {
                                loadModels(activeAgent)
                            }
                        },
                        onOpenCustomLogin = {
                            val ca = activeCustomAgent
                            if (ca != null) {
                                if (ca.authCommand.isNotBlank()) {
                                    scope.launch {
                                        android.widget.Toast.makeText(context, "Starting ${ca.displayName} login...", android.widget.Toast.LENGTH_SHORT).show()
                                        val res = customAgentManager.runLogin(ca) { url ->
                                            scope.launch {
                                                runCatching {
                                                    context.startActivity(
                                                        Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                                    )
                                                }
                                            }
                                        }
                                        res.fold(
                                            onSuccess = { msg -> android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show() },
                                            onFailure = { err -> android.widget.Toast.makeText(context, "${ca.displayName} login: ${err.message}", android.widget.Toast.LENGTH_LONG).show() },
                                        )
                                    }
                                } else {
                                    showSettingsSheet = true
                                }
                            }
                        },
                        onNewChat = {
                            startNewChat()
                        },
                        onSelectAgent = { switchAgent(it, null) },
                        onExportChat = { exportChatMarkdown() },
                    )
                    val topUpdate = pendingAppUpdate
                    if (topUpdate != null) {
                        val readyFile = cachedUpdateApk?.takeIf { it.exists() }
                        Surface(
                            onClick = {
                                if (readyFile != null) {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                                        !context.packageManager.canRequestPackageInstalls()
                                    ) {
                                        showUpdateDialog = true
                                    } else {
                                        val error = TunTunAppUpdater.launchInstall(context, readyFile)
                                        if (error != null) {
                                            showToast(error)
                                        }
                                    }
                                } else {
                                    showUpdateDialog = true
                                }
                            },
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                            shape = TunTunTokens.Radii.Card,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = when {
                                        updateDownloadPct != null -> "Downloading update · ${updateDownloadPct}%"
                                        readyFile != null -> "${topUpdate.title} · Ready to install"
                                        else -> "${topUpdate.title} available"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                                )
                                Surface(
                                    shape = TunTunTokens.Radii.Pill,
                                    color = MaterialTheme.colorScheme.primary,
                                ) {
                                    Text(
                                        text = when {
                                            updateDownloadPct != null -> "${updateDownloadPct}%"
                                            readyFile != null -> "Install"
                                            else -> "Update"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            },
            bottomBar = {
                // Questions open as a full-screen dialog so every option is visible at once.
                val qTab = currentTab
                val qAgent = activeAgent
                val qCustomId = activeCustomAgent?.id
                val onQuestionAnswer: (PendingQuestion, Map<String, Any?>) -> Unit = { q, answers ->
                    qTab.questionSending = true
                    qTab.questionError = null
                    scope.launch {
                        runCatching { orchestrator.answerQuestion(q, answers) }
                            .onFailure { qTab.questionError = it.message ?: "Could not send the answer" }
                            .onSuccess {
                                if (qTab.pendingQuestion?.formId == q.formId) qTab.pendingQuestion = null
                                val summary = questionAnswerSummary(q, answers)
                                if (summary.isNotBlank()) {
                                    qTab.messages.add(ChatMessage(isUser = true, agent = qAgent, text = summary))
                                    runCatching {
                                        resolvedHistoryRepo.saveSession(
                                            qTab.currentSessionId,
                                            qAgent,
                                            qTab.messages.toList(),
                                            customAgentId = qCustomId,
                                        )
                                    }
                                }
                            }
                        qTab.questionSending = false
                    }
                }
                val onQuestionSkip: (PendingQuestion) -> Unit = { q ->
                    qTab.questionSending = true
                    qTab.questionError = null
                    scope.launch {
                        runCatching { orchestrator.cancelQuestion(q) }
                        if (qTab.pendingQuestion?.formId == q.formId) qTab.pendingQuestion = null
                        qTab.messages.add(ChatMessage(isUser = true, agent = qAgent, text = "Skipped the question"))
                        runCatching {
                            resolvedHistoryRepo.saveSession(
                                qTab.currentSessionId,
                                qAgent,
                                qTab.messages.toList(),
                                customAgentId = qCustomId,
                            )
                        }
                        qTab.questionSending = false
                    }
                }
                if (currentTab.pendingPermission != null) {
                    val perm = currentTab.pendingPermission!!
                    Surface(
                        shape = TunTunTokens.Radii.Card,
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.92f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "Permission requested: ${perm.action}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (perm.resources.isNotEmpty()) {
                                Text(
                                    text = perm.resources.joinToString("\n"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 4,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                val sendPermReply: (String) -> Unit = { decision ->
                                    if (!qTab.permissionSending) {
                                        qTab.permissionSending = true
                                        scope.launch {
                                            runCatching { orchestrator.replyPermission(perm, decision) }
                                            if (qTab.pendingPermission?.permissionId == perm.permissionId) {
                                                qTab.pendingPermission = null
                                            }
                                            qTab.permissionSending = false
                                        }
                                    }
                                }
                                Button(
                                    onClick = { sendPermReply("once") },
                                    enabled = !currentTab.permissionSending,
                                ) { Text("Allow once") }
                                OutlinedButton(
                                    onClick = { sendPermReply("always") },
                                    enabled = !currentTab.permissionSending,
                                ) { Text("Always") }
                                TextButton(
                                    onClick = { sendPermReply("reject") },
                                    enabled = !currentTab.permissionSending,
                                ) { Text("Deny", color = MaterialTheme.colorScheme.error) }
                            }
                        }
                    }
                }
                if (currentTab.pendingQuestion != null) {
                    Dialog(
                        onDismissRequest = {},
                        properties = DialogProperties(usePlatformDefaultWidth = false),
                    ) {
                        PendingQuestionSlot(
                            question = currentTab.pendingQuestion,
                            isSending = currentTab.questionSending,
                            errorText = currentTab.questionError,
                            onAnswer = onQuestionAnswer,
                            onSkip = onQuestionSkip,
                            fullScreen = true,
                        )
                    }
                }
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (voiceCallActive) {
                        Surface(
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                            shape = TunTunTokens.Radii.Card,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(
                                        Icons.Rounded.Mic,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Column {
                                        Text(
                                            text = "Live Voice · ${activeCustomAgent?.displayName ?: activeAgent.displayName}",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                        Text(
                                            text = when {
                                                talkerThinking -> "Thinking..."
                                                talkerSpeaking || speakingMessageId != null -> "Speaking..."
                                                isVoiceListening -> "Listening..."
                                                talkerLastLine.isNotBlank() -> talkerLastLine
                                                else -> "Ready · speak naturally"
                                            },
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    TextButton(onClick = { cameraPreviewLauncher.launch(null) }) {
                                        Text("Cam", style = MaterialTheme.typography.labelSmall)
                                    }
                                    TextButton(
                                        onClick = {
                                            scope.launch(Dispatchers.IO) {
                                                val shot = captureViewToUploadFile(rootView, bridge)
                                                if (shot != null) {
                                                    withContext(Dispatchers.Main) {
                                                        attachedFiles.add(
                                                            AttachedUpload(
                                                                name = shot.name,
                                                                localPath = shot.absolutePath,
                                                                mimeType = "image/jpeg",
                                                            )
                                                        )
                                                        talkerLastLine = "Screen shared (${shot.name})"
                                                    }
                                                }
                                            }
                                        },
                                    ) {
                                        Text("Screen", style = MaterialTheme.typography.labelSmall)
                                    }
                                    TextButton(onClick = ::toggleVoiceCall) {
                                        Text("End", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }
                    }
                    if (activeAgent == AgentKind.VENICE && activeCustomAgent == null) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                            shape = TunTunTokens.Radii.Card,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (veniceAlwaysOn) "Terminal Auto-Run: Always On" else "Terminal: Ask Permission",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = when {
                                            veniceController.hasInputBox -> "Venice Agent ready (no login)"
                                            veniceController.isPageReady -> "Tap Web if gate/check needed"
                                            else -> "Connecting Venice Agent..."
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                    TextButton(
                                        onClick = {
                                            venicePendingCmd = null
                                            startNewChat()
                                            veniceController.resetGuestSession()
                                            showToast("Venice guest session reset")
                                        },
                                    ) {
                                        Text("Reset", style = MaterialTheme.typography.labelSmall)
                                    }
                                    TextButton(
                                        onClick = { veniceController.showRawWeb = !veniceController.showRawWeb },
                                    ) {
                                        Text(if (veniceController.showRawWeb) "Hide" else "Web", style = MaterialTheme.typography.labelSmall)
                                    }
                                    Text("Always", style = MaterialTheme.typography.labelSmall)
                                    androidx.compose.material3.Switch(
                                        checked = veniceAlwaysOn,
                                        onCheckedChange = { checked ->
                                            veniceAlwaysOn = checked
                                            uiPrefs.edit().putBoolean(PREF_VENICE_ALWAYS_ON, checked).apply()
                                        },
                                    )
                                }
                            }
                        }
                    }
                    TunTunComposer(
                        value = input,
                        onValueChange = { newVal ->
                            val deltaLen = newVal.text.length - input.text.length
                            if (deltaLen > 500 || newVal.text.length > 2500) {
                                val uploadsDir = File(bridge.homeDir, "workspace/uploads").apply { mkdirs() }
                                val fname = "pasted_${System.currentTimeMillis()}.txt"
                                val outFile = File(uploadsDir, fname)
                                runCatching { outFile.writeText(newVal.text) }
                                val kb = (newVal.text.length / 1024.0)
                                val sizeLabel = if (kb >= 1.0) String.format("%.1f KB", kb) else "${newVal.text.length} B"
                                attachedFiles.add(
                                    AttachedUpload(
                                        name = "$fname ($sizeLabel)",
                                        mimeType = "text/plain",
                                        localPath = outFile.absolutePath,
                                    )
                                )
                                input = TextFieldValue("")
                            } else {
                                input = newVal
                            }
                        },
                        isRunning = currentTab.isRunning,
                        isEditing = currentTab.editingIndex != null,
                        isVoiceListening = isVoiceListening,
                        voiceRms = voiceRms,
                        attachedFiles = attachedFiles.toList(),
                        enabled = input.text.isNotBlank() || attachedFiles.isNotEmpty(),
                        activeAgent = activeAgent,
                        focusRequester = composerFocus,
                        slashSuggestions = slashSuggestions,
                        onSlashPick = { suggestion ->
                            val actionId = suggestion.actionId
                            if (actionId != null) {
                                input = TextFieldValue("")
                                handlePaletteAction(actionId)
                            } else {
                                val text = "/${suggestion.trigger} "
                                input = TextFieldValue(text = text, selection = TextRange(text.length))
                                composerFocus.requestFocus()
                            }
                        },
                        onAttachGallery = {
                            galleryPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                            )
                        },
                        onAttachFiles = { filePickerLauncher.launch(arrayOf("*/*")) },
                        onRemoveAttachment = { path -> attachedFiles.removeAll { it.localPath == path } },
                        onMicClick = ::toggleVoiceCall,
                        onCancelEdit = {
                            currentTab.editingIndex = null
                            input = TextFieldValue("")
                        },
                        onStop = { stopCurrentGeneration() },
                        onSend = ::sendCurrentMessage,
                    )
                }
            },
        ) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
            ) {
                if (veniceMounted) {
                    VeniceHeadlessHost(veniceController)
                }
                if (messages.isEmpty()) {
                    val linuxState = moduleInfos.firstOrNull { it.module == ManagedModuleId.LINUX_ENV }?.state
                        ?: ModuleInstallState.NotInstalled
                    val openCodeState = moduleInfos.firstOrNull { it.module == ManagedModuleId.OPENCODE }?.state
                        ?: ModuleInstallState.NotInstalled
                    val coreReady = openCodeState is ModuleInstallState.Installed
                    var signInBusy by remember(activeAgent) { mutableStateOf(false) }
                    var installProgress by remember(activeAgent) { mutableStateOf(0f) }
                    var signInStatusText by remember(activeAgent) { mutableStateOf("") }
                    var resumeTick by remember { mutableStateOf(0) }
                    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
                    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
                        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                                resumeTick++
                            }
                        }
                        lifecycleOwner.lifecycle.addObserver(observer)
                        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                    }
                    LaunchedEffect(activeAgent, resumeTick) {
                        if (activeAgent.supportsLocalBridgeOAuth()) {
                            bridgeAuthCache[activeAgent] = fetchBridgeAuthStatus(context, activeAgent)
                        }
                    }
                    val currentBridgeAuth = bridgeAuthCache[activeAgent]
                    EmptyWorkspaceState(
                        activeAgent = activeAgent,
                        activeAgentName = activeCustomAgent?.displayName ?: activeAgent.displayName,
                        bridgeAuthStatus = currentBridgeAuth,
                        authChecking = activeAgent.supportsLocalBridgeOAuth() && currentBridgeAuth == null,
                        signInBusy = signInBusy,
                        installProgress = installProgress,
                        signInStatusText = signInStatusText,
                        onInstallCli = {
                            if (!signInBusy) {
                                signInBusy = true
                                installProgress = 0.05f
                                signInStatusText = "Preparing ${activeAgent.displayName} CLI..."
                                scope.launch {
                                    installBridgeCli(context, activeAgent) { pct, msg ->
                                        installProgress = pct
                                        signInStatusText = msg
                                    }
                                    signInBusy = false
                                    bridgeAuthCache[activeAgent] = fetchBridgeAuthStatus(context, activeAgent)
                                }
                            }
                        },
                        onDirectSignIn = {
                            if (!signInBusy) {
                                signInBusy = true
                                signInStatusText = "Starting ${activeAgent.displayName} Sign-In..."
                                scope.launch {
                                    launchDirectBrowserSignIn(context, activeAgent) { msg ->
                                        signInStatusText = msg
                                    }
                                    signInBusy = false
                                    bridgeAuthCache[activeAgent] = fetchBridgeAuthStatus(context, activeAgent)
                                }
                            }
                        },
                        showSetupBanner = !coreReady,
                        linuxState = linuxState,
                        openCodeState = openCodeState,
                        onInstallLinux = { moduleManager.installOrUpdate(ManagedModuleId.LINUX_ENV) },
                        onInstallOpenCode = { moduleManager.installOrUpdate(ManagedModuleId.OPENCODE) },
                        onOpenSetup = { showSetupSheet = true },
                        onAttachMedia = {
                            galleryPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                            )
                        },
                        onQuickPrompt = { prompt ->
                            input = TextFieldValue("")
                            dispatchPrompt(prompt)
                        },
                    )
                } else {
                    val baseDensity = LocalDensity.current
                    val showJumpToBottom by remember { androidx.compose.runtime.derivedStateOf { listState.canScrollForward } }
                    CompositionLocalProvider(
                        LocalDensity provides Density(baseDensity.density, baseDensity.fontScale * chatFontScale)
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                        items(messages.size, key = { messages[it].id }) { idx ->
                            val msg = messages[idx]
                            MessageBubble(
                                msg = msg,
                                isSpeaking = speakingMessageId == msg.id,
                                onSpeakToggle = { toggleSpeak(msg.id, msg.text) },
                                onCopy = {
                                    clipboard.setText(AnnotatedString(msg.text))
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                },
                                onEdit = if (msg.isUser && !currentTab.isRunning) {
                                    {
                                        currentTab.editingIndex = idx
                                        input = TextFieldValue(
                                            text = msg.text,
                                            selection = TextRange(msg.text.length),
                                        )
                                        runCatching { composerFocus.requestFocus() }
                                    }
                                } else {
                                    null
                                },
                                onRegenerate = if (!msg.isUser && !currentTab.isRunning) {
                                    {
                                        val prevUserIdx = (idx - 1 downTo 0).firstOrNull { messages[it].isUser }
                                        if (prevUserIdx != null) {
                                            val promptText = messages[prevUserIdx].text
                                            currentTab.editingIndex = prevUserIdx
                                            dispatchPrompt(promptText)
                                        }
                                    }
                                } else {
                                    null
                                },
                                onBreakChat = if (!msg.isUser && !currentTab.isRunning) {
                                    {
                                        currentTab.chatRemoteSessionId = null
                                        messages.add(
                                            ChatMessage(
                                                isUser = false,
                                                agent = activeAgent,
                                                text = "---\n*New context started — previous session disconnected.*",
                                            )
                                        )
                                        val sid = currentTab.currentSessionId
                                        val snap = messages.toList()
                                        val agentSnap = activeAgent
                                        val customIdSnap = activeCustomAgent?.id
                                        scope.launch { resolvedHistoryRepo.saveSession(sid, agentSnap, snap, customAgentId = customIdSnap) }
                                    }
                                } else {
                                    null
                                },
                            )
                        }
                        if (currentTab.imageGenProgress != null) {
                            item(key = "image-gen-card") {
                                val (pct, statusText) = currentTab.imageGenProgress!!
                                ImageGenerationProgressCard(percent = pct, status = statusText)
                            }
                        } else if (currentTab.isRunning && currentTab.displayedStreamText.isBlank() && liveSteps.isEmpty() && liveSegments.isEmpty()) {
                            item(key = "typing-pill") {
                                val lastUserPrompt = messages.lastOrNull { it.isUser }?.text.orEmpty().lowercase()
                                val ackText = when {
                                    messages.lastOrNull { it.isUser }?.imagePath != null ||
                                        lastUserPrompt.contains("image") || lastUserPrompt.contains("photo") || lastUserPrompt.contains("edit") ->
                                        "Analyzing image..."
                                    listOf("code", "python", "bot", "script", "app", "build", "fix", "function", "html", "kotlin").any { lastUserPrompt.contains(it) } ->
                                        "Working on code..."
                                    else ->
                                        "Thinking..."
                                }
                                var elapsedSec by remember { mutableStateOf(0) }
                                LaunchedEffect(Unit) {
                                    while (true) {
                                        delay(1000L)
                                        elapsedSec++
                                    }
                                }
                                val stageStatus = when {
                                    elapsedSec < 5 -> null
                                    elapsedSec < 11 -> "Drafting the structure and logic · ${elapsedSec}s"
                                    elapsedSec < 20 -> "Refining details and verifying output · ${elapsedSec}s"
                                    else -> "Still working on a thorough reply · ${elapsedSec}s"
                                }
                                val shimmerTransition = rememberInfiniteTransition(label = "skeleton_shimmer")
                                val shimmerAlpha by shimmerTransition.animateFloat(
                                    initialValue = 0.16f,
                                    targetValue = 0.42f,
                                    animationSpec = infiniteRepeatable(tween(750), RepeatMode.Reverse),
                                    label = "skeleton_alpha",
                                )
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                        Text(
                                            text = stageStatus ?: ackText,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(0.92f)
                                            .height(11.dp)
                                            .clip(TunTunTokens.Radii.Pill)
                                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = shimmerAlpha)),
                                    )
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(0.76f)
                                            .height(11.dp)
                                            .clip(TunTunTokens.Radii.Pill)
                                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = shimmerAlpha)),
                                    )
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(0.52f)
                                            .height(11.dp)
                                            .clip(TunTunTokens.Radii.Pill)
                                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = shimmerAlpha)),
                                    )
                                }
                            }
                        }
                        if (currentTab.imageGenProgress == null && liveSegments.isNotEmpty()) {
                            items(liveSegments.size, key = { idx -> "live-seg-$idx" }) { idx ->
                                when (val seg = liveSegments[idx]) {
                                    is ChatSegment.Steps -> {
                                        AgentStepsCard(steps = seg.steps, isLive = true)
                                    }
                                    is ChatSegment.Text -> {
                                        MessageBubble(
                                            msg = ChatMessage(isUser = false, agent = activeAgent, text = seg.text),
                                            onCopy = {
                                                clipboard.setText(AnnotatedString(seg.text))
                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            },
                                        )
                                    }
                                }
                            }
                        } else {
                            // Commands that ran before the reply stay above it; commands started
                            // after text arrived form a new group below it (OpenCode/AntiGem order).
                            if (currentTab.imageGenProgress == null && liveSteps.any { it.phase == 0 }) {
                                item(key = "live-steps-before") {
                                    AgentStepsCard(steps = liveSteps.filter { it.phase == 0 }, isLive = true)
                                }
                            }
                            if (currentTab.displayedStreamText.isNotBlank()) {
                                item(key = "streaming-bubble") {
                                    MessageBubble(
                                        msg = ChatMessage(isUser = false, agent = activeAgent, text = currentTab.displayedStreamText),
                                        onCopy = {
                                            clipboard.setText(AnnotatedString(currentTab.streamingText.ifBlank { currentTab.displayedStreamText }))
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        },
                                    )
                                }
                            }
                        }
                        // Post-text commands are only shown on the finished message, never live.
                        // Rendering them under the streaming bubble pushed them further down on
                        // every revealed character — they appeared as one card sliding downward.
                        if (queuedPrompts.isNotEmpty()) {
                            items(queuedPrompts.size, key = { idx -> "queued-$idx-${queuedPrompts[idx].second.hashCode()}" }) { qIdx ->
                                val (_, qDisplay, _) = queuedPrompts[qIdx]
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End,
                                ) {
                                    Surface(
                                        shape = TunTunTokens.Radii.Card,
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        modifier = Modifier.widthIn(max = 280.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Column(modifier = Modifier.weight(1f, fill = false)) {
                                                Text(
                                                    text = "Queued",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    fontWeight = FontWeight.Medium,
                                                )
                                                Text(
                                                    text = qDisplay,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 3,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                            IconButton(
                                                onClick = { if (qIdx in queuedPrompts.indices) queuedPrompts.removeAt(qIdx) },
                                                modifier = Modifier.size(24.dp),
                                            ) {
                                                Icon(
                                                    Icons.Rounded.Close,
                                                    contentDescription = "Remove queued message",
                                                    modifier = Modifier.size(14.dp),
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        currentTab.runError?.let { err ->
                            item(key = "run-error-card") {
                                RunErrorCard(
                                    message = err,
                                    canRetry = currentTab.retryPrompt != null && !currentTab.isRunning,
                                    onRetry = {
                                        val p = currentTab.retryPrompt
                                        currentTab.runError = null
                                        currentTab.retryPrompt = null
                                        if (p != null) {
                                            val alreadyShown = messages.lastOrNull()?.let { it.isUser && it.text == p } == true
                                            dispatchPrompt(p, bypassLimitedCheck = true, alreadyAddedToChat = alreadyShown)
                                        }
                                    },
                                    onDismiss = {
                                        currentTab.runError = null
                                        currentTab.retryPrompt = null
                                    },
                                )
                            }
                        }
                        }
                        AnimatedVisibility(
                            visible = showJumpToBottom && messages.isNotEmpty(),
                            enter = androidx.compose.animation.fadeIn(),
                            exit = androidx.compose.animation.fadeOut(),
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = 16.dp, bottom = 14.dp),
                        ) {
                            Surface(
                                onClick = {
                                    scope.launch {
                                        val total = listState.layoutInfo.totalItemsCount
                                        if (total > 0) {
                                            listState.animateScrollToItem(total - 1, 100_000)
                                        }
                                    }
                                },
                                shape = TunTunTokens.Radii.Pill,
                                color = MaterialTheme.colorScheme.surface,
                                tonalElevation = 4.dp,
                                shadowElevation = 6.dp,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.size(38.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = "Jump to latest",
                                        tint = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                        }
                    }
                }
            }
        }
    }

    if (showContextDialog) {
        val usage = currentTab.contextUsage
        AlertDialog(
            onDismissRequest = { showContextDialog = false },
            title = { Text("Context usage") },
            text = {
                Text(
                    if (usage == null || usage.second <= 0) {
                        "Usage is not available yet. Send a message first."
                    } else {
                        val pct = ((usage.first.toDouble() / usage.second) * 100).roundToInt()
                        "${usage.first} of ${usage.second} tokens used ($pct%).\n\n" +
                            "Compacting summarises older turns so the model keeps working without hitting the limit."
                    }
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !currentTab.isRunning && !currentTab.chatRemoteSessionId.isNullOrBlank(),
                    onClick = {
                        showContextDialog = false
                        input = TextFieldValue("/compact")
                        sendCurrentMessage()
                    },
                ) { Text("Compact now") }
            },
            dismissButton = {
                TextButton(onClick = { showContextDialog = false }) { Text("Close") }
            },
        )
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename chat") },
            text = {
                OutlinedTextField(
                    value = renameDraft,
                    onValueChange = { renameDraft = it },
                    singleLine = true,
                    label = { Text("Title") },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val title = renameDraft.trim()
                        if (title.isNotEmpty()) {
                            scope.launch { resolvedHistoryRepo.renameSession(target.id, title) }
                        }
                        renameTarget = null
                    },
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel") }
            },
        )
    }

    if (showSettingsSheet) {
        SettingsSheet(
            activeAgent = activeAgent,
            manifest = manifest,
            moduleInfos = moduleInfos,
            chatFontScale = chatFontScale,
            themeMode = themeMode,
            enInVoices = enInVoices,
            hiInVoices = hiInVoices,
            selectedVoiceName = selectedVoiceName,
            speechRate = speechRate,
            voiceAutoSend = voiceAutoSend,
            modelCount = currentTab.availableModels.size,
            providerCount = availableIntegrations.size,
            onChangeFontScale = { scale ->
                chatFontScale = scale
                uiPrefs.edit().putFloat("font_scale", scale).apply()
            },
            onChangeThemeMode = { mode ->
                themeMode = mode
                uiPrefs.edit().putString("theme_mode", mode).apply()
            },
            onSelectVoiceName = { voiceName, sampleText ->
                selectedVoiceName = voiceName
                uiPrefs.edit().putString("tts_voice_name", voiceName).apply()
                toggleSpeak("settings-test-$voiceName", sampleText, previewVoiceName = voiceName)
            },
            onChangeSpeechRate = { rate ->
                speechRate = rate
                uiPrefs.edit().putFloat("tts_speech_rate", rate).apply()
            },
            onChangeVoiceAutoSend = { enabled ->
                voiceAutoSend = enabled
                uiPrefs.edit().putBoolean("voice_auto_send", enabled).apply()
            },
            onCheckAppUpdate = {
                scope.launch {
                    val rel = TunTunAppUpdater.checkForUpdate(context)
                    if (rel != null) {
                        val cached = withContext(Dispatchers.IO) { TunTunAppUpdater.getCachedApk(context, rel) }
                        showSettingsSheet = false
                        pendingAppUpdate = rel
                        cachedUpdateApk = cached
                        showUpdateDialog = true
                    } else {
                        android.widget.Toast.makeText(context, "TunTun is up to date", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onRestartBridge = {
                bridge.restartOpenCodeAsync()
                showSettingsSheet = false
                android.widget.Toast.makeText(context, "Restarting OpenCode bridge...", android.widget.Toast.LENGTH_SHORT).show()
            },
            onTestVoice = {
                val sample = if (selectedVoiceName in hiInVoices) {
                    "नमस्ते, यह आपकी चुनी हुई हिंदी इंडिया आवाज़ है।"
                } else {
                    "Hello, this is your selected English India voice."
                }
                toggleSpeak("settings-test", sample)
            },
            agentAccessMode = agentAccessMode,
            onChangeAgentAccessMode = { mode ->
                agentAccessMode = mode
                uiPrefs.edit().putString("agent_access_mode", mode).apply()
            },
            onSelectAgent = { activeAgent = it },
            onInstallOrUpdateModule = { moduleManager.installOrUpdate(it) },
            onDeleteModule = { moduleManager.deleteModule(it) },
            onCheckUpdates = { moduleManager.checkUpdates() },
            onOpenModels = {
                showSettingsSheet = false
                showModelSheet = true
                loadModels()
            },
            onOpenSetup = {
                showSettingsSheet = false
                showSetupSheet = true
            },
            onOpenObscura = {
                showSettingsSheet = false
                showObscuraSheet = true
            },
            onRequestToken = { provider ->
                showSettingsSheet = false
                if (provider == "github") {
                    showGitHubSignIn = true
                } else {
                    pendingTokenRequest = TokenRequestPayload(
                        requestId = "$provider-${System.currentTimeMillis()}",
                        provider = provider,
                        accountLabel = "default",
                        reason = "Add your $provider API key to enable live responses",
                        scopes = listOf("api"),
                    )
                }
            },
            customAgents = customAgents,
            onDeleteCustomAgent = { agentId ->
                customAgentManager.removeAgent(agentId)
                customAgents = customAgentManager.loadAgents()
                if (activeCustomAgent?.id == agentId) {
                    activeCustomAgent = null
                    activeAgent = AgentKind.OPENCODE
                    messages.clear()
                }
            },
            freeBuffInstalling = freeBuffInstalling,
            freeBuffStatus = freeBuffStatus,
            onInstallFreeBuff = {
                if (!freeBuffInstalling) {
                    freeBuffInstalling = true
                    freeBuffStatus = "Starting setup..."
                    scope.launch {
                        val res = customAgentManager.installFreeBuff { status ->
                            scope.launch { freeBuffStatus = status }
                        }
                        freeBuffInstalling = false
                        res.fold(
                            onSuccess = {
                                customAgents = customAgentManager.loadAgents()
                                freeBuffStatus = null
                                android.widget.Toast.makeText(context, "FreeBuff ready! Tap Open to launch.", android.widget.Toast.LENGTH_SHORT).show()
                            },
                            onFailure = { err ->
                                freeBuffStatus = err.message ?: "Setup failed"
                                android.widget.Toast.makeText(context, "FreeBuff setup failed: ${err.message}", android.widget.Toast.LENGTH_LONG).show()
                            },
                        )
                    }
                }
            },
            onOpenFreeBuff = {
                val fb = customAgents.firstOrNull { it.id == "freebuff" }
                if (fb != null) {
                    switchAgent(AgentKind.CUSTOM, fb)
                    showSettingsSheet = false
                }
            },
            initialCategory = settingsInitialCategory,
            onDismiss = {
                if (settingsInitialCategory == "modules") {
                    uiPrefs.edit().putBoolean("setup_dismissed", true).apply()
                }
                settingsInitialCategory = null
                showSettingsSheet = false
            },
        )
    }

    if (showSetupSheet) {
        WorkspaceSetupSheet(
            moduleInfos = moduleInfos,
            onInstallModule = { moduleManager.installOrUpdate(it) },
            onInstallAll = {
                moduleManager.installOrUpdate(ManagedModuleId.LINUX_ENV)
                moduleManager.installOrUpdate(ManagedModuleId.OPENCODE)
            },
            onDismiss = {
                uiPrefs.edit().putBoolean("setup_dismissed", true).apply()
                showSetupSheet = false
            },
        )
    }

    if (showObscuraSheet) {
        ObscuraBrowserSheet(onDismiss = { showObscuraSheet = false })
    }

    if (showControlMenu) {
        val menuSessions = savedSessions.filter { s ->
            val ca = activeCustomAgent
            if (ca != null) {
                s.agent == AgentKind.CUSTOM && s.customAgentId == ca.id
            } else {
                s.agent == activeAgent && s.customAgentId == null
            }
        }
        TunTunControlSheet(
            activeAgent = activeAgent,
            activeCustomAgent = activeCustomAgent,
            selectedModel = currentTab.selectedModel,
            reasoningLevel = reasoningLevel,
            agentMode = agentMode,
            customAgents = customAgents,
            sessions = menuSessions,
            currentSessionId = currentTab.currentSessionId,
            commands = controlCommands,
            commandsLoading = controlCommandsLoading,
            hasVariants = currentTab.selectedModel?.variants?.isNotEmpty() == true,
            onDismiss = { showControlMenu = false },
            onPaletteAction = { actionId -> handlePaletteAction(actionId) },
            onOpenModels = {
                showControlMenu = false
                showModelSheet = true
                if (activeCustomAgent == null) loadModels(activeAgent)
            },
            onToggleMode = {
                agentMode = if (agentMode == "build") "plan" else "build"
                uiPrefs.edit().putString("agent_mode", agentMode).apply()
            },
            onSelectReasoning = {
                reasoningLevel = it
                uiPrefs.edit().putString("reasoning_level", it).apply()
            },
            onSwitchAgent = { kind, custom ->
                showControlMenu = false
                switchAgent(kind, custom)
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            },
            onNewChat = {
                showControlMenu = false
                startNewChat()
            },
            onOpenSession = { session ->
                showControlMenu = false
                openSavedSession(session)
            },
            onOpenSettings = {
                showControlMenu = false
                showSettingsSheet = true
            },
            onPickCommand = { command ->
                showControlMenu = false
                val text = "/${command.name} "
                input = TextFieldValue(text = text, selection = TextRange(text.length))
                composerFocus.requestFocus()
            },
        )
    }

    if (showModelSheet) {
        val customModels = remember(activeCustomAgent) {
            val ca = activeCustomAgent
            if (ca == null) emptyList()
            else {
                val list = ca.models.ifEmpty { listOfNotNull(ca.defaultModel.ifBlank { null }) }
                list.map { m ->
                    ModelOption(
                        providerId = "custom:${ca.id}",
                        modelId = m,
                        displayName = m,
                        isFree = true,
                        supportsReasoning = false,
                    )
                }
            }
        }
        val pickerModels = if (activeCustomAgent != null) customModels else currentTab.availableModels
        val pickerIntegrations = if (activeCustomAgent == null && !activeAgent.supportsLocalBridgeOAuth()) availableIntegrations else emptyList()
        val pickerAgent = if (activeCustomAgent == null && activeAgent.supportsLocalBridgeOAuth()) activeAgent else null
        val pickerSelected = if (activeCustomAgent != null) {
            currentTab.selectedModel?.takeIf { it.providerId == "custom:${activeCustomAgent?.id}" } ?: customModels.firstOrNull()
        } else {
            currentTab.selectedModel?.takeIf { !it.providerId.startsWith("custom:") }
        }
        ModelPickerSheet(
            models = pickerModels,
            integrations = pickerIntegrations,
            accountAgent = pickerAgent,
            isLoading = if (activeCustomAgent == null) currentTab.modelsLoading else false,
            selected = pickerSelected,
            reasoningLevel = reasoningLevel,
            onSelectReasoning = {
                reasoningLevel = it
                uiPrefs.edit().putString("reasoning_level", it).apply()
            },
            onSelect = { model, shouldClose ->
                currentTab.selectedModel = model
                if (model != null && activeCustomAgent == null && !model.providerId.startsWith("custom:")) {
                    val allowed = when {
                        model.variants.isNotEmpty() -> listOf("Auto") + model.variants
                        model.supportsReasoning -> listOf("Auto", "Low", "Medium", "High")
                        else -> listOf("Auto")
                    }
                    if (reasoningLevel !in allowed) {
                        reasoningLevel = "Auto"
                        uiPrefs.edit().putString("reasoning_level", "Auto").apply()
                    }
                    val suffix = if (activeAgent == AgentKind.OPENCODE) "" else "_${activeAgent.id}"
                    uiPrefs.edit()
                        .putString("sel_model_provider$suffix", model.providerId)
                        .putString("sel_model_id$suffix", model.modelId)
                        .putString("sel_model_name$suffix", model.displayName)
                        .putBoolean("sel_model_free$suffix", model.isFree)
                        .putBoolean("sel_model_reason$suffix", model.supportsReasoning)
                        .apply()
                }
                if (shouldClose) {
                    showModelSheet = false
                }
            },
            onConnectProviderKey = { integrationId, key ->
                val res = BridgeCatalog.connectOpenCodeKey(bridge, integrationId, key)
                if (res.isSuccess) {
                    loadModels()
                }
                res
            },
            onRetry = ::loadModels,
            onDismiss = { showModelSheet = false },
        )
    }

    if (showGitHubSignIn) {
        val ghCred = manifest.providers.firstOrNull { it.provider == "github" }
        GitHubSignInSheet(
            isConnected = ghCred?.isConnected == true,
            connectedUser = ghCred?.accountLabel ?: "",
            onSignedIn = { username, token ->
                vault.saveToken("github", username, token, listOf("repo", "workflow", "read:user"))
                showGitHubSignIn = false
            },
            onDisconnect = {
                vault.removeToken("github")
                showGitHubSignIn = false
            },
            onFallbackManualToken = {
                showGitHubSignIn = false
                pendingTokenRequest = TokenRequestPayload(
                    requestId = "github-${System.currentTimeMillis()}",
                    provider = "github",
                    accountLabel = "personal",
                    reason = "Paste a GitHub Personal Access Token",
                    scopes = listOf("repo", "workflow"),
                )
            },
            onDismiss = { showGitHubSignIn = false },
        )
    }

    pendingTokenRequest?.let { req ->
        TokenRequestSheet(
            payload = req,
            onSave = { label, token ->
                vault.saveToken(req.provider, label, token, req.scopes)
                pendingTokenRequest = null
            },
            onDismiss = { pendingTokenRequest = null },
        )
    }

    pendingActionPopup?.let { (pAgent, pDisplay, pImage) ->
        AlertDialog(
            onDismissRequest = { pendingActionPopup = null },
            title = { Text("Permission Required") },
            text = { Text("Agent Access is set to Limited. Allow TunTun to run this file/command request?\n\n${pDisplay.take(180)}") },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = {
                        agentAccessMode = "full"
                        uiPrefs.edit().putString("agent_access_mode", "full").apply()
                        pendingActionPopup = null
                        dispatchPrompt(pAgent, pDisplay, pImage, bypassLimitedCheck = true)
                    }) { Text("Full Access") }
                    TextButton(onClick = {
                        pendingActionPopup = null
                        dispatchPrompt(pAgent, pDisplay, pImage, bypassLimitedCheck = true)
                    }) { Text("Allow Once") }
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingActionPopup = null }) { Text("Deny") }
            },
        )
    }

    venicePendingCmd?.let { cmd ->
        AlertDialog(
            onDismissRequest = { venicePendingCmd = null },
            title = { Text("Allow Venice to run command?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Venice wants to run this command in TunTun terminal:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Surface(
                        shape = TunTunTokens.Radii.Card,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = cmd,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace),
                            modifier = Modifier.padding(10.dp),
                            maxLines = 8,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = {
                        veniceAlwaysOn = true
                        uiPrefs.edit().putBoolean(PREF_VENICE_ALWAYS_ON, true).apply()
                        venicePendingCmd = null
                        runVeniceCommandAndContinue(cmd)
                    }) { Text("Always On") }
                    Button(onClick = {
                        venicePendingCmd = null
                        runVeniceCommandAndContinue(cmd)
                    }) { Text("Allow once") }
                }
            },
            dismissButton = {
                TextButton(onClick = { venicePendingCmd = null }) { Text("Deny") }
            },
        )
    }

    pendingTokenRemoval?.let { (provider, accountLabel) ->
        AlertDialog(
            onDismissRequest = { pendingTokenRemoval = null },
            title = { Text("Remove Invalid Token?") },
            text = { Text("The saved token for $provider ($accountLabel) appears invalid or expired. Remove it from Token Vault?") },
            confirmButton = {
                TextButton(onClick = {
                    vault.saveToken(provider, accountLabel, "", emptyList())
                    pendingTokenRemoval = null
                }) { Text("Remove", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { pendingTokenRemoval = null }) { Text("Keep") }
            },
        )
    }
    val dialogRelease = pendingAppUpdate
    if (showUpdateDialog && dialogRelease != null) {
        AppUpdateDialog(
            release = dialogRelease,
            cachedApk = cachedUpdateApk,
            onCachedApkReady = { file -> cachedUpdateApk = file },
            context = context,
            scope = scope,
            uiPrefs = uiPrefs,
            downloadPct = updateDownloadPct,
            onDownloadPctChange = { updateDownloadPct = it },
            onDismiss = { showUpdateDialog = false },
        )
    }
}

@Composable
private fun TunTunTopBar(
    activeAgent: AgentKind,
    activeCustomAgent: CustomAgentProfile? = null,
    selectedModel: ModelOption?,
    reasoningLevel: String,
    agentMode: String,
    isOnline: Boolean,
    contextUsage: Pair<Int, Int>? = null,
    onContextClick: () -> Unit = {},
    onToggleAgentMode: () -> Unit,
    onOpenMenu: () -> Unit,
    onOpenModels: () -> Unit,
    onOpenCustomLogin: () -> Unit = {},
    onNewChat: () -> Unit,
    onSelectAgent: (AgentKind) -> Unit = {},
    onExportChat: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)) {
        Column(modifier = Modifier.statusBarsPadding()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onExportChat) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Export chat")
                }
                IconButton(onClick = onOpenMenu) {
                    Icon(Icons.Rounded.Menu, contentDescription = "Menu")
                }
                Surface(
                    onClick = onOpenModels,
                    shape = TunTunTokens.Radii.Pill,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.weight(1f).padding(horizontal = 6.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (activeCustomAgent != null) {
                                    selectedModel?.takeIf { it.providerId == "custom:${activeCustomAgent.id}" }?.displayName
                                        ?: activeCustomAgent.defaultModel.ifBlank { activeCustomAgent.displayName }
                                } else if (activeAgent == AgentKind.VENICE) {
                                    "Venice Agent (No Login)"
                                } else if (activeAgent.supportsLocalBridgeOAuth()) {
                                    selectedModel?.takeIf { it.providerId == activeAgent.id }?.displayName
                                        ?: "${activeAgent.displayName} (Default)"
                                } else {
                                    selectedModel?.takeIf { !it.providerId.startsWith("custom:") && it.providerId != "codex" && it.providerId != "antigravity" }?.displayName
                                        ?: "Big Pickle (Default)"
                                },
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (activeCustomAgent != null) {
                                    "${activeCustomAgent.displayName} · Isolated"
                                } else {
                                    "${activeAgent.displayName} · $reasoningLevel"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Icon(
                            Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "Switch model",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                contextUsage?.let { (used, total) ->
                    if (total > 0) {
                        val pct = ((used.toDouble() / total) * 100).roundToInt().coerceIn(0, 100)
                        val warn = pct >= 80
                        Surface(
                            onClick = onContextClick,
                            shape = TunTunTokens.Radii.Pill,
                            color = if (warn) MaterialTheme.colorScheme.error.copy(alpha = 0.16f)
                            else MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(
                                1.dp,
                                if (warn) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outlineVariant,
                            ),
                            modifier = Modifier.padding(start = 4.dp),
                        ) {
                            Text(
                                text = "$pct%",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (warn) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            )
                        }
                    }
                }
                if (!isOnline) {
                    Surface(
                        shape = TunTunTokens.Radii.Pill,
                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.16f),
                        modifier = Modifier.padding(end = 6.dp),
                    ) {
                        Text(
                            text = "Offline",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        )
                    }
                }
                if (activeCustomAgent != null) {
                    Surface(
                        onClick = onOpenCustomLogin,
                        shape = TunTunTokens.Radii.Pill,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AccountCircle,
                                contentDescription = "Agent Login",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                } else if (!activeAgent.supportsLocalBridgeOAuth()) {
                    Surface(
                        onClick = onToggleAgentMode,
                        shape = TunTunTokens.Radii.Pill,
                        color = if (agentMode == "plan") MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, if (agentMode == "plan") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Text(
                            text = if (agentMode == "plan") "Plan" else "Build",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (agentMode == "plan") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                        )
                    }
                }
                IconButton(onClick = onNewChat) {
                    Icon(Icons.Rounded.Add, contentDescription = "New Chat")
                }
            }
            if (activeCustomAgent == null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf(AgentKind.OPENCODE, AgentKind.CODEX, AgentKind.ANTIGRAVITY, AgentKind.VENICE).forEach { kind ->
                        val selected = activeAgent == kind
                        Surface(
                            onClick = { onSelectAgent(kind) },
                            shape = TunTunTokens.Radii.Pill,
                            color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                text = kind.displayName,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }
            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@Composable
private fun TunTunComposer(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    isRunning: Boolean,
    isEditing: Boolean,
    isVoiceListening: Boolean,
    voiceRms: Float,
    attachedFiles: List<AttachedUpload>,
    enabled: Boolean,
    activeAgent: AgentKind,
    focusRequester: FocusRequester,
    slashSuggestions: List<SlashSuggestion> = emptyList(),
    onSlashPick: (SlashSuggestion) -> Unit = {},
    onAttachGallery: () -> Unit,
    onAttachFiles: () -> Unit,
    onRemoveAttachment: (String) -> Unit,
    onMicClick: () -> Unit,
    onCancelEdit: () -> Unit,
    onStop: () -> Unit,
    onSend: () -> Unit,
    questionContent: (@Composable () -> Unit)? = null,
) {
    Surface(color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding(),
        ) {
            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
            questionContent?.invoke()
            if (isEditing) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Editing message",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    IconButton(onClick = onCancelEdit, modifier = Modifier.size(24.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Cancel edit", modifier = Modifier.size(16.dp))
                    }
                }
            }
            if (attachedFiles.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    attachedFiles.forEach { f ->
                        if (isImageUpload(f)) {
                            val thumb = remember(f.localPath) {
                                runCatching {
                                    val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
                                    BitmapFactory.decodeFile(f.localPath, opts)?.asImageBitmap()
                                }.getOrNull()
                            }
                            Box(modifier = Modifier.size(56.dp)) {
                                if (thumb != null) {
                                    Image(
                                        bitmap = thumb,
                                        contentDescription = f.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clip(TunTunTokens.Radii.Card),
                                    )
                                } else {
                                    Surface(
                                        shape = TunTunTokens.Radii.Card,
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        modifier = Modifier.fillMaxSize(),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(Icons.Rounded.Image, contentDescription = f.name, modifier = Modifier.size(22.dp))
                                        }
                                    }
                                }
                                Surface(
                                    onClick = { onRemoveAttachment(f.localPath) },
                                    shape = TunTunTokens.Radii.Pill,
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(3.dp)
                                        .size(18.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.Rounded.Close,
                                            contentDescription = "Remove attachment",
                                            modifier = Modifier.size(12.dp),
                                            tint = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                }
                            }
                        } else {
                            Surface(
                                shape = TunTunTokens.Radii.Pill,
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = truncateFileName(f.name),
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.widthIn(max = 150.dp),
                                    )
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = "Remove attachment",
                                        modifier = Modifier
                                            .size(14.dp)
                                            .clickable { onRemoveAttachment(f.localPath) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (slashSuggestions.isNotEmpty()) {
                Surface(
                    shape = TunTunTokens.Radii.Card,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                    tonalElevation = 6.dp,
                    shadowElevation = 10.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Column(modifier = Modifier.padding(vertical = 6.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "COMMANDS",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "${slashSuggestions.size} results",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            )
                        }
                        Column(
                            modifier = Modifier
                                .heightIn(max = 268.dp)
                                .verticalScroll(rememberScrollState()),
                        ) {
                            slashSuggestions.forEach { suggestion ->
                                Surface(
                                    onClick = { onSlashPick(suggestion) },
                                    shape = TunTunTokens.Radii.Card,
                                    color = Color.Transparent,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 4.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Surface(
                                            shape = TunTunTokens.Radii.Card,
                                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                            modifier = Modifier.size(34.dp),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = if (suggestion.actionId != null) Icons.Rounded.ChevronRight else Icons.Rounded.Terminal,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                Text(
                                                    text = "/${suggestion.trigger}",
                                                    style = MaterialTheme.typography.labelLarge,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                )
                                                Text(
                                                    text = if (suggestion.actionId != null) "Open" else "Run",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier
                                                        .clip(TunTunTokens.Radii.Pill)
                                                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                                                        .padding(horizontal = 6.dp, vertical = 1.dp),
                                                )
                                            }
                                            if (suggestion.title.isNotBlank()) {
                                                Text(
                                                    text = suggestion.title,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            var showAttachMenu by remember { mutableStateOf(false) }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box {
                    IconButton(
                        onClick = { showAttachMenu = true },
                        modifier = Modifier.size(40.dp),
                    ) {
                        Icon(
                            Icons.Rounded.AttachFile,
                            contentDescription = "Attach Gallery or Files",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    DropdownMenu(
                        expanded = showAttachMenu,
                        onDismissRequest = { showAttachMenu = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text("Gallery (Photos & Videos)") },
                            leadingIcon = { Icon(Icons.Rounded.Image, contentDescription = null) },
                            onClick = {
                                showAttachMenu = false
                                onAttachGallery()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Files & Documents") },
                            leadingIcon = { Icon(Icons.Rounded.FolderOpen, contentDescription = null) },
                            onClick = {
                                showAttachMenu = false
                                onAttachFiles()
                            },
                        )
                    }
                }
                OutlinedTextField(
                    value = value,
                    onValueChange = onValueChange,
                    textStyle = MaterialTheme.typography.bodyMedium,
                    placeholder = {
                        Text(
                            "Message ${activeAgent.displayName}...",
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    maxLines = 4,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { if (enabled) onSend() }),
                    shape = TunTunTokens.Radii.Input,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(focusRequester),
                )
                val infiniteTransition = rememberInfiniteTransition(label = "mic_pulse")
                val pulsePhase by infiniteTransition.animateFloat(
                    initialValue = 0.85f,
                    targetValue = 1.25f,
                    animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
                    label = "mic_ring",
                )
                val smoothRms by animateFloatAsState(targetValue = voiceRms, label = "mic_rms")
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(44.dp),
                ) {
                    if (isVoiceListening) {
                        val ringColor = MaterialTheme.colorScheme.primary
                        Canvas(modifier = Modifier.size(44.dp)) {
                            val r = (size.minDimension / 2f) * (0.72f + smoothRms * 0.28f) * pulsePhase.coerceAtMost(1.15f)
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(ringColor.copy(alpha = 0.42f), ringColor.copy(alpha = 0f)),
                                ),
                                radius = r,
                            )
                        }
                    }
                    IconButton(
                        onClick = onMicClick,
                        enabled = !isRunning,
                        modifier = Modifier.size(40.dp),
                    ) {
                        Icon(
                            imageVector = if (isVoiceListening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                            contentDescription = if (isVoiceListening) "Stop listening" else "Voice input",
                            tint = if (isVoiceListening) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                val showStop = isRunning && !enabled
                Surface(
                    onClick = if (showStop) onStop else onSend,
                    enabled = showStop || enabled,
                    shape = TunTunTokens.Radii.Pill,
                    color = when {
                        showStop -> MaterialTheme.colorScheme.error.copy(alpha = 0.18f)
                        enabled -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.surfaceVariant
                    },
                    modifier = Modifier.size(44.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (showStop) Icons.Rounded.Stop else Icons.Rounded.ArrowUpward,
                            contentDescription = if (showStop) "Stop" else "Send",
                            tint = when {
                                showStop -> MaterialTheme.colorScheme.error
                                enabled -> MaterialTheme.colorScheme.onPrimary
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RunErrorCard(
    message: String,
    canRetry: Boolean,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
) {
    Surface(
        shape = TunTunTokens.Radii.Card,
        color = MaterialTheme.colorScheme.error.copy(alpha = 0.10f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = "Reply interrupted",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.error,
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (canRetry) {
                Surface(
                    onClick = onRetry,
                    shape = TunTunTokens.Radii.Pill,
                    color = MaterialTheme.colorScheme.error,
                ) {
                    Text(
                        text = "Retry",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onError,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }
            IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = "Dismiss error",
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MessageBubble(
    msg: ChatMessage,
    isSpeaking: Boolean = false,
    onSpeakToggle: (() -> Unit)? = null,
    onCopy: () -> Unit = {},
    onEdit: (() -> Unit)? = null,
    onRegenerate: (() -> Unit)? = null,
    onBreakChat: (() -> Unit)? = null,
) {
    var copied by remember { mutableStateOf(false) }
    var showUserActions by remember(msg.id) { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1400)
            copied = false
        }
    }
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (msg.isUser) Alignment.End else Alignment.Start,
    ) {
        if (!msg.isUser && msg.segments.isNotEmpty()) {
            if (!msg.imagePath.isNullOrBlank()) {
                val bmp = remember(msg.imagePath) { decodeSampledBitmap(msg.imagePath) }
                if (bmp != null) {
                    Image(
                        bitmap = bmp,
                        contentDescription = msg.text,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp)
                            .clip(TunTunTokens.Radii.Card),
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                }
            }
            msg.segments.forEachIndexed { idx, seg ->
                if (idx > 0) Spacer(modifier = Modifier.height(6.dp))
                when (seg) {
                    is ChatSegment.Steps -> AgentStepsCard(steps = seg.steps)
                    is ChatSegment.Text -> TunTunMarkdownText(
                        markdown = seg.text,
                        textColor = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 4.dp),
                        richOpenCodeMode = msg.agent == AgentKind.OPENCODE,
                    )
                }
            }
        } else {
            // Tools that ran before this text stay directly above it (OpenCode order).
            if (!msg.isUser && msg.steps.any { it.phase == 0 }) {
                AgentStepsCard(steps = msg.steps.filter { it.phase == 0 })
                Spacer(modifier = Modifier.height(6.dp))
            }
            if (msg.isUser) {
                Surface(
                    onClick = { showUserActions = !showUserActions },
                    shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomEnd = 6.dp, bottomStart = 20.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)),
                    modifier = Modifier.widthIn(max = 320.dp),
                ) {
                    val userBmp = remember(msg.imagePath) { decodeSampledBitmap(msg.imagePath) }
                    if (userBmp != null) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Image(
                                bitmap = userBmp,
                                contentDescription = "Attached photo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 220.dp)
                                    .clip(TunTunTokens.Radii.Card),
                            )
                            if (msg.text.isNotBlank()) {
                                Text(
                                    text = msg.text,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                                )
                            }
                        }
                    } else {
                        Text(
                            text = msg.text,
                            color = MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                        )
                    }
                }
                val sentAt = formatMessageTime(msg.timestampMs)
                if (sentAt.isNotBlank()) {
                    Text(
                        text = sentAt,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier.padding(top = 3.dp, end = 4.dp),
                    )
                }
            } else if (!msg.imagePath.isNullOrBlank()) {
                val bmp = remember(msg.imagePath) { decodeSampledBitmap(msg.imagePath) }
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (bmp != null) {
                        Image(
                            bitmap = bmp,
                            contentDescription = msg.text,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 260.dp)
                                .clip(TunTunTokens.Radii.Card),
                        )
                    }
                    if (msg.text.isNotBlank()) {
                        TunTunMarkdownText(
                            markdown = msg.text,
                            textColor = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 2.dp),
                            richOpenCodeMode = msg.agent == AgentKind.OPENCODE,
                        )
                    }
                }
            } else {
                // Messages are always shown in full: the old "Show more / Show less" row was
                // confusing and hid the end of long answers under a card.
                TunTunMarkdownText(
                    markdown = msg.text,
                    textColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 4.dp),
                    richOpenCodeMode = msg.agent == AgentKind.OPENCODE,
                )
            }
            // Commands started after this text form a new group below it.
            if (!msg.isUser && msg.steps.any { it.phase == 1 }) {
                Spacer(modifier = Modifier.height(6.dp))
                AgentStepsCard(steps = msg.steps.filter { it.phase == 1 })
            }
        }
        if (!msg.isUser && msg.attachmentPaths.isNotEmpty()) {
            Spacer(modifier = Modifier.height(6.dp))
            Column(
                modifier = Modifier.widthIn(max = 320.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                msg.attachmentPaths.forEach { filePath ->
                    GeneratedFileActionCard(filePath = filePath)
                }
            }
        }
        FlowRow(
            modifier = Modifier.padding(top = 4.dp, start = 4.dp, end = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (msg.isUser) {
                AnimatedVisibility(visible = showUserActions && onEdit != null) {
                    Row(
                        modifier = Modifier
                            .clickable {
                                showUserActions = false
                                onEdit?.invoke()
                            }
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.Edit, contentDescription = "Edit", modifier = Modifier.size(13.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Edit", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else {
                Row(
                    modifier = Modifier.clickable {
                        onCopy()
                        copied = true
                    }.padding(horizontal = 4.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy", modifier = Modifier.size(13.dp), tint = if (copied) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = if (copied) "Copied" else "Copy",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (copied) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (onSpeakToggle != null) {
                    Row(
                        modifier = Modifier.clickable { onSpeakToggle() }.padding(horizontal = 4.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = if (isSpeaking) Icons.Rounded.Stop else Icons.Rounded.VolumeUp,
                            contentDescription = if (isSpeaking) "Stop audio" else "Listen",
                            modifier = Modifier.size(13.dp),
                            tint = if (isSpeaking) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = if (isSpeaking) "Stop" else "Listen",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSpeaking) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (onRegenerate != null) {
                    Row(
                        modifier = Modifier.clickable { onRegenerate() }.padding(horizontal = 4.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Regenerate", modifier = Modifier.size(13.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Retry", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (onBreakChat != null) {
                    Row(
                        modifier = Modifier.clickable { onBreakChat() }.padding(horizontal = 4.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "New chat", modifier = Modifier.size(13.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("New chat", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        if (!msg.isUser) {
            val repliedAt = formatMessageTime(msg.timestampMs)
            if (repliedAt.isNotBlank()) {
                Text(
                    text = repliedAt,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.padding(start = 6.dp, top = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun ImageGenerationProgressCard(percent: Int, status: String) {
    val infiniteTransition = rememberInfiniteTransition(label = "img_shimmer")
    val shimmerAlpha by infiniteTransition.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.75f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "shimmer_alpha",
    )
    Surface(
        shape = TunTunTokens.Radii.Card,
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = shimmerAlpha)),
        modifier = Modifier.widthIn(max = 300.dp).fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
                    .clip(TunTunTokens.Radii.Card)
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.14f * shimmerAlpha),
                                MaterialTheme.colorScheme.secondary.copy(alpha = 0.22f * shimmerAlpha),
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.18f * shimmerAlpha),
                            )
                        )
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "$percent%",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = status,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            LinearProgressIndicator(
                progress = { (percent / 100f).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(5.dp).clip(TunTunTokens.Radii.Pill),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surface,
            )
        }
    }
}

/** A tiny hand-drawn robot that blinks and bobs while tools are running. */
@Composable
private fun WorkingBotIndicator() {
    val transition = rememberInfiniteTransition(label = "working_bot")
    val blink by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1300, delayMillis = 700),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "bot_blink",
    )
    val bob by transition.animateFloat(
        initialValue = -1.5f,
        targetValue = 1.5f,
        animationSpec = infiniteRepeatable(tween(750), RepeatMode.Reverse),
        label = "bot_bob",
    )
    val glow by transition.animateFloat(
        initialValue = 0.10f,
        targetValue = 0.35f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "bot_glow",
    )
    val primary = MaterialTheme.colorScheme.primary
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Canvas(modifier = Modifier.size(28.dp)) {
            val s = size.minDimension
            val cx = s / 2f
            val cy = s / 2f + bob
            drawCircle(color = primary.copy(alpha = glow), radius = s * 0.48f, center = Offset(cx, cy))
            drawLine(
                color = primary,
                start = Offset(cx, cy - s * 0.30f),
                end = Offset(cx, cy - s * 0.43f),
                strokeWidth = s * 0.04f,
            )
            drawCircle(color = primary, radius = s * 0.05f, center = Offset(cx, cy - s * 0.45f))
            drawRoundRect(
                color = primary.copy(alpha = 0.18f),
                topLeft = Offset(s * 0.14f, cy - s * 0.30f),
                size = Size(s * 0.72f, s * 0.60f),
                cornerRadius = CornerRadius(s * 0.20f),
            )
            val eyeHeight = s * 0.055f * (1f - blink * 0.85f)
            drawRoundRect(
                color = primary,
                topLeft = Offset(s * 0.31f, cy - s * 0.07f),
                size = Size(s * 0.10f, eyeHeight),
                cornerRadius = CornerRadius(s * 0.03f),
            )
            drawRoundRect(
                color = primary,
                topLeft = Offset(s * 0.59f, cy - s * 0.07f),
                size = Size(s * 0.10f, eyeHeight),
                cornerRadius = CornerRadius(s * 0.03f),
            )
            drawLine(
                color = primary,
                start = Offset(s * 0.40f, cy + s * 0.10f),
                end = Offset(s * 0.60f, cy + s * 0.10f),
                strokeWidth = s * 0.045f,
            )
        }
        Text(
            text = "Working",
            style = MaterialTheme.typography.labelSmall,
            color = primary,
        )
        repeat(3) { i ->
            val dotAlpha by transition.animateFloat(
                initialValue = 0.2f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(450, delayMillis = i * 150),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "working_dot_$i",
            )
            Box(
                modifier = Modifier
                    .size(4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(primary.copy(alpha = dotAlpha)),
            )
        }
    }
}

/**
 * One parent card for all command/tool cards of a reply. Collapsed by default:
 * tap it to reveal the individual step cards, then tap a step to open its output.
 */
@Composable
private fun AgentStepsCard(steps: List<AgentStep>, isLive: Boolean = false) {
    if (steps.isEmpty()) return
    var expanded by remember { mutableStateOf(false) }
    val anyRunning = steps.any { it.state == TaskStepState.RUNNING }
    val doneCount = steps.count { it.state == TaskStepState.COMPLETED }
    val failedCount = steps.count { it.state == TaskStepState.FAILED }
    val thoughtCount = steps.count {
        it.title.contains("think", ignoreCase = true) || it.title.contains("reason", ignoreCase = true)
    }
    Surface(
        shape = TunTunTokens.Radii.Card,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded },
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (isLive && anyRunning) {
                    WorkingBotIndicator()
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Terminal,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isLive && anyRunning) "Agent actions · running" else "Agent actions",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = buildString {
                            append("${steps.size} step${if (steps.size == 1) "" else "s"}")
                            if (thoughtCount > 0) append(" · $thoughtCount thoughts")
                            if (doneCount > 0) append(" · $doneCount done")
                            if (failedCount > 0) append(" · $failedCount failed")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
            if (expanded) {
                Spacer(modifier = Modifier.height(8.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(modifier = Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    steps.forEach { step -> AgentStepCard(step = step, isLive = isLive) }
                }
            }
        }
    }
}

/**
 * One command/tool step as its own card, placed directly under the message.
 * Steps arrive one by one from the orchestrator, so the list grows live and in
 * order — the same behaviour AntiGem uses for agent tool calls.
 */
@Composable
private fun AgentStepCard(step: AgentStep, isLive: Boolean = false) {
    var expanded by remember(step.id) { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    val stepHaptics = LocalHapticFeedback.current
    Surface(
        shape = TunTunTokens.Radii.Card,
        color = if (step.state == TaskStepState.RUNNING) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.50f)
        },
        border = BorderStroke(
            1.dp,
            if (step.state == TaskStepState.RUNNING) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            },
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded },
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when (step.state) {
                    TaskStepState.RUNNING -> {
                        val pulse = rememberInfiniteTransition(label = "step_pulse_${step.id}")
                        val glow by pulse.animateFloat(
                            initialValue = 0.3f,
                            targetValue = 1f,
                            animationSpec = infiniteRepeatable(tween(600), RepeatMode.Reverse),
                            label = "step_glow",
                        )
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(RoundedCornerShape(50))
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = glow)),
                        )
                        CircularProgressIndicator(
                            modifier = Modifier.size(12.dp),
                            strokeWidth = 1.8.dp,
                        )
                    }
                    TaskStepState.FAILED -> Icon(
                        Icons.Rounded.Close,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(15.dp),
                    )
                    TaskStepState.COMPLETED -> Icon(
                        Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(15.dp),
                    )
                }
                Text(
                    text = step.title,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                if (isLive && step.state == TaskStepState.RUNNING) {
                    Text(
                        text = "live",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
            val diffText = step.diff
            if (expanded && (step.detail.isNotBlank() || !diffText.isNullOrBlank())) {
                if (step.detail.isNotBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = step.detail,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = if ('\n' in step.detail) {
                                androidx.compose.ui.text.font.FontFamily.Monospace
                            } else {
                                androidx.compose.ui.text.font.FontFamily.Default
                            },
                        ),
                        color = if (step.state == TaskStepState.FAILED) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 10,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!diffText.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(8.dp)) {
                            diffText.lines().take(24).forEach { line ->
                                val lineColor = when {
                                    line.startsWith("+") && !line.startsWith("+++") -> Color(0xFF2E7D32)
                                    line.startsWith("-") && !line.startsWith("---") -> Color(0xFFC62828)
                                    line.startsWith("@@") -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                }
                                val bgColor = when {
                                    line.startsWith("+") && !line.startsWith("+++") -> Color(0xFF2E7D32).copy(alpha = 0.12f)
                                    line.startsWith("-") && !line.startsWith("---") -> Color(0xFFC62828).copy(alpha = 0.12f)
                                    else -> Color.Transparent
                                }
                                Text(
                                    text = line,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                                    ),
                                    color = lineColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(bgColor)
                                        .padding(horizontal = 4.dp, vertical = 1.dp),
                                )
                            }
                        }
                    }
                }
                TextButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(step.diff?.takeIf { it.isNotBlank() } ?: step.detail))
                        stepHaptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    },
                ) {
                    Text(
                        text = if (!step.diff.isNullOrBlank()) "Copy diff" else "Copy output",
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun ManusTaskTimelineCard(steps: List<AgentStep>, initiallyExpanded: Boolean, isLive: Boolean = false) {
    var expanded by remember { mutableStateOf(initiallyExpanded) }
    val latest = steps.lastOrNull()
    val latestKey = "${latest?.title.orEmpty()} ${latest?.detail.orEmpty()}".lowercase()
    val statusLabel = when {
        listOf("think", "reason").any { latestKey.contains(it) } ->
            if (isLive) "Thinking..." else "Thought process"
        listOf("read", "glob", "grep", "list", "inspect").any { latestKey.contains(it) } ->
            if (isLive) "Analyzing..." else "Analyzed files"
        listOf("edit", "write", "patch", "create").any { latestKey.contains(it) } ->
            if (isLive) "Editing..." else "Edited files"
        listOf("bash", "shell", "command", "exec", "run").any { latestKey.contains(it) } ->
            if (isLive) "Running command..." else "Executed commands"
        listOf("fetch", "search", "obscura", "web", "http").any { latestKey.contains(it) } ->
            if (isLive) "Browsing..." else "Researched web"
        else -> if (isLive) "Working..." else "Completed actions"
    }
    Surface(
        shape = TunTunTokens.Radii.Card,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded },
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (isLive) {
                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                }
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f),
                )
                Icon(Icons.Rounded.ExpandMore, contentDescription = null, modifier = Modifier.size(18.dp))
            }
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(animationSpec = TunTunTokens.Motion.snappySpring()),
                exit = shrinkVertically(animationSpec = TunTunTokens.Motion.snappySpring()),
            ) {
                Column(modifier = Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    steps.forEach { step ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                            when (step.state) {
                                TaskStepState.RUNNING -> {
                                    CircularProgressIndicator(
                                        modifier = Modifier.padding(top = 3.dp).size(12.dp),
                                        strokeWidth = 1.8.dp,
                                    )
                                }
                                TaskStepState.FAILED -> {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.padding(top = 2.dp).size(14.dp),
                                    )
                                }
                                TaskStepState.COMPLETED -> {
                                    Icon(
                                        Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(top = 2.dp).size(14.dp),
                                    )
                                }
                            }
                            Column {
                                Text(step.title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = step.detail,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = if ('\n' in step.detail) androidx.compose.ui.text.font.FontFamily.Monospace else androidx.compose.ui.text.font.FontFamily.Default,
                                    ),
                                    color = if (step.state == TaskStepState.FAILED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 8,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyWorkspaceState(
    activeAgent: AgentKind = AgentKind.OPENCODE,
    activeAgentName: String = AgentKind.OPENCODE.displayName,
    bridgeAuthStatus: BridgeAuthStatus? = null,
    authChecking: Boolean = false,
    signInBusy: Boolean = false,
    installProgress: Float = 0f,
    signInStatusText: String = "",
    onInstallCli: () -> Unit = {},
    onDirectSignIn: () -> Unit = {},
    showSetupBanner: Boolean,
    linuxState: ModuleInstallState,
    openCodeState: ModuleInstallState,
    onInstallLinux: () -> Unit,
    onInstallOpenCode: () -> Unit,
    onOpenSetup: () -> Unit,
    onAttachMedia: () -> Unit,
    onQuickPrompt: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.Start,
    ) {
        if (activeAgent.supportsLocalBridgeOAuth() && !authChecking && bridgeAuthStatus != null && !bridgeAuthStatus.signedIn) {
            Surface(
                shape = TunTunTokens.Radii.Card,
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = when {
                            bridgeAuthStatus.signedIn -> "$activeAgentName Signed In"
                            bridgeAuthStatus.cliInstalled -> "Sign in to $activeAgentName"
                            else -> "Install $activeAgentName CLI"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = when {
                            signInStatusText.isNotBlank() -> signInStatusText
                            bridgeAuthStatus.signedIn && bridgeAuthStatus.accountEmail.isNotBlank() ->
                                "Signed in as ${bridgeAuthStatus.accountEmail}. Type a message below to start."
                            bridgeAuthStatus.signedIn ->
                                "Signed in and ready. Type a message below to start."
                            bridgeAuthStatus.cliInstalled ->
                                "CLI installed. Tap Sign in to open Chrome, pick your Gmail account in 1 tap, and return to TunTun."
                            else ->
                                "Install $activeAgentName CLI first to enable 1-click Sign in and native TunTun chat."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (signInBusy && !bridgeAuthStatus.cliInstalled && installProgress > 0f) {
                        androidx.compose.material3.LinearProgressIndicator(
                            progress = { installProgress.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(6.dp),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    } else if (signInBusy) {
                        androidx.compose.material3.LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth().height(4.dp),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    androidx.compose.material3.Button(
                        onClick = {
                            if (!bridgeAuthStatus.cliInstalled) onInstallCli() else onDirectSignIn()
                        },
                        enabled = !signInBusy,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (signInBusy) {
                            androidx.compose.material3.CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                            Spacer(Modifier.size(8.dp))
                        }
                        Text(
                            text = when {
                                signInBusy && !bridgeAuthStatus.cliInstalled ->
                                    "Installing... ${(installProgress * 100).toInt()}%"
                                signInBusy -> "Opening Chrome..."
                                !bridgeAuthStatus.cliInstalled -> "Install $activeAgentName"
                                bridgeAuthStatus.signedIn -> "Switch Account"
                                else -> "Sign in"
                            },
                            maxLines = 1,
                        )
                    }
                }
            }
            return@Column
        }

        Surface(
            shape = TunTunTokens.Radii.Pill,
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
        ) {
            Text(
                text = "TunTun · $activeAgentName",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
            )
        }
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = "What would you like to build?",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Ask anything, attach files or media, or pick a quick action below.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(22.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            StartActionCard(
                icon = Icons.Rounded.Code,
                title = "Write Code",
                subtitle = "Scripts, APIs & clean UI",
                onClick = { onQuickPrompt("Write a clean Python script to parse JSON logs") },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            StartActionCard(
                icon = Icons.Rounded.AttachFile,
                title = "Analyze Media",
                subtitle = "Images, videos & docs",
                onClick = onAttachMedia,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            StartActionCard(
                icon = Icons.Rounded.BugReport,
                title = "Debug & Fix",
                subtitle = "Trace errors & crashes",
                onClick = { onQuickPrompt("Help me debug a Kotlin Coroutines crash") },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            StartActionCard(
                icon = Icons.Rounded.Terminal,
                title = "Workspace",
                subtitle = "Inspect project files",
                onClick = { onQuickPrompt("Explain how this workspace is structured") },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }

        if (showSetupBanner) {
            Spacer(modifier = Modifier.height(16.dp))
            val linuxReady = linuxState is ModuleInstallState.Installed
            val activeState = if (!linuxReady) linuxState else openCodeState
            val isInstalling = activeState is ModuleInstallState.Downloading || activeState is ModuleInstallState.Installing
            val isFailed = activeState is ModuleInstallState.Failed
            val stepTitle = when {
                !linuxReady && isInstalling -> "Installing Linux Environment..."
                !linuxReady && isFailed -> "Retry Linux Environment"
                !linuxReady -> "1. Install Linux Environment"
                isInstalling -> "Installing OpenCode..."
                isFailed -> "Retry OpenCode Install"
                else -> "2. Install OpenCode"
            }
            val stepSubtitle = when (activeState) {
                is ModuleInstallState.Downloading -> "${(activeState.progress * 100).toInt()}% · Downloading..."
                is ModuleInstallState.Installing -> "Extracting & configuring..."
                is ModuleInstallState.Failed -> activeState.reason
                else -> if (!linuxReady) {
                    "Required isolated sandbox runtime (~first-time setup)"
                } else {
                    "Linux is ready — tap to install OpenCode AI engine"
                }
            }
            Surface(
                onClick = {
                    if (!isInstalling) {
                        if (!linuxReady) onInstallLinux() else onInstallOpenCode()
                    }
                },
                shape = TunTunTokens.Radii.Card,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.50f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(stepTitle, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                            Text(
                                text = stepSubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Surface(
                            shape = TunTunTokens.Radii.Pill,
                            color = MaterialTheme.colorScheme.primary,
                        ) {
                            Text(
                                text = if (isInstalling) "Installing" else "Install",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                    if (activeState is ModuleInstallState.Downloading) {
                        LinearProgressIndicator(
                            progress = { activeState.progress.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(4.dp).clip(TunTunTokens.Radii.Pill),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surface,
                        )
                    } else if (activeState is ModuleInstallState.Installing) {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth().height(4.dp).clip(TunTunTokens.Radii.Pill),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surface,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StartActionCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = TunTunTokens.Radii.Card,
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                )
            }
        }
    }
}

@Composable
internal fun ModuleStateBadge(
    info: ManagedModuleInfo,
    onAction: () -> Unit,
) {
    val state = info.state
    ModuleInstallAction(
        isInstalled = state is ModuleInstallState.Installed,
        isDownloading = state is ModuleInstallState.Downloading,
        downloadProgress = (state as? ModuleInstallState.Downloading)?.progress ?: 0f,
        isInstalling = state is ModuleInstallState.Installing,
        updateAvailable = (state as? ModuleInstallState.Installed)?.updateVersion != null,
        onInstallOrUpdate = onAction,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TunTunControlSheet(
    activeAgent: AgentKind,
    activeCustomAgent: CustomAgentProfile?,
    selectedModel: ModelOption?,
    reasoningLevel: String,
    agentMode: String,
    customAgents: List<CustomAgentProfile>,
    sessions: List<ChatSessionSummary>,
    currentSessionId: String,
    commands: List<OpenCodeCommand>,
    commandsLoading: Boolean,
    hasVariants: Boolean,
    onDismiss: () -> Unit,
    onPaletteAction: (String) -> Unit,
    onOpenModels: () -> Unit,
    onToggleMode: () -> Unit,
    onSelectReasoning: (String) -> Unit,
    onSwitchAgent: (AgentKind, CustomAgentProfile?) -> Unit,
    onNewChat: () -> Unit,
    onOpenSession: (ChatSessionSummary) -> Unit,
    onOpenSettings: () -> Unit,
    onPickCommand: (OpenCodeCommand) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var searchQuery by remember { mutableStateOf("") }
    val query = searchQuery.trim()

    val modelLabel = when {
        activeCustomAgent != null -> selectedModel
            ?.takeIf { it.providerId == "custom:${activeCustomAgent.id}" }
            ?.displayName
            ?: activeCustomAgent.defaultModel.ifBlank { activeCustomAgent.displayName }
        else -> selectedModel?.takeIf { it.providerId == activeAgent.id || !it.providerId.startsWith("custom:") }?.displayName
            ?: "${activeAgent.displayName} (Default)"
    }
    val reasoningOptions = when {
        selectedModel?.variants?.isNotEmpty() == true -> listOf("Auto") + selectedModel.variants
        selectedModel?.supportsReasoning == true -> listOf("Auto", "Low", "Medium", "High")
        else -> emptyList()
    }
    val filteredSessions = remember(sessions, query) {
        if (query.isEmpty()) sessions else sessions.filter { it.title.contains(query, ignoreCase = true) }
    }
    val filteredCommands = remember(commands, query) {
        if (query.isEmpty()) commands else commands.filter {
            it.name.contains(query, ignoreCase = true) || it.description.contains(query, ignoreCase = true)
        }
    }
    val showCommands = activeCustomAgent == null && activeAgent == AgentKind.OPENCODE
    val paletteActions = remember(hasVariants) { openCodePaletteActions(hasVariants) }
    val filteredPalette = remember(paletteActions, query) {
        if (query.isEmpty()) {
            paletteActions
        } else {
            paletteActions.filter {
                it.title.contains(query, ignoreCase = true) || it.category.contains(query, ignoreCase = true)
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = TunTunTokens.Radii.SheetTop,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 640.dp)
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "OpenCode",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Commands, models, mode and chats",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Surface(
                    shape = TunTunTokens.Radii.Pill,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                ) {
                    Text(
                        text = if (agentMode == "plan") "Plan mode" else "Build mode",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search chats and commands") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear search", modifier = Modifier.size(16.dp))
                        }
                    }
                },
                singleLine = true,
                shape = TunTunTokens.Radii.Card,
                modifier = Modifier.fillMaxWidth(),
            )

            if (filteredPalette.isEmpty()) {
                Text(
                    text = "No actions match \"$query\"",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                filteredPalette.groupBy { it.category }.forEach { (category, actions) ->
                    ControlMenuLabel(category)
                    actions.forEach { action ->
                        Surface(
                            onClick = { onPaletteAction(action.id) },
                            shape = TunTunTokens.Radii.Card,
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Spacer(Modifier.size(10.dp))
                                Text(
                                    text = action.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (action.slash != null) {
                                    Text(
                                        text = "/${action.slash}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            ControlMenuLabel("Model")
            Surface(
                onClick = onOpenModels,
                shape = TunTunTokens.Radii.Card,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Hub, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.size(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = modelLabel,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${activeAgent.displayName} · $reasoningLevel",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(Icons.Rounded.ChevronRight, contentDescription = "Choose model", modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            ControlMenuLabel("Mode")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ControlMenuPill("Build", agentMode == "build") { if (agentMode != "build") onToggleMode() }
                ControlMenuPill("Plan", agentMode == "plan") { if (agentMode != "plan") onToggleMode() }
            }

            if (reasoningOptions.size > 1) {
                ControlMenuLabel("Reasoning")
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    reasoningOptions.forEach { option ->
                        ControlMenuPill(option, reasoningLevel == option) {
                            if (reasoningLevel != option) onSelectReasoning(option)
                        }
                    }
                }
            }

            ControlMenuLabel("Agents")
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AgentKind.entries.filter { it != AgentKind.CUSTOM }.forEach { kind ->
                    val selected = activeCustomAgent == null && activeAgent == kind
                    ControlMenuPill(kind.displayName, selected) {
                        if (!selected) onSwitchAgent(kind, null)
                    }
                }
                customAgents.forEach { custom ->
                    val selected = activeCustomAgent?.id == custom.id
                    ControlMenuPill(custom.displayName, selected) {
                        if (!selected) onSwitchAgent(AgentKind.CUSTOM, custom)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                ControlMenuLabel("Chats")
                TextButton(onClick = onNewChat) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(4.dp))
                    Text("New")
                }
            }
            if (filteredSessions.isEmpty()) {
                Text(
                    text = if (query.isEmpty()) "No saved chats yet" else "No chats match \"$query\"",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                filteredSessions.take(10).forEach { session ->
                    val isCurrent = session.id == currentSessionId
                    Surface(
                        onClick = { onOpenSession(session) },
                        shape = TunTunTokens.Radii.Card,
                        color = if (isCurrent) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                        border = BorderStroke(1.dp, if (isCurrent) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = if (isCurrent) Icons.Rounded.CheckCircle else Icons.Rounded.ChatBubbleOutline,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.size(10.dp))
                            Text(
                                text = session.title,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            if (showCommands) {
                ControlMenuLabel("Commands")
                if (commandsLoading) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                } else if (filteredCommands.isEmpty()) {
                    Text(
                        text = if (query.isEmpty()) "No commands available" else "No commands match \"$query\"",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    filteredCommands.take(12).forEach { command ->
                        Surface(
                            onClick = { onPickCommand(command) },
                            shape = TunTunTokens.Radii.Card,
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Terminal,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Spacer(Modifier.size(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "/${command.name}",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    if (command.description.isNotBlank()) {
                                        Text(
                                            text = command.description,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Surface(
                onClick = onOpenSettings,
                shape = TunTunTokens.Radii.Card,
                color = Color.Transparent,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.size(10.dp))
                    Text(
                        text = "Settings",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(Icons.Rounded.ChevronRight, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun ControlMenuLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontWeight = FontWeight.SemiBold,
    )
}

@Composable
private fun ControlMenuPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = TunTunTokens.Radii.Pill,
        color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(
            1.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        ),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModelPickerSheet(
    models: List<ModelOption>,
    integrations: List<OpenCodeIntegration>,
    accountAgent: AgentKind? = null,
    isLoading: Boolean,
    selected: ModelOption?,
    reasoningLevel: String,
    onSelectReasoning: (String) -> Unit,
    onSelect: (ModelOption?, Boolean) -> Unit,
    onConnectProviderKey: suspend (String, String) -> Result<Unit>,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var activeTab by remember { mutableStateOf(0) } // 0 = Models, 1 = Providers (300+)
    var searchQuery by remember { mutableStateOf("") }
    var inspectingModel by remember { mutableStateOf<ModelOption?>(null) }
    var connectingProvider by remember { mutableStateOf<OpenCodeIntegration?>(null) }
    var apiKeyInput by remember { mutableStateOf("") }
    var connectError by remember { mutableStateOf<String?>(null) }
    var connectingBusy by remember { mutableStateOf(false) }
    val sheetScope = rememberCoroutineScope()

    val pickerContext = LocalContext.current
    var pickerAccounts by remember(accountAgent) { mutableStateOf<List<String>>(emptyList()) }
    var pickerActiveAccount by remember(accountAgent) { mutableStateOf("") }
    var pickerAccountStatus by remember(accountAgent) { mutableStateOf<String?>(null) }
    var pickerAccountBusy by remember { mutableStateOf(false) }

    suspend fun refreshPickerAccounts() {
        if (accountAgent == null) return
        val st = fetchBridgeAuthStatus(pickerContext, accountAgent)
        pickerActiveAccount = st.accountEmail
        if (st.accountEmail.isNotBlank()) saveBridgeAccount(pickerContext, accountAgent)
        pickerAccounts = fetchBridgeAccounts(pickerContext, accountAgent)
    }

    LaunchedEffect(accountAgent) {
        refreshPickerAccounts()
    }
    val pickerPrefs = remember(pickerContext) {
        pickerContext.getSharedPreferences("onecore_ui", android.content.Context.MODE_PRIVATE)
    }
    fun modelKey(m: ModelOption): String = "${m.providerId}/${m.modelId}"
    var favoriteKeys by remember {
        mutableStateOf<Set<String>>(
            pickerPrefs.getStringSet("favorite_models", emptySet())?.toSet() ?: emptySet()
        )
    }
    var recentKeys by remember {
        mutableStateOf(
            pickerPrefs.getString("recent_models", "").orEmpty()
                .split(",")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
        )
    }
    fun rememberRecent(m: ModelOption) {
        val key = modelKey(m)
        val updated = (listOf(key) + recentKeys.filter { it != key }).take(6)
        recentKeys = updated
        pickerPrefs.edit().putString("recent_models", updated.joinToString(",")).apply()
    }
    fun toggleFavorite(m: ModelOption) {
        val key = modelKey(m)
        val updated = if (key in favoriteKeys) favoriteKeys - key else favoriteKeys + key
        favoriteKeys = updated
        pickerPrefs.edit().putStringSet("favorite_models", updated).apply()
    }
    val recentModels = remember(models, recentKeys) {
        recentKeys.mapNotNull { key -> models.firstOrNull { modelKey(it) == key } }
    }
    val favoriteModels = remember(models, favoriteKeys) {
        models.filter { modelKey(it) in favoriteKeys }
    }

    val filteredModels = remember(models, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) models else models.filter {
            it.displayName.contains(q, ignoreCase = true) || it.providerId.contains(q, ignoreCase = true)
        }
    }
    val displayedModels = remember(filteredModels, favoriteKeys) {
        filteredModels.sortedByDescending { modelKey(it) in favoriteKeys }
    }
    val filteredProviders = remember(integrations, searchQuery) {
        val q = searchQuery.trim()
        val aliases = mapOf(
            "openai" to listOf("gpt", "chatgpt"),
            "anthropic" to listOf("claude"),
            "google" to listOf("gemini", "palm", "vertex"),
            "xai" to listOf("grok"),
            "meta" to listOf("llama"),
            "mistral" to listOf("mistral"),
            "deepseek" to listOf("deepseek", "r1"),
            "groq" to listOf("groq", "llama"),
        )
        val base = if (q.isEmpty()) {
            integrations
        } else {
            integrations.filter { p ->
                p.name.contains(q, ignoreCase = true) ||
                    p.id.contains(q, ignoreCase = true) ||
                    aliases.any { (key, words) ->
                        (p.id.contains(key, ignoreCase = true) || p.name.contains(key, ignoreCase = true)) &&
                            words.any { it.contains(q, ignoreCase = true) }
                    }
            }
        }
        base.sortedWith(
            compareByDescending<OpenCodeIntegration> { it.isConnected }
                .thenBy { it.name.lowercase() }
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = TunTunTokens.Radii.SheetTop,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val subModel = inspectingModel
            if (subModel != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        onClick = { inspectingModel = null },
                        shape = TunTunTokens.Radii.Pill,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ArrowBackIosNew,
                                contentDescription = "Back",
                                modifier = Modifier.size(14.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = "Models",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                    Text(
                        text = subModel.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                    Surface(
                        onClick = onDismiss,
                        shape = TunTunTokens.Radii.Pill,
                        color = MaterialTheme.colorScheme.primary,
                    ) {
                        Text(
                            text = "Done",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        )
                    }
                }

                Text(
                    text = "THINKING LEVEL",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                )

                val subLevels = if (subModel.variants.isNotEmpty()) {
                    listOf("Auto") + subModel.variants
                } else {
                    listOf("Auto", "Low", "Medium", "High")
                }
                val isCurrentModel = selected?.modelId == subModel.modelId && selected.providerId == subModel.providerId
                val activeLevel = if (isCurrentModel && reasoningLevel in subLevels) reasoningLevel else "Auto"

                Surface(
                    shape = TunTunTokens.Radii.Card,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        subLevels.forEachIndexed { idx, level ->
                            val isLevelActive = level == activeLevel
                            val subtitle = when (level.lowercase()) {
                                "auto" -> "Recommended default for ${subModel.displayName}"
                                "low" -> "Fastest response with light reasoning"
                                "medium" -> "Balanced speed and reasoning depth"
                                "high" -> "Maximum reasoning depth"
                                else -> "${subModel.displayName} $level mode"
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onSelectReasoning(level)
                                        rememberRecent(subModel)
                                        onSelect(subModel, true)
                                    }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = level,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (isLevelActive) FontWeight.SemiBold else FontWeight.Medium,
                                        color = if (isLevelActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (isLevelActive) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = "Selected",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                            if (idx < subLevels.lastIndex) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            }
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Models & Thinking Level", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Surface(
                        onClick = onDismiss,
                        shape = TunTunTokens.Radii.Pill,
                        color = MaterialTheme.colorScheme.primary,
                    ) {
                        Text(
                            text = "Done",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val secondTabLabel = if (accountAgent != null) {
                        "Accounts (${pickerAccounts.size})"
                    } else {
                        "Providers (${integrations.size})"
                    }
                    listOf("Models (${models.size})", secondTabLabel).forEachIndexed { idx, label ->
                        val active = activeTab == idx
                        Surface(
                            onClick = { activeTab = idx },
                            shape = TunTunTokens.Radii.Pill,
                            color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                modifier = Modifier.padding(vertical = 9.dp),
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = {
                        Text(
                            when {
                                activeTab == 0 -> "Search models..."
                                accountAgent != null -> "Search accounts..."
                                else -> "Search providers..."
                            }
                        )
                    },
                    singleLine = true,
                    shape = TunTunTokens.Radii.Input,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    },
                    trailingIcon = if (searchQuery.isNotEmpty()) {
                        {
                            IconButton(onClick = { searchQuery = "" }, modifier = Modifier.size(36.dp)) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Clear search",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    } else {
                        null
                    },
                    modifier = Modifier.fillMaxWidth(),
                )

                if (activeTab == 0 && searchQuery.isBlank() && (favoriteModels.isNotEmpty() || recentModels.isNotEmpty())) {
                    val quickPicks = (favoriteModels + recentModels).distinctBy { modelKey(it) }.take(10)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "QUICK PICKS",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 4.dp),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            quickPicks.forEach { m ->
                                val isFav = modelKey(m) in favoriteKeys
                                Surface(
                                    onClick = {
                                        rememberRecent(m)
                                        onSelect(m, true)
                                    },
                                    shape = TunTunTokens.Radii.Pill,
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.24f)),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        if (isFav) {
                                            Icon(
                                                imageVector = Icons.Rounded.Star,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(14.dp),
                                            )
                                        }
                                        Text(
                                            text = m.displayName,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.widthIn(max = 150.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

            connectingProvider?.let { target ->
                Surface(
                    shape = TunTunTokens.Radii.Card,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Connect ${target.name}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        OutlinedTextField(
                            value = apiKeyInput,
                            onValueChange = { apiKeyInput = it },
                            placeholder = { Text("Paste ${target.name} API key") },
                            singleLine = true,
                            shape = TunTunTokens.Radii.Input,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (connectError != null) {
                            Text(connectError.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    connectingProvider = null
                                    apiKeyInput = ""
                                    connectError = null
                                },
                                shape = TunTunTokens.Radii.Pill,
                            ) { Text("Cancel") }
                            Surface(
                                onClick = {
                                    if (apiKeyInput.isNotBlank() && !connectingBusy) {
                                        connectingBusy = true
                                        connectError = null
                                        sheetScope.launch {
                                            val res = onConnectProviderKey(target.id, apiKeyInput)
                                            connectingBusy = false
                                            if (res.isSuccess) {
                                                connectingProvider = null
                                                apiKeyInput = ""
                                                activeTab = 0
                                            } else {
                                                connectError = res.exceptionOrNull()?.message ?: "Failed to connect key"
                                            }
                                        }
                                    }
                                },
                                shape = TunTunTokens.Radii.Pill,
                                color = MaterialTheme.colorScheme.primary,
                            ) {
                                Text(
                                    text = if (connectingBusy) "Saving..." else "Save Key",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                )
                            }
                        }
                    }
                }
            }

            if (isLoading && models.isEmpty() && integrations.isEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Text(
                        text = "Loading models & providers from OpenCode...",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else if (activeTab == 0) {
                if (filteredModels.isEmpty()) {
                    Text(
                        text = if (models.isEmpty()) "No models loaded yet. Tap Retry or connect a provider." else "No matching models.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(onClick = onRetry, shape = TunTunTokens.Radii.Pill) {
                        Text("Retry")
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().height(300.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(displayedModels, key = { "${it.providerId}/${it.modelId}" }) { m ->
                            val isSel = selected?.modelId == m.modelId && selected.providerId == m.providerId
                            val hasLevels = m.variants.isNotEmpty() || m.supportsReasoning
                            Surface(
                                onClick = {
                                    if (hasLevels) {
                                        inspectingModel = m
                                    } else {
                                        rememberRecent(m)
                                        onSelect(m, true)
                                    }
                                },
                                shape = TunTunTokens.Radii.Card,
                                color = if (isSel) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant,
                                border = BorderStroke(1.dp, if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(m.displayName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                        Text(m.providerId, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        IconButton(
                                            onClick = { toggleFavorite(m) },
                                            modifier = Modifier.size(30.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Star,
                                                contentDescription = if (modelKey(m) in favoriteKeys) "Remove favorite" else "Favorite model",
                                                tint = if (modelKey(m) in favoriteKeys) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                        if (isSel) {
                                            Surface(shape = TunTunTokens.Radii.Pill, color = MaterialTheme.colorScheme.primary) {
                                                Text(
                                                    text = reasoningLevel,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onPrimary,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                )
                                            }
                                        }
                                        if (m.supportsReasoning && !isSel) {
                                            Surface(shape = TunTunTokens.Radii.Pill, color = MaterialTheme.colorScheme.surface) {
                                                Text(
                                                    text = "Thinking",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                )
                                            }
                                        }
                                        if (m.isFree) {
                                            Surface(shape = TunTunTokens.Radii.Pill, color = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)) {
                                                Text(
                                                    text = "Free",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                )
                                            }
                                        }
                                        if (hasLevels) {
                                            Icon(
                                                imageVector = Icons.Rounded.ChevronRight,
                                                contentDescription = "Choose thinking level",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (accountAgent != null) {
                val filteredAccounts = remember(pickerAccounts, searchQuery) {
                    val q = searchQuery.trim().lowercase()
                    if (q.isEmpty()) pickerAccounts else pickerAccounts.filter { it.lowercase().contains(q) }
                }
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (pickerAccountStatus != null) {
                        Text(
                            text = pickerAccountStatus.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = {
                                if (!pickerAccountBusy) {
                                    pickerAccountBusy = true
                                    sheetScope.launch {
                                        if (pickerActiveAccount.isNotBlank()) {
                                            saveBridgeAccount(pickerContext, accountAgent)
                                            clearBridgeAccount(pickerContext, accountAgent)
                                        }
                                        launchDirectBrowserSignIn(pickerContext, accountAgent) { pickerAccountStatus = it }
                                        refreshPickerAccounts()
                                        pickerAccountBusy = false
                                    }
                                }
                            },
                            enabled = !pickerAccountBusy,
                            modifier = Modifier.weight(1f),
                        ) { Text(if (pickerAccountBusy) "Working..." else "+ Add Account") }
                        if (pickerActiveAccount.isNotBlank()) {
                            OutlinedButton(
                                onClick = {
                                    if (!pickerAccountBusy) {
                                        pickerAccountBusy = true
                                        sheetScope.launch {
                                            clearBridgeAccount(pickerContext, accountAgent)
                                            pickerAccountStatus = "Logged out"
                                            refreshPickerAccounts()
                                            pickerAccountBusy = false
                                        }
                                    }
                                },
                                enabled = !pickerAccountBusy,
                            ) { Text("Logout") }
                        }
                    }
                    if (filteredAccounts.isEmpty()) {
                        Text(
                            text = "No saved accounts yet. Tap + Add Account to sign in.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 12.dp),
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 120.dp, max = 340.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            items(filteredAccounts.size, key = { filteredAccounts[it] }) { idx ->
                                val acct = filteredAccounts[idx]
                                val isCurrent = acct.equals(pickerActiveAccount, ignoreCase = true)
                                Surface(
                                    onClick = {
                                        if (!isCurrent && !pickerAccountBusy) {
                                            pickerAccountBusy = true
                                            sheetScope.launch {
                                                val ok = switchBridgeAccount(pickerContext, accountAgent, acct)
                                                pickerAccountStatus = if (ok) "Switched to $acct" else "Could not switch to $acct"
                                                refreshPickerAccounts()
                                                pickerAccountBusy = false
                                            }
                                        }
                                    },
                                    shape = TunTunTokens.Radii.Card,
                                    color = if (isCurrent) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant,
                                    border = if (isCurrent) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(Icons.Rounded.AccountCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(acct, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                            if (isCurrent) {
                                                Text("Active account", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                            }
                                        }
                                        IconButton(
                                            onClick = {
                                                if (!pickerAccountBusy) {
                                                    pickerAccountBusy = true
                                                    sheetScope.launch {
                                                        deleteBridgeAccount(pickerContext, accountAgent, acct)
                                                        if (isCurrent) clearBridgeAccount(pickerContext, accountAgent)
                                                        pickerAccountStatus = "Removed $acct"
                                                        refreshPickerAccounts()
                                                        pickerAccountBusy = false
                                                    }
                                                }
                                            },
                                        ) {
                                            Icon(Icons.Rounded.Close, contentDescription = "Remove $acct", modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (filteredProviders.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = if (integrations.isEmpty()) "Providers are still loading..." else "No providers match \"$searchQuery\"",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                        if (integrations.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Try \"gpt\", \"claude\", \"gemini\" or \"grok\".",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 380.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 4.dp),
                ) {
                    items(filteredProviders, key = { it.id }) { p ->
                        Surface(
                            onClick = {
                                if (p.supportsKey) {
                                    connectingProvider = p
                                    apiKeyInput = ""
                                    connectError = null
                                }
                            },
                            shape = TunTunTokens.Radii.Card,
                            color = if (p.isConnected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, if (p.isConnected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = p.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = p.id,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Surface(
                                    shape = TunTunTokens.Radii.Pill,
                                    color = if (p.isConnected) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surface,
                                ) {
                                    Text(
                                        text = when {
                                            p.isConnected -> "Connected"
                                            p.supportsKey -> "Add Key"
                                            else -> "OAuth"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (p.isConnected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    )
                                }
                                Icon(
                                    imageVector = if (p.supportsKey) Icons.Rounded.Add else Icons.Rounded.ChevronRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
            }
            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}

@Composable
private fun GeneratedFileActionCard(filePath: String) {
    val context = LocalContext.current
    val file = remember(filePath) { java.io.File(filePath) }
    val isApk = remember(filePath) { file.name.endsWith(".apk", ignoreCase = true) }
    val sizeLabel = remember(filePath) {
        val bytes = file.length()
        when {
            bytes >= 1024L * 1024L -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
            bytes >= 1024L -> "${bytes / 1024L} KB"
            else -> "$bytes B"
        }
    }

    Surface(
        shape = TunTunTokens.Radii.Card,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, if (isApk) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                shape = TunTunTokens.Radii.Card,
                color = if (isApk) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.size(36.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (isApk) Icons.Rounded.InstallMobile else Icons.Rounded.InsertDriveFile,
                        contentDescription = null,
                        tint = if (isApk) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = file.name,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (isApk) "Android Package · $sizeLabel" else "Generated File · $sizeLabel",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Surface(
                onClick = {
                    runCatching {
                        if (isApk && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O &&
                            !context.packageManager.canRequestPackageInstalls()
                        ) {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    Uri.parse("package:${context.packageName}"),
                                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                            return@runCatching
                        }
                        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                        val mime = if (isApk) {
                            "application/vnd.android.package-archive"
                        } else {
                            android.webkit.MimeTypeMap.getSingleton()
                                .getMimeTypeFromExtension(file.extension.lowercase())
                                ?: "application/octet-stream"
                        }
                        val intent = Intent(Intent.ACTION_VIEW).apply {
                            setDataAndType(uri, mime)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(Intent.createChooser(intent, if (isApk) "Install APK" else "Open File").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }.onFailure { err ->
                        android.widget.Toast.makeText(context, "Unable to open file: ${err.message}", android.widget.Toast.LENGTH_SHORT).show()
                    }
                },
                shape = TunTunTokens.Radii.Pill,
                color = MaterialTheme.colorScheme.primary,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = if (isApk) "Install" else "Open",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Icon(
                        imageVector = Icons.Rounded.OpenInNew,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
        }
    }
}

/** Human-readable summary of a question form answer, used as a normal chat message. */
private fun questionAnswerSummary(question: PendingQuestion, answers: Map<String, Any?>): String {
    return question.fields.mapNotNull { field ->
        val value = answers[field.key] ?: return@mapNotNull null
        val text = when (value) {
            is Boolean -> if (value) "Yes" else "No"
            is Collection<*> -> value.mapNotNull { item ->
                val raw = item?.toString().orEmpty()
                if (raw.isBlank()) null else field.options.firstOrNull { it.value == raw || it.label == raw }?.label ?: raw
            }.joinToString(", ")
            else -> {
                val raw = value.toString()
                field.options.firstOrNull { it.value == raw || it.label == raw }?.label ?: raw
            }
        }.trim()
        if (text.isBlank()) null else {
            val title = field.title.ifBlank { field.description }.ifBlank { field.key }
            "$title: $text"
        }
    }.joinToString("\n")
}

@Composable
private fun PendingQuestionSlot(
    question: PendingQuestion?,
    isSending: Boolean,
    errorText: String?,
    onAnswer: (PendingQuestion, Map<String, Any?>) -> Unit,
    onSkip: (PendingQuestion) -> Unit,
    fullScreen: Boolean = false,
) {
    if (question == null) return
    QuestionAnswerCard(
        question = question,
        isSending = isSending,
        errorText = errorText,
        onSubmit = { answers -> onAnswer(question, answers) },
        onSkip = { onSkip(question) },
        fullScreen = fullScreen,
    )
}

@Composable
private fun QuestionAnswerCard(
    question: PendingQuestion,
    isSending: Boolean,
    errorText: String?,
    onSubmit: (Map<String, Any?>) -> Unit,
    onSkip: () -> Unit,
    fullScreen: Boolean = false,
) {
    val selections = remember(question.formId) { mutableStateMapOf<String, Any?>() }
    val customTexts = remember(question.formId) { mutableStateMapOf<String, String>() }

    fun multiValues(key: String): List<String> =
        (selections[key] as? List<*>)?.mapNotNull { it as? String } ?: emptyList()

    fun toggleMulti(key: String, value: String) {
        val next = multiValues(key).toMutableList()
        if (next.contains(value)) next.remove(value) else next.add(value)
        selections[key] = next
    }

    val missingRequired = question.fields.any { field ->
        if (!field.required) {
            false
        } else {
            val custom = customTexts[field.key]?.trim().orEmpty()
            when (field.type) {
                "multiselect" -> multiValues(field.key).isEmpty() && custom.isEmpty()
                "boolean" -> selections[field.key] == null
                else -> custom.isEmpty() && (selections[field.key] as? String).isNullOrBlank()
            }
        }
    }

    fun submit() {
        val out = LinkedHashMap<String, Any?>()
        question.fields.forEach { field ->
            val custom = customTexts[field.key]?.trim().orEmpty()
            when (field.type) {
                "multiselect" -> {
                    val values = multiValues(field.key).toMutableList()
                    if (custom.isNotEmpty() && !values.contains(custom)) values.add(custom)
                    out[field.key] = values
                }
                "boolean" -> out[field.key] = selections[field.key] as? Boolean ?: false
                "integer" -> {
                    val raw = if (custom.isNotEmpty()) custom else (selections[field.key] as? String).orEmpty()
                    out[field.key] = raw.toIntOrNull() ?: raw.toDoubleOrNull() ?: raw
                }
                "number" -> {
                    val raw = if (custom.isNotEmpty()) custom else (selections[field.key] as? String).orEmpty()
                    out[field.key] = raw.toDoubleOrNull() ?: raw
                }
                else -> out[field.key] = if (custom.isNotEmpty()) custom else (selections[field.key] as? String).orEmpty()
            }
        }
        onSubmit(out)
    }

    Surface(
        color = if (fullScreen) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        shape = if (fullScreen) RoundedCornerShape(0.dp) else TunTunTokens.Radii.Card,
        modifier = if (fullScreen) Modifier.fillMaxSize() else Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Column(
            modifier = if (fullScreen) {
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(20.dp)
            } else {
                Modifier
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp)
            },
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = question.title.takeIf { it.isNotBlank() && !it.equals("Questions", ignoreCase = true) }
                    ?: "Question from OpenCode",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
            )
            question.fields.forEach { field ->
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (field.title.isNotBlank()) {
                        Text(
                            text = field.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    if (field.description.isNotBlank()) {
                        Text(
                            text = field.description,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    when {
                        field.type == "boolean" -> {
                            QuestionChoiceRow("Yes", "", selections[field.key] == true) {
                                selections[field.key] = true
                            }
                            QuestionChoiceRow("No", "", selections[field.key] == false) {
                                selections[field.key] = false
                            }
                        }
                        field.options.isNotEmpty() -> {
                            field.options.forEach { option: QuestionOption ->
                                val selected = if (field.type == "multiselect") {
                                    multiValues(field.key).contains(option.value)
                                } else {
                                    selections[field.key] == option.value
                                }
                                QuestionChoiceRow(option.label, option.description, selected) {
                                    if (field.type == "multiselect") {
                                        toggleMulti(field.key, option.value)
                                    } else {
                                        selections[field.key] = option.value
                                    }
                                }
                            }
                            if (field.allowCustom) {
                                OutlinedTextField(
                                    value = customTexts[field.key].orEmpty(),
                                    onValueChange = { customTexts[field.key] = it },
                                    placeholder = { Text("Or type your own answer") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                        else -> {
                            OutlinedTextField(
                                value = customTexts[field.key].orEmpty(),
                                onValueChange = { customTexts[field.key] = it },
                                placeholder = {
                                    Text(if (field.type == "number" || field.type == "integer") "Type a number" else "Type your answer")
                                },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
            if (!errorText.isNullOrBlank()) {
                Text(
                    text = errorText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onSkip, enabled = !isSending) { Text("Skip") }
                Spacer(Modifier.size(8.dp))
                Button(onClick = { submit() }, enabled = !isSending && !missingRequired) {
                    if (isSending) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Text("Submit")
                    }
                }
            }
        }
    }
}

@Composable
private fun QuestionChoiceRow(
    label: String,
    description: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = TunTunTokens.Radii.Card,
        color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = if (selected) "\u2713" else "\u25cb",
                style = MaterialTheme.typography.titleMedium,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Column {
                Text(text = label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                if (description.isNotBlank()) {
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
