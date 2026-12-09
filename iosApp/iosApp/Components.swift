import SwiftUI

/// Botão que espera a chamada terminar e mostra a mensagem de erro, se houver.
struct ActionButton: View {
    let title: String
    let action: () async -> String?
    @State private var busy = false
    @State private var error: String?

    init(_ title: String, action: @escaping () async -> String?) {
        self.title = title
        self.action = action
    }

    var body: some View {
        if let error {
            Text(error).foregroundStyle(.red)
        }
        Button(busy ? "Aguarde…" : title) {
            busy = true
            Task {
                error = await action()
                busy = false
            }
        }
        .disabled(busy)
    }
}
