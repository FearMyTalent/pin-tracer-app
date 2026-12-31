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
    public enum Trouble: Equatable, Sendable { case water, bunker, outOfBounds }

    public enum Place: Equatable, Sendable {
        case front, side, behind
        /// Links of rechts van waar de bal komt.
        case along
        /// Ver voor de green, op zoveel meter van de speler.
        case ahead(Int)
    }

    public enum Reason: Equatable, Sendable {
        /// Naar het punt dat de speler aantikte, op zoveel meter.
        case target(Int)
        case inBunker
        /// Een andere club zou hier in terechtkomen.
        case hazard(Trouble, Place)
        /// De fairway is te smal voor de driver.
        case narrowFairway
        /// De driver kan alleen vanaf de tee.
        case teeOnly
        /// Langer: ook een mindere slag haalt de green.
        case reachesGreen
        /// Korter: de club die dichterbij komt, gaat over de green.
        case staysShort
    }

    public let club: Club
    /// De club die het best past bij alleen de meters tot de vlag of het midden van de green.
    public let byMeters: Club
    /// `nil` als het advies gewoon bij de meters past, ook als wind en kou meetellen.
    public let reason: Reason?
    /// Hier komt ook de club van het advies in terecht: er is geen betere.
    public let risk: Trouble?
}

private let longClubs: Set = ["D", "3w", "5w", "7w", "3h", "4h", "5h", "3i", "4i", "5i"]

/// Clubadvies naar de vlag, het midden van de green of het punt dat de speler aantikte. `nil` zonder clubs of als je op de green staat.
/// Per club telt niet alleen de goede slag, maar ook een die korter, langer of scheef gaat. De club met de minste kans op verlies wint.
/// Zonder `isCaddie` telt alleen de afstand, met wind en kou.
// shortcut: hoe vaak een slag korter, langer of scheef gaat en wat een misser kost, is een schatting. Eigen cijfers kunnen zodra er genoeg gemeten slagen zijn.
public func advice(
    from p: Coordinate, hole: Hole, clubs: [Club], wind: Wind? = nil, flag: Coordinate? = nil, target: Coordinate? = nil, isOnTee: Bool = false, isCaddie: Bool = true
) -> Advice? {
    guard !contains(hole.green, p) else { return nil }
    let toGo = distance(p, flag ?? centroid(hole.green))
    guard let byMeters = suggestedClub(for: Int(toGo.rounded()), from: clubs) else { return nil }

    // Een punt vlakbij is geen slag. Een punt op de green telt als vlag, een ander punt is om bewust kort te blijven.
    let target = target.flatMap { distance(p, $0) < 20 ? nil : $0 }
    let isOnGreen = target.map { contains(hole.green, $0) } ?? true
    let goal = target ?? flag ?? centroid(hole.green), toGoal = distance(p, goal)
    let direction = target.map { bearing(from: p, to: $0) } ?? playDirection(from: p, hole: hole)
    let targetReason = target.map { _ in Advice.Reason.target(Int(toGoal.rounded())) }

    func only(_ clubs: [Club], _ keep: (Club) -> Bool) -> [Club] {
        let kept = clubs.filter(keep)
        return kept.isEmpty ? clubs : kept
    }
    var allowed = only(clubs) { isOnTee || $0.name != "D" }
    let isInBunker = isCaddie && !isOnTee && hole.hazards.contains { $0.kind == .bunker && contains($0.outline, p) }
    if isInBunker {
        if toGoal <= 50 {
            let wedges = toGoal < 25 ? ["SW"] : ["GW", "PW", "SW"]
            let club = wedges.lazy.compactMap { name in clubs.first { $0.name == name } }.first ?? clubs.min { $0.meters < $1.meters }!
            return Advice(club: club, byMeters: byMeters, reason: targetReason ?? (club == byMeters ? nil : .inBunker), risk: nil)
        }
        // De rand zit in de weg.
        allowed = only(allowed) { !longClubs.contains($0.name) }
    }

    // Zo ver komt elke club vandaag, met wind en kou.
    let factor = wind?.factor(toward: direction) ?? 1
    func reach(_ club: Club) -> Double { max(1, Double(club.meters) / factor) }
    let nearest = allowed.min { (abs(reach($0) - toGoal), -$0.meters) < (abs(reach($1) - toGoal), -$1.meters) }!
    guard isCaddie else { return Advice(club: nearest, byMeters: nearest, reason: targetReason, risk: nil) }
    // Dichterbij dan de kortste club sla je zachter: dan zegt de slagafstand niet waar de bal komt.
    let shortest = allowed.min { $0.meters < $1.meters }!
    guard toGoal >= reach(shortest) else {
        return Advice(club: shortest, byMeters: byMeters, reason: targetReason, risk: nil)
    }

    /// Recht op het doel af, of langs de hole als deze club daar nog lang niet komt.
    func spot(_ meters: Double, isStraight: Bool) -> Coordinate {
        if isStraight {
            let part = meters / toGoal
            return Coordinate(lat: p.lat + (goal.lat - p.lat) * part, lon: p.lon + (goal.lon - p.lon) * part)
        }
        let arc = distanceMark(max(1, Int(meters.rounded())), from: p, hole: hole).arc
        return arc[arc.count / 2]
    }
    /// Waar de bal in terechtkomt, met speling opzij. Water is erger dan een bunker.
    func trouble(_ spot: Coordinate) -> Advice.Trouble? {
        guard !contains(hole.green, spot) else { return nil }
        func hits(_ kind: HazardKind, _ margin: Double) -> Bool {
            hole.hazards.contains {
                $0.kind == kind && (contains($0.outline, spot) || distance(spot, toLine: $0.outline + $0.outline.prefix(1)) <= margin)
            }
        }
        return isOut(spot) ? .outOfBounds : hits(.water, 12) ? .water : hits(.bunker, 8) ? .bunker : nil
    }
    // shortcut: de grens van het baanterrein staat voor out of bounds. Witte palen op de baan zelf staan niet op de kaart.
    func isOut(_ spot: Coordinate) -> Bool { !hole.boundary.isEmpty && !contains(hole.boundary, spot) }
    /// Gemiddelde breedte van de fairway waar de bal komt. `nil` als de fairway daar niet op de kaart staat.
    func fairwayWidth(_ meters: Double) -> Double? {
        let spots = [0.9, 1, 1.05].flatMap { part in
            let r = meters * part, middle = bearing(from: p, to: spot(r, isStraight: false))
            return stride(from: -30, through: 30, by: 2.5).map { point(r, toward: middle + $0 / r * 180 / .pi, from: p) }
        }
        let count = spots.count { spot in hole.fairways.contains { contains($0, spot) } }
        return count == 0 ? nil : Double(count) * 2.5 / 3
    }
    /// Ongeveer hoeveel slagen het kost om hier te liggen.
    func loss(_ meters: Double, _ spot: Coordinate) -> Double {
        // Bij een eigen punt liever te kort dan erlangs.
        if !isOnGreen { return meters <= toGoal ? (toGoal - meters) / 100 : (meters - toGoal) * 3 / 100 }
        let left = distance(spot, goal)
        let miss = contains(hole.green, spot) ? 0 : meters > toGoal ? 0.6 : 0.3
        return min(left, 20) / 40 + max(0, left - 20) / 150 + miss
    }

    let green = greenDistances(from: p, green: hole.green)
    let front = Double(green.front ?? green.middle), back = Double(green.back ?? green.middle)
    func place(_ meters: Double) -> Advice.Place {
        meters > back ? .behind : meters >= front ? .side : meters > front - 40 ? .front : .ahead(Int((meters / 10).rounded()) * 10)
    }

    struct Option {
        let club: Club
        var loss = 0.0, risk: Advice.Trouble?, dangers: [(loss: Double, reason: Advice.Reason)] = []
        var danger: Double { dangers.reduce(0) { $0 + $1.loss } }
    }
    let options = allowed.map { club in
        var option = Option(club: club)
        let isStraight = !isOnGreen || reach(club) >= 0.85 * toGoal
        // Een goede slag, een mindere en een die net iets verder gaat.
        for (part, chance) in [(1.0, 0.5), (0.9, 0.35), (1.05, 0.15)] {
            let meters = reach(club) * part, spot = spot(meters, isStraight: isStraight)
            option.loss += chance * loss(meters, spot)
            guard let trouble = trouble(spot) else { continue }
            option.dangers.append((chance * (trouble == .outOfBounds ? 2 : trouble == .water ? 1.6 : 0.4), .hazard(trouble, place(meters))))
            if part == 1 { option.risk = trouble }
        }
        // En een die naar links of rechts gaat: hoe verder de club komt, hoe verder ernaast.
        let meters = reach(club), middle = bearing(from: p, to: spot(meters, isStraight: isStraight))
        let side: Advice.Place = meters >= front ? .side : .along
        for (degrees, chance) in [(-8.5, 0.1), (-4, 0.2), (4, 0.2), (8.5, 0.1)] {
            let spot = point(meters, toward: middle + degrees, from: p)
            if isOut(spot) {
                option.dangers.append((chance * 2, .hazard(.outOfBounds, side)))
            } else if hole.hazards.contains(where: { $0.kind == .water && contains($0.outline, spot) }) {
                option.dangers.append((chance * 1.6, .hazard(.water, side)))
            }
        }
        if club.name == "D", let width = fairwayWidth(meters), width < 20 { option.dangers.append((0.3, .narrowFairway)) }
        return option
    }
    func best(_ total: (Option) -> Double) -> Option {
        // Afronden, anders beslist een verschil ver achter de komma.
        options.min { ((total($0) * 1000).rounded(), -$0.club.meters) < ((total($1) * 1000).rounded(), -$1.club.meters) }!
    }
    let chosen = best { $0.loss + $0.danger }, carefree = best { $0.loss }, club = chosen.club

    func reason() -> Advice.Reason? {
        if let targetReason { return targetReason }
        guard club != byMeters else { return nil }
        if isInBunker { return .inBunker }
        if carefree.club != club, let danger = carefree.dangers.max(by: { $0.loss < $1.loss }) { return danger.reason }
        if byMeters.name == "D", !isOnTee { return .teeOnly }
        return nearest == club ? nil : nearest.meters < club.meters ? .reachesGreen : .staysShort
    }
    return Advice(club: club, byMeters: byMeters, reason: reason(), risk: chosen.risk)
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

/// Hoe ver je een club echt slaat, uit je gemeten slagen.
public struct Learned: Equatable, Sendable {
    /// Zoveel slagen zijn nodig voor een afstand.
    public static let needed = 5
    /// Alleen de slagen die meetellen, nieuwste eerst.
    public let shots: [Shot]

    /// `filledIn`: wat de speler zelf heeft ingevuld. Korter dan de helft daarvan is een misser.
    public init(_ newestFirst: [Shot], filledIn: Int?) {
        shots = Array(newestFirst.filter { Self.counts($0, filledIn: filledIn) }.prefix(20))
    }

    public static func counts(_ shot: Shot, filledIn: Int?) -> Bool { shot.meters * 2 >= filledIn ?? 0 }

    /// De middelste slag, zodat een uitschieter weinig uitmaakt.
    public var meters: Int? {
        guard shots.count >= Self.needed else { return nil }
        let sorted = shots.map(\.meters).sorted(), half = sorted.count / 2
        return sorted.count % 2 == 1 ? sorted[half] : Int((Double(sorted[half - 1] + sorted[half]) / 2).rounded())
    }
}
