import SwiftUI
import Shared

struct GameView: View {
    let store: PairStore
    let category: CardCategory
    let couple: Couple
    @State private var session: GameSession?
    @State private var turn: Turn?
    @State private var favorite = false

    var body: some View {
        VStack(spacing: 20) {
            if let turn {
                Text("Vez de \(turn.player)").font(.title2.bold())
                Text(turn.card.text)
                    .font(.title2)
                    .multilineTextAlignment(.center)
                    .padding(24)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    .background(.tint.opacity(0.12), in: RoundedRectangle(cornerRadius: 24))
                Button(favorite ? "♥ Favoritada" : "♡ Favoritar") {
                    favorite = store.toggleFavorite(card: turn.card)
                }
                .buttonStyle(.bordered)
                Button {
                    draw()
                } label: {
                    Text("Próxima").frame(maxWidth: .infinity)
                }
                .buttonStyle(.borderedProminent)
                .controlSize(.large)
            }
        }
        .padding(24)
        .navigationTitle(category.title)
        .navigationBarTitleDisplayMode(.inline)
        .onAppear {
            guard session == nil else { return }
            session = GameSession(category: category, couple: couple)
            draw()
        }
    }

    private func draw() {
        guard let next = session?.next() else { return }
        turn = next
        favorite = store.isFavorite(card: next.card)
    }
}
