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

    fun observe(message: String) {
        val clean = message.trim().replace(Regex("\\s+"), " ")
        val lower = clean.lowercase(Locale.ROOT)
        val cues = listOf("gosto de ", "prefiro ", "não gosto de ", "nao gosto de ", "odeio ", "quero que ")
        if (clean.length !in 12..180 || cues.none { lower.contains(it) }) return
        val fact = clean.take(180)
        val facts = all().toMutableList()
        if (facts.none { it.equals(fact, ignoreCase = true) }) {
            facts.add(fact)
            prefs.edit().putString("facts", JSONArray(facts.takeLast(100)).toString()).apply()
        }
    }

    fun clear() { prefs.edit().remove("facts").apply() }
}
