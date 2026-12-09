import SwiftUI
import LocalAuthentication

struct LoginView: View {
    @EnvironmentObject var model: AppModel
    @State private var email = ""
    @State private var password = ""

    var body: some View {
        NavigationStack {
            Form {
                if let device = model.deviceLogin, Biometrics.available {
                    Section {
                        ActionButton("Entrar como \(device.name) com \(Biometrics.name)") {
                            // Cancelar o Face ID não é erro.
                            await Biometrics.ask() ? await model.loginWithDevice() : nil
                        }
                    }
                }
                Section {
                    EmailField(email: $email)
                    SecureField("Senha", text: $password).textContentType(.password)
                }
                Section {
                    ActionButton("Entrar") { await model.login(email: email, password: password) }
                }
                Section {
                    NavigationLink("Criar conta") { RegisterView() }
                    NavigationLink("Esqueci minha senha") { ForgotView() }
                }
            }
            .navigationTitle("Pair")
        }
    }
}

private struct EmailField: View {
    @Binding var email: String

    var body: some View {
        TextField("E-mail", text: $email)
            .textContentType(.emailAddress)
            .keyboardType(.emailAddress)
            .textInputAutocapitalization(.never)
            .autocorrectionDisabled()
    }
}

struct RegisterView: View {
    @EnvironmentObject var model: AppModel
    @State private var name = ""
    @State private var email = ""
    @State private var password = ""
    @State private var confirmation = ""

    var body: some View {
        Form {
            Section {
                TextField("Seu nome", text: $name).textContentType(.givenName)
                EmailField(email: $email)
                SecureField("Senha (8+ caracteres)", text: $password).textContentType(.newPassword)
                SecureField("Repita a senha", text: $confirmation).textContentType(.newPassword)
            }
            ActionButton("Criar conta") {
                await model.register(name: name, email: email, password: password, confirmation: confirmation)
            }
        }
        .navigationTitle("Criar conta")
    }
}

struct ForgotView: View {
    @EnvironmentObject var model: AppModel
    @State private var email = ""
    @State private var sent = false

    var body: some View {
        Form {
            Section {
                EmailField(email: $email)
            } footer: {
                if sent { Text("Se existir uma conta com esse e-mail, o link chega em instantes.") }
            }
            ActionButton("Enviar link") {
                let error = await model.forgotPassword(email: email)
                sent = error == nil
                return error
            }
        }
        .navigationTitle("Recuperar senha")
    }
}

enum Biometrics {
    private static var context: LAContext? {
        let context = LAContext()
        return context.canEvaluatePolicy(.deviceOwnerAuthenticationWithBiometrics, error: nil) ? context : nil
    }

    /// Há Face ID ou Touch ID cadastrado.
    static var available: Bool { context != nil }

    static var name: String { context?.biometryType == .touchID ? "Touch ID" : "Face ID" }

    /// Pede Face ID/Touch ID; o código do aparelho serve de reserva.
    static func ask() async -> Bool {
        (try? await LAContext().evaluatePolicy(.deviceOwnerAuthentication, localizedReason: "Entrar no Pair")) ?? false
    }
}

/// App com sessão salva, esperando o Face ID.
struct LockView: View {
    @EnvironmentObject var model: AppModel

    var body: some View {
        VStack(spacing: 16) {
            Text("Oi, \(model.profile?.name ?? "")!").font(.title.bold())
            Button("Entrar com \(Biometrics.name)") { unlock() }
                .buttonStyle(.borderedProminent)
                .controlSize(.large)
            Button("Entrar com e-mail e senha") { model.logout() }
        }
        .task { unlock() }
    }

    private func unlock() {
        Task {
            if await Biometrics.ask() { model.locked = false }
        }
    }
}
