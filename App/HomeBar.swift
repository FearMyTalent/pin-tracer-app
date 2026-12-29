import SwiftUI

enum HomeTab: String, CaseIterable {
    case courses = "Banen", rounds = "Rondes", bag = "Tas", more = "Meer"

    var symbol: String {
        switch self {
        case .courses: "flag.fill"
        case .rounds: "list.clipboard.fill"
        case .bag: "figure.golf"
        case .more: "gearshape.fill"
        }
    }
}

/// Zwevende balk onder het beginscherm. Eigen kleuren: het glas van iOS wordt wit boven de crème kaarten.
struct HomeBar: View {
    @Binding var tab: HomeTab
    /// Klein tijdens het scrollen: alleen het gekozen tabblad blijft over.
    @Binding var isSmall: Bool
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Namespace private var space

    var body: some View {
        HStack(spacing: 0) {
            ForEach(HomeTab.allCases, id: \.self) { item in
                let isChosen = item == tab
                if isChosen || !isSmall {
                    Button {
                        if isSmall { isSmall = false } else { tab = item }
                    } label: {
                        VStack(spacing: 2) {
                            Image(systemName: item.symbol).font(.title3.bold()).frame(height: 24)
                            if !isSmall { Text(item.rawValue).font(.caption.bold()).lineLimit(1) }
                        }
                        .foregroundStyle(isChosen ? Color.forest : Color.cream)
                        .frame(maxWidth: isSmall ? 56 : .infinity, minHeight: 52)
                        .background {
                            if isChosen { Capsule().fill(Color.photoGold).matchedGeometryEffect(id: "chosen", in: space) }
                        }
                        .contentShape(.capsule)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(isSmall ? "Toon de tabbladen" : item.rawValue)
                    .accessibilityAddTraits(isChosen ? .isSelected : [])
                }
            }
        }
        .padding(5)
        .background {
            Capsule().fill(Color.pine)
                .stroke(Color.cream.opacity(0.18), lineWidth: 1)
                .shadow(color: .black.opacity(0.4), radius: 10, y: 4)
        }
        .frame(maxWidth: 380, alignment: isSmall ? .leading : .center)
        .frame(maxWidth: .infinity, alignment: isSmall ? .leading : .center)
        .padding(.horizontal, 20)
        .padding(.bottom, 4)
        .dynamicTypeSize(...DynamicTypeSize.xLarge)
        .animation(reduceMotion ? nil : .snappy(duration: 0.3), value: isSmall)
        .animation(reduceMotion ? nil : .snappy(duration: 0.3), value: tab)
    }
}

extension View {
    /// Een lijst onder de zwevende balk: naar beneden scrollen maakt de balk klein, naar boven weer groot.
    func aboveBar(isSmall: Binding<Bool>) -> some View {
        contentMargins(.bottom, 88, for: .scrollContent)
            // In stappen van 48 punten: zo tekent het scherm niet bij elk beeld opnieuw. Doorveren aan het eind telt niet mee.
            .onScrollGeometryChange(for: Int.self) { place in
                let insets = place.contentInsets.top + place.contentInsets.bottom
                let end = place.contentSize.height + insets - place.containerSize.height
                let top: CGFloat = place.contentOffset.y + place.contentInsets.top
                return Int(max(0, min(top, end)) / 48)
            } action: { old, new in
                isSmall.wrappedValue = new > old
            }
    }
}
