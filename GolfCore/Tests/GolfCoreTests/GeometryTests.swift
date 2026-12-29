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

    @Test func adviceAvoidsWaterAndBunkers() {
        func hole(_ hazards: Hazard...) -> Hole {
            Hole(number: 1, par: 3, strokeIndex: 1, lengths: [:], line: [], green: square(0, 150, half: 10), tees: [:], hazards: hazards)
        }
        func result(_ hole: Hole, _ clubs: Club..., from y: Double = 0) -> [String?]? {
            advice(from: at(0, y), hole: hole, clubs: clubs).map { [$0.club.name, $0.avoided?.name, $0.hazard?.rawValue] }
        }
        let driver = Club(name: "D", meters: 200), hybrid = Club(name: "5h", meters: 168)
        let seven = Club(name: "7i", meters: 135), eight = Club(name: "8i", meters: 110)
        let water = Hazard(kind: .water, outline: square(0, 128, half: 5)), bunker = Hazard(kind: .bunker, outline: square(0, 128, half: 5))

        #expect(result(hole(), driver, hybrid, seven, eight) == ["7i", nil, nil])
        #expect(result(hole(water), driver, hybrid, seven, eight) == ["5h", "7i", "water"])
        #expect(result(hole(bunker), driver, seven, eight) == ["8i", "7i", "bunker"])
        #expect(result(hole(bunker, water), seven, eight) == ["8i", "7i", "water"])
        // Alleen de driver blijft droog, maar die gaat ver over de green heen: dan alleen waarschuwen.
        #expect(result(hole(water), driver, seven) == ["7i", "7i", "water"])
        // Landt op de green, vlak achter de bunker.
        #expect(result(hole(bunker), Club(name: "6i", meters: 142)) == ["6i", nil, nil])
        // Te dichtbij voor een volle slag.
        #expect(result(hole(Hazard(kind: .bunker, outline: square(0, 170, half: 5))), eight, from: 60) == ["8i", nil, nil])
        #expect(result(hole(water), seven, from: 150) == nil)
        #expect(result(hole(water)) == nil)
        // De vlag achter op de green vraagt een langere club dan het midden.
        #expect(advice(from: player, hole: hole(), clubs: [hybrid, seven], flag: at(0, 158))?.club == hybrid)
        #expect(advice(from: player, hole: hole(), clubs: [hybrid, seven], wind: nil, flag: at(0, 142))?.club == seven)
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
