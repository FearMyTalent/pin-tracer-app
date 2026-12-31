import XCTest

/// Speelt een korte ronde door echt op de knoppen te tikken. app.yml zet de telefoon op hole 1 en begint met een lege app.
final class RoundUITests: XCTestCase {
    /// Laat bij een fout zien wat er op dat moment in beeld stond.
    override func record(_ issue: XCTIssue) {
        let step = name.contains("testReturningHome") ? "foutmenu" : "fout"
        MainActor.assumeIsolated {
            try? XCUIScreen.main.screenshot().pngRepresentation.write(to: URL(filePath: "/tmp/pintracer-\(step).png"))
        }
        super.record(issue)
    }

    @MainActor
    func testPlayingARound() throws {
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchArguments = ["-demoWind", "320"]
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
        /// Een lijst maakt regels buiten beeld pas als je erheen schuift.
        func scroll(to element: XCUIElement) {
            for _ in 0..<4 where !element.isHittable { app.swipeUp() }
        }
        /// Op het beginscherm. Na het scrollen is de balk klein: dan komen de tabbladen pas na een tik terug.
        func open(tab: String) {
            if !app.buttons[tab].waitForExistence(timeout: 2) { tap(app.buttons["Toon de tabbladen"]) }
            tap(app.buttons[tab])
        }
        /// Op de kaart: de gouden knop.
        func choose(_ item: String) {
            tap(app.buttons["Meer"])
            tap(app.buttons[item])
        }
        func drag(_ element: XCUIElement, by distance: CGFloat) {
            let start = element.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5))
            start.press(forDuration: 0.05, thenDragTo: start.withOffset(CGVector(dx: distance, dy: 0)))
        }
        /// Terug door midden op het scherm te vegen, niet vanaf de rand.
        func swipeBack(until end: CGFloat = 0.98) {
            app.coordinate(withNormalizedOffset: CGVector(dx: 0.15, dy: 0.6))
                .press(forDuration: 0.05, thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: end, dy: 0.6)))
        }
        func shot(_ name: String) throws {
            sleep(2)
            try XCUIScreen.main.screenshot().pngRepresentation.write(to: URL(filePath: "/tmp/pintracer-\(name).png"))
        }

        // Het versienummer opent de lijst, met deze versie bovenaan.
        try shot("begin")
        open(tab: "Meer")
        let version = button("Versie ")
        expect(version)
        try shot("versie")
        let number = try XCTUnwrap(version.label.firstMatch(of: /Versie [0-9.]+/)).output
        tap(version)
        expect(app.descendants(matching: .any)[String(number)].firstMatch)
        try shot("nieuw")
        swipeBack()
        expect(version)
        // De instellingen, ook zonder ronde.
        tap(app.buttons["Info en instellingen"])
        expect(app.switches["Eenvoudig scherm"])
        tap(app.buttons["Sluit"])

        // Clubs: bewaard zonder op "Klaar" te tikken.
        open(tab: "Tas")
        expect(app.staticTexts["1 van 14 clubs"]) // alleen de putter
        // Naar beneden scrollen maakt de balk klein, naar boven weer groot.
        app.swipeUp()
        expect(app.buttons["Toon de tabbladen"])
        try shot("balkklein")
        app.swipeDown()
        expect(app.buttons["Rondes"])
        let iron = app.textFields["IJzer 7, meters"]
        for _ in 0..<5 where !iron.isHittable { app.swipeUp() }
        tap(iron)
        iron.typeText("140")
        expect(app.staticTexts["2 van 14 clubs"])
        tap(app.buttons["IJzer 7"])
        expect(app.staticTexts["1 van 14 clubs"])
        tap(app.buttons["IJzer 7"])
        try shot("tas")
        tap(app.buttons["Klaar"])
        XCTAssertTrue(app.keyboards.firstMatch.waitForNonExistence(timeout: 5))
        XCTAssertTrue(app.buttons["Klaar"].waitForNonExistence(timeout: 5))
        // Scrollen sluit het toetsenbord ook.
        tap(iron)
        expect(app.keyboards.firstMatch)
        app.swipeUp()
        XCTAssertTrue(app.keyboards.firstMatch.waitForNonExistence(timeout: 5))

        // Handicap: met een komma, en een getal dat niet kan.
        open(tab: "Meer")
        tap(button("Mijn handicap"))
        let handicap = app.textFields["Handicap"]
        tap(handicap)
        handicap.typeText("184")
        expect(app.staticTexts["Vul een getal in van 0 tot en met 54, bijvoorbeeld 18,4."])
        handicap.typeText(XCUIKeyboardKey.delete.rawValue + ",4")
        XCTAssertTrue(app.staticTexts["Vul een getal in van 0 tot en met 54, bijvoorbeeld 18,4."].waitForNonExistence(timeout: 5))
        expect(app.staticTexts["Advies bij deze handicap: tee geel"])
        try shot("handicap")
        tap(app.buttons["Klaar"])
        XCTAssertTrue(app.keyboards.firstMatch.waitForNonExistence(timeout: 5))
        app.navigationBars.buttons.firstMatch.tap()
        expect(button("18,4"))

        // Een baan pinnen, en weer losmaken.
        open(tab: "Banen")
        tap(app.buttons["Pinnen: The Duke"])
        expect(app.staticTexts["Gepinde banen"])
        XCTAssertLessThan(button("The Duke, 18").frame.minY, button("Best Golf, 18").frame.minY)
        try shot("gepind")
        tap(app.buttons["Losmaken: The Duke"])
        XCTAssertTrue(app.staticTexts["Gepinde banen"].waitForNonExistence(timeout: 5))

        // De Bonte Bij heeft twee teekleuren en geen losse tweede 9.
        tap(button("Golfpark De Bonte Bij, 9"))
        expect(app.buttons["Rood"])
        XCTAssertFalse(app.buttons["Blauw"].exists)
        scroll(to: button("Twee keer rond"))
        expect(button("Twee keer rond"))
        XCTAssertFalse(button("Tweede 9").exists)
        try shot("bontebij")
        // Halverwege loslaten: iOS beslist of het scherm blijft staan. Blijft het staan, dan met titel.
        swipeBack(until: 0.3)
        try shot("halfterug")
        if !app.buttons["Rood"].exists { tap(button("Golfpark De Bonte Bij, 9")) }
        expect(app.staticTexts["Nieuwe ronde"])
        swipeBack()

        // Een baan ingedrukt houden: meteen beginnen.
        let allow = XCUIApplication(bundleIdentifier: "com.apple.springboard").buttons["Allow While Using App"]
        expect(button("The Duke, 18"))
        button("The Duke, 18").press(forDuration: 1.2)
        expect(app.buttons["Start hole 10 t/m 18"])
        try shot("vasthouden")
        tap(app.buttons["Start hole 10 t/m 18"])
        if allow.waitForExistence(timeout: 5) { allow.tap() }
        expect(app.buttons["Hole 10"])
        choose("Beginscherm")

        // 18 holes, beginnend op hole 10.
        tap(button("The Duke, 18"))
        scroll(to: button("Start op hole 10"))
        tap(button("Start op hole 10"))
        expect(app.staticTexts["Slagen: 0"])
        XCTAssertFalse(app.buttons["Vorige hole"].isEnabled)
        for _ in 1...9 { tap(app.buttons["Volgende hole"]) }
        expect(app.buttons["Hole 1"])
        XCTAssertTrue(app.buttons["Volgende hole"].isEnabled)
        try shot("vanaf10")

        // Vegen over het paneel wisselt van hole. Begint de veeg op de plus, dan telt dat geen slag.
        drag(app.buttons["Slag erbij"], by: -250)
        expect(app.buttons["Hole 2"])
        expect(app.staticTexts["Slagen: 0"])
        drag(app.buttons["Vorige hole"], by: 250)
        expect(app.buttons["Hole 1"])
        expect(app.staticTexts["Slagen: 0"])

        // Een lopende ronde verwijderen: eerst annuleren, dan echt. Hij mag niet bij de eerdere rondes komen.
        tap(app.buttons["Slag erbij"])
        choose("Beginscherm")
        for answer in ["Annuleer", "Verwijder"] {
            expect(button("Verder op hole 1"))
            button("Verder op hole 1").swipeLeft()
            tap(app.buttons["Verwijder"].firstMatch)
            try shot("verwijderen")
            tap(app.alerts.buttons[answer])
        }
        XCTAssertTrue(button("Verder op hole 1").waitForNonExistence(timeout: 5))
        open(tab: "Rondes")
        expect(app.staticTexts["Nog geen rondes"])
        try shot("verwijderd")
        open(tab: "Banen")

        // Baan, tee, 18 holes.
        tap(button("Best Golf, 18"))
        expect(app.staticTexts["Advies bij deze handicap: tee geel"])
        tap(app.buttons["Wit"])
        try shot("wit")
        tap(app.buttons["Blauw"])
        try shot("keuze")
        expect(button("Baanhandicap"))

        // Een medespeler toevoegen: die loopt meteen mee.
        tap(app.buttons["Medespeler toevoegen"])
        XCTAssertFalse(app.buttons["Bewaar"].isEnabled)
        tap(app.textFields["Naam"])
        app.textFields["Naam"].typeText("Jan")
        try shot("medespeler")
        tap(app.buttons["Bewaar"])
        expect(app.buttons["Wijzig Jan"])
        XCTAssertTrue(button("Jan, Tee blauw").isSelected)
        try shot("medespelers")
        scroll(to: button("Hole 1 t/m 18"))
        tap(button("Hole 1 t/m 18"))

        // Slagen tellen en van hole wisselen.
        for _ in 1...3 { tap(app.buttons["Slag erbij"]) }
        tap(app.buttons["Slag eraf"])
        expect(app.staticTexts["Slagen: 2"])
        expect(app.staticTexts.matching(NSPredicate(format: "label MATCHES %@", "[0-9] extra, [0-9] punten")).firstMatch)

        // De lijst met holes: naar hole 3, sluiten met een tik ernaast, en terug naar hole 1.
        tap(app.buttons["Hole 1"])
        expect(app.buttons.matching(NSPredicate(format: "label MATCHES %@", "Hole 1, par [0-9], 2 slagen")).firstMatch)
        try shot("holes")
        tap(button("Hole 3, par"))
        tap(app.buttons["Hole 3"])
        expect(button("Hole 1, par"))
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.9, dy: 0.4)).tap()
        XCTAssertTrue(button("Hole 1, par").waitForNonExistence(timeout: 5))
        tap(app.buttons["Hole 3"])
        tap(button("Hole 1, par"))
        expect(app.staticTexts["Slagen: 2"])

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
        choose("Beginscherm")
        tap(button("Verder op hole 1"))
        expect(app.staticTexts["Slagen: 2"])
        XCTAssertFalse(app.buttons["Terug naar de hole"].exists)
        expect(aim)
        try shot("terug")

        // Slagen voor Jan. Op de volgende hole tellen plus en min weer voor jezelf.
        tap(app.buttons["Jan, – slagen"])
        expect(app.staticTexts["Slagen: 0"])
        for _ in 1...2 { tap(app.buttons["Slag erbij"]) }
        app.buttons["Slag erbij"].press(forDuration: 1.2)
        expect(button("Par ("))
        try shot("strafslag")
        tap(app.buttons["Slag met strafslag (+2)"])
        expect(app.buttons["Jan, 4 slagen"])
        expect(app.buttons["Ik, 2 slagen"])
        tap(app.buttons["Volgende hole"])
        tap(app.buttons["Slag erbij"])
        expect(button("Totaal 3"))
        expect(app.buttons["Jan, – slagen"])
        // Een strafslag telt als slag, en min haalt hem weer weg.
        tap(app.buttons["Strafslag erbij"])
        expect(button("Totaal 4"))
        XCTAssertEqual(app.buttons["Strafslag erbij"].value as? String, "1 geteld")
        tap(app.buttons["Slag eraf"])
        expect(button("Totaal 3"))
        XCTAssertEqual(app.buttons["Strafslag erbij"].value as? String, "0 geteld")

        // Notitie en wind.
        tap(app.buttons["Meer"])
        try shot("menu")
        tap(app.buttons["Notitie"])
        tap(app.alerts.textFields.firstMatch)
        app.alerts.textFields.firstMatch.typeText("Links houden")
        tap(app.alerts.buttons["Bewaar"])
        expect(button("Links houden"))
        let wind = app.staticTexts.matching(NSPredicate(format: "label BEGINSWITH %@", "Wind 7 m/s")).firstMatch
        expect(wind)
        try shot("notitie")

        // Club en meten op de kaart.
        XCTAssertFalse(button("7i, 140 meter").exists)
        tap(app.buttons["Clublijst uitklappen"])
        tap(button("7i, 140 meter"))
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.4, dy: 0.33)).tap()
        let measured = app.buttons.matching(NSPredicate(format: "label MATCHES %@", "[0-9]+ m")).firstMatch
        expect(measured)
        // Het advies geldt nu voor dit punt.
        let toTarget = app.staticTexts.matching(NSPredicate(format: "label BEGINSWITH %@ OR label BEGINSWITH %@", "Naar jouw punt", "Let op")).firstMatch
        expect(toTarget)
        try shot("meten")
        measured.tap()
        XCTAssertTrue(measured.waitForNonExistence(timeout: 5))
        // Nog een keer meten, en weghalen met een tik op het richtpunt.
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.4, dy: 0.33)).tap()
        expect(measured)
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.41, dy: 0.335)).tap()
        XCTAssertTrue(measured.waitForNonExistence(timeout: 5))

        // De vlag verslepen op de green: de meters gelden dan tot de vlag. Naast de green gaat hij terug naar het midden.
        tap(app.buttons["Green"])
        let flag = app.descendants(matching: .any)["Vlag"].firstMatch
        let toFlag = app.descendants(matching: .any).matching(NSPredicate(format: "label BEGINSWITH %@", "Vlag ")).firstMatch
        expect(flag)
        sleep(2)
        try shot("helling")
        XCTAssertFalse(toFlag.exists)
        for (step, distance) in [("vlag", 45.0), ("vlagterug", 400)] {
            let start = flag.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5))
            start.press(forDuration: 0.1, thenDragTo: start.withOffset(CGVector(dx: 0, dy: distance)))
            try shot(step)
            if step == "vlag" { expect(toFlag) } else { XCTAssertTrue(toFlag.waitForNonExistence(timeout: 5)) }
            // De kaart zelf is niet meegeschoven.
            XCTAssertFalse(app.buttons["Terug naar de hole"].exists)
            guard step == "vlag" else { continue }
            // Sluit iOS de app af, dan staat de vlag daarna nog op dezelfde plek.
            let before = toFlag.label
            app.terminate()
            app.launch()
            expect(toFlag)
            XCTAssertEqual(toFlag.label, before)
            tap(app.buttons["Clublijst uitklappen"])
            tap(app.buttons["Green"])
            expect(flag)
            sleep(2)
        }
        tap(app.buttons["Hele hole"])

        // Plek vastzetten met een dubbeltik, losmaken, en de GPS opnieuw starten.
        let toGreen = app.descendants(matching: .any).matching(NSPredicate(format: "label BEGINSWITH %@", "Midden green ")).firstMatch
        expect(toGreen)
        let byGPS = toGreen.label, place = app.coordinate(withNormalizedOffset: CGVector(dx: 0.45, dy: 0.33))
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
        choose("GPS opnieuw")
        XCTAssertTrue(app.staticTexts["Plek vastgezet"].waitForNonExistence(timeout: 5))
        expect(toGreen)
        XCTAssertEqual(toGreen.label, byGPS)

        // Slagen meten: de eerste slag vanaf de gps, de tweede vanaf een vastgezette plek verderop.
        choose("Instellingen")
        let measures = app.switches["Slagen meten"]
        scroll(to: measures)
        tap(measures.switches.firstMatch)
        try shot("meetknop")
        tap(app.buttons["Sluit"])
        XCTAssertFalse(button("Club van deze slag").exists)
        tap(app.buttons["Slag erbij"])
        expect(app.staticTexts["Slag 2"])
        expect(app.buttons["Club van deze slag: 7i"])
        place.doubleTap()
        expect(app.staticTexts["Plek vastgezet"])
        tap(app.buttons["Slag erbij"])
        let shotText = app.staticTexts.matching(NSPredicate(format: "label MATCHES %@", "Vorige slag [0-9]+ m met 7i")).firstMatch
        expect(shotText)
        try shot("slagmeten")
        tap(app.buttons["Clubs"])
        let measuredClub = button("1 slag gemeten, afstand vanaf 5")
        for _ in 0..<5 where !measuredClub.isHittable { app.swipeUp() }
        try shot("tasmeten")
        tap(measuredClub)
        let forget = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "Verwijder ")).firstMatch
        expect(forget)
        try shot("slagenlijst")
        tap(forget)
        XCTAssertTrue(forget.waitForNonExistence(timeout: 5))
        app.navigationBars["IJzer 7"].buttons.firstMatch.tap()
        XCTAssertTrue(measuredClub.waitForNonExistence(timeout: 5))
        tap(app.buttons["Sluit"])
        XCTAssertTrue(shotText.waitForNonExistence(timeout: 5))
        for _ in 1...2 { tap(app.buttons["Slag eraf"]) }
        expect(button("Totaal 3"))
        tap(app.buttons["Losmaken"])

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
        choose("Instellingen")
        tap(app.switches["Clubs en advies"].switches.firstMatch)
        tap(app.switches["Afstand tot bunkers en water"].switches.firstMatch)
        tap(app.switches["Gele afstandslijnen"].switches.firstMatch)
        tap(app.switches["Bunkers op de kaart"].switches.firstMatch)
        try shot("schakelaars")
        app.swipeUp()
        XCTAssertFalse(app.buttons["Putt erbij"].exists)
        tap(app.switches["Chips en putts"].switches.firstMatch)
        try shot("schuiven")
        tap(app.buttons["Sluit"])
        tap(app.buttons["Putt erbij"])
        expect(button("Totaal 4"))
        try shot("putts")
        tap(app.buttons["Slag eraf"])
        expect(button("Totaal 3"))
        XCTAssertTrue(app.buttons["Clublijst inklappen"].waitForNonExistence(timeout: 5))
        XCTAssertFalse(wind.exists)
        expect(app.descendants(matching: .any).matching(NSPredicate(format: "label MATCHES %@", "(Bunker|Water), .* meter")).firstMatch)

        try shot("zonder")

        // Eenvoudig scherm: groot getal, kaart open en dicht, en weer dicht bij een andere hole.
        let meters = toGreen.label.prefix { $0 != "," }
        choose("Instellingen")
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
        tap(app.buttons["Kaart van jou"])
        expect(app.staticTexts.matching(NSPredicate(format: "label BEGINSWITH %@", "Baanhandicap ")).firstMatch)
        // Chips en putts staan aan: ook zonder putt een kolom, en de totalen in één regel.
        let totals = app.descendants(matching: .any).matching(NSPredicate(format: "label BEGINSWITH %@", "Totaal: Par")).firstMatch
        scroll(to: totals)
        expect(totals)
        XCTAssertTrue(totals.label.contains("Chip 0, Putt 0"), totals.label)
        try shot("mijnkaart")
        app.navigationBars["Mijn kaart"].buttons.firstMatch.tap()
        tap(app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", "1, 5, 2")).firstMatch)
        expect(app.staticTexts["Slagen: 2"])
        tap(button("Totaal 3"))
        // Onder de 18 holes: de strafslag van Jan op hole 1.
        let penalties = app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS %@", "Strafslagen")).firstMatch
        scroll(to: penalties)
        expect(penalties)
        try shot("scorekaart")
        tap(app.buttons["Sluit"])
        tap(button("Totaal 3"))
        tap(app.buttons["Ronde afsluiten"].firstMatch)
        try shot("afsluiten")
        tap(app.alerts.buttons["Afsluiten"])

        // Terug op het beginscherm, met de ronde in de lijst.
        open(tab: "Rondes")
        XCTAssertFalse(button("Verder op hole").exists)
        expect(button("holes, tee blauw, 12 punten"))
        try shot("bewaard")

        // Delen, vanaf een eerdere ronde.
        tap(button("holes, tee blauw, 12 punten"))
        tap(app.buttons["Delen"])
        sleep(3)
        try shot("delen")
        XCTAssertTrue(app.otherElements["ActivityListView"].exists || app.navigationBars["UIActivityContentView"].exists)
    }

    /// Kaart wegschuiven en dan met de gouden knop naar het beginscherm, vijf keer: een gemiste tik in het menu valt zo op.
    @MainActor
    func testReturningHomeAfterMovingTheMap() {
        continueAfterFailure = false
        let app = XCUIApplication()
        // De andere test kan het eenvoudige scherm hebben aangezet.
        app.launchArguments = ["-demoHole", "6", "-showsSimple", "NO"]
        app.launch()
        let allow = XCUIApplication(bundleIdentifier: "com.apple.springboard").buttons["Allow While Using App"]
        if allow.waitForExistence(timeout: 5) { allow.tap() }
        let resume = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "Verder op hole 6")).firstMatch
        for round in 1...5 {
            XCTAssertTrue(app.buttons["Meer"].waitForExistence(timeout: 10), "ronde \(round)")
            app.maps.firstMatch.swipeDown()
            app.maps.firstMatch.swipeDown()
            app.buttons["Meer"].tap()
            XCTAssertTrue(app.buttons["Beginscherm"].waitForExistence(timeout: 10), "ronde \(round)")
            app.buttons["Beginscherm"].tap()
            XCTAssertTrue(resume.waitForExistence(timeout: 10), "ronde \(round)")
            resume.tap()
        }
    }
}
