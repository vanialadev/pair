import SwiftUI
import Shared

/// Calendário do casal: os dois veem e editam as mesmas datas.
struct CalendarView: View {
    @EnvironmentObject var model: AppModel
    @State private var loadError: String?
    @State private var editing: CoupleEvent?
    @State private var creating = false

    var body: some View {
        List {
            if let loadError { Text(loadError).foregroundStyle(.red) }
            if model.events.isEmpty && loadError == nil {
                Text("Nenhuma data ainda. Que tal o aniversário de vocês?").foregroundStyle(.secondary)
            }
            ForEach(model.events, id: \.id) { event in
                Button { editing = event } label: {
                    HStack(spacing: 16) {
                        Text(event.kind.emoji).font(.largeTitle)
                        VStack(alignment: .leading) {
                            Text(event.title).font(.headline).foregroundStyle(.primary)
                            Text("\(event.nextFormatted) · \(event.countdown)").font(.subheadline).foregroundStyle(.secondary)
                        }
                    }
                }
                .buttonStyle(.plain)
            }
        }
        .navigationTitle("Calendário")
        .toolbar { Button("Adicionar", systemImage: "plus") { creating = true } }
        .sheet(isPresented: $creating) { EventForm(event: nil) }
        .sheet(item: Binding(get: { editing.map { EditTarget(event: $0) } }, set: { if $0 == nil { editing = nil } })) { EventForm(event: $0.event) }
        .task { loadError = await model.loadEvents() }
        .refreshable { loadError = await model.loadEvents() }
    }
}

private struct EditTarget: Identifiable {
    let event: CoupleEvent
    var id: Int32 { event.id }
}

private let dayFormat: DateFormatter = {
    let f = DateFormatter()
    f.dateFormat = "yyyy-MM-dd"
    f.locale = Locale(identifier: "en_US_POSIX")
    return f
}()

private struct EventForm: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.dismiss) private var dismiss
    let event: CoupleEvent?
    @State private var title = ""
    @State private var kind: EventKind = .anniversary
    @State private var yearly = true
    @State private var date = Date()
    @State private var error: String?

    var body: some View {
        NavigationStack {
            Form {
                TextField("Nome (ex.: Aniversário de namoro)", text: $title)
                Picker("Tipo", selection: $kind) {
                    ForEach(EventKind.entries, id: \.self) { Text("\($0.emoji) \($0.title)") }
                }
                .onChange(of: kind) { _, new in yearly = new.repeatsByDefault }
                DatePicker("Data", selection: $date, displayedComponents: .date)
                Toggle("Repete todo ano", isOn: $yearly)
                if let error { Text(error).foregroundStyle(.red) }
                ActionButton("Salvar") {
                    let result = await model.saveEvent(id: event?.id, title: title, day: dayFormat.string(from: date), kind: kind, yearly: yearly)
                    if result == nil { dismiss() }
                    return result
                }
                if let event {
                    Button("Excluir data", role: .destructive) {
                        Task {
                            error = await model.deleteEvent(id: event.id)
                            if error == nil { dismiss() }
                        }
                    }
                }
            }
            .navigationTitle(event == nil ? "Nova data" : "Editar data")
            .toolbar { Button("Cancelar") { dismiss() } }
            .onAppear {
                guard let event else { return }
                title = event.title
                kind = event.kind
                yearly = event.yearly
                date = dayFormat.date(from: event.day) ?? Date()
            }
        }
    }
}
