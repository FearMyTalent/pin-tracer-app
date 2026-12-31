package nl.golfgps.phone

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

private class Version(val number: String, val date: String, val changes: List<String>)

/** Wat er per versie nieuw is. Nieuwe versie: bovenaan toevoegen en versionName in build.gradle.kts ophogen. */
private val versions = listOf(
    Version(
        "0.12", "31 december 2026", listOf(
            "Nieuw: Caddie. Naast de club op meters zie je het advies, met de reden erbij. Uit te zetten bij Info en instellingen",
            "De caddie denkt aan water en bunkers bij de green, en aan een slag die iets te kort komt",
            "Smalle fairway, of water of out of bounds ernaast? Dan raadt hij de driver vaak af",
            "Tik op de kaart waar je heen wilt slaan: het advies geldt dan voor dat punt",
            "De driver alleen nog vanaf de tee, en in een bunker een club die eruit komt",
            "Kou telt mee: dan komt je bal minder ver",
        ),
    ),
    Version(
        "0.11", "31 december 2026", listOf(
            "Scorekaart: strafslagen, chips en putts staan per hole in een eigen kolom",
            "Onder de holes staat een gouden regel met al je totalen",
        ),
    ),
    Version("0.10.1", "30 december 2026", listOf("De balk van Slagen meten ligt niet meer over je eigen plek op de kaart")),
    Version(
        "0.10", "30 december 2026", listOf(
            "Slagen meten: de plus onthoudt waar je staat, en bij de volgende plus zie je hoe ver je sloeg. Aan te zetten bij Info en instellingen",
            "Mijn tas toont vanaf 5 slagen hoe ver je een club echt slaat. Met Neem over gebruik je die afstand",
        ),
    ),
    Version(
        "0.9.1", "30 december 2026", listOf(
            "Zonder gps meet de app vanaf je tee, net als ver van de baan",
            "Toetsenbord sluiten kan altijd: met de knop Klaar, of door te scrollen",
            "Advies welke tee bij je handicap past, bij Mijn handicap en Nieuwe ronde",
        ),
    ),
    Version(
        "0.9", "29 december 2026", listOf(
            "Eerste versie voor Android, met alles uit versie 1.14 op de iPhone",
            "Vijf banen met luchtfoto, bunkers, water en de helling van de greens. De kaart werkt zonder internet",
            "Afstand tot voor, midden en achter op de green, of tot de vlag die je zelf verplaatst",
            "Clubadvies met je eigen tas, om water en bunkers heen, en met de wind",
            "Slagen, strafslagen, chips en putts, met Stableford en tot drie medespelers",
            "Scorekaart delen als plaatje, notities per hole en een eenvoudig scherm",
            "Je ronde blijft bewaard, ook als Android de app afsluit",
        ),
    ),
)

/** Zoals "0.9 (build 105)". */
val currentVersion = "${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})"

@Composable
fun ChangelogScreen(onClose: () -> Unit) = Page("Wat is er nieuw", onClose) {
    PageList {
        for (version in versions) {
            SectionTitle("Versie ${version.number}")
            Block {
                version.changes.forEachIndexed { index, change ->
                    if (index > 0) Line()
                    Text(change, Modifier.padding(16.dp, 12.dp))
                }
            }
            SmallPrint(version.date)
        }
    }
}
