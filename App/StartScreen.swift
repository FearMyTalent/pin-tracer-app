import GolfCore
import SwiftUI

/// Na de baankeuze: tee en aantal holes.
struct StartScreen: View {
    @Environment(AppModel.self) private var model
    let course: Course
    /// Wie er deze ronde meeloopt, in de volgorde van aanvinken.
    @State private var joined: [UUID] = []
    @State private var edited: Partner?

    private var playing: [Partner] { joined.compactMap { id in model.partners.first { $0.id == id } } }

    var body: some View {
        List {
            LargeTitle("Nieuwe ronde")
            Section {
                Label(course.name, systemImage: "mappin.and.ellipse").font(.headline)
            } header: {
                SectionTitle("Golfbaan")
            }
            .creamRows()
            Section {
                TeePicker(tees: course.tees, tee: Binding { model.tee(on: course) } set: { model.tee = $0 })
                TeeAdvice(player: model.player, tees: course.tees)
            } header: {
                SectionTitle("Van welke tee speel je?")
            } footer: {
                if model.player.handicap != nil, courseHandicap(nil) == nil {
                    Text("Voor deze tee heeft de app geen handicaptabel van de club. Je krijgt dan geen Stablefordpunten.").smallPrint()
                }
            }
            .creamRows()
            Section {
                ForEach(model.partners) { partnerRow($0) }
                    .onDelete { offsets in
                        let gone = offsets.map { model.partners[$0].id }
                        joined.removeAll { gone.contains($0) }
                        model.partners.removeAll { gone.contains($0.id) }
                    }
                Button { edited = Partner(tee: model.tee(on: course)) } label: {
                    Label("Medespeler toevoegen", systemImage: "plus").frame(minHeight: 44)
                }
            } header: {
                SectionTitle("Medespelers")
            } footer: {
                if !model.partners.isEmpty {
                    Text("Vink aan wie er meeloopt, hooguit drie. Veeg naar links om iemand te verwijderen.").smallPrint()
                }
            }
            .creamRows()
            // Elk een eigen kaart, zodat je niet per ongeluk de verkeerde kiest.
            Section {
                startButton(course.isPlayedTwice ? "Eén keer rond" : course.label(Loop.a), "Hole 1 t/m 9", .a) {
                    model.start(.a, on: course, with: playing)
                }
            } header: {
                SectionTitle("9 holes")
            }
            .creamRows()
            if !course.isPlayedTwice {
                Section { startButton(course.label(Loop.b), "Hole 10 t/m 18", .b) { model.start(.b, on: course, with: playing) } }
                    .creamRows()
            }
            Section {
                startButton(
                    course.isPlayedTwice ? "Twee keer rond" : "Start op hole 1",
                    course.isPlayedTwice ? "Twee keer hole 1 t/m 9" : "Hole 1 t/m 18", nil
                ) { model.start(.a, isFull: true, on: course, with: playing) }
            } header: {
                SectionTitle("18 holes")
            }
            .creamRows()
            if !course.isPlayedTwice {
                Section {
                    startButton("Start op hole 10", "Eerst hole 10 t/m 18, dan 1 t/m 9", nil) {
                        model.start(.b, isFull: true, on: course, with: playing)
                    }
                }
                .creamRows()
            }
            if model.round?.playedHoles.isEmpty == false {
                Section {} footer: {
                    Text("Je lopende ronde wordt bewaard bij Rondes.").smallPrint()
                }
            }
        }
        .listSectionSpacing(14)
        .forestList()
        .navigationBarTitleDisplayMode(.inline)
        .sheet(item: $edited) { partner in
            PartnerScreen(partner: partner, course: course) { new in
                if let index = model.partners.firstIndex(where: { $0.id == new.id }) {
                    model.partners[index] = new
                } else {
                    model.partners.append(new)
                    if joined.count < 3 { joined.append(new.id) }
                }
            }
        }
    }

    private func partnerRow(_ partner: Partner) -> some View {
        let isJoined = joined.contains(partner.id), tee = model.tee(partner.tee, on: course)
        return HStack {
            Button {
                if isJoined { joined.removeAll { $0 == partner.id } } else { joined.append(partner.id) }
            } label: {
                HStack(spacing: 12) {
                    Image(systemName: isJoined ? "checkmark.circle.fill" : "circle").font(.title2).foregroundStyle(Color.pine)
                    VStack(alignment: .leading) {
                        Text(partner.name).font(.headline)
                        Text("Tee \(tee.label.lowercased())\(partner.player.handicap.map { ", handicap \(handicapText($0))" } ?? "")")
                            .font(.subheadline.weight(.medium))
                            .foregroundStyle(Color.caption)
                    }
                    Spacer()
                }
                .frame(minHeight: 44)
                .contentShape(.rect)
            }
            .disabled(!isJoined && joined.count == 3)
            .accessibilityAddTraits(isJoined ? .isSelected : [])
            Button { edited = partner } label: { Image(systemName: "pencil").font(.title3).frame(width: 44, height: 44) }
                .accessibilityLabel("Wijzig \(partner.name)")
        }
        // Anders reageert de hele regel als een knop.
        .buttonStyle(.borderless)
    }

    private func courseHandicap(_ loop: Loop?) -> Int? { course.courseHandicap(model.player, tee: model.tee(on: course), loop: loop) }

    /// `loop` is `nil` bij 18 holes.
    private func startButton(_ title: String, _ detail: String, _ loop: Loop?, action: @escaping () -> Void) -> some View {
        let holes = course.holes.filter { loop?.holes.contains($0.number) ?? true }
        let lengths = holes.compactMap { $0.lengths[model.tee(on: course)] }
        let length = lengths.count == holes.count ? "\(lengths.reduce(0, +)) m, " : ""
        return Button(action: action) {
            HStack {
                VStack(alignment: .leading, spacing: 2) {
                    Text(title).font(.title2.bold())
                    Text(detail)
                    Text("\(length)par \(holes.map(\.par).reduce(0, +))").foregroundStyle(Color.caption)
                    if let handicap = courseHandicap(loop) { Text("Baanhandicap \(handicap)").foregroundStyle(Color.caption) }
                }
                Spacer()
                Image(systemName: "play.fill")
                    .foregroundStyle(Color.forest)
                    .frame(width: 48, height: 48)
                    .background(Color.gold, in: .circle)
            }
            .padding(.vertical, 6)
            .contentShape(.rect)
        }
    }
}
