package app.vaniala.pair

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class WishKind(val title: String, val emoji: String) {
    @SerialName("gift") GIFT("Presente", "🎁"),
    @SerialName("place") PLACE("Lugar", "📍"),
}

/** Um desejo. [bought] só vem na lista do par: o dono nunca recebe essa informação. */
@Serializable
data class Wish(val id: Int, val title: String, val kind: WishKind, val note: String = "", val bought: Boolean? = null)

@Serializable
data class WishLists(val mine: List<Wish>, val partner: List<Wish>)
