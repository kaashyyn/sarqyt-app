import XCTest

/// Листает ленту Sarqyt на реальном iPhone, пока Instruments пишет подвисания.
/// Входит в аккаунт: фоновое обновление заказов (и его сохранение) идёт только
/// у вошедшего пользователя.
final class ScrollPerfTests: XCTestCase {
    let app = XCUIApplication(bundleIdentifier: "com.sarqytapp")
    func el(_ label: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "label == %@ OR label BEGINSWITH %@", label, label + "\n")).firstMatch
    }
    func tapIf(_ label: String, _ timeout: TimeInterval = 3) { let e = el(label); if e.waitForExistence(timeout: timeout) { e.tap() } }
    func dismissSystemAlerts() {
        let spring = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        for _ in 0..<3 {
            let a = spring.alerts.firstMatch
            guard a.waitForExistence(timeout: 2) else { return }
            for t in ["Разрешить", "Allow", "Не разрешать", "Don’t Allow", "OK"] where a.buttons[t].exists { a.buttons[t].tap(); break }
        }
    }
    func testScrollFeed() {
        continueAfterFailure = true
        app.launch()
        dismissSystemAlerts()
        tapIf("Понятно", 6)
        if el("Ваш телефон").exists { tapIf("Далее"); tapIf("Пропустить") }
        tapIf("Профиль", 10)
        if el("Войти или создать аккаунт").waitForExistence(timeout: 4) {
            el("Войти или создать аккаунт").tap()
            let f = app.textViews.firstMatch
            if f.waitForExistence(timeout: 8) {
                f.tap(); f.typeText("scroll-perf@sarqyt.test\n")
                let codeText = app.staticTexts.containing(NSPredicate(format: "label CONTAINS %@", "Ваш код")).firstMatch
                if codeText.waitForExistence(timeout: 15),
                   let r = try? NSRegularExpression(pattern: "[0-9]{6}"),
                   let m = r.firstMatch(in: codeText.label, range: NSRange(codeText.label.startIndex..., in: codeText.label)) {
                    let code = (codeText.label as NSString).substring(with: m.range)
                    let c = app.textViews.firstMatch; c.tap(); c.typeText(code + "\n")
                    tapIf("Войти", 2)
                    if el("Ваш телефон").waitForExistence(timeout: 4) {
                        let p = app.textViews.firstMatch
                        if (p.value as? String ?? "").filter({ $0.isNumber }).isEmpty { p.tap(); p.typeText("7000000128\n") }
                        tapIf("Далее"); tapIf("Пропустить")
                    }
                }
            }
        }
        dismissSystemAlerts()
        tapIf("Обзор", 10)
        XCTAssertTrue(el("Рекомендуем вам").waitForExistence(timeout: 20), "Лента не загрузилась")
        print("PERF_MARK start \(Date().timeIntervalSince1970)")
        let window = app.windows.firstMatch
        // ~60 секунд листания: несколько циклов фонового обновления заказов (8 с) и каталога (15 с).
        let end = Date().addingTimeInterval(60)
        while Date() < end {
            for _ in 0..<3 { window.swipeUp(velocity: .fast) }
            for _ in 0..<3 { window.swipeDown(velocity: .fast) }
        }
        print("PERF_MARK end \(Date().timeIntervalSince1970)")
    }
}
