import GolfCore
import CoreText
import SwiftUI

extension Color {
    static let forest = Color(red: 0.078, green: 0.176, blue: 0.141)
    /// Bijschriften op crème. Het gewone grijs is in de zon te licht.
    static let caption = Color.forest.opacity(0.85)
    static let pine = Color(red: 0.157, green: 0.329, blue: 0.263)
    static let sage = Color(red: 0.635, green: 0.725, blue: 0.692)
    static let cream = Color(red: 0.969, green: 0.961, blue: 0.937)
    /// Alleen voor vlakken met donkere tekst en voor sierlijnen.
    static let gold = Color(red: 0.718, green: 0.608, blue: 0.388)
    /// Lichter goud, voor de luchtfoto en voor tekst op bosgroen: daar valt het gewone goud weg.
    static let photoGold = Color(red: 0.98, green: 0.85, blue: 0.55)
    /// Rand om het water op de luchtfoto.
    static let water = Color(red: 0.35, green: 0.72, blue: 1)
    /// Knoppen op de luchtfoto. Bijna dicht, zodat ze in de zon leesbaar blijven.
    static let overPhoto = Color.forest.opacity(0.9)
}

/// Cormorant Garamond, zie Fonts/OFL.txt. Alleen voor titels: de cijfers springen in dit lettertype.
extension Font {
    static func serif(_ size: CGFloat) -> Font { .custom("CormorantGaramond-SemiBold", size: size, relativeTo: .title) }

    @MainActor static func prepare() {
        if let file = Bundle.main.url(forResource: "CormorantGaramond-SemiBold", withExtension: "ttf") {
            CTFontManagerRegisterFontsForURL(file as CFURL, .process, nil)
        }
        let bar = UINavigationBarAppearance(), cream = UIColor(Color.cream)
        // Dicht, anders schuiven de crème vlakken achter de crème titel.
        bar.configureWithOpaqueBackground()
        bar.backgroundColor = UIColor(Color.forest)
        bar.shadowColor = .clear
        if let large = UIFont(name: "CormorantGaramond-SemiBold", size: 40), let small = UIFont(name: "CormorantGaramond-SemiBold", size: 24) {
            bar.largeTitleTextAttributes = [.font: large, .foregroundColor: cream]
            bar.titleTextAttributes = [.font: small, .foregroundColor: cream]
        }
        UINavigationBar.appearance().standardAppearance = bar
        UINavigationBar.appearance().scrollEdgeAppearance = bar
    }
}

/// Kop boven een blok, met een gouden lijn ernaast.
struct SectionTitle: View {
    let text: String
    init(_ text: String) { self.text = text }

    var body: some View {
        HStack(spacing: 12) {
            Text(text.uppercased())
                .font(.footnote.weight(.semibold))
                .tracking(2)
                .foregroundStyle(Color.photoGold)
                .fixedSize()
                .accessibilityLabel(text)
            Rectangle().fill(Color.gold.opacity(0.7)).frame(height: 1)
        }
        .padding(.bottom, 2)
        // Begint op dezelfde lijn als de titel en de blokken.
        .listRowInsets(.horizontal, 0)
    }
}

extension Tee {
    var color: Color {
        switch self {
        case .white: .white
        case .yellow: .yellow
        case .blue: .blue
        case .red: .red
        case .orange: .orange
        }
    }
}

/// Bosgroen met hoogtelijnen.
struct ForestBackground: View {
    var body: some View {
        Color.forest
            .overlay { Image("contours").resizable().scaledToFill().opacity(0.09).accessibilityHidden(true) }
            .clipped()
            .ignoresSafeArea()
    }
}

extension View {
    /// Achtergrond van alle lijsten.
    func forestList() -> some View {
        scrollContentBackground(.hidden).background { ForestBackground() }
    }

    /// Donkere tekst op een crème vlak, terwijl de app zelf donker blijft.
    func onCream() -> some View {
        foregroundStyle(Color.forest).tint(.pine).environment(\.colorScheme, .light)
    }

    /// Uitleg onder een blok. Stevig en licht, voor in de zon.
    func smallPrint() -> some View {
        font(.subheadline.weight(.semibold)).foregroundStyle(Color.cream.opacity(0.88))
    }

    /// Sluit het toetsenbord met "Klaar" rechtsboven, of door te scrollen. Een knop boven het toetsenbord ontbreekt soms.
    func closesKeyboard() -> some View { modifier(KeyboardCloser()) }

    /// Een blok in een lijst.
    func creamRows() -> some View { listRowBackground(Color.cream).onCream() }
}

/// Knop in de bovenbalk. Eigen kleuren: het glas van iOS wordt wit boven een crème kaart.
/// De tekstkleur staat op de tekst zelf: op de knop maakt iOS er zwart van boven het groen.
struct BarButton: View {
    let title: String
    let action: () -> Void

    var body: some View {
        Button(action: action) { Text(title).foregroundStyle(Color.cream) }.buttonStyle(.borderedProminent).tint(.pine)
    }
}

private struct KeyboardCloser: ViewModifier {
    @State private var isOpen = false

    func body(content: Content) -> some View {
        content
            .scrollDismissesKeyboard(.immediately)
            .onReceive(NotificationCenter.default.publisher(for: UIResponder.keyboardWillShowNotification)) { _ in isOpen = true }
            .onReceive(NotificationCenter.default.publisher(for: UIResponder.keyboardWillHideNotification)) { _ in isOpen = false }
            .toolbar {
                if isOpen {
                    ToolbarItem(placement: .topBarTrailing) {
                        Button("Klaar") {
                            UIApplication.shared.sendAction(#selector(UIResponder.resignFirstResponder), to: nil, from: nil, for: nil)
                        }
                        // Eigen kleur: anders kiest iOS bij Mijn tas wit op lichtgrijs.
                        .buttonStyle(.borderedProminent)
                        .tint(.gold)
                        .foregroundStyle(Color.forest)
                    }
                }
            }
    }
}

/// Welke tee bij deze handicap past. Leeg zonder handicap.
struct TeeAdvice: View {
    let player: Player
    let tees: [Tee]

    var body: some View {
        if let tee = player.advisedTee(from: tees) {
            HStack(spacing: 10) {
                Circle().fill(tee.color)
                    .stroke(Color.forest.opacity(0.3), lineWidth: 1)
                    .frame(width: 22, height: 22)
                    .accessibilityHidden(true)
                Text("Advies bij deze handicap: tee \(tee.label.lowercased())").font(.callout.weight(.semibold))
            }
        }
    }
}

/// Grote titel als eerste regel van een lijst. De grote titel van iOS zelf verdwijnt als je terugveegt en halverwege loslaat.
struct LargeTitle: View {
    let text: String
    init(_ text: String) { self.text = text }

    var body: some View {
        Section {
            Text(text).font(.serif(40))
                .foregroundStyle(Color.cream)
                .accessibilityAddTraits(.isHeader)
                .listRowInsets(EdgeInsets())
                .listRowBackground(Color.clear)
        }
    }
}

struct TeePicker: View {
    let tees: [Tee]
    @Binding var tee: Tee

    var body: some View {
        HStack(spacing: 0) {
            ForEach(tees, id: \.self) { option in
                let isChosen = option == tee
                Button { tee = option } label: {
                    VStack(spacing: 6) {
                        Circle().fill(option.color)
                            .stroke(Color.forest.opacity(isChosen ? 0.6 : 0.3), lineWidth: isChosen ? 1.5 : 1)
                            .frame(width: isChosen ? 38 : 30, height: isChosen ? 38 : 30)
                            .overlay {
                                if isChosen { Image(systemName: "checkmark").font(.body.weight(.heavy)) }
                            }
                            .frame(width: 40, height: 40)
                        Text(option.label).font(.subheadline.weight(isChosen ? .bold : .regular))
                            .lineLimit(1)
                            .minimumScaleFactor(0.6)
                    }
                    .frame(maxWidth: .infinity)
                    .contentShape(.rect)
                }
                .buttonStyle(.plain)
                .accessibilityLabel(option.label)
                .accessibilityAddTraits(isChosen ? .isSelected : [])
            }
        }
        .padding(.vertical, 6)
    }
}
