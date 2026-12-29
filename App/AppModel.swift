import Foundation
import GolfCore
import Observation

@MainActor @Observable
final class AppModel {
    let courses: [Course]
    let location = LocationSource()
    let weather = Weather()

    /// Het holescherm staat open. Zonder dit staat een lopende ronde klaar op het beginscherm.
    var isPlaying: Bool {
        // Het holescherm begint altijd bij de hole, ook als je de kaart eerder had verschoven.
        didSet { following = true }
    }
    var round: Round? { didSet { save(round, "round") } }
    var history: [Round] { didSet { save(history, "history") } }
    /// Voorkeur voor de volgende ronde.
    var tee: Tee { didSet { UserDefaults.standard.set(tee.rawValue, forKey: "tee") } }
    /// Slagafstand per korte clubnaam.
    var clubMeters: [String: Int] { didSet { save(clubMeters, "clubs") } }
    /// Clubs in de tas. Alleen die doen mee op de kaart en in het advies.
    var bag: Bag { didSet { save(bag, "bag") } }
    /// Een lopende ronde telt meteen met de nieuwe handicap. Eerdere rondes houden hun punten.
    var player: Player {
        didSet {
            save(player, "player")
            round?.player = player
        }
    }
    /// Medespelers van eerdere rondes, om weer aan te vinken.
    var partners: [Partner] { didSet { save(partners, "partners") } }
    /// Per baan en hole, zie `noteKey`.
    private var notes: [String: String] { didSet { save(notes, "notes") } }
    /// Banen die bovenaan het beginscherm staan.
    private(set) var pinned: [String] { didSet { save(pinned, "pinned") } }
    /// Korte naam van de club waarvan het bereik op de kaart staat.
    var club: String?
    var target: Coordinate?
    /// Met een dubbeltik vastgezet: hier staat de speler, wat de GPS ook zegt.
    private(set) var spot: Coordinate?
    var following = true
    /// Alleen de green in beeld.
    var closeUp = false
    /// Waar de vlag vandaag staat, per hole van deze ronde.
    private var flags: [Int: Coordinate] { didSet { save(flags, "flags") } }
    private(set) var now = Date()
    /// De speler staat bij de volgende tee: vraag of hij verder wil.
    private(set) var asksForNextHole = false
    @ObservationIgnored private var wasAtGreen = false
    /// Holes waar de speler niet verder wilde: daar vraagt de app het niet nog een keer.
    @ObservationIgnored private var stays: Set<Int> = []

    init() {
        // De baanbestanden zitten in de app en zijn getest: zonder die bestanden is er geen app.
        courses = ["best-golf", "the-duke", "haverleij", "loonsche-duynen", "bonte-bij"].map {
            try! Course(geoJSON: Data(contentsOf: Bundle.main.url(forResource: $0, withExtension: "geojson")!))
        }
        tee = UserDefaults.standard.string(forKey: "tee").flatMap(Tee.init(rawValue:)) ?? .yellow
        let round: Round? = Self.load("round")
        self.round = round
        // Midden in een ronde ga je direct verder op de hole.
        isPlaying = round != nil
        history = Self.load("history") ?? []
        pinned = Self.load("pinned") ?? []
        player = Self.load("player") ?? Player()
        partners = Self.load("partners") ?? []
        notes = Self.load("notes") ?? [:]
        flags = Self.load("flags") ?? [:]
        let clubMeters: [String: Int] = Self.load("clubs") ?? [:]
        self.clubMeters = clubMeters
        // Wie al afstanden had ingevuld, begint met die clubs en de putter in de tas.
        bag = Self.load("bag") ?? Bag(["P"] + ClubList.all.map(\.short).filter { clubMeters[$0] != nil })
        #if DEBUG
        loadDemo()
        #endif
    }

    func start(_ loop: Loop, isFull: Bool = false, on course: Course, with partners: [Partner] = []) {
        finish()
        stays = []
        let partners = partners.map { partner in
            var partner = partner
            partner.tee = tee(partner.tee, on: course)
            return partner
        }
        show { $0 = Round(course: course.id, loop: loop, isFull: isFull, tee: tee(on: course), player: player, partners: partners, on: now) }
        isPlaying = true
    }

    func course(of round: Round?) -> Course { courses.first { $0.id == round?.course } ?? courses[0] }

    func togglePin(_ course: Course) {
        if pinned.contains(course.id) { pinned.removeAll { $0 == course.id } } else { pinned.append(course.id) }
    }

    var pinnedCourses: [Course] { pinned.compactMap { id in courses.first { $0.id == id } } }
    var otherCourses: [Course] { courses.filter { !pinned.contains($0.id) } }

    /// De voorkeurstee, of geel op een baan die deze kleur niet heeft.
    func tee(on course: Course) -> Tee { tee(tee, on: course) }
    func tee(_ tee: Tee, on course: Course) -> Tee { course.tees.contains(tee) ? tee : .yellow }

    /// Notitie bij de hole van de lopende ronde. Leeg: geen notitie.
    var note: String {
        get { noteKey.flatMap { notes[$0] } ?? "" }
        set {
            let text = newValue.trimmingCharacters(in: .whitespacesAndNewlines)
            if let noteKey { notes[noteKey] = text.isEmpty ? nil : text }
        }
    }

    /// `nil`: de speler heeft de vlag niet verplaatst, dan staat hij in het midden van de green.
    var flag: Coordinate? {
        get { round.flatMap { flags[$0.hole] } }
        set { if let round { flags[round.hole] = newValue } }
    }

    private var noteKey: String? {
        // Bij een tweede keer rond is het dezelfde hole.
        round.map { "\(course.id)/\(course.isPlayedTwice ? ($0.hole - 1) % 9 + 1 : $0.hole)" }
    }

    /// Wijzigt de ronde en toont de hole van die ronde opnieuw.
    func show(_ change: (inout Round?) -> Void) {
        change(&round)
        target = nil
        spot = nil
        club = nil
        following = true
        closeUp = false
        wasAtGreen = false
        asksForNextHole = false
    }

    func stay() {
        if let round { stays.insert(round.hole) }
        asksForNextHole = false
    }

    /// Vraagt pas bij de volgende tee, en alleen als deze hole gespeeld lijkt: de speler was op de green of heeft slagen ingevuld.
    /// Alleen de green is niet genoeg, want met de telefoon in je zak meet de app niet.
    private func lookForNextTee() {
        guard isPlaying, spot == nil, let round, let hole, let next = round.nextHole, !stays.contains(round.hole),
              let tee = course.holes[next - 1].tees[round.tee]
        else { return asksForNextHole = false }
        let place: Coordinate
        switch reading {
        case .good(let p), .approximate(let p, _): place = p
        default: return
        }
        if isAtGreen(place, of: hole) { wasAtGreen = true }
        asksForNextHole = (wasAtGreen || !round.playedHoles.isDisjoint(with: [round.hole])) && isAtNextTee(place, tee, from: hole)
    }

    func lock(at place: Coordinate) {
        spot = place
        following = true
    }

    func unlock() {
        spot = nil
        following = true
    }

    func resetGPS() {
        unlock()
        location.restart()
    }

    /// Bewaart de ronde bij de eerdere rondes. Zonder slagen valt er niets te bewaren.
    func finish() {
        if let round, !round.playedHoles.isEmpty { history.insert(round, at: 0) }
        discard()
    }

    /// Gooit de lopende ronde weg, ook de slagen.
    func discard() {
        show { $0 = nil }
        flags = [:]
        isPlaying = false
    }

    func tick() {
        now = Date()
        if let round, !round.isCurrent(on: now, calendar: .current) { finish() }
        lookForNextTee()
    }

    /// De baan van de lopende ronde.
    var course: Course { course(of: round) }
    var hole: Hole? { round.map { course.holes[$0.hole - 1] } }
    /// Clubs met een bruikbare afstand, van ver naar dichtbij.
    var clubs: [Club] {
        ClubList.all.compactMap { club in
            clubMeters[club.short].flatMap { bag.clubs.contains(club.short) && (1...400).contains($0) ? Club(name: club.short, meters: $0) : nil }
        }
        .sorted { $0.meters > $1.meters }
    }
    var reading: Reading { spot.map(Reading.good) ?? GolfCore.reading(fix: location.fix, now: now, course: course) }

    private func save(_ value: some Encodable, _ key: String) {
        UserDefaults.standard.set(try? JSONEncoder().encode(value), forKey: key)
    }

    private static func load<T: Decodable>(_ key: String) -> T? {
        guard let data = UserDefaults.standard.data(forKey: key) else { return nil }
        do {
            return try JSONDecoder().decode(T?.self, from: data)
        } catch {
            // Onleesbaar na een update: bewaar het origineel voordat het overschreven wordt.
            UserDefaults.standard.set(data, forKey: key + ".unreadable")
            return nil
        }
    }

    #if DEBUG
    /// Beginstand voor de schermafbeeldingen in app.yml: `-demoHole 6`.
    private func loadDemo() {
        let last = UserDefaults.standard.integer(forKey: "demoHole")
        guard last > 0 else { return }
        let played = courses.first { $0.id == UserDefaults.standard.string(forKey: "demoCourse") } ?? courses[0]
        player.handicap = 18.4
        let mates = UserDefaults.standard.bool(forKey: "demoPartners")
        partners = mates ? [Partner(name: "Jan", tee: .yellow, player: player), Partner(name: "Eva", tee: .red), Partner(name: "Christiaan", tee: .white, player: player)] : []
        var demo = Round(course: played.id, loop: last > 9 ? .b : .a, tee: tee(on: played), player: player, partners: partners, on: now)
        for number in demo.loop.holes where number <= last {
            demo.select(hole: number)
            for seat in 0...partners.count {
                let count = played.holes[number - 1].par + (number + seat) % 3 - (number == last ? 2 : 0)
                for stroke in 1...count {
                    let kind: StrokeKind
                    if number == last {
                        kind = stroke == 2 ? .penalty : .plain
                    } else if stroke > count - 2 {
                        kind = .putt
                    } else {
                        kind = stroke == count - 2 && stroke > 1 ? .chip : .plain
                    }
                    demo.addStroke(kind, for: seat)
                }
            }
        }
        history = [demo]
        round = UserDefaults.standard.bool(forKey: "demoStart") ? nil : demo
        isPlaying = round != nil
        closeUp = UserDefaults.standard.bool(forKey: "demoGreen")
        // Alleen voor de schermafbeeldingen: verzonnen afstanden.
        clubMeters = ["D": 200, "3w": 180, "5h": 160, "6i": 140, "7i": 130, "8i": 120, "9i": 110, "PW": 95, "SW": 70]
        bag = Bag(["P"] + clubMeters.keys)
        club = UserDefaults.standard.string(forKey: "demoClub")
        note = mates ? "Links houden, rechts staat water" : ""
        // Het plaatje om te delen, zodat het bij de schermafbeeldingen komt.
        Task { try? SharedCard(round: demo, course: played).png()?.write(to: URL(filePath: "/tmp/pintracer-\(mates ? "deelgroep" : "deel").png")) }
        if UserDefaults.standard.bool(forKey: "demoReset") {
            Task {
                try? await Task.sleep(for: .seconds(4))
                resetGPS()
            }
        }
        if UserDefaults.standard.bool(forKey: "demoNext") {
            Task {
                try? await Task.sleep(for: .seconds(2))
                show { $0?.forward() }
                target = hole?.hazards.first?.outline.first
            }
        }
    }
    #endif
}

extension Tee {
    var label: String {
        switch self {
        case .white: "Wit"
        case .yellow: "Geel"
        case .blue: "Blauw"
        case .red: "Rood"
        case .orange: "Oranje"
        }
    }
}

extension Course {
    func label(_ loop: Loop) -> String {
        if id == "best-golf" { return loop == .a ? "Lus A" : "Lus B" }
        if ["haverleij", "loonsche-duynen"].contains(id) { return loop == .a ? "Gele lus" : "Rode lus" }
        if isPlayedTwice { return loop == .a ? "Eerste keer rond" : "Tweede keer rond" }
        return loop == .a ? "Eerste 9" : "Tweede 9"
    }

    func label(_ round: Round) -> String { round.isFull ? "18 holes" : label(round.loop) }
}

/// "1 punt" of "17 punten".
func pointsText(_ points: Int) -> String { points == 1 ? "1 punt" : "\(points) punten" }

extension Round {
    /// De ronde per speler, jijzelf eerst.
    var seats: [Round] { (0...partners.count).map(round(of:)) }
    var names: [String] { ["Ik"] + partners.map(\.name) }

    /// Lussen met slagen, en tijdens het spelen ook de lus waar je nu bent.
    func loops(withCurrent: Bool = false) -> [Loop] {
        [.a, .b].filter { loop in isFull || (withCurrent && loop == self.loop) || playedHoles.contains { loop.holes.contains($0) } }
    }

    /// Regels onder de scorekaart, met een waarde per speler.
    func totals(on course: Course) -> [(title: String, values: [String])] {
        let points = seats.map { $0.points(on: course) }
        return [
            ("Slagen", seats.map { $0.strokes.isEmpty ? "–" : "\($0.score(on: course).strokes)" }),
            ("T.o.v. par", seats.map { $0.strokes.isEmpty ? "–" : $0.score(on: course).toParText }),
        ] + (points.contains { $0 != nil } ? [("Punten", points.map { $0.map { "\($0)" } ?? "–" })] : [])
    }
}

/// Strafslagen, chips en putts, met een waarde per speler. Alleen de soorten die iemand heeft geteld.
func kindTotals(_ seats: [Round]) -> [(title: String, values: [String])] {
    let kinds: [(title: String, kind: StrokeKind)] = [("Strafslagen", .penalty), ("Chips", .chip), ("Putts", .putt)]
    return kinds.filter { item in seats.contains { $0.count(item.kind) > 0 } }
        .map { item in (title: item.title, values: seats.map { "\($0.count(item.kind))" }) }
}

extension Score {
    /// "+4", "-1" of "par".
    var toParText: String {
        toPar == 0 ? "par" : toPar.formatted(.number.sign(strategy: .always()))
    }
}
