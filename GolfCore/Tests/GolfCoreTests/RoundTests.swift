import Foundation
import Testing
import GolfCore

@Suite struct RoundTests {
    let noon = Date(timeIntervalSince1970: 1_798_455_600) // 28 december 2026, 12:00 in Nederland

    @Test func loopsStartAndEnd() {
        var a = Round(course: "best-golf", loop: .a, tee: .yellow, on: noon), b = Round(course: "best-golf", loop: .b, tee: .blue, on: noon)
        #expect(a.hole == 1 && !a.canGoBack && a.canGoForward)
        #expect(b.hole == 10 && !b.canGoBack && b.canGoForward)
        b.back()
        #expect(b.hole == 10)
        for _ in 1...20 { a.forward(); b.forward() }
        #expect(a.hole == 9 && a.canGoBack && !a.canGoForward)
        #expect(b.hole == 18 && b.canGoBack && !b.canGoForward)
        a.continueWithOtherLoop()
        b.continueWithOtherLoop()
        #expect(a.hole == 10 && a.loop == .b)
        #expect(b.hole == 1 && b.loop == .a)
    }

    @Test func fullRoundRunsFromOneToEighteen() {
        var round = Round(course: "best-golf", loop: .a, isFull: true, tee: .yellow, on: noon)
        for _ in 1...9 { round.forward() }
        #expect(round.hole == 10 && round.canGoBack)
        for _ in 1...20 { round.forward() }
        #expect(round.hole == 18 && !round.canGoForward)
        for _ in 1...20 { round.back() }
        #expect(round.hole == 1 && !round.canGoBack)
    }

    @Test func fullRoundCanStartOnTheBackNine() throws {
        var round = Round(course: "best-golf", loop: .b, isFull: true, tee: .yellow, on: noon)
        #expect(round.hole == 10 && !round.canGoBack)
        var played = [round.hole]
        while round.canGoForward { round.forward(); played.append(round.hole) }
        #expect(played == Array(10...18) + Array(1...9))
        // Ook na opslaan loopt de volgorde door over hole 18 en 1 heen.
        round = try JSONDecoder().decode(Round.self, from: JSONEncoder().encode(round))
        for _ in 1...9 { round.back() }
        #expect(round.hole == 18)
        for _ in 1...20 { round.back() }
        #expect(round.hole == 10)
    }

    /// Een 18-holesronde van voor de keuze van de eerste helft begon altijd op hole 1.
    @Test func readsFullRoundsSavedBeforeTheChoice() throws {
        let old = #"{"hole":18,"startedOn":820148400,"tee":"yellow","strokes":{},"full":true,"courseID":"the-duke"}"#
        let round = try JSONDecoder().decode(Round.self, from: Data(old.utf8))
        #expect(round.holes == Array(1...18) && !round.canGoForward)
    }

    /// Rondes van de eerste versie op de iPhone moeten leesbaar blijven.
    @Test func readsRoundsSavedBeforeFullRounds() throws {
        let old = #"{"hole":10,"startedOn":820148400,"tee":"yellow","strokes":{"10":6}}"#
        let round = try JSONDecoder().decode(Round.self, from: Data(old.utf8))
        #expect(round.player == nil)
        #expect(!round.isFull && round.strokes == [10: 6] && round.holes == Array(10...18) && round.course == "best-golf")
    }

    @Test func selectingAHoleChangesTheLoop() {
        var round = Round(course: "best-golf", loop: .a, tee: .yellow, on: noon)
        round.select(hole: 12)
        #expect(round.hole == 12 && round.loop == .b)
        round.select(hole: 19)
        #expect(round.hole == 12)
    }

    @Test func onlyCurrentOnTheSameDutchDay() {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: "Europe/Amsterdam")!
        let round = Round(course: "best-golf", loop: .a, tee: .yellow, on: noon)
        #expect(round.isCurrent(on: noon.addingTimeInterval(11.9 * 3600), calendar: calendar))
        #expect(!round.isCurrent(on: noon.addingTimeInterval(12.1 * 3600), calendar: calendar))
    }

    @Test func survivesSaving() throws {
        var round = Round(course: "the-duke", loop: .b, tee: .blue, on: noon)
        round.forward()
        round.addStroke()
        #expect(try JSONDecoder().decode(Round.self, from: JSONEncoder().encode(round)) == round)
        #expect(round.course == "the-duke")
    }

    @Test func strokesAndScore() throws {
        let course = try Course(geoJSON: Data(contentsOf: bestGolfFile))
        var round = Round(course: "best-golf", loop: .a, tee: .yellow, on: noon)
        round.removeStroke()
        #expect(round.score(on: course) == Score(strokes: 0, par: 0))
        for _ in 1...7 { round.addStroke() }
        round.removeStroke()
        round.select(hole: 3) // hole 2 overgeslagen: telt niet mee
        for _ in 1...2 { round.addStroke() }
        #expect(round.strokes == [1: 6, 3: 2])
        #expect(round.score(on: course) == Score(strokes: 8, par: 8)) // par 5 en par 3
        round.removeStroke()
        round.removeStroke()
        #expect(round.strokes == [1: 6])
        #expect(round.score(on: course) == Score(strokes: 6, par: 5))
    }

    @Test func partnersCountForThemselves() throws {
        let course = try Course(geoJSON: Data(contentsOf: bestGolfFile))
        var jan = Player(), eva = Player()
        jan.handicap = 18.4
        eva.gender = .women
        var round = Round(
            course: "best-golf", loop: .a, tee: .yellow, player: nil,
            partners: [Partner(name: "Jan", tee: .blue, player: jan), Partner(name: "Eva", tee: .red, player: eva)], on: noon)
        for _ in 1...5 { round.addStroke(for: 1) }
        #expect(round.strokes.isEmpty && round.playedHoles == [1])
        round.removeStroke(for: 2)
        round.addStroke(for: 2)
        round.removeStroke(for: 2)
        round.setStrokes(4)
        round.setStrokes(6, for: 2)
        #expect(round.strokes == [1: 4] && round.round(of: 1).strokes == [1: 5] && round.round(of: 2).strokes == [1: 6])
        round.setStrokes(0)
        round.setStrokes(0, for: 2)
        round.forward()
        for _ in 1...3 { round.addStroke() }
        round = try JSONDecoder().decode(Round.self, from: JSONEncoder().encode(round))

        #expect(round.playedHoles == [1, 2] && round.partners.map(\.name) == ["Jan", "Eva"])
        #expect(round.round(of: 0).strokes == [2: 3] && round.round(of: 0).points(on: course) == nil)
        #expect(round.round(of: 1).strokes == [1: 5] && round.round(of: 1).tee == .blue)
        // Zelfde punten als wanneer Jan zelf met de app speelt.
        var own = Round(course: "best-golf", loop: .a, tee: .blue, player: jan, on: noon)
        for _ in 1...5 { own.addStroke() }
        #expect(own.points(on: course) != nil && round.round(of: 1).points(on: course) == own.points(on: course))
        #expect(round.round(of: 2).strokes.isEmpty && round.round(of: 2).points(on: course) == nil)
        #expect(round.round(of: 1).partners.isEmpty)
    }

    @Test func penaltiesChipsAndPutts() throws {
        var round = Round(course: "best-golf", loop: .a, tee: .yellow, partners: [Partner(name: "Jan")], on: noon)
        round.addStroke()
        round.addStroke(.penalty)
        round.addStroke()
        for kind in [StrokeKind.chip, .putt, .putt] { round.addStroke(kind) }
        #expect(round.strokes == [1: 6] && round.count(.penalty) == 1 && round.count(.chip) == 1 && round.count(.putt) == 2)
        // Min haalt de laatste weg: eerst de putts, dan de chip, en daarna een gewone slag.
        for _ in 1...3 { round.removeStroke() }
        #expect(round.strokes == [1: 3] && round.count(.putt) == 0 && round.count(.chip) == 0 && round.count(.penalty) == 1)
        round.removeStroke()
        #expect(round.strokes == [1: 2] && round.count(.penalty) == 1)
        round.setStrokes(1)
        #expect(round.count(.penalty) == 0)
        round.addStroke()
        #expect(round.strokes == [1: 2] && round.count(.penalty) == 0)

        round.forward()
        round.addStroke(.putt)
        round.addStroke(.penalty, for: 1)
        round = try JSONDecoder().decode(Round.self, from: JSONEncoder().encode(round))
        #expect(round.count(.putt) == 1 && round.count(.putt, onHole: 1) == 0 && round.count(.putt, onHole: 2) == 1)
        #expect(round.round(of: 1).strokes == [2: 1] && round.round(of: 1).count(.penalty) == 1 && round.count(.penalty) == 0)
        for _ in 1...2 { round.removeStroke(for: 1) }
        #expect(round.round(of: 1).strokes.isEmpty && round.round(of: 1).count(.penalty) == 0)
    }

    /// Zoveel meter naar het noorden vanaf een punt op de baan.
    private func north(_ meters: Double) -> Coordinate { Coordinate(lat: 51.49 + meters / 111_195, lon: 5.41) }

    @Test func shotsRunFromStrokeToStroke() throws {
        var round = Round(course: "best-golf", loop: .a, tee: .yellow, partners: [Partner(name: "Jan")], on: noon)
        func play(_ kind: StrokeKind = .plain, at meters: Double?, _ club: String?) {
            round.addStroke(kind)
            if let meters { round.mark(Mark(place: north(meters), club: club)) }
        }
        play(at: 0, "D")
        #expect(round.lastMark?.club == "D" && round.lastShot == nil && round.shots.isEmpty)
        play(at: 187, "6i")
        #expect(round.lastShot?.club == "D" && round.lastShot?.meters == 187)
        // Andere club gekozen: de meters van de vorige slag blijven.
        round.chooseClub("7i")
        // Een slag van een medespeler verandert niets.
        round.addStroke(for: 1)
        #expect(round.lastShot?.meters == 187 && round.round(of: 1).shots.isEmpty)
        // Een putt eindigt de slag naar de green, maar begint er geen.
        play(.putt, at: 300, nil)
        play(.putt, at: 330, nil)
        #expect(round.shots.map(\.club) == ["D", "7i"] && round.shots.map(\.meters) == [187, 113] && round.lastShot == nil)
        // Min haalt ook de plek weg.
        for _ in 1...3 { round.removeStroke() }
        #expect(round.shots.isEmpty && round.lastMark?.club == "D")

        // Na een strafslag, een slag zonder gps of een andere hole begint het opnieuw.
        round.addStroke(.penalty)
        #expect(round.lastMark == nil)
        play(at: 150, "7i")
        play(at: nil, nil)
        play(at: 250, "9i")
        #expect(round.shots.isEmpty && round.lastMark?.club == "9i")
        round.forward()
        play(at: 400, "D")
        // Twee keer tikken op dezelfde plek is geen slag.
        play(at: 405, "D")
        play(at: 600, nil)
        #expect(round.shots.map(\.meters) == [195])

        round = try JSONDecoder().decode(Round.self, from: JSONEncoder().encode(round))
        let shot = try #require(round.shots.first)
        #expect(shot.hole == 2 && shot.index == 1 && shot.startedOn == noon)
        round.forget(shot)
        #expect(round.shots.isEmpty && round.strokes == [1: 5, 2: 3])
        // Vergeten mag niet doorwerken in een andere ronde.
        var other = Round(course: "best-golf", loop: .a, tee: .yellow, on: noon.addingTimeInterval(60))
        other.addStroke()
        other.mark(Mark(place: north(0), club: "D"))
        other.forget(shot)
        #expect(other.lastMark?.club == "D")
    }

    @Test func nextHoleFollowsThePlayingOrder() {
        var round = Round(course: "best-golf", loop: .b, isFull: true, tee: .yellow, on: noon)
        #expect(round.nextHole == 11)
        round.select(hole: 18)
        #expect(round.nextHole == 1)
        round.select(hole: 9)
        #expect(round.nextHole == nil)
    }
}
