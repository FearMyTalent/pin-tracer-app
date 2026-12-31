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
    @AppStorage("showsWind") private var showsWind = true
    @AppStorage("showsCaddie") private var showsCaddie = true
    @AppStorage("showsSlope") private var showsSlope = true
    @AppStorage("showsPenalties") private var showsPenalties = true
    @AppStorage("showsPutts") private var showsPutts = false
    @AppStorage("measuresShots") private var measuresShots = false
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
                    Text("Alleen de meters in het groot, je slagen en de scorekaart. De kaart open je met een knop.").smallPrint()
                }
                .creamRows()
                Section {
                    Toggle("Bunkers op de kaart", isOn: $showsBunkers)
                    Toggle("Water op de kaart", isOn: $showsWater)
                    Toggle("Gele afstandslijnen", isOn: $showsLines)
                    Toggle("Afstand tot bunkers en water", isOn: $showsHazards)
                    Toggle("Clubs en advies", isOn: $showsClubs)
                    Toggle("Caddie", isOn: $showsCaddie).disabled(!showsClubs)
                    Toggle("Wind en kou in het advies", isOn: $showsWind).disabled(!showsClubs)
                    Toggle("Helling van de green", isOn: $showsSlope).disabled(!showsClubs)
                } header: {
                    SectionTitle("Op het scherm")
                } footer: {
                    Text("Zet clubs en advies uit bij wedstrijden en rondes voor je handicap. Clubadvies mag dan niet (golfregel 4.3a). De wind en de helling gaan dan ook uit.").smallPrint()
                }
                .creamRows()
                Section {
                    Toggle("Strafslagen", isOn: $showsPenalties)
                    Toggle("Chips en putts", isOn: $showsPutts)
                } header: {
                    SectionTitle("Knoppen bij je slagen")
                } footer: {
                    Text("Elke tik telt als één slag. Op de scorekaart krijgen ze een eigen kolom, met de totalen onderaan.").smallPrint()
                }
                .creamRows()
                Section {
                    Toggle("Slagen meten", isOn: $measuresShots)
                } footer: {
                    Text("Tik op + waar je slaat, voordat je wegloopt. Bij je volgende + zie je hoe ver je vorige slag ging. In Mijn tas staat na 5 slagen je echte afstand per club.").smallPrint()
                }
                .creamRows()
                Section {
                    Text("De afstand geldt vanaf je telefoon, niet vanaf de bal. Loop na je slag naar je bal: de app meet elke seconde opnieuw.")
                    Text("De app ziet niet dat je slaat. Tik zelf op + bij elke slag.")
                    Text("Bal in het water? Tik op + voor je slag en op Strafslag voor de straf. Min haalt weg wat je als laatste hebt ingevoerd.")
                    Text("Slagen meten gaat uit van de club van het advies. Sloeg je een andere? Tik op de gouden knop met de club. Je slag naar de green telt alleen mee als je daar bij je bal je eerste putt aantikt. Missers en slagen met een strafslag ertussen tellen niet mee.")
                    Text("Veeg over het witte vlak naar de vorige of volgende hole. Tik op het holenummer voor alle holes.")
                    Text("Houd + ingedrukt om par in te vullen, of een slag met strafslag. Houd op het beginscherm een baan ingedrukt om meteen te beginnen.")
                    Text("Tik op de kaart om te meten hoe ver iets is. Tik op het witte richtpunt om de meting weg te halen.")
                    Text("Tik op Green voor de helling: donkergroen is vlak, goud is steiler en roestbruin is 4 graden of meer. De pijlen wijzen naar beneden, een stip is bijna vlak. Tussen twee lijnen zit 10 cm hoogte. Kleine glooiingen zie je niet, en een green die na 2022 is verbouwd klopt niet. Hole 2 van De Loonsche Duynen is nieuwer dan de meting: daar zie je geen helling.")
                    Text("Sleep daar de vlag naar waar hij vandaag staat. Het grote getal en het advies gelden dan tot de vlag. Naast de green loslaten zet hem terug in het midden.")
                    Text("Caddie uit: het advies is de club die het best bij de afstand past. De driver krijg je alleen vanaf de tee.")
                    Text("Caddie aan: het advies denkt met je mee en vertelt waarom. Ook een slag die 10% korter komt of scheef gaat telt mee, net als water, bunkers en out of bounds. Daarom is het soms een langere club, en met water achter de green een kortere. Is de fairway smal of ligt er water of OB langs, dan is het vaak geen driver.")
                    Text("Voor out of bounds gebruikt de app de grens van het baanterrein. Witte palen op de baan zelf kent hij niet. Bij De Bonte Bij ontbreken die grens en de fairways op de kaart.")
                    Text("Wil je bewust kort blijven? Tik op de kaart waar je heen wilt: het advies geldt dan voor dat punt, tot je volgende slag of tot je het weghaalt.")
                    Text("In een bunker bij de green is het advies van de caddie je sand wedge, of een langere wedge als de vlag verder weg staat. Ver van de green krijg je geen hout, hybride of lang ijzer. De app ziet niet hoe hoog de rand is, of er bomen staan en of je in hoog gras ligt. Net naast de green op kort gras is putten vaak veiliger dan chippen.")
                    Text("Vul in Mijn tas je gemiddelde afstand in, niet je beste slag. Anders kom je steeds te kort.")
                    Text("Het advies rekent met wind en kou. Pijltje omhoog is wind mee. Het is een verwachting voor de omgeving, elke 5 minuten opgehaald: tussen de bomen kan het anders zijn. Zonder internet tellen wind en kou niet mee.")
                    Text("Sta je bij de volgende tee, dan vraagt de app of je verder wilt. Dat kan alleen als de app open is.")
                    Text("Klopt de afstand niet of hangt hij vast? Tik op de gouden knop en kies GPS opnieuw.")
                    Text("Helpt dat niet? Dubbeltik op de kaart waar je staat. De afstand geldt dan vanaf dat punt, tot je op Losmaken tikt of naar een andere hole gaat.")
                } header: {
                    SectionTitle("Zo werkt het")
                }
                .creamRows()
                Section {
                    Link("Baan: © OpenStreetMap-bijdragers (ODbL)", destination: URL(string: "https://www.openstreetmap.org/copyright")!)
                    Link("Luchtfoto 2026: PDOK / Beeldmateriaal.nl (CC BY 4.0)", destination: URL(string: "https://www.pdok.nl")!)
                    Link("Helling: Actueel Hoogtebestand Nederland 4, gemeten 2020-2022, via PDOK (CC0)", destination: URL(string: "https://www.ahn.nl")!)
                    Link("Wind: Open-Meteo.com (CC BY 4.0). De app stuurt alleen de plek van de baan.", destination: URL(string: "https://open-meteo.com")!)
                    if model.round != nil { LabeledContent("Baan gecontroleerd op", value: model.course.checkedOn) }
                    Text("Lettertype: Cormorant Garamond (SIL Open Font License)")
                } header: {
                    SectionTitle("Bronnen")
                }
                .creamRows()
            }
            .forestList()
            .navigationTitle("Info en instellingen")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { BarButton(title: "Sluit") { dismiss() } } }
        }
    }
}
