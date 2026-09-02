import SwiftUI
import Shared

@main
struct iOSApp: App {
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
