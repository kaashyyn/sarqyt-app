import SwiftUI
import Shared

/// Мост между SwiftUI и общим Compose-кодом: весь UI приложения живёт
/// внутри контроллера, который отдаёт `MainViewController()` из :shared.
struct ComposeView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController()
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
