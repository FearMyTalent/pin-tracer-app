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

public struct Advice: Equatable, Sendable {
    public let club: Club
    /// De club die beter bij de afstand past, maar in deze hindernis komt.
    public let avoided: Club?
    public let hazard: HazardKind?
}

/// Clubadvies tot het midden van de green, om water en bunkers heen. `nil` zonder clubs of als je op de green staat.
/// Met wind rekent hij met hoe ver elke club dan komt.
public func advice(from p: Coordinate, hole: Hole, clubs: [Club], wind: Wind?) -> Advice? {
    guard let wind else { return advice(from: p, hole: hole, clubs: clubs) }
    let factor = wind.factor(toward: playDirection(from: p, hole: hole))
    let blown = clubs.map { Club(name: $0.name, meters: max(1, Int((Double($0.meters) / factor).rounded()))) }
    guard let result = advice(from: p, hole: hole, clubs: blown) else { return nil }
    // Laat de slagafstand zien die de speler zelf heeft ingevuld.
    func own(_ club: Club) -> Club { clubs.first { $0.name == club.name } ?? club }
    return Advice(club: own(result.club), avoided: result.avoided.map(own), hazard: result.hazard)
}

public func advice(from p: Coordinate, hole: Hole, clubs: [Club]) -> Advice? {
    let green = greenDistances(from: p, green: hole.green)
    guard let back = green.back, let best = suggestedClub(for: green.middle, from: clubs) else { return nil }

    // shortcut: rekent met waar de bal ligt als je recht slaat, met 8 m speling. Meenemen hoe ver iemand afwijkt kan zodra de app slagen meet.
    func trouble(_ club: Club) -> HazardKind? {
        let arc = distanceMark(club.meters, from: p, hole: hole).arc, spot = arc[arc.count / 2]
        guard !contains(hole.green, spot) else { return nil }
        let hit = hole.hazards.filter {
            contains($0.outline, spot) || distance(spot, toLine: $0.outline + $0.outline.prefix(1)) <= 8
        }
        return hit.contains { $0.kind == .water } ? .water : hit.first?.kind
    }

    // Dichterbij dan de kortste club sla je zachter: dan zegt de slagafstand niet waar de bal komt.
    guard green.middle >= clubs.map(\.meters).min() ?? 0, let hazard = trouble(best) else {
        return Advice(club: best, avoided: nil, hazard: nil)
    }
    // Ver over de green heen is geen uitweg.
    let safe = clubs.filter { $0.meters <= back + 10 && trouble($0) == nil }
    return Advice(club: suggestedClub(for: green.middle, from: safe) ?? best, avoided: best, hazard: hazard)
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
