import XCTest

/// Speelt een korte ronde door echt op de knoppen te tikken. app.yml zet de telefoon op hole 1 en begint met een lege app.
final class RoundUITests: XCTestCase {
    @MainActor
    func testPlayingARound() throws {
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launch()

        func button(_ text: String) -> XCUIElement {
            app.buttons.matching(NSPredicate(format: "label CONTAINS %@", text)).firstMatch
        }
        func tap(_ element: XCUIElement, line: UInt = #line) {
            XCTAssertTrue(element.waitForExistence(timeout: 10), "\(element)", line: line)
            element.tap()
        }
        func expect(_ element: XCUIElement, line: UInt = #line) {
            XCTAssertTrue(element.waitForExistence(timeout: 10), "\(element)", line: line)
        }
        func shot(_ name: String) throws {
            sleep(2)
            try XCUIScreen.main.screenshot().pngRepresentation.write(to: URL(filePath: "/tmp/pintracer-\(name).png"))
        }

        // Het versienummer onderaan opent de lijst, met deze versie bovenaan.
        app.swipeUp()
        let version = button("Versie ")
        expect(version)
        try shot("versie")
        let number = try XCTUnwrap(version.label.firstMatch(of: /Versie [0-9.]+/)).output
        tap(version)
        expect(app.descendants(matching: .any)[String(number)].firstMatch)
        try shot("nieuw")
        app.navigationBars.buttons.firstMatch.tap()
        app.swipeDown()

        // Clubs: bewaard zonder op "Klaar" te tikken.
        try shot("begin")
        tap(button("Mijn tas"))
        expect(app.staticTexts["1 van 14 clubs"]) // alleen de putter
        let iron = app.textFields["IJzer 7, meters"]
        for _ in 0..<5 where !iron.isHittable { app.swipeUp() }
        tap(iron)
        iron.typeText("140")
        expect(app.staticTexts["2 van 14 clubs"])
        tap(app.buttons["IJzer 7"])
        expect(app.staticTexts["1 van 14 clubs"])
        tap(app.buttons["IJzer 7"])
        try shot("tas")
        app.navigationBars.buttons.firstMatch.tap()

        // Handicap: met een komma, en een getal dat niet kan.
        tap(button("Mijn handicap"))
        let handicap = app.textFields["Handicap"]
        tap(handicap)
        handicap.typeText("184")
        expect(app.staticTexts["Vul een getal in van 0 tot en met 54, bijvoorbeeld 18,4."])
        handicap.typeText(XCUIKeyboardKey.delete.rawValue + ",4")
        XCTAssertTrue(app.staticTexts["Vul een getal in van 0 tot en met 54, bijvoorbeeld 18,4."].waitForNonExistence(timeout: 5))
        try shot("handicap")
        app.navigationBars.buttons.firstMatch.tap()
        expect(button("18,4"))

        // Een baan pinnen, en weer losmaken.
        tap(app.buttons["Pinnen: The Duke"])
        expect(app.staticTexts["Gepinde banen"])
        XCTAssertLessThan(button("The Duke, 18").frame.minY, button("Best Golf, 18").frame.minY)
        try shot("gepind")
        tap(app.buttons["Losmaken: The Duke"])
        XCTAssertTrue(app.staticTexts["Gepinde banen"].waitForNonExistence(timeout: 5))

        // De Bonte Bij heeft twee teekleuren en geen losse tweede 9.
        tap(button("Golfpark De Bonte Bij, 9"))
        expect(button("Twee keer rond"))
        XCTAssertTrue(app.buttons["Rood"].exists)
        XCTAssertFalse(app.buttons["Blauw"].exists)
        XCTAssertFalse(button("Tweede 9").exists)
        try shot("bontebij")
        app.navigationBars.buttons.firstMatch.tap()

        // 18 holes, beginnend op hole 10.
        let allow = XCUIApplication(bundleIdentifier: "com.apple.springboard").buttons["Allow While Using App"]
        tap(button("The Duke, 18"))
        for _ in 0..<3 where !button("Start op hole 10").exists { app.swipeUp() }
        tap(button("Start op hole 10"))
        if allow.waitForExistence(timeout: 5) { allow.tap() }
        expect(app.staticTexts["Slagen: 0"])
        XCTAssertFalse(app.buttons["Vorige hole"].isEnabled)
        for _ in 1...9 { tap(app.buttons["Volgende hole"]) }
        expect(app.staticTexts["Hole 1"])
        XCTAssertTrue(app.buttons["Volgende hole"].isEnabled)
        try shot("vanaf10")

        // Een lopende ronde verwijderen: eerst annuleren, dan echt. Hij mag niet bij de eerdere rondes komen.
        tap(app.buttons["Slag erbij"])
        tap(app.buttons["Naar het beginscherm"])
        for answer in ["Annuleer", "Verwijder"] {
            expect(button("Verder op hole 1"))
            button("Verder op hole 1").swipeLeft()
            tap(app.buttons["Verwijder"].firstMatch)
            try shot("verwijderen")
            tap(app.alerts.buttons[answer])
        }
        XCTAssertTrue(button("Verder op hole 1").waitForNonExistence(timeout: 5))
        XCTAssertFalse(app.staticTexts["Eerdere rondes"].exists)
        try shot("verwijderd")

        // Baan, tee, 18 holes.
        tap(button("Best Golf, 18"))
        tap(app.buttons["Wit"])
        try shot("wit")
        tap(app.buttons["Blauw"])
        try shot("keuze")
        expect(button("Baanhandicap"))
        tap(button("Hole 1 t/m 18"))

        // Slagen tellen en van hole wisselen.
        for _ in 1...3 { tap(app.buttons["Slag erbij"]) }
        tap(app.buttons["Slag eraf"])
        expect(app.staticTexts["Slagen: 2"])
        expect(app.staticTexts.matching(NSPredicate(format: "label MATCHES %@", "[0-9] extra, [0-9] punten")).firstMatch)

        // Ver uitzoomen, naar het beginscherm en terug: de ronde loopt door en de hole staat weer in beeld.
        let aim = app.descendants(matching: .any)["Speelrichting"].firstMatch
        expect(aim)
        // Knijpen bij het pijltje: over de hele kaart raakt een van de vingers een knop, en dan schuift de kaart alleen.
        for _ in 1...3 { (aim.isHittable ? aim : app.maps.firstMatch).pinch(withScale: 0.25, velocity: -2) }
        expect(app.buttons["Terug naar de hole"])
        try shot("uitgezoomd")
        // Zo ver mogelijk wegschuiven: de baan blijft in beeld.
        for _ in 1...3 { app.maps.firstMatch.swipeDown() }
        try shot("weggeschoven")
        tap(app.buttons["Naar het beginscherm"])
        tap(button("Verder op hole 1"))
        expect(app.staticTexts["Slagen: 2"])
        XCTAssertFalse(app.buttons["Terug naar de hole"].exists)
        expect(aim)
        try shot("terug")

        tap(app.buttons["Volgende hole"])
        tap(app.buttons["Slag erbij"])
        expect(button("Totaal 3"))

        // Club en meten op de kaart.
        XCTAssertFalse(button("7i, 140 meter").exists)
        tap(app.buttons["Clublijst uitklappen"])
        tap(button("7i, 140 meter"))
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.4, dy: 0.4)).tap()
        let measured = app.buttons.matching(NSPredicate(format: "label MATCHES %@", "[0-9]+ m")).firstMatch
        expect(measured)
        try shot("meten")
        measured.tap()
        XCTAssertTrue(measured.waitForNonExistence(timeout: 5))
        // Nog een keer meten, en weghalen met een tik op het richtpunt.
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.4, dy: 0.4)).tap()
        expect(measured)
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.41, dy: 0.405)).tap()
        XCTAssertTrue(measured.waitForNonExistence(timeout: 5))

        // Plek vastzetten met een dubbeltik, losmaken, en de GPS opnieuw starten.
        let toGreen = app.descendants(matching: .any).matching(NSPredicate(format: "label BEGINSWITH %@", "Midden green ")).firstMatch
        expect(toGreen)
        let byGPS = toGreen.label, place = app.coordinate(withNormalizedOffset: CGVector(dx: 0.45, dy: 0.45))
        place.doubleTap()
        try shot("vast")
        expect(app.staticTexts["Plek vastgezet"])
        expect(app.descendants(matching: .any)["Vastgezette plek"].firstMatch)
        XCTAssertNotEqual(toGreen.label, byGPS)
        XCTAssertFalse(measured.exists)
        tap(app.buttons["Losmaken"])
        XCTAssertTrue(app.staticTexts["Plek vastgezet"].waitForNonExistence(timeout: 5))
        XCTAssertEqual(toGreen.label, byGPS)
        place.doubleTap()
        expect(app.staticTexts["Plek vastgezet"])
        tap(app.buttons["GPS opnieuw"])
        XCTAssertTrue(app.staticTexts["Plek vastgezet"].waitForNonExistence(timeout: 5))
        expect(toGreen)
        XCTAssertEqual(toGreen.label, byGPS)

        // Clublijst weer dicht en open.
        tap(app.buttons["Clublijst inklappen"])
        XCTAssertTrue(button("7i, 140 meter").waitForNonExistence(timeout: 5))
        tap(app.buttons["Clublijst uitklappen"])
        expect(button("7i, 140 meter"))
        // Bij een andere hole begint hij weer dicht.
        tap(app.buttons["Volgende hole"])
        expect(app.buttons["Clublijst uitklappen"])
        tap(app.buttons["Vorige hole"])
        tap(app.buttons["Clublijst uitklappen"])

        // Clubs en bunkers omzetten.
        tap(app.buttons["Info en instellingen"])
        tap(app.switches["Clubs en advies"].switches.firstMatch)
        tap(app.switches["Afstand tot bunkers en water"].switches.firstMatch)
        tap(app.switches["Gele afstandslijnen"].switches.firstMatch)
        tap(app.switches["Bunkers op de kaart"].switches.firstMatch)
        try shot("schakelaars")
        app.swipeUp()
        try shot("schuiven")
        tap(app.buttons["Sluit"])
        XCTAssertTrue(app.buttons["Clublijst inklappen"].waitForNonExistence(timeout: 5))
        expect(app.descendants(matching: .any).matching(NSPredicate(format: "label MATCHES %@", "(Bunker|Water), .* meter")).firstMatch)

        try shot("zonder")

        // Eenvoudig scherm: groot getal, kaart open en dicht, en weer dicht bij een andere hole.
        let meters = toGreen.label.prefix { $0 != "," }
        tap(app.buttons["Info en instellingen"])
        tap(app.switches["Eenvoudig scherm"].switches.firstMatch)
        try shot("instelling")
        tap(app.buttons["Sluit"])
        expect(app.buttons["Kaart"])
        XCTAssertEqual(toGreen.label, String(meters))
        XCTAssertFalse(app.maps.firstMatch.exists)
        try shot("eenvoudig")
        tap(app.buttons["Kaart"])
        expect(app.maps.firstMatch)
        try shot("eenvoudigkaart")
        tap(app.buttons["Groot getal"])
        XCTAssertTrue(app.maps.firstMatch.waitForNonExistence(timeout: 5))
        tap(app.buttons["Kaart"])
        tap(app.buttons["Volgende hole"])
        expect(app.buttons["Kaart"])
        tap(app.buttons["Vorige hole"])

        // Scorekaart: hole openen, sluiten, ronde afsluiten.
        tap(button("Totaal 3"))
        try shot("scorekaart")
        expect(app.staticTexts.matching(NSPredicate(format: "label BEGINSWITH %@", "Baanhandicap ")).firstMatch)
        tap(app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "1, 5, 2")).firstMatch)
        expect(app.staticTexts["Slagen: 2"])
        tap(button("Totaal 3"))
        tap(app.buttons["Sluit"])
        tap(button("Totaal 3"))
        tap(app.buttons["Ronde afsluiten"].firstMatch)
        try shot("afsluiten")
        tap(app.alerts.buttons["Afsluiten"])

        // Terug op het beginscherm, met de ronde in de lijst.
        expect(app.staticTexts["Eerdere rondes"])
        XCTAssertFalse(button("Verder op hole").exists)
        app.swipeUp()
        expect(button("holes, tee blauw, 12 punten"))
        try shot("bewaard")
    }
}
