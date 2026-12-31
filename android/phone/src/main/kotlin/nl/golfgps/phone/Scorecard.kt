package nl.golfgps.phone

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import nl.golfgps.core.Course
import nl.golfgps.core.Hole
import nl.golfgps.core.Loop
import nl.golfgps.core.Round
import nl.golfgps.core.StrokeKind
import nl.golfgps.core.courseHandicap
import nl.golfgps.core.extraStrokes
import nl.golfgps.core.points
import java.io.File

/** `onSelect` alleen tijdens de ronde: tik op een hole om die te openen en te verbeteren. */
@Composable
fun ScorecardPage(
    round: Round, onClose: () -> Unit, closeText: String? = null, name: String? = null, onSelect: ((Int) -> Unit)? = null, bottom: @Composable () -> Unit = {},
) {
    val model = LocalModel.current
    val course = model.courseOf(round)
    /** De uitgebreide kaart van een speler uit de groep. */
    var opened by remember { mutableStateOf<Int?>(null) }
    var isSharing by remember { mutableStateOf(false) }
    val holes = holesOf(round, course, withCurrent = onSelect != null)

    Page(name ?: "Scorekaart", onClose, closeText, isCovered = opened != null, action = {
        if (name == null && round.playedHoles.isNotEmpty()) RoundIcon(Icons.Share, "Delen", { isSharing = true }, Color.Transparent)
    }) {
        if (isSharing) SharedCard(round, course) { isSharing = false }
        Column {
            Box(Modifier.weight(1f)) {
                PageList { LimitedText { Column { if (round.partners.isEmpty()) Single(round, course, holes, onSelect) else Group(round, course, holes, onSelect) { opened = it } } } }
            }
            // Onderin, binnen bereik van je duim.
            if (onSelect != null) Box(Modifier.background(Forest).navigationBarsPadding().padding(16.dp, 8.dp)) { bottom() }
        }
    }
    opened?.let { seat -> ScorecardPage(round.roundOf(seat), { opened = null }, name = if (seat == 0) "Mijn kaart" else round.names[seat]) }
}

private fun holesOf(round: Round, course: Course, withCurrent: Boolean): List<Hole> {
    val loops = round.loops(withCurrent)
    return course.holes.filter { hole -> loops.any { hole.number in it.holes } }
}

/** Baanhandicap, per lus als je geen 18 holes speelt. */
private fun handicapLine(round: Round, course: Course, loops: List<Loop>, isPlaying: Boolean): String? {
    if (round.player?.handicap == null) return if (isPlaying) "Vul bij Meer je handicap in voor Stablefordpunten." else null
    val known = (if (round.isFull) listOf(round.loop) else loops).mapNotNull { loop -> round.courseHandicap(loop.holes.first, course)?.let { loop to it } }
    if (known.isEmpty()) return "Geen Stablefordpunten: de app heeft geen handicaptabel voor deze tee."
    return "Baanhandicap " + known.joinToString(" en ") { (loop, value) -> if (known.size == 1) "$value" else "$value (${course.label(loop)})" }
}

@Composable
private fun Single(round: Round, course: Course, holes: List<Hole>, onSelect: ((Int) -> Unit)?) {
    val loops = round.loops(withCurrent = onSelect != null)
    val hasPoints = loops.any { round.courseHandicap(it.holes.first, course) != null }
    Totals(round, course, hasPoints)
    handicapLine(round, course, loops, onSelect != null)?.let {
        Text(it, Modifier.fillMaxWidth().padding(top = 12.dp), style = Type.small, textAlign = TextAlign.Center)
    }
    val model = LocalModel.current
    val kinds = round.kindColumns(model.showsPenalties, model.showsPutts)
    val isWide = kinds.isNotEmpty()
    Titles(
        listOf("Hole", "Par", if (isWide) "Slag" else "Slagen", "+/-") +
            (if (hasPoints) listOf("Extra", if (isWide) "Punt" else "Punten") else emptyList()) +
            kinds.map { if (it == StrokeKind.PENALTY) "Straf" else if (it == StrokeKind.CHIP) "Chip" else "Putt" },
        isWide = isWide,
    )
    Block {
        for (hole in holes) {
            if (hole != holes.first()) HorizontalDivider(color = Forest.copy(alpha = 0.15f))
            HoleRow(hole, listOf(round), listOf(toParText(hole, round)) + if (hasPoints) {
                listOf(round.extraStrokes(hole, course).orDash(), round.points(hole, course).orDash())
            } else emptyList(), onSelect, kinds.map { kind -> round.count(kind, onHole = hole.number).takeIf { it > 0 }.orDash() })
        }
        CardTotalRow(CardTotal(round, course, hasPoints, kinds), isWide)
    }
}

/** De kolom Hole is iets breder als er veel kolommen zijn: daar moet "Totaal" in passen. */
private fun firstColumn(isWide: Boolean) = if (isWide) 1.25f else 1f

@Composable
private fun CardTotalRow(total: CardTotal, isWide: Boolean) = Row(Modifier.background(Gold).clearAndSetSemantics { contentDescription = total.label }) {
    Box(Modifier.weight(firstColumn(isWide)).height(44.dp), Alignment.Center) {
        Text("Totaal", fontSize = if (isWide) 12.sp else 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, overflow = TextOverflow.Visible)
    }
    for (text in total.cells) Cell(text, isBold = true)
    for (text in total.kindCells) Cell(text, isBold = true, shade = Forest.copy(alpha = 0.12f))
}

/** Met medespelers: de slagen naast elkaar. Tik op een naam voor de punten per hole. */
@Composable
private fun Group(round: Round, course: Course, holes: List<Hole>, onSelect: ((Int) -> Unit)?, onOpen: (Int) -> Unit) {
    val seats = round.seats
    Titles(listOf("Hole", "Par") + round.names, onOpen)
    Block {
        for (hole in holes) {
            if (hole != holes.first()) HorizontalDivider(color = Forest.copy(alpha = 0.15f))
            HoleRow(hole, seats, emptyList(), onSelect)
        }
        for (total in round.totals(course) + kindTotals(seats)) TotalRow(total)
    }
    SmallPrint("Tik op een naam voor de punten per hole.")
}

@Composable
private fun Totals(round: Round, course: Course, hasPoints: Boolean) = Row(Modifier.padding(top = 8.dp)) {
    val score = round.score(course)
    val isEmpty = round.strokes.isEmpty()
    BigTotal("Slagen", if (isEmpty) "–" else "${score.strokes}")
    BigTotal("T.o.v. par", if (isEmpty) "–" else score.toParText)
    if (hasPoints) BigTotal("Punten", round.points(course).orDash(), PhotoGold)
    BigTotal("Holes", "${round.strokes.size}")
}

@Composable
private fun RowScope.BigTotal(title: String, value: String, color: Color = Cream) =
    Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, color = color, style = Type.large, maxLines = 1)
        Text(title, style = Type.small, maxLines = 1)
    }

/** Kopjes boven de kolommen. Met `onOpen` kun je op de namen tikken, vanaf de derde kolom. */
@Composable
private fun Titles(titles: List<String>, onOpen: ((Int) -> Unit)? = null, isWide: Boolean = false) = Row(
    Modifier.padding(top = 10.dp, bottom = 4.dp).heightIn(min = if (onOpen == null) 28.dp else 48.dp), verticalAlignment = Alignment.CenterVertically,
) {
    titles.forEachIndexed { index, title ->
        val seat = index - 2
        val isName = onOpen != null && seat >= 0
        Text(
            title,
            Modifier.weight(if (index == 0) firstColumn(isWide) else 1f).then(
                if (isName) Modifier.clickable(role = Role.Button, onClickLabel = "Kaart van ${if (seat == 0) "jou" else title}") { onOpen(seat) }.padding(vertical = 14.dp)
                else Modifier,
            ).padding(horizontal = if (isWide) 0.dp else 2.dp),
            PhotoGold, style = if (isWide) Type.small.copy(fontSize = 12.sp) else Type.small, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
            fontWeight = if (isName) FontWeight.Bold else FontWeight.SemiBold, textDecoration = if (isName) TextDecoration.Underline else null,
        )
    }
}

/** Regel van een hole: de slagen van elke speler, en wat er nog achter komt. */
@Composable
private fun HoleRow(hole: Hole, seats: List<Round>, more: List<String>, onSelect: ((Int) -> Unit)?, kinds: List<String> = emptyList()) = Row(
    Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}
        .then(if (onSelect == null) Modifier else Modifier.clickable(role = Role.Button, onClickLabel = "Open hole ${hole.number}") { onSelect(hole.number) }),
) {
    Cell("${hole.number}", weight = firstColumn(kinds.isNotEmpty()))
    Cell("${hole.par}")
    for (seat in seats) seat.strokes[hole.number].let { Cell(it.orDash(), toPar = it?.minus(hole.par) ?: 0, mark = if (kinds.isEmpty()) 34.dp else 30.dp) }
    for (text in more) Cell(text)
    for (text in kinds) Cell(text, isBold = true, shade = Sage.copy(alpha = 0.24f))
}

/** Zoals op een papieren kaart: een rondje onder par, een vierkant erboven. */
@Composable
private fun RowScope.Cell(
    text: String, toPar: Int = 0, mark: Dp = 34.dp, weight: Float = 1f, isBold: Boolean = false, shade: Color = Color.Transparent,
) = Box(Modifier.weight(weight).height(44.dp).background(shade), Alignment.Center) {
    Box(
        Modifier.size(mark).then(
            if (toPar < 0) Modifier.background(Gold, CircleShape)
            else if (toPar > 0) Modifier.border(2.dp, Forest.copy(alpha = 0.45f), RoundedCornerShape(6.dp)) else Modifier,
        ),
        Alignment.Center,
    ) { Text(text, fontWeight = if (isBold) FontWeight.Bold else null, maxLines = 1, softWrap = false, overflow = TextOverflow.Visible) }
}

/** Gouden regel onder de holes, met een waarde per speler. */
@Composable
private fun TotalRow(total: Total) = Row(Modifier.background(Gold).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
    Text(total.title, Modifier.weight(2f).padding(start = 14.dp), fontWeight = FontWeight.Bold, maxLines = 1)
    for (value in total.values) Text(value, Modifier.weight(1f).padding(vertical = 11.dp), fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 1)
}

/**
 * De scorekaart als plaatje, bijvoorbeeld voor WhatsApp. Onzichtbaar opgemaakt en dan gedeeld.
 * Zonder baanhandicap en extra slagen: het plaatje gaat ook naar anderen.
 */
@Composable
private fun SharedCard(round: Round, course: Course, onDone: () -> Unit) {
    val context = LocalContext.current
    val layer = rememberGraphicsLayer()
    LaunchedEffect(Unit) {
        // Het tweede beeld komt pas als het eerste getekend is.
        repeat(2) { withFrameNanos {} }
        share(context, layer.toImageBitmap().asAndroidBitmap(), course.name)
        onDone()
    }
    CompositionLocalProvider(LocalDensity provides Density(3f, 1f)) {
        Box(
            Modifier.clearAndSetSemantics {}
                .layout { measurable, _ ->
                    val card = measurable.measure(Constraints.fixedWidth(400.dp.roundToPx()))
                    layout(0, 0) { card.place(0, 0) }
                }
                .drawWithContent { layer.record { this@drawWithContent.drawContent() } },
        ) { SharedCardContent(round, course) }
    }
}

@Composable
private fun SharedCardContent(round: Round, course: Course) = ForestBackground {
    val holes = holesOf(round, course, withCurrent = false)
    val isGroup = round.partners.isNotEmpty()
    val hasPoints = round.points(course) != null
    Column(Modifier.width(400.dp).padding(20.dp), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(course.name, style = serif(if (course.name.length > 18) 30 else 38), maxLines = 1)
            Text(dateText(round.startedOn, "EEEE d MMMM yyyy"), color = PhotoGold, style = Type.headline)
        }
        if (!isGroup) Totals(round, course, hasPoints)
        Column {
            Titles(listOf("Hole", "Par") + if (isGroup) round.names else listOfNotNull("Slagen", "+/-", if (hasPoints) "Punten" else null))
            OnCream {
                Column(Modifier.clip(RoundedCornerShape(24.dp)).background(Cream)) {
                    for (hole in holes) {
                        if (hole != holes.first()) HorizontalDivider(color = Forest.copy(alpha = 0.15f))
                        HoleRow(hole, round.seats, if (isGroup) emptyList() else listOfNotNull(toParText(hole, round), if (hasPoints) round.points(hole, course).orDash() else null), null)
                    }
                    if (isGroup) for (total in round.totals(course)) TotalRow(total)
                }
            }
        }
        Text("Pin Tracer", style = serif(24))
    }
}

private suspend fun share(context: Context, picture: Bitmap, course: String) {
    val file = withContext(Dispatchers.IO) {
        File(context.cacheDir, "shared").apply { mkdirs() }.resolve("Scorekaart.png").apply {
            outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
    val link = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val send = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, link)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = ClipData.newRawUri(null, link) }
    context.startActivity(Intent.createChooser(send, "Scorekaart $course"))
}
