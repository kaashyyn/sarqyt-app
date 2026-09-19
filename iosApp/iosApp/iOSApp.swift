import SwiftUI
import Shared
import UserNotifications
import FirebaseCore
import FirebaseMessaging

final class NotificationDelegate: NSObject, UIApplicationDelegate, UNUserNotificationCenterDelegate, MessagingDelegate {
    func application(_ application: UIApplication, didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil) -> Bool {
        // Настройки берутся из GoogleService-Info.plist в ресурсах приложения.
        FirebaseApp.configure()
        Messaging.messaging().delegate = self
        UNUserNotificationCenter.current().delegate = self
        // Регистрация в APNs диалога не показывает: разрешение на уведомления
        // спрашивает само приложение, когда человек их включает. Токен нужен
        // заранее, чтобы сервер знал устройство к моменту первого пуша.
        application.registerForRemoteNotifications()
        return true
    }

    func application(_ application: UIApplication, didRegisterForRemoteNotificationsWithDeviceToken deviceToken: Data) {
        // Firebase сам меняет APNs-токен на FCM-токен и отдаёт его в messaging(_:didReceiveRegistrationToken:).
        Messaging.messaging().apnsToken = deviceToken
    }

    func application(_ application: UIApplication, didFailToRegisterForRemoteNotificationsWithError error: Error) {
        // На симуляторе без push-окружения сюда попадают всегда — это не авария.
        print("[Push] APNs registration failed: \(error.localizedDescription)")
    }

    func messaging(_ messaging: Messaging, didReceiveRegistrationToken fcmToken: String?) {
        guard let fcmToken, !fcmToken.isEmpty else { return }
        #if DEBUG
        // Токен для «Send test message» в консоли Firebase. Только в Debug:
        // в релизных логах идентификатору устройства делать нечего.
        print("[Push] FCM token: \(fcmToken)")
        #endif
        PushRegistration.shared.update(token: fcmToken, platform: "ios")
    }

    func userNotificationCenter(_ center: UNUserNotificationCenter, willPresent notification: UNNotification,
                                withCompletionHandler completionHandler: @escaping (UNNotificationPresentationOptions) -> Void) {
        completionHandler([.banner, .list, .sound])
    }

    func userNotificationCenter(_ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse,
                                withCompletionHandler completionHandler: @escaping () -> Void) {
        // Пуш о новом боксе несёт id бокса и заведения — открываем их.
        // Напоминания о заказе приходят без этих полей и просто открывают приложение.
        let info = response.notification.request.content.userInfo
        if let listingId = info["listingId"] as? String, let merchantId = info["merchantId"] as? String {
            PushRegistration.shared.opened(listingId: listingId, merchantId: merchantId)
        }
        completionHandler()
    }
}

@main
struct iOSApp: App {
    @UIApplicationDelegateAdaptor(NotificationDelegate.self) private var notificationDelegate
    var body: some Scene {
        WindowGroup {
            ContentView()
                // Compose сам рисует под системными панелями и учитывает
                // safe area, поэтому SwiftUI-отступы здесь только мешают.
                .ignoresSafeArea(.all)
                // Universal Links: ссылку sarqytapp.com/go/<код> система
                // отдаёт приложению, а не Safari, — но только если домен
                // объявлен в iosApp.entitlements И подтверждён файлом
                // /.well-known/apple-app-site-association на сервере.
                //
                // Оба обработчика нужны: onOpenURL ловит запуск по ссылке,
                // onContinueUserActivity — переход в уже запущенное
                // приложение, и подменять один другим нельзя.
                .onOpenURL { url in
                    Referrals.shared.handleLink(url: url.absoluteString)
                }
                .onContinueUserActivity(NSUserActivityTypeBrowsingWeb) { activity in
                    guard let url = activity.webpageURL else { return }
                    Referrals.shared.handleLink(url: url.absoluteString)
                }
        }
    }
}
