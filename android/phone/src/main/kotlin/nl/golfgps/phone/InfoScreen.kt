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
            Toggle("Wind in het advies", model.showsWind, model.showsClubs) { model.showsWind = it }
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
    "Komt de club van het advies in het water of een bunker, dan noemt de app een andere. Hij gaat uit van een rechte slag met de afstand uit Mijn tas.",
    "Het advies rekent met de wind in de speelrichting van de hole; pijltje omhoog is wind mee. Het is een verwachting voor de omgeving, elke 5 minuten opgehaald: tussen de bomen kan het anders zijn. Zonder internet telt de wind niet mee.",
    "Staat Slagen meten aan? De app vult de club van het advies in. Sloeg je met een andere, tik dan op de gouden knop in de balk. Een misser of een slag met slechte gps telt niet mee. Je ingevulde afstand verandert alleen als je op Neem over tikt.",
    "Sta je bij de volgende tee, dan vraagt de app of je verder wilt. Dat kan alleen als de app open is.",
    "Klopt de afstand niet of hangt hij vast? Tik op de gouden knop en kies Gps opnieuw.",
    "Helpt dat niet? Dubbeltik op de kaart waar je staat. De afstand geldt dan vanaf dat punt, tot je op Losmaken tikt of naar een andere hole gaat.",
)
