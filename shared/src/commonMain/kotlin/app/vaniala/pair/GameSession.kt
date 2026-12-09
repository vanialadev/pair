package app.vaniala.pair

import kotlin.random.Random

/** Sorteia cartas de uma categoria sem repetir até acabar o baralho, alternando a vez. */
class GameSession(
    category: CardCategory,
    private val couple: Couple,
    private val random: Random,
) {
    constructor(category: CardCategory, couple: Couple) : this(category, couple, Random.Default)

    private val cards = Cards.of(category)
    private val pile = mutableListOf<Card>()
    private var last: Card? = null
    private var turns = 0

    fun next(): Turn {
        if (pile.isEmpty()) {
            pile.addAll(cards.shuffled(random))
            // Ao embaralhar de novo, evita repetir a carta que acabou de sair.
            if (pile.size > 1 && pile.last() == last) pile.add(0, pile.removeAt(pile.lastIndex))
        }
        val card = pile.removeAt(pile.lastIndex)
        last = card
        val player = if (turns++ % 2 == 0) couple.first else couple.second
        return Turn(card, player)
    }
}
