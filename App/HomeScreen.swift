import GolfCore
import SwiftUI

struct HomeScreen: View {
    @Environment(AppModel.self) private var model
    @State private var chosen: String?
    @State private var asksToDiscard = false

    var body: some View {
        NavigationStack {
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
                Section {
                    NavigationLink { ClubList() } label: {
                        HStack {
                            goldLabel("Mijn tas", "figure.golf")
                            Spacer()
                            Text("\(model.bag.clubs.count) van \(Bag.limit) clubs").foregroundStyle(Color.caption)
                        }
                        .padding(.vertical, 6)
                    }
                    NavigationLink { HandicapScreen() } label: {
                        HStack {
                            goldLabel("Mijn handicap", "person.fill")
                            Spacer()
                            Text(model.player.handicap.map(handicapText) ?? "Vul in").foregroundStyle(Color.caption)
                        }
                        .padding(.vertical, 6)
                    }
                }
                .creamRows()
                let played = (model.pinnedCourses + model.otherCourses).filter { course in model.history.contains { model.course(of: $0).id == course.id } }
                ForEach(played, id: \.id) { course in
                    let rounds = model.history.filter { model.course(of: $0).id == course.id }
                    Section {
                        Label(course.name, systemImage: "mappin.and.ellipse").font(.headline)
                        ForEach(rounds, id: \.startedOn) { round in
                            NavigationLink { Scorecard(round: round) } label: { HistoryRow(round: round) }
                        }
                        .onDelete { offsets in
                            let gone = offsets.map { rounds[$0] }
                            model.history.removeAll { gone.contains($0) }
                        }
                    } header: {
                        if course.id == played.first?.id { SectionTitle("Eerdere rondes") }
                    }
                    .creamRows()
                }
                Section {
                    NavigationLink { ChangelogScreen() } label: {
                        LabeledContent("Versie \(ChangelogScreen.current)") { Text("Wat is er nieuw").foregroundStyle(Color.caption) }
                    }
                }
                .creamRows()
            }
            .forestList()
            // Hier en niet bij de regel zelf: die is licht, en dan is "Annuleer" donkergroen op donker.
            .alert("Ronde verwijderen?", isPresented: $asksToDiscard) {
                Button("Annuleer", role: .cancel) {}
                Button("Verwijder", role: .destructive) { model.discard() }
            } message: {
                Text("Deze ronde en je slagen worden niet bewaard.")
            }
            .navigationTitle("Pin Tracer")
            .toolbarVisibility(.hidden, for: .navigationBar)
            .navigationDestination(item: $chosen) { id in
                if let course = model.courses.first(where: { $0.id == id }) { StartScreen(course: course) }
            }
        }
    }

    private func goldLabel(_ title: String, _ symbol: String) -> some View {
        Label {
            Text(title)
        } icon: {
            Image(systemName: symbol).frame(width: 36, height: 36).background(Color.gold, in: .circle)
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
                    .listRowInsets(EdgeInsets())
                }
            } header: {
                SectionTitle(title)
            }
            .creamRows()
        }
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
        }
    }
}
