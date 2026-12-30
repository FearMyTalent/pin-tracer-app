import Foundation
import Testing
import GolfCore

/// Overgenomen uit de handicaptabellen van de clubs, vooral rond de grenzen van een regel.
private let table: [(String, Gender, Double, Tee, Loop?, Int)] = [
    ("best-golf", .men, 18.4, .yellow, nil, 23), ("best-golf", .men, 18.3, .yellow, nil, 22),
    ("best-golf", .men, 18.4, .yellow, .a, 11), ("best-golf", .men, 53.9, .white, .b, 36),
    ("the-duke", .women, 24, .blue, .b, 16), ("haverleij", .women, 0.5, .blue, nil, 3), ("haverleij", .women, 0.4, .blue, nil, 2),
    ("loonsche-duynen", .men, 54, .white, nil, 65), ("loonsche-duynen", .men, 36, .red, .b, 16),
    ("bonte-bij", .men, 2.2, .yellow, .a, 0), ("bonte-bij", .men, 2.1, .yellow, .a, -1), ("bonte-bij", .women, 54, .yellow, nil, 39),
]

@Suite struct StablefordTests {
    private func course(_ id: String) throws -> Course {
        try Course(geoJSON: Data(contentsOf: courseFolder.appending(path: "\(id).geojson")))
    }

    private func player(_ gender: Gender, _ handicap: Double?) -> Player {
        var player = Player()
        player.gender = gender
        player.handicap = handicap
        return player
    }

    @Test(arguments: table)
    func courseHandicap(id: String, gender: Gender, handicap: Double, tee: Tee, loop: Loop?, expected: Int) throws {
        #expect(try course(id).courseHandicap(player(gender, handicap), tee: tee, loop: loop) == expected)
    }

    @Test func noCourseHandicapWithoutTable() throws {
        #expect(try course("bonte-bij").courseHandicap(player(.men, 20), tee: .red, loop: nil) == nil)
        #expect(try course("best-golf").courseHandicap(player(.women, 20), tee: .white, loop: nil) == nil)
        #expect(try course("best-golf").courseHandicap(player(.men, nil), tee: .yellow, loop: nil) == nil)
    }

    /// De grenzen uit de tabel van de NGF.
    @Test(arguments: [
        (Gender.men, 10, Tee.white), (.men, 10.1, .yellow), (.men, 28, .yellow), (.men, 28.1, .blue), (.men, 36, .blue), (.men, 36.1, .red), (.men, 54, .red),
        (.women, 5, .yellow), (.women, 5.1, .blue), (.women, 15, .blue), (.women, 15.1, .red), (.women, 45, .red), (.women, 45.1, .orange),
    ] as [(Gender, Double, Tee)])
    func advisedTee(gender: Gender, handicap: Double, expected: Tee) {
        #expect(player(gender, handicap).advisedTee(from: Tee.allCases) == expected)
    }

    /// De Bonte Bij heeft alleen geel en rood.
    @Test func advisedTeeExistsOnTheCourse() throws {
        let tees = try course("bonte-bij").tees
        #expect(player(.men, 5).advisedTee(from: tees) == .yellow)
        #expect(player(.men, 30).advisedTee(from: tees) == .red)
        #expect(player(.women, 50).advisedTee(from: tees) == .red)
        #expect(player(.men, nil).advisedTee(from: tees) == nil)
    }

    /// Alle extra slagen samen zijn de baanhandicap, en de moeilijkste holes krijgen er het eerst een.
    @Test(arguments: ["best-golf", "the-duke", "haverleij", "loonsche-duynen", "bonte-bij"])
    func extraStrokesAddUp(id: String) throws {
        let course = try self.course(id)
        for tee in course.tees {
            for handicap in [0, 4.5, 18.4, 36, 54] {
                for (loop, isFull) in [(Loop.a, false), (.b, false), (.a, true)] {
                    let round = Round(course: id, loop: loop, isFull: isFull, tee: tee, player: player(.men, handicap), on: .now)
                    let holes = course.holes.filter { round.holes.contains($0.number) }.sorted { $0.strokeIndex < $1.strokeIndex }
                    let extra = holes.compactMap { round.extraStrokes(on: $0, of: course) }
                    guard let total = round.courseHandicap(hole: round.hole, on: course) else {
                        #expect(extra.isEmpty)
                        continue
                    }
                    #expect(extra.count == holes.count && extra.reduce(0, +) == total)
                    #expect(extra == extra.sorted(by: >) && extra[0] - extra[holes.count - 1] <= 1)
                }
            }
        }
    }

    @Test func points() throws {
        let course = try self.course("best-golf")
        // Baanhandicap 23: de vijf moeilijkste holes krijgen twee slagen, de rest een.
        var round = Round(course: "best-golf", loop: .a, isFull: true, tee: .yellow, player: player(.men, 18.4), on: .now)
        #expect(round.points(on: course) == nil)
        let hard = try #require(course.holes.first { $0.strokeIndex == 5 }), easy = try #require(course.holes.first { $0.strokeIndex == 6 })
        #expect(round.extraStrokes(on: hard, of: course) == 2 && round.extraStrokes(on: easy, of: course) == 1)
        func play(_ hole: Hole, _ count: Int) {
            round.select(hole: hole.number)
            while round.strokes[hole.number] != nil { round.removeStroke() }
            for _ in 0..<count { round.addStroke() }
        }
        for (count, expected) in [(easy.par - 1, 4), (easy.par, 3), (easy.par + 1, 2), (easy.par + 2, 1), (easy.par + 3, 0), (easy.par + 6, 0)] {
            play(easy, count)
            #expect(round.points(on: easy, of: course) == expected)
        }
        play(easy, easy.par + 1)
        play(hard, hard.par)
        #expect(round.points(on: course) == 6)

        // Tot en met de vorige versie werd de speler niet bij de ronde bewaard.
        round.player = nil
        #expect(round.points(on: course) == nil && round.extraStrokes(on: hard, of: course) == nil)
    }

    /// Doorspelen met de andere lus: die heeft een eigen baanhandicap.
    @Test func eachLoopHasItsOwnCourseHandicap() throws {
        let course = try self.course("best-golf"), player = self.player(.men, 18.4)
        let round = Round(course: "best-golf", loop: .a, tee: .yellow, player: player, on: .now)
        #expect(round.courseHandicap(hole: 9, on: course) == course.courseHandicap(player, tee: .yellow, loop: .a))
        #expect(round.courseHandicap(hole: 10, on: course) == course.courseHandicap(player, tee: .yellow, loop: .b))
        #expect(try JSONDecoder().decode(Round.self, from: JSONEncoder().encode(round)).player == player)
    }
}
