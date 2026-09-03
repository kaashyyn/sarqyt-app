import SwiftUI
import UIKit
import Shared

private extension UIView {
    func sarqytFirstResponder() -> UIView? {
        if isFirstResponder { return self }
        for child in subviews {
            if let responder = child.sarqytFirstResponder() { return responder }
        }
        return nil
    }
}

/// Мост между SwiftUI и общим Compose-кодом: весь UI приложения живёт
/// внутри контроллера, который отдаёт `MainViewController()` из :shared.
struct ComposeView: UIViewControllerRepresentable {
    final class Coordinator: NSObject {
        weak var rootView: UIView?

        override init() {
            super.init()
            NotificationCenter.default.addObserver(
                self,
                selector: #selector(keyboardWillShow),
                name: UIResponder.keyboardWillShowNotification,
                object: nil
            )
        }

        deinit {
            NotificationCenter.default.removeObserver(self)
        }

        @objc private func keyboardWillShow() {
            DispatchQueue.main.async { [weak self] in
                guard let self, let responder = rootView?.sarqytFirstResponder() else { return }
                let toolbar = UIToolbar()
                toolbar.sizeToFit()
                toolbar.items = [
                    UIBarButtonItem(systemItem: .flexibleSpace),
                    UIBarButtonItem(title: "Готово", style: .done, target: self, action: #selector(self.dismissKeyboard)),
                ]

                if let textField = responder as? UITextField {
                    textField.inputAccessoryView = toolbar
                    textField.reloadInputViews()
                } else if let textView = responder as? UITextView {
                    textView.inputAccessoryView = toolbar
                    textView.reloadInputViews()
                }
            }
        }

        @objc private func dismissKeyboard() {
            rootView?.endEditing(true)
        }
    }

    func makeCoordinator() -> Coordinator { Coordinator() }

    func makeUIViewController(context: Context) -> UIViewController {
        let page = Int32(ProcessInfo.processInfo.environment["SARQYT_SCREENSHOT_PAGE"] ?? "-1") ?? -1
        let controller = MainViewControllerKt.PartnerMainViewController(demoPage: page)
        context.coordinator.rootView = controller.view
        return controller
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
