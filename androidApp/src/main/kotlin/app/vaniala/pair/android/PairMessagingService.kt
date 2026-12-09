package app.vaniala.pair.android

import app.vaniala.pair.AccountRepository
import com.google.firebase.messaging.FirebaseMessagingService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** O FCM troca o endereço do aparelho de vez em quando: manda o novo para o servidor. */
class PairMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        val account = AccountRepository(BuildConfig.API_URL, BuildConfig.FIREBASE_API_KEY, SecureStore(this), SecureStore(this, "device"))
        // Sem login ainda: o app manda o endereço quando a pessoa entrar.
        CoroutineScope(Dispatchers.IO).launch { account.registerPush(token, "android") }
    }
}
