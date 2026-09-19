import XCTest
final class StoreCaptureTests: XCTestCase {
    let app = XCUIApplication(bundleIdentifier: "com.sarqytapp")
    func el(_ label: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "label == %@ OR label BEGINSWITH %@", label, label + "\n")).firstMatch
    }
    func tap(_ label: String) {
        let e=el(label)
        XCTAssertTrue(e.waitForExistence(timeout: 15), "Missing \(label): \(app.debugDescription)")
        for _ in 0..<3 { if e.isHittable { break }; app.swipeUp() }
        e.tap()
    }
    func shot(_ name: String) {
        Thread.sleep(forTimeInterval: 1)
        let a=XCTAttachment(screenshot: app.screenshot()); a.name=name; a.lifetime = .keepAlways; add(a)
    }
    func testStoreScreens() {
        continueAfterFailure=false
        addUIInterruptionMonitor(withDescription: "System permission") { alert in
            for title in ["Не разрешать", "Don’t Allow", "Don't Allow"] { if alert.buttons[title].exists { alert.buttons[title].tap();return true } }
            return false
        }
        app.launch()
        Thread.sleep(forTimeInterval: 4)
        let spring=XCUIApplication(bundleIdentifier:"com.apple.springboard")
        if spring.alerts.firstMatch.exists { let a=spring.alerts.firstMatch; if a.buttons["Не разрешать"].exists { a.buttons["Не разрешать"].tap() } else { a.buttons.firstMatch.tap() } }
        if el("Понятно").waitForExistence(timeout: 2) { tap("Понятно") }
        if el("Ваш телефон").exists { tap("Далее");tap("Пропустить") }
        tap("Обзор")
        XCTAssertTrue(el("Six Coffee & Wine").waitForExistence(timeout: 20), app.debugDescription)
        shot("01-feed")
        tap("Карты");Thread.sleep(forTimeInterval: 6);shot("03-map")
        tap("Профиль")
        if el("Войти или создать аккаунт").exists {
            tap("Войти или создать аккаунт")
            let f=app.textViews.firstMatch;XCTAssertTrue(f.waitForExistence(timeout: 5));f.tap();f.typeText("store-capture@sarqyt.test\n")
            let codeText=app.staticTexts.containing(NSPredicate(format:"label CONTAINS %@", "Ваш код")).firstMatch
            XCTAssertTrue(codeText.waitForExistence(timeout: 15), app.debugDescription)
            let value=codeText.label
            let regex=try! NSRegularExpression(pattern:"[0-9]{6}")
            let range=regex.firstMatch(in:value,range:NSRange(value.startIndex...,in:value))!.range
            let code=(value as NSString).substring(with:range)
            let c=app.textViews.firstMatch;c.tap();c.typeText(code + "\n");if el("Войти").waitForExistence(timeout: 2) { tap("Войти") }
            if el("Ваш телефон").waitForExistence(timeout: 3) {
                let p=app.textViews.firstMatch;if (p.value as? String ?? "").filter({$0.isNumber}).isEmpty { p.tap();p.typeText("7000000127\n") };tap("Далее");tap("Пропустить")
            }
        }
        tap("Обзор");tap("Six Coffee & Wine");shot("04-box")
        tap("Добавить в корзину");tap("Демо: оформить без оплаты")
        XCTAssertTrue(el("Заказ оформлен!").waitForExistence(timeout: 20),app.debugDescription)
        Thread.sleep(forTimeInterval: 5);shot("06-confirmed")
        tap("Вернуться на главную");tap("Заказы");tap("Six Coffee & Wine")
        shot("05-pickup")
        // Full-screen ticket closes via its back icon.
        if el("Закрыть").exists {tap("Закрыть")} else if el("Назад").exists {tap("Назад")} else {app.coordinate(withNormalizedOffset:CGVector(dx:0.08,dy:0.08)).tap()}
        tap("Профиль");shot("02-impact")
    }
}
