import SwiftUI
import Shared

@main
struct PairApp: App {
    @UIApplicationDelegateAdaptor(PushDelegate.self) private var push
    @StateObject private var model = AppModel()
    @Environment(\.scenePhase) private var phase

    var body: some Scene {
        WindowGroup {
            RootView()
                .environmentObject(model)
                .tint(.rose)
                .preferredColorScheme(model.themeMode.scheme)
        }
        .onChange(of: phase) { _, new in
            if new == .background { model.left() }
            if new == .active { model.cameBack() }
        }
    }
}

struct RootView: View {
    @EnvironmentObject var model: AppModel

    var body: some View {
        if let profile = model.profile {
            if model.locked {
                LockView()
            } else {
                HomeView(profile: profile)
            }
        } else {
            LoginView()
        }
    }
}

extension Color {
    /// Rosa do app, um pouco mais claro no tema escuro.
    static let rose = Color(UIColor { traits in
        traits.userInterfaceStyle == .dark
            ? UIColor(red: 0.91, green: 0.36, blue: 0.48, alpha: 1)
            : UIColor(red: 0.76, green: 0.22, blue: 0.35, alpha: 1)
    })
}
