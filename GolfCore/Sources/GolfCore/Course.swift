import Foundation

public enum Tee: String, CaseIterable, Codable, Sendable {
    case white, yellow, blue, red, orange
}

public struct Coordinate: Codable, Hashable, Sendable {
    public var lat, lon: Double
    public init(lat: Double, lon: Double) {
        self.lat = lat
        self.lon = lon
    }
}

public enum HazardKind: String, Codable, Sendable { case bunker, water }

public struct Hazard: Sendable {
    public let kind: HazardKind
    public let outline: [Coordinate]
}

public struct Hole: Sendable {
    public let number, par, strokeIndex: Int
    /// Een ontbrekende lengte heeft geen sleutel.
    public let lengths: [Tee: Int]
    /// Van tee naar green.
    public let line, green: [Coordinate]
    public let tees: [Tee: Coordinate]
    public let hazards: [Hazard]
    /// Leeg als de fairway niet op de kaart staat.
    public var fairways: [[Coordinate]] = []
    /// De grens van het baanterrein. Leeg als die niet betrouwbaar op de kaart staat.
    public var boundary: [Coordinate] = []
}

public enum CourseError: Error { case missing(String) }

public struct Course: Sendable {
    public let id, name, checkedOn: String
    public let holes: [Hole]
    /// Alle bunkers en al het water. Bij twee holes horend: toch maar een keer.
    public let hazards: [Hazard]
    let ratings: [Rating]
    /// Teekleuren van deze baan.
    public var tees: [Tee] { Tee.allCases.filter { holes[0].tees[$0] != nil } }
    /// Hole 10 t/m 18 is een tweede keer hole 1 t/m 9.
    public var isPlayedTwice: Bool { holes[9].green == holes[0].green }

    public init(geoJSON: Data) throws {
        let file = try JSONDecoder().decode(File.self, from: geoJSON)
        id = file.id
        name = file.name
        checkedOn = file.checkedOn
        ratings = file.ratings
        let boundary = (file.boundary ?? []).map { Coordinate(lat: $0[1], lon: $0[0]) }
        holes = try (1...18).map { number in
            let shapes = file.features.filter { $0.properties.hole == number }
            func first(_ kind: String) throws -> Feature {
                guard let shape = shapes.first(where: { $0.properties.kind == kind }), shape.geometry.points.count > 1
                else { throw CourseError.missing("\(kind) van hole \(number)") }
                return shape
            }
            let hole = try first("hole")
            guard let par = hole.properties.par, let strokeIndex = hole.properties.si
            else { throw CourseError.missing("par of stroke index van hole \(number)") }

            var tees: [Tee: Coordinate] = [:]
            for shape in shapes where shape.properties.kind == "tee" {
                for tee in shape.properties.tees ?? [] { tees[tee] = shape.geometry.points.first }
            }
            var lengths: [Tee: Int] = [:]
            for (tee, length) in hole.properties.lengths ?? [:] { Tee(rawValue: tee).map { lengths[$0] = length } }

            return Hole(
                number: number, par: par, strokeIndex: strokeIndex, lengths: lengths,
                line: hole.geometry.points, green: try first("green").geometry.points, tees: tees,
                hazards: shapes.compactMap { shape in
                    HazardKind(rawValue: shape.properties.kind).map { Hazard(kind: $0, outline: shape.geometry.points) }
                },
                fairways: shapes.filter { $0.properties.kind == "fairway" }.map(\.geometry.points), boundary: boundary)
        }
        var drawn = Set<[Coordinate]>()
        hazards = holes.flatMap(\.hazards).filter { drawn.insert($0.outline).inserted }
    }
}

private struct File: Decodable {
    let id, name, checkedOn: String
    let ratings: [Rating]
    let boundary: [[Double]]?
    let features: [Feature]
}

private struct Feature: Decodable {
    struct Properties: Decodable {
        let kind: String
        let hole: Int
        let par, si: Int?
        let lengths: [String: Int]?
        let tees: [Tee]?
    }
    let properties: Properties
    let geometry: Geometry
}

private struct Geometry: Decodable {
    let points: [Coordinate]

    enum Keys: CodingKey { case type, coordinates }

    init(from decoder: Decoder) throws {
        let box = try decoder.container(keyedBy: Keys.self)
        var raw: [[Double]]
        switch try box.decode(String.self, forKey: .type) {
        case "Point": raw = [try box.decode([Double].self, forKey: .coordinates)]
        case "LineString": raw = try box.decode([[Double]].self, forKey: .coordinates)
        default:
            raw = try box.decode([[[Double]]].self, forKey: .coordinates).first ?? []
            if raw.count > 1, raw.first == raw.last { raw.removeLast() }
        }
        points = raw.map { Coordinate(lat: $0[1], lon: $0[0]) }
    }
}
