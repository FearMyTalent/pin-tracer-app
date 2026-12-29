import GolfCore
import SwiftUI

/// Een keer invullen: de app rekent er per baan en tee de baanhandicap mee uit.
struct HandicapScreen: View {
    @Environment(AppModel.self) private var model

    var body: some View {
        @Bindable var model = model
        List { HandicapFields(player: $model.player, title: "Mijn handicap") }
            .forestList()
            .navigationTitle("Mijn handicap")
            .navigationBarTitleDisplayMode(.inline)
    }
}

/// Handicap en tabel, voor jezelf of een medespeler.
struct HandicapFields: View {
    @Binding var player: Player
    let title: String
    @FocusState private var editing: Bool
    @State private var text = ""

    var body: some View {
        Section {
            HStack {
                Text("Handicap").font(.title3.bold())
                Spacer()
                TextField("–", text: $text)
                    .keyboardType(.decimalPad)
                    .multilineTextAlignment(.trailing)
                    .font(.title2.bold())
                    .monospacedDigit()
                    .focused($editing)
                    .frame(width: 120, height: 52)
                    .accessibilityLabel("Handicap")
                    .toolbar {
                        // Het cijfertoetsenbord heeft zelf geen klaar-knop.
                        ToolbarItemGroup(placement: .keyboard) {
                            if editing {
                                Spacer()
                                Button("Klaar") { editing = false }
                            }
                        }
                    }
                    .onAppear { text = player.handicap.map(handicapText) ?? "" }
                    // Bij elke toets bewaren, zodat er niets kwijtraakt als je het scherm sluit.
                    .onChange(of: text) { if handicap != player.handicap { player.handicap = handicap } }
            }
            if !text.isEmpty, handicap == nil {
                Text("Vul een getal in van 0 tot en met 54, bijvoorbeeld 18,4.").foregroundStyle(.red)
            }
        } header: {
            SectionTitle(title)
        }
        .creamRows()
        Section {
            genderRow("Heren", .men)
            genderRow("Dames", .women)
        } header: {
            SectionTitle("Handicaptabel")
        } footer: {
            Text("De app rekent hiermee je baanhandicap uit met de tabel van de club, en verdeelt je extra slagen over de holes. Je vult alleen je slagen in; de Stablefordpunten staan op de scorekaart.\n\nDe punten tellen met je volle baanhandicap. Bij een wedstrijd kan de club een percentage gebruiken. Een plushandicap (beter dan 0) kan niet.")
                .font(.subheadline)
                .foregroundStyle(Color.sage)
        }
        .creamRows()
    }

    private var handicap: Double? {
        Double(text.replacing(",", with: ".")).flatMap { (0...54).contains($0) ? $0 : nil }
    }

    private func genderRow(_ title: String, _ gender: Gender) -> some View {
        let isChosen = player.gender == gender
        return Button { player.gender = gender } label: {
            HStack {
                Text(title)
                Spacer()
                if isChosen { Image(systemName: "checkmark").bold().foregroundStyle(Color.pine) }
            }
            .frame(minHeight: 44)
            .contentShape(.rect)
        }
        .accessibilityAddTraits(isChosen ? .isSelected : [])
    }
}

func handicapText(_ handicap: Double) -> String { handicap.formatted(.number.precision(.fractionLength(1)).locale(Locale(identifier: "nl_NL"))) }
