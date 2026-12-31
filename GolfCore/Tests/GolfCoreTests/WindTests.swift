import Foundation
import Testing
@testable import GolfCore

@Suite struct WindTests {
    @Test func windCountsAlongTheHole() {
        let west = Wind(speed: 5, from: 270)
        // Dezelfde wind, vier speelrichtingen.
        #expect(west.side(toward: 270) == .against && west.plays(150, toward: 270) == 167)
        #expect(west.side(toward: 90) == .behind && west.plays(150, toward: 90) == 142)
        #expect(west.side(toward: 0) == .left && west.plays(150, toward: 0) == 150)
        #expect(west.side(toward: 180) == .right && west.plays(150, toward: 180) == 150)
        // Pijltje op het scherm: omhoog is recht mee, naar rechts is van links.
        #expect(west.turn(toward: 90) == 0 && west.turn(toward: 0) == 90)
        // Over het noorden heen.
        #expect(Wind(speed: 5, from: 350).side(toward: 10) == .against)
        #expect(Wind(speed: 0, from: 0).plays(150, toward: 0) == 150)
        // Bij 5 graden komt de bal minder ver, warmer dan 20 telt niet.
        #expect(Wind(speed: 0, from: 0, temperature: 5).plays(150, toward: 0) == 155)
        #expect(Wind(speed: 0, from: 0, temperature: 30).plays(150, toward: 0) == 150)
    }

    @Test func readsOpenMeteo() throws {
        let answer = #"{"latitude":51.5,"current_units":{"wind_speed_10m":"m/s"},"current":{"time":"2026-12-29T13:15","interval":900,"temperature_2m":3.5,"wind_speed_10m":4.27,"wind_direction_10m":231}}"#
        #expect(try Wind(openMeteo: Data(answer.utf8)) == Wind(speed: 4.27, from: 231, temperature: 3.5))
        #expect(throws: (any Error).self) { try Wind(openMeteo: Data(#"{"error":true}"#.utf8)) }
    }

    @Test func adviceTakesALongerClubAgainstTheWind() {
        let start = Coordinate(lat: 51.49, lon: 5.41), north = 1 / 111_270.0
        func at(_ y: Double, _ side: Double) -> Coordinate { Coordinate(lat: start.lat + y * north, lon: start.lon + side * north) }
        let green = [at(140, -15), at(140, 15), at(160, 15), at(160, -15)]
        let hole = Hole(number: 1, par: 3, strokeIndex: 1, lengths: [:], line: [], green: green, tees: [:], hazards: [])
        let clubs = [Club(name: "5h", meters: 168), Club(name: "7i", meters: 150), Club(name: "8i", meters: 140)]
        func club(_ wind: Wind?) -> Club? { advice(from: start, hole: hole, clubs: clubs, wind: wind)?.club }
        #expect(club(nil)?.name == "7i")
        // Met de slagafstand uit de tas, niet de omgerekende.
        #expect(club(Wind(speed: 5, from: 0)) == clubs[0])
        #expect(club(Wind(speed: 5, from: 180)) == clubs[2])
    }
}
