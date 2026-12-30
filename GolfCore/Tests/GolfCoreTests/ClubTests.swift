import Foundation
import Testing
@testable import GolfCore

@Suite struct ClubTests {
    @Test func nearestClub() {
        let bag = [Club(name: "D", meters: 200), Club(name: "7i", meters: 130), Club(name: "PW", meters: 100)]
        #expect(suggestedClub(for: 331, from: bag)?.name == "D")
        #expect(suggestedClub(for: 125, from: bag)?.name == "7i")
        #expect(suggestedClub(for: 115, from: bag)?.name == "7i")
        #expect(suggestedClub(for: 20, from: bag)?.name == "PW")
        #expect(suggestedClub(for: 150, from: []) == nil)
    }

    @Test func learnsHowFarYouHit() {
        func learned(_ meters: [Int], filledIn: Int? = 200) -> Learned {
            Learned(meters.enumerated().map { Shot(startedOn: .distantPast, hole: 1, index: $0, club: "D", meters: $1) }, filledIn: filledIn)
        }
        #expect(learned([190, 185, 187, 170]).meters == nil)
        // De misser van 99 telt niet, die van 100 nog net.
        #expect(learned([190, 99, 185, 187, 170]).meters == nil && learned([190, 99, 185, 187, 170]).shots.count == 4)
        #expect(learned([190, 100, 185, 187, 170]).meters == 185)
        #expect(learned([190, 185, 187, 170, 180, 188]).meters == 186)
        #expect(learned([60, 61, 62, 63, 64], filledIn: nil).meters == 62)
        // Alleen de nieuwste twintig.
        #expect(learned(Array(repeating: 210, count: 20) + Array(repeating: 150, count: 30)).meters == 210)
        #expect(learned([]).meters == nil)
    }

    @Test func bagHoldsFourteenClubs() {
        var bag = Bag((1...18).map(String.init))
        #expect(bag.clubs == Set((1...14).map(String.init)) && bag.isFull)
        bag.toggle("15")
        #expect(!bag.clubs.contains("15"))
        bag.toggle("3")
        bag.toggle("15")
        #expect(bag.clubs.contains("15") && !bag.clubs.contains("3") && bag.clubs.count == 14)
    }
}
