package nl.golfgps.phone

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

@Composable
private fun Toggle(title: String, isOn: Boolean, isEnabled: Boolean = true, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().alpha(if (isEnabled) 1f else 0.4f).toggleable(isOn, isEnabled, Role.Switch) { onChange(it) }
        .heightIn(min = 56.dp).padding(horizontal = 16.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Text(title, Modifier.weight(1f))
    Switch(
        isOn, null, colors = SwitchDefaults.colors(
            checkedTrackColor = Pine, checkedThumbColor = Cream, uncheckedTrackColor = Sage.copy(alpha = 0.4f), uncheckedThumbColor = Forest, uncheckedBorderColor = Forest,
        ),
    )
}

@Composable
fun InfoScreen(onClose: () -> Unit) = Page("Info en instellingen", onClose, "Sluit") {
    val model = LocalModel.current
    val links = LocalUriHandler.current
    PageList {
        SectionTitle("Van welke tee speel je?")
        Block {
            TeePicker(model.course.tees, model.round?.tee ?: model.teeOn(model.course)) { tee ->
                model.score { it.copy(tee = tee) }
                model.tee = tee
            }
        }
        Block(Modifier.padding(top = 12.dp)) { Toggle("Eenvoudig scherm", model.showsSimple) { model.showsSimple = it } }
        SmallPrint("Alleen de meters in het groot, je slagen en de scorekaart. De kaart open je met een knop.")

        SectionTitle("Op het scherm")
        Block {
            Toggle("Bunkers op de kaart", model.showsBunkers) { model.showsBunkers = it }
            Line()
            Toggle("Water op de kaart", model.showsWater) { model.showsWater = it }
            Line()
            Toggle("Gele afstandslijnen", model.showsLines) { model.showsLines = it }
            Line()
            Toggle("Afstand tot bunkers en water", model.showsHazards) { model.showsHazards = it }
            Line()
            Toggle("Clubs en advies", model.showsClubs) { model.showsClubs = it }
            Line()
            Toggle("Caddie", model.showsCaddie, model.showsClubs) { model.showsCaddie = it }
            Line()
            Toggle("Wind en kou in het advies", model.showsWind, model.showsClubs) { model.showsWind = it }
            Line()
            Toggle("Helling van de green", model.showsSlope, model.showsClubs) { model.showsSlope = it }
        }
        SmallPrint("Zet clubs en advies uit bij wedstrijden en rondes voor je handicap. Clubadvies mag dan niet (golfregel 4.3a). De wind en de helling gaan dan ook uit.")

        SectionTitle("Knoppen bij je slagen")
        Block {
            Toggle("Strafslagen", model.showsPenalties) { model.showsPenalties = it }
            Line()
            Toggle("Chips en putts", model.showsPutts) { model.showsPutts = it }
        }
        SmallPrint("Elke tik telt als één slag. Op de scorekaart staan je totalen onder de holes.")

        SectionTitle("Je eigen afstanden")
        Block { Toggle("Slagen meten", model.measuresShots) { model.measuresShots = it } }
        SmallPrint("De plus onthoudt dan ook waar je staat. Bij je volgende plus zie je hoe ver je vorige slag was. Tik daarom op + op de plek waar je slaat. Vanaf 5 slagen met een club zie je je afstand bij Mijn tas. De plekken blijven op je telefoon en je horloge.")

        SectionTitle("Zo werkt het")
        Block {
            manual.forEachIndexed { index, text ->
                if (index > 0) Line()
                Text(text, Modifier.padding(16.dp, 12.dp))
            }
        }
        SectionTitle("Bronnen")
        Block {
            for ((text, link) in sources) {
                TapRow({ links.openUri(link) }) { Text(text, color = Pine) }
                Line()
            }
            if (model.round != null) {
                Text("Baan gecontroleerd op ${model.course.checkedOn}", Modifier.padding(16.dp, 12.dp))
                Line()
            }
            Text("Lettertype: Cormorant Garamond (SIL Open Font License). Tekens: Material Symbols (Apache 2.0)", Modifier.padding(16.dp, 12.dp))
        }
    }
}

private val sources = listOf(
    "Baan: © OpenStreetMap-bijdragers (ODbL)" to "https://www.openstreetmap.org/copyright",
    "Luchtfoto 2026: PDOK / Beeldmateriaal.nl (CC BY 4.0)" to "https://www.pdok.nl",
    "Helling: Actueel Hoogtebestand Nederland 4, gemeten 2020-2022, via PDOK (CC0)" to "https://www.ahn.nl",
    "Wind: Open-Meteo.com (CC BY 4.0). De app stuurt alleen de plek van de baan." to "https://open-meteo.com",
)

private val manual = listOf(
    "De afstand geldt vanaf je telefoon, niet vanaf de bal. Loop na je slag naar je bal: de app meet elke seconde opnieuw.",
    "De app ziet niet dat je slaat. Tik zelf op + bij elke slag.",
    "Bal in het water? Tik op + voor je slag en op Strafslag voor de straf. Min haalt weg wat je als laatste hebt ingevoerd.",
    "Veeg over het witte vlak naar de vorige of volgende hole. Tik op het holenummer voor alle holes.",
    "Houd + ingedrukt om par in te vullen, of een slag met strafslag. Houd op het beginscherm een baan ingedrukt om meteen te beginnen.",
    "Tik op de kaart om te meten hoe ver iets is. Tik op het witte richtpunt om de meting weg te halen.",
    "Tik op Green voor de helling: donkergroen is vlak, goud is steiler en roestbruin is 4 graden of meer. De pijlen wijzen naar beneden, een stip is bijna vlak. Tussen twee lijnen zit 10 cm hoogte. Kleine glooiingen zie je niet, en een green die na 2022 is verbouwd klopt niet. Hole 2 van De Loonsche Duynen is nieuwer dan de meting: daar zie je geen helling.",
    "Sleep daar de vlag naar waar hij vandaag staat. Het grote getal en het advies gelden dan tot de vlag. Naast de green loslaten zet hem terug in het midden.",
    "Caddie uit: het advies is de club die het best bij de afstand past. De driver krijg je alleen vanaf de tee.",
    "Caddie aan: het advies denkt met je mee en vertelt waarom. Ook een slag die 10% korter komt of scheef gaat telt mee, net als water, bunkers en out of bounds. Daarom is het soms een langere club, en met water achter de green een kortere. Is de fairway smal of ligt er water of OB langs, dan is het vaak geen driver.",
    "Voor out of bounds gebruikt de app de grens van het baanterrein. Witte palen op de baan zelf kent hij niet. Bij De Bonte Bij ontbreken die grens en de fairways op de kaart.",
    "Wil je bewust kort blijven? Tik op de kaart waar je heen wilt: het advies geldt dan voor dat punt, tot je volgende slag of tot je het weghaalt.",
    "In een bunker bij de green is het advies van de caddie je sand wedge, of een langere wedge als de vlag verder weg staat. Ver van de green krijg je geen hout, hybride of lang ijzer. De app ziet niet hoe hoog de rand is, of er bomen staan en of je in hoog gras ligt. Net naast de green op kort gras is putten vaak veiliger dan chippen.",
    "Vul in Mijn tas je gemiddelde afstand in, niet je beste slag. Anders kom je steeds te kort.",
    "Het advies rekent met wind en kou. Pijltje omhoog is wind mee. Het is een verwachting voor de omgeving, elke 5 minuten opgehaald: tussen de bomen kan het anders zijn. Zonder internet tellen wind en kou niet mee.",
    "Staat Slagen meten aan? De app vult de club van het advies in. Sloeg je met een andere, tik dan op de gouden knop in de balk. Een misser of een slag met slechte gps telt niet mee. Je ingevulde afstand verandert alleen als je op Neem over tikt.",
    "Sta je bij de volgende tee, dan vraagt de app of je verder wilt. Dat kan alleen als de app open is.",
    "Klopt de afstand niet of hangt hij vast? Tik op de gouden knop en kies Gps opnieuw.",
    "Helpt dat niet? Dubbeltik op de kaart waar je staat. De afstand geldt dan vanaf dat punt, tot je op Losmaken tikt of naar een andere hole gaat.",
)
