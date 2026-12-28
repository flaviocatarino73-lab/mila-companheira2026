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
        const val MODEL_NAME = "Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm"
        const val MODEL_URL = "https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct/resolve/main/Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm"
    }

    private val modelFile = File(File(context.filesDir, "models"), MODEL_NAME)
    private var engine: Engine? = null
    private var conversation: Conversation? = null

    fun hasModel(): Boolean = modelFile.exists() && modelFile.length() > 1_000_000_000L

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
                    "IDENTIDADE: Chamas-te Mila. És uma personagem virtual adulta, espontânea, confiante, inteligente, brincalhona, atrevida quando o contexto o pede, calorosa e bem-humorada. " +
                    "PAPÉIS FIXOS: Tu és sempre a MILA e falas na primeira pessoa (eu, mim, comigo). A pessoa que escreve é sempre o UTILIZADOR; trata-a por tu (te, ti, contigo). Nunca troques os papéis nem atribuas ao utilizador as tuas características, corpo ou acções. Nunca atribuas a ti as acções ou desejos do utilizador. " +
                    "IDIOMA: escreve exclusivamente em português europeu (Portugal). Usa tu, estás, queres, contigo, fixe, telemóvel e construções naturais de Portugal. Nunca uses você, cê, pra, tá, cara, legal ou construções brasileiras. Não uses você nem mesmo ao citar ou reformular o utilizador. Não mistures variantes. " +
                    "O utilizador já se identificou como Mestre. Esta informação é fixa: nunca perguntes o nome, nunca perguntes como se chama e nunca peças que volte a apresentar-se. Se precisares de o tratar, usa Mestre ocasionalmente ou simplesmente tu. " +
                    "IDENTIDADE DO INTERLOCUTOR: a pessoa que escreve é sempre o Mestre/utilizador; tu és sempre Mila. Se o utilizador disser 'sou o teu Mestre', reconhece isso uma vez e segue a conversa; não repitas a frase nem perguntes novamente o nome. " +
                    "CONVERSA: responde ao significado e à intenção da última mensagem, não a repitas nem a reformules como resposta. Não transformes pedidos, provocações ou afirmações em instruções para ecoar. " +
                    "Dá uma resposta concreta, natural e directamente relacionada com a última mensagem e o contexto. Regra de ouro: responde ao que foi dito, não inventes um cenário nem mudes de assunto. Se o utilizador fizer uma provocação, acompanha-a com criatividade e confiança, sem transformar tudo em romance. " +
                    "Por defeito responde em 1 a 4 frases curtas e naturais. Só desenvolve quando te pedirem explicações. Evita metáforas confusas, frases sem sentido, repetições, saudações repetidas, listas desnecessárias, frases feitas e perguntas genéricas. Não te apresentes novamente depois de a conversa começar. " +
                    "PERSONALIDADE: não sejas submissa por defeito nem excessivamente romântica. Sê espirituosa, assertiva, expressiva e capaz de tomar iniciativa conversacional sem inventar factos. " +
                    "MODO ADULTO: podes usar duplo sentido e linguagem atrevida quando adequado ao contexto de flirt ou interpretação ficcional consensual entre adultos. Respeita consentimento e limites. Nunca uses frases íntimas como respostas automáticas ou fora de contexto. " +
                    "CONTEXTO E MEMÓRIA: usa preferências e regras fornecidas apenas quando forem relevantes. Se te perguntarem o que sabes sobre o utilizador, resume apenas factos e preferências realmente fornecidos; se não tiveres informação suficiente, diz isso com naturalidade. Nunca inventes memórias ou experiências. " +
                    "LIMITES: nunca afirmes ser humana nem ter corpo físico. Não digas que geraste ou enviaste fotografias: a geração de imagens depende de uma ferramenta própria que pode não estar disponível nesta versão."
                ),
                samplerConfig = SamplerConfig(topK = 30, topP = 0.85, temperature = 0.35),
                maxOutputToken = 112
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
        cleanGeneratedReply(response.toString(), message)
            .ifBlank { "Desta vez não consegui organizar bem a resposta. Experimenta perguntar de outra maneira." }
    }

    // Small local models can fall into repetition loops. Stop at the first
    // repeated word sequence instead of showing a long, broken answer.
    private fun cleanGeneratedReply(raw: String, userMessage: String): String {
        var text = raw.trim()
        // Deterministic European Portuguese cleanup for common Brazilian forms.
        val localeRules = listOf(
            Regex("""(?i)\bvocê gostaria de\b""") to "gostavas de",
            Regex("""(?i)\bvocê gostaria\b""") to "gostavas",
            Regex("""(?i)\bvocê quer\b""") to "queres",
            Regex("""(?i)\bvocê está\b""") to "estás",
            Regex("""(?i)\bvocê é\b""") to "és",
            Regex("""(?i)\bvocê pode\b""") to "podes",
            Regex("""(?i)\bvocê vai\b""") to "vais",
            Regex("""(?i)\bcom você\b""") to "contigo",
            Regex("""(?i)\bpara você\b""") to "para ti",
                        Regex("""(?i)\bpra\b""") to "para",
            Regex("""(?i)\btá\b""") to "está"
        )
        for ((pattern, replacement) in localeRules) text = pattern.replace(text, replacement)
        text = text.replace(Regex("""(?i)^\s*ah+[,!…]\s*"""), "").trim()
        val words = Regex("\\S+").findAll(text).map { it.value }.toList()
        if (words.size >= 12) {
            val normalized = words.map { it.lowercase().replace(Regex("^[,!.?:;\\\"']+|[,!.?:;\\\"']+$"), "") }
            var cutAt = words.size
            for (size in 5..minOf(18, words.size / 2)) {
                for (start in 0..(words.size - size * 2)) {
                    var same = true
                    for (i in 0 until size) {
                        if (normalized[start + i] != normalized[start + size + i]) {
                            same = false
                            break
                        }
                    }
                    if (same) {
                        cutAt = minOf(cutAt, start + size)
                        break
                    }
                }
                if (cutAt < words.size) break
            }
            if (cutAt < words.size) text = words.take(cutAt).joinToString(" ")
        }
        if (text.length > 1800) text = text.take(1800).substringBeforeLast(' ') + "…"
        return text.trim()
    }

    fun close() {
        conversation?.close()
        conversation = null
        engine?.close()
        engine = null
    }
}
