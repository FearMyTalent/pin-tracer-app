import GolfCore
import SwiftUI

struct HoleScreen: View {
    @Environment(AppModel.self) private var model
    @Environment(\.openURL) private var openURL
    @State private var showsCard = UserDefaults.standard.bool(forKey: "demoCard")
    @State private var editsClubs = UserDefaults.standard.bool(forKey: "demoClubs")
    @State private var showsInfo = UserDefaults.standard.bool(forKey: "demoInfo")
    @AppStorage("showsBunkers") private var showsBunkers = true
    @AppStorage("showsWater") private var showsWater = true
    @AppStorage("showsLines") private var showsLines = true
    @AppStorage("showsHazards") private var showsHazards = false
    @AppStorage("showsClubs") private var showsClubs = true
    @AppStorage("showsWind") private var showsWind = true
    @AppStorage("showsCaddie") private var showsCaddie = true
    @AppStorage("showsSlope") private var showsSlope = true
    @AppStorage("showsPenalties") private var showsPenalties = true
    @AppStorage("showsPutts") private var showsPutts = false
    @AppStorage("measuresShots") private var measuresShots = false
    /// De clublijst op de kaart is uitgeklapt. Bij elke hole begint hij weer dicht.
    @State private var opensClubs = UserDefaults.standard.bool(forKey: "demoOpenClubs")
    /// Alleen het getal, de slagen en de scorekaart.
    @AppStorage("showsSimple") private var showsSimple = false
    /// Op het eenvoudige scherm: de kaart staat open.
    @State private var opensMap = false
    /// Voor wie plus en min tellen: 0 ben je zelf, daarna de medespelers.
    @State private var seat = 0
    @State private var editsNote = false
    @State private var draft = ""
    /// De lijst met alle holes staat open, links van dit scherm.
    @State private var opensHoles = false
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    let round: Round

    private var isSimple: Bool { showsSimple && !opensMap }
    private var slide: Animation? { reduceMotion ? nil : .snappy(duration: 0.3) }

    var body: some View {
        if let hole = model.hole, let tee = hole.tees[round.tee] {
            // Alleen opzij schuiven: de kaart houdt zijn maat en hoeft niet opnieuw te tekenen.
            screen(hole, tee)
                .accessibilityHidden(opensHoles)
                .overlay {
                    if opensHoles {
                        Color.black.opacity(0.35).ignoresSafeArea()
                            .onTapGesture { closeHoles() }
                            .gesture(DragGesture(minimumDistance: 20).onEnded { _ in closeHoles() })
                            .accessibilityElement()
                            .accessibilityLabel("Sluit de lijst")
                            .accessibilityAddTraits(.isButton)
                    }
                }
                .offset(x: opensHoles ? HoleDrawer.width : 0)
                .background(alignment: .leading) {
                    if opensHoles {
                        HoleDrawer(round: round) { number in
                            closeHoles()
                            if number != round.hole { model.show { $0?.select(hole: number) } }
                        }
                    }
                }
                .symbolEffectsRemoved(reduceMotion)
        }
    }

    private func closeHoles() { withAnimation(slide) { opensHoles = false } }

    private func screen(_ hole: Hole, _ tee: Coordinate) -> some View {
        let wind = showsWind && showsClubs ? model.weather.wind(on: model.course, now: model.now) : nil
        let state = Display(model: model, hole: hole, tee: tee, wind: wind, isCaddie: showsCaddie), advice = showsClubs ? state.advice : nil
        return VStack(spacing: 0) {
            if isSimple {
                simpleHeader(hole)
                bigNumber(state)
            } else {
                map(hole, tee, state, advice)
                    .overlay(alignment: .top) { header(hole) }
                    .padding(.bottom, -HoleMap.panelOverlap)
                    // Een kaart die net opengaat, heeft nog geen beeld van de hole.
                    .onAppear { model.following = true }
            }
            VStack(spacing: 10) {
                if model.asksForNextHole, let next = round.nextHole { nextHoleBar(next) }
                if isSimple {
                    mapButton
                } else {
                    if !model.note.isEmpty { noteLine }
                    distances(state, hole, advice)
                    // Ook zonder actuele plek: als de regel verdwijnt, verspringt de kaart.
                    Group {
                        if let reason = advice.flatMap(reasonText) {
                            reasonLine(reason, wind, state.aim)
                        } else if let wind {
                            windLine(wind, state.aim, state.toGo)
                        }
                    }
                    .compositingGroup()
                    .opacity(state.isStale ? 0.4 : 1)
                }
                if !round.partners.isEmpty { seatPicker }
                strokeCounter(hole)
                if showsPenalties || showsPutts { kindButtons }
                navigation
            }
            .padding(.horizontal, isSimple ? 12 : 16)
            .padding(.top, isSimple ? 12 : 14)
            .padding(.bottom, isSimple ? 8 : 0)
            .modifier(HoleSwipe(canGoBack: round.canGoBack, canGoForward: round.canGoForward) { forward in
                if forward { model.show { $0?.forward() } } else { model.show { $0?.back() } }
            })
            .onCream()
            .background {
                if isSimple {
                    RoundedRectangle(cornerRadius: 28).fill(Color.cream)
                } else {
                    UnevenRoundedRectangle(topLeadingRadius: 28, topTrailingRadius: 28).fill(Color.cream).ignoresSafeArea()
                }
            }
            .padding(.horizontal, isSimple ? 10 : 0)
            // Het paneel gaat voor op de kaart. Anders krijgt het de helft van het scherm en krimpt de tekst.
            .layoutPriority(1)
        }
        .foregroundStyle(Color.cream)
        .background { ForestBackground() }
        // Groter past niet naast elkaar; de belangrijkste getallen zijn al groot.
        .dynamicTypeSize(...DynamicTypeSize.xLarge)
        .onChange(of: round.hole) {
            opensMap = false
            opensClubs = false
            seat = 0
        }
        .task(id: round.course) {
            while !Task.isCancelled {
                if showsWind && showsClubs { await model.weather.refresh(for: model.course) }
                try? await Task.sleep(for: .seconds(10))
            }
        }
        .alert("Notitie bij hole \(hole.number)", isPresented: $editsNote) {
            TextField("Bijvoorbeeld: links houden", text: $draft)
            Button("Annuleer", role: .cancel) {}
            Button("Bewaar") { model.note = draft }
        }
        .onChange(of: showsSimple) { opensMap = false }
        .sheet(isPresented: $showsInfo) { InfoScreen() }
        .sheet(isPresented: $showsCard) { CardSheet(round: round) }
        .sheet(isPresented: $editsClubs) {
            NavigationStack {
                ClubList().toolbar {
                    ToolbarItem(placement: .cancellationAction) { BarButton(title: "Sluit") { editsClubs = false } }
                }
            }
        }
    }

    private var homeButton: some View {
        Button { model.isPlaying = false } label: { roundIcon("house.fill") }
            .accessibilityLabel("Naar het beginscherm")
    }

    private var infoButton: some View {
        Button { showsInfo = true } label: { roundIcon("info") }
            .accessibilityLabel("Info en instellingen")
    }

    private func holeBadge(_ hole: Hole) -> some View {
        Text("\(hole.number)")
            .font(.title.bold())
            .foregroundStyle(Color.forest)
            .frame(width: 48, height: 40)
            .background(Color.gold, in: .rect(cornerRadius: 12))
            .accessibilityLabel("Hole \(hole.number)")
    }

    private func simpleHeader(_ hole: Hole) -> some View {
        HStack {
            homeButton
            HStack(spacing: 12) {
                holeBadge(hole)
                Text("Par \(hole.par)").font(.title2.bold())
            }
            .frame(maxWidth: .infinity)
            infoButton
        }
        .padding(.horizontal, 10)
        .padding(.bottom, 8)
    }

    /// De afstand tot het midden van de green, zo breed als het scherm toelaat.
    private func bigNumber(_ state: Display) -> some View {
        VStack(spacing: 0) {
            VStack(spacing: 0) {
                Text("\(state.toGo)")
                    .font(.system(size: 260, weight: .bold, design: .rounded))
                    .monospacedDigit()
                    .lineLimit(1)
                    .minimumScaleFactor(0.3)
                HStack(spacing: 14) {
                    Rectangle().fill(Color.gold).frame(height: 3)
                    Text("meter").font(.title.bold()).foregroundStyle(Color.photoGold)
                    Rectangle().fill(Color.gold).frame(height: 3)
                }
                .padding(.horizontal, 28)
            }
            .opacity(state.isStale ? 0.4 : 1)
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .accessibilityElement(children: .ignore)
            .accessibilityLabel("\(state.toFlag == nil ? "Midden green" : "Vlag") \(state.toGo) meter")
            shotBar(on: state.hole).padding(.bottom, 8)
            // Houdt altijd plek, anders verspringt het getal.
            noticeBar(state.notice ?? " ", state).opacity(state.notice == nil ? 0 : 1).accessibilityHidden(state.notice == nil)
        }
        .padding(.horizontal)
        .padding(.bottom, 10)
    }

    private var mapButton: some View {
        Button { opensMap = true } label: {
            Label("Kaart", systemImage: "map.fill")
                .font(.title3.bold())
                .foregroundStyle(Color.cream)
                .frame(maxWidth: .infinity, minHeight: 56)
                .background(Color.pine, in: .rect(cornerRadius: 22))
        }
    }

    private func header(_ hole: Hole) -> some View {
        Button { withAnimation(slide) { opensHoles = true } } label: {
            HStack(spacing: 12) {
                holeBadge(hole)
                VStack(alignment: .leading, spacing: 0) {
                    Text("Par \(hole.par)  ·  SI \(hole.strokeIndex)").font(.headline)
                    HStack(spacing: 6) {
                        Circle().fill(round.tee.color).frame(width: 10, height: 10)
                        Text("\(hole.lengths[round.tee].map { "\($0) m" } ?? "–") vanaf \(round.tee.label.lowercased())")
                    }
                    .font(.subheadline.weight(.medium))
                }
                .lineLimit(1)
                .minimumScaleFactor(0.7)
                Spacer(minLength: 0)
                Image(systemName: "list.number").font(.title3.bold()).frame(width: 40, height: 48).accessibilityHidden(true)
            }
            .padding(.horizontal, 8)
            .frame(height: 56)
            .background(Color.overPhoto, in: .rect(cornerRadius: 18))
        }
        .accessibilityHint("Toont alle holes")
        .padding(.horizontal, 10)
    }

    private func roundIcon(_ symbol: String) -> some View {
        Image(systemName: symbol)
            .font(.title3.bold())
            .frame(width: 48, height: 48)
            .background(Color.overPhoto, in: .circle)
    }

    private func pill(_ title: String, _ symbol: String) -> some View {
        Label(title, systemImage: symbol)
            .font(.subheadline.bold())
            .lineLimit(1)
            .padding(.horizontal, 14)
            .frame(minHeight: 48)
            .background(Color.overPhoto, in: .capsule)
    }

    private func map(_ hole: Hole, _ tee: Coordinate, _ state: Display, _ advice: Advice?) -> some View {
        @Bindable var model = model
        // Net als clubadvies mag de helling niet zomaar bij een wedstrijd.
        let showsSlope = showsSlope && showsClubs && model.closeUp && HoleMap.slopeFile(model.course, hole) != nil
        return HoleMap(
            course: model.course, hole: hole, tee: tee,
            hazards: model.course.hazards.filter { $0.kind == .water ? showsWater : showsBunkers }, showsLines: showsLines,
            position: state.origin, isStale: state.isStale, target: model.target,
            club: showsClubs ? model.clubs.first { $0.name == model.club } : nil, closeUp: model.closeUp,
            showsSlope: showsSlope, flag: model.flag,
            isLocked: model.spot != nil, hasShotBar: measuresShots, following: $model.following,
            onTap: { model.target = $0 }, onDoubleTap: { model.lock(at: $0) }, onFlag: { model.flag = $0 }
        )
        .ignoresSafeArea(edges: .top)
        .overlay {
            VStack(alignment: .trailing, spacing: 10) {
                HStack(alignment: .top) {
                    VStack(alignment: .leading, spacing: 10) {
                        if showsSimple {
                            Button { opensMap = false } label: { pill("Groot getal", "chevron.left") }
                        }
                        if let target = model.target {
                            Button { model.target = nil } label: {
                                Label("\(Int(distance(state.origin, target).rounded())) m", systemImage: "xmark")
                                    .font(.title2.bold())
                                    .padding(.horizontal, 14)
                                    .frame(minHeight: 48)
                                    .background(Color.overPhoto, in: .capsule)
                                    .opacity(state.isStale ? 0.4 : 1)
                            }
                            .accessibilityHint("Verwijdert de meting")
                        }
                    }
                    Spacer()
                    if showsClubs {
                        VStack(spacing: 6) {
                            Button { withAnimation { opensClubs.toggle() } } label: {
                                Image("club").resizable().scaledToFit().frame(width: 36, height: 36)
                                    .foregroundStyle(opensClubs ? Color.forest : Color.cream)
                                    .frame(width: 54, height: 48)
                                    .background(opensClubs ? Color.cream : Color.overPhoto, in: .rect(cornerRadius: 12))
                            }
                            .accessibilityLabel(opensClubs ? "Clublijst inklappen" : "Clublijst uitklappen")
                            if opensClubs { clubStrip(advice: advice?.club).transition(.opacity) }
                        }
                    }
                }
                .frame(maxHeight: .infinity, alignment: .top)
                // Boven de knoppen, zodat die blijven staan als er een melding bij komt.
                if let notice = state.notice { noticeBar(notice, state) }
                shotBar(on: hole)
                HStack {
                    if showsSlope { slopeLegend }
                    Spacer(minLength: 0)
                    if !model.following {
                        Button { model.following = true } label: { roundIcon("location.fill") }
                            .accessibilityLabel("Terug naar de hole")
                    }
                    Button {
                        model.closeUp.toggle()
                        model.following = true
                    } label: {
                        pill(
                            model.closeUp ? "Hele hole" : "Green",
                            model.closeUp ? "arrow.down.right.and.arrow.up.left" : "flag.fill")
                    }
                    MoreMenu { choice in
                        switch choice {
                        case .home: model.isPlaying = false
                        case .card: showsCard = true
                        case .note: editNote()
                        case .gps: model.resetGPS()
                        case .info: showsInfo = true
                        }
                    }
                    .equatable()
                }
            }
            .padding(.horizontal, 10)
            .padding(.top, HoleMap.headerHeight)
            .padding(.bottom, HoleMap.panelOverlap + 12)
        }
    }

    /// Een kleur per graad, gelijk aan tools/fetch_slopes.py.
    private static let slopeColors: [Color] = [0x2F6B52, 0x8FA574, 0xE9CB80, 0xC98B3C, 0x9C4A22].map { (hex: Int) -> Color in
        let red = Double(hex >> 16), green = Double((hex >> 8) & 255), blue = Double(hex & 255)
        return Color(red: red / 255, green: green / 255, blue: blue / 255)
    }

    private var slopeLegend: some View {
        HStack(spacing: 6) {
            Text("Vlak")
            HStack(spacing: 1) {
                // Met de knop voor je plek erbij is er minder ruimte.
                ForEach(Self.slopeColors, id: \.self) { $0.frame(width: model.following ? 14 : 6, height: 14) }
            }
            Text("Steil")
        }
        .font(.subheadline.bold())
        .fixedSize()
        .padding(.horizontal, 10)
        .frame(minHeight: 48)
        .background(Color.overPhoto, in: .capsule)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("Helling: donkergroen is vlak, goud is steiler, roestbruin is het steilst")
    }

    /// Knoppen per club. Geel is het advies tot de vlag, blauw de gekozen club.
    private func clubStrip(advice: Club?) -> some View {
        ScrollViewReader { scroller in
            ScrollView(showsIndicators: false) {
                VStack(spacing: 6) {
                    ForEach(model.clubs, id: \.name) { club in
                        let isChosen = club.name == model.club, isAdvice = club == advice
                        Button { model.club = isChosen ? nil : club.name } label: {
                            VStack(spacing: 0) {
                                Text(club.name).font(.headline)
                                Text("\(club.meters)").font(.caption.bold()).monospacedDigit()
                            }
                            .frame(width: 54, height: 44)
                            .foregroundStyle(isChosen || isAdvice ? Color.forest : Color.cream)
                            .background(isChosen ? Color.cream : isAdvice ? Color.photoGold : Color.overPhoto, in: .rect(cornerRadius: 12))
                        }
                        .accessibilityLabel("\(club.name), \(club.meters) meter\(isAdvice ? ", advies" : "")")
                        .accessibilityAddTraits(isChosen ? .isSelected : [])
                    }
                    Button { editsClubs = true } label: {
                        Text("Clubs").font(.subheadline.bold())
                            .frame(width: 54, height: 44)
                            .background(Color.overPhoto, in: .rect(cornerRadius: 12))
                    }
                    .accessibilityHint("Vul in hoe ver je elke club slaat")
                }
            }
            .frame(width: 54)
            .onChange(of: advice?.name, initial: true) { _, name in
                if let name { scroller.scrollTo(name, anchor: .center) }
            }
        }
    }

    private func noticeBar(_ text: String, _ state: Display) -> some View {
        HStack {
            if model.spot != nil {
                Image(systemName: "lock.fill")
            } else if model.location.isRestarting {
                Image(systemName: "arrow.clockwise").symbolEffect(.rotate, options: .nonRepeating, isActive: true)
            }
            Text(text)
            if model.spot != nil {
                Button("Losmaken") { model.unlock() }.bold().underline().frame(minHeight: 44)
            } else if state.needsSettings {
                Button("Instellingen") { openURL(URL(string: UIApplication.openSettingsURLString)!) }
                    .bold()
                    .underline()
                    .frame(minHeight: 44)
            }
        }
        .font(.subheadline.weight(.medium))
        .padding(.horizontal, 14)
        .frame(minHeight: 36)
        .foregroundStyle(model.spot == nil ? Color.cream : Color.forest)
        .background(model.spot == nil ? Color.overPhoto : Color.photoGold, in: .capsule)
        .frame(maxWidth: .infinity)
    }

    /// Na een slag van jezelf: hoe ver de vorige ging, en met welke club je nu slaat.
    @ViewBuilder private func shotBar(on hole: Hole) -> some View {
        let count = round.strokes[round.hole] ?? 0, mark = round.lastMark
        if measuresShots, seat == 0, count > 0, mark != nil || model.waitsSince != nil || model.missedPlace {
            HStack {
                Group {
                    if model.waitsSince != nil {
                        Text("Slag \(count): zoekt gps")
                    } else if model.missedPlace {
                        Text("Slag \(count) niet gemeten: \(model.reading == .away ? "niet op de baan" : "geen goede gps")")
                    } else if let shot = round.lastShot {
                        let meters = Text("\(shot.meters) m").font(.title3.bold())
                        if Learned.counts(shot, filledIn: model.clubMeters[shot.club]) {
                            Text("Vorige slag \(meters) met \(shot.club)")
                        } else {
                            Text("Vorige slag \(meters), telt niet mee")
                        }
                    } else {
                        Text("Slag \(count)")
                    }
                }
                .monospacedDigit()
                .lineLimit(1)
                .minimumScaleFactor(0.7)
                Spacer(minLength: 8)
                // Op de green sla je geen afstand meer.
                if let mark, round.lastStrokeIsPlain, !contains(hole.green, mark.place) {
                    ClubPicker(clubs: model.bagClubs, club: mark.club) { model.round?.chooseClub($0) }
                        .equatable()
                }
            }
            .font(.callout.weight(.medium))
            .padding(.leading, 18)
            .padding(.trailing, 5)
            .frame(minHeight: 54)
            .background(Color.overPhoto, in: .capsule)
        }
    }

    private func distances(_ state: Display, _ hole: Hole, _ advice: Advice?) -> some View {
        func text(_ meters: Int?) -> String { meters.map { "\($0)" } ?? "–" }
        let front = text(state.green.front), middle = text(state.green.middle), back = text(state.green.back)
        let toGo = text(state.toGo), title = state.toFlag == nil ? "Midden green" : "Vlag"
        return VStack(spacing: 0) {
            Text(title).font(.subheadline.weight(.medium)).foregroundStyle(Color.caption)
            Text(toGo).font(.system(size: 80, weight: .bold, design: .rounded)).frame(height: 82)
            if state.toFlag == nil {
                Text("Voor \(Text(front).bold())   Achter \(Text(back).bold())").font(.callout)
            } else {
                Text("Voor \(Text(front).bold())  Midden \(Text(middle).bold())  Achter \(Text(back).bold())").font(.callout)
            }
        }
        .monospacedDigit()
        .frame(maxWidth: .infinity)
        .padding(.top, 4)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("\(title) \(toGo) meter, voor \(front), achter \(back)")
        .overlay(alignment: .leading) {
            if showsHazards {
                VStack(alignment: .leading, spacing: 4) {
                    ForEach(Array(hazardsAhead(from: state.origin, hole: hole).enumerated()), id: \.offset) { _, hazard in
                        let isWater = hazard.kind == .water, name = isWater ? "Water" : "Bunker"
                        HStack(spacing: 6) {
                            Image(systemName: isWater ? "drop.circle.fill" : "b.circle.fill")
                                .symbolRenderingMode(.palette)
                                .foregroundStyle(isWater ? Color.white : Color.forest, isWater ? Color.blue : Color.gold)
                            Text("\(hazard.near)–\(hazard.far)").bold()
                        }
                        .accessibilityElement(children: .ignore)
                        .accessibilityLabel("\(name), \(hazard.near) tot \(hazard.far) meter")
                    }
                }
                .font(.subheadline.weight(.medium))
                .monospacedDigit()
            }
        }
        .overlay(alignment: .trailing) {
            if let advice {
                let club = advice.club, differs = club != advice.byMeters
                VStack(spacing: 5) {
                    if differs {
                        VStack(spacing: 0) {
                            Text("Op meters").font(.caption.weight(.medium))
                            Text(advice.byMeters.name).font(.headline)
                        }
                        .frame(width: 76)
                        .padding(.vertical, 3)
                        .background(Color.sage.opacity(0.28), in: .rect(cornerRadius: 12))
                        .accessibilityElement(children: .ignore)
                        .accessibilityLabel("Op meters: \(advice.byMeters.name)")
                    }
                    VStack(spacing: 0) {
                        Text("Advies").font(.subheadline.weight(.medium))
                        Text(club.name).font(.system(size: 32, weight: .bold, design: .rounded))
                        Text("\(club.meters) m").font(.subheadline.weight(.medium))
                    }
                    .frame(width: 76)
                    .padding(.vertical, differs ? 4 : 8)
                    .background(Color.gold, in: .rect(cornerRadius: 18))
                    .accessibilityElement(children: .ignore)
                    .accessibilityLabel("Advies: \(club.name), \(club.meters) meter")
                }
                .foregroundStyle(Color.forest)
            }
        }
        .compositingGroup()
        .opacity(state.isStale ? 0.4 : 1)
    }

    private func editNote() {
        draft = model.note
        editsNote = true
    }

    private var noteLine: some View {
        Button { editNote() } label: {
            Label(model.note, systemImage: "square.and.pencil")
                .font(.subheadline.bold())
                .lineLimit(2)
                .frame(maxWidth: .infinity, minHeight: 32)
        }
        .accessibilityHint("Wijzigt de notitie")
    }

    /// Waarom het advies een andere club is dan alleen op meters.
    private func reasonText(_ advice: Advice) -> String? {
        if let risk = advice.risk { return "Let op: \(advice.club.name) komt \(risk == .water ? "in het water" : risk == .bunker ? "in een bunker" : "buiten de baan")" }
        switch advice.reason {
        case .target(let meters): return "Naar jouw punt, \(meters) m"
        case .inBunker: return "Je ligt in een bunker"
        case .hazard(let kind, let place):
            let name = kind == .water ? "Water" : kind == .bunker ? "Bunker" : "OB"
            return switch place {
            case .front: "\(name) vóór de green"
            case .side: "\(name) naast de green"
            case .behind: "\(name) achter de green"
            case .along: "\(name) langs de fairway"
            case .ahead(let meters): "\(name) op \(meters) m"
            }
        case .narrowFairway: return "Smalle fairway"
        case .teeOnly: return "Driver alleen vanaf de tee"
        case .reachesGreen: return "Meer kans op de green"
        case .staysShort: return "Korter is hier beter"
        case nil: return nil
        }
    }

    /// Op de plek van de windregel, met de wind er klein naast: zo verspringt de kaart niet.
    private func reasonLine(_ reason: String, _ wind: Wind?, _ direction: Double) -> some View {
        HStack(spacing: 6) {
            Text(reason).lineLimit(1).minimumScaleFactor(0.7)
            Spacer(minLength: 8)
            if let wind, wind.speed.rounded() > 0 {
                Image(systemName: "arrow.up")
                    .rotationEffect(.degrees(wind.turn(toward: direction)))
                    .accessibilityHidden(true)
                Text("\(Int(wind.speed.rounded())) m/s").monospacedDigit()
                    .accessibilityLabel("Wind \(Int(wind.speed.rounded())) meter per seconde")
            }
        }
        .font(.subheadline.bold())
        .padding(.horizontal, 14)
        .frame(maxWidth: .infinity, minHeight: 34)
        .background(Color.sage.opacity(0.28), in: .capsule)
    }

    /// Wind ten opzichte van de speelrichting: pijltje omhoog is wind mee.
    private func windLine(_ wind: Wind, _ direction: Double, _ meters: Int) -> some View {
        let speed = Int(wind.speed.rounded()), plays = wind.plays(meters, toward: direction)
        // Bij een putt of een tikje naar de green zegt het niets.
        let distance = plays == meters || meters < 30 ? "" : ", speelt als \(plays) m"
        let side = switch wind.side(toward: direction) {
        case .behind: "mee"
        case .against: "tegen"
        case .left: "van links"
        case .right: "van rechts"
        }
        return HStack(spacing: 8) {
            if speed > 0 {
                Image(systemName: "arrow.up").font(.subheadline.bold())
                    .rotationEffect(.degrees(wind.turn(toward: direction)))
                    .frame(width: 28, height: 28)
                    .background(Color.gold, in: .circle)
                    .accessibilityHidden(true)
            }
            Text(speed == 0 ? "Geen wind" : "Wind \(speed) m/s \(side)\(distance)")
                .font(.subheadline.bold())
        }
        .frame(maxWidth: .infinity, minHeight: 34)
    }

    private func nextHoleBar(_ next: Int) -> some View {
        HStack(spacing: 10) {
            Text("Naar hole \(next)?").font(.title3.bold())
            Spacer()
            Button { model.stay() } label: {
                Text("Nee").bold().frame(width: 72, height: 48).background(Color.cream, in: .rect(cornerRadius: 14))
            }
            Button { model.show { $0?.forward() } } label: {
                Text("Ja").bold().foregroundStyle(Color.cream).frame(width: 72, height: 48).background(Color.pine, in: .rect(cornerRadius: 14))
            }
        }
        .padding(.leading)
        .padding([.vertical, .trailing], 8)
        .background(Color.gold, in: .rect(cornerRadius: 22))
    }

    private var seatPicker: some View {
        HStack(spacing: 8) {
            ForEach(Array(zip(round.names, round.seats).enumerated()), id: \.offset) { index, player in
                let count = player.1.strokes[round.hole].map { "\($0)" } ?? "–"
                Button { seat = index } label: {
                    HStack(spacing: 5) {
                        Text(player.0).lineLimit(1).minimumScaleFactor(0.7)
                        Text(count).bold().monospacedDigit()
                    }
                    .font(.subheadline.weight(.medium))
                    .padding(.horizontal, 6)
                    .frame(maxWidth: .infinity, minHeight: 44)
                    .background(index == seat ? Color.gold : Color.sage.opacity(0.28), in: .rect(cornerRadius: 14))
                }
                .accessibilityLabel("\(player.0), \(count) slagen")
                .accessibilityAddTraits(index == seat ? .isSelected : [])
            }
        }
    }

    private func strokeCounter(_ hole: Hole) -> some View {
        let own = round.round(of: seat), strokes = own.strokes[round.hole], points = own.points(on: hole, of: model.course)
        return HStack {
            VStack(alignment: .leading, spacing: 0) {
                Text(seat == 0 ? "Slagen" : "Slagen \(round.names[seat])").font(.title3.bold()).lineLimit(1).minimumScaleFactor(0.6)
                if !isSimple, let extra = own.extraStrokes(on: hole, of: model.course) {
                    Text(points.map { "\(extra) extra, \(pointsText($0))" } ?? "\(extra) extra")
                        .font(.subheadline.weight(.medium))
                        .foregroundStyle(Color.caption)
                        .lineLimit(1)
                        .minimumScaleFactor(0.7)
                }
            }
            Spacer()
            Button { model.removeStroke(for: seat) } label: { CounterIcon(symbol: "minus") }
                .accessibilityLabel("Slag eraf")
                .disabled(strokes == nil)
            Text(strokes.map { "\($0)" } ?? "–")
                .font(.system(size: 36, weight: .bold))
                .monospacedDigit()
                .contentTransition(.numericText(value: Double(strokes ?? 0)))
                .animation(slide, value: strokes)
                .frame(minWidth: 60)
                .accessibilityLabel("Slagen: \(strokes ?? 0)")
            PlusButton(par: hole.par, seat: seat)
        }
        .padding(.leading)
        .padding([.vertical, .trailing], 8)
        .background(Color.sage.opacity(0.28), in: .rect(cornerRadius: 22))
    }

    /// Strafslag, chip of putt: telt één slag en onthoudt wat het was.
    private var kindButtons: some View {
        let own = round.round(of: seat)
        var kinds: [(name: String, kind: StrokeKind)] = []
        if showsPenalties { kinds.append(("Strafslag", .penalty)) }
        if showsPutts { kinds += [("Chip", .chip), ("Putt", .putt)] }
        return HStack(spacing: 8) {
            ForEach(kinds, id: \.name) { name, kind in
                let count = own.count(kind, onHole: round.hole)
                Button { model.addStroke(kind, for: seat) } label: {
                    HStack(spacing: 6) {
                        Text(name).lineLimit(1).minimumScaleFactor(0.6)
                        if count > 0 { Text("\(count)").font(.title3.bold()).monospacedDigit() }
                    }
                    .font(.body.weight(.semibold))
                    .padding(.horizontal, 6)
                    .frame(maxWidth: .infinity, minHeight: 48)
                    .background(count > 0 ? Color.gold : Color.sage.opacity(0.28), in: .rect(cornerRadius: 16))
                    .contentShape(.rect)
                }
                .accessibilityLabel("\(name) erbij")
                .accessibilityValue("\(count) geteld")
            }
        }
    }

    private var navigation: some View {
        HStack {
            step("chevron.left", "Vorige hole", enabled: round.canGoBack) { $0.back() }
            Button("Hole \(round.hole)") { withAnimation(slide) { opensHoles = true } }
                .font(.title3.bold())
                .frame(minHeight: 48)
                .accessibilityHint("Toont alle holes")
            if round.canGoForward || round.isFull {
                step("chevron.right", "Volgende hole", enabled: round.canGoForward) { $0.forward() }
            } else {
                let next = model.course.label(round.loop.other)
                Button(model.course.isPlayedTwice ? "Nog een keer rond" : "Verder met \(next.prefix(1).lowercased() + next.dropFirst())") { model.show { $0?.continueWithOtherLoop() } }
                    .font(.subheadline.bold())
                    .lineLimit(1)
                    .minimumScaleFactor(0.7)
                    .frame(minHeight: 48)
            }
            Spacer(minLength: 4)
            Button { showsCard = true } label: {
                let score = round.score(on: model.course)
                Text(round.playedHoles.isEmpty ? "Scorekaart" : "Totaal \(score.strokes) (\(score.toParText))")
                    .bold()
                    .fixedSize()
                    .padding(.horizontal, 14)
                    .frame(minHeight: 48)
                    .background(Color.sage.opacity(0.28), in: .capsule)
            }
        }
        .padding(.bottom, 4)
    }

    private func step(_ symbol: String, _ label: String, enabled: Bool, change: @escaping (inout Round) -> Void) -> some View {
        Button {
            model.show { if var round = $0 { change(&round); $0 = round } }
        } label: {
            Image(systemName: symbol).font(.title3.bold()).frame(width: 48, height: 48).background(Color.sage.opacity(0.28), in: .circle)
        }
        .disabled(!enabled)
        .accessibilityLabel(label)
    }
}

/// Alles wat je niet bij elke slag nodig hebt.
/// Altijd gelijk aan zichzelf: het scherm ververst elke seconde, en een open menu dat ververst kan een tik missen.
private struct MoreMenu: View, Equatable {
    enum Choice { case home, card, note, gps, info }
    let choose: (Choice) -> Void

    nonisolated static func == (a: Self, b: Self) -> Bool { true }

    var body: some View {
        Menu {
            Button("Beginscherm", systemImage: "house") { choose(.home) }
            Button("Scorekaart", systemImage: "list.clipboard") { choose(.card) }
            Button("Notitie", systemImage: "square.and.pencil") { choose(.note) }
            Button("GPS opnieuw", systemImage: "arrow.clockwise") { choose(.gps) }
            Button("Instellingen", systemImage: "gearshape") { choose(.info) }
        } label: {
            Image(systemName: "ellipsis").font(.title3.bold())
                .foregroundStyle(Color.forest)
                .frame(width: 48, height: 48)
                .background(Color.photoGold, in: .circle)
        }
        .menuOrder(.fixed)
        .accessibilityLabel("Meer")
    }
}

/// De club van je laatste slag. Vergelijkbaar om dezelfde reden als `MoreMenu`.
private struct ClubPicker: View, Equatable {
    let clubs: [String]
    let club: String?
    let choose: (String) -> Void

    nonisolated static func == (a: Self, b: Self) -> Bool { a.clubs == b.clubs && a.club == b.club }

    var body: some View {
        Menu {
            ForEach(clubs, id: \.self) { name in
                Button { choose(name) } label: {
                    if name == club { Label(name, systemImage: "checkmark") } else { Text(name) }
                }
            }
        } label: {
            HStack(spacing: 6) {
                Text(club ?? "Kies club").font(.headline)
                Image(systemName: "chevron.up.chevron.down").font(.caption.bold())
            }
            .foregroundStyle(Color.forest)
            .padding(.horizontal, 16)
            .frame(minWidth: 72, minHeight: 44)
            .background(Color.photoGold, in: .capsule)
        }
        .menuOrder(.fixed)
        .accessibilityLabel(club.map { "Club van deze slag: \($0)" } ?? "Kies de club van deze slag")
    }
}

private struct CounterIcon: View {
    let symbol: String
    /// Bij elke verandering veert het teken.
    var taps = 0

    var body: some View {
        Image(systemName: symbol)
            .symbolEffect(.bounce, value: taps)
            .font(.title.bold())
            .foregroundStyle(Color.forest)
            .frame(width: 76, height: 54)
            .background(symbol == "plus" ? Color.gold : Color.sage.opacity(0.55), in: .rect(cornerRadius: 16))
    }
}

/// Een eigen view om dezelfde reden als `MoreMenu`: ingedrukt houden opent een menu.
private struct PlusButton: View {
    @Environment(AppModel.self) private var model
    let par: Int
    let seat: Int
    @State private var taps = 0

    var body: some View {
        Button {
            model.addStroke(for: seat)
            taps += 1
        } label: {
            CounterIcon(symbol: "plus", taps: taps)
        }
        .accessibilityLabel("Slag erbij")
        .contentShape(.contextMenuPreview, .rect(cornerRadius: 16))
        .contextMenu {
            Button("Par (\(par) slagen)") { model.setStrokes(par, for: seat) }
            Button("Slag met strafslag (+2)") {
                model.addStroke(for: seat)
                model.addStroke(.penalty, for: seat)
            }
        }
    }
}

/// Vegen over het paneel gaat naar de vorige of volgende hole. Een eigen modifier, zodat het vegen de kaart niet laat bijwerken.
private struct HoleSwipe: ViewModifier {
    let canGoBack: Bool
    let canGoForward: Bool
    let go: (_ forward: Bool) -> Void
    @GestureState(resetTransaction: Transaction(animation: .snappy(duration: 0.3))) private var pull: CGFloat = 0
    /// Telt de geslaagde vegen: elke keer schuift het nieuwe paneel naar binnen.
    @State private var arrivals = 0
    @State private var side: CGFloat = 1
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    func body(content: Content) -> some View {
        content
            .contentShape(.rect)
            .offset(x: pull)
            .keyframeAnimator(initialValue: CGFloat(0), trigger: arrivals) { view, x in
                view.offset(x: x)
            } keyframes: { _ in
                MoveKeyframe(reduceMotion ? 0 : side * 400)
                CubicKeyframe(0, duration: 0.25)
            }
            .sensoryFeedback(.impact, trigger: arrivals)
            // Gaat voor op de knoppen: een veeg die op de plus begint, telt geen slag.
            .highPriorityGesture(
                DragGesture(minimumDistance: 20)
                    .updating($pull) { value, pull, _ in
                        let x = value.translation.width
                        guard abs(x) > abs(value.translation.height) else { return pull = 0 }
                        // Aan het eind van de ronde geeft het paneel nog maar een beetje mee.
                        pull = (x < 0 ? canGoForward : canGoBack) ? x : x / 6
                    }
                    .onEnded { value in
                        let x = value.predictedEndTranslation.width, forward = x < 0
                        guard abs(x) > 120, abs(x) > abs(value.predictedEndTranslation.height), forward ? canGoForward : canGoBack else { return }
                        side = forward ? 1 : -1
                        go(forward)
                        arrivals += 1
                    })
    }
}

/// Alle holes met je eigen slagen. Tik op een hole om erheen te gaan.
private struct HoleDrawer: View {
    static let width: CGFloat = 290
    @Environment(AppModel.self) private var model
    let round: Round
    let onSelect: (Int) -> Void

    var body: some View {
        ScrollView {
            VStack(spacing: 0) {
                ForEach([Loop.a, .b], id: \.self) { loop in
                    SectionTitle(model.course.label(loop)).padding(.top, 12)
                    ForEach(loop.holes, id: \.self) { row(model.course.holes[$0 - 1]) }
                }
            }
            .padding(.horizontal, 14)
        }
        .defaultScrollAnchor(round.loop == .a ? .top : .bottom)
        .foregroundStyle(Color.cream)
        .frame(width: Self.width)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background { ForestBackground() }
        .dynamicTypeSize(...DynamicTypeSize.xLarge)
    }

    private func row(_ hole: Hole) -> some View {
        let isCurrent = hole.number == round.hole, strokes = round.strokes[hole.number]
        let count = strokes.map { ", \($0) slagen" } ?? ""
        return Button { onSelect(hole.number) } label: {
            HStack(spacing: 14) {
                Text("\(hole.number)").font(.title3.bold()).frame(width: 32, alignment: .leading)
                Text("Par \(hole.par)").font(.subheadline.weight(.medium))
                Spacer()
                Text(strokes.map { "\($0)" } ?? "–").font(.title3.bold())
            }
            .monospacedDigit()
            .foregroundStyle(isCurrent ? Color.forest : Color.cream)
            .padding(.horizontal, 12)
            .frame(minHeight: 44)
            .background(isCurrent ? Color.gold : .clear, in: .rect(cornerRadius: 12))
            .contentShape(.rect)
        }
        .buttonStyle(.plain)
        .accessibilityLabel("Hole \(hole.number), par \(hole.par)\(count)")
        .accessibilityAddTraits(isCurrent ? .isSelected : [])
    }
}

/// Wat het scherm toont bij de huidige GPS-toestand.
@MainActor
private struct Display {
    let hole: Hole
    /// De speler, of de gekozen tee zolang de app niet weet waar die is.
    let origin: Coordinate
    var isStale = false
    var needsSettings = false
    var notice: String?
    let green: GreenDistances
    /// Alleen als de speler de vlag heeft verplaatst.
    let toFlag: Int?
    /// Het grote getal: tot de vlag, of tot het midden van de green.
    var toGo: Int { toFlag ?? green.middle }
    let advice: Advice?
    /// De kant die je op slaat: naar je eigen punt, of zoals de hole loopt.
    let aim: Double

    init(model: AppModel, hole: Hole, tee: Coordinate, wind: Wind?, isCaddie: Bool) {
        let reading = model.reading
        var origin = reading.origin(tee: tee) ?? tee
        let fromTee = "vanaf tee \(model.round?.tee.label.lowercased() ?? "")"
        if model.spot != nil {
            notice = "Plek vastgezet"
        } else if model.location.denied || model.location.reduced {
            origin = tee
            needsSettings = true
            notice = "\(model.location.denied ? "Locatie" : "Exacte locatie") uit: gemeten \(fromTee)"
        } else {
            switch reading {
            case .good: break
            case .approximate(_, let meters): notice = "± \(meters) m"
            case .poor(_, let meters):
                isStale = true
                notice = "GPS onnauwkeurig (± \(meters) m)"
            case .searching(let last?):
                origin = last
                isStale = true
                notice = "Geen gps. Houd je iPhone vrij"
            case .searching: notice = "Geen gps: gemeten \(fromTee)"
            case .away: notice = "Niet op de baan: gemeten \(fromTee)"
            }
            if let fix = model.location.fix, reading.origin(tee: tee) != nil {
                let age = Int(model.now.timeIntervalSince(fix.time))
                if model.location.isRestarting {
                    notice = "Zoekt je plek opnieuw"
                } else if age > 10, reading != .away, reading != .searching(last: nil) {
                    notice = "Laatste meting \(age) s geleden"
                }
            }
        }
        self.hole = hole
        self.origin = origin
        green = greenDistances(from: origin, green: hole.green)
        toFlag = model.flag.map { Int(distance(origin, $0).rounded()) }
        let advice = GolfCore.advice(
            from: origin, hole: hole, clubs: model.clubs, wind: wind, flag: model.flag, target: model.target,
            isOnTee: isOnTee(origin, tee, strokes: model.round?.strokes[hole.number] ?? 0), isCaddie: isCaddie)
        self.advice = advice
        if case .target? = advice?.reason, let target = model.target {
            aim = bearing(from: origin, to: target)
        } else {
            aim = playDirection(from: origin, hole: hole)
        }
    }
}

private struct CardSheet: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss
    @State private var asksToFinish = false
    let round: Round

    var body: some View {
        NavigationStack {
            Scorecard(round: round) { number in
                model.show { $0?.select(hole: number) }
                dismiss()
            }
            .toolbar {
                ToolbarItem(placement: .topBarLeading) { BarButton(title: "Ronde afsluiten") { asksToFinish = true } }
                // Onderin, binnen bereik van je duim: deze gebruik je elke hole.
                ToolbarItem(placement: .bottomBar) {
                    // Eigen kleuren: het glas van iOS wordt wit boven de crème kaart, en de tekst zwart boven het groen.
                    Button { dismiss() } label: { Text("Sluit").bold().foregroundStyle(Color.forest) }.buttonStyle(.borderedProminent).tint(.gold)
                }
            }
            .alert(round.playedHoles.isEmpty ? "Stoppen met deze ronde?" : "Ronde afsluiten?", isPresented: $asksToFinish) {
                Button("Annuleer", role: .cancel) {}
                Button(round.playedHoles.isEmpty ? "Stoppen" : "Afsluiten") { model.finish() }
            } message: {
                Text(round.playedHoles.isEmpty ? "Je hebt nog geen slagen ingevuld." : "Je score wordt bewaard bij Rondes.")
            }
        }
    }
}
