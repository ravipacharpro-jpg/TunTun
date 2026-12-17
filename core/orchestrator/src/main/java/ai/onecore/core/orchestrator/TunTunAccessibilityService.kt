package ai.onecore.core.orchestrator

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.lang.ref.WeakReference

/**
 * Optional AccessibilityService that lets the Dynamic Island Voice Assistant
 * read screen text and perform navigation actions (Back, Home, Quick Settings, Tap by text).
 */
class TunTunAccessibilityService : AccessibilityService() {

    private var lastPairNotifyMs = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        instanceRef = WeakReference(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // When the user opens Wireless Debugging -> "Pair device with pairing code",
        // surface TunTun's notification automatically, like AntiGem does, so they can
        // type the code straight into the app without hunting for the button.
        val pkg = event?.packageName?.toString().orEmpty()
        if (!pkg.contains("settings", ignoreCase = true)) return
        val text = buildString {
            event?.text?.forEach { append(it).append(' ') }
            append(event?.contentDescription?.toString().orEmpty())
        }
        if (!text.contains("pair", ignoreCase = true)) return
        val now = System.currentTimeMillis()
        if (now - lastPairNotifyMs < 20_000L) return
        lastPairNotifyMs = now
        val code = Regex("\\b\\d{6}\\b").find(text)?.value
        val message = if (code != null) {
            "Pairing code $code detected — tap to send it to TunTun."
        } else {
            "Enter the 6-digit Wireless Debugging pairing code here."
        }
        TunTunAdbPairManager.startDiscoveryAndNotification(applicationContext, message)
    }

    override fun onInterrupt() {
        // No-op
    }

    override fun onDestroy() {
        if (instanceRef?.get() === this) {
            instanceRef = null
        }
        super.onDestroy()
    }

    companion object {
        @Volatile
        private var instanceRef: WeakReference<TunTunAccessibilityService>? = null

        fun isEnabled(): Boolean = instanceRef?.get() != null

        fun performBack(): Boolean =
            instanceRef?.get()?.performGlobalAction(GLOBAL_ACTION_BACK) ?: false

        fun performHome(): Boolean =
            instanceRef?.get()?.performGlobalAction(GLOBAL_ACTION_HOME) ?: false

        fun openNotifications(): Boolean =
            instanceRef?.get()?.performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS) ?: false

        fun openQuickSettings(): Boolean =
            instanceRef?.get()?.performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS) ?: false

        fun takeScreenshot(): Boolean =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                instanceRef?.get()?.performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT) ?: false
            } else {
                false
            }

        fun readScreenSummary(maxLines: Int = 18): String {
            val root = instanceRef?.get()?.rootInActiveWindow ?: return ""
            val collected = LinkedHashSet<String>()
            collectTexts(root, collected, maxLines)
            return collected.joinToString(". ")
        }

        fun clickByText(query: String): Boolean {
            val root = instanceRef?.get()?.rootInActiveWindow ?: return false
            val matches = root.findAccessibilityNodeInfosByText(query) ?: return false
            for (node in matches) {
                var current: AccessibilityNodeInfo? = node
                while (current != null) {
                    if (current.isClickable) {
                        return current.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    }
                    current = current.parent
                }
            }
            return false
        }

        data class ScreenElement(
            val index: Int,
            val role: String,
            val label: String,
            val centerX: Int,
            val centerY: Int,
            val clickable: Boolean,
            val editable: Boolean,
        )

        /**
         * Freefall-style indexed UI snapshot for the active Android window.
         * Returns a compact prompt-ready description + indexed element list.
         */
        fun readIndexedScreenState(maxElements: Int = 36): Pair<String, List<ScreenElement>> {
            val svc = instanceRef?.get() ?: return "" to emptyList()
            val root = svc.rootInActiveWindow ?: return "" to emptyList()
            val pkg = root.packageName?.toString().orEmpty()
            val elements = ArrayList<ScreenElement>(maxElements)
            val textSnippets = LinkedHashSet<String>()
            val rect = Rect()

            fun walk(node: AccessibilityNodeInfo?) {
                if (node == null) return
                if (!node.isVisibleToUser) return
                val rawText = node.text?.toString()?.trim().orEmpty()
                val rawDesc = node.contentDescription?.toString()?.trim().orEmpty()
                val hint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    node.hintText?.toString()?.trim().orEmpty()
                } else ""
                val label = rawText.ifBlank { rawDesc }.ifBlank { hint }.take(80)
                val isInteractive = node.isClickable || node.isEditable || node.isCheckable

                if (isInteractive && elements.size < maxElements && (label.isNotBlank() || node.isEditable)) {
                    node.getBoundsInScreen(rect)
                    if (rect.width() > 4 && rect.height() > 4) {
                        val cls = node.className?.toString()?.substringAfterLast('.')?.lowercase().orEmpty()
                        val role = when {
                            node.isEditable -> "input"
                            node.isCheckable -> "toggle"
                            cls.contains("button") -> "button"
                            else -> "item"
                        }
                        elements.add(
                            ScreenElement(
                                index = elements.size + 1,
                                role = role,
                                label = label.ifBlank { role },
                                centerX = rect.centerX(),
                                centerY = rect.centerY(),
                                clickable = node.isClickable,
                                editable = node.isEditable,
                            )
                        )
                    }
                } else if (label.length in 2..100 && textSnippets.size < 16) {
                    textSnippets.add(label)
                }

                for (i in 0 until node.childCount) {
                    walk(node.getChild(i))
                }
            }

            walk(root)
            val summary = buildString {
                if (pkg.isNotBlank()) appendLine("Active app: $pkg")
                if (elements.isNotEmpty()) {
                    appendLine("Interactive elements:")
                    elements.forEach { el ->
                        appendLine("#${el.index} [${el.role}] \"${el.label}\" (${el.centerX},${el.centerY})")
                    }
                }
                if (textSnippets.isNotEmpty()) {
                    appendLine("Visible text: ${textSnippets.joinToString(" | ")}")
                }
            }.trim()
            return summary to elements
        }

        fun clickAt(x: Float, y: Float): Boolean {
            val svc = instanceRef?.get() ?: return false
            if (x < 0f || y < 0f) return false
            val path = Path().apply { moveTo(x, y) }
            val stroke = GestureDescription.StrokeDescription(path, 0L, 60L)
            val gesture = GestureDescription.Builder().addStroke(stroke).build()
            return svc.dispatchGesture(gesture, null, null)
        }

        fun clickElement(index: Int, elements: List<ScreenElement>): Boolean {
            val target = elements.firstOrNull { it.index == index } ?: return false
            return clickAt(target.centerX.toFloat(), target.centerY.toFloat())
        }

        fun typeIntoElement(text: String, index: Int?, elements: List<ScreenElement>): Boolean {
            val svc = instanceRef?.get() ?: return false
            val root = svc.rootInActiveWindow ?: return false
            if (index != null) {
                elements.firstOrNull { it.index == index }?.let { el ->
                    clickAt(el.centerX.toFloat(), el.centerY.toFloat())
                }
            }
            val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
                ?: findFirstEditable(root)
                ?: return false
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
            }
            return focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        }

        private fun findFirstEditable(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
            if (node == null) return null
            if (node.isEditable && node.isVisibleToUser) return node
            for (i in 0 until node.childCount) {
                findFirstEditable(node.getChild(i))?.let { return it }
            }
            return null
        }

        fun scrollScreen(direction: String): Boolean {
            val svc = instanceRef?.get() ?: return false
            val dm = svc.resources.displayMetrics
            val cx = dm.widthPixels / 2f
            val down = !direction.equals("up", ignoreCase = true)
            val startY = if (down) dm.heightPixels * 0.72f else dm.heightPixels * 0.30f
            val endY = if (down) dm.heightPixels * 0.28f else dm.heightPixels * 0.74f
            val path = Path().apply {
                moveTo(cx, startY)
                lineTo(cx, endY)
            }
            val stroke = GestureDescription.StrokeDescription(path, 0L, 260L)
            val gesture = GestureDescription.Builder().addStroke(stroke).build()
            return svc.dispatchGesture(gesture, null, null)
        }

        fun performRecents(): Boolean =
            instanceRef?.get()?.performGlobalAction(GLOBAL_ACTION_RECENTS) ?: false

        fun openAppByName(context: Context, query: String): Boolean {
            val q = query.trim().lowercase()
            if (q.isBlank()) return false
            val pm = context.packageManager
            val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val apps = pm.queryIntentActivities(mainIntent, 0)
            val match = apps.firstOrNull { ri ->
                val label = ri.loadLabel(pm)?.toString().orEmpty().lowercase()
                label == q
            } ?: apps.firstOrNull { ri ->
                val label = ri.loadLabel(pm)?.toString().orEmpty().lowercase()
                val pkg = ri.activityInfo?.packageName.orEmpty().lowercase()
                label.contains(q) || pkg.contains(q)
            } ?: return false
            val launch = pm.getLaunchIntentForPackage(match.activityInfo.packageName) ?: return false
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return runCatching { context.startActivity(launch); true }.getOrDefault(false)
        }

        private fun collectTexts(
            node: AccessibilityNodeInfo?,
            out: MutableSet<String>,
            maxItems: Int,
        ) {
            if (node == null || out.size >= maxItems) return
            val text = node.text?.toString()?.trim()
            val desc = node.contentDescription?.toString()?.trim()
            val candidate = text?.takeIf { it.length in 2..120 } ?: desc?.takeIf { it.length in 2..120 }
            if (candidate != null) {
                out.add(candidate)
            }
            for (i in 0 until node.childCount) {
                if (out.size >= maxItems) break
                collectTexts(node.getChild(i), out, maxItems)
            }
        }
    }
}
