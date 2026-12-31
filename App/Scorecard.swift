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
    @AppStorage("showsPenalties") private var showsPenalties = true
    @AppStorage("showsPutts") private var showsPutts = false

    private var course: Course { model.course(of: round) }
    private var loops: [Loop] { round.loops(withCurrent: onSelect != nil) }
    private var holes: [Hole] { course.holes.filter { hole in loops.contains { $0.holes.contains(hole.number) } } }

    /// Baanhandicap, per lus als je geen 18 holes speelt.
    private var handicapLine: String? {
        guard round.player?.handicap != nil else {
            return onSelect == nil ? nil : "Vul bij Meer je handicap in voor Stablefordpunten."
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
                    let card = SharedCard(round: round, course: course)
                    ShareLink("Delen", item: card, preview: SharePreview("Scorekaart \(course.name)", image: card))
                        .labelStyle(.iconOnly)
                        .buttonStyle(.borderedProminent)
                        .tint(.pine)
                        .foregroundStyle(Color.cream)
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
                    select(hole, scoreRow(hole, seats))
                }
                ForEach(round.totals(on: course) + kindTotals(seats), id: \.title) { total in
                    scoreRow(total).listRowBackground(Color.gold)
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
                .font(.subheadline.weight(.medium))
                .foregroundStyle(Color.photoGold)
                .dynamicTypeSize(...DynamicTypeSize.xLarge)
            } footer: {
                Text("Tik op een naam voor de punten per hole.").smallPrint()
            }
            .creamRows()
            .listRowInsets(EdgeInsets(top: 0, leading: 0, bottom: 0, trailing: 0))
        }
    }

    @ViewBuilder private func select(_ hole: Hole, _ line: some View) -> some View {
        if let onSelect { Button { onSelect(hole.number) } label: { line } } else { line }
    }

    /// Kolommen achter de punten: wat aan staat bij Info en instellingen, en wat in deze ronde al is geteld.
    private var kinds: [(title: String, kind: StrokeKind, isOn: Bool)] {
        let all: [(title: String, kind: StrokeKind, isOn: Bool)] = [("Straf", .penalty, showsPenalties), ("Chip", .chip, showsPutts), ("Putt", .putt, showsPutts)]
        return all.filter { $0.isOn || round.count($0.kind) > 0 }
    }

    private var single: some View {
        let score = round.score(on: course), points = round.points(on: course)
        let hasPoints = loops.contains { round.courseHandicap(hole: $0.holes.lowerBound, on: course) != nil }
        let kinds = self.kinds, isWide = !kinds.isEmpty
        var titles = ["Hole", "Par", isWide ? "Slag" : "Slagen", "+/-"]
        var totals = round.strokes.isEmpty ? ["–", "–", "–"] : ["\(score.strokes - score.toPar)", "\(score.strokes)", score.toParText]
        if hasPoints {
            titles += ["Extra", isWide ? "Punt" : "Punten"]
            totals += ["", points.map { "\($0)" } ?? "–"]
        }
        titles += kinds.map(\.title)
        totals += kinds.map { "\(round.count($0.kind))" }
        let spoken = zip(titles.dropFirst(), totals).filter { !$1.isEmpty }.map { "\($0) \($1)" }.joined(separator: ", ")
        return List {
            Section {
                ForEach(holes, id: \.number) { hole in
                    let counts = kinds.map { round.count($0.kind, onHole: hole.number) }.map { $0 > 0 ? "\($0)" : "–" }
                    select(hole, scoreRow(hole, [round], [toParText(hole, round)] + (hasPoints ? stableford(hole) : []) + counts, boldLast: kinds.count))
                        .listRowBackground(shaded(.cream, .sage.opacity(0.24), last: kinds.count, of: titles.count))
                }
                scoreRow([""] + totals)
                    .overlay(alignment: .leading) { Text("Totaal").font(isWide ? .caption : .subheadline).padding(.leading, isWide ? 5 : 12) }
                    .bold()
                    .dynamicTypeSize(...DynamicTypeSize.large)
                    .listRowBackground(shaded(.gold, .forest.opacity(0.12), last: kinds.count, of: titles.count))
                    .accessibilityElement(children: .ignore)
                    .accessibilityLabel("Totaal: \(spoken)")
            } header: {
                VStack(spacing: 16) {
                    HStack {
                        scoreTotal("Slagen", round.strokes.isEmpty ? "–" : "\(score.strokes)")
                        scoreTotal("T.o.v. par", round.strokes.isEmpty ? "–" : score.toParText)
                        if hasPoints { scoreTotal("Punten", points.map { "\($0)" } ?? "–", .photoGold) }
                        scoreTotal("Holes", "\(round.strokes.count)")
                    }
                    if let handicapLine { Text(handicapLine).font(.subheadline.weight(.medium)).multilineTextAlignment(.center) }
                    scoreRow(titles).font((isWide ? Font.footnote : .subheadline).weight(.medium)).foregroundStyle(Color.photoGold)
                        .dynamicTypeSize(...(isWide ? DynamicTypeSize.large : .xLarge))
                }
                .foregroundStyle(Color.cream)
                .padding(.bottom, 4)
            }
            .creamRows()
            .listRowInsets(EdgeInsets(top: 0, leading: 0, bottom: 0, trailing: 0))
        }
    }

    /// Achtergrond van een regel, met de laatste kolommen iets donkerder.
    private func shaded(_ color: Color, _ shade: Color, last: Int, of columns: Int) -> some View {
        HStack(spacing: 0) {
            ForEach(0..<columns, id: \.self) { $0 < columns - last ? Color.clear : shade }
        }
        .background(color)
    }

    private func stableford(_ hole: Hole) -> [String] {
        [round.extraStrokes(on: hole, of: course), round.points(on: hole, of: course)].map { $0.map { "\($0)" } ?? "–" }
    }
}

@MainActor func scoreTotal(_ title: String, _ value: String, _ color: Color = .cream) -> some View {
    VStack {
        Text(value).font(.largeTitle.bold()).monospacedDigit().foregroundStyle(color)
        Text(title).font(.subheadline.weight(.medium))
    }
    .frame(maxWidth: .infinity)
    .accessibilityElement(children: .combine)
}

/// Zoals op een papieren kaart: een rondje onder par, een vierkant erboven.
@MainActor func scoreRow(_ cells: [String], toPar: [Int?] = [], boldLast: Int = 0) -> some View {
    HStack(spacing: 0) {
        ForEach(Array(cells.enumerated()), id: \.offset) { index, cell in
            Text(cell)
                .fontWeight(index < cells.count - boldLast ? nil : .bold)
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
    // Groter past niet: tot negen kolommen naast elkaar.
    .dynamicTypeSize(...DynamicTypeSize.xLarge)
    .contentShape(.rect)
}

/// Regel van een hole: de slagen van elke speler, en wat er nog achter komt.
@MainActor func scoreRow(_ hole: Hole, _ seats: [Round], _ more: [String] = [], boldLast: Int = 0) -> some View {
    let strokes = seats.map { $0.strokes[hole.number] }
    return scoreRow(
        ["\(hole.number)", "\(hole.par)"] + strokes.map { $0.map { "\($0)" } ?? "–" } + more,
        toPar: [nil, nil] + strokes.map { $0.map { $0 - hole.par } }, boldLast: boldLast)
}

/// Gouden regel onder de holes, met een waarde per speler.
@MainActor func scoreRow(_ total: (title: String, values: [String])) -> some View {
    scoreRow(["", ""] + total.values)
        .overlay(alignment: .leading) { Text(total.title).padding(.leading, 14) }
        .bold()
        .accessibilityElement(children: .combine)
}

func toParText(_ hole: Hole, _ round: Round) -> String {
    round.strokes[hole.number].map { Score(strokes: $0, par: hole.par).toParText } ?? ""
}
