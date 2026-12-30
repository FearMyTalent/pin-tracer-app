import Foundation

public enum Loop: String, Codable, Sendable {
    case a, b
    public var holes: ClosedRange<Int> { self == .a ? 1...9 : 10...18 }
    /// De lus waar deze hole in ligt.
    public init(hole: Int) { self = hole <= 9 ? .a : .b }
    public var other: Loop { self == .a ? .b : .a }
}

public struct Score: Equatable, Sendable {
    public let strokes, toPar: Int
    public init(strokes: Int, par: Int) {
        self.strokes = strokes
        toPar = strokes - par
    }
}

/// Soort slag. Elke soort telt als één slag voor de score.
public enum StrokeKind: String, Codable, Sendable { case plain, penalty, chip, putt }

/// Waar je stond bij een slag. Zonder club is het alleen het einde van de vorige slag.
public struct Mark: Codable, Equatable, Sendable {
    public let place: Coordinate
    public fileprivate(set) var club: String?
    public init(place: Coordinate, club: String?) {
        self.place = place
        self.club = club
    }
}

/// Een gemeten slag: van de plek van deze slag tot de plek van de volgende op dezelfde hole.
public struct Shot: Hashable, Sendable {
    /// Begin van de ronde, om de slag terug te vinden.
    public let startedOn: Date
    public let hole, index: Int
    public let club: String
    public let meters: Int
}

/// Een medespeler, met een eigen tee en handicap.
public struct Partner: Codable, Equatable, Identifiable, Sendable {
    public let id: UUID
    public var name: String
    public var tee: Tee
    public var player: Player
    fileprivate(set) var strokes: [Int: Int] = [:]
    // Optioneel, want eerder bewaarde rondes hebben dit veld niet.
    fileprivate var kinds: [Int: [StrokeKind]]?

    public init(name: String = "", tee: Tee = .yellow, player: Player = Player()) {
        id = UUID()
        self.name = name
        self.tee = tee
        self.player = player
    }
}

public struct Round: Codable, Equatable, Sendable {
    public private(set) var hole: Int
    public let startedOn: Date
    public var tee: Tee
    /// Slagen per hole. Een hole zonder slagen heeft geen sleutel.
    public private(set) var strokes: [Int: Int] = [:]
    // Optioneel, want rondes die eerder bewaard zijn hebben deze velden niet.
    /// De speler zoals die was tijdens deze ronde, voor de Stablefordpunten.
    public var player: Player?
    private var full: Bool?
    private var courseID: String?
    /// Bij 18 holes: de helft waar je begint.
    private var firstLoop: Loop?
    private var mates: [Partner]?
    /// Soort van de eerste slagen per hole, in volgorde. Slagen daarna zijn gewoon.
    private var kinds: [Int: [StrokeKind]]?
    /// Plek bij je eigen slagen per hole, in volgorde. `nil` bij een strafslag of zonder goede gps: dan is er niets te meten.
    private var marks: [Int: [Mark?]]?

    /// `isFull`: 18 holes, te beginnen met deze helft.
    public init(course: String, loop: Loop, isFull: Bool = false, tee: Tee, player: Player? = nil, partners: [Partner] = [], on date: Date) {
        courseID = course
        full = isFull
        firstLoop = loop
        hole = loop.holes.lowerBound
        self.tee = tee
        self.player = player
        mates = partners.isEmpty ? nil : partners
        startedOn = date
    }

    public var partners: [Partner] { mates ?? [] }
    /// De ronde zoals die telt voor een speler: 0 ben je zelf, daarna komen de medespelers.
    public func round(of seat: Int) -> Round {
        var own = self
        own.mates = nil
        if seat > 0 {
            own.tee = partners[seat - 1].tee
            own.player = partners[seat - 1].player
            own.strokes = partners[seat - 1].strokes
            own.kinds = partners[seat - 1].kinds
            own.marks = nil
        }
        return own
    }

    /// Holes waar iemand slagen heeft.
    public var playedHoles: Set<Int> { partners.reduce(into: Set(strokes.keys)) { $0.formUnion($1.strokes.keys) } }

    public var loop: Loop { Loop(hole: hole) }
    /// De eerste versies hadden alleen Best Golf.
    public var course: String { courseID ?? "best-golf" }
    public var isFull: Bool { full == true }
    /// De holes in speelvolgorde. Vorige en volgende blijven hierbinnen.
    public var holes: [Int] {
        let first = firstLoop ?? .a
        return isFull ? Array(first.holes) + Array(first.other.holes) : Array(loop.holes)
    }
    public var canGoBack: Bool { hole != holes.first }
    public var canGoForward: Bool { hole != holes.last }
    public var nextHole: Int? { canGoForward ? (hole == 18 ? 1 : hole + 1) : nil }

    public mutating func back() { if canGoBack { hole = hole == 1 ? 18 : hole - 1 } }
    public mutating func forward() { hole = nextHole ?? hole }
    public mutating func select(hole: Int) { if (1...18).contains(hole) { self.hole = hole } }
    public mutating func continueWithOtherLoop() { hole = loop.other.holes.lowerBound }

    public mutating func addStroke(_ kind: StrokeKind = .plain, for seat: Int = 0) {
        let before = round(of: seat).strokes[hole] ?? 0
        setStrokes(before + 1, for: seat)
        guard kind != .plain else { return }
        let known = round(of: seat).kinds?[hole] ?? []
        setKinds(known + Array(repeating: .plain, count: before - known.count) + [kind], for: seat)
    }
    /// Haalt de laatste slag weg, ook als dat een strafslag, chip of putt was.
    public mutating func removeStroke(for seat: Int = 0) { change(seat, by: -1) }

    private mutating func change(_ seat: Int, by step: Int) {
        setStrokes((round(of: seat).strokes[hole] ?? 0) + step, for: seat)
    }

    /// Slagen op deze hole. Nul of minder: nog niet gespeeld.
    public mutating func setStrokes(_ count: Int, for seat: Int = 0) {
        let new = count > 0 ? count : nil
        if seat == 0 { strokes[hole] = new } else { mates?[seat - 1].strokes[hole] = new }
        if let known = round(of: seat).kinds?[hole], known.count > count {
            setKinds(Array(known.prefix(max(0, count))), for: seat)
        }
        if seat == 0, let known = marks?[hole], known.count > count { setMarks(Array(known.prefix(max(0, count))), onHole: hole) }
    }

    private mutating func setMarks(_ new: [Mark?], onHole hole: Int) {
        var all = marks ?? [:]
        all[hole] = new.isEmpty ? nil : new
        marks = all
    }

    /// De plek bij je laatste slag op deze hole.
    public var lastMark: Mark? {
        guard let count = strokes[hole], let known = marks?[hole], known.count == count else { return nil }
        return known[count - 1]
    }

    /// Je sloeg je laatste slag met een andere club.
    public mutating func chooseClub(_ name: String) {
        if let lastMark { mark(Mark(place: lastMark.place, club: name)) }
    }

    /// Onthoudt waar je stond bij je laatste slag op deze hole.
    public mutating func mark(_ mark: Mark) {
        guard let count = strokes[hole] else { return }
        let known = marks?[hole] ?? []
        setMarks(Array(known.prefix(count - 1)) + Array(repeating: nil, count: max(0, count - 1 - known.count)) + [mark], onHole: hole)
    }

    /// Alles wat gemeten is, ook missers. Onder de 20 meter is het geen slag: dan tikte je twee keer op dezelfde plek.
    public var shots: [Shot] {
        (marks ?? [:]).sorted { $0.key < $1.key }.flatMap { hole, marks in
            zip(marks, marks.dropFirst()).enumerated().compactMap { index, pair -> Shot? in
                guard let start = pair.0, let end = pair.1, let club = start.club else { return nil }
                let meters = Int(distance(start.place, end.place).rounded())
                return meters < 20 ? nil : Shot(startedOn: startedOn, hole: hole, index: index, club: club, meters: meters)
            }
        }
    }

    /// Je laatste slag op deze hole was geen strafslag, chip of putt.
    public var lastStrokeIsPlain: Bool {
        let index = (strokes[hole] ?? 0) - 1, known = kinds?[hole] ?? []
        return !known.indices.contains(index) || known[index] == .plain
    }

    /// De slag die eindigde waar je nu slaat.
    public var lastShot: Shot? { shots.first { $0.hole == hole && $0.index == (strokes[hole] ?? 0) - 2 } }

    /// De slag telt niet meer mee voor je afstanden. Je score blijft gelijk.
    public mutating func forget(_ shot: Shot) {
        guard shot.startedOn == startedOn, var known = marks?[shot.hole], known.indices.contains(shot.index) else { return }
        known[shot.index]?.club = nil
        setMarks(known, onHole: shot.hole)
    }

    private mutating func setKinds(_ new: [StrokeKind], for seat: Int) {
        var all = round(of: seat).kinds ?? [:]
        all[hole] = new.isEmpty ? nil : new
        if seat == 0 { kinds = all } else { mates?[seat - 1].kinds = all }
    }

    /// Hoeveel slagen van deze soort je zelf had: op één hole, of in de hele ronde.
    public func count(_ kind: StrokeKind, onHole hole: Int? = nil) -> Int {
        let counted = hole.map { kinds?[$0] ?? [] } ?? (kinds ?? [:]).values.flatMap { $0 }
        return counted.filter { $0 == kind }.count
    }

    /// Totaal en score tegenover par, over de holes met slagen.
    public func score(on course: Course) -> Score {
        let par = course.holes.filter { strokes[$0.number] != nil }.map(\.par).reduce(0, +)
        return Score(strokes: strokes.values.reduce(0, +), par: par)
    }

    public func isCurrent(on date: Date, calendar: Calendar) -> Bool {
        calendar.isDate(startedOn, inSameDayAs: date)
    }
}
