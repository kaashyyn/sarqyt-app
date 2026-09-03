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
    final class Coordinator: NSObject, UIGestureRecognizerDelegate {
        weak var rootView: UIView?
        private var keyboardVisible = false

        override init() {
            super.init()
            NotificationCenter.default.addObserver(
                self,
                selector: #selector(keyboardWillShow),
                name: UIResponder.keyboardWillShowNotification,
                object: nil
            )
            NotificationCenter.default.addObserver(
                self,
                selector: #selector(keyboardWillHide),
                name: UIResponder.keyboardWillHideNotification,
                object: nil
            )
        }

        deinit {
            NotificationCenter.default.removeObserver(self)
        }

        @objc private func keyboardWillShow() {
            keyboardVisible = true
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

        @objc private func keyboardWillHide() {
            keyboardVisible = false
        }

        func installTapToDismiss(on view: UIView) {
            rootView = view
            let tap = UITapGestureRecognizer(target: self, action: #selector(dismissKeyboard))
            tap.cancelsTouchesInView = false
            tap.delegate = self
            view.addGestureRecognizer(tap)
        }

        func gestureRecognizer(_ gestureRecognizer: UIGestureRecognizer, shouldReceive touch: UITouch) -> Bool {
            // Проверяется в момент начала касания. Поэтому первый тап по полю
            // открывает клавиатуру, а любой следующий тап по экрану закрывает её.
            keyboardVisible
        }

        @objc private func dismissKeyboard() {
            rootView?.endEditing(true)
        }
    }

    func makeCoordinator() -> Coordinator { Coordinator() }

    func makeUIViewController(context: Context) -> UIViewController {
        let page = Int32(ProcessInfo.processInfo.environment["SARQYT_SCREENSHOT_PAGE"] ?? "-1") ?? -1
        let controller = MainViewControllerKt.PartnerMainViewController(demoPage: page)
        context.coordinator.installTapToDismiss(on: controller.view)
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
