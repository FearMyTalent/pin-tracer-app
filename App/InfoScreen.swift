import GolfCore
import SwiftUI

struct InfoScreen: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss
    @AppStorage("showsBunkers") private var showsBunkers = true
    @AppStorage("showsWater") private var showsWater = true
    @AppStorage("showsLines") private var showsLines = true
    @AppStorage("showsHazards") private var showsHazards = false
    @AppStorage("showsClubs") private var showsClubs = true
    @AppStorage("showsSimple") private var showsSimple = false

    var body: some View {
        NavigationStack {
            List {
                Section {
                    TeePicker(tees: model.course.tees, tee: Binding {
                        model.round?.tee ?? model.tee
                    } set: {
                        model.round?.tee = $0
                        model.tee = $0
                    })
                } header: {
                    SectionTitle("Van welke tee speel je?")
                }
                .creamRows()
                Section {
                    Toggle("Eenvoudig scherm", isOn: $showsSimple)
                } footer: {
                    Text("Alleen de meters in het groot, je slagen en de scorekaart. De kaart open je met een knop.").foregroundStyle(Color.sage)
                }
                .creamRows()
                Section {
                    Toggle("Bunkers op de kaart", isOn: $showsBunkers)
                    Toggle("Water op de kaart", isOn: $showsWater)
                    Toggle("Gele afstandslijnen", isOn: $showsLines)
                    Toggle("Afstand tot bunkers en water", isOn: $showsHazards)
                    Toggle("Clubs en advies", isOn: $showsClubs)
                } header: {
                    SectionTitle("Op het scherm")
                } footer: {
                    Text("Zet clubs en advies uit bij wedstrijden en rondes voor je handicap. Clubadvies mag dan niet (golfregel 4.3a).").foregroundStyle(Color.sage)
                }
                .creamRows()
                Section {
                    Text("De afstand geldt vanaf je telefoon, niet vanaf de bal. Loop na je slag naar je bal: de app meet elke seconde opnieuw.")
                    Text("De app ziet niet dat je slaat. Tik zelf op + bij elke slag.")
                    Text("Tik op de kaart om te meten hoe ver iets is. Tik op het witte richtpunt om de meting weg te halen.")
                    Text("Komt de club van het advies in het water of een bunker, dan noemt de app een andere. Hij gaat uit van een rechte slag met de afstand uit Mijn tas.")
                    Text("Klopt de afstand niet of hangt hij vast? Tik op de knop GPS en wacht een paar seconden.")
                    Text("Helpt dat niet? Dubbeltik op de kaart waar je staat. De afstand geldt dan vanaf dat punt, tot je op Losmaken tikt of naar een andere hole gaat.")
                } header: {
                    SectionTitle("Zo werkt het")
                }
                .creamRows()
                Section {
                    Link("Baan: © OpenStreetMap-bijdragers (ODbL)", destination: URL(string: "https://www.openstreetmap.org/copyright")!)
                    Link("Luchtfoto 2026: PDOK / Beeldmateriaal.nl (CC BY 4.0)", destination: URL(string: "https://www.pdok.nl")!)
                    LabeledContent("Baan gecontroleerd op", value: model.course.checkedOn)
                    Text("Lettertype: Cormorant Garamond (SIL Open Font License)")
                } header: {
                    SectionTitle("Bronnen")
                }
                .creamRows()
            }
            .forestList()
            .navigationTitle("Info en instellingen")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Sluit") { dismiss() } } }
        }
    }
}
