import CoreTransferable
import GolfCore
import SwiftUI

/// De scorekaart als plaatje, bijvoorbeeld voor WhatsApp. Pas gemaakt als de speler op Delen tikt.
struct SharedCard: Transferable {
    let round: Round
    let course: Course

    static var transferRepresentation: some TransferRepresentation {
        DataRepresentation(exportedContentType: .png) { card in
            guard let data = await card.png() else { throw CocoaError(.fileWriteUnknown) }
            return data
        }
        .suggestedFileName("Scorekaart.png")
    }

    @MainActor func png() -> Data? {
        let renderer = ImageRenderer(content: SharedCardView(round: round, course: course))
        renderer.scale = 3
        guard let card = renderer.uiImage else { return nil }
        // Het plaatje valt iets hoger uit dan de kaart. Zonder vulling is dat een wit randje.
        return UIGraphicsImageRenderer(size: card.size, format: card.imageRendererFormat).pngData { context in
            UIColor(.forest).setFill()
            context.fill(CGRect(origin: .zero, size: card.size))
            card.draw(at: .zero)
        }
    }
}

/// Zoals de scorekaart in de app, maar zonder baanhandicap en extra slagen: het plaatje gaat ook naar anderen.
private struct SharedCardView: View {
    let round: Round
    let course: Course

    var body: some View {
        let holes = course.holes.filter { hole in round.loops().contains { $0.holes.contains(hole.number) } }
        let isGroup = !round.partners.isEmpty, points = round.points(on: course), score = round.score(on: course)
        VStack(spacing: 18) {
            VStack(spacing: 2) {
                Text(course.name).font(.serif(38)).lineLimit(1).minimumScaleFactor(0.6)
                Text(round.startedOn, format: .dateTime.weekday(.wide).day().month(.wide).year()).font(.headline).foregroundStyle(Color.photoGold)
            }
            if !isGroup {
                HStack {
                    scoreTotal("Slagen", "\(score.strokes)")
                    scoreTotal("T.o.v. par", score.toParText)
                    if let points { scoreTotal("Punten", "\(points)", .photoGold) }
                    scoreTotal("Holes", "\(round.strokes.count)")
                }
            }
            VStack(spacing: 8) {
                HStack(spacing: 0) {
                    let columns = isGroup ? round.names : ["Slagen", "+/-"] + (points == nil ? [] : ["Punten"])
                    ForEach(Array((["Hole", "Par"] + columns).enumerated()), id: \.offset) { _, title in
                        Text(title).lineLimit(1).minimumScaleFactor(0.6).padding(.horizontal, 2).frame(maxWidth: .infinity)
                    }
                }
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(Color.photoGold)
                VStack(spacing: 0) {
                    ForEach(holes, id: \.number) { hole in
                        if hole.number != holes.first?.number { Divider() }
                        if isGroup {
                            scoreRow(hole, round.seats)
                        } else {
                            scoreRow(hole, [round], [toParText(hole, round)] + (points == nil ? [] : [round.points(on: hole, of: course).map { "\($0)" } ?? "–"]))
                        }
                    }
                    if isGroup {
                        ForEach(round.totals(on: course), id: \.title) { scoreRow($0).background(Color.gold) }
                    }
                }
                .onCream()
                .background(Color.cream)
                .clipShape(.rect(cornerRadius: 24))
            }
            Text("Pin Tracer").font(.serif(24))
        }
        .padding(20)
        .frame(width: 400)
        .foregroundStyle(Color.cream)
        .background { ForestBackground() }
        .environment(\.locale, Locale(identifier: "nl_NL"))
        .dynamicTypeSize(.large)
    }
}
