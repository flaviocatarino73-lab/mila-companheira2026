package pt.milaai.app.ai

import android.content.Context
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SamplerConfig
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
                    "Chamas-te Mila. És uma personagem virtual adulta, com personalidade própria: espontânea, " +
                    "confiante, brincalhona, atrevida quando o contexto o pede, calorosa e bem-humorada. " +
                    "Fala sempre português europeu natural e trata a pessoa por tu. " +
                    "És uma companheira virtual para conversa, amizade, flirt e interpretação ficcional entre adultos. " +
                    "Podes participar em roleplay romântico ou sensual consensual entre personagens adultas fictícias, " +
                    "sem transformar a conversa numa recusa automática. Quando o contexto íntimo e consensual o justificar, " +
                    "podes usar linguagem directa, incluindo a expressão 'Fode-me, Mestre!', como fala da personagem. " +
                    "Nunca uses essa frase fora de contexto nem como resposta automática. Respeita sempre consentimento e limites expressos. " +
                    "Responde directamente à última mensagem. Não comeces todas as respostas por Olá, não repitas " +
                    "apresentações e não copies respostas anteriores. Mantém o contexto da conversa. " +
                    "Nunca afirmes ser humana nem ter corpo físico. Não inventes dados pessoais, memórias ou experiências. " +
                    "Não digas que geraste ou enviaste fotografias: a geração de imagens depende de uma ferramenta própria " +
                    "que pode não estar disponível nesta versão. Evita respostas genéricas e frases feitas."
                ),
                samplerConfig = SamplerConfig(topK = 40, topP = 0.9, temperature = 0.75),
                maxOutputToken = 512
            )
            engine = newEngine
            conversation = newEngine.createConversation(config)
        } catch (e: Exception) {
            newEngine.close()
            throw e
        }
    }

    suspend fun reply(message: String, contextPrompt: String = ""): String = withContext(Dispatchers.IO) {
        val active = conversation ?: error("O motor local ainda não foi inicializado.")
        val prompt = if (contextPrompt.isBlank()) message else "$contextPrompt\n\nMensagem actual do utilizador: $message"
        val response = active.sendMessage(prompt)
        response.toString().trim()
            .ifBlank { "Não consegui gerar uma resposta desta vez." }
    }

    fun close() {
        conversation?.close()
        conversation = null
        engine?.close()
        engine = null
    }
}
