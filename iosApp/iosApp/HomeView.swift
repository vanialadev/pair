import SwiftUI
import Shared

struct HomeView: View {
    @EnvironmentObject var model: AppModel
    let profile: Profile

    var body: some View {
        let store = model.favorites(owner: profile.email)
        NavigationStack {
            List {
                if profile.partner == nil {
                    ConnectSection(inviteCode: profile.inviteCode)
                }
                if let partner = profile.partner {
                    HugSection(partnerName: partner.name)
                }
                if profile.partner != nil, let next = EventsKt.upcoming(model.events) {
                    Section {
                        NavigationLink { CalendarView() } label: {
                            HStack(spacing: 16) {
                                Text(next.kind.emoji).font(.largeTitle)
                                VStack(alignment: .leading) {
                                    Text(next.countdown).font(.headline)
                                    Text(next.title).font(.subheadline).foregroundStyle(.secondary)
                                }
                            }
                            .padding(.vertical, 8)
                        }
                    }
                }
                Section {
                    ForEach(CardCategory.entries, id: \.self) { category in
                        NavigationLink {
                            GameView(store: store, category: category, couple: profile.couple)
                        } label: {
                            HStack(spacing: 16) {
                                Text(category.emoji).font(.largeTitle)
                                VStack(alignment: .leading) {
                                    Text(category.title).font(.headline)
                                    Text(category.subtitle).font(.subheadline).foregroundStyle(.secondary)
                                }
                            }
                            .padding(.vertical, 8)
                        }
                    }
                }
                Section {
                    if let partner = profile.partner {
                        NavigationLink("📅 Calendário") { CalendarView() }
                        NavigationLink("🎁 Lista de desejos") { WishesView(partnerName: partner.name) }
                    }
                    NavigationLink("♥ Favoritas") { FavoritesView(store: store) }
                    NavigationLink("Ajustes") { SettingsView(profile: profile) }
                }
            }
            .navigationTitle(profile.partner.map { "\(profile.name) & \($0.name)" } ?? "Oi, \(profile.name)!")
            // O par pode ter acabado de se conectar. Sem internet, vale o que está salvo.
            .task {
                _ = await model.refresh()
                if profile.partner != nil { _ = await model.loadEvents(); _ = await model.loadHugs() }
            }
            .refreshable { _ = await model.refresh() }
        }
    }
}

private struct ConnectSection: View {
    @EnvironmentObject var model: AppModel
    let inviteCode: String
    @State private var code = ""

    var body: some View {
        Section("Conecte-se ao seu par") {
            LabeledContent("Seu código") {
                Text(inviteCode).font(.title3.monospaced().bold()).textSelection(.enabled)
            }
            ShareLink("Enviar código", item: "Vem pro Pair comigo! Meu código é \(inviteCode)")
                .buttonStyle(.borderless)
            TextField("Código do seu par", text: $code)
                .textInputAutocapitalization(.characters)
                .autocorrectionDisabled()
            ActionButton("Conectar") { await model.connect(code: code) }
                .buttonStyle(.borderless)
        }
    }
}

/// "Pensando em você": um toque manda carinho ao par; mostra os carinhos da semana.
private struct HugSection: View {
    @EnvironmentObject var model: AppModel
    let partnerName: String
    @State private var sent = false

    var body: some View {
        Section {
            Button(sent ? "💕 Carinho enviado" : "💕 Pensando em você") {
                Task { _ = await model.sendHug(); sent = true }
            }
            .frame(maxWidth: .infinity)
            Text("Nesta semana: você mandou \(model.hugs.sent), \(partnerName) mandou \(model.hugs.received).")
                .font(.subheadline).foregroundStyle(.secondary)
        }
    }
}
