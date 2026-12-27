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
import org.json.JSONArray

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MilaHome(applicationContext) }
    }
}

@Composable
private fun MilaHome(context: Context) {
    val prefs = remember { context.getSharedPreferences("mila_local", Context.MODE_PRIVATE) }
    val messages = remember {
        mutableStateListOf<String>().apply {
            val saved = prefs.getString("messages", null)
            if (saved != null) {
                try {
                    val json = JSONArray(saved)
                    for (i in 0 until json.length()) add(json.getString(i))
                } catch (_: Exception) { clear() }
            }
            if (isEmpty()) add("Mila: Olá! Sou a Mila. Esta é a primeira versão Android de testes.")
        }
    }
    var draft by remember { mutableStateOf("") }
    var section by remember { mutableStateOf("Conversa") }

    fun save() {
        val json = JSONArray()
        messages.forEach { json.put(it) }
        prefs.edit().putString("messages", json.toString()).apply()
    }

    MaterialTheme {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().padding(16.dp)) {
                Text("Mila AI", style = MaterialTheme.typography.headlineMedium)
                Text("Protótipo Android · sem serviços pagos")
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
                            Text("Motor de IA ainda não ligado", style = MaterialTheme.typography.titleSmall)
                            Text("As mensagens ficam guardadas neste telemóvel. A Mila ainda não consegue gerar respostas até instalarmos e configurarmos um modelo local.")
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
                        label = { Text("Escreve à Mila") }
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = {
                            val text = draft.trim()
                            if (text.isNotEmpty()) {
                                messages.add("Tu: $text")
                                draft = ""
                                save()
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = draft.isNotBlank()
                    ) { Text("Guardar mensagem") }
                } else {
                    Text("Mila é uma personagem fictícia adulta. O histórico é guardado localmente neste dispositivo.")
                    Spacer(Modifier.height(8.dp))
                    Text("Estado: interface instalada e funcional. Motor de IA local ainda por integrar. Não existe ligação a serviços pagos nem cobranças.")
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
