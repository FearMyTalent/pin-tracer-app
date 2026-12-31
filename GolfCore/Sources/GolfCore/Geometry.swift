import Foundation

private typealias Point = (x: Double, y: Double)

/// Plat vlak in meters rond `origin`. Met de afgeplatte aarde (WGS84), want een bol geeft hier 3 m fout per km.
private func plane(around origin: Coordinate) -> (Coordinate) -> Point {
    let a = 6_378_137.0, e2 = 0.006_694_379_990_14
    let lat = origin.lat * .pi / 180
    let w = 1 - e2 * sin(lat) * sin(lat)
    let north = a * (1 - e2) / pow(w, 1.5) * .pi / 180
    let east = a / w.squareRoot() * cos(lat) * .pi / 180
    return { (($0.lon - origin.lon) * east, ($0.lat - origin.lat) * north) }
}

private func edges<T>(_ ring: [T]) -> Zip2Sequence<[T], [T]> {
    zip(ring, Array(ring.dropFirst() + ring.prefix(1)))
}

public func distance(_ a: Coordinate, _ b: Coordinate) -> Double {
    let p = plane(around: a)(b)
    return hypot(p.x, p.y)
}

/// Kleinste afstand tot een lijn van minstens twee punten.
func distance(_ p: Coordinate, toLine line: [Coordinate]) -> Double {
    let flat = line.map(plane(around: p))
    return zip(flat, flat.dropFirst()).map(distanceFromOrigin).min() ?? .infinity
}

/// Kompasrichting, 0..<360.
public func bearing(from: Coordinate, to: Coordinate) -> Double {
    let p = plane(around: from)(to)
    return (atan2(p.x, p.y) * 180 / .pi + 360).truncatingRemainder(dividingBy: 360)
}

/// Het punt op zoveel meter, in een kompasrichting.
func point(_ meters: Double, toward bearing: Double, from p: Coordinate) -> Coordinate {
    let unit = plane(around: p)(Coordinate(lat: p.lat + 1, lon: p.lon + 1)), angle = bearing * .pi / 180
    return Coordinate(lat: p.lat + meters * cos(angle) / unit.y, lon: p.lon + meters * sin(angle) / unit.x)
}

/// Zwaartepunt van het vlak.
public func centroid(_ ring: [Coordinate]) -> Coordinate {
    // Rekenen ten opzichte van het eerste punt, anders gaat de precisie verloren.
    let o = ring[0]
    var area = 0.0, lat = 0.0, lon = 0.0
    for (p, q) in edges(ring.map { (lat: $0.lat - o.lat, lon: $0.lon - o.lon) }) {
        let c = p.lon * q.lat - q.lon * p.lat
        area += c
        lat += (p.lat + q.lat) * c
        lon += (p.lon + q.lon) * c
    }
    guard area != 0 else { return o }
    return Coordinate(lat: o.lat + lat / (3 * area), lon: o.lon + lon / (3 * area))
}

public func contains(_ ring: [Coordinate], _ p: Coordinate) -> Bool {
    edges(ring).reduce(false) { inside, edge in
        let (a, b) = edge
        guard (a.lat > p.lat) != (b.lat > p.lat) else { return inside }
        return p.lon < a.lon + (p.lat - a.lat) / (b.lat - a.lat) * (b.lon - a.lon) ? !inside : inside
    }
}

public struct GreenDistances: Equatable, Sendable {
    /// `nil` als je op de green staat.
    public let front: Int?
    public let middle: Int
    public let back: Int?
}

public func greenDistances(from p: Coordinate, green: [Coordinate]) -> GreenDistances {
    let flat = plane(around: p)
    let center = flat(centroid(green))
    let middle = hypot(center.x, center.y)
    guard !contains(green, p) else { return GreenDistances(front: nil, middle: meters(middle), back: nil) }

    // Draai het vlak zo dat het midden recht vooruit ligt: `ahead` in meters, `side` ernaast.
    let turned = green.map(flat).map { q in
        (ahead: (q.x * center.x + q.y * center.y) / middle, side: (q.x * center.y - q.y * center.x) / middle)
    }
    let crossings = edges(turned).compactMap { a, b -> Double? in
        guard (a.side > 0) != (b.side > 0) else { return nil }
        let ahead = a.ahead + a.side / (a.side - b.side) * (b.ahead - a.ahead)
        return ahead > 0 ? ahead : nil
    }
    return GreenDistances(
        front: crossings.min().map(meters), middle: meters(middle), back: crossings.max().map(meters))
}

public struct HazardDistance: Equatable, Sendable {
    public let kind: HazardKind
    /// Dichtste en verste rand.
    public let near, far: Int
}

/// Hooguit drie hindernissen die dichter bij de green liggen dan jij, dichtstbij eerst.
public func hazardsAhead(from p: Coordinate, hole: Hole) -> [HazardDistance] {
    let flat = plane(around: p)
    let green = centroid(hole.green)
    let toGreen = distance(p, green)
    return hole.hazards
        .filter { distance(centroid($0.outline), green) < toGreen }
        .map { hazard in
            let ring = hazard.outline.map(flat)
            let near = contains(hazard.outline, p) ? 0 : edges(ring).map(distanceFromOrigin).min() ?? 0
            let far = ring.map { hypot($0.x, $0.y) }.max() ?? 0
            return HazardDistance(kind: hazard.kind, near: meters(near), far: meters(far))
        }
        .sorted { ($0.near, $0.far) < ($1.near, $1.far) }
        .prefix(3).map { $0 }
}

/// Kompasrichting waarin je vanaf hier speelt: naar de eerste knik die nog komt, anders naar de green.
public func playDirection(from p: Coordinate, hole: Hole) -> Double {
    let green = centroid(hole.green)
    let toGreen = distance(p, green)
    // Naar een knik dichterbij sla je niet, en naast de baan wijst die de verkeerde kant op. Dan telt de volgende knik of de green.
    let next = hole.line.first { distance($0, green) < toGreen && distance(p, $0) > 60 }
    return bearing(from: p, to: next ?? green)
}

/// Op de green of er vlak naast.
public func isAtGreen(_ p: Coordinate, of hole: Hole) -> Bool {
    contains(hole.green, p) || distance(p, toLine: hole.green + hole.green.prefix(1)) <= 10
}

/// Bij de volgende tee, en niet meer op de green die er vlak naast kan liggen.
public func isAtNextTee(_ p: Coordinate, _ tee: Coordinate, from hole: Hole) -> Bool {
    distance(p, tee) <= 25 && distance(p, tee) < distance(p, centroid(hole.green)) && !isAtGreen(p, of: hole)
}

/// Nog op de tee. De markers staan soms ver van de tee op de kaart, maar na je eerste slag telt alleen de tee zelf: daar sla je na een verloren bal opnieuw.
public func isOnTee(_ p: Coordinate, _ tee: Coordinate, strokes: Int) -> Bool {
    distance(p, tee) <= (strokes == 0 ? 50 : 15)
}

public struct DistanceMark: Equatable, Sendable {
    public let meters: Int
    /// Boog dwars over de hole. Elk punt ligt op `meters` van de speler.
    public let arc: [Coordinate]
}

/// Elke 50 m een boog over de speellijn, tot vlak voor de green.
public func distanceMarks(from p: Coordinate, hole: Hole) -> [DistanceMark] {
    let front = greenDistances(from: p, green: hole.green).front ?? 0
    return stride(from: 50, through: front - 10, by: 50).map { distanceMark($0, from: p, hole: hole) }
}

/// Boog op `meters` (meer dan 0) van de speler, waar de speellijn die afstand bereikt. Voorbij de green in de richting van de green.
public func distanceMark(_ meters: Int, from p: Coordinate, hole: Hole) -> DistanceMark {
    let flat = plane(around: p)
    let green = centroid(hole.green)
    let toGreen = distance(p, green)
    // Vanaf de speler langs de knikken die nog komen, zodat de bogen bij een dogleg op de fairway liggen.
    let path = [(x: 0, y: 0)] + (hole.line.filter { distance($0, green) < toGreen } + [green]).map(flat)

    let r = Double(meters)
    var cross = path[path.count - 1]
    if let (a, b) = zip(path, path.dropFirst()).first(where: { hypot($1.x, $1.y) >= r }) {
        // Waar dit stuk van de lijn de cirkel uit gaat.
        let dx = b.x - a.x, dy = b.y - a.y
        let length2 = dx * dx + dy * dy, along = a.x * dx + a.y * dy
        let t = (-along + (along * along - length2 * (a.x * a.x + a.y * a.y - r * r)).squareRoot()) / length2
        cross = (a.x + t * dx, a.y + t * dy)
    }
    let arc = stride(from: -20.0, through: 20, by: 5).map { side in
        point(r, toward: (atan2(cross.x, cross.y) + side / r) * 180 / .pi, from: p)
    }
    return DistanceMark(meters: meters, arc: arc)
}

private func distanceFromOrigin(_ a: Point, _ b: Point) -> Double {
    let dx = b.x - a.x, dy = b.y - a.y
    let length2 = dx * dx + dy * dy
    let t = length2 == 0 ? 0 : min(1, max(0, -(a.x * dx + a.y * dy) / length2))
    return hypot(a.x + t * dx, a.y + t * dy)
}

private func meters(_ d: Double) -> Int { Int(d.rounded()) }
