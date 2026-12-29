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
        renderer.scale = 2
        return renderer.uiImage?.pngData()
    }
}

private struct SharedCardView: View {
    let round: Round
    let course: Course

    var body: some View {
        let seats = round.seats, names = round.names
        let holes = course.holes.filter { hole in round.loops().contains { $0.holes.contains(hole.number) } }
        VStack(spacing: 18) {
            VStack(spacing: 2) {
                Text(course.name).font(.serif(38)).lineLimit(1).minimumScaleFactor(0.6)
                Text(round.startedOn, format: .dateTime.weekday(.wide).day().month(.wide).year()).font(.headline).foregroundStyle(Color.photoGold)
            }
            VStack(spacing: 0) {
                line(["Hole", "Par"] + (seats.count == 1 ? ["Slagen"] : names)).font(.headline)
                ForEach(holes, id: \.number) { hole in
                    Divider()
                    line(["\(hole.number)", "\(hole.par)"] + seats.map { $0.strokes[hole.number].map { "\($0)" } ?? "–" })
                }
                Rectangle().fill(Color.gold).frame(height: 2)
                ForEach(round.totals(on: course), id: \.title) { total in
                    line([total.title, ""] + total.values).font(.headline)
                }
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 8)
            .foregroundStyle(Color.forest)
            .background(Color.cream, in: .rect(cornerRadius: 24))
            Text("Pin Tracer").font(.serif(24))
        }
        .padding(24)
        .frame(width: 480)
        .foregroundStyle(Color.cream)
        .background { ForestBackground() }
        .environment(\.colorScheme, .light)
        .environment(\.locale, Locale(identifier: "nl_NL"))
        .dynamicTypeSize(.large)
    }

    private func line(_ cells: [String]) -> some View {
        HStack(spacing: 4) {
            ForEach(Array(cells.enumerated()), id: \.offset) { index, cell in
                // "T.o.v. par" loopt door over de lege kolom ernaast.
                Text(cell).lineLimit(1).minimumScaleFactor(0.5).fixedSize(horizontal: index == 0, vertical: false)
                    .frame(width: index == 0 ? 50 : index == 1 ? 40 : nil, alignment: index == 0 ? .leading : .center)
                    .frame(maxWidth: index > 1 ? .infinity : nil)
            }
        }
        .monospacedDigit()
        .frame(height: 32)
    }
}
