import GolfCore
import SwiftUI

struct HomeScreen: View {
    private enum Page { case handicap, news }

    @Environment(AppModel.self) private var model
    @State private var tab = HomeTab.courses
    @State private var barIsSmall = false
    /// Het grote logo is uit beeld gescrold.
    @State private var isScrolled = false
    @State private var chosen: String?
    /// Begintijd van de geopende ronde.
    @State private var opened: Date?
    @State private var page: Page?
    @State private var showsInfo = false
    @State private var asksToDiscard = false

    var body: some View {
        let isAtRoot = chosen == nil && opened == nil && page == nil
        // Geen TabView: zo bestaat alleen het tabblad dat je ziet.
        Group {
            switch tab {
            case .courses: NavigationStack { courses }
            case .rounds: NavigationStack { rounds }
            case .bag: NavigationStack { ClubList().aboveBar(isSmall: $barIsSmall) }
            case .more: NavigationStack { more }
            }
        }
        .overlay {
            VStack {
                Spacer()
                if isAtRoot { HomeBar(tab: $tab, isSmall: $barIsSmall).transition(.opacity) }
            }
            // Anders schuift de balk mee omhoog met het toetsenbord.
            .ignoresSafeArea(.keyboard)
            .animation(.easeOut(duration: 0.2), value: isAtRoot)
        }
        .onChange(of: tab) {
            barIsSmall = false
            isScrolled = false
        }
    }

    private var courses: some View {
        List {
            Section {
                VStack(spacing: 6) {
                    Image("mark").resizable().scaledToFit()
                        .overlay { Image("flag").resizable().scaledToFit().foregroundStyle(Color.photoGold) }
                        .frame(height: 92)
                        .accessibilityHidden(true)
                    Text("Pin Tracer").font(.serif(46))
                }
                .foregroundStyle(Color.cream)
                .frame(maxWidth: .infinity)
                // Krimpt terwijl het onder de statusbalk schuift.
                .visualEffect { logo, place in
                    let top: CGFloat = place.frame(in: .global).minY
                    let away: CGFloat = min(1, max(0, (20 - top) / 110))
                    return logo.scaleEffect(1 - 0.4 * away, anchor: .bottom).opacity(1 - away)
                }
                .listRowBackground(Color.clear)
            }
            if let round = model.round {
                Section {
                    Button { model.isPlaying = true } label: {
                        HStack {
                            VStack(alignment: .leading) {
                                Text("Verder op hole \(round.hole)").font(.title2.bold())
                                Text("\(model.course.name), \(model.course.label(round))").font(.subheadline.weight(.medium))
                            }
                            Spacer()
                            Image(systemName: "play.fill").font(.title2)
                        }
                        .padding(.vertical, 6)
                    }
                    .swipeActions(allowsFullSwipe: false) {
                        // Geen rol `destructive`: dan verdwijnt de regel al voordat de speler het bevestigt.
                        Button("Verwijder") { asksToDiscard = true }.tint(.red)
                    }
                } header: {
                    SectionTitle("Lopende ronde")
                }
                .onCream()
                .listRowBackground(Color.gold)
            }
            courseSection("Gepinde banen", model.pinnedCourses)
            courseSection(model.pinnedCourses.isEmpty ? "Kies je golfbaan" : "Andere banen", model.otherCourses)
        }
        .modifier(shrinkingTitle("Pin Tracer", after: 120))
        // Hier en niet bij de regel zelf: die is licht, en dan is "Annuleer" donkergroen op donker.
        .alert("Ronde verwijderen?", isPresented: $asksToDiscard) {
            Button("Annuleer", role: .cancel) {}
            Button("Verwijder", role: .destructive) { model.discard() }
        } message: {
            Text("Deze ronde en je slagen worden niet bewaard.")
        }
        .navigationDestination(item: $chosen) { id in
            if let course = model.courses.first(where: { $0.id == id }) { StartScreen(course: course) }
        }
    }

    private var rounds: some View {
        let played = (model.pinnedCourses + model.otherCourses).filter { course in model.history.contains { model.course(of: $0).id == course.id } }
        return List {
            title("Rondes")
            ForEach(played, id: \.id) { course in
                let rounds = model.history.filter { model.course(of: $0).id == course.id }
                Section {
                    ForEach(rounds, id: \.startedOn) { round in
                        Button { opened = round.startedOn } label: { HistoryRow(round: round).contentShape(.rect) }
                            .buttonStyle(.plain)
                    }
                    .onDelete { offsets in
                        let gone = offsets.map { rounds[$0] }
                        model.history.removeAll { gone.contains($0) }
                    }
                } header: {
                    SectionTitle(course.name)
                }
                .creamRows()
            }
        }
        .modifier(shrinkingTitle("Rondes", after: 50))
        .overlay {
            if played.isEmpty {
                ContentUnavailableView("Nog geen rondes", systemImage: "list.clipboard", description: Text("Sluit je een ronde af, dan staat hij hier."))
            }
        }
        .navigationDestination(item: $opened) { start in
            if let round = model.history.first(where: { $0.startedOn == start }) { Scorecard(round: round) }
        }
    }

    private var more: some View {
        List {
            title("Meer")
            Section {
                Button { page = .handicap } label: {
                    HStack {
                        goldLabel("Mijn handicap", "person.fill")
                        Spacer()
                        Text(model.player.handicap.map(handicapText) ?? "Vul in").foregroundStyle(Color.caption)
                    }
                    .padding(.vertical, 6)
                    .contentShape(.rect)
                }
                Button { showsInfo = true } label: {
                    goldLabel("Info en instellingen", "gearshape.fill")
                        .padding(.vertical, 6)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .contentShape(.rect)
                }
            }
            .creamRows()
            Section {
                Button { page = .news } label: {
                    LabeledContent("Versie \(ChangelogScreen.current)") { Text("Wat is er nieuw").foregroundStyle(Color.caption) }
                        .contentShape(.rect)
                }
            }
            .creamRows()
        }
        .buttonStyle(.plain)
        .modifier(shrinkingTitle("Meer", after: 50))
        .sheet(isPresented: $showsInfo) { InfoScreen() }
        .navigationDestination(item: $page) { page in
            switch page {
            case .handicap: HandicapScreen()
            case .news: ChangelogScreen()
            }
        }
    }

    private func title(_ text: String) -> some View {
        Section {
            Text(text).font(.serif(40))
                .foregroundStyle(Color.cream)
                .accessibilityAddTraits(.isHeader)
                .listRowInsets(EdgeInsets())
                .listRowBackground(Color.clear)
        }
    }

    private func shrinkingTitle(_ title: String, after distance: CGFloat) -> ShrinkingTitle {
        ShrinkingTitle(title: title, distance: distance, barIsSmall: $barIsSmall, isScrolled: $isScrolled)
    }

    private func goldLabel(_ title: String, _ symbol: String) -> some View {
        Label {
            Text(title)
        } icon: {
            Image(systemName: symbol).frame(width: 36, height: 36).background(Color.gold, in: .circle)
        }
    }

    /// Ingedrukt houden op een baan: meteen beginnen, met je vaste tee en zonder medespelers.
    @ViewBuilder private func shortcuts(_ course: Course) -> some View {
        if let round = model.round, model.course.id == course.id {
            Button("Verder op hole \(round.hole)") { model.isPlaying = true }
        }
        Section {
            if course.isPlayedTwice {
                Button("Start één keer rond") { model.start(.a, on: course) }
                Button("Start twee keer rond") { model.start(.a, isFull: true, on: course) }
            } else {
                Button("Start hole 1 t/m 9") { model.start(.a, on: course) }
                Button("Start hole 10 t/m 18") { model.start(.b, on: course) }
                Button("Start 18 holes") { model.start(.a, isFull: true, on: course) }
            }
        } header: {
            if model.round?.playedHoles.isEmpty == false { Text("Je lopende ronde wordt bewaard bij Rondes") }
        }
    }

    @ViewBuilder private func courseSection(_ title: String, _ courses: [Course]) -> some View {
        if !courses.isEmpty {
            Section {
                ForEach(courses, id: \.id) { course in
                    let isPinned = model.pinned.contains(course.id)
                    HStack(spacing: 0) {
                        Button { chosen = course.id } label: { CourseRow(course: course).contentShape(.rect) }
                            .buttonStyle(.plain)
                        Button { withAnimation { model.togglePin(course) } } label: {
                            Image(systemName: isPinned ? "pin.fill" : "pin")
                                .font(.title3)
                                .foregroundStyle(isPinned ? Color.pine : Color.caption)
                                .frame(width: 52, height: 60)
                                .contentShape(.rect)
                        }
                        .buttonStyle(.borderless)
                        .accessibilityLabel(isPinned ? "Losmaken: \(course.name)" : "Pinnen: \(course.name)")
                    }
                    .contextMenu { shortcuts(course) }
                    .listRowInsets(EdgeInsets())
                }
            } header: {
                SectionTitle(title)
            }
            .creamRows()
        }
    }
}

/// Een lijst op het beginscherm. Is de grote titel uit beeld gescrold, dan staat hij klein bovenaan.
private struct ShrinkingTitle: ViewModifier {
    let title: String
    let distance: CGFloat
    @Binding var barIsSmall: Bool
    @Binding var isScrolled: Bool

    func body(content: Content) -> some View {
        content
            .forestList()
            .aboveBar(isSmall: $barIsSmall)
            .onScrollGeometryChange(for: Bool.self) { $0.contentOffset.y + $0.contentInsets.top > distance } action: { isScrolled = $1 }
            .overlay(alignment: .top) {
                Text(title).font(.serif(24))
                    .foregroundStyle(Color.cream)
                    .frame(maxWidth: .infinity, minHeight: 40)
                    .background { Color.forest.ignoresSafeArea(edges: .top) }
                    .overlay(alignment: .bottom) { Color.gold.opacity(0.7).frame(height: 1) }
                    .opacity(isScrolled ? 1 : 0)
                    .animation(.easeOut(duration: 0.2), value: isScrolled)
                    .allowsHitTesting(false)
                    .accessibilityHidden(true)
            }
            .navigationTitle(title)
            .toolbarVisibility(.hidden, for: .navigationBar)
    }
}

private struct CourseRow: View {
    let course: Course

    var body: some View {
        let holes = course.isPlayedTwice ? course.holes.prefix(9) : course.holes[...]
        VStack(alignment: .leading, spacing: 2) {
            Text(course.name).font(.serif(24))
            Text("\(holes.count) holes, par \(holes.map(\.par).reduce(0, +))")
                .font(.subheadline.weight(.medium))
                .foregroundStyle(Color.caption)
        }
        .padding(.vertical, 8)
        .padding(.leading, 118)
        .frame(maxWidth: .infinity, minHeight: 84, alignment: .leading)
        // Als achtergrond, zodat de foto meegroeit met een naam van twee regels.
        .background(alignment: .leading) {
            Color.clear
                .frame(width: 104)
                .overlay { Image(course.id).resizable().scaledToFill() }
                .clipped()
                .accessibilityHidden(true)
        }
    }
}

private struct HistoryRow: View {
    @Environment(AppModel.self) private var model
    let round: Round

    var body: some View {
        let course = model.course(of: round), score = round.score(on: course)
        HStack {
            Circle().fill(round.tee.color).stroke(Color.forest.opacity(0.3), lineWidth: 1).frame(width: 12, height: 12)
            VStack(alignment: .leading) {
                Text(round.startedOn, format: .dateTime.day().month(.wide).year()).font(.headline)
                Text("\(round.strokes.count) holes, tee \(round.tee.label.lowercased())\(round.points(on: course).map { ", \(pointsText($0))" } ?? "")")
                    .font(.subheadline.weight(.medium))
                    .foregroundStyle(Color.caption)
            }
            Spacer()
            VStack(alignment: .trailing) {
                Text("\(score.strokes)").font(.title2.bold())
                Text(score.toParText).font(.subheadline.weight(.medium)).foregroundStyle(Color.pine)
            }
            .monospacedDigit()
            Image(systemName: "chevron.right").font(.footnote.bold()).foregroundStyle(Color.caption)
        }
    }
}
