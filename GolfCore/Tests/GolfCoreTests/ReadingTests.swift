import Foundation
import Testing
@testable import GolfCore

@Suite struct ReadingTests {
    let now = Date(timeIntervalSince1970: 1_798_455_600)
    let course: Course
    let tee: Coordinate

    init() throws {
        course = try Course(geoJSON: Data(contentsOf: bestGolfFile))
        tee = try #require(course.holes[0].tees[.yellow])
    }

    func read(_ accuracy: Double, age: Double = 0, at position: Coordinate? = nil) -> Reading {
        reading(fix: Fix(position: position ?? tee, accuracy: accuracy, time: now.addingTimeInterval(-age)), now: now, course: course)
    }

    /// Punt ten noorden van de noordelijkste speellijn, dus de afstand tot de baan is precies `meters`.
    func north(_ meters: Double) -> Coordinate {
        let top = course.holes.flatMap(\.line).max { $0.lat < $1.lat }!
        return Coordinate(lat: top.lat + meters / 111_257.6, lon: top.lon)
    }

    @Test func accuracyLimits() {
        #expect(read(5) == .good(tee))
        #expect(read(5.1) == .approximate(tee, meters: 6))
        #expect(read(10) == .approximate(tee, meters: 10))
        #expect(read(10.1) == .poor(tee, meters: 11))
    }

    @Test func missingInvalidOrOldFix() {
        #expect(reading(fix: nil, now: now, course: course) == .searching(last: nil))
        #expect(read(-1) == .searching(last: nil))
        #expect(read(5, age: 30) == .good(tee))
        #expect(read(5, age: 31) == .searching(last: tee))
    }

    @Test func farFromTheCourse() {
        #expect(read(5, at: north(900)) == .good(north(900)))
        #expect(read(5, at: north(1100)) == .away)
        #expect(read(5, age: 600, at: north(1100)) == .away)
        #expect(read(5, age: 601, at: north(1100)) == .searching(last: nil))
        #expect(read(3000, at: north(1100)) == .poor(north(1100), meters: 3000))
    }

    @Test func measuring() throws {
        let hole = course.holes[14]
        let blue = try #require(hole.tees[.blue]), red = try #require(hole.tees[.red])
        let green = centroid(hole.green)
        #expect(measure(.searching(last: blue), tee: blue, to: green) == nil)
        #expect(measure(.searching(last: nil), tee: blue, to: green) == measure(.away, tee: blue, to: green))
        #expect(measure(.good(red), tee: blue, to: green) == measure(.away, tee: red, to: green))
        let fromBlue = try #require(measure(.away, tee: blue, to: green))
        #expect((317...327).contains(fromBlue))
    }

    /// Een andere tee geeft thuis andere afstanden tot dezelfde hindernissen.
    @Test func hazardsDependOnTheTee() throws {
        let hole = course.holes[0]
        let white = try #require(Reading.away.origin(tee: hole.tees[.white]!))
        let orange = try #require(Reading.away.origin(tee: hole.tees[.orange]!))
        #expect(hazardsAhead(from: white, hole: hole) != hazardsAhead(from: orange, hole: hole))
    }
}
