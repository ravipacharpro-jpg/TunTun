package ai.onecore.feature.chat

import ai.onecore.core.orchestrator.BridgeProcessManager
import ai.onecore.core.vault.VaultRepository
import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.util.concurrent.TimeUnit

internal const val NOTRACK_CHAT_URL = "https://notrack.ai/chat"
internal const val PREF_NOTRACK_ALWAYS_ON = "notrack_terminal_always_on"

internal const val NOTRACK_TOOL_PREAMBLE =
    "[System: You are connected to the user's Android/Linux terminal in TunTun (bash, adb, gh, git, python). " +
        "When you need to inspect files or run any command, output a ```bash\n<command>\n``` block and stop so the user can return the terminal output. " +
        "Keep answers concise and direct.]\n\n"

private val BLOCKED_AD_DOMAINS = listOf(
    "statinside.com",
    "cloudflareinsights.com",
    "googlesyndication.com",
    "doubleclick.net",
    "google-analytics.com",
    "googletagmanager.com",
)

private val NOTRACK_HEADLESS_JS = """
(function() {
  if (window.__tuntunHeadlessHooked) return;
  window.__tuntunHeadlessHooked = true;
  window.__tuntunBaselineCount = 0;
  window.__tuntunWaitingReply = false;
  window.__tuntunLastDelta = '';

  function hidePopupsAndAds() {
    var selectors = [
      '[role="dialog"]', '.modal', '.popup', '[class*="banner"]',
      '[class*="promo"]', '[class*="upgrade"]', '[class*="pricing"]',
      '[class*="subscribe"]', '[class*="ad-"]', 'iframe[src*="ads"]'
    ];
    selectors.forEach(function(sel) {
      document.querySelectorAll(sel).forEach(function(el) {
        if (!el.querySelector('textarea')) {
          el.style.display = 'none';
        }
      });
    });
  }

  function findChatMessages() {
    var candidates = Array.from(document.querySelectorAll(
      '[data-role="assistant"], [data-message-author-role="assistant"], .assistant-message, .message.assistant, [class*="assistant"]'
    ));
    if (candidates.length > 0) return candidates;
    // Fallback: collect message-like blocks inside main chat container
    var main = document.querySelector('main') || document.body;
    var blocks = Array.from(main.querySelectorAll('article, [class*="msg"], [class*="message"], [class*="bubble"]'));
    return blocks.filter(function(b) {
      var t = (b.innerText || '').trim();
      return t.length > 0 && !b.querySelector('textarea');
    });
  }

  function nodeToMarkdown(node) {
    if (!node) return '';
    if (node.nodeType === 3) return node.nodeValue || '';
    if (node.nodeType !== 1) return '';
    var tag = node.tagName.toUpperCase();
    if (tag === 'BUTTON' || tag === 'SVG' || tag === 'SCRIPT' || tag === 'STYLE') return '';
    if (tag === 'PRE') {
      var codeEl = node.querySelector('code');
      var raw = (codeEl ? codeEl.innerText : node.innerText) || '';
      var cls = (codeEl && codeEl.className) ? codeEl.className : '';
      var m = cls.match(/language-([a-zA-Z0-9_-]+)/);
      var lang = m ? m[1] : '';
      return '\n```' + lang + '\n' + raw.trim() + '\n```\n';
    }
    if (tag === 'CODE') {
      return '`' + (node.innerText || '') + '`';
    }
    if (tag === 'BR') return '\n';
    var out = '';
    for (var i = 0; i < node.childNodes.length; i++) {
      out += nodeToMarkdown(node.childNodes[i]);
    }
    if (tag === 'P' || tag === 'DIV' || tag === 'LI' || tag === 'H1' || tag === 'H2' || tag === 'H3') {
      out += '\n';
    }
    return out;
  }

  function isStillGenerating() {
    var btns = Array.from(document.querySelectorAll('button'));
    return btns.some(function(b) {
      var lbl = ((b.getAttribute('aria-label') || '') + ' ' + (b.innerText || '')).toLowerCase();
      return lbl.includes('stop') && b.offsetParent !== null;
    });
  }

  var settleTimer = null;
  function checkReply() {
    hidePopupsAndAds();
    if (!window.__tuntunWaitingReply) return;
    var msgs = findChatMessages();
    if (msgs.length <= window.__tuntunBaselineCount) return;
    var last = msgs[msgs.length - 1];
    var md = nodeToMarkdown(last).replace(/\n{3,}/g, '\n\n').trim();
    if (!md) return;
    if (md !== window.__tuntunLastDelta) {
      window.__tuntunLastDelta = md;
      if (window.TunTunNoTrack) {
        window.TunTunNoTrack.onDelta(md);
      }
    }
    if (settleTimer) clearTimeout(settleTimer);
    settleTimer = setTimeout(function() {
      if (!window.__tuntunWaitingReply) return;
      if (isStillGenerating()) {
        checkReply();
        return;
      }
      var finalMsgs = findChatMessages();
      var finalLast = finalMsgs[finalMsgs.length - 1];
      var finalMd = (finalLast ? nodeToMarkdown(finalLast) : window.__tuntunLastDelta).replace(/\n{3,}/g, '\n\n').trim();
      if (finalMd) {
        window.__tuntunWaitingReply = false;
        if (window.TunTunNoTrack) {
          window.TunTunNoTrack.onComplete(finalMd);
        }
      }
    }, 1100);
  }

  var observer = new MutationObserver(function() {
    checkReply();
  });
  observer.observe(document.body, { childList: true, subtree: true, characterData: true });

  window.__tuntunSendToNoTrack = function(text) {
    hidePopupsAndAds();
    var el = document.querySelector('textarea') || document.querySelector('[contenteditable="true"]');
    if (!el) {
      if (window.TunTunNoTrack) window.TunTunNoTrack.onError('NoTrack chat input not ready yet. Please wait a moment and retry.');
      return false;
    }
    window.__tuntunBaselineCount = findChatMessages().length;
    window.__tuntunLastDelta = '';
    window.__tuntunWaitingReply = true;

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
    }, 180);
    return true;
  };

  window.__tuntunStopNoTrack = function() {
    window.__tuntunWaitingReply = false;
    var btns = Array.from(document.querySelectorAll('button'));
    var stopBtn = btns.find(function(b) {
      var lbl = ((b.getAttribute('aria-label') || '') + ' ' + (b.innerText || '')).toLowerCase();
      return lbl.includes('stop');
    });
    if (stopBtn) stopBtn.click();
  };

  if (window.TunTunNoTrack) {
    window.TunTunNoTrack.onReady();
  }
})();
""".trimIndent()

@Stable
internal class NoTrackBridgeController {
    var webView: WebView? = null
    var isPageReady by mutableStateOf(false)
    var toolPreambleSent by mutableStateOf(false)

    var onDeltaCallback: ((String) -> Unit)? = null
    var onCompleteCallback: ((String) -> Unit)? = null
    var onErrorCallback: ((String) -> Unit)? = null

    fun sendPrompt(prompt: String, includeToolPreamble: Boolean = !toolPreambleSent) {
        val wv = webView
        if (wv == null || !isPageReady) {
            onErrorCallback?.invoke("NoTrack WebView is still loading. Try again in a moment.")
            return
        }
        val payload = if (includeToolPreamble) {
            toolPreambleSent = true
            NOTRACK_TOOL_PREAMBLE + prompt
        } else {
            prompt
        }
        val quoted = JSONObject.quote(payload)
        wv.post {
            wv.evaluateJavascript("window.__tuntunSendToNoTrack && window.__tuntunSendToNoTrack($quoted);", null)
        }
    }

    fun stopGeneration() {
        webView?.post {
            webView?.evaluateJavascript("window.__tuntunStopNoTrack && window.__tuntunStopNoTrack();", null)
        }
    }

    fun resetSession() {
        toolPreambleSent = false
        isPageReady = false
        webView?.post {
            webView?.loadUrl(NOTRACK_CHAT_URL)
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun NoTrackHeadlessHost(
    controller: NoTrackBridgeController,
) {
    Box(modifier = Modifier.size(1.dp).alpha(0f)) {
        AndroidView(
            modifier = Modifier.size(1.dp),
            factory = { ctx ->
                WebView(ctx).apply {
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        databaseEnabled = true
                        setSupportMultipleWindows(false)
                        mediaPlaybackRequiresUserGesture = false
                        mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                        userAgentString =
                            "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
                    }
                    addJavascriptInterface(
                        object {
                            @JavascriptInterface
                            fun onReady() {
                                post { controller.isPageReady = true }
                            }

                            @JavascriptInterface
                            fun onDelta(text: String) {
                                post { controller.onDeltaCallback?.invoke(text) }
                            }

                            @JavascriptInterface
                            fun onComplete(text: String) {
                                post { controller.onCompleteCallback?.invoke(text) }
                            }

                            @JavascriptInterface
                            fun onError(msg: String) {
                                post { controller.onErrorCallback?.invoke(msg) }
                            }
                        },
                        "TunTunNoTrack",
                    )
                    webChromeClient = WebChromeClient()
                    webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                            val host = request?.url?.host.orEmpty().lowercase()
                            if (BLOCKED_AD_DOMAINS.any { host.contains(it) }) {
                                return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                            }
                            return super.shouldInterceptRequest(view, request)
                        }

                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                            val u = request?.url?.toString().orEmpty()
                            return !u.startsWith("https://notrack.ai")
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            view?.evaluateJavascript(NOTRACK_HEADLESS_JS, null)
                        }
                    }
                    loadUrl(NOTRACK_CHAT_URL)
                    controller.webView = this
                }
            },
        )
    }

    DisposableEffect(Unit) {
        onDispose {
            controller.webView?.destroy()
            controller.webView = null
        }
    }
}

internal fun extractShellCommandFromReply(text: String): String? {
    val fenceRegex = Regex("```(?:bash|sh|shell|zsh|console|terminal)\\s*\\n([\\s\\S]*?)```", RegexOption.IGNORE_CASE)
    val match = fenceRegex.findAll(text).lastOrNull() ?: return null
    val cmd = match.groupValues[1].trim().replace(Regex("^\\$\\s+", RegexOption.MULTILINE), "")
    return cmd.takeIf { it.isNotBlank() }
}

internal fun runNoTrackTerminalCommand(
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
