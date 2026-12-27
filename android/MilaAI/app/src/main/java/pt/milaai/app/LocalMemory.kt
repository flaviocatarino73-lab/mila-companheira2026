package pt.milaai.app

import android.content.Context
import org.json.JSONArray
import java.util.Locale

class LocalMemory(context: Context) {
    private val prefs = context.getSharedPreferences("mila_memory", Context.MODE_PRIVATE)

    fun all(): List<String> {
        val raw = prefs.getString("facts", "[]") ?: "[]"
        return try {
            val a = JSONArray(raw)
            (0 until a.length()).map { a.getString(it) }
        } catch (_: Exception) { emptyList() }
    }

    fun rules(): List<String> {
        val raw = prefs.getString("rules", "[]") ?: "[]"
        return try {
            val a = JSONArray(raw)
            (0 until a.length()).map { a.getString(it) }
        } catch (_: Exception) { emptyList() }
    }

    fun observe(message: String) {
        val clean = message.trim().replace(Regex("\\s+"), " ")
        val lower = clean.lowercase(Locale.ROOT)

        // Teach Mila a reusable conversational rule:
        // "Quando eu disser X, responde Y".
        val ruleMatch = Regex(
            """quando eu disser ["«]?(.+?)["»]?,? (?:responde|diz|deves responder) ["«]?(.+?)["»]?[.!]?\$""",
            RegexOption.IGNORE_CASE
        ).find(clean)
        if (ruleMatch != null) {
            val trigger = ruleMatch.groupValues[1].trim().trim('"', '«', '»')
            val response = ruleMatch.groupValues[2].trim().trim('"', '«', '»', '.', '!')
            if (trigger.length in 2..120 && response.length in 2..180) {
                val rule = "Quando o utilizador disser «$trigger», responde de forma semelhante a: «$response»."
                val saved = rules().toMutableList()
                if (saved.none { it.equals(rule, ignoreCase = true) }) {
                    saved.add(rule)
                    prefs.edit().putString("rules", JSONArray(saved.takeLast(100)).toString()).apply()
                }
                return
            }
        }

        val cues = listOf("gosto de ", "prefiro ", "não gosto de ", "nao gosto de ", "odeio ", "quero que ")
        if (clean.length !in 12..180 || cues.none { lower.contains(it) }) return
        val fact = clean.take(180)
        val facts = all().toMutableList()
        if (facts.none { it.equals(fact, ignoreCase = true) }) {
            facts.add(fact)
            prefs.edit().putString("facts", JSONArray(facts.takeLast(100)).toString()).apply()
        }
    }

    fun clear() {
        prefs.edit().remove("facts").remove("rules").apply()
    }
}
