import FirebaseCore
import FirebaseMessaging
import UIKit
import UserNotifications

/// Notificações push: o FCM entrega pelo APNs da Apple. O app configura o Firebase pelo Info.plist.
final class PushDelegate: NSObject, UIApplicationDelegate, UNUserNotificationCenterDelegate, MessagingDelegate {
    /// Chamado quando o FCM entrega ou troca o endereço deste aparelho.
    static var onToken: ((String) -> Void)?
    private(set) static var token: String?

    func application(_ application: UIApplication, didFinishLaunchingWithOptions options: [UIApplication.LaunchOptionsKey: Any]? = nil) -> Bool {
        let info = Bundle.main
        if let appId = info.object(forInfoDictionaryKey: "FIREBASE_APP_ID") as? String, !appId.isEmpty,
           let sender = info.object(forInfoDictionaryKey: "FIREBASE_SENDER_ID") as? String {
            let options = FirebaseOptions(googleAppID: appId, gcmSenderID: sender)
            options.projectID = info.object(forInfoDictionaryKey: "FIREBASE_PROJECT_ID") as? String
            options.apiKey = info.object(forInfoDictionaryKey: "FIREBASE_API_KEY") as? String
            FirebaseApp.configure(options: options)
            Messaging.messaging().delegate = self
            UNUserNotificationCenter.current().delegate = self
        }
        return true
    }

    /// Pede permissão e registra no APNs. Chamar depois do login, não na abertura do app.
    static func requestPermission() {
        UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .badge, .sound]) { granted, _ in
            if granted { DispatchQueue.main.async { UIApplication.shared.registerForRemoteNotifications() } }
        }
    }

    func application(_ application: UIApplication, didRegisterForRemoteNotificationsWithDeviceToken deviceToken: Data) {
        Messaging.messaging().apnsToken = deviceToken
    }

    func messaging(_ messaging: Messaging, didReceiveRegistrationToken fcmToken: String?) {
        guard let fcmToken else { return }
        Self.token = fcmToken
        Self.onToken?(fcmToken)
    }

    /// Com o app aberto, mostra o aviso mesmo assim.
    func userNotificationCenter(_ center: UNUserNotificationCenter, willPresent notification: UNNotification) async -> UNNotificationPresentationOptions {
        [.banner, .sound]
    }
}
