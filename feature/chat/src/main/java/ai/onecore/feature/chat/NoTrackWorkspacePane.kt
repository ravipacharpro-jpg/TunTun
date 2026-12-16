package ai.onecore.feature.chat

import ai.onecore.core.orchestrator.BridgeProcessManager
import ai.onecore.core.vault.VaultRepository
import android.annotation.SuppressLint
import android.util.Log
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.util.concurrent.TimeUnit

internal const val NOTRACK_CHAT_URL = "https://notrack.ai/chat"
internal const val PREF_NOTRACK_ALWAYS_ON = "notrack_terminal_always_on"
private const val TAG_NOTRACK = "TunTunNoTrack"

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
  window.__tuntunBaselineText = '';
  window.__tuntunLastPrompt = '';
  window.__tuntunWaitingReply = false;
  window.__tuntunLastDelta = '';

  function hidePopupsAndAds() {
    var selectors = [
      '[class*="banner"]', '[class*="promo"]', '[class*="upgrade"]',
      '[class*="pricing"]', '[class*="subscribe"]', '[class*="ad-"]', 'iframe[src*="ads"]'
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
      '[data-role="assistant"], [data-message-author-role="assistant"], .assistant-message, .message.assistant, [class*="assistant"], .prose, [class*="markdown"]'
    ));
    if (candidates.length > 0) return candidates;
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
    if (tag === 'BUTTON' || tag === 'SVG' || tag === 'SCRIPT' || tag === 'STYLE' || tag === 'TEXTAREA' || tag === 'INPUT') return '';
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

  function isPlaceholderReply(t) {
    var s = (t || '').trim().toLowerCase();
    return s === '' || s === '...' || s === 'thinking' || s === 'thinking...' || s === 'generating...' || s === 'typing...';
  }

  function extractLatestReply() {
    var root = document.querySelector('main') || document.body;
    // Prefer extracting everything rendered after the user's sent prompt in the chat root,
    // which stays stable across multi-paragraph / multi-code-block replies.
    var full = nodeToMarkdown(root).replace(/\n{3,}/g, '\n\n').trim();
    if (window.__tuntunLastPrompt) {
      var idx = full.lastIndexOf(window.__tuntunLastPrompt);
      if (idx !== -1) {
        var after = full.slice(idx + window.__tuntunLastPrompt.length).trim();
        if (!isPlaceholderReply(after)) return after;
      }
    }
    var msgs = findChatMessages();
    if (msgs.length > window.__tuntunBaselineCount) {
      var last = msgs[msgs.length - 1];
      var md = nodeToMarkdown(last).replace(/\n{3,}/g, '\n\n').trim();
      if (!isPlaceholderReply(md) && md !== window.__tuntunLastPrompt) return md;
    }
    if (full.length > window.__tuntunBaselineText.length + 2) {
      var diff = full.slice(window.__tuntunBaselineText.length).trim();
      if (!isPlaceholderReply(diff)) return diff;
    }
    return '';
  }

  function isStillGenerating() {
    var btns = Array.from(document.querySelectorAll('button'));
    return btns.some(function(b) {
      var lbl = ((b.getAttribute('aria-label') || '') + ' ' + (b.innerText || '')).toLowerCase();
      return (lbl.includes('stop') || lbl.includes('cancel')) && b.offsetParent !== null;
    });
  }

  var settleTimer = null;
  function checkReply() {
    hidePopupsAndAds();
    if (!window.__tuntunWaitingReply) return;
    var md = extractLatestReply();
    if (!md) return;
    // Keep streaming monotonic so partial/child DOM updates never shrink or erase text.
    if (md.length >= window.__tuntunLastDelta.length || md.startsWith(window.__tuntunLastDelta)) {
      if (md !== window.__tuntunLastDelta) {
        window.__tuntunLastDelta = md;
        if (window.TunTunNoTrack) {
          window.TunTunNoTrack.onDelta(md);
        }
      }
    }
    if (settleTimer) clearTimeout(settleTimer);
    settleTimer = setTimeout(function() {
      if (!window.__tuntunWaitingReply) return;
      if (isStillGenerating()) {
        checkReply();
        return;
      }
      var latest = extractLatestReply();
      var finalMd = (latest && latest.length >= window.__tuntunLastDelta.length) ? latest : window.__tuntunLastDelta;
      if (finalMd && !isPlaceholderReply(finalMd)) {
        window.__tuntunWaitingReply = false;
        if (window.TunTunNoTrack) {
          window.TunTunNoTrack.onComplete(finalMd);
        }
      }
    }, 2200);
  }

  var observer = new MutationObserver(function() {
    checkReply();
  });
  observer.observe(document.body, { childList: true, subtree: true, characterData: true });

  window.__tuntunSendToNoTrack = function(text) {
    hidePopupsAndAds();
    var el = document.querySelector('textarea') || document.querySelector('[contenteditable="true"]');
    if (!el) {
      var info = 'url=' + location.href + ' title=' + document.title + ' body=' + (document.body.innerText || '').slice(0, 140);
      if (window.TunTunNoTrack) {
        window.TunTunNoTrack.onError('NoTrack input not found (' + info + '). Tap "Web" to check/accept page.');
      }
      return false;
    }
    var root = document.querySelector('main') || document.body;
    window.__tuntunBaselineCount = findChatMessages().length;
    window.__tuntunBaselineText = nodeToMarkdown(root).replace(/\n{3,}/g, '\n\n').trim();
    window.__tuntunLastPrompt = text.trim();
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
    window.TunTunNoTrack.onReady(!!(document.querySelector('textarea') || document.querySelector('[contenteditable="true"]')), location.href);
  }
})();
""".trimIndent()

@Stable
internal class NoTrackBridgeController {
    var webView: WebView? = null
    var isPageReady by mutableStateOf(false)
    var hasInputBox by mutableStateOf(false)
    var toolPreambleSent by mutableStateOf(false)
    var showRawWeb by mutableStateOf(false)

    var onDeltaCallback: ((String) -> Unit)? = null
    var onCompleteCallback: ((String) -> Unit)? = null
    var onErrorCallback: ((String) -> Unit)? = null

    fun sendPrompt(prompt: String, includeToolPreamble: Boolean = !toolPreambleSent) {
        val wv = webView
        if (wv == null) {
            onErrorCallback?.invoke("NoTrack WebView is not initialized yet. Try again in a moment.")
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
        hasInputBox = false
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
    val hostModifier = if (controller.showRawWeb) {
        Modifier.fillMaxSize()
    } else {
        Modifier.size(1.dp).clipToBounds().alpha(0.01f)
    }
    val viewModifier = if (controller.showRawWeb) {
        Modifier.fillMaxSize()
    } else {
        Modifier.requiredSize(360.dp, 640.dp)
    }
    Box(modifier = hostModifier) {
        AndroidView(
            modifier = viewModifier,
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
                            fun onReady(inputPresent: Boolean, url: String) {
                                Log.d(TAG_NOTRACK, "onReady inputPresent=$inputPresent url=$url")
                                post {
                                    controller.isPageReady = true
                                    controller.hasInputBox = inputPresent
                                }
                            }

                            @JavascriptInterface
                            fun onDelta(text: String) {
                                Log.d(TAG_NOTRACK, "onDelta len=${text.length}")
                                post { controller.onDeltaCallback?.invoke(text) }
                            }

                            @JavascriptInterface
                            fun onComplete(text: String) {
                                Log.d(TAG_NOTRACK, "onComplete len=${text.length}")
                                post { controller.onCompleteCallback?.invoke(text) }
                            }

                            @JavascriptInterface
                            fun onError(msg: String) {
                                Log.e(TAG_NOTRACK, "onError: $msg")
                                post { controller.onErrorCallback?.invoke(msg) }
                            }
                        },
                        "TunTunNoTrack",
                    )
                    webChromeClient = object : WebChromeClient() {
                        override fun onConsoleMessage(cm: ConsoleMessage?): Boolean {
                            if (cm != null) {
                                Log.d(TAG_NOTRACK, "JS[${cm.messageLevel()}]: ${cm.message()}")
                            }
                            return super.onConsoleMessage(cm)
                        }
                    }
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

                        override fun onReceivedHttpError(view: WebView?, request: WebResourceRequest?, errorResponse: WebResourceResponse?) {
                            if (request?.isForMainFrame == true) {
                                Log.e(TAG_NOTRACK, "HTTP ${errorResponse?.statusCode} on ${request.url}")
                            }
                        }

                        override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                            if (request?.isForMainFrame == true) {
                                Log.e(TAG_NOTRACK, "WebError ${error?.errorCode}: ${error?.description}")
                            }
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            Log.d(TAG_NOTRACK, "onPageFinished url=$url")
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
