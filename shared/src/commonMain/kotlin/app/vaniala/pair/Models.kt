package app.vaniala.pair

enum class CardCategory(val title: String, val subtitle: String, val emoji: String) {
    QUESTIONS("Perguntas", "Para se conhecerem melhor", "💬"),
    CHALLENGES("Desafios", "Para fazer agora", "🎯"),
    DATES("Encontros", "Ideias para o próximo date", "🌙"),
}

data class Card(val id: String, val category: CardCategory, val text: String)

data class Couple(val first: String, val second: String)

/** Uma jogada: a carta sorteada e quem está com a vez. */
data class Turn(val card: Card, val player: String)
