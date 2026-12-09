package app.vaniala.pair

import kotlinx.serialization.Serializable

/** "Pensando em você": carinhos da última semana. [lastReceivedAt] é um instante ISO-8601 ou null. */
@Serializable
data class Hugs(val sent: Int = 0, val received: Int = 0, val lastReceivedAt: String? = null)
