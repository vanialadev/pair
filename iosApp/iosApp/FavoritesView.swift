import SwiftUI
import Shared

struct FavoritesView: View {
    let store: PairStore
    @State private var cards: [Card] = []

    var body: some View {
        List {
            ForEach(cards, id: \.id) { card in
                Text("\(card.category.emoji)  \(card.text)")
                    .swipeActions {
                        Button("Remover", role: .destructive) {
                            _ = store.toggleFavorite(card: card)
                            cards = store.favorites()
                        }
                    }
            }
        }
        .overlay {
            if cards.isEmpty {
                ContentUnavailableView("Nenhuma favorita", systemImage: "heart")
            }
        }
        .navigationTitle("Favoritas")
        .onAppear { cards = store.favorites() }
    }
}
