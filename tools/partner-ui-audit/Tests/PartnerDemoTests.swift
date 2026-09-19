import XCTest
final class PartnerDemoTests: XCTestCase {
    let app = XCUIApplication(bundleIdentifier: "com.sarqytapp.partner.demoaudit")
    func el(_ label: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "label == %@ OR label BEGINSWITH %@", label, label + "\n")).firstMatch
    }
    func tap(_ label: String) {
        print("TAP: \(label)")
        let buttons = app.buttons.matching(NSPredicate(format: "label == %@ OR label BEGINSWITH %@", label, label + "\n"))
        let e = buttons.firstMatch.exists ? buttons.firstMatch : el(label)
        _ = e.waitForExistence(timeout: 3)
        for _ in 0..<6 { if e.exists && e.isHittable { break }; app.swipeUp() }
        XCTAssertTrue(e.waitForExistence(timeout: 8), "Missing \(label): \(app.debugDescription)")
        if e.exists { e.tap() }
    }
    func testDemoWithoutServer() {
        continueAfterFailure = false
        app.launchEnvironment["SARQYT_UI_TEST"] = "1"
        app.launch()
        XCTAssertTrue(el("Демонстрационное заведение").waitForExistence(timeout: 20), app.debugDescription)
        if el("Понятно").exists { tap("Понятно") }
        tap("Заказы")
        XCTAssertTrue(el("Айдана").waitForExistence(timeout: 5))
        tap("Не забрали")
        // Compose 1.7 dialogs render outside the main accessibility tree.
        // Position verified from the iPhone 17 Pro screenshot.
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.66, dy: 0.58)).tap()
        XCTAssertFalse(el("Введите рабочую почту партнёра").exists)
        tap("Ещё")
        tap("Договор")
        tap("Проверить демо-подписание")
        XCTAssertTrue(el("Демо: подпись смоделирована").waitForExistence(timeout: 5), app.debugDescription)
        let a = XCTAttachment(screenshot: app.screenshot()); a.name = "offline-demo-contract"; a.lifetime = .keepAlways; add(a)
        tap("Ещё")
        tap("Выплаты")
        XCTAssertTrue(app.state == .runningForeground)
        tap("Отзывы")
        XCTAssertTrue(el("Мария").waitForExistence(timeout: 5), app.debugDescription)
        tap("Ещё")
        tap("Сбросить демо")
        tap("Заказы")
        XCTAssertTrue(el("Айдана").waitForExistence(timeout: 5))
        XCTAssertTrue(el("Готов к выдаче").exists)
        let b = XCTAttachment(screenshot: app.screenshot()); b.name = "offline-demo-orders"; b.lifetime = .keepAlways; add(b)
    }
    func testTabletDemo() throws {
        try XCTSkipUnless(UIDevice.current.userInterfaceIdiom == .pad)
        continueAfterFailure = false
        app.launchEnvironment["SARQYT_UI_TEST"] = "1"
        app.launch()
        XCTAssertTrue(el("Демонстрационное заведение").waitForExistence(timeout: 20))
        for tab in ["Заказы", "Отзывы", "Выплаты", "Профиль", "Договор"] { tap(tab) }
        tap("Проверить демо-подписание")
        XCTAssertTrue(el("Демо: подпись смоделирована").waitForExistence(timeout: 5))
        XCUIDevice.shared.orientation = .landscapeLeft
        tap("Заказы")
        XCTAssertTrue(el("Айдана").waitForExistence(timeout: 5))
        let a = XCTAttachment(screenshot: app.screenshot()); a.name = "ipad-offline-demo"; a.lifetime = .keepAlways; add(a)
        XCUIDevice.shared.orientation = .portrait
    }

}
