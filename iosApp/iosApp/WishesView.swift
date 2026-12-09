import SwiftUI
import Shared

/// Lista de desejos: a minha (eu edito) e a do meu par (vejo e marco "comprado" sem ele saber).
struct WishesView: View {
    @EnvironmentObject var model: AppModel
    let partnerName: String
    @State private var tab = 0
    @State private var error: String?
    @State private var editing: Wish?
    @State private var creating = false

    var body: some View {
        List {
            Picker("Lista", selection: $tab) {
                Text("Minha lista").tag(0)
                Text("Lista de \(partnerName)").tag(1)
            }
            .pickerStyle(.segmented)
            .listRowBackground(Color.clear)
            if let error { Text(error).foregroundStyle(.red) }
            if tab == 0 { mine } else { partner }
        }
        .navigationTitle("Lista de desejos")
        .toolbar { if tab == 0 { Button("Adicionar", systemImage: "plus") { creating = true } } }
        .sheet(isPresented: $creating) { WishForm(wish: nil) }
        .sheet(item: Binding(get: { editing.map { WishTarget(wish: $0) } }, set: { if $0 == nil { editing = nil } })) { WishForm(wish: $0.wish) }
        .task { error = await model.loadWishes() }
        .refreshable { error = await model.loadWishes() }
    }

    @ViewBuilder private var mine: some View {
        if model.wishes.mine.isEmpty {
            Text("Sua lista está vazia. Conte ao seu amor o que você quer.").foregroundStyle(.secondary)
        }
        ForEach(model.wishes.mine, id: \.id) { wish in
            Button { editing = wish } label: { WishRow(wish: wish) }.buttonStyle(.plain)
        }
    }

    @ViewBuilder private var partner: some View {
        if model.wishes.partner.isEmpty {
            Text("\(partnerName) ainda não adicionou nada.").foregroundStyle(.secondary)
        } else {
            Text("Marque \"comprado\" para não repetir o presente. \(partnerName) não vê essa marca.")
                .font(.footnote).foregroundStyle(.secondary)
        }
        ForEach(model.wishes.partner, id: \.id) { wish in
            HStack {
                WishRow(wish: wish)
                Spacer()
                Toggle("Comprado", isOn: Binding(
                    get: { wish.bought?.boolValue ?? false },
                    set: { value in Task { error = await model.setBought(id: wish.id, bought: value) } }
                ))
                .labelsHidden()
                Text("Comprado").font(.caption).foregroundStyle(.secondary)
            }
        }
    }
}

private struct WishTarget: Identifiable {
    let wish: Wish
    var id: Int32 { wish.id }
}

private struct WishRow: View {
    let wish: Wish
    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text("\(wish.kind.emoji)  \(wish.title)").font(.headline).foregroundStyle(.primary)
            if !wish.note.isEmpty { Text(wish.note).font(.subheadline).foregroundStyle(.secondary) }
        }
    }
}

private struct WishForm: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.dismiss) private var dismiss
    let wish: Wish?
    @State private var title = ""
    @State private var note = ""
    @State private var kind: WishKind = .gift
    @State private var error: String?

    var body: some View {
        NavigationStack {
            Form {
                TextField("O que você quer?", text: $title)
                Picker("Tipo", selection: $kind) {
                    ForEach(WishKind.entries, id: \.self) { Text("\($0.emoji) \($0.title)") }
                }
                TextField("Detalhes (cor, tamanho, link…)", text: $note)
                if let error { Text(error).foregroundStyle(.red) }
                ActionButton("Salvar") {
                    let result = await model.saveWish(id: wish?.id, title: title, kind: kind, note: note)
                    if result == nil { dismiss() }
                    return result
                }
                if let wish {
                    Button("Excluir desejo", role: .destructive) {
                        Task {
                            error = await model.deleteWish(id: wish.id)
                            if error == nil { dismiss() }
                        }
                    }
                }
            }
            .navigationTitle(wish == nil ? "Novo desejo" : "Editar desejo")
            .toolbar { Button("Cancelar") { dismiss() } }
            .onAppear {
                guard let wish else { return }
                title = wish.title
                note = wish.note
                kind = wish.kind
            }
        }
    }
}
