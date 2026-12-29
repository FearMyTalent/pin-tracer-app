public struct Club: Equatable, Sendable {
    /// Korte naam, zoals "7i".
    public let name: String
    /// Hoe ver de speler deze club slaat.
    public let meters: Int
    public init(name: String, meters: Int) {
        self.name = name
        self.meters = meters
    }
}

/// De club die het dichtst bij deze afstand komt. Bij gelijk verschil de langste.
public func suggestedClub(for meters: Int, from clubs: [Club]) -> Club? {
    clubs.min { (abs($0.meters - meters), -$0.meters) < (abs($1.meters - meters), -$1.meters) }
}

/// De clubs die meegaan de baan op. Meer dan 14 mag niet (golfregel 4.1b), de putter telt mee.
public struct Bag: Codable, Equatable, Sendable {
    public static let limit = 14
    public private(set) var clubs: Set<String> = []

    public init(_ names: [String]) { names.forEach { add($0) } }

    public var isFull: Bool { clubs.count >= Self.limit }
    public mutating func add(_ name: String) { if !isFull { clubs.insert(name) } }
    public mutating func toggle(_ name: String) { if clubs.remove(name) == nil { add(name) } }
}
