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

    /// `isFull`: 18 holes, te beginnen met deze helft.
    public init(course: String, loop: Loop, isFull: Bool = false, tee: Tee, player: Player? = nil, on date: Date) {
        courseID = course
        full = isFull
        firstLoop = loop
        hole = loop.holes.lowerBound
        self.tee = tee
        self.player = player
        startedOn = date
    }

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

    public mutating func back() { if canGoBack { hole = hole == 1 ? 18 : hole - 1 } }
    public mutating func forward() { if canGoForward { hole = hole == 18 ? 1 : hole + 1 } }
    public mutating func select(hole: Int) { if (1...18).contains(hole) { self.hole = hole } }
    public mutating func continueWithOtherLoop() { hole = loop.other.holes.lowerBound }

    public mutating func addStroke() { strokes[hole, default: 0] += 1 }
    public mutating func removeStroke() {
        guard let count = strokes[hole] else { return }
        strokes[hole] = count > 1 ? count - 1 : nil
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
