import SwiftUI

/// Wat er per versie nieuw is. Nieuwe versie: bovenaan toevoegen en MARKETING_VERSION in project.yml ophogen.
struct ChangelogScreen: View {
    private static let versions: [(number: String, date: String, changes: [String])] = [
        ("1.18", "31 december 2026", [
            "Nieuw: Caddie. Naast de club op meters zie je het advies, met de reden erbij. Uit te zetten bij Info en instellingen",
            "De caddie denkt aan water en bunkers bij de green, en aan een slag die iets te kort komt",
            "Smalle fairway, of water of out of bounds ernaast? Dan raadt hij de driver vaak af",
            "Tik op de kaart waar je heen wilt slaan: het advies geldt dan voor dat punt",
            "De driver alleen nog vanaf de tee, en in een bunker een club die eruit komt",
            "Kou telt mee: dan komt je bal minder ver",
        ]),
        ("1.17.1", "31 december 2026", [
            "Knoppen bovenin, zoals Ronde afsluiten en delen, blijven goed leesbaar als je scrolt",
        ]),
        ("1.17", "31 december 2026", [
            "Scorekaart: strafslagen, chips en putts per hole in eigen kolommen, als je ze aanzet bij Info en instellingen",
            "Scorekaart: alle totalen staan in een gouden regel onderaan",
        ]),
        ("1.16", "30 december 2026", [
            "Slagen meten: de plus onthoudt waar je slaat, en bij je volgende slag zie je hoe ver je vorige ging. Aan te zetten bij Info en instellingen",
            "Mijn tas toont na 5 gemeten slagen hoe ver je een club echt slaat. Met Neem over rekent het advies daarmee",
        ]),
        ("1.15", "30 december 2026", [
            "Geen gps of staat je locatie uit? Dan zie je de meters vanaf jouw tee op die hole",
            "Het cijfertoetsenbord gaat altijd weg: met Klaar rechtsboven, of door te scrollen",
            "Vul je handicap in en de app raadt een tee aan, volgens de richtlijn van golfbond NGF",
        ]),
        ("1.14", "29 december 2026", [
            "Een verplaatste vlag blijft staan, ook als je iPhone de app tijdens je ronde afsluit",
        ]),
        ("1.13", "29 december 2026", [
            "Knop Strafslag onder je slagen, bijvoorbeeld als je bal in het water ligt",
            "Chips en putts bijhouden: aan te zetten bij Info en instellingen",
            "Je strafslagen, chips en putts staan als totaal op de scorekaart",
        ]),
        ("1.12", "29 december 2026", [
            "Beginscherm met vier tabbladen: Banen, Rondes, Tas en Meer. De balk wordt klein als je naar beneden scrolt, net als het logo",
            "Kaart: beginscherm, scorekaart, notitie, gps en instellingen zitten in de gouden knop",
            "Veeg over het witte vlak naar de vorige of volgende hole",
            "Tik op het holenummer voor een lijst met alle holes en je slagen",
            "Houd een baan ingedrukt om meteen te beginnen, of + om par of een strafslag in te vullen",
        ]),
        ("1.11", "29 december 2026", [
            "Helling van de green opnieuw getekend: de kleur toont hoe steil het is, met hoogtelijnen en duidelijke pijlen",
            "De knop Green zoomt verder in, met een witte vlag op een stok",
            "De scorekaart die je deelt heeft geen wit randje meer",
        ]),
        ("1.10", "29 december 2026", [
            "Helling van de green: tik op Green en zie wat hoog en laag is, met pijltjes naar beneden",
            "Vlag verplaatsen: sleep hem op de green naar waar hij vandaag staat, de meters en het advies gelden dan tot de vlag",
        ]),
        ("1.9", "29 december 2026", [
            "De scorekaart die je deelt ziet eruit als die in de app",
            "Gps: valt een meting weg, dan blijven de afstand en de kaart 30 seconden staan",
            "De knop GPS bewaart je laatste plek tot er een nieuwe is",
            "Kleine tekst is dikker en beter leesbaar in de zon",
        ]),
        ("1.8", "29 december 2026", [
            "Medespelers: tot vier spelers op één scorekaart, ieder met een eigen tee en handicap",
            "Scorekaart delen als plaatje, bijvoorbeeld via WhatsApp",
            "Bij de volgende tee vraagt de app of je verder wilt",
            "Wind: het clubadvies rekent met wind mee of tegen in de speelrichting van de hole",
            "Notitie per hole, met het potlood boven de kaart",
        ]),
        ("1.7", "29 december 2026", [
            "Je gekozen tee heeft een vinkje in plaats van een gouden vlak",
        ]),
        ("1.6", "29 december 2026", [
            "Meer goud in de app: de plusknop, je gekozen tee, je punten en je scores onder par",
            "Eenvoudig scherm is donkergroen, met witte cijfers",
            "Clublijst op de kaart is bij elke hole weer ingeklapt",
        ]),
        ("1.5", "29 december 2026", [
            "Eenvoudig scherm: alleen de meters in het groot, je slagen en de scorekaart (aan te zetten bij Info en instellingen)",
            "Een meting weghalen door op het witte richtpunt te tikken",
            "Versienummer op het beginscherm, met deze lijst",
            "Kopje op de scorekaart past weer op één regel",
        ]),
        ("1.4", "29 december 2026", [
            "Stableford: vul je handicap één keer in, de app telt je punten",
            "Advies gaat om water en bunkers heen, bijvoorbeeld “7i komt in het water: neem 5h”",
            "Lengtes, stroke indexen en teeplekken bijgewerkt",
            "Gele lus en Rode lus bij De Haverleij en De Loonsche Duynen",
            "Hole 13 van The Duke wijst de juiste green aan",
            "Donker randje om het pijltje",
        ]),
        ("1.3", "29 december 2026", [
            "Klein, open pijltje bij de tee in de speelrichting",
            "Nieuw clublogo op de kaart",
            "Lopende ronde verwijderen door te vegen",
            "De Bonte Bij één of twee keer rond",
        ]),
        ("1.2", "28 december 2026", [
            "Vier banen erbij: The Duke, De Haverleij, De Loonsche Duynen en De Bonte Bij",
            "Banen pinnen op het beginscherm",
            "18 holes, ook te beginnen op hole 10",
            "Mijn tas met hooguit 14 clubs",
            "Bunkers en water op de kaart, met schakelaars",
            "Plek vastzetten met een dubbeltik en GPS opnieuw starten",
            "Nieuw uiterlijk in groen, crème en goud",
        ]),
        ("1.1", "28 december 2026", [
            "Clubkeuze met bereik op de kaart en clubadvies",
            "Afstandslijnen elke 50 meter",
            "Midden green groot in beeld",
        ]),
        ("1.0", "28 december 2026", [
            "Eerste versie: Best Golf, afstand tot de green, slagen en scorekaart",
        ]),
    ]

    /// Zoals "1.5 (build 105)".
    static var current: String {
        let info = Bundle.main.infoDictionary
        return "\(info?["CFBundleShortVersionString"] ?? "") (build \(info?["CFBundleVersion"] ?? ""))"
    }

    var body: some View {
        List {
            ForEach(Self.versions, id: \.number) { version in
                Section {
                    ForEach(version.changes, id: \.self) { Text($0) }
                } header: {
                    SectionTitle("Versie \(version.number)")
                } footer: {
                    Text(version.date).smallPrint()
                }
                .creamRows()
            }
        }
        .forestList()
        .navigationTitle("Wat is er nieuw")
        .navigationBarTitleDisplayMode(.inline)
    }
}
