import SwiftUI
import Shared

enum ThemeMode: String, CaseIterable {
    case system, light, dark

    var title: String {
        switch self {
        case .system: return "Sistema"
        case .light: return "Claro"
        case .dark: return "Escuro"
        }
    }

    var scheme: ColorScheme? {
        switch self {
        case .system: return nil
        case .light: return .light
        case .dark: return .dark
        }
    }
}

@MainActor
final class AppModel: ObservableObject {
    private let account: AccountRepository
    private let defaults = UserDefaults.standard

    @Published var profile: Profile?
    @Published var locked = false
    @Published var events: [CoupleEvent] = []
    @Published var wishes = WishLists(mine: [], partner: [])
    @Published var hugs = Hugs(sent: 0, received: 0, lastReceivedAt: nil)
    @Published var deviceLogin: DeviceLogin?
    @Published var themeMode: ThemeMode {
        didSet { defaults.set(themeMode.rawValue, forKey: "theme") }
    }
    @Published var biometricsOn: Bool {
        didSet {
            defaults.set(biometricsOn, forKey: "biometrics")
            Task {
                if biometricsOn { _ = try? await account.rememberDevice() } else { _ = try? await account.forgetDevice() }
                deviceLogin = account.deviceLogin
            }
        }
    }
    private var leftAt: Date?

    init() {
        let url = Bundle.main.object(forInfoDictionaryKey: "API_URL") as? String ?? ""
        // Chave pública do app no Firebase (a mesma do GoogleService-Info.plist; não é segredo).
        let firebaseKey = Bundle.main.object(forInfoDictionaryKey: "FIREBASE_API_KEY") as? String ?? ""
        account = AccountRepository(baseUrl: url, firebaseKey: firebaseKey, store: KeychainStore(), deviceStore: KeychainStore(account: "device"))
        themeMode = ThemeMode(rawValue: UserDefaults.standard.string(forKey: "theme") ?? "") ?? .system
        biometricsOn = UserDefaults.standard.object(forKey: "biometrics") as? Bool ?? true
        profile = account.profile
        deviceLogin = account.deviceLogin
        locked = shouldLock
        // Quando o FCM entrega ou troca o endereço do aparelho, avisa o servidor (se houver login).
        PushDelegate.onToken = { [weak self] token in
            Task { @MainActor in _ = try? await self?.account.registerPush(token: token, platform: "ios") }
        }
        if profile != nil { PushDelegate.requestPermission() }
    }

    func favorites(owner: String) -> PairStore {
        PairStore(storage: UserDefaultsStore(), owner: owner)
    }

    // Cada função devolve a mensagem de erro, ou nil se deu certo.
    func register(name: String, email: String, password: String, confirmation: String) async -> String? {
        await sync { try await self.account.register(name: name, email: email, password: password, confirmation: confirmation) }
    }
    func login(email: String, password: String) async -> String? {
        await sync { try await self.account.login(email: email, password: password) }
    }
    func forgotPassword(email: String) async -> String? {
        await sync { try await self.account.forgotPassword(email: email) }
    }
    func refresh() async -> String? { await sync { try await self.account.refresh() } }
    func connect(code: String) async -> String? { await sync { try await self.account.connect(code: code) } }
    func disconnect() async -> String? { await sync { try await self.account.disconnect() } }
    func deleteAccount() async -> String? { await sync { try await self.account.deleteAccount() } }

    func loadEvents() async -> String? {
        defer { events = account.events }
        do { return try await account.loadEvents() } catch { return "Algo deu errado. Tente de novo." }
    }
    func saveEvent(id: Int32?, title: String, day: String, kind: EventKind, yearly: Bool) async -> String? {
        defer { events = account.events }
        do { return try await account.saveEvent(id: id.map { KotlinInt(int: $0) }, title: title, day: day, kind: kind, yearly: yearly) }
        catch { return "Algo deu errado. Tente de novo." }
    }
    func deleteEvent(id: Int32) async -> String? {
        defer { events = account.events }
        do { return try await account.deleteEvent(id: id) } catch { return "Algo deu errado. Tente de novo." }
    }

    func loadHugs() async -> String? {
        defer { hugs = account.hugs }
        do { return try await account.loadHugs() } catch { return "Algo deu errado. Tente de novo." }
    }
    func sendHug() async -> String? {
        defer { hugs = account.hugs }
        do { return try await account.sendHug() } catch { return "Algo deu errado. Tente de novo." }
    }
    func loadWishes() async -> String? {
        defer { wishes = account.wishes }
        do { return try await account.loadWishes() } catch { return "Algo deu errado. Tente de novo." }
    }
    func saveWish(id: Int32?, title: String, kind: WishKind, note: String) async -> String? {
        defer { wishes = account.wishes }
        do { return try await account.saveWish(id: id.map { KotlinInt(int: $0) }, title: title, kind: kind, note: note) }
        catch { return "Algo deu errado. Tente de novo." }
    }
    func deleteWish(id: Int32) async -> String? {
        defer { wishes = account.wishes }
        do { return try await account.deleteWish(id: id) } catch { return "Algo deu errado. Tente de novo." }
    }
    func setBought(id: Int32, bought: Bool) async -> String? {
        defer { wishes = account.wishes }
        do { return try await account.setBought(id: id, bought: bought) } catch { return "Algo deu errado. Tente de novo." }
    }

    func loginWithDevice() async -> String? { await sync { try await self.account.loginWithDevice() } }

    func logout() {
        if let token = PushDelegate.token {
            // Tira este aparelho da conta que saiu, antes de apagar a sessão.
            Task { _ = try? await account.unregisterPush(token: token); account.logout() }
        } else {
            account.logout()
        }
        profile = nil
        events = []
        wishes = WishLists(mine: [], partner: [])
        hugs = Hugs(sent: 0, received: 0, lastReceivedAt: nil)
        locked = false
    }

    private func sync(_ call: () async throws -> String?) async -> String? {
        let error: String?
        do { error = try await call() } catch { return "Algo deu errado. Tente de novo." }
        profile = account.profile
        if profile == nil { locked = false }
        // Prepara o acesso por Face ID para quando a pessoa sair da conta.
        if error == nil, biometricsOn, Biometrics.available { _ = try? await account.rememberDevice() }
        deviceLogin = account.deviceLogin
        if error == nil, profile != nil {
            PushDelegate.requestPermission()
            if let token = PushDelegate.token { _ = try? await account.registerPush(token: token, platform: "ios") }
        }
        return error
    }

    private var shouldLock: Bool { account.profile != nil && biometricsOn && Biometrics.available }

    func left() { leftAt = Date() }

    /// Volta a pedir o Face ID depois de 5 minutos fora do app.
    func cameBack() {
        if let leftAt, Date().timeIntervalSince(leftAt) > 5 * 60, shouldLock { locked = true }
        leftAt = nil
    }
}
