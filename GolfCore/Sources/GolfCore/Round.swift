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
    }

    private mutating func setKinds(_ new: [StrokeKind], for seat: Int) {
        let new = new.isEmpty ? nil : new
        if seat == 0 { kinds = kinds ?? [:]; kinds?[hole] = new } else {
            mates?[seat - 1].kinds = partners[seat - 1].kinds ?? [:]
            mates?[seat - 1].kinds?[hole] = new
        }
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
