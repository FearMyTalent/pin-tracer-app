import GolfCore
import SwiftUI

/// Na de baankeuze: tee en aantal holes.
struct StartScreen: View {
    @Environment(AppModel.self) private var model
    let course: Course

    var body: some View {
        List {
            Section {
                Label(course.name, systemImage: "mappin.and.ellipse").font(.headline)
            } header: {
                SectionTitle("Golfbaan")
            }
            .creamRows()
            Section {
                TeePicker(tees: course.tees, tee: Binding { model.tee(on: course) } set: { model.tee = $0 })
            } header: {
                SectionTitle("Van welke tee speel je?")
            } footer: {
                if model.player.handicap != nil, courseHandicap(nil) == nil {
                    Text("Voor deze tee heeft de app geen handicaptabel van de club. Je krijgt dan geen Stablefordpunten.").foregroundStyle(Color.sage)
                }
            }
            .creamRows()
            // Elk een eigen kaart, zodat je niet per ongeluk de verkeerde kiest.
            Section {
                startButton(course.isPlayedTwice ? "Eén keer rond" : course.label(Loop.a), "Hole 1 t/m 9", .a) {
                    model.start(.a, on: course)
                }
            } header: {
                SectionTitle("9 holes")
            }
            .creamRows()
            if !course.isPlayedTwice {
                Section { startButton(course.label(Loop.b), "Hole 10 t/m 18", .b) { model.start(.b, on: course) } }
                    .creamRows()
            }
            Section {
                startButton(
                    course.isPlayedTwice ? "Twee keer rond" : "Start op hole 1",
                    course.isPlayedTwice ? "Twee keer hole 1 t/m 9" : "Hole 1 t/m 18", nil
                ) { model.start(.a, isFull: true, on: course) }
            } header: {
                SectionTitle("18 holes")
            }
            .creamRows()
            if !course.isPlayedTwice {
                Section {
                    startButton("Start op hole 10", "Eerst hole 10 t/m 18, dan 1 t/m 9", nil) {
                        model.start(.b, isFull: true, on: course)
                    }
                }
                .creamRows()
            }
            if model.round?.strokes.isEmpty == false {
                Section {} footer: {
                    Text("Je lopende ronde wordt bewaard bij Eerdere rondes.").foregroundStyle(Color.sage)
                }
            }
        }
        .listSectionSpacing(14)
        .forestList()
        .navigationTitle("Nieuwe ronde")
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
