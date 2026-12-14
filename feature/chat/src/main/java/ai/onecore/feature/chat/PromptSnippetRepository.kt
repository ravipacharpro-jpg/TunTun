package ai.onecore.feature.chat

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** A reusable prompt the user can drop into the composer with one tap. */
data class PromptSnippet(
    val id: String,
    val title: String,
    val body: String,
    val useCount: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
)

/**
 * Tiny SharedPreferences-backed store for the Prompt Library.
 *
 * Kept deliberately dependency-free (org.json ships with Android) and synchronous:
 * the whole library is a few kilobytes, so a read on first composition and a write
 * on edit/delete are cheaper than spinning up a database for it.
 */
class PromptSnippetRepository(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("onecore_prompt_snippets", Context.MODE_PRIVATE)

    fun load(): List<PromptSnippet> {
        val raw = prefs.getString(KEY_SNIPPETS, null) ?: return defaults()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                runCatching {
                    val obj = arr.getJSONObject(i)
                    PromptSnippet(
                        id = obj.optString("id", "snippet_$i"),
                        title = obj.optString("title", "Untitled"),
                        body = obj.optString("body", ""),
                        useCount = obj.optInt("useCount", 0),
                        createdAt = obj.optLong("createdAt", 0L),
                    )
                }.getOrNull()
            }.filter { it.body.isNotBlank() }
        }.getOrDefault(defaults())
    }

    fun save(snippets: List<PromptSnippet>) {
        val arr = JSONArray()
        snippets.forEach { s ->
            val obj = JSONObject()
            obj.put("id", s.id)
            obj.put("title", s.title)
            obj.put("body", s.body)
            obj.put("useCount", s.useCount)
            obj.put("createdAt", s.createdAt)
            arr.put(obj)
        }
        prefs.edit().putString(KEY_SNIPPETS, arr.toString()).apply()
    }

    /** Prompts that are used more often float to the top of the library. */
    fun sorted(snippets: List<PromptSnippet>): List<PromptSnippet> =
        snippets.sortedWith(compareByDescending<PromptSnippet> { it.useCount }.thenBy { it.title.lowercase() })

    private fun defaults(): List<PromptSnippet> = listOf(
        PromptSnippet("default_review", "Review my changes", "Review the changes I just made. Point out bugs, edge cases and anything I missed, then suggest concrete fixes.", 0, 0L),
        PromptSnippet("default_explain", "Explain simply", "Explain this like I'm new to the topic. Use a short example and avoid jargon.", 0, 0L),
        PromptSnippet("default_test", "Write tests", "Write focused tests for the code above. Cover the happy path and the most important edge cases.", 0, 0L),
        PromptSnippet("default_fix", "Fix the error", "Find the root cause of this error, fix it, and explain why the fix works.", 0, 0L),
    )

    private companion object {
        const val KEY_SNIPPETS = "snippets_json"
    }
}
