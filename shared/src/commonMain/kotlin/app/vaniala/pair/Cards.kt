package app.vaniala.pair

object Cards {
    val all: List<Card> =
        deck(
            CardCategory.QUESTIONS, "q",
            "Qual foi a primeira coisa que você reparou em mim?",
            "Que momento nosso você gostaria de viver de novo?",
            "O que eu faço que faz você se sentir mais cuidado ou cuidada?",
            "Qual sonho seu você quase nunca conta para ninguém?",
            "Como seria um dia perfeito para nós dois?",
            "O que você aprendeu comigo?",
            "Do que você tinha mais medo quando era criança?",
            "Que música te faz pensar em nós?",
            "Em que você gostaria que a gente melhorasse como dupla?",
            "Qual é a sua lembrança de família favorita?",
            "Onde você se imagina daqui a cinco anos?",
            "O que te deixou orgulhoso ou orgulhosa de mim recentemente?",
        ) + deck(
            CardCategory.CHALLENGES, "c",
            "Diga três coisas que você admira na outra pessoa.",
            "Abracem-se por um minuto inteiro, sem falar nada.",
            "Imite a outra pessoa acordando.",
            "Escolham uma música e dancem até o fim.",
            "Faça uma massagem nos ombros por dois minutos.",
            "Conte como foi o nosso primeiro encontro, do seu ponto de vista.",
            "Desenhe o outro em 30 segundos.",
            "Fiquem se olhando nos olhos sem rir. Quem rir primeiro prepara um café.",
            "Mande agora uma mensagem carinhosa, mesmo estando do lado.",
            "Invente um apelido novo e explique a escolha.",
        ) + deck(
            CardCategory.DATES, "d",
            "Piquenique na sala, com luz baixa e sem celular.",
            "Cozinhar juntos uma receita de um país que nenhum dos dois conhece.",
            "Passear por um bairro novo sem usar mapa.",
            "Noite de jogos: cada um escolhe um.",
            "Ver o nascer ou o pôr do sol em um lugar alto.",
            "Recriar o primeiro encontro.",
            "Ir a uma livraria e escolher um livro para o outro.",
            "Sessão de cinema em casa com os filmes favoritos da infância.",
            "Visitar uma feira e montar o jantar só com o que acharem lá.",
            "Escrever cartas um para o outro e abrir daqui a um ano.",
        )

    fun of(category: CardCategory): List<Card> = all.filter { it.category == category }

    private fun deck(category: CardCategory, prefix: String, vararg texts: String): List<Card> =
        texts.mapIndexed { index, text -> Card("$prefix${index + 1}", category, text) }
}
