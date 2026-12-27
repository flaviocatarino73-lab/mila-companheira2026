package pt.milaai.app

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.json.JSONArray
import pt.milaai.app.ai.LocalMilaRuntime

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MilaHome(applicationContext) }
    }
}

@Composable
private fun MilaHome(context: Context) {
    val prefs = remember { context.getSharedPreferences("mila_local", Context.MODE_PRIVATE) }
    val runtime = remember { LocalMilaRuntime(context) }
    val scope = rememberCoroutineScope()
    val messages = remember {
        mutableStateListOf<String>().apply {
            val saved = prefs.getString("messages", null)
            if (saved != null) {
                try {
                    val json = JSONArray(saved)
                    for (i in 0 until json.length()) add(json.getString(i))
                } catch (_: Exception) { clear() }
            }
            if (isEmpty()) add("Mila: Olá! Sou a Mila. O motor local pode ser preparado nesta aplicação.")
        }
    }
    var draft by remember { mutableStateOf("") }
    var section by remember { mutableStateOf("Conversa") }
    var modelReady by remember { mutableStateOf(runtime.hasModel()) }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableIntStateOf(0) }
    var status by remember {
        mutableStateOf(if (runtime.hasModel()) "Modelo encontrado. A preparar a Mila…" else "Modelo de IA ainda não descarregado.")
    }

    fun save() {
        val json = JSONArray()
        messages.forEach { json.put(it) }
        prefs.edit().putString("messages", json.toString()).apply()
    }

    LaunchedEffect(modelReady) {
        if (modelReady && !busy) {
            busy = true
            status = "A carregar o modelo no telemóvel…"
            try {
                runtime.initialize()
                status = "Mila pronta. Conversa local activa."
            } catch (e: Exception) {
                status = "Não foi possível iniciar o modelo: ${e.message ?: "erro desconhecido"}"
            } finally {
                busy = false
            }
        }
    }

    MaterialTheme {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().padding(16.dp)) {
                Text("Mila AI", style = MaterialTheme.typography.headlineMedium)
                Text("IA local · sem serviços pagos")
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Conversa", "Perfil").forEach { item ->
                        FilterChip(selected = section == item, onClick = { section = item }, label = { Text(item) })
                    }
                }
                Spacer(Modifier.height(12.dp))
                if (section == "Conversa") {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Text(status, style = MaterialTheme.typography.titleSmall)
                            if (!modelReady) {
                                Spacer(Modifier.height(8.dp))
                                Text("O modelo Qwen2 0.5B ocupa cerca de 647 MB. Descarrega-o por Wi-Fi. Depois, a conversa funciona sem ligação à Internet.")
                                Spacer(Modifier.height(8.dp))
                                Button(
                                    enabled = !busy,
                                    onClick = {
                                        scope.launch {
                                            busy = true
                                            progress = 0
                                            status = "A descarregar o modelo…"
                                            try {
                                                runtime.downloadModel { value -> progress = value }
                                                modelReady = true
                                                status = "Modelo descarregado. A preparar a Mila…"
                                            } catch (e: Exception) {
                                                status = "Falha no download: ${e.message ?: "verifica a ligação e tenta novamente"}"
                                            } finally {
                                                busy = false
                                            }
                                        }
                                    }
                                ) { Text(if (busy) "A preparar…" else "Descarregar modelo (647 MB)") }
                                if (busy && progress > 0) {
                                    LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
                                    Text("$progress%")
                                }
                            } else if (busy) {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(messages) { line ->
                            Card(Modifier.fillMaxWidth()) { Text(line, Modifier.padding(12.dp)) }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Escreve à Mila") },
                        enabled = modelReady && !busy
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = {
                            val text = draft.trim()
                            if (text.isNotEmpty()) {
                                messages.add("Tu: $text")
                                draft = ""
                                save()
                                scope.launch {
                                    busy = true
                                    status = "A Mila está a pensar…"
                                    try {
                                        val answer = runtime.reply(text)
                                        messages.add("Mila: $answer")
                                    } catch (e: Exception) {
                                        messages.add("Sistema: Não foi possível obter resposta: ${e.message ?: "erro desconhecido"}")
                                    } finally {
                                        save()
                                        busy = false
                                        status = "Mila pronta. Conversa local activa."
                                    }
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = modelReady && !busy && draft.isNotBlank()
                    ) { Text(if (busy) "Aguarda…" else "Enviar") }
                } else {
                    Text("Mila é uma personagem fictícia adulta. O histórico é guardado localmente neste dispositivo.")
                    Spacer(Modifier.height(8.dp))
                    Text("Motor: LiteRT-LM · Qwen2 0.5B Instruct · execução local no dispositivo.")
                    Text("Modelo: ${if (modelReady) "descarregado" else "por descarregar"}.")
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = {
                        messages.clear()
                        messages.add("Mila: Conversa limpa. Podemos começar de novo.")
                        save()
                    }) { Text("Limpar conversa") }
                }
            }
        }
    }
}
