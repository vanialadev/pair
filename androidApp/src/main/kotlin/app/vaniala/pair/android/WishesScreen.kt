package app.vaniala.pair.android

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.Card as MaterialCard
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.vaniala.pair.Wish
import app.vaniala.pair.WishKind
import kotlinx.coroutines.launch

/** Lista de desejos: a minha (edito) e a do meu par (vejo e marco "comprado" sem ele saber). */
@Composable
fun WishesScreen(model: AppModel, partnerName: String) {
    var tab by rememberSaveable { mutableStateOf(0) }
    var editing by remember { mutableStateOf<Wish?>(null) }
    var creating by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { error = model.loadWishes() }

    if (creating || editing != null) {
        WishForm(model, editing, onDone = { creating = false; editing = null })
        return
    }
    Page {
        Text("Lista de desejos", style = MaterialTheme.typography.headlineMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(tab == 0, { tab = 0 }, label = { Text("Minha lista") })
            FilterChip(tab == 1, { tab = 1 }, label = { Text("Lista de $partnerName") })
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (tab == 0) {
            Button(onClick = { creating = true }, modifier = Modifier.fillMaxWidth()) { Text("Adicionar desejo") }
            if (model.wishes.mine.isEmpty()) Text("Sua lista está vazia. Conte ao seu amor o que você quer.")
            model.wishes.mine.forEach { wish ->
                MaterialCard(onClick = { editing = wish }, modifier = Modifier.fillMaxWidth()) { WishRow(wish) }
            }
        } else {
            if (model.wishes.partner.isEmpty()) Text("$partnerName ainda não adicionou nada.")
            else Text("Marque \"comprado\" para não repetir o presente. $partnerName não vê essa marca.", style = MaterialTheme.typography.bodySmall)
            model.wishes.partner.forEach { wish ->
                MaterialCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { WishRow(wish) }
                        Checkbox(checked = wish.bought == true, onCheckedChange = { checked -> scope.launch { error = model.setBought(wish.id, checked) } })
                        Text("Comprado", Modifier.padding(end = 12.dp), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.WishRow(wish: Wish) {
    Column(Modifier.padding(16.dp)) {
        Text("${wish.kind.emoji}  ${wish.title}", style = MaterialTheme.typography.titleMedium)
        if (wish.note.isNotBlank()) Text(wish.note, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun WishForm(model: AppModel, wish: Wish?, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    var title by rememberSaveable { mutableStateOf(wish?.title ?: "") }
    var note by rememberSaveable { mutableStateOf(wish?.note ?: "") }
    var kind by rememberSaveable { mutableStateOf(wish?.kind ?: WishKind.GIFT) }
    var error by remember { mutableStateOf<String?>(null) }
    Page {
        Text(if (wish == null) "Novo desejo" else "Editar desejo", style = MaterialTheme.typography.headlineMedium)
        Field(title, { title = it }, "O que você quer?")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            WishKind.entries.forEach { FilterChip(kind == it, { kind = it }, label = { Text("${it.emoji} ${it.title}") }) }
        }
        Field(note, { note = it }, "Detalhes (cor, tamanho, link…)")
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        ActionButton("Salvar") { model.saveWish(wish?.id, title, kind, note).also { if (it == null) onDone() } }
        if (wish != null) {
            OutlinedButton(onClick = { scope.launch { error = model.deleteWish(wish.id); if (error == null) onDone() } }, modifier = Modifier.fillMaxWidth()) { Text("Excluir desejo") }
        }
        TextButton(onClick = onDone) { Text("Cancelar") }
    }
}
