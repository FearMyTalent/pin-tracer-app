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
