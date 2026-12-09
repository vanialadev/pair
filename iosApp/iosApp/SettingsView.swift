import SwiftUI
import Shared

struct SettingsView: View {
    @EnvironmentObject var model: AppModel
    let profile: Profile
    @State private var confirmDisconnect = false
    @State private var confirmDelete = false
    @State private var error: String?

    var body: some View {
        Form {
            Section("Conta") {
                Text(profile.name)
                Text(profile.email).foregroundStyle(.secondary)
            }
            Section("Tema") {
                Picker("Tema", selection: $model.themeMode) {
                    ForEach(ThemeMode.allCases, id: \.self) { Text($0.title) }
                }
                .pickerStyle(.segmented)
            }
            if Biometrics.available {
                Toggle("Pedir \(Biometrics.name) ao abrir", isOn: $model.biometricsOn)
            }
            if let error {
                Text(error).foregroundStyle(.red)
            }
            Section {
                Button("Sair da conta") { model.logout() }
                if let partner = profile.partner {
                    Button("Desconectar do par", role: .destructive) { confirmDisconnect = true }
                        .confirmationDialog("Desconectar de \(partner.name)?", isPresented: $confirmDisconnect, titleVisibility: .visible) {
                            Button("Desconectar", role: .destructive) { Task { error = await model.disconnect() } }
                        } message: {
                            Text("Vocês deixam de ver as coisas um do outro.")
                        }
                }
                Button("Excluir conta", role: .destructive) { confirmDelete = true }
                    .confirmationDialog("Excluir sua conta?", isPresented: $confirmDelete, titleVisibility: .visible) {
                        Button("Excluir", role: .destructive) { Task { error = await model.deleteAccount() } }
                    } message: {
                        Text("Isso apaga tudo e não pode ser desfeito.")
                    }
            }
        }
        .navigationTitle("Ajustes")
    }
}
