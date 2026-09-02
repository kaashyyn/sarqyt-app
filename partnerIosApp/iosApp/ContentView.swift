import SwiftUI
import Shared

/// Мост между SwiftUI и общим Compose-кодом: весь UI приложения живёт
/// внутри контроллера, который отдаёт `MainViewController()` из :shared.
struct ComposeView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        let page = Int32(ProcessInfo.processInfo.environment["SARQYT_SCREENSHOT_PAGE"] ?? "-1") ?? -1
        return MainViewControllerKt.PartnerMainViewController(demoPage: page)
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}

struct ContentView: View {
    var body: some View {
        ComposeView()
            // Клавиатуру на экранах входа и онбординга обрабатывает сам Compose.
            .ignoresSafeArea(.keyboard)
    }
}
