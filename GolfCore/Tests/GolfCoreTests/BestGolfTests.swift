import Foundation
import Testing
import GolfCore

let courseFolder = URL(filePath: #filePath)
    .deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent()
    .appending(path: "App/Resources/courses")
let bestGolfFile = courseFolder.appending(path: "best-golf.geojson")

@Test(arguments: ["best-golf", "the-duke", "haverleij", "loonsche-duynen", "bonte-bij"])
func everyGreenHasASlope(course: String) {
    // Hole 2 van De Loonsche Duynen is aangelegd na de hoogtemeting, zie NEWER in tools/fetch_slopes.py.
    for hole in 1...18 where course != "loonsche-duynen" || hole != 2 {
        let file = courseFolder.deletingLastPathComponent().appending(path: "slopes/\(course)-\(hole).webp")
        #expect(FileManager.default.fileExists(atPath: file.path), "\(file.lastPathComponent)")
    }
}

/// Plat vlak in meters, los van de code in GolfCore.
private func meters(_ c: Coordinate) -> (x: Double, y: Double) {
    ((c.lon - 5.4) * 111_320 * cos(51.49 * .pi / 180), (c.lat - 51.49) * 111_195)
}

private func areaAndCenter(_ ring: [Coordinate]) -> (area: Double, x: Double, y: Double) {
    let p = ring.map(meters)
    var a = 0.0, x = 0.0, y = 0.0
    for i in p.indices {
        let q = p[(i + 1) % p.count]
        let c = p[i].x * q.y - q.x * p[i].y
        a += c; x += (p[i].x + q.x) * c; y += (p[i].y + q.y) * c
    }
    return (abs(a / 2), x / (3 * a), y / (3 * a))
}

@Suite struct BestGolfTests {
    let course: Course
    init() throws { course = try Course(geoJSON: Data(contentsOf: bestGolfFile)) }

    @Test func scorecard() {
        #expect(course.holes.map(\.number) == Array(1...18))
        #expect(course.holes.prefix(9).map(\.par).reduce(0, +) == 37)
        #expect(course.holes.suffix(9).map(\.par).reduce(0, +) == 35)
        #expect(course.holes.map(\.strokeIndex).sorted() == Array(1...18))
        #expect(course.holes[17].par == 4)
        #expect(course.holes.compactMap { $0.lengths[.yellow] }.reduce(0, +) == 5817)
        #expect(course.holes.compactMap { $0.lengths[.blue] }.reduce(0, +) == 5351)
        #expect(course.holes[14].lengths[.blue] == 322)
    }

    /// Totaal vanaf geel, par en aantal teekleuren volgens de scorekaart.
    @Test(arguments: [
        ("best-golf", 5817, 72, 5), ("the-duke", 5466, 72, 5), ("haverleij", 5672, 72, 5),
        ("loonsche-duynen", 5931, 72, 5), ("bonte-bij", 2170, 54, 2),
    ])
    func everyCourse(id: String, yellow: Int, par: Int, tees: Int) throws {
        let course = try Course(geoJSON: Data(contentsOf: courseFolder.appending(path: "\(id).geojson")))
        #expect(course.id == id)
        #expect(course.holes.compactMap { $0.lengths[.yellow] }.reduce(0, +) == yellow)
        #expect(course.holes.map(\.par).reduce(0, +) == par)
        #expect(course.holes.map(\.strokeIndex).sorted() == Array(1...18))
        #expect(course.tees.count == tees)
        #expect(course.isPlayedTwice == (id == "bonte-bij"))
        #expect(Set(course.hazards.map(\.outline)).count == course.hazards.count)
        // Een hole die in de kaartgegevens andersom is getekend, krijgt de green van een andere hole.
        #expect(Set(course.holes.map(\.green)).count == (course.isPlayedTwice ? 9 : 18))
        for hole in course.holes {
            #expect(hole.tees.count == tees, "hole \(hole.number)")
            #expect(hole.green.first != hole.green.last, "hole \(hole.number)")
            // Vanaf elke tee en elk punt van de speellijn moet het scherm bruikbare getallen krijgen.
            for place in Array(hole.tees.values) + hole.line {
                let d = greenDistances(from: place, green: hole.green)
                if let front = d.front, let back = d.back { #expect(front <= d.middle && d.middle <= back, "hole \(hole.number)") }
                #expect(playDirection(from: place, hole: hole).isFinite)
                #expect(hazardsAhead(from: place, hole: hole).allSatisfy { 0 <= $0.near && $0.near <= $0.far }, "hole \(hole.number)")
                for mark in distanceMarks(from: place, hole: hole) + [30, 250].map({ distanceMark($0, from: place, hole: hole) }) {
                    #expect(mark.arc.allSatisfy { abs(distance(place, $0) - Double(mark.meters)) < 1 }, "hole \(hole.number)")
                }
            }
            let green = areaAndCenter(hole.green)
            #expect((150...1200).contains(green.area), "hole \(hole.number)")
            for (tee, position) in hole.tees {
                let p = meters(position)
                let straight = hypot(p.x - green.x, p.y - green.y)
                #expect(straight <= Double(hole.lengths[tee]!) + 25, "hole \(hole.number) \(tee)")
            }
        }
    }

    @Test func blueTeeOfHole15() throws {
        let hole = course.holes[14]
        let d = greenDistances(from: try #require(hole.tees[.blue]), green: hole.green)
        #expect((317...327).contains(d.middle))
        let front = try #require(d.front), back = try #require(d.back)
        #expect(front < d.middle && d.middle < back)
    }

    @Test(arguments: ["green", "hole"]) func missingShapeIsAnError(kind: String) throws {
        var json = try JSONSerialization.jsonObject(with: Data(contentsOf: bestGolfFile)) as! [String: Any]
        var features = json["features"] as! [[String: Any]]
        features.remove(at: features.firstIndex { ($0["properties"] as! [String: Any])["kind"] as! String == kind }!)
        json["features"] = features
        let data = try JSONSerialization.data(withJSONObject: json)
        #expect(throws: CourseError.self) { try Course(geoJSON: data) }
    }
}
