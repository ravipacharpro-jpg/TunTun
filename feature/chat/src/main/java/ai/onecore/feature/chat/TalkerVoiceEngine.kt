package ai.onecore.feature.chat

import ai.onecore.core.orchestrator.AgentKind
import ai.onecore.core.orchestrator.BridgeProcessManager
import ai.onecore.core.orchestrator.agent.RiskCategory
import ai.onecore.core.orchestrator.DynamicIslandPrefs
import ai.onecore.core.orchestrator.OpenCodeAdapter
import ai.onecore.core.orchestrator.OrchestratorEvent
import ai.onecore.core.orchestrator.TunTunAccessibilityService
import ai.onecore.core.vault.VaultRepository
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.MediaPlayer
import android.view.View
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

/** Voice turns must stay snappy: a coding-agent reply can otherwise take 30+ s. */
private const val AGY_VOICE_TIMEOUT_MS = 7_000L
private const val FAST_VOICE_TIMEOUT_MS = 7_000L
private const val OPENCODE_VOICE_TIMEOUT_MS = 10_000L

internal data class TalkerTurn(
    val isUser: Boolean,
    val text: String,
)

internal data class TalkerDecision(
    val spokenReply: String,
    val switchAgent: AgentKind? = null,
    val taskToSend: String? = null,
    val riskCategory: RiskCategory? = null,
    val riskEffect: String = "",
)

internal suspend fun queryTalkerAssistant(
    context: Context,
    bridge: BridgeProcessManager,
    vault: VaultRepository,
    activeAgent: AgentKind,
    history: List<TalkerTurn>,
    userSpeech: String,
    attachedPaths: List<String>,
): TalkerDecision = withContext(Dispatchers.IO) {
    val screenSummary = if (TunTunAccessibilityService.isEnabled()) {
        TunTunAccessibilityService.readScreenSummary().take(600)
    } else {
        ""
    }
    val historyBlock = history.takeLast(8).joinToString("\n") { turn ->
        val who = if (turn.isUser) "User" else "Assistant"
        "$who: ${turn.text}"
    }
    val attachNote = if (attachedPaths.isNotEmpty()) {
        "\nAttached media/screen files ready to include if sending task:\n" + attachedPaths.joinToString("\n")
    } else {
        ""
    }
    val screenNote = if (screenSummary.isNotBlank()) "\nVisible screen text:\n$screenSummary" else ""

    val fullPrompt = buildString {
        appendLine("You are TunTun Live Voice Assistant (Talker mode), talking naturally like a helpful human friend in Hindi/Hinglish/English (matching the user's language).")
        appendLine("Current active chat tab: ${activeAgent.displayName} (${activeAgent.id}). Available tabs: opencode, codex, antigravity.")
        appendLine("RULES:")
        appendLine("1. Discuss with the user FIRST in 1-2 short natural spoken sentences. Do NOT send raw half-baked thoughts to the coding chat.")
        appendLine("2. Only when the user confirms or clearly asks to execute/send a task (e.g. 'bhej do', 'karo', 'OpenCode mein ye karwa', 'Antigravity pe run kar', 'send it'), output ONE clean complete prompt inside [[SEND_TASK:...]] at the very end.")
        appendLine("3. If the user asks to run it in another tab (e.g. OpenCode, Codex, Antigravity), also add [[SWITCH_AGENT:opencode]] (or codex/antigravity) right before [[SEND_TASK:...]].")
        appendLine("4. Never output markdown code blocks or long lists in your spoken reply.")
        appendLine("5. If the task spends money, changes security/account, deletes user data, or sends something to others, add [[RISK:money|short effect]] (or security/delete/send) right before [[SEND_TASK:...]]. Otherwise leave it out.")
        if (historyBlock.isNotBlank()) {
            appendLine("\nRecent voice conversation:")
            appendLine(historyBlock)
        }
        if (attachNote.isNotBlank()) appendLine(attachNote)
        if (screenNote.isNotBlank()) appendLine(screenNote)
        appendLine("\nUser just said: $userSpeech")
    }

    // Use the full power of the Google account signed in to Antigravity first,
    // but time-box every brain so a slow agent turn never freezes voice chat.
    val raw = withTimeoutOrNull(AGY_VOICE_TIMEOUT_MS) { callAgyTalker(bridge, fullPrompt) }
        ?: vault.getToken("gemini")?.let { key ->
            withTimeoutOrNull(FAST_VOICE_TIMEOUT_MS) { callGeminiTalker(key, fullPrompt) }
        }
        ?: vault.getToken("openai")?.let { key ->
            withTimeoutOrNull(FAST_VOICE_TIMEOUT_MS) { callOpenAiTalker(key, fullPrompt) }
        }
        ?: withTimeoutOrNull(OPENCODE_VOICE_TIMEOUT_MS) { callOpenCodeTalker(bridge, vault, fullPrompt) }
        ?: "Samajh gaya, abhi jawab slow aa raha hai — ek second baad phir bolo."

    parseTalkerResponse(raw)
}

internal fun parseTalkerResponse(raw: String): TalkerDecision {
    var text = raw.trim()
    var switchTo: AgentKind? = null
    var task: String? = null

    val switchRegex = Regex("\\[\\[SWITCH_AGENT:([a-zA-Z0-9_-]+)\\]\\]", RegexOption.IGNORE_CASE)
    switchRegex.find(text)?.let { m ->
        val id = m.groupValues[1].trim().lowercase()
        switchTo = AgentKind.entries.firstOrNull { it.id == id }
        text = text.replace(m.value, "").trim()
    }

    val taskRegex = Regex("\\[\\[SEND_TASK:([\\s\\S]*?)\\]\\]", RegexOption.IGNORE_CASE)
    taskRegex.find(text)?.let { m ->
        task = m.groupValues[1].trim().takeIf { it.isNotBlank() }
        text = text.replace(m.value, "").trim()
    }

    var risk: RiskCategory? = null
    var effect = ""
    val riskRegex = Regex("\\[\\[RISK:([a-zA-Z]+)(?:\\|([^\\]]*))?\\]\\]", RegexOption.IGNORE_CASE)
    riskRegex.find(text)?.let { m ->
        risk = runCatching { RiskCategory.valueOf(m.groupValues[1].uppercase()) }.getOrNull()
        effect = m.groupValues[2].trim()
        text = text.replace(m.value, "").trim()
    }

    val cleanSpoken = text.ifBlank {
        if (task != null) "Theek hai, main ye task chat mein bhej raha hoon." else "Haan bolo, sun raha hoon."
    }
    return TalkerDecision(spokenReply = cleanSpoken, switchAgent = switchTo, taskToSend = task, riskCategory = risk, riskEffect = effect)
}

private var agyTalkerConversationId: String? = null

private fun callAgyTalker(bridge: BridgeProcessManager, prompt: String): String? = runCatching {
    bridge.ensureStarted()
    val acctConn = (URL("${BridgeProcessManager.BASE_URL}/api/agy/accounts").openConnection() as HttpURLConnection).apply {
        connectTimeout = 3000
        readTimeout = 2500
        bridge.applyAuth(this)
    }
    val acctJson = JSONObject(acctConn.inputStream.bufferedReader().use { it.readText() })
    val cur = acctJson.optJSONObject("current")
    val signedIn = cur?.optBoolean("signedIn", false) == true || !cur?.optString("email", "").isNullOrBlank()
    if (!signedIn) return null

    val conn = (URL("${BridgeProcessManager.BASE_URL}/api/agy/prompt").openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"
        connectTimeout = 3000
        readTimeout = 6500
        doOutput = true
        setRequestProperty("Content-Type", "application/json")
        bridge.applyAuth(this)
    }
    val payload = JSONObject()
        .put("prompt", prompt)
        .put("mode", "auto")
        .apply { agyTalkerConversationId?.takeIf { it.isNotBlank() }?.let { put("conversation", it) } }
    conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
    val code = conn.responseCode
    val body = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
    val res = JSONObject(body)
    if (!res.optBoolean("success", false)) return null
    res.optString("conversation").takeIf { it.isNotBlank() }?.let { agyTalkerConversationId = it }
    res.optString("output").trim().takeIf { it.isNotBlank() }
}.getOrNull()

private fun callGeminiTalker(apiKey: String, prompt: String): String? = runCatching {
    val url = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$apiKey")
    val body = JSONObject().put(
        "contents",
        JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))),
    ).put(
        "generationConfig",
        JSONObject()
            .put("maxOutputTokens", 220)
            .put("thinkingConfig", JSONObject().put("thinkingBudget", 0)),
    )
    val conn = (url.openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"
        setRequestProperty("Content-Type", "application/json")
        connectTimeout = 4000
        readTimeout = 6500
        doOutput = true
    }
    OutputStreamWriter(conn.outputStream).use { it.write(body.toString()) }
    if (conn.responseCode !in 200..299) return null
    val resp = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
    resp.optJSONArray("candidates")
        ?.optJSONObject(0)
        ?.optJSONObject("content")
        ?.optJSONArray("parts")
        ?.optJSONObject(0)
        ?.optString("text")
        ?.trim()
        ?.takeIf { it.isNotBlank() }
}.getOrNull()

private fun callOpenAiTalker(apiKey: String, prompt: String): String? = runCatching {
    val conn = (URL("https://api.openai.com/v1/chat/completions").openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"
        setRequestProperty("Content-Type", "application/json")
        setRequestProperty("Authorization", "Bearer $apiKey")
        connectTimeout = 4000
        readTimeout = 6500
        doOutput = true
    }
    val body = JSONObject()
        .put("model", "gpt-4o-mini")
        .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", prompt)))
        .put("max_tokens", 220)
    OutputStreamWriter(conn.outputStream).use { it.write(body.toString()) }
    if (conn.responseCode !in 200..299) return null
    val resp = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
    resp.optJSONArray("choices")
        ?.optJSONObject(0)
        ?.optJSONObject("message")
        ?.optString("content")
        ?.trim()
        ?.takeIf { it.isNotBlank() }
}.getOrNull()

private suspend fun callOpenCodeTalker(
    bridge: BridgeProcessManager,
    vault: VaultRepository,
    prompt: String,
): String? = runCatching {
    bridge.ensureStarted()
    val adapter = OpenCodeAdapter(bridge)
    var out: String? = null
    adapter.runPrompt(
        prompt = prompt,
        manifest = vault.manifest.value,
        selectedModel = null,
        reasoningLevel = "Low",
        agentMode = "build",
        existingSessionId = null,
        tokenProvider = { vault.getToken(it) },
    ).collect { ev ->
        if (ev is OrchestratorEvent.Completed) {
            out = ev.finalMessage.text.trim().takeIf { it.isNotBlank() }
        }
    }
    out
}.getOrNull()

internal suspend fun synthesizeNeuralSpeechFile(
    context: Context,
    vault: VaultRepository,
    text: String,
): File? = withContext(Dispatchers.IO) {
    val openAiKey = vault.getToken("openai") ?: return@withContext null
    val preset = DynamicIslandPrefs.getVoicePreset(context)
    val voice = when (preset) {
        "nova", "alloy", "shimmer", "onyx", "coral", "sage", "ash" -> preset
        "madhur", "prabhat" -> "onyx"
        "aria", "swara", "neerja" -> "nova"
        else -> "coral"
    }
    for (model in listOf("gpt-4o-mini-tts", "tts-1")) {
        val file = runCatching {
            val conn = (URL("https://api.openai.com/v1/audio/speech").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Authorization", "Bearer $openAiKey")
                connectTimeout = 4000
                readTimeout = 7000
                doOutput = true
            }
            val body = JSONObject().apply {
                put("model", model)
                put("input", text.take(500))
                put("voice", voice)
                put("response_format", "mp3")
                if (model == "gpt-4o-mini-tts") {
                    put("instructions", "Speak naturally like a warm, helpful human friend with conversational Hindi/English intonation.")
                }
            }
            OutputStreamWriter(conn.outputStream).use { it.write(body.toString()) }
            if (conn.responseCode !in 200..299) return@runCatching null
            val outFile = File(context.cacheDir, "talker_tts_${System.currentTimeMillis()}.mp3")
            conn.inputStream.use { inp -> outFile.outputStream().use { out -> inp.copyTo(out) } }
            outFile
        }.getOrNull()
        if (file != null) return@withContext file
    }
    null
}

internal fun playNeuralAudioFile(
    file: File,
    onDone: () -> Unit,
): MediaPlayer? = runCatching {
    MediaPlayer().apply {
        setDataSource(file.absolutePath)
        setOnCompletionListener {
            runCatching { file.delete() }
            runCatching { it.release() }
            onDone()
        }
        setOnErrorListener { mp, _, _ ->
            runCatching { file.delete() }
            runCatching { mp.release() }
            onDone()
            true
        }
        prepare()
        start()
    }
}.getOrNull()

internal fun captureViewToUploadFile(view: View, bridge: BridgeProcessManager): File? = runCatching {
    if (view.width <= 0 || view.height <= 0) return null
    val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    view.draw(canvas)
    val uploadsDir = File(bridge.homeDir, "workspace/uploads").apply { mkdirs() }
    val outFile = File(uploadsDir, "screen_${System.currentTimeMillis()}.png")
    FileOutputStream(outFile).use { fos ->
        bmp.compress(Bitmap.CompressFormat.PNG, 92, fos)
    }
    bmp.recycle()
    outFile
}.getOrNull()

internal fun saveCameraBitmapToUploadFile(bitmap: Bitmap, bridge: BridgeProcessManager): File? = runCatching {
    val uploadsDir = File(bridge.homeDir, "workspace/uploads").apply { mkdirs() }
    val outFile = File(uploadsDir, "cam_${System.currentTimeMillis()}.jpg")
    FileOutputStream(outFile).use { fos ->
        bitmap.compress(Bitmap.CompressFormat.JPEG, 92, fos)
    }
    outFile
}.getOrNull()
