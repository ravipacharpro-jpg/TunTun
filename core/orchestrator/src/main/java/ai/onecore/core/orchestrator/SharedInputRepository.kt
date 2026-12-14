package ai.onecore.core.orchestrator

import android.content.Intent
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Hands content shared from other apps (Android ACTION_SEND) to the chat composer.
 *
 * MainActivity parses the incoming intent here as soon as it is delivered - before the
 * Compose tree exists - and the chat screen consumes the pending value once it is
 * composed. A StateFlow (rather than a plain event) is used deliberately: a share that
 * arrived while the app was being created would otherwise be lost before any collector
 * subscribed.
 */
object SharedInputRepository {
    data class SharedInput(
        val text: String,
        val uris: List<Uri> = emptyList(),
    )

    private val _pending = MutableStateFlow<SharedInput?>(null)
    val pending: StateFlow<SharedInput?> = _pending.asStateFlow()

    /** Parse an ACTION_SEND / ACTION_SEND_MULTIPLE intent and stage it for the composer. */
    fun fromIntent(intent: Intent?) {
        if (intent == null) return
        val action = intent.action
        if (action != Intent.ACTION_SEND && action != Intent.ACTION_SEND_MULTIPLE) return

        val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.trim().orEmpty()
        val body = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
        val text = when {
            subject.isEmpty() -> body
            body.isEmpty() -> subject
            body.contains(subject, ignoreCase = true) -> body
            else -> "$subject\n$body"
        }

        val uris = mutableListOf<Uri>()
        if (action == Intent.ACTION_SEND) {
            getParcelableExtraCompat(intent, Intent.EXTRA_STREAM, Uri::class.java)?.let { uris.add(it) }
        } else {
            getParcelableArrayListExtraCompat(intent, Intent.EXTRA_STREAM)?.let { uris.addAll(it) }
        }
        // Some senders put media in ClipData instead of EXTRA_STREAM.
        if (uris.isEmpty()) {
            intent.clipData?.let { clip ->
                for (i in 0 until clip.itemCount) {
                    runCatching { clip.getItemAt(i)?.uri }?.getOrNull()?.let { uris.add(it) }
                }
            }
        }

        val unique = uris.distinctBy { it.toString() }
        if (text.isEmpty() && unique.isEmpty()) return
        _pending.value = SharedInput(text = text, uris = unique)
    }

    /** Called by the chat screen after it has applied the shared content. */
    fun consume() {
        _pending.value = null
    }

    @Suppress("DEPRECATION")
    private fun <T : android.os.Parcelable> getParcelableExtraCompat(
        intent: Intent,
        name: String,
        type: Class<T>,
    ): T? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        intent.getParcelableExtra(name, type)
    } else {
        intent.getParcelableExtra(name)
    }

    @Suppress("DEPRECATION")
    private fun getParcelableArrayListExtraCompat(intent: Intent, name: String): ArrayList<Uri>? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableArrayListExtra(name, Uri::class.java)
        } else {
            intent.getParcelableArrayListExtra(name)
        }
}
