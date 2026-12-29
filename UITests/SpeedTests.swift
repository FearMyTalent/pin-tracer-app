import XCTest

/// Hoe snel start de app, en hoeveel werk doet hij? Alleen om twee versies op dezelfde Mac te vergelijken, zie app.yml.
final class SpeedTests: XCTestCase {
    @MainActor
    private func demo(_ arguments: String...) -> XCUIApplication {
        let app = XCUIApplication()
        // De tiktest laat het eenvoudige scherm en de knoppen voor chips en putts aan staan.
        app.launchArguments = ["-demoHole", "6", "-demoWind", "320", "-showsSimple", "NO", "-showsPutts", "NO"] + arguments
        return app
    }

    @MainActor
    private func work(of app: XCUIApplication, _ block: () -> Void) {
        app.launch()
        sleep(5)
        measure(metrics: [XCTCPUMetric(application: app), XCTMemoryMetric(application: app)], block: block)
    }

    @MainActor
    func testStarting() {
        let app = demo()
        measure(metrics: [XCTApplicationLaunchMetric()]) { app.launch() }
    }

    /// De kaart staat stil in beeld, met elke seconde een meting. Dit bepaalt vooral je batterij.
    @MainActor
    func testWaitingOnAHole() {
        work(of: demo()) { sleep(10) }
    }

    @MainActor
    func testChangingHoles() {
        let app = demo()
        work(of: app) {
            for name in ["Volgende hole", "Vorige hole"] {
                app.buttons[name].tap()
                sleep(1)
            }
        }
    }

    @MainActor
    func testScrollingHome() {
        let app = demo("-demoStart", "YES")
        work(of: app) {
            app.swipeUp()
            app.swipeDown()
        }
    }
}
