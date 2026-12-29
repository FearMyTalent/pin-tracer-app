import GolfCore
import SwiftUI

struct Scorecard: View {
    @Environment(AppModel.self) private var model
    let round: Round
    /// Alleen tijdens de ronde: tik op een hole om die te openen en te verbeteren.
    var onSelect: ((Int) -> Void)?
    /// De uitgebreide kaart van een speler uit de groep.
    var name: String?
    @State private var opened: Int?

    private var course: Course { model.course(of: round) }
    private var loops: [Loop] { round.loops(withCurrent: onSelect != nil) }
    private var holes: [Hole] { course.holes.filter { hole in loops.contains { $0.holes.contains(hole.number) } } }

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
        Group {
            if round.partners.isEmpty { single } else { group }
        }
        .forestList()
        .navigationTitle(name ?? "Scorekaart")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            if name == nil, !round.playedHoles.isEmpty {
                ToolbarItem(placement: .topBarTrailing) {
                    ShareLink("Delen", item: SharedCard(round: round, course: course), preview: SharePreview("Scorekaart \(course.name)"))
                        .labelStyle(.iconOnly)
                }
            }
        }
        .navigationDestination(item: $opened) { seat in
            Scorecard(round: round.round(of: seat), name: seat == 0 ? "Mijn kaart" : round.names[seat])
        }
    }

    /// Met medespelers: de slagen naast elkaar. Tik op een naam voor de punten per hole.
    private var group: some View {
        let seats = round.seats
        return List {
            Section {
                ForEach(holes, id: \.number) { hole in
                    let strokes = seats.map { $0.strokes[hole.number] }
                    select(hole, row(
                        ["\(hole.number)", "\(hole.par)"] + strokes.map { $0.map { "\($0)" } ?? "–" },
                        toPar: [nil, nil] + strokes.map { $0.map { $0 - hole.par } }))
                }
                ForEach(round.totals(on: course), id: \.title) { total in
                    row(["", ""] + total.values)
                        .overlay(alignment: .leading) { Text(total.title).padding(.leading, 14) }
                        .bold()
                        .listRowBackground(Color.gold)
                        .accessibilityElement(children: .combine)
                }
            } header: {
                HStack(spacing: 0) {
                    ForEach(["Hole", "Par"], id: \.self) { Text($0).frame(maxWidth: .infinity) }
                    ForEach(Array(round.names.enumerated()), id: \.offset) { seat, name in
                        Button { opened = seat } label: {
                            Text(name).bold().underline().lineLimit(1).minimumScaleFactor(0.6)
                                .padding(.horizontal, 2)
                                .frame(maxWidth: .infinity, minHeight: 44)
                                .contentShape(.rect)
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel("Kaart van \(seat == 0 ? "jou" : name)")
                    }
                }
                .font(.subheadline)
                .foregroundStyle(Color.photoGold)
                .dynamicTypeSize(...DynamicTypeSize.xLarge)
            } footer: {
                Text("Tik op een naam voor de punten per hole.").foregroundStyle(Color.sage)
            }
            .creamRows()
            .listRowInsets(EdgeInsets(top: 0, leading: 0, bottom: 0, trailing: 0))
        }
    }

    @ViewBuilder private func select(_ hole: Hole, _ line: some View) -> some View {
        if let onSelect { Button { onSelect(hole.number) } label: { line } } else { line }
    }

    private var single: some View {
        let score = round.score(on: course), points = round.points(on: course)
        let hasPoints = loops.contains { round.courseHandicap(hole: $0.holes.lowerBound, on: course) != nil }
        return List {
            Section {
                ForEach(holes, id: \.number) { hole in
                    let strokes = round.strokes[hole.number]
                    let score = strokes.map { Score(strokes: $0, par: hole.par) }
                    let cells = ["\(hole.number)", "\(hole.par)", strokes.map { "\($0)" } ?? "–", score?.toParText ?? ""]
                    select(hole, row(hasPoints ? cells + stableford(hole) : cells, toPar: [nil, nil, score?.toPar]))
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
    private func row(_ cells: [String], toPar: [Int?] = []) -> some View {
        HStack(spacing: 0) {
            ForEach(Array(cells.enumerated()), id: \.offset) { index, cell in
                Text(cell)
                    .fixedSize()
                    .frame(width: 34, height: 34)
                    .background {
                        if index < toPar.count, let toPar = toPar[index], toPar != 0 {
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
