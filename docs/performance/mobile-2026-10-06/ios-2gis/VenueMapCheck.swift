import XCTest

final class VenueMapCheck: XCTestCase {
    let app = XCUIApplication(bundleIdentifier: "com.sarqytapp")

    func element(_ label: String) -> XCUIElement {
        let button = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", label)).firstMatch
        if button.exists { return button }
        return app.descendants(matching: .any).matching(NSPredicate(
            format: "label == %@ OR label BEGINSWITH %@ OR label BEGINSWITH %@",
            label, label + "\n", label + ", ")).firstMatch
    }
    func capture(_ name: String) {
        let screenshot = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        screenshot.name = name
        screenshot.lifetime = .keepAlways
        add(screenshot)
    }
    override func tearDown() {
        capture("final-screen")
        let tree = XCTAttachment(string: app.debugDescription)
        tree.name = "accessibility-tree"
        tree.lifetime = .keepAlways
        add(tree)
        super.tearDown()
    }
    func tap(_ label: String) {
        let control = element(label)
        XCTAssertTrue(control.waitForExistence(timeout: 10), app.debugDescription)
        control.tap()
    }
    func testDeliceMapLink() {
        continueAfterFailure = false
        app.launch()
        let spring = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        for _ in 0..<4 {
            if spring.alerts.firstMatch.waitForExistence(timeout: 1) {
                let alert = spring.alerts.firstMatch
                let deny = alert.buttons.matching(NSPredicate(format:
                    "label IN %@", ["Не разрешать", "Don’t Allow", "Don't Allow"])).firstMatch
                if deny.exists { deny.tap() }
            }
            if element("Понятно").exists { tap("Понятно") }
            if element("Продолжить без аккаунта").exists { tap("Продолжить без аккаунта") }
        }
        capture("01-feed")
        tap("Заведения")
        let search = app.textViews.firstMatch
        search.tap()
        search.typeText("Délice")
        Thread.sleep(forTimeInterval: 1)
        capture("venue-list-before-tap")
        let venue = element("Délice")
        XCTAssertTrue(venue.waitForExistence(timeout: 5), app.debugDescription)
        venue.tap()
        let link = element("Посмотреть в 2ГИС")
        XCTAssertTrue(link.waitForExistence(timeout: 10), app.debugDescription)
        XCTAssertTrue(link.isHittable)
        XCTAssertFalse(app.keyboards.firstMatch.exists, "Keyboard remained on the venue page")
        XCTAssertGreaterThanOrEqual(link.frame.width, 300)
        capture("02-delice-2gis")
        link.tap()
        let safari = XCUIApplication(bundleIdentifier: "com.apple.mobilesafari")
        XCTAssertTrue(safari.wait(for: .runningForeground, timeout: 15), "Map link did not open Safari")
        Thread.sleep(forTimeInterval: 6)
        capture("03-2gis-destination")
        XCTAssertTrue(safari.staticTexts.containing(NSPredicate(format: "label CONTAINS %@", "Щепкина")).firstMatch.waitForExistence(timeout: 10), safari.debugDescription)
        let browserTree = XCTAttachment(string: safari.debugDescription)
        browserTree.name = "browser-tree"
        browserTree.lifetime = .keepAlways
        add(browserTree)
    }
}
