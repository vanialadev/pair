package app.vaniala.pair

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class PairTest {
    private class MemoryStore : KeyValueStore {
        val values = mutableMapOf<String, String>()
        override fun get(key: String) = values[key]
        override fun put(key: String, value: String) { values[key] = value }
    }

    private val couple = Couple("Ana", "Bia")

    @Test
    fun cardIdsAreUnique() {
        assertEquals(Cards.all.size, Cards.all.map { it.id }.toSet().size)
    }

    @Test
    fun sessionUsesWholeDeckBeforeRepeating() {
        CardCategory.entries.forEach { category ->
            val session = GameSession(category, couple, Random(1))
            val size = Cards.of(category).size
            val drawn = List(size) { session.next().card }
            assertEquals(Cards.of(category).toSet(), drawn.toSet())
        }
    }

    @Test
    fun reshuffleNeverRepeatsTheLastCard() {
        repeat(200) { seed ->
            val session = GameSession(CardCategory.QUESTIONS, couple, Random(seed))
            val size = Cards.of(CardCategory.QUESTIONS).size
            val last = List(size) { session.next() }.last().card
            assertNotEquals(last, session.next().card)
        }
    }

    @Test
    fun playersAlternate() {
        val session = GameSession(CardCategory.DATES, couple, Random(1))
        assertEquals(listOf("Ana", "Bia", "Ana"), List(3) { session.next().player })
    }

    @Test
    fun favoritesArePersistedPerAccount() {
        val storage = MemoryStore()
        val card = Cards.all.first()
        assertTrue(PairStore(storage, "ana").toggleFavorite(card))
        assertEquals(listOf(card), PairStore(storage, "ana").favorites())
        assertTrue(PairStore(storage, "bia").favorites().isEmpty())
        assertFalse(PairStore(storage, "ana").toggleFavorite(card))
        assertTrue(PairStore(storage, "ana").favorites().isEmpty())
    }
}
