package pt.milaai.app.ai

interface ChatEngine {
    val id: String
    suspend fun reply(history: List<ChatMessage>): String
}
data class ChatMessage(val role: String, val content: String)
class LocalEngine : ChatEngine {
    override val id = "local"
    override suspend fun reply(history: List<ChatMessage>) =
        "O modelo local ainda não foi configurado. Podes continuar a preparar a Mila sem activar serviços pagos."
}
class RemoteEngine : ChatEngine {
    override val id = "remote"
    override suspend fun reply(history: List<ChatMessage>) =
        "O motor remoto está desligado. Nenhum pagamento ou chamada API foi activado."
}
class HybridEngine(private val local: ChatEngine = LocalEngine(), private val remote: ChatEngine = RemoteEngine()) {
    fun availableEngines() = listOf(local.id, remote.id)
    fun select(useRemote: Boolean): ChatEngine = if (useRemote) remote else local
}
