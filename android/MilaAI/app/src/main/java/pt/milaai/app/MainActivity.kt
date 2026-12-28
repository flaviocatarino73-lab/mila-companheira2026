package pt.milaai.app

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import kotlinx.coroutines.launch
import org.json.JSONArray
import pt.milaai.app.ai.LocalMilaRuntime
import pt.milaai.app.ai.GroqMilaRuntime
import pt.milaai.app.ai.GroqMilaRuntime

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MilaHome(applicationContext) }
    }
}

private fun isIntimateContext(userText: String, answer: String, modeId: String): Boolean {
    if (modeId == "sedutora") return true
    val cues = listOf(
        "sensual", "íntim", "intim", "tesão", "tesao", "excita", "desejo",
        "beij", "carícia", "caricia", "cama", "sexo", "foder", "fode",
        "roleplay adulto", "provoc"
    )
    val content = "$userText $answer".lowercase()
    return cues.any { content.contains(it) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MilaHome(context: Context) {
    val prefs = remember { context.getSharedPreferences("mila_local", Context.MODE_PRIVATE) }
    val memory = remember { LocalMemory(context) }
    val runtime = remember { LocalMilaRuntime(context) }
    val groq = remember { GroqMilaRuntime(context) }
    var cloudEnabled by remember { mutableStateOf(prefs.getBoolean("cloud_enabled", false)) }
    var groqKeyDraft by remember { mutableStateOf("") }
    val groq = remember { GroqMilaRuntime(context) }
    var cloudEnabled by remember { mutableStateOf(prefs.getBoolean("cloud_enabled", false)) }
    var groqKeyDraft by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val messages = remember {
        mutableStateListOf<String>().apply {
            try {
                val json = JSONArray(prefs.getString("messages", "[]"))
                for (i in 0 until json.length()) add(json.getString(i))
            } catch (_: Exception) {}
            if (isEmpty()) add("Mila: Olá! Escolhe como te apetece conversar e começamos.")
        }
    }
    var draft by remember { mutableStateOf("") }
    var modeId by remember { mutableStateOf(prefs.getString("mode", "companhia") ?: "companhia") }
    var section by remember { mutableStateOf("Conversa") }
    val voiceTag = "pt-PT"
    LaunchedEffect(Unit) { prefs.edit().putString("voice_language", "pt-PT").apply() }
    var voiceReady by remember { mutableStateOf(false) }
    var audioEnabled by remember { mutableStateOf(prefs.getBoolean("audio_enabled", true)) }
    val voice = remember { MilaVoice(context) { voiceReady = it } }
    DisposableEffect(voice) { onDispose { voice.close() } }
    var modelReady by remember { mutableStateOf(runtime.hasModel()) }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf(if (runtime.hasModel()) "Modelo encontrado. A preparar…" else "Modelo local por descarregar.") }
    var memoryRevision by remember { mutableIntStateOf(0) }
    val mode = milaModes.firstOrNull { it.id == modeId } ?: milaModes.first()

    fun saveMessages() {
        val json = JSONArray()
        messages.forEach { json.put(it) }
        prefs.edit().putString("messages", json.toString()).apply()
    }

    LaunchedEffect(modelReady) {
        if (modelReady && !busy) {
            busy = true
            status = "A carregar o modelo no telemóvel…"
            try { runtime.initialize(); status = "Mila pronta. Conversa local activa." }
            catch (e: Exception) { status = "Falha ao iniciar: ${e.message ?: "erro desconhecido"}" }
            finally { busy = false }
        }
    }

    fun send() {
        val text = draft.trim()
        if (text.isEmpty() || busy || (!modelReady && !(cloudEnabled && groq.hasKey()))) return
        messages.add("Tu: $text")
        draft = ""
        keyboard?.hide()
        memory.observe(text)
        memoryRevision++
        saveMessages()
        scope.launch {
            busy = true
            status = "A Mila está a pensar…"
            try {
                val facts = memory.all().joinToString("\n") { "- $it" }
                val rules = memory.rules().joinToString("\n") { "- $it" }
                val recentHistory = messages
                    .dropLast(1)
                    .takeLast(8)
                    .joinToString("\n") { line ->
                        when {
                            line.startsWith("Tu:") -> "UTILIZADOR: ${line.removePrefix("Tu:").trim()}"
                            line.startsWith("Mila:") -> "MILA: ${line.removePrefix("Mila:").trim()}"
                            else -> ""
                        }
                    }
                val contextPrompt = "IDENTIDADE E PAPÉIS (REGRA ABSOLUTA):\n" +
                    "A personagem que responde é MILA. O interlocutor é o UTILIZADOR.\n" +
                    "MILA fala sempre na primeira pessoa quando fala de si: eu, mim, comigo.\n" +
                    "MILA trata o interlocutor por tu e fala com ele na segunda pessoa: tu, te, ti, contigo.\n" +
                    "Nunca troques os papéis. Nunca atribuas ao utilizador o corpo, desejos, roupa, acções ou falas da Mila. Nunca atribuas à Mila as acções ou palavras do utilizador.\n" +
                    "Quando o utilizador diz 'quero X contigo', isso é um desejo do utilizador dirigido à Mila; não reformules como se a Mila quisesse X.\n" +
                    "Não comeces por repetir a mensagem do utilizador. Responde como Mila, directamente, com uma reacção própria e coerente.\n" +
                    "HISTÓRICO RECENTE, com os intervenientes identificados: \n$recentHistory\n" +
                    "${mode.instruction}\n" +
                    "Preferências lembradas (usa apenas se relevantes):\n$facts\n" +
                    "Regras ensinadas pelo utilizador (segue-as quando adequadas):\n$rules"
                val history = messages.dropLast(1).takeLast(10).mapNotNull { line ->
                    when {
                        line.startsWith("Tu:") -> "user" to line.removePrefix("Tu:").trim()
                        line.startsWith("Mila:") -> "assistant" to line.removePrefix("Mila:").trim()
                        else -> null
                    }
                }
                val answer = if (cloudEnabled) {
                    groq.reply("És Mila. Fala sempre português europeu, trata o interlocutor por tu e sabe que ele é o Mestre. Nunca perguntes o nome. Tu és Mila; quem escreve é o utilizador. Responde directamente. " + contextPrompt, history, text)
                } else runtime.reply(text, contextPrompt)
                messages.add("Mila: $answer")
                voice.setLanguage(voiceTag)
                if (audioEnabled) voice.speak(answer, isIntimateContext(text, answer, modeId))
            } catch (e: Exception) {
                messages.add("Sistema: Não foi possível obter resposta: ${e.message ?: "erro desconhecido"}")
            } finally {
                saveMessages()
                busy = false
                status = "Mila pronta · ${mode.title}"
            }
        }
    }

    MaterialTheme {
        Scaffold(topBar = {
            TopAppBar(title = { Column {
                Text("Mila AI")
                Text("Companhia, conversa e inteligência", style = MaterialTheme.typography.labelSmall)
            } })
        }) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 14.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Conversa", "Memória", "Voz", "Motor IA").forEach {
                        FilterChip(selected = section == it, onClick = { section = it }, label = { Text(it) })
                    }
                }
                if (section == "Conversa") {
                    Text("Como queres a Mila?", style = MaterialTheme.typography.titleSmall)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        milaModes.take(3).forEach { m ->
                            FilterChip(selected = modeId == m.id, onClick = {
                                modeId = m.id; prefs.edit().putString("mode", m.id).apply()
                            }, label = { Text(m.title) })
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        milaModes.drop(3).forEach { m ->
                            FilterChip(selected = modeId == m.id, onClick = {
                                modeId = m.id; prefs.edit().putString("mode", m.id).apply()
                            }, label = { Text(m.title) })
                        }
                    }
                    Text(mode.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                    Text(status, style = MaterialTheme.typography.labelMedium)
                    if (!modelReady) {
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp)) {
                                Text("O modelo avançado ocupa cerca de 1,6 GB. Requer pelo menos 6 GB de memória no dispositivo e é descarregado uma vez.")
                                Button(enabled = !busy, onClick = {
                                    scope.launch {
                                        busy = true; progress = 0; status = "A descarregar o modelo…"
                                        try { runtime.downloadModel { progress = it }; modelReady = true }
                                        catch (e: Exception) { status = "Falha no download: ${e.message ?: "verifica a ligação"}" }
                                        finally { busy = false }
                                    }
                                }) { Text("Descarregar modelo") }
                                if (busy) LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
                                if (progress > 0) Text("$progress%")
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = {
                            audioEnabled = !audioEnabled
                            prefs.edit().putBoolean("audio_enabled", audioEnabled).apply()
                            if (!audioEnabled) voice.stop()
                        }) { Text(if (audioEnabled) "🔊 Áudio ligado" else "🔇 Áudio silenciado") }
                    }
                    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        items(messages) { line ->
                            val mine = line.startsWith("Tu:")
                            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(
                                containerColor = if (mine) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant
                            )) { Text(line.substringAfter(": "), Modifier.padding(horizontal = 16.dp, vertical = 13.dp)) }
                        }
                    }
                    Surface(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 10.dp),
                        shape = RoundedCornerShape(30.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        tonalElevation = 2.dp
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 7.dp, top = 7.dp, bottom = 7.dp),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("✎", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.secondary)
                            Box(Modifier.weight(1f).padding(vertical = 10.dp)) {
                                if (draft.isEmpty()) Text("Escreve uma mensagem…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                BasicTextField(
                                    value = draft,
                                    onValueChange = { draft = it },
                                    modifier = Modifier.fillMaxWidth(),
                                    enabled = (modelReady || (cloudEnabled && groq.hasKey())) && !busy,
                                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                    keyboardActions = KeyboardActions(onSend = { send() }),
                                    maxLines = 4
                                )
                            }
                            FilledIconButton(
                                onClick = { send() },
                                enabled = (modelReady || (cloudEnabled && groq.hasKey())) && !busy && draft.isNotBlank(),
                                modifier = Modifier.size(48.dp)
                            ) { Text("➤", style = MaterialTheme.typography.titleMedium) }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                } else if (section == "Motor IA") {
                    Text("Motor de inteligência", style = MaterialTheme.typography.titleLarge)
                    Text("Local: Qwen no telemóvel. Online: GPT-OSS 120B através do plano gratuito da Groq.")
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Switch(checked = cloudEnabled, onCheckedChange = { cloudEnabled = it; prefs.edit().putBoolean("cloud_enabled", it).apply() })
                        Spacer(Modifier.width(8.dp))
                        Text(if (cloudEnabled) "Motor online seleccionado" else "Motor local seleccionado")
                    }
                    Text("O plano gratuito tem limites. Não escolhas planos pagos nem associes pagamento.")
                    OutlinedTextField(value = groqKeyDraft, onValueChange = { groqKeyDraft = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Chave API Groq") }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { groq.saveKey(groqKeyDraft); groqKeyDraft = ""; status = "Chave guardada de forma cifrada." }, enabled = groqKeyDraft.isNotBlank()) { Text("Guardar chave") }
                        OutlinedButton(onClick = { groq.saveKey(""); cloudEnabled = false; prefs.edit().putBoolean("cloud_enabled", false).apply(); status = "Chave apagada. Motor local seleccionado." }) { Text("Apagar chave") }
                    }
                    Text(if (groq.hasKey()) "Chave configurada neste dispositivo." else "Ainda não existe chave configurada.")
                    TextButton(onClick = { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://console.groq.com/keys"))) }) { Text("Criar chave gratuita na Groq") }
                } else {
                    val facts = memory.all()
                    val rules = memory.rules()
                    Text("Memória local", style = MaterialTheme.typography.titleLarge)
                    Text("A Mila guarda localmente preferências expressas de forma clara. Revê e apaga quando quiseres.")
                    if (facts.isEmpty() && rules.isEmpty()) Text("Ainda não existem preferências ou regras guardadas.")
                    else LazyColumn(Modifier.weight(1f)) {
                        if (facts.isNotEmpty()) item { Text("Preferências", style = MaterialTheme.typography.titleMedium) }
                        items(facts) { fact -> ListItem(headlineContent = { Text(fact) }) }
                        if (rules.isNotEmpty()) item { Text("Regras que ensinaste", style = MaterialTheme.typography.titleMedium) }
                        items(rules) { rule -> ListItem(headlineContent = { Text(rule) }) }
                    }
                    OutlinedButton(onClick = { memory.clear(); memoryRevision++ }) { Text("Apagar memórias") }
                    Text("Podes ensinar uma regra escrevendo: Quando eu disser «X», responde «Y». Confirma as regras nesta página.")
                }
            }
        }
    }
}
