package app.vaniala.pair.android

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card as MaterialCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.vaniala.pair.CardCategory
import app.vaniala.pair.Couple
import app.vaniala.pair.GameSession
import app.vaniala.pair.PairStore
import app.vaniala.pair.Profile
import app.vaniala.pair.upcoming

private enum class Screen { HOME, FAVORITES, SETTINGS, CALENDAR, WISHES }

@Composable
fun PairApp(model: AppModel) {
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().padding(24.dp)) {
            val profile = model.profile
            when {
                profile == null -> AuthFlow(model)
                model.locked -> LockScreen(model)
                else -> SignedIn(model, profile)
            }
        }
    }
}

@Composable
private fun SignedIn(model: AppModel, profile: Profile) {
    var screen by rememberSaveable { mutableStateOf(Screen.HOME) }
    var category by rememberSaveable { mutableStateOf<CardCategory?>(null) }
    val goHome = {
        screen = Screen.HOME
        category = null
    }
    val store = remember(profile.email) { model.favorites(profile.email) }
    val playing = category
    val canGoBack = screen != Screen.HOME || playing != null
    BackHandler(enabled = canGoBack, onBack = goHome)
    if (canGoBack) TextButton(onClick = goHome) { Text("← Voltar") }

    when {
        screen == Screen.SETTINGS -> SettingsScreen(model)
        screen == Screen.CALENDAR -> CalendarScreen(model)
        screen == Screen.WISHES -> WishesScreen(model, profile.partner?.name ?: "seu par")
        screen == Screen.FAVORITES -> FavoritesScreen(store)
        playing != null -> GameScreen(store, playing, profile.couple)
        else -> HomeScreen(
            model = model,
            profile = profile,
            onPlay = { category = it },
            onCalendar = { screen = Screen.CALENDAR },
            onWishes = { screen = Screen.WISHES },
            onFavorites = { screen = Screen.FAVORITES },
            onSettings = { screen = Screen.SETTINGS },
        )
    }
}

@Composable
private fun HomeScreen(
    model: AppModel,
    profile: Profile,
    onPlay: (CardCategory) -> Unit,
    onCalendar: () -> Unit,
    onWishes: () -> Unit,
    onFavorites: () -> Unit,
    onSettings: () -> Unit,
) {
    // Atualiza ao abrir: o par pode ter acabado de se conectar. Sem internet, vale o que está salvo.
    LaunchedEffect(Unit) {
        model.refresh()
        if (model.profile?.partner != null) { model.loadEvents(); model.loadHugs() }
    }
    Page {
        Text(
            profile.partner?.let { "${profile.name} & ${it.name}" } ?: "Oi, ${profile.name}!",
            style = MaterialTheme.typography.headlineMedium,
        )
        if (profile.partner == null) ConnectCard(model, profile.inviteCode)
        else model.events.upcoming()?.let { next ->
            MaterialCard(onClick = onCalendar, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp)) {
                    Text("${next.kind.emoji}  ${next.countdown}", style = MaterialTheme.typography.titleLarge)
                    Text(next.title, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        if (profile.partner != null) HugCard(model, profile.partner!!.name)
        CardCategory.entries.forEach { category ->
            MaterialCard(onClick = { onPlay(category) }, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp)) {
                    Text("${category.emoji}  ${category.title}", style = MaterialTheme.typography.titleLarge)
                    Text(category.subtitle, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        if (profile.partner != null) OutlinedButton(onClick = onCalendar, modifier = Modifier.fillMaxWidth()) { Text("📅 Calendário") }
        if (profile.partner != null) OutlinedButton(onClick = onWishes, modifier = Modifier.fillMaxWidth()) { Text("🎁 Lista de desejos") }
        OutlinedButton(onClick = onFavorites, modifier = Modifier.fillMaxWidth()) { Text("♥ Favoritas") }
        TextButton(onClick = onSettings) { Text("Ajustes") }
    }
}

@Composable
private fun ConnectCard(model: AppModel, inviteCode: String) {
    val context = LocalContext.current
    var code by rememberSaveable { mutableStateOf("") }
    MaterialCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Conecte-se ao seu par", style = MaterialTheme.typography.titleLarge)
            Text("Seu código: $inviteCode", style = MaterialTheme.typography.titleMedium)
            OutlinedButton(onClick = {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, "Vem pro Pair comigo! Meu código é $inviteCode")
                context.startActivity(Intent.createChooser(send, null))
            }) { Text("Enviar código") }
            Field(code, { code = it }, "Código do seu par")
            ActionButton("Conectar") { model.connect(code) }
        }
    }
}

@Composable
private fun GameScreen(store: PairStore, category: CardCategory, couple: Couple) {
    val session = remember(category, couple) { GameSession(category, couple) }
    var turn by remember(session) { mutableStateOf(session.next()) }
    var favorite by remember(turn) { mutableStateOf(store.isFavorite(turn.card)) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(category.title, style = MaterialTheme.typography.titleMedium)
        Text("Vez de ${turn.player}", style = MaterialTheme.typography.headlineSmall)
        MaterialCard(Modifier.fillMaxWidth().heightIn(min = 240.dp)) {
            Text(
                turn.card.text,
                Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 64.dp),
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
            )
        }
        OutlinedButton(onClick = { favorite = store.toggleFavorite(turn.card) }, modifier = Modifier.fillMaxWidth()) {
            Text(if (favorite) "♥ Favoritada" else "♡ Favoritar")
        }
        Button(onClick = { turn = session.next() }, modifier = Modifier.fillMaxWidth()) { Text("Próxima") }
    }
}

@Composable
private fun FavoritesScreen(store: PairStore) {
    var cards by remember { mutableStateOf(store.favorites()) }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("Favoritas", style = MaterialTheme.typography.headlineMedium) }
        if (cards.isEmpty()) item { Text("Nenhuma carta favoritada ainda.") }
        items(cards, key = { it.id }) { card ->
            MaterialCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("${card.category.emoji}  ${card.text}")
                    TextButton(onClick = {
                        store.toggleFavorite(card)
                        cards = store.favorites()
                    }) { Text("Remover") }
                }
            }
        }
    }
}

/** "Pensando em você": um toque manda carinho ao par; mostra os carinhos da semana. */
@Composable
private fun HugCard(model: AppModel, partnerName: String) {
    val scope = rememberCoroutineScope()
    var sent by remember { mutableStateOf(false) }
    MaterialCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { scope.launch { model.sendHug(); sent = true } },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (sent) "💕 Carinho enviado" else "💕 Pensando em você") }
            Text(
                "Nesta semana: você mandou ${model.hugs.sent}, $partnerName mandou ${model.hugs.received}.",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}
