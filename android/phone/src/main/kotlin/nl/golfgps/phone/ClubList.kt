package nl.golfgps.phone

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import nl.golfgps.core.Bag

object ClubList {
    /** Korte naam en volledige naam, van ver naar dichtbij. */
    val all = listOf(
        "D" to "Driver", "3w" to "Hout 3", "5w" to "Hout 5", "7w" to "Hout 7",
        "3h" to "Hybride 3", "4h" to "Hybride 4", "5h" to "Hybride 5",
        "3i" to "IJzer 3", "4i" to "IJzer 4", "5i" to "IJzer 5", "6i" to "IJzer 6", "7i" to "IJzer 7", "8i" to "IJzer 8", "9i" to "IJzer 9",
        "PW" to "Pitching wedge", "GW" to "Gap wedge", "SW" to "Sand wedge", "LW" to "Lob wedge", "P" to "Putter",
    )
    val groups = listOf(
        "Houten" to all.subList(0, 4), "Hybrides" to all.subList(4, 7), "IJzers" to all.subList(7, 14),
        "Wedges" to all.subList(14, 18), "Putter" to all.subList(18, 19),
    )
}

/** De tas: welke clubs gaan mee, en hoe ver slaat de speler ze. */
@Composable
fun ClubList(scroll: ScrollState, isUnderBar: Boolean = false, onShots: (String) -> Unit) {
    val model = LocalModel.current
    val shots = if (model.measuresShots) remember(model.round, model.history) { model.shotsPerClub() } else emptyMap()
    CloseKeyboardOnScroll(scroll)
    Column {
        Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), Alignment.Center) {
            Text(
                "${model.bag.clubs.size} van ${Bag.LIMIT} clubs",
                Modifier.clip(CircleShape).background(if (model.bag.isFull) Gold else Cream).padding(horizontal = 18.dp, vertical = 9.dp), Forest, style = Type.headline,
            )
        }
        Column(Modifier.aboveKeyboard().verticalScroll(scroll).navigationBarsPadding().padding(horizontal = 16.dp).padding(bottom = if (isUnderBar) 88.dp else 24.dp)) {
            SmallPrint("Tik op een club om hem in je tas te doen of eruit te halen. Vul in hoe ver je hem ongeveer slaat. Je mag 14 clubs mee de baan op, met de putter erbij.")
            for ((title, clubs) in ClubList.groups) {
                SectionTitle(title)
                Block {
                    clubs.forEachIndexed { index, (short, name) ->
                        if (index > 0) Line()
                        ClubRow(short, name)
                        shots[short]?.let { MeasuredRow(short, name, it) { onShots(short) } }
                    }
                }
            }
        }
    }
}

@Composable
private fun ClubRow(short: String, name: String) = Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
    val model = LocalModel.current
    val isInBag = short in model.bag.clubs
    val isEnabled = isInBag || !model.bag.isFull
    Row(
        Modifier.weight(1f).alpha(if (isEnabled) 1f else 0.4f).toggleable(isInBag, isEnabled, Role.Checkbox) { model.bag = model.bag.toggle(short) }
            .semantics { contentDescription = name }.heightIn(min = 52.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Icon(if (isInBag) Icons.CheckCircle else Icons.Circle, null, Modifier.size(28.dp), if (isInBag) Pine else Caption)
        Box(Modifier.size(44.dp, 36.dp).clip(RoundedCornerShape(10.dp)).background(if (isInBag) Pine else Sage.copy(alpha = 0.4f)), Alignment.Center) {
            Text(short, color = if (isInBag) Cream else Forest, fontWeight = FontWeight.Bold, maxLines = 1)
        }
        Text(name)
    }
    if (short != "P") {
        Field(model.clubMeters[short]?.toString().orEmpty(), { text ->
            // Bij elke toets bewaren, zodat er niets kwijtraakt als je het scherm sluit.
            val isNew = short !in model.clubMeters
            val meters = text.filter { it in '0'..'9' }.take(3).toIntOrNull()
            model.clubMeters = if (meters == null) model.clubMeters - short else model.clubMeters + (short to meters)
            if (isNew && meters != null) model.bag = model.bag.add(short)
        }, Modifier.width(72.dp).padding(vertical = 12.dp, horizontal = 6.dp).semantics { contentDescription = "$name, meters" }, keyboard = KeyboardType.Number, align = TextAlign.End)
        Text("m")
    }
}
