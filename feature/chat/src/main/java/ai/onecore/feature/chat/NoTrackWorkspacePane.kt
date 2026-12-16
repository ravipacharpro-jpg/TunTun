package ai.onecore.feature.chat

import ai.onecore.core.orchestrator.BridgeProcessManager
import ai.onecore.core.vault.VaultRepository
import android.annotation.SuppressLint
import android.content.SharedPreferences
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

private const val NOTRACK_CHAT_URL = "https://notrack.ai/chat"
private const val PREF_NOTRACK_ALWAYS_ON = "notrack_terminal_always_on"

private const val NOTRACK_TOOL_PROMPT =
    "You have access to my Android/Linux terminal (bash, adb, gh, git, python) inside TunTun. " +
        "Whenever you want me to run a command, output ONLY a ```bash\n<command>\n``` code block and wait for my terminal output."

private val NOTRACK_BRIDGE_JS = """
(function() {
  if (window.__tuntunNoTrackHooked) return;
  window.__tuntunNoTrackHooked = true;
  window.__tuntunSeenCmds = window.__tuntunSeenCmds || new Set();

  function hashStr(s) {
    var h = 0;
    for (var i = 0; i < s.length; i++) {
      h = ((h << 5) - h) + s.charCodeAt(i);
      h |= 0;
    }
    return String(h) + ':' + s.length;
  }

  function isShellBlock(codeEl) {
    var cls = (codeEl.className || '').toLowerCase();
    var parentCls = (codeEl.parentElement && codeEl.parentElement.className || '').toLowerCase();
    var combined = cls + ' ' + parentCls;
    if (/language-(bash|sh|shell|zsh|console|terminal)/.test(combined)) return true;
    var text = (codeEl.innerText || '').trim();
    if (!text || text.length > 2000) return false;
    return /^(\$\s+|adb\s+|gh\s+|git\s+|ls\b|cd\s+|cat\s+|pwd\b|pkg\s+|curl\s+|python|bash\s+|sh\s+|mkdir\s+|rm\s+|cp\s+|mv\s+|grep\s+|rg\s+)/m.test(text);
  }

  function attachRunButtons() {
    var codes = document.querySelectorAll('pre code');
    codes.forEach(function(codeEl) {
      var pre = codeEl.parentElement;
      if (!pre || pre.dataset.tuntunBtn) return;
      if (!isShellBlock(codeEl)) return;
      pre.dataset.tuntunBtn = '1';
      var btn = document.createElement('button');
      btn.textContent = 'Run in TunTun';
      btn.type = 'button';
      btn.style.cssText = 'display:inline-block;margin:4px 0 4px 8px;padding:3px 9px;font-size:11px;border-radius:6px;border:1px solid #22c55e;background:#052e16;color:#86efac;cursor:pointer;';
      btn.onclick = function(e) {
        e.preventDefault();
        e.stopPropagation();
        var cmd = (codeEl.innerText || '').trim().replace(/^\$\s+/gm, '');
        if (cmd && window.TunTunBridge) {
          window.TunTunBridge.onCommandDetected(cmd, true);
        }
      };
      pre.insertAdjacentElement('beforebegin', btn);
    });
  }

  var timers = new Map();
  function scanForNewCommands() {
    attachRunButtons();
    var codes = document.querySelectorAll('pre code');
    codes.forEach(function(codeEl, idx) {
      if (!isShellBlock(codeEl)) return;
      var cmd = (codeEl.innerText || '').trim().replace(/^\$\s+/gm, '');
      if (!cmd) return;
      var key = 'b_' + idx;
      if (timers.has(key)) clearTimeout(timers.get(key));
      timers.set(key, setTimeout(function() {
        var latest = (codeEl.innerText || '').trim().replace(/^\$\s+/gm, '');
        if (!latest) return;
        var h = hashStr(latest);
        if (window.__tuntunSeenCmds.has(h)) return;
        window.__tuntunSeenCmds.add(h);
        if (window.TunTunBridge) {
          window.TunTunBridge.onCommandDetected(latest, false);
        }
      }, 950));
    });
  }

  var observer = new MutationObserver(function() {
    scanForNewCommands();
  });
  observer.observe(document.body, { childList: true, subtree: true, characterData: true });
  setTimeout(scanForNewCommands, 1200);

  window.__tuntunInjectPrompt = function(text, autoSend) {
    var el = document.querySelector('textarea') || document.querySelector('[contenteditable="true"]');
    if (!el) return false;
    el.focus();
    if (el.tagName === 'TEXTAREA' || el.tagName === 'INPUT') {
      var setter = Object.getOwnPropertyDescriptor(window.HTMLTextAreaElement.prototype, 'value');
      if (setter && setter.set) {
        setter.set.call(el, text);
      } else {
        el.value = text;
      }
      el.dispatchEvent(new Event('input', { bubbles: true }));
      el.dispatchEvent(new Event('change', { bubbles: true }));
    } else {
      el.textContent = text;
      el.dispatchEvent(new InputEvent('input', { bubbles: true, data: text }));
    }
    if (autoSend) {
      setTimeout(function() {
        var sendBtn = document.querySelector('button[type="submit"]') ||
          Array.from(document.querySelectorAll('button')).find(function(b) {
            var lbl = ((b.getAttribute('aria-label') || '') + ' ' + (b.innerText || '')).toLowerCase();
            return lbl.includes('send');
          });
        if (sendBtn && !sendBtn.disabled) {
          sendBtn.click();
        } else {
          el.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true }));
        }
      }, 150);
    }
    return true;
  };
})();
""".trimIndent()

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun NoTrackWorkspacePane(
    bridge: BridgeProcessManager,
    vault: VaultRepository,
    uiPrefs: SharedPreferences,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var alwaysOn by remember { mutableStateOf(uiPrefs.getBoolean(PREF_NOTRACK_ALWAYS_ON, false)) }
    var pendingCommand by remember { mutableStateOf<String?>(null) }
    var runningCommand by remember { mutableStateOf(false) }
    var lastCommand by remember { mutableStateOf<String?>(null) }
    var lastOutput by remember { mutableStateOf<String?>(null) }
    var showOutputDrawer by remember { mutableStateOf(false) }
    var pageLoading by remember { mutableStateOf(true) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    fun injectIntoChat(text: String, autoSend: Boolean) {
        val wv = webViewRef ?: return
        val quoted = JSONObject.quote(text)
        wv.evaluateJavascript("window.__tuntunInjectPrompt && window.__tuntunInjectPrompt($quoted, $autoSend);", null)
    }

    fun executeCommand(cmd: String, autoReturnToChat: Boolean) {
        if (runningCommand) return
        runningCommand = true
        lastCommand = cmd
        lastOutput = "Running..."
        showOutputDrawer = true
        scope.launch {
            val resultText = withContext(Dispatchers.IO) {
                runNoTrackTerminalCommand(context, bridge, vault, cmd)
            }
            lastOutput = resultText
            runningCommand = false
            if (autoReturnToChat) {
                val reply = "[Terminal Output]\n```text\n$resultText\n```"
                injectIntoChat(reply, autoSend = true)
            }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Top Terminal Bridge control strip
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    Icons.Rounded.Terminal,
                    contentDescription = null,
                    tint = if (alwaysOn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (alwaysOn) "Terminal: Always On" else "Terminal: Ask First",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "bash · adb · gh · git",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                OutlinedButton(
                    onClick = { injectIntoChat(NOTRACK_TOOL_PROMPT, autoSend = false) },
                    modifier = Modifier.heightIn(min = 30.dp),
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(14.dp))
                    Text(" Tool Prompt", style = MaterialTheme.typography.labelSmall)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Always", style = MaterialTheme.typography.labelSmall)
                    Switch(
                        checked = alwaysOn,
                        onCheckedChange = { checked ->
                            alwaysOn = checked
                            uiPrefs.edit().putBoolean(PREF_NOTRACK_ALWAYS_ON, checked).apply()
                        },
                    )
                }
                IconButton(
                    onClick = { webViewRef?.reload() },
                    modifier = Modifier.size(30.dp),
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Reload NoTrack", modifier = Modifier.size(18.dp))
                }
            }
        }
        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)

        // WebView hosting https://notrack.ai/chat directly without login
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            databaseEnabled = true
                            useWideViewPort = true
                            loadWithOverviewMode = true
                            mediaPlaybackRequiresUserGesture = false
                            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                            userAgentString =
                                "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
                        }
                        addJavascriptInterface(
                            object {
                                @JavascriptInterface
                                fun onCommandDetected(cmd: String, manualTap: Boolean) {
                                    val clean = cmd.trim()
                                    if (clean.isEmpty()) return
                                    post {
                                        if (alwaysOn) {
                                            executeCommand(clean, autoReturnToChat = true)
                                        } else if (pendingCommand == null || manualTap) {
                                            pendingCommand = clean
                                        }
                                    }
                                }
                            },
                            "TunTunBridge",
                        )
                        webChromeClient = WebChromeClient()
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                val u = request?.url?.toString().orEmpty()
                                return !(u.startsWith("https://notrack.ai") || u.startsWith("http://"))
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                pageLoading = false
                                view?.evaluateJavascript(NOTRACK_BRIDGE_JS, null)
                            }
                        }
                        loadUrl(NOTRACK_CHAT_URL)
                        webViewRef = this
                    }
                },
            )
            if (pageLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center).size(28.dp),
                    strokeWidth = 2.5.dp,
                )
            }
        }

        // Collapsible terminal output bar
        AnimatedVisibility(visible = showOutputDrawer && lastOutput != null) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "$ ${lastCommand.orEmpty()}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (!runningCommand && !lastOutput.isNullOrBlank()) {
                            OutlinedButton(
                                onClick = {
                                    injectIntoChat("[Terminal Output]\n```text\n${lastOutput.orEmpty()}\n```", autoSend = true)
                                },
                                modifier = Modifier.heightIn(min = 28.dp),
                            ) {
                                Icon(Icons.Rounded.Send, contentDescription = null, modifier = Modifier.size(13.dp))
                                Text(" Send to Chat", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        IconButton(onClick = { showOutputDrawer = false }, modifier = Modifier.size(24.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close output", modifier = Modifier.size(16.dp))
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 140.dp)
                            .background(MaterialTheme.colorScheme.background, TunTunTokens.Radii.Card)
                            .padding(8.dp)
                            .verticalScroll(rememberScrollState())
                            .horizontalScroll(rememberScrollState()),
                    ) {
                        Text(
                            text = lastOutput.orEmpty(),
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        )
                    }
                }
            }
        }
    }

    pendingCommand?.let { cmd ->
        AlertDialog(
            onDismissRequest = { pendingCommand = null },
            title = { Text("Allow NoTrack to run command?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "NoTrack suggested this terminal command in TunTun:",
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
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            modifier = Modifier.padding(10.dp),
                            maxLines = 8,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = {
                            alwaysOn = true
                            uiPrefs.edit().putBoolean(PREF_NOTRACK_ALWAYS_ON, true).apply()
                            pendingCommand = null
                            executeCommand(cmd, autoReturnToChat = true)
                        },
                    ) { Text("Always On") }
                    Button(
                        onClick = {
                            pendingCommand = null
                            executeCommand(cmd, autoReturnToChat = true)
                        },
                    ) { Text("Allow once") }
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingCommand = null }) { Text("Deny") }
            },
        )
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.destroy()
            webViewRef = null
        }
    }
}

private fun runNoTrackTerminalCommand(
    context: android.content.Context,
    bridge: BridgeProcessManager,
    vault: VaultRepository,
    command: String,
): String = runCatching {
    val pb = ProcessBuilder("/system/bin/sh", "-c", command)
    pb.directory(bridge.workspaceDir)
    pb.redirectErrorStream(true)
    pb.environment().apply {
        put("HOME", bridge.homeDir.absolutePath)
        put("PREFIX", bridge.prefixDir.absolutePath)
        put("GLIBC_DIR", bridge.glibcDir.absolutePath)
        put("TMPDIR", context.cacheDir.absolutePath)
        put(
            "PATH",
            "${bridge.homeDir.absolutePath}/.opencode/bin:${bridge.homeDir.absolutePath}/.local/bin:${bridge.prefixDir.absolutePath}/bin:/system/bin:/system/xbin",
        )
        val cert = File(bridge.prefixDir, "etc/tls/cert.pem")
        if (cert.exists()) put("SSL_CERT_FILE", cert.absolutePath)
        vault.getToken("github")?.takeIf { it.isNotBlank() }?.let { tok ->
            put("GH_TOKEN", tok)
            put("GITHUB_TOKEN", tok)
        }
    }
    val proc = pb.start()
    val output = proc.inputStream.bufferedReader().use { it.readText() }
    val finished = proc.waitFor(60, TimeUnit.SECONDS)
    if (!finished) {
        proc.destroyForcibly()
        return@runCatching "${output.take(4000)}\n[timed out after 60s]"
    }
    val exitCode = proc.exitValue()
    val trimmed = output.trimEnd()
    val body = if (trimmed.length > 8000) trimmed.take(8000) + "\n...[truncated]" else trimmed
    if (body.isBlank()) "[exit $exitCode]" else "$body\n[exit $exitCode]"
}.getOrElse { "error: ${it.message}" }
