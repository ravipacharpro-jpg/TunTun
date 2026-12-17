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
import android.webkit.WebStorage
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

internal const val VENICE_AGENT_URL = "https://venice.ai/chat/agent"
internal const val PREF_VENICE_ALWAYS_ON = "venice_terminal_always_on"
private const val TAG_VENICE = "TunTunVenice"

internal const val VENICE_TOOL_PREAMBLE =
    "[System: You are connected to the user's Android/Linux terminal in TunTun (bash, adb, gh, git, python). " +
        "When you need to run a shell command, reply with a fenced bash code block containing only the exact command and wait for the terminal output. " +
        "Keep answers concise and direct.]\n\n"

private val VENICE_BLOCKED_DOMAINS = listOf(
    "googlesyndication.com",
    "doubleclick.net",
    "google-analytics.com",
    "googletagmanager.com",
)

private val VENICE_HEADLESS_JS = """
(function() {
  try {
  if (window.__tuntunVeniceHooked) return 'already_hooked';
  window.__tuntunVeniceHooked = true;
  window.__tuntunWaitingReply = false;
  window.__tuntunLastDelta = '';
  window.__tuntunPromptAnchor = '';
  window.__tuntunFullPrompt = '';
  window.__tuntunBaselineText = '';
  window.__tuntunPrevAssistantCount = 0;

  var NOISE_TEXTS = [
    'Sign in',
    'Sign up',
    'Upgrade to Pro',
    'Venice Pro',
    'Get Pro Access',
    'Ask anything privately...',
    '25% off',
    'Use Classic Chat',
    'Terms of Service',
    'Privacy Policy',
    'Loading...',
    'Think freely'
  ];

  function isNoiseElement(el) {
    if (!el || el.nodeType !== 1) return false;
    var tag = el.tagName.toUpperCase();
    if (tag === 'FORM' || tag === 'FOOTER' || tag === 'NAV' || tag === 'HEADER' || tag === 'ASIDE') return true;
    var role = (el.getAttribute && el.getAttribute('role') || '').toLowerCase();
    if (role === 'dialog' || role === 'navigation' || role === 'banner') return true;
    var cls = (el.className && typeof el.className === 'string') ? el.className.toLowerCase() : '';
    if (cls.indexOf('sr-only') !== -1 || cls.indexOf('visually-hidden') !== -1) return true;
    if (el.getAttribute && el.getAttribute('aria-live')) return true;
    if (el.style && (el.style.display === 'none' || el.style.visibility === 'hidden')) return true;
    return false;
  }

  var _origFetch = window.fetch;
  if (_origFetch && !window.__tuntunFetchHooked) {
    window.__tuntunFetchHooked = true;
    window.fetch = function() {
      var reqUrl = (arguments[0] && arguments[0].url) ? arguments[0].url : String(arguments[0] || '');
      return _origFetch.apply(this, arguments).then(function(resp) {
        if (!resp.ok && reqUrl.indexOf('venice.ai') !== -1) {
          var status = resp.status;
          if (window.TunTunVenice && window.TunTunVenice.onDebug) {
            window.TunTunVenice.onDebug('fetch_err status=' + status + ' url=' + reqUrl.slice(0, 120));
          }
          if (window.__tuntunWaitingReply && (status === 401 || status === 403 || status === 429)) {
            resp.clone().text().then(function(body) {
              if (!window.__tuntunWaitingReply) return;
              window.__tuntunWaitingReply = false;
              var snippet = (body || '').replace(/<[^>]+>/g, ' ').replace(/\s+/g, ' ').trim().slice(0, 160);
              window.TunTunVenice.onError('Venice HTTP ' + status + (snippet ? ': ' + snippet : ' — tap Web or Reset / change IP.'));
            }).catch(function() {});
          }
        }
        return resp;
      });
    };
  }

  function hidePopupsAndAds() {
    document.querySelectorAll('[role="dialog"], .modal, [class*="banner"], [class*="promo"], [class*="upgrade"], [class*="pricing"], [class*="upsell"]').forEach(function(el) {
      if (!el.querySelector || !el.querySelector('textarea')) {
        var txt = (el.innerText || '').trim();
        if (!txt) return;
        var low = txt.toLowerCase();
        if (window.__tuntunWaitingReply && (low.indexOf('daily limit') !== -1 || low.indexOf('rate limit') !== -1 || low.indexOf('sign up to') !== -1 || low.indexOf('sign in to') !== -1 || low.indexOf('verify you are human') !== -1 || low.indexOf('too many requests') !== -1)) {
          window.__tuntunWaitingReply = false;
          if (window.TunTunVenice) {
            window.TunTunVenice.onError('Venice: ' + txt.replace(/\s+/g, ' ').slice(0, 160) + ' (tap Web or Reset)');
          }
          return;
        }
        if (txt.indexOf('Pro') !== -1 || txt.indexOf('Upgrade') !== -1 || txt.indexOf('25% off') !== -1) {
          el.style.display = 'none';
        }
      }
    });
  }

  function nodeToMarkdown(node) {
    if (!node) return '';
    if (node.nodeType === 3) return node.nodeValue || '';
    if (node.nodeType !== 1) return '';
    var tag = node.tagName.toUpperCase();
    if (tag === 'BUTTON' || tag === 'SVG' || tag === 'SCRIPT' || tag === 'STYLE' || tag === 'TEXTAREA' || tag === 'INPUT' || tag === 'AUDIO' || tag === 'VIDEO') return '';
    if (isNoiseElement(node)) return '';
    if (tag === 'PRE') {
      var codeEl = node.querySelector('code');
      var raw = (codeEl ? codeEl.innerText : node.innerText) || '';
      var cls = (codeEl && codeEl.className) ? codeEl.className : '';
      var m = cls.match(/language-([a-zA-Z0-9_-]+)/);
      var lang = m ? m[1] : '';
      if (!lang) {
        var prevTxt = (node.previousElementSibling && node.previousElementSibling.innerText || '').trim().toLowerCase();
        var parentFirst = (node.parentElement && node.parentElement.firstElementChild && node.parentElement.firstElementChild !== node)
          ? (node.parentElement.firstElementChild.innerText || '').trim().toLowerCase()
          : '';
        var hint = prevTxt || parentFirst;
        if (/^(bash|sh|shell|zsh|console|terminal)\b/.test(hint)) {
          lang = hint.match(/^(bash|sh|shell|zsh|console|terminal)/)[1];
        }
      }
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

  function cleanReplyText(raw) {
    if (!raw) return '';
    var lines = raw.split('\n');
    var cleaned = [];
    for (var i = 0; i < lines.length; i++) {
      var line = lines[i];
      var t = line.trim();
      if (/^\d+:\d+\s*\/\s*\d+:\d+$/.test(t)) continue;
      if (/^Worked for\s+/i.test(t)) continue;
      if (/^Thinking\.\.\.$/i.test(t)) continue;
      if (/^(?:Loading\.\.\.|Think freely)$/i.test(t)) continue;
      if (/use the arrow keys to move the item|drop the item in its new position|press escape to cancel/i.test(t)) continue;
      if (NOISE_TEXTS.some(function(n) { return t === n; })) continue;
      cleaned.push(line);
    }
    return cleaned.join('\n').replace(/\n{3,}/g, '\n\n').trim();
  }

  function isPlaceholderOrPrompt(t) {
    var s = (t || '').trim();
    var low = s.toLowerCase();
    if (low === '' || low === '...' || low === 'thinking' || low === 'thinking...' || low === 'generating...' || low === 'typing...') return true;
    var normS = low.replace(/\s+/g, ' ').trim();
    if (normS.indexOf("user's android/linux terminal in tuntun") !== -1) return true;
    if (normS.indexOf('background memory from past chats:') !== -1) return true;
    if (window.__tuntunFullPrompt) {
      var normFull = window.__tuntunFullPrompt.toLowerCase().replace(/\s+/g, ' ').trim();
      if (normS.length > 0 && normFull.indexOf(normS) !== -1) return true;
    }
    if (s.indexOf('[System: You are connected to the user') !== -1) return true;
    if (s.indexOf('[Terminal Output]') === 0) return true;
    return false;
  }

  function getAssistantElements() {
    var selectors = '[data-role="assistant"], [data-message-author-role="assistant"], [data-testid*="assistant"], .assistant-message, .message.assistant';
    var list = Array.from(document.querySelectorAll(selectors)).filter(function(el) { return !isNoiseElement(el); });
    if (list.length > 0) return list;

    if (window.__tuntunPromptAnchor) {
      var all = Array.from(document.querySelectorAll('main div, main article, body div, body article'));
      var promptEl = null;
      for (var i = all.length - 1; i >= 0; i--) {
        var el = all[i];
        if (isNoiseElement(el)) continue;
        var txt = (el.innerText || '').trim();
        if (txt.indexOf(window.__tuntunPromptAnchor) !== -1 && txt.length < 4500) {
          promptEl = el;
          break;
        }
      }
      if (promptEl && promptEl.parentElement) {
        var sibs = Array.from(promptEl.parentElement.children);
        var pIdx = sibs.indexOf(promptEl);
        if (pIdx !== -1) {
          var after = sibs.slice(pIdx + 1).filter(function(s) {
            return !isNoiseElement(s) && (s.innerText || '').trim().length > 0;
          });
          if (after.length > 0) return after;
        }
      }
    }
    return [];
  }

  function stripPromptEcho(txt) {
    if (!txt) return '';
    var out = txt.trim();
    if (window.__tuntunPromptAnchor && window.__tuntunPromptAnchor.length >= 3) {
      var pos = out.lastIndexOf(window.__tuntunPromptAnchor);
      if (pos !== -1 && pos < 240) {
        out = out.slice(pos + window.__tuntunPromptAnchor.length).trim();
      }
    }
    return out;
  }

  function extractLatestReply() {
    var els = getAssistantElements();
    if (els.length > window.__tuntunPrevAssistantCount) {
      var last = els[els.length - 1];
      var md = stripPromptEcho(cleanReplyText(nodeToMarkdown(last)));
      if (!isPlaceholderOrPrompt(md)) return md;
    } else if (els.length > 0 && window.__tuntunPrevAssistantCount === 0) {
      var last0 = els[els.length - 1];
      var md0 = stripPromptEcho(cleanReplyText(nodeToMarkdown(last0)));
      if (!isPlaceholderOrPrompt(md0)) return md0;
    }
    var root = document.querySelector('main') || document.body;
    if (root) {
      var full = cleanReplyText(nodeToMarkdown(root));
      var searchFrom = 0;
      if (window.__tuntunPromptHead) {
        var headIdx = full.lastIndexOf(window.__tuntunPromptHead);
        if (headIdx !== -1) searchFrom = headIdx + window.__tuntunPromptHead.length;
      }
      if (window.__tuntunPromptAnchor) {
        var idx = full.indexOf(window.__tuntunPromptAnchor, searchFrom);
        if (idx === -1) idx = full.lastIndexOf(window.__tuntunPromptAnchor);
        if (idx !== -1 && idx >= searchFrom) {
          var after = stripPromptEcho(full.slice(idx + window.__tuntunPromptAnchor.length));
          if (!isPlaceholderOrPrompt(after)) return after;
        }
      }
      if (full.length > window.__tuntunBaselineText.length + 2) {
        var diff = stripPromptEcho(full.slice(window.__tuntunBaselineText.length));
        if (!isPlaceholderOrPrompt(diff)) return diff;
      }
    }
    return '';
  }

  function isStillGenerating() {
    var btns = Array.from(document.querySelectorAll('button'));
    return btns.some(function(b) {
      var lbl = ((b.getAttribute('aria-label') || '') + ' ' + (b.innerText || '')).trim().toLowerCase();
      if (lbl.indexOf('voice') !== -1 || lbl.indexOf('record') !== -1 || lbl.indexOf('listen') !== -1) return false;
      return (lbl === 'stop' || lbl.indexOf('stop generating') !== -1 || lbl.indexOf('stop streaming') !== -1) && b.offsetParent !== null;
    });
  }

  var settleTimer = null;
  var lastDbgAt = 0;
  function checkReply() {
    hidePopupsAndAds();
    if (!window.__tuntunWaitingReply) return;
    var bodyTxt = (document.body && document.body.innerText || '').trim();
    if (bodyTxt.indexOf('Daily limit reached') !== -1) {
      window.__tuntunWaitingReply = false;
      if (window.TunTunVenice) {
        window.TunTunVenice.onError('Venice daily guest limit reached. Change IP & tap Reset, or try again tomorrow.');
      }
      return;
    }
    var md = extractLatestReply();
    if (!md && window.__tuntunWaitStartedAt && (Date.now() - window.__tuntunWaitStartedAt > 45000) && !isStillGenerating()) {
      window.__tuntunWaitingReply = false;
      if (window.TunTunVenice) {
        window.TunTunVenice.onError('Venice did not reply in 45s. Tap Web to check or Reset.');
      }
      return;
    }
    if (!md && Date.now() - lastDbgAt > 2000) {
      lastDbgAt = Date.now();
      if (window.TunTunVenice && window.TunTunVenice.onDebug) {
        var dlgs = Array.from(document.querySelectorAll('[role="dialog"], .modal')).map(function(d) {
          return (d.innerText || '').replace(/\s+/g, ' ').trim().slice(0, 80);
        }).filter(Boolean).join(' | ');
        window.TunTunVenice.onDebug('url=' + location.href + ' bodyLen=' + bodyTxt.length + ' gen=' + isStillGenerating() + ' tail=' + bodyTxt.slice(-140).replace(/\s+/g, ' ') + (dlgs ? ' dlg=' + dlgs : ''));
      }
    }
    if (!md) return;
    if (md.length >= window.__tuntunLastDelta.length || md.startsWith(window.__tuntunLastDelta)) {
      if (md !== window.__tuntunLastDelta) {
        window.__tuntunLastDelta = md;
        if (window.TunTunVenice) {
          window.TunTunVenice.onDelta(md);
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
      if (finalMd && !isPlaceholderOrPrompt(finalMd)) {
        window.__tuntunWaitingReply = false;
        if (window.TunTunVenice) {
          window.TunTunVenice.onComplete(finalMd);
        }
      }
    }, 1800);
  }

  var observer = new MutationObserver(function() {
    checkReply();
    if (window.TunTunVenice) {
      var hasBox = !!(document.querySelector('textarea') || document.querySelector('[contenteditable="true"]'));
      if (hasBox !== window.__tuntunLastHasBox) {
        window.__tuntunLastHasBox = hasBox;
        window.TunTunVenice.onReady(hasBox, location.href);
      }
    }
  });
  var obsTarget = document.body || document.documentElement;
  if (obsTarget) {
    observer.observe(obsTarget, { childList: true, subtree: true, characterData: true });
  }
  setInterval(function() {
    if (window.__tuntunWaitingReply) checkReply();
  }, 700);

  window.__tuntunSendToVenice = function(text) {
    hidePopupsAndAds();
    var el = document.querySelector('textarea') || document.querySelector('[contenteditable="true"]');
    if (!el) {
      var info = 'url=' + location.href + ' title=' + document.title;
      if (window.TunTunVenice) {
        window.TunTunVenice.onError('Venice input not found (' + info + '). Tap "Web" to check page.');
      }
      return false;
    }
    var trimmed = text.trim();
    var lines = trimmed.split('\n').filter(function(l) { return l.trim().length > 0; });
    var anchorLine = lines.length > 0 ? lines[lines.length - 1].trim() : trimmed;
    window.__tuntunPromptHead = trimmed.slice(0, 64);
    window.__tuntunPromptAnchor = anchorLine.slice(-48);
    window.__tuntunFullPrompt = trimmed;
    var root = document.querySelector('main') || document.body;
    window.__tuntunBaselineText = root ? cleanReplyText(nodeToMarkdown(root)) : '';
    window.__tuntunPrevAssistantCount = Array.from(document.querySelectorAll(
      '[data-role="assistant"], [data-message-author-role="assistant"], [data-testid*="assistant"], .assistant-message, .message.assistant'
    )).filter(function(n) { return !isNoiseElement(n); }).length;
    window.__tuntunLastDelta = '';
    window.__tuntunWaitStartedAt = Date.now();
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
      var form = el.closest ? el.closest('form') : null;
      var container = form || (el.parentElement && el.parentElement.parentElement) || document;
      var btns = Array.from(container.querySelectorAll('button'));
      var sendBtn = container.querySelector('button[type="submit"]') ||
        btns.find(function(b) {
          var lbl = ((b.getAttribute('aria-label') || '') + ' ' + (b.getAttribute('title') || '') + ' ' + (b.innerText || '')).toLowerCase();
          return lbl.includes('send') || lbl.includes('submit');
        }) ||
        btns.filter(function(b) { return !b.disabled && b.offsetParent !== null; }).slice(-1)[0];
      if (sendBtn && !sendBtn.disabled) {
        sendBtn.click();
      } else {
        el.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true, cancelable: true }));
        el.dispatchEvent(new KeyboardEvent('keyup', { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true }));
      }
      if (window.TunTunVenice) {
        window.TunTunVenice.onSent(!!sendBtn);
      }
    }, 220);
    return true;
  };

  window.__tuntunStopVenice = function() {
    window.__tuntunWaitingReply = false;
    var btns = Array.from(document.querySelectorAll('button'));
    var stopBtn = btns.find(function(b) {
      var lbl = ((b.getAttribute('aria-label') || '') + ' ' + (b.innerText || '')).toLowerCase();
      return lbl.includes('stop');
    });
    if (stopBtn) stopBtn.click();
  };

  var initHasBox = !!(document.querySelector('textarea') || document.querySelector('[contenteditable="true"]'));
  window.__tuntunLastHasBox = initHasBox;
  if (window.TunTunVenice) {
    window.TunTunVenice.onReady(initHasBox, location.href);
  }
  return 'ok';
  } catch (err) {
    if (window.TunTunVenice) {
      window.TunTunVenice.onError('Venice JS init error: ' + (err && err.message ? err.message : String(err)));
    }
    return 'err:' + String(err);
  }
})();
""".trimIndent()

@Stable
internal class VeniceBridgeController {
    var webView: WebView? = null
    var isPageReady by mutableStateOf(false)
    var hasInputBox by mutableStateOf(false)
    var toolPreambleSent by mutableStateOf(false)
    var showRawWeb by mutableStateOf(false)
    private var pendingPromptPayload: String? = null

    var onDeltaCallback: ((String) -> Unit)? = null
    var onCompleteCallback: ((String) -> Unit)? = null
    var onErrorCallback: ((String) -> Unit)? = null

    fun flushPendingIfReady() {
        val queued = pendingPromptPayload ?: return
        val wv = webView ?: return
        if (!isPageReady || !hasInputBox) return
        pendingPromptPayload = null
        val quoted = JSONObject.quote(queued)
        Log.d(TAG_VENICE, "flushPending sending len=${queued.length}")
        wv.post {
            wv.evaluateJavascript("window.__tuntunSendToVenice && window.__tuntunSendToVenice($quoted);") { res ->
                Log.d(TAG_VENICE, "sendPrompt eval=$res")
            }
        }
    }

    fun sendPrompt(prompt: String, includeToolPreamble: Boolean = !toolPreambleSent) {
        val payload = if (includeToolPreamble) {
            toolPreambleSent = true
            VENICE_TOOL_PREAMBLE + prompt
        } else {
            prompt
        }
        val wv = webView
        Log.d(TAG_VENICE, "sendPrompt wv=${wv != null} ready=$isPageReady hasInput=$hasInputBox len=${payload.length}")
        if (wv == null || !isPageReady || !hasInputBox) {
            pendingPromptPayload = payload
            return
        }
        val quoted = JSONObject.quote(payload)
        wv.post {
            wv.evaluateJavascript("window.__tuntunSendToVenice && window.__tuntunSendToVenice($quoted);") { res ->
                Log.d(TAG_VENICE, "sendPrompt eval=$res")
            }
        }
    }

    fun stopGeneration() {
        webView?.post {
            webView?.evaluateJavascript("window.__tuntunStopVenice && window.__tuntunStopVenice();", null)
        }
    }

    fun resetSession() {
        toolPreambleSent = false
        isPageReady = false
        hasInputBox = false
        webView?.post {
            webView?.loadUrl(VENICE_AGENT_URL)
        }
    }

    fun resetGuestSession() {
        toolPreambleSent = false
        isPageReady = false
        hasInputBox = false
        pendingPromptPayload = null
        val wv = webView
        wv?.post {
            wv.loadUrl("about:blank")
            CookieManager.getInstance().removeAllCookies {
                CookieManager.getInstance().flush()
                WebStorage.getInstance().deleteAllData()
                wv.clearCache(true)
                wv.clearHistory()
                wv.loadUrl(VENICE_AGENT_URL)
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun VeniceHeadlessHost(
    controller: VeniceBridgeController,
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
                                Log.d(TAG_VENICE, "onReady inputPresent=$inputPresent url=$url")
                                post {
                                    controller.isPageReady = true
                                    controller.hasInputBox = inputPresent
                                    controller.flushPendingIfReady()
                                }
                            }

                            @JavascriptInterface
                            fun onSent(usedButton: Boolean) {
                                Log.d(TAG_VENICE, "onSent usedButton=$usedButton")
                            }

                            @JavascriptInterface
                            fun onDelta(text: String) {
                                Log.d(TAG_VENICE, "onDelta len=${text.length}")
                                post { controller.onDeltaCallback?.invoke(text) }
                            }

                            @JavascriptInterface
                            fun onComplete(text: String) {
                                Log.d(TAG_VENICE, "onComplete len=${text.length}")
                                post { controller.onCompleteCallback?.invoke(text) }
                            }

                            @JavascriptInterface
                            fun onError(msg: String) {
                                Log.e(TAG_VENICE, "onError: $msg")
                                post { controller.onErrorCallback?.invoke(msg) }
                            }

                            @JavascriptInterface
                            fun onDebug(msg: String) {
                                Log.d(TAG_VENICE, "DBG: $msg")
                            }
                        },
                        "TunTunVenice",
                    )
                    webChromeClient = object : WebChromeClient() {
                        override fun onConsoleMessage(cm: ConsoleMessage?): Boolean {
                            if (cm != null) {
                                Log.d(TAG_VENICE, "JS[${cm.messageLevel()}]: ${cm.message()}")
                            }
                            return super.onConsoleMessage(cm)
                        }
                    }
                    webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                            val host = request?.url?.host.orEmpty().lowercase()
                            if (VENICE_BLOCKED_DOMAINS.any { host.contains(it) }) {
                                return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                            }
                            return super.shouldInterceptRequest(view, request)
                        }

                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                            val u = request?.url?.toString().orEmpty()
                            return !(u.startsWith("https://venice.ai") || u.startsWith("https://clerk.venice.ai"))
                        }

                        override fun onReceivedHttpError(view: WebView?, request: WebResourceRequest?, errorResponse: WebResourceResponse?) {
                            if (request?.isForMainFrame == true) {
                                Log.e(TAG_VENICE, "HTTP ${errorResponse?.statusCode} on ${request.url}")
                            }
                        }

                        override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                            if (request?.isForMainFrame == true) {
                                Log.e(TAG_VENICE, "WebError ${error?.errorCode}: ${error?.description}")
                            }
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            Log.d(TAG_VENICE, "onPageFinished url=$url")
                            view?.evaluateJavascript(VENICE_HEADLESS_JS) { res ->
                                Log.d(TAG_VENICE, "eval=$res")
                            }
                        }
                    }
                    loadUrl(VENICE_AGENT_URL)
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
    val taggedFence = Regex("```(?:bash|sh|shell|zsh|console|terminal)\\s*\\n([\\s\\S]*?)```", RegexOption.IGNORE_CASE)
    val taggedMatch = taggedFence.findAll(text).lastOrNull()
    val rawCmd = if (taggedMatch != null) {
        taggedMatch.groupValues[1]
    } else {
        val anyFence = Regex("(?:^|\\n)(?:bash|sh|shell)?\\s*\\n?```[a-zA-Z0-9_-]*\\s*\\n([\\s\\S]*?)```", RegexOption.IGNORE_CASE)
        val m = anyFence.findAll(text).lastOrNull() ?: return null
        val candidate = m.groupValues[1].trim()
        val hasShellHint = Regex("^(?:bash|sh|shell)$", setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE)).containsMatchIn(text) ||
            Regex("(?:^|\\s|;)(?:ls|pwd|whoami|echo|cd|cat|find|grep|df|du|ps|adb|git|gh|python3?|pkg|curl|mkdir|rm|cp|mv)\\b").containsMatchIn(candidate)
        if (!hasShellHint) return null
        candidate
    }
    val cmd = rawCmd.trim().replace(Regex("^\\$\\s+", RegexOption.MULTILINE), "")
    if (cmd.isBlank() || cmd == "<command>" || (cmd.startsWith("<") && cmd.endsWith(">"))) return null
    return cmd
}

internal fun runVeniceTerminalCommand(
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
