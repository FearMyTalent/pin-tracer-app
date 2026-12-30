/// De handicaptabellen verschillen voor heren en dames.
public enum Gender: String, CaseIterable, Codable, Sendable { case men, women }

public struct Player: Codable, Equatable, Sendable {
    public var gender = Gender.men
    /// Handicap index, zoals 18,4. `nil`: nog niet ingevuld.
    public var handicap: Double?
    public init() {}

    /// Welke tee de NGF aanraadt bij deze handicap (ngf.nl, "Kies je tee"). Heeft de baan die niet, dan de eerstvolgende kortere.
    /// `tees` staan van lang naar kort, zoals in `Course.tees`. `nil` zonder handicap.
    public func advisedTee(from tees: [Tee]) -> Tee? {
        guard let handicap else { return nil }
        let ideal: Tee = switch gender {
        case .men: handicap <= 10 ? .white : handicap <= 28 ? .yellow : handicap <= 36 ? .blue : .red
        case .women: handicap <= 5 ? .yellow : handicap <= 15 ? .blue : handicap <= 45 ? .red : .orange
        }
        return Tee.allCases.drop { $0 != ideal }.first { tees.contains($0) } ?? tees.last
    }
}

/// Course rating en slope rating van een tee, uit de tabel van de club.
struct Rating: Decodable, Sendable {
    let gender: Gender
    /// "full" voor 18 holes, anders de lus.
    let part: String
    let tee: Tee
    let cr: Double
    let sr: Int
}

extension Course {
    /// Baanhandicap, over 18 holes (`loop` is `nil`) of een lus van 9. `nil` zonder handicap of als de club geen tabel heeft voor deze tee.
    public func courseHandicap(_ player: Player, tee: Tee, loop: Loop?) -> Int? {
        let part = loop?.rawValue ?? "full"
        guard let handicap = player.handicap,
              let rating = ratings.first(where: { $0.gender == player.gender && $0.part == part && $0.tee == tee })
        else { return nil }
        let par = holes(in: loop).map(\.par).reduce(0, +)
        let exact = (loop == nil ? handicap : handicap / 2) * Double(rating.sr) / 113 + rating.cr - Double(par)
        // Een half gaat omhoog, ook onder nul. Het kleine beetje erbij vangt afrondfouten van de computer op.
        return Int((exact + 0.5 + 1e-9).rounded(.down))
    }

    /// Slagen die de speler op deze hole meekrijgt. Onder nul: slagen die hij teruggeeft, te beginnen op de makkelijkste hole.
    func extraStrokes(on hole: Hole, courseHandicap: Int, loop: Loop?) -> Int {
        let played = holes(in: loop)
        let rank = played.filter { $0.strokeIndex <= hole.strokeIndex }.count
        return Int((Double(courseHandicap - rank) / Double(played.count)).rounded(.down)) + 1
    }

    private func holes(in loop: Loop?) -> [Hole] { holes.filter { loop?.holes.contains($0.number) ?? true } }
}

extension Round {
    private func loop(of hole: Int) -> Loop? { isFull ? nil : Loop(hole: hole) }

    /// Baanhandicap waarmee deze hole telt. Speel je na 9 holes door met de andere lus, dan heeft die een eigen baanhandicap.
    public func courseHandicap(hole: Int, on course: Course) -> Int? {
        player.flatMap { course.courseHandicap($0, tee: tee, loop: loop(of: hole)) }
    }

    public func extraStrokes(on hole: Hole, of course: Course) -> Int? {
        courseHandicap(hole: hole.number, on: course).map {
            course.extraStrokes(on: hole, courseHandicap: $0, loop: loop(of: hole.number))
        }
    }

    /// Stablefordpunten: 2 voor je eigen par, 1 meer of minder per slag, nooit onder nul. `nil` zonder slagen of baanhandicap.
    public func points(on hole: Hole, of course: Course) -> Int? {
        guard let count = strokes[hole.number], let extra = extraStrokes(on: hole, of: course) else { return nil }
        return max(0, 2 + hole.par + extra - count)
    }

    /// Punten over de holes met slagen. `nil` als er niets te tellen valt.
    public func points(on course: Course) -> Int? {
        let points = course.holes.compactMap { self.points(on: $0, of: course) }
        return points.isEmpty ? nil : points.reduce(0, +)
    }
}
