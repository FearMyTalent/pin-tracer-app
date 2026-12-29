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
}
