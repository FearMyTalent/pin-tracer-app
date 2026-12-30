package nl.golfgps.phone

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import nl.golfgps.core.Round
import nl.golfgps.core.Shot
import nl.golfgps.core.measured
import nl.golfgps.core.shot

/** De slag waar de balk boven de knoppen over gaat. `stroke` 0 is de eerste slag van de hole. */
data class ShotNote(val hole: Int, val stroke: Int, val isPlain: Boolean, val state: State) {
    enum class State { WAITING, MEASURED, FAILED, AWAY }
}

/** Een gemeten slag, met de ronde waar hij bij hoort. */
class StoredShot(val round: Round, val shot: Shot)

/** Tekst links in de balk. `filledIn` zijn de meters uit de tas, per club. */
fun shotText(note: ShotNote, round: Round, filledIn: Map<String, Int>): String {
    val name = "Slag ${note.stroke + 1}"
    return when (note.state) {
        ShotNote.State.WAITING -> "$name: zoekt gps"
        ShotNote.State.FAILED -> "$name niet gemeten: geen goede gps"
        ShotNote.State.AWAY -> "$name niet gemeten: niet op de baan"
        ShotNote.State.MEASURED -> {
            val last = round.shot(note.hole, note.stroke - 1)
            if (last == null) name
            else if (last.counts(filledIn[last.club])) "Vorige slag ${last.meters} m met ${last.club}"
            else "Vorige slag ${last.meters} m, telt niet mee"
        }
    }
}

/** Na een plus: hoe ver je vorige slag was, en met welke club je nu slaat. */
@Composable
fun ShotBar() {
    val model = LocalModel.current
    val round = model.round ?: return
    val note = model.shotNote?.takeIf { model.measuresShots } ?: return
    val mark = round.mark(note.hole, note.stroke)
    // Weggehaald, bijvoorbeeld op het horloge.
    if (note.state == ShotNote.State.MEASURED && mark == null) return
    var isOpen by remember(note) { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clip(CircleShape).background(OverPhoto).heightIn(min = 52.dp).padding(start = 18.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) {
        Text(shotText(note, round, model.clubMeters), Modifier.weight(1f), Cream, style = Type.small, fontWeight = FontWeight.Bold, maxLines = 2)
        if (mark != null && note.isPlain) Box {
            FlatButton({ isOpen = true }, Modifier.height(44.dp).widthIn(min = 64.dp), mark.club?.let { "Club $it, tik om te wijzigen" }, PhotoGold, Forest) {
                Text(mark.club ?: "Kies club", Modifier.padding(horizontal = 14.dp), style = Type.headline, maxLines = 1)
            }
            DropdownMenu(isOpen, { isOpen = false }, containerColor = Pine) {
                for ((short, name) in ClubList.all) if (short in model.bag.clubs && short != "P") DropdownMenuItem(
                    { Text("$short  $name", color = if (short == mark.club) PhotoGold else Cream, style = Type.body) },
                    { isOpen = false; model.chooseClub(note, short) },
                )
            }
        }
    }
}

/** Onder een club in de tas: hoe ver de speler hem echt slaat. */
@Composable
fun MeasuredRow(short: String, name: String, shots: List<StoredShot>, onOpen: () -> Unit) = Row(
    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
) {
    val model = LocalModel.current
    val filledIn = model.clubMeters[short]
    val result = measured(shots.map { it.shot }, filledIn)
    val meters = result.meters
    val strokes = if (result.count == 1) "1 slag" else "${result.count} slagen"
    Row(
        Modifier.weight(1f).clip(CircleShape).clickable(role = Role.Button, onClickLabel = "Toont de slagen met $name", onClick = onOpen).heightIn(min = 48.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            if (meters == null) "$strokes gemeten, afstand vanaf 5" else "$meters m gemeten, $strokes",
            Modifier.weight(1f, fill = false), if (meters == null) Caption else Pine, style = Type.small, fontWeight = FontWeight.Bold,
        )
        Icon(Icons.Forward, null, Modifier.size(20.dp), Caption)
    }
    if (meters != null && meters != filledIn) FlatButton({
        model.clubMeters += short to meters
        model.bag = model.bag.add(short)
    }, Modifier.height(48.dp), "Neem over: $meters meter voor $name", Gold, Forest) { Text("Neem over", Modifier.padding(horizontal = 14.dp), style = Type.small, fontWeight = FontWeight.Bold) }
}

/** De gemeten slagen met een club. Een foute kun je verwijderen. */
@Composable
fun ShotsPage(short: String, onClose: () -> Unit) {
    val model = LocalModel.current
    val shots = remember(model.round, model.history) { model.shotsPerClub()[short].orEmpty() }
    var asked by remember { mutableStateOf<StoredShot?>(null) }
    Page(ClubList.all.firstOrNull { it.first == short }?.second ?: short, onClose) {
        PageList {
            SectionTitle("Gemeten slagen")
            if (shots.isEmpty()) SmallPrint("Geen gemeten slagen met deze club.")
            else Block {
                shots.forEachIndexed { index, stored ->
                    if (index > 0) Line()
                    val course = model.courseOf(stored.round)
                    Row(Modifier.padding(start = 16.dp, end = 4.dp).heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            val isMiss = !stored.shot.counts(model.clubMeters[short])
                            Text("${stored.shot.meters} m${if (isMiss) ", telt niet mee" else ""}", style = Type.headline)
                            Text("${dateText(stored.round.startedOn, "d MMMM yyyy")}, ${course.name}, hole ${stored.shot.hole}", color = Caption, style = Type.small)
                        }
                        RoundIcon(Icons.Close, "Verwijder slag van ${stored.shot.meters} meter", { asked = stored }, Color.Transparent, Forest)
                    }
                }
            }
            SmallPrint("De app neemt het midden van je laatste 20 slagen. Korter dan de helft van je ingevulde afstand telt niet mee.")
        }
    }
    asked?.let { stored ->
        Ask(
            "Slag verwijderen?", "Deze slag van ${stored.shot.meters} m telt dan niet meer mee voor je afstand. Je score verandert niet.", "Verwijder",
            danger = true, onDismiss = { asked = null },
        ) { model.forgetShot(stored) }
    }
}
