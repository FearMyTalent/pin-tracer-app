import GolfCore
import SwiftUI

struct Scorecard: View {
    @Environment(AppModel.self) private var model
    let round: Round
    /// Alleen tijdens de ronde: tik op een hole om die te openen en te verbeteren.
    var onSelect: ((Int) -> Void)?

    private var holes: [Hole] {
        let loops = Set(round.strokes.keys.map { $0 <= 9 ? Loop.a : .b }).union(onSelect == nil ? [] : [round.loop])
        return model.course(of: round).holes.filter { hole in round.isFull || loops.contains { $0.holes.contains(hole.number) } }
    }

    var body: some View {
        let score = round.score(on: model.course(of: round))
        List {
            Section {
                ForEach(holes, id: \.number) { hole in
                    let strokes = round.strokes[hole.number]
                    let score = strokes.map { Score(strokes: $0, par: hole.par) }
                    let line = row(
                        "\(hole.number)", "\(hole.par)", strokes.map { "\($0)" } ?? "–", score?.toParText ?? "",
                        toPar: score?.toPar)
                    if let onSelect {
                        Button { onSelect(hole.number) } label: { line }
                    } else {
                        line
                    }
                }
            } header: {
                VStack(spacing: 16) {
                    HStack {
                        total("Slagen", round.strokes.isEmpty ? "–" : "\(score.strokes)")
                        total("Tegenover par", round.strokes.isEmpty ? "–" : score.toParText)
                        total("Holes", "\(round.strokes.count)")
                    }
                    row("Hole", "Par", "Slagen", "+/-").font(.subheadline)
                }
                .foregroundStyle(Color.cream)
                .padding(.bottom, 4)
            }
            .creamRows()
            .listRowInsets(EdgeInsets(top: 0, leading: 0, bottom: 0, trailing: 0))
        }
        .forestList()
        .navigationTitle("Scorekaart")
        .navigationBarTitleDisplayMode(.inline)
    }

    private func total(_ title: String, _ value: String) -> some View {
        VStack {
            Text(value).font(.largeTitle.bold()).monospacedDigit()
            Text(title).font(.subheadline)
        }
        .frame(maxWidth: .infinity)
        .accessibilityElement(children: .combine)
    }

    /// Zoals op een papieren kaart: een rondje onder par, een vierkant erboven.
    private func row(_ cells: String..., toPar: Int? = nil) -> some View {
        HStack(spacing: 0) {
            ForEach(Array(cells.enumerated()), id: \.offset) { index, cell in
                Text(cell)
                    .fixedSize()
                    .frame(width: 34, height: 34)
                    .overlay {
                        if index == 2, let toPar, toPar != 0 {
                            RoundedRectangle(cornerRadius: toPar < 0 ? 17 : 6)
                                .stroke(toPar < 0 ? Color.gold : Color.forest.opacity(0.45), lineWidth: 2)
                        }
                    }
                    .frame(maxWidth: .infinity, minHeight: 44)
            }
        }
        .monospacedDigit()
        .contentShape(.rect)
    }
}
