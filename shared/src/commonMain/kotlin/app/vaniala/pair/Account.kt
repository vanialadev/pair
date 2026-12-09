package app.vaniala.pair

import kotlinx.serialization.Serializable

@Serializable
data class Partner(val name: String)

@Serializable
data class Profile(val name: String, val email: String, val inviteCode: String, val partner: Partner? = null) {
    /** Quem joga: usa um nome genérico enquanto o par não se conecta. */
    val couple: Couple get() = Couple(name, partner?.name ?: "Seu amor")
}

@Serializable
data class Session(val idToken: String, val refreshToken: String, val profile: Profile)

/** Cada plataforma guarda este texto num lugar protegido (Keystore no Android, Keychain no iOS). */
interface SessionStore {
    fun read(): String?
    fun write(value: String?)
}
