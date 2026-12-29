import GolfCore
import SwiftUI

struct Scorecard: View {
    @Environment(AppModel.self) private var model
    let round: Round
    /// Alleen tijdens de ronde: tik op een hole om die te openen en te verbeteren.
    var onSelect: ((Int) -> Void)?

    private var course: Course { model.course(of: round) }
    private var loops: [Loop] {
        [.a, .b].filter { loop in round.isFull || (onSelect != nil && loop == round.loop) || round.strokes.keys.contains { loop.holes.contains($0) } }
    }

    /// Baanhandicap, per lus als je geen 18 holes speelt.
    private var handicapLine: String? {
        guard round.player?.handicap != nil else {
            return onSelect == nil ? nil : "Vul op het beginscherm je handicap in voor Stablefordpunten."
        }
        let known = (round.isFull ? [round.loop] : loops).compactMap { loop in
            round.courseHandicap(hole: loop.holes.lowerBound, on: course).map { (loop, $0) }
        }
        guard !known.isEmpty else { return "Geen Stablefordpunten: de app heeft geen handicaptabel voor deze tee." }
        return "Baanhandicap " + known.map { known.count == 1 ? "\($1)" : "\($1) (\(course.label($0)))" }.joined(separator: " en ")
    }

    var body: some View {
        let score = round.score(on: course), points = round.points(on: course)
        let hasPoints = loops.contains { round.courseHandicap(hole: $0.holes.lowerBound, on: course) != nil }
        List {
            Section {
                ForEach(course.holes.filter { hole in loops.contains { $0.holes.contains(hole.number) } }, id: \.number) { hole in
                    let strokes = round.strokes[hole.number]
                    let score = strokes.map { Score(strokes: $0, par: hole.par) }
                    let cells = ["\(hole.number)", "\(hole.par)", strokes.map { "\($0)" } ?? "–", score?.toParText ?? ""]
                    let line = row(hasPoints ? cells + stableford(hole) : cells, toPar: score?.toPar)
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
                        total("T.o.v. par", round.strokes.isEmpty ? "–" : score.toParText)
                        if hasPoints { total("Punten", points.map { "\($0)" } ?? "–", .photoGold) }
                        total("Holes", "\(round.strokes.count)")
                    }
                    if let handicapLine { Text(handicapLine).font(.subheadline).multilineTextAlignment(.center) }
                    row(["Hole", "Par", "Slagen", "+/-"] + (hasPoints ? ["Extra", "Punten"] : [])).font(.subheadline).foregroundStyle(Color.photoGold)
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

    private func stableford(_ hole: Hole) -> [String] {
        [round.extraStrokes(on: hole, of: course), round.points(on: hole, of: course)].map { $0.map { "\($0)" } ?? "–" }
    }

    private func total(_ title: String, _ value: String, _ color: Color = .cream) -> some View {
        VStack {
            Text(value).font(.largeTitle.bold()).monospacedDigit().foregroundStyle(color)
            Text(title).font(.subheadline)
        }
        .frame(maxWidth: .infinity)
        .accessibilityElement(children: .combine)
    }

    /// Zoals op een papieren kaart: een rondje onder par, een vierkant erboven.
    private func row(_ cells: [String], toPar: Int? = nil) -> some View {
        HStack(spacing: 0) {
            ForEach(Array(cells.enumerated()), id: \.offset) { index, cell in
                Text(cell)
                    .fixedSize()
                    .frame(width: 34, height: 34)
                    .background {
                        if index == 2, let toPar, toPar != 0 {
                            if toPar < 0 {
                                Circle().fill(Color.gold)
                            } else {
                                RoundedRectangle(cornerRadius: 6).stroke(Color.forest.opacity(0.45), lineWidth: 2)
                            }
                        }
                    }
                    .frame(maxWidth: .infinity, minHeight: 44)
            }
        }
        .monospacedDigit()
        // Groter past niet: zes kolommen naast elkaar.
        .dynamicTypeSize(...DynamicTypeSize.xLarge)
        .contentShape(.rect)
    }
}
