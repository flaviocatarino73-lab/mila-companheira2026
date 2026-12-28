package pt.milaai.app.ai

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class GroqMilaRuntime(private val context: Context) {
    companion object { private const val ALIAS = "mila_groq_key"; private const val MODEL = "openai/gpt-oss-120b" }
    private val prefs = context.getSharedPreferences("mila_cloud", Context.MODE_PRIVATE)
    private fun secret(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        return gen.generateKey()
    }
    fun saveKey(value: String) {
        if (value.isBlank()) { prefs.edit().clear().apply(); return }
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, secret())
        val bytes = c.doFinal(value.trim().toByteArray())
        prefs.edit().putString("iv", Base64.encodeToString(c.iv, Base64.NO_WRAP))
            .putString("data", Base64.encodeToString(bytes, Base64.NO_WRAP)).apply()
    }
    private fun key(): String? = try {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, secret(), GCMParameterSpec(128, Base64.decode(prefs.getString("iv", ""), Base64.NO_WRAP)))
        String(c.doFinal(Base64.decode(prefs.getString("data", ""), Base64.NO_WRAP)))
    } catch (_: Exception) { null }
    fun hasKey() = !key().isNullOrBlank()
    suspend fun reply(system: String, history: List<Pair<String,String>>, user: String): String = withContext(Dispatchers.IO) {
        val token = key() ?: error("Configura primeiro a chave gratuita da Groq.")
        val msgs = JSONArray().put(JSONObject().put("role","system").put("content",system))
        history.takeLast(10).forEach { msgs.put(JSONObject().put("role",it.first).put("content",it.second)) }
        msgs.put(JSONObject().put("role","user").put("content",user))
        val body = JSONObject().put("model",MODEL).put("messages",msgs).put("temperature",0.7).put("max_tokens",700)
        val conn = URL("https://api.groq.com/openai/v1/chat/completions").openConnection() as HttpURLConnection
        conn.requestMethod="POST"; conn.connectTimeout=20000; conn.readTimeout=90000; conn.doOutput=true
        conn.setRequestProperty("Authorization","Bearer $token"); conn.setRequestProperty("Content-Type","application/json")
        try {
            conn.outputStream.use { it.write(body.toString().toByteArray()) }
            val code=conn.responseCode
            val stream=if(code in 200..299) conn.inputStream else conn.errorStream
            val raw=stream.bufferedReader().use { it.readText() }
            if(code==429) error("Limite gratuito da Groq atingido. Aguarda a reposição ou usa o modo local.")
            if(code !in 200..299) error("Erro Groq HTTP $code: ${raw.take(240)}")
            return JSONObject(raw).getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content").trim()
        } finally { conn.disconnect() }
    }
}
