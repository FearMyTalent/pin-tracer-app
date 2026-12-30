package nl.golfgps.phone

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import nl.golfgps.core.Course
import nl.golfgps.core.Loop
import nl.golfgps.core.Partner
import nl.golfgps.core.advisedTee
import nl.golfgps.core.courseHandicap

/** Na de baankeuze: tee en aantal holes. */
@Composable
fun StartScreen(course: Course, onClose: () -> Unit) {
    val model = LocalModel.current
    /** Wie er deze ronde meeloopt, in de volgorde van aanvinken. */
    var joined by remember { mutableStateOf(emptyList<String>()) }
    var edited by remember { mutableStateOf<Partner?>(null) }
    val tee = model.teeOn(course)
    fun handicap(loop: Loop?) = course.courseHandicap(model.player, tee, loop)
    fun start(loop: Loop, isFull: Boolean = false) =
        model.start(loop, isFull, course, joined.mapNotNull { id -> model.partners.firstOrNull { it.id == id } })

    /** `loop` is `null` bij 18 holes. */
    @Composable
    fun StartBlock(title: String, detail: String, loop: Loop?, onStart: () -> Unit) = Block {
        val holes = course.holes.filter { loop == null || it.number in loop.holes }
        val lengths = holes.mapNotNull { it.lengths[tee] }
        val length = if (lengths.size == holes.size) "${lengths.sum()} m, " else ""
        TapRow(onStart) {
            Column(Modifier.weight(1f)) {
                Text(title, style = Type.title2)
                Text(detail)
                Text("${length}par ${holes.sumOf { it.par }}", color = Caption)
                handicap(loop)?.let { Text("Baanhandicap $it", color = Caption) }
            }
            Box(Modifier.size(48.dp).clip(CircleShape).background(Gold), Alignment.Center) { Icon(Icons.Play, null, Modifier.size(28.dp)) }
        }
    }

    Page("", onClose, isCovered = edited != null) {
        PageList {
            LargeTitle("Nieuwe ronde")
            SectionTitle("Golfbaan")
            Block {
                Row(Modifier.padding(16.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                    Icon(Icons.Place, null, Modifier.size(24.dp))
                    Text(course.name, style = Type.headline)
                }
            }
            SectionTitle("Van welke tee speel je?")
            Block { TeePicker(course.tees, tee) { model.tee = it } }
            model.player.advisedTee(course.tees)?.let {
                SmallPrint("Advies bij handicap ${handicapText(model.player.handicap!!)}: tee ${it.label.lowercase()}")
            }
            if (model.player.handicap != null && handicap(null) == null) {
                SmallPrint("Voor deze tee heeft de app geen handicaptabel van de club. Je krijgt dan geen Stablefordpunten.")
            }
            SectionTitle("Medespelers")
            for (partner in model.partners) key(partner.id) {
                SwipeToDelete({
                    joined -= partner.id
                    model.partners -= partner
                }) {
                    Block {
                        PartnerRow(partner, model.teeOn(course, partner.tee).label, partner.id in joined, joined.size < 3, { edited = partner }) {
                            joined = if (partner.id in joined) joined - partner.id else joined + partner.id
                        }
                    }
                }
            }
            Block {
                TapRow({ edited = Partner(tee = tee) }) {
                    Icon(Icons.Plus, null, Modifier.size(24.dp))
                    Text("Medespeler toevoegen")
                }
            }
            if (model.partners.isNotEmpty()) SmallPrint("Vink aan wie er meeloopt, hooguit drie. Veeg naar links om iemand te verwijderen.")
            // Elk een eigen kaart, zodat je niet per ongeluk de verkeerde kiest.
            SectionTitle("9 holes")
            StartBlock(if (course.isPlayedTwice) "Eén keer rond" else course.label(Loop.A), "Hole 1 t/m 9", Loop.A) { start(Loop.A) }
            if (!course.isPlayedTwice) StartBlock(course.label(Loop.B), "Hole 10 t/m 18", Loop.B) { start(Loop.B) }
            SectionTitle("18 holes")
            if (course.isPlayedTwice) {
                StartBlock("Twee keer rond", "Twee keer hole 1 t/m 9", null) { start(Loop.A, isFull = true) }
            } else {
                StartBlock("Start op hole 1", "Hole 1 t/m 18", null) { start(Loop.A, isFull = true) }
                StartBlock("Start op hole 10", "Eerst hole 10 t/m 18, dan 1 t/m 9", null) { start(Loop.B, isFull = true) }
            }
            if (model.round?.playedHoles?.isNotEmpty() == true) SmallPrint("Je lopende ronde wordt bewaard bij Rondes.")
        }
    }
    edited?.let { partner ->
        PartnerScreen(partner, course, { edited = null }) { new ->
            if (model.partners.any { it.id == new.id }) {
                model.partners = model.partners.map { if (it.id == new.id) new else it }
            } else {
                model.partners += new
                if (joined.size < 3) joined += new.id
            }
        }
    }
}

@Composable
private fun PartnerRow(partner: Partner, tee: String, isJoined: Boolean, hasRoom: Boolean, onEdit: () -> Unit, onToggle: () -> Unit) =
    Row(verticalAlignment = Alignment.CenterVertically) {
        val isEnabled = isJoined || hasRoom
        Row(
            Modifier.weight(1f).alpha(if (isEnabled) 1f else 0.4f).toggleable(isJoined, isEnabled, Role.Checkbox) { onToggle() }
                .heightIn(min = 56.dp).padding(start = 16.dp),
            Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
        ) {
            Icon(if (isJoined) Icons.CheckCircle else Icons.Circle, null, Modifier.size(28.dp), Pine)
            Column {
                Text(partner.name, style = Type.headline)
                val handicap = partner.player.handicap?.let { ", handicap ${handicapText(it)}" }.orEmpty()
                Text("Tee ${tee.lowercase()}$handicap", color = Caption, style = Type.small)
            }
        }
        RoundIcon(Icons.Pencil, "Wijzig ${partner.name}", onEdit, Color.Transparent, Pine)
    }

/** Een medespeler toevoegen of wijzigen. */
@Composable
private fun PartnerScreen(partner: Partner, course: Course, onClose: () -> Unit, onSave: (Partner) -> Unit) {
    var draft by remember { mutableStateOf(partner) }
    val name = draft.name.trim()
    Page("Medespeler", onClose, "Annuleer", action = {
        TextButton({ onSave(draft.copy(name = name)); onClose() }, enabled = name.isNotEmpty()) {
            Text("Bewaar", color = if (name.isEmpty()) Sage.copy(alpha = 0.5f) else PhotoGold, fontWeight = FontWeight.Bold, style = Type.body)
        }
    }) {
        PageList {
            SectionTitle("Naam")
            Block { Field(draft.name, { draft = draft.copy(name = it) }, Modifier.fillMaxWidth().padding(16.dp).semantics { contentDescription = "Naam" }, "Naam") }
            SectionTitle("Tee")
            Block { TeePicker(course.tees, draft.tee) { draft = draft.copy(tee = it) } }
            HandicapFields(draft.player, "Handicap, als je punten wilt", course.tees) { draft = draft.copy(player = it) }
        }
    }
}
