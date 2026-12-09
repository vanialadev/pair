package app.vaniala.pair.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card as MaterialCard
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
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
import app.vaniala.pair.CoupleEvent
import app.vaniala.pair.EventKind
import app.vaniala.pair.formatDay
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.launch

private fun toMillis(day: String) = LocalDate.parse(day).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
private fun toDay(millis: Long) = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate().toString()

/** Calendário do casal: os dois veem e editam as mesmas datas. */
@Composable
fun CalendarScreen(model: AppModel) {
    var editing by remember { mutableStateOf<CoupleEvent?>(null) }
    var creating by rememberSaveable { mutableStateOf(false) }
    var loadError by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { loadError = model.loadEvents() }

    if (creating || editing != null) {
        EventForm(model, editing, onDone = { creating = false; editing = null })
        return
    }
    Page {
        Text("Calendário", style = MaterialTheme.typography.headlineMedium)
        loadError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(onClick = { creating = true }, modifier = Modifier.fillMaxWidth()) { Text("Adicionar data") }
        if (model.events.isEmpty() && loadError == null) Text("Nenhuma data ainda. Que tal o aniversário de vocês?")
        model.events.forEach { event ->
            MaterialCard(onClick = { editing = event }, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(event.kind.emoji, style = MaterialTheme.typography.headlineMedium)
                    Column {
                        Text(event.title, style = MaterialTheme.typography.titleMedium)
                        Text("${event.nextFormatted} · ${event.countdown}", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EventForm(model: AppModel, event: CoupleEvent?, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    var title by rememberSaveable { mutableStateOf(event?.title ?: "") }
    var kind by rememberSaveable { mutableStateOf(event?.kind ?: EventKind.ANNIVERSARY) }
    var yearly by rememberSaveable { mutableStateOf(event?.yearly ?: kind.repeatsByDefault) }
    var day by rememberSaveable { mutableStateOf(event?.day ?: LocalDate.now().toString()) }
    var picking by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    Page {
        Text(if (event == null) "Nova data" else "Editar data", style = MaterialTheme.typography.headlineMedium)
        Field(title, { title = it }, "Nome (ex.: Aniversário de namoro)")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EventKind.entries.forEach { option ->
                FilterChip(
                    selected = kind == option,
                    onClick = { kind = option; yearly = option.repeatsByDefault },
                    label = { Text("${option.emoji} ${option.title}") },
                )
            }
        }
        OutlinedButton(onClick = { picking = true }, modifier = Modifier.fillMaxWidth()) { Text("Data: ${formatDay(day)}") }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Repete todo ano")
            Switch(checked = yearly, onCheckedChange = { yearly = it })
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        ActionButton("Salvar") {
            model.saveEvent(event?.id, title, day, kind, yearly).also { if (it == null) onDone() }
        }
        if (event != null) {
            OutlinedButton(onClick = { scope.launch { error = model.deleteEvent(event.id); if (error == null) onDone() } }, modifier = Modifier.fillMaxWidth()) { Text("Excluir data") }
        }
        TextButton(onClick = onDone) { Text("Cancelar") }
    }

    if (picking) {
        val state = rememberDatePickerState(initialSelectedDateMillis = toMillis(day))
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = { TextButton(onClick = { state.selectedDateMillis?.let { day = toDay(it) }; picking = false }) { Text("OK") } },
            dismissButton = { TextButton(onClick = { picking = false }) { Text("Cancelar") } },
        ) { DatePicker(state) }
    }
}
