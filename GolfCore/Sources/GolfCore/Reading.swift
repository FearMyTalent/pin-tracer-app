import Foundation

public struct Fix: Sendable {
    public let position: Coordinate
    /// In meters. Negatief betekent bij iOS: ongeldig.
    public let accuracy: Double
    public let time: Date
    public init(position: Coordinate, accuracy: Double, time: Date) {
        self.position = position
        self.accuracy = accuracy
        self.time = time
    }
}

public enum Reading: Equatable, Sendable {
    case good(Coordinate)
    case approximate(Coordinate, meters: Int)
    case poor(Coordinate, meters: Int)
    case searching(last: Coordinate?)
    /// Meer dan 1 km van de baan.
    case away

    /// Het punt van waaruit gemeten wordt. Ver van de baan of zonder GPS is dat de gekozen tee, bij een oude plek is er geen.
    public func origin(tee: Coordinate) -> Coordinate? {
        switch self {
        case .good(let p), .approximate(let p, _), .poor(let p, _): p
        case .searching(let last): last == nil ? tee : nil
        case .away: tee
        }
    }
}

public func reading(fix: Fix?, now: Date, course: Course) -> Reading {
    guard let fix, fix.accuracy >= 0 else { return .searching(last: nil) }
    // Trek de onnauwkeurigheid eraf: een grove eerste meting op de baan mag niet "vanaf tee" tonen.
    let gap = course.holes.map { distance(fix.position, toLine: $0.line) }.min() ?? 0
    let isAway = gap - fix.accuracy > 1000
    // Een iPhone die stilligt meet soms een tijd niet: dan geldt de laatste plek nog even. Ver van de baan maakt
    // de precieze plek niet uit, maar een oude plek zegt daar ook niets over de afstand tot de green.
    guard now.timeIntervalSince(fix.time) <= (isAway ? 600 : 30) else { return .searching(last: isAway ? nil : fix.position) }
    if isAway { return .away }

    let meters = Int(fix.accuracy.rounded(.up))
    return switch fix.accuracy {
    case ...5: .good(fix.position)
    case ...10: .approximate(fix.position, meters: meters)
    default: .poor(fix.position, meters: meters)
    }
}

public func measure(_ reading: Reading, tee: Coordinate, to target: Coordinate) -> Int? {
    reading.origin(tee: tee).map { Int(distance($0, target).rounded()) }
}
