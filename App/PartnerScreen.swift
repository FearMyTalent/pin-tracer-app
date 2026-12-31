import GolfCore
import SwiftUI

/// Een medespeler toevoegen of wijzigen.
struct PartnerScreen: View {
    @Environment(\.dismiss) private var dismiss
    @State var partner: Partner
    let course: Course
    let onSave: (Partner) -> Void

    private var name: String { partner.name.trimmingCharacters(in: .whitespacesAndNewlines) }

    var body: some View {
        NavigationStack {
            List {
                Section {
                    TextField("Naam", text: $partner.name)
                        .font(.title3.bold())
                        .autocorrectionDisabled()
                        .frame(minHeight: 44)
                } header: {
                    SectionTitle("Naam")
                }
                .creamRows()
                Section {
                    TeePicker(tees: course.tees, tee: $partner.tee)
                } header: {
                    SectionTitle("Tee")
                }
                .creamRows()
                HandicapFields(player: $partner.player, title: "Handicap, als je punten wilt", tees: course.tees)
            }
            .forestList()
            .closesKeyboard()
            // Kort: tijdens het typen staan er drie knoppen naast.
            .navigationTitle("Speler")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Annuleer") { dismiss() }.barButton() }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Bewaar") {
                        partner.name = name
                        onSave(partner)
                        dismiss()
                    }
                    .barButton()
                    .disabled(name.isEmpty)
                }
            }
        }
    }
}
