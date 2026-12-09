package app.vaniala.pair.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

private class Confirmation(val title: String, val message: String, val action: suspend () -> String?)

@Composable
fun SettingsScreen(model: AppModel) {
    val profile = model.profile ?: return
    val scope = rememberCoroutineScope()
    var confirm by remember { mutableStateOf<Confirmation?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current

    Page {
        Text("Ajustes", style = MaterialTheme.typography.headlineMedium)
        Text("${profile.name} · ${profile.email}")
        Text("Tema", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ThemeMode.entries.forEach { mode ->
                FilterChip(model.themeMode == mode, { model.chooseTheme(mode) }, { Text(mode.title) })
            }
        }
        if (hasBiometrics(context)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("Pedir digital ou rosto ao abrir")
                Switch(model.biometricsOn, { model.chooseBiometrics(it) })
            }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        OutlinedButton(onClick = { model.logout() }, modifier = Modifier.fillMaxWidth()) { Text("Sair da conta") }
        profile.partner?.let { partner ->
            TextButton(onClick = {
                confirm = Confirmation("Desconectar de ${partner.name}?", "Vocês deixam de ver as coisas um do outro.") { model.disconnect() }
            }) { Text("Desconectar do par") }
        }
        TextButton(onClick = {
            confirm = Confirmation("Excluir sua conta?", "Isso apaga tudo e não pode ser desfeito.") { model.deleteAccount() }
        }) { Text("Excluir conta", color = MaterialTheme.colorScheme.error) }
    }

    confirm?.let { pending ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(pending.title) },
            text = { Text(pending.message) },
            confirmButton = {
                TextButton(onClick = {
                    confirm = null
                    scope.launch { error = pending.action() }
                }) { Text("Confirmar") }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancelar") } },
        )
    }
}
