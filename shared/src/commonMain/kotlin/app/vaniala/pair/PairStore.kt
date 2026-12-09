package app.vaniala.pair

/** Armazenamento local; cada plataforma tem a sua implementação. */
interface KeyValueStore {
    fun get(key: String): String?
    fun put(key: String, value: String)
}

/** Favoritas ficam no aparelho, separadas por conta. */
class PairStore(private val storage: KeyValueStore, owner: String) {
    private val key = "favorites.$owner"

    fun favorites(): List<Card> {
        val ids = favoriteIds()
        return Cards.all.filter { it.id in ids }
    }

    fun isFavorite(card: Card): Boolean = card.id in favoriteIds()

    /** Retorna true se a carta ficou favoritada. */
    fun toggleFavorite(card: Card): Boolean {
        val ids = favoriteIds()
        val added = card.id !in ids
        val updated = if (added) ids + card.id else ids - card.id
        storage.put(key, updated.joinToString(","))
        return added
    }

    private fun favoriteIds(): Set<String> =
        storage.get(key).orEmpty().split(",").filter { it.isNotEmpty() }.toSet()
}
