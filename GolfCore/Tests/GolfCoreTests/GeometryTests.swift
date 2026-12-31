import Foundation
import Testing
@testable import GolfCore

private let player = Coordinate(lat: 51.49, lon: 5.41)

/// Punt op `x` meter oost en `y` meter noord van de speler. Meters per graad volgens WGS84 op 51,49° NB.
private func at(_ x: Double, _ y: Double) -> Coordinate {
    Coordinate(lat: player.lat + y / 111_257.6, lon: player.lon + x / 69_454)
}

private func square(_ x: Double, _ y: Double, half: Double) -> [Coordinate] {
    [at(x - half, y - half), at(x + half, y - half), at(x + half, y + half), at(x - half, y + half)]
}

@Suite struct GeometryTests {
    let green = square(0, 100, half: 10)

    @Test func realMeters() {
        #expect(abs(distance(player, at(0, 1000)) - 1000) < 0.5)
        #expect(abs(distance(player, at(1000, 0)) - 1000) < 0.5)
    }

    @Test func compass() {
        #expect(abs(bearing(from: player, to: at(100, 0)) - 90) < 0.1)
        #expect(abs(bearing(from: player, to: at(0, -100)) - 180) < 0.1)
        #expect(abs(bearing(from: player, to: at(-100, 0)) - 270) < 0.1)
    }

    @Test(arguments: [(0.0, 0.0), (100, 100), (-100, 100), (0, 200)])
    func greenFromEverySide(x: Double, y: Double) {
        #expect(greenDistances(from: at(x, y), green: green) == GreenDistances(front: 90, middle: 100, back: 110))
    }

    @Test func onTheGreen() {
        #expect(greenDistances(from: at(0, 95), green: green) == GreenDistances(front: nil, middle: 5, back: nil))
    }

    /// Van opzij kruist de lijn beide armen van de U: vier kruispunten.
    @Test func uShapedGreen() {
        let u = [at(-20, 80), at(20, 80), at(20, 120), at(10, 120), at(10, 85), at(-10, 85), at(-10, 120), at(-20, 120)]
        let d = greenDistances(from: at(-100, 97), green: u)
        #expect(d == GreenDistances(front: 80, middle: 100, back: 120))
    }

    @Test func threeNearestHazardsAhead() {
        func hazard(_ kind: HazardKind, _ y: Double) -> Hazard { Hazard(kind: kind, outline: square(0, y, half: 5)) }
        let hole = Hole(
            number: 1, par: 4, strokeIndex: 1, lengths: [:], line: [], green: square(0, 300, half: 10), tees: [:],
            hazards: [hazard(.bunker, 250), hazard(.water, 100), hazard(.bunker, -50), hazard(.bunker, 200), hazard(.bunker, 150)])
        #expect(hazardsAhead(from: player, hole: hole) == [
            HazardDistance(kind: .water, near: 95, far: 105),
            HazardDistance(kind: .bunker, near: 145, far: 155),
            HazardDistance(kind: .bunker, near: 195, far: 205),
        ])
        #expect(hazardsAhead(from: at(0, 98), hole: hole).first?.near == 0)
    }

    @Test func asksForTheNextHoleOnlyAtItsTee() {
        let hole = Hole(number: 1, par: 3, strokeIndex: 1, lengths: [:], line: [], green: square(0, 150, half: 10), tees: [:], hazards: [])
        #expect(isAtGreen(at(0, 150), of: hole) && isAtGreen(at(0, 132), of: hole) && !isAtGreen(at(0, 125), of: hole))
        let tee = at(40, 150)
        #expect(isAtNextTee(at(38, 160), tee, from: hole))
        #expect(!isAtNextTee(at(70, 150), tee, from: hole))
        // Nog op de green, terwijl de volgende tee er vlak naast ligt.
        #expect(!isAtNextTee(at(8, 150), at(25, 150), from: hole))
    }

    @Test func adviceLooksFurtherThanTheMeters() {
        func hole(at y: Double = 150, half: Double = 10, _ hazards: Hazard...) -> Hole {
            Hole(number: 1, par: 3, strokeIndex: 1, lengths: [:], line: [], green: square(0, y, half: half), tees: [:], hazards: hazards)
        }
        func hazard(_ kind: HazardKind, _ y: Double, half: Double = 5) -> Hazard { Hazard(kind: kind, outline: square(0, y, half: half)) }
        let driver = Club(name: "D", meters: 200), hybrid = Club(name: "5h", meters: 168), six = Club(name: "6i", meters: 150)
        let seven = Club(name: "7i", meters: 135), eight = Club(name: "8i", meters: 110), sand = Club(name: "SW", meters: 60)
        let bag = [driver, Club(name: "3w", meters: 180), hybrid, six, seven, eight, Club(name: "PW", meters: 95), Club(name: "GW", meters: 80), sand]
        func check(
            _ hole: Hole, _ clubs: [Club], from y: Double = 0, to target: Double? = nil, isOnTee: Bool = false,
            _ byMeters: String, _ club: String, _ reason: Advice.Reason? = nil, risk: Advice.Trouble? = nil, line: Int = #line
        ) {
            let result = advice(from: at(0, y), hole: hole, clubs: clubs, target: target.map { at(0, $0) }, isOnTee: isOnTee)
            #expect(result?.byMeters.name == byMeters && result?.club.name == club && result?.reason == reason && result?.risk == risk, "regel \(line): \(String(describing: result))")
        }
        let old = [driver, hybrid, seven, eight]
        check(hole(), old, "7i", "7i")
        // Water of een bunker voor de green: de langere club.
        check(hole(hazard(.water, 128)), old, "7i", "5h", .hazard(.water, .front))
        // Alleen de driver blijft droog, maar die gaat ver over de green heen: dan alleen waarschuwen.
        check(hole(hazard(.water, 128)), [driver, seven], "7i", "7i", risk: .water)
        // Water achter de green: de kortere.
        let long = Club(name: "6i", meters: 158), short = Club(name: "7i", meters: 145)
        check(hole(), [long, short], "7i", "6i", .reachesGreen)
        check(hole(hazard(.water, 172)), [long, short], "7i", "7i")
        // Naar je eigen punt: liever te kort dan erlangs.
        check(hole(), bag, to: 100, "6i", "PW", .target(100))
        check(hole(), bag, to: 125, "6i", "8i", .target(125))
        check(hole(), bag, to: 150, "6i", "6i", .target(150))
        check(hole(hazard(.water, 100)), bag, to: 112, "6i", "SW", .target(112))
        // Een punt vlakbij telt niet.
        check(hole(), bag, to: 15, "6i", "6i")
        // Driver alleen vanaf de tee.
        check(hole(at: 210), bag, isOnTee: true, "D", "D")
        check(hole(at: 210), bag, "D", "3w", .teeOnly)
        check(hole(at: 300, hazard(.water, 190, half: 8)), bag, isOnTee: true, "D", "6i", .hazard(.water, .ahead(200)))
        // In een bunker.
        check(hole(at: 20, half: 5, hazard(.bunker, 0)), bag, "SW", "SW")
        check(hole(at: 40, half: 5, hazard(.bunker, 0)), bag, "SW", "GW", .inBunker)
        check(hole(at: 165, half: 5, hazard(.bunker, 0)), bag, "5h", "6i", .inBunker)
        // Te dichtbij voor een volle slag.
        check(hole(at: 30, hazard(.bunker, 60)), bag, "SW", "SW")
        #expect(advice(from: at(0, 150), hole: hole(), clubs: bag) == nil && advice(from: player, hole: hole(), clubs: []) == nil)
        // De vlag achter op de green vraagt een langere club dan het midden.
        #expect(advice(from: player, hole: hole(), clubs: [hybrid, seven], flag: at(0, 158))?.club == hybrid)
        #expect(advice(from: player, hole: hole(), clubs: [hybrid, seven], flag: at(0, 142))?.club == seven)
    }

    @Test func caddieKeepsTheDriverInTheBag() {
        let driver = Club(name: "D", meters: 200), wood = Club(name: "3w", meters: 180), iron = Club(name: "7i", meters: 135)
        func block(_ west: Double, _ east: Double) -> [Coordinate] { [at(west, 100), at(east, 100), at(east, 260), at(west, 260)] }
        func check(
            _ club: Club, _ reason: Advice.Reason?, isCaddie: Bool = true, water: [Coordinate] = [], fairway: [Coordinate] = [], boundary: [Coordinate] = [],
            line: Int = #line
        ) {
            let hole = Hole(
                number: 1, par: 4, strokeIndex: 1, lengths: [:], line: [], green: square(0, 330, half: 10), tees: [:],
                hazards: water.isEmpty ? [] : [Hazard(kind: .water, outline: water)], fairways: fairway.isEmpty ? [] : [fairway], boundary: boundary)
            let result = advice(from: player, hole: hole, clubs: [driver, wood, iron], isOnTee: true, isCaddie: isCaddie)
            #expect(result?.club == club && result?.reason == reason, "regel \(line): \(String(describing: result))")
        }
        check(driver, nil)
        // Water of out of bounds langs de baan: de driver waaiert verder uit.
        check(wood, .hazard(.water, .along), water: block(13, 60))
        check(driver, nil, water: block(35, 60))
        check(wood, .hazard(.outOfBounds, .along), boundary: [at(-200, -50), at(13, -50), at(13, 400), at(-200, 400)])
        // Een smalle en een gewone fairway.
        check(wood, .narrowFairway, fairway: block(-8, 8))
        check(driver, nil, fairway: block(-15, 15))
        // Zonder caddie telt alleen de afstand.
        check(driver, nil, isCaddie: false, water: block(13, 60))
    }

    @Test func driverOnlyFromTheTee() {
        #expect(isOnTee(at(0, 40), player, strokes: 0) && !isOnTee(at(0, 60), player, strokes: 0))
        // Een getopte bal, en opnieuw vanaf de tee.
        #expect(!isOnTee(at(0, 40), player, strokes: 1) && isOnTee(at(0, 5), player, strokes: 2))
    }

    @Test func playsTowardsTheBendFirst() {
        let hole = Hole(
            number: 1, par: 4, strokeIndex: 1, lengths: [:], line: [at(0, 5), at(0, 200), at(150, 200)],
            green: square(150, 200, half: 10), tees: [:], hazards: [])
        #expect(playDirection(from: player, hole: hole) < 0.1)
        // Bijna bij de knik, of erlangs: naar de green.
        #expect(abs(playDirection(from: at(0, 190), hole: hole) - 86) < 1)
        #expect(abs(playDirection(from: at(50, 200), hole: hole) - 90) < 0.1)
        // Naast de baan, 42 m van de knik: niet dwars terug naar de knik.
        #expect(abs(playDirection(from: at(30, 170), hole: hole) - 76) < 1)
    }

    @Test func marksEveryFiftyMetersUpToTheGreen() {
        func hole(_ line: [Coordinate], greenAt y: Double, _ x: Double = 0) -> Hole {
            Hole(number: 1, par: 4, strokeIndex: 1, lengths: [:], line: line, green: square(x, y, half: 10), tees: [:], hazards: [])
        }
        let straight = distanceMarks(from: player, hole: hole([at(0, -100), at(0, 170)], greenAt: 170))
        #expect(straight.map(\.meters) == [50, 100, 150])
        for mark in straight {
            #expect(mark.arc.allSatisfy { abs(distance(player, $0) - Double(mark.meters)) < 0.5 })
            #expect(distance(mark.arc[4], at(0, Double(mark.meters))) < 0.5)
        }
        // Voorkant op 159 m: de lijn van 150 zou tegen de green liggen.
        #expect(distanceMarks(from: player, hole: hole([], greenAt: 169)).map(\.meters) == [50, 100])
        #expect(distanceMarks(from: player, hole: hole([], greenAt: 40)).isEmpty)

        // Een club die verder gaat dan de green.
        let long = distanceMark(200, from: player, hole: hole([], greenAt: 100))
        #expect(distance(long.arc[4], at(0, 200)) < 0.5)

        // Knik na 120 m naar rechts: de boog van 100 ligt nog recht vooruit, die van 150 om de hoek.
        let bent = distanceMarks(from: player, hole: hole([at(0, 0), at(0, 120), at(200, 120)], greenAt: 120, 200))
        #expect(distance(bent[1].arc[4], at(0, 100)) < 0.5)
        #expect(distance(bent[2].arc[4], at(90, 120)) < 0.5)
    }
}
