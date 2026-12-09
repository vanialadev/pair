package app.vaniala.pair

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.call.body
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
private data class JoinRequest(val code: String)

@Serializable
private data class NameBody(val name: String)

@Serializable
private data class KeyBody(val key: String)

@Serializable
private data class CustomTokenBody(val customToken: String)

/** Chave que permite entrar de novo neste aparelho, depois da biometria. */
@Serializable
data class DeviceLogin(val key: String, val name: String, val email: String)

@Serializable
private data class PushBody(val token: String, val platform: String)

@Serializable
private data class PushTokenBody(val token: String)

@Serializable
private data class EventBody(val title: String, val day: String, val kind: EventKind, val yearly: Boolean)

@Serializable
private data class WishBody(val title: String, val kind: WishKind, val note: String)

@Serializable
private data class BoughtBody(val bought: Boolean)

@Serializable
private data class ErrorBody(val error: String)

// Firebase Auth (API REST): quem guarda e confere a senha é o Google, não o nosso servidor.
@Serializable
private data class PasswordBody(val email: String, val password: String, val returnSecureToken: Boolean = true)

@Serializable
private data class ResetBody(val requestType: String, val email: String)

@Serializable
private data class CustomLoginBody(val token: String, val returnSecureToken: Boolean = true)

@Serializable
private data class IdTokenBody(val idToken: String)

@Serializable
private data class RefreshBody(@SerialName("grant_type") val grantType: String, @SerialName("refresh_token") val refreshToken: String)

@Serializable
private data class FirebaseTokens(val idToken: String, val refreshToken: String)

@Serializable
private data class RefreshedTokens(@SerialName("id_token") val idToken: String, @SerialName("refresh_token") val refreshToken: String)

@Serializable
private data class FirebaseErrorBody(val error: FirebaseError)

@Serializable
private data class FirebaseError(val message: String = "")

private class ApiException(message: String, val status: Int = 0) : Exception(message)

private const val IDENTITY = "https://identitytoolkit.googleapis.com/v1/accounts"
private const val SECURE_TOKEN = "https://securetoken.googleapis.com/v1/token"

/**
 * Conta e casal. Login, cadastro e "esqueci a senha" são do Firebase Auth; o nosso servidor só guarda o casal.
 * As funções que devolvem String? retornam a mensagem de erro, ou null se deu certo;
 * depois de cada uma, leia [profile] (null = precisa entrar).
 */
class AccountRepository(
    private val baseUrl: String,
    private val firebaseKey: String,
    private val store: SessionStore,
    private val deviceStore: SessionStore,
    engine: HttpClientEngine?,
) {
    constructor(baseUrl: String, firebaseKey: String, store: SessionStore, deviceStore: SessionStore) :
        this(baseUrl, firebaseKey, store, deviceStore, null)

    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true }
    private val configure: HttpClientConfig<*>.() -> Unit = {
        install(ContentNegotiation) { json(this@AccountRepository.json) }
        // O servidor grátis dorme e pode levar cerca de um minuto para acordar.
        install(HttpTimeout) { requestTimeoutMillis = 90_000; socketTimeoutMillis = 90_000 }
    }
    private val client = if (engine == null) HttpClient(configure) else HttpClient(engine, configure)

    private var session: Session? =
        store.read()?.let { runCatching { json.decodeFromString<Session>(it) }.getOrNull() }

    private var device: DeviceLogin? =
        deviceStore.read()?.let { runCatching { json.decodeFromString<DeviceLogin>(it) }.getOrNull() }

    val profile: Profile? get() = session?.profile

    /** Preenchido quando dá para entrar só com Face ID/digital. */
    val deviceLogin: DeviceLogin? get() = device

    suspend fun register(name: String, email: String, password: String, confirmation: String): String? =
        Validators.register(name, email, password, confirmation) ?: errorOf {
            val tokens = firebase("$IDENTITY:signUp", PasswordBody(email.trim(), password)).body<FirebaseTokens>()
            start(tokens) { send<NameBody>(HttpMethod.Post, "/me", NameBody(name.trim())).body() }
        }

    suspend fun login(email: String, password: String): String? =
        Validators.email(email) ?: Validators.password(password) ?: errorOf {
            val tokens = firebase("$IDENTITY:signInWithPassword", PasswordBody(email.trim(), password)).body<FirebaseTokens>()
            start(tokens) { send(HttpMethod.Get, "/me").body() }
        }

    suspend fun forgotPassword(email: String): String? =
        Validators.email(email) ?: errorOf {
            try {
                firebase("$IDENTITY:sendOobCode", ResetBody("PASSWORD_RESET", email.trim()))
            } catch (e: ApiException) {
                // Não revela se o e-mail existe.
                if (e.message?.contains("incorretos") != true) throw e
            }
        }

    suspend fun refresh(): String? = errorOf { update(send(HttpMethod.Get, "/me").body()) }

    suspend fun connect(code: String): String? =
        if (code.isBlank()) "Digite o código do seu par."
        else errorOf { update(send(HttpMethod.Post, "/couple", JoinRequest(code.trim())).body()) }

    suspend fun disconnect(): String? = errorOf { update(send(HttpMethod.Delete, "/couple").body()) }

    suspend fun deleteAccount(): String? = errorOf {
        send(HttpMethod.Delete, "/me")
        val tokens = session
        saveDevice(null)
        logout()
        // Apaga também a conta no Firebase. Se falhar, os dados do casal já saíram do servidor.
        tokens?.let { runCatching { firebase("$IDENTITY:delete", IdTokenBody(it.idToken)) } }
    }

    /** Chamar com a pessoa logada, se a biometria estiver ligada. */
    suspend fun rememberDevice(): String? = errorOf {
        val current = session?.profile
        if (current != null && device == null) {
            val key = send(HttpMethod.Post, "/device").body<KeyBody>().key
            saveDevice(DeviceLogin(key, current.name, current.email))
        }
    }

    /** Só chamar depois da biometria. */
    suspend fun loginWithDevice(): String? {
        val saved = device ?: return "Entre com e-mail e senha."
        return errorOf {
            val custom = try {
                send(HttpMethod.Post, "/auth/device", KeyBody(saved.key)).body<CustomTokenBody>().customToken
            } catch (e: ApiException) {
                if (e.status == 401) saveDevice(null)
                throw e
            }
            val tokens = firebase("$IDENTITY:signInWithCustomToken", CustomLoginBody(custom)).body<FirebaseTokens>()
            start(tokens) { send(HttpMethod.Get, "/me").body() }
        }
    }

    /** Apaga o acesso rápido aqui e no servidor. Sem internet, apaga só aqui. */
    suspend fun forgetDevice(): String? {
        val saved = device ?: return null
        saveDevice(null)
        return errorOf { send(HttpMethod.Post, "/auth/device/forget", KeyBody(saved.key)) }
    }

    /** Datas do casal, da mais próxima para a mais distante. Atualizada por [loadEvents] e pelas funções abaixo. */
    var events: List<CoupleEvent> = emptyList()
        private set

    suspend fun loadEvents(): String? = errorOf { events = send(HttpMethod.Get, "/events").body() }

    /** Cria a data (id nulo) ou edita a existente. */
    suspend fun saveEvent(id: Int?, title: String, day: String, kind: EventKind, yearly: Boolean): String? =
        if (title.isBlank()) "Dê um nome para a data."
        else errorOf {
            val payload = EventBody(title.trim(), day, kind, yearly)
            if (id == null) send(HttpMethod.Post, "/events", payload) else send(HttpMethod.Put, "/events/$id", payload)
            events = send(HttpMethod.Get, "/events").body()
        }

    suspend fun deleteEvent(id: Int): String? = errorOf {
        send(HttpMethod.Delete, "/events/$id")
        events = send(HttpMethod.Get, "/events").body()
    }

    /** "Pensando em você": quantos carinhos cada um mandou nos últimos 7 dias. */
    var hugs: Hugs = Hugs()
        private set

    suspend fun loadHugs(): String? = errorOf { hugs = send(HttpMethod.Get, "/hugs").body() }

    suspend fun sendHug(): String? = errorOf { hugs = send(HttpMethod.Post, "/hugs").body() }

    /** Lista de desejos: a minha (sem marca de comprado) e a do par (com a marca). */
    var wishes: WishLists = WishLists(emptyList(), emptyList())
        private set

    suspend fun loadWishes(): String? = errorOf { wishes = send(HttpMethod.Get, "/wishes").body() }

    suspend fun saveWish(id: Int?, title: String, kind: WishKind, note: String): String? =
        if (title.isBlank()) "Escreva o que você quer."
        else errorOf {
            val payload = WishBody(title.trim(), kind, note.trim())
            if (id == null) send(HttpMethod.Post, "/wishes", payload) else send(HttpMethod.Put, "/wishes/$id", payload)
            wishes = send(HttpMethod.Get, "/wishes").body()
        }

    suspend fun deleteWish(id: Int): String? = errorOf {
        send(HttpMethod.Delete, "/wishes/$id")
        wishes = send(HttpMethod.Get, "/wishes").body()
    }

    /** Só vale para desejos do par. */
    suspend fun setBought(id: Int, bought: Boolean): String? = errorOf {
        send(HttpMethod.Post, "/wishes/$id/bought", BoughtBody(bought))
        wishes = send(HttpMethod.Get, "/wishes").body()
    }

    /** Diz ao servidor para qual aparelho mandar notificações. Sem login, não faz nada (chamar de novo depois de entrar). */
    suspend fun registerPush(token: String, platform: String): String? = errorOf {
        if (session != null) send(HttpMethod.Post, "/push-token", PushBody(token, platform))
    }

    /** Chamar antes de [logout], para este aparelho não receber o que é de quem saiu. */
    suspend fun unregisterPush(token: String): String? = errorOf {
        if (session != null) send(HttpMethod.Delete, "/push-token", PushTokenBody(token))
    }

    /** Sai da conta. O acesso por biometria continua, até [forgetDevice]. */
    fun logout() {
        session = null
        store.write(null)
    }

    /** Guarda os tokens, busca o perfil no nosso servidor e só então considera a pessoa logada. */
    private suspend fun start(tokens: FirebaseTokens, loadProfile: suspend () -> Profile) {
        session = Session(tokens.idToken, tokens.refreshToken, Profile("", "", ""))
        try {
            save(session!!.copy(profile = loadProfile()))
        } catch (e: Throwable) {
            session = null
            throw e
        }
    }

    private fun save(new: Session) {
        session = new
        store.write(json.encodeToString(new))
        // Outra conta entrou neste aparelho: o acesso rápido da anterior deixa de valer.
        if (device?.email != null && device?.email != new.profile.email) saveDevice(null)
    }

    private fun saveDevice(new: DeviceLogin?) {
        device = new
        deviceStore.write(new?.let { json.encodeToString(it) })
    }

    private fun update(profile: Profile) {
        session?.let { save(it.copy(profile = profile)) }
    }

    private suspend fun send(method: HttpMethod, path: String): HttpResponse = send<Unit>(method, path, null)

    private suspend inline fun <reified T> send(method: HttpMethod, path: String, payload: T?): HttpResponse {
        val bearer = !path.startsWith("/auth/")
        var response = request(method, path, payload, if (bearer) session?.idToken else null)
        // O token do Firebase vale 1 hora: renova com o refresh token e tenta de novo.
        if (response.status.value == 401 && bearer && renewTokens()) {
            response = request(method, path, payload, session?.idToken)
        }
        if (response.status.isSuccess()) return response
        if (response.status.value == 401 && bearer) logout()
        val message = runCatching { response.body<ErrorBody>().error }.getOrNull()
        throw ApiException(message ?: "O servidor respondeu com erro (${response.status.value}).", response.status.value)
    }

    private suspend inline fun <reified T> request(method: HttpMethod, path: String, payload: T?, token: String?): HttpResponse =
        call(baseUrl.trimEnd('/') + path) {
            this.method = method
            token?.let { bearerAuth(it) }
            if (payload != null) {
                contentType(ContentType.Application.Json)
                setBody(payload)
            }
        }

    private suspend fun call(url: String, block: io.ktor.client.request.HttpRequestBuilder.() -> Unit): HttpResponse =
        try {
            client.request(url, block)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw ApiException("Sem conexão com o servidor. Confira a internet e tente de novo.")
        }

    private suspend fun renewTokens(): Boolean {
        val current = session ?: return false
        val response = call("$SECURE_TOKEN?key=$firebaseKey") {
            method = HttpMethod.Post
            contentType(ContentType.Application.Json)
            setBody(RefreshBody("refresh_token", current.refreshToken))
        }
        if (!response.status.isSuccess()) return false
        val fresh = response.body<RefreshedTokens>()
        save(current.copy(idToken = fresh.idToken, refreshToken = fresh.refreshToken))
        return true
    }

    private suspend inline fun <reified B : Any> firebase(url: String, payload: B): HttpResponse {
        val response = call("$url?key=$firebaseKey") {
            method = HttpMethod.Post
            contentType(ContentType.Application.Json)
            setBody(payload)
        }
        if (!response.status.isSuccess()) {
            val code = runCatching { response.body<FirebaseErrorBody>().error.message }.getOrDefault("")
            throw ApiException(firebaseMessage(code), response.status.value)
        }
        return response
    }

    private fun firebaseMessage(code: String): String = when {
        code.startsWith("EMAIL_EXISTS") -> "Já existe uma conta com esse e-mail."
        code.startsWith("EMAIL_NOT_FOUND") || code.startsWith("INVALID_PASSWORD") ||
            code.startsWith("INVALID_LOGIN_CREDENTIALS") -> "E-mail ou senha incorretos."
        code.startsWith("WEAK_PASSWORD") -> "A senha precisa ter pelo menos 8 caracteres."
        code.startsWith("INVALID_EMAIL") -> "Digite um e-mail válido."
        code.startsWith("TOO_MANY_ATTEMPTS") -> "Muitas tentativas. Espere um pouco e tente de novo."
        code.startsWith("USER_DISABLED") -> "Essa conta foi desativada."
        else -> "Não deu para entrar agora. Tente de novo."
    }

    private suspend fun errorOf(block: suspend () -> Unit): String? = try {
        block()
        null
    } catch (e: CancellationException) {
        throw e
    } catch (e: ApiException) {
        e.message
    } catch (e: Exception) {
        "Algo deu errado. Tente de novo."
    }
}
