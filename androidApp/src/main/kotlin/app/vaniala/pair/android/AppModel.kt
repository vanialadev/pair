package app.vaniala.pair.android

import android.app.Application
import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.vaniala.pair.AccountRepository
import app.vaniala.pair.CoupleEvent
import app.vaniala.pair.EventKind
import app.vaniala.pair.Hugs
import app.vaniala.pair.WishKind
import app.vaniala.pair.WishLists
import app.vaniala.pair.PairStore
import app.vaniala.pair.SharedPreferencesStore
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

enum class ThemeMode(val title: String) { SYSTEM("Sistema"), LIGHT("Claro"), DARK("Escuro") }

/** Vive no ViewModel para a sessão não se perder ao girar a tela. */
class AppModel(application: Application) : AndroidViewModel(application) {
    private val account = AccountRepository(BuildConfig.API_URL, BuildConfig.FIREBASE_API_KEY, SecureStore(application), SecureStore(application, "device"))
    private val settings = application.getSharedPreferences("ajustes", Context.MODE_PRIVATE)

    var profile by mutableStateOf(account.profile)
        private set
    var deviceLogin by mutableStateOf(account.deviceLogin)
        private set
    var events by mutableStateOf<List<CoupleEvent>>(emptyList())
        private set
    var wishes by mutableStateOf(WishLists(emptyList(), emptyList()))
    var hugs by mutableStateOf(Hugs())
        private set
    var themeMode by mutableStateOf(ThemeMode.entries.firstOrNull { it.name == settings.getString("theme", null) } ?: ThemeMode.SYSTEM)
        private set
    var biometricsOn by mutableStateOf(settings.getBoolean("biometrics", true))
        private set
    var locked by mutableStateOf(shouldLock())
        private set
    private var leftAt = 0L

    fun favorites(owner: String) = PairStore(SharedPreferencesStore(getApplication()), owner)

    suspend fun register(name: String, email: String, password: String, confirmation: String) =
        sync { account.register(name, email, password, confirmation) }

    suspend fun login(email: String, password: String) = sync { account.login(email, password) }
    suspend fun forgotPassword(email: String) = account.forgotPassword(email)
    suspend fun refresh() = sync { account.refresh() }
    suspend fun connect(code: String) = sync { account.connect(code) }
    suspend fun disconnect() = sync { account.disconnect() }
    suspend fun deleteAccount() = sync { account.deleteAccount() }
    suspend fun loginWithDevice() = sync { account.loginWithDevice() }

    suspend fun loadEvents() = account.loadEvents().also { events = account.events }
    suspend fun saveEvent(id: Int?, title: String, day: String, kind: EventKind, yearly: Boolean) =
        account.saveEvent(id, title, day, kind, yearly).also { events = account.events }
    suspend fun deleteEvent(id: Int) = account.deleteEvent(id).also { events = account.events }

    suspend fun loadHugs() = account.loadHugs().also { hugs = account.hugs }
    suspend fun sendHug() = account.sendHug().also { hugs = account.hugs }
    suspend fun loadWishes() = account.loadWishes().also { wishes = account.wishes }
    suspend fun saveWish(id: Int?, title: String, kind: WishKind, note: String) =
        account.saveWish(id, title, kind, note).also { wishes = account.wishes }
    suspend fun deleteWish(id: Int) = account.deleteWish(id).also { wishes = account.wishes }
    suspend fun setBought(id: Int, bought: Boolean) = account.setBought(id, bought).also { wishes = account.wishes }

    fun logout() {
        viewModelScope.launch {
            // Tira este aparelho da conta que saiu, antes de apagar a sessão.
            pushToken()?.let { account.unregisterPush(it) }
            account.logout()
        }
        profile = null
        events = emptyList()
        wishes = WishLists(emptyList(), emptyList())
        hugs = Hugs()
        locked = false
    }

    private suspend fun sync(call: suspend () -> String?): String? {
        val error = call()
        profile = account.profile
        if (profile == null) locked = false
        // Prepara o acesso por digital para quando a pessoa sair da conta.
        if (error == null && biometricsOn && hasBiometrics(getApplication())) account.rememberDevice()
        deviceLogin = account.deviceLogin
        if (error == null && profile != null) pushToken()?.let { account.registerPush(it, "android") }
        return error
    }

    /** Endereço deste aparelho no FCM; null se o Firebase não responder (sem internet ou sem Google Play). */
    private suspend fun pushToken(): String? = runCatching { FirebaseMessaging.getInstance().token.await() }.getOrNull()

    fun chooseTheme(mode: ThemeMode) {
        themeMode = mode
        settings.edit().putString("theme", mode.name).apply()
    }

    fun chooseBiometrics(on: Boolean) {
        biometricsOn = on
        settings.edit().putBoolean("biometrics", on).apply()
        viewModelScope.launch {
            if (on) account.rememberDevice() else account.forgetDevice()
            deviceLogin = account.deviceLogin
        }
    }

    fun unlock() {
        locked = false
    }

    private fun shouldLock() = account.profile != null && biometricsOn && hasBiometrics(getApplication())

    fun left() {
        leftAt = SystemClock.elapsedRealtime()
    }

    /** Volta a pedir a digital depois de 5 minutos fora do app. */
    fun cameBack() {
        if (leftAt != 0L && SystemClock.elapsedRealtime() - leftAt > 5 * 60_000 && shouldLock()) locked = true
    }
}
