package pt.milaai.app.ai

import android.content.Context
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

class LocalMilaRuntime(private val context: Context) {
    companion object {
        const val MODEL_NAME = "Qwen2_0.5B_Instruct.litertlm"
        const val MODEL_URL = "https://huggingface.co/litert-community/Qwen2-0.5B-Instruct/resolve/main/Qwen2_0.5B_Instruct.litertlm"
    }

    private val modelFile = File(File(context.filesDir, "models"), MODEL_NAME)
    private var engine: Engine? = null
    private var conversation: Conversation? = null

    fun hasModel(): Boolean = modelFile.exists() && modelFile.length() > 100_000_000L

    suspend fun downloadModel(onProgress: (Int) -> Unit) = withContext(Dispatchers.IO) {
        modelFile.parentFile?.mkdirs()
        val temp = File(modelFile.parentFile, "$MODEL_NAME.download")
        val connection = (URL(MODEL_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 30_000
            readTimeout = 60_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "MilaAI-Android")
        }
        try {
            connection.connect()
            val code = connection.responseCode
            if (code !in 200..299) error("O servidor respondeu com HTTP $code")
            val total = connection.contentLengthLong
            BufferedInputStream(connection.inputStream).use { input ->
                FileOutputStream(temp).use { output ->
                    val buffer = ByteArray(1024 * 1024)
                    var downloaded = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        downloaded += count
                        if (total > 0) onProgress(((downloaded * 100) / total).toInt().coerceIn(0, 100))
                    }
                    output.fd.sync()
                }
            }
            if (temp.length() < 100_000_000L) error("O ficheiro descarregado parece incompleto.")
            if (modelFile.exists()) modelFile.delete()
            if (!temp.renameTo(modelFile)) error("Não foi possível guardar o modelo no telemóvel.")
            onProgress(100)
        } catch (e: Exception) {
            temp.delete()
            throw e
        } finally {
            connection.disconnect()
        }
    }

    suspend fun initialize() = withContext(Dispatchers.IO) {
        check(hasModel()) { "Descarrega primeiro o modelo local." }
        if (engine != null && conversation != null) return@withContext
        val newEngine = Engine(EngineConfig(modelPath = modelFile.absolutePath, backend = Backend.CPU()))
        try {
            newEngine.initialize()
            val config = ConversationConfig(
                systemInstruction = Contents.of(
                    "O teu nome é Mila. És uma companheira virtual fictícia, adulta, simpática, directa e bem-humorada. " +
                    "Responde em português europeu, com naturalidade e sem dizer que és uma pessoa real. " +
                    "Mantém as respostas úteis, calorosas e concisas. Não inventes memórias nem factos sobre o utilizador."
                )
            )
            engine = newEngine
            conversation = newEngine.createConversation(config)
        } catch (e: Exception) {
            newEngine.close()
            throw e
        }
    }

    suspend fun reply(message: String): String = withContext(Dispatchers.IO) {
        val active = conversation ?: error("O motor local ainda não foi inicializado.")
        val answer = StringBuilder()
        active.sendMessageStream(message).collect { answer.append(it) }
        answer.toString().trim().ifBlank { "Não consegui gerar uma resposta desta vez." }
    }

    fun close() {
        conversation?.close()
        conversation = null
        engine?.close()
        engine = null
    }
}
