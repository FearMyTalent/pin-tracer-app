package nl.golfgps.wear

import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.AmbientMode
import androidx.wear.compose.foundation.AmbientTickEffect
import androidx.wear.compose.foundation.BasicSwipeToDismissBox
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.ScalingLazyListScope
import androidx.wear.compose.foundation.lazy.ScalingLazyListState
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.foundation.pager.VerticalPager
import androidx.wear.compose.foundation.pager.rememberPagerState
import androidx.wear.compose.foundation.rememberAmbientModeManager
import kotlinx.coroutines.launch
import nl.golfgps.core.Course
import nl.golfgps.core.Loop
import nl.golfgps.core.Round
import nl.golfgps.core.StrokeKind
import nl.golfgps.core.Tee
import nl.golfgps.core.extraStrokes
import nl.golfgps.core.points
import java.time.Instant
import java.util.Date

// Dezelfde kleuren als App/Style.swift.
private val Forest = Color(0xFF142D24)
private val Pine = Color(0xFF285443)
private val Sage = Color(0xFFA2B9B0)
private val Cream = Color(0xFFF7F5EF)
/** Alleen voor vlakken met donkere tekst. */
private val Gold = Color(0xFFB79B63)
/** Voor tekst op bosgroen: daar valt het gewone goud weg. */
private val PhotoGold = Color(0xFFFAD98C)

/** Een honderdste van de schermbreedte: elk horloge krijgt dezelfde indeling. */
private val Number.u: Dp @Composable get() = (toFloat() * LocalConfiguration.current.screenWidthDp / 100).dp

@Composable
fun App(activity: MainActivity) {
    val model = activity.model
    val manager = rememberAmbientModeManager()
    val ambient = manager.currentAmbientMode is AmbientMode.Ambient
    // Gedimd loopt er niets, alleen eens per minuut de klok.
    manager.AmbientTickEffect { model.tick() }
    LaunchedEffect(ambient) { activity.isAmbient = ambient }
    var picked by remember { mutableStateOf<Course?>(null) }
    val round = model.round
    if (activity.isAmbient && round != null) return Dimmed(round, model.now)

    key(round == null, picked) {
        BasicSwipeToDismissBox(
            onDismissed = { if (round == null && picked != null) picked = null else activity.finish() },
        ) { isBackground ->
            Box(Modifier.fillMaxSize().background(Forest)) {
                when {
                    round != null -> if (!isBackground) RoundPages(model, round, activity::fixLocation)
                    picked == null || isBackground -> Courses(model.courses) { picked = it }
                    else -> NewRound(model, picked!!) { picked = null }
                }
            }
        }
    }
}

// MARK: Ronde

@Composable
private fun RoundPages(model: Model, round: Round, fixLocation: () -> Unit) {
    val pages = rememberPagerState { 3 }
    val scope = rememberCoroutineScope()
    Box(Modifier.fillMaxSize()) {
        VerticalPager(pages) { page ->
            when (page) {
                0 -> Distance(model, round, fixLocation)
                1 -> Strokes(model, round)
                else -> Holes(model, round) { scope.launch { pages.animateScrollToPage(0) } }
            }
        }
        Column(Modifier.align(Alignment.CenterEnd).padding(end = 2.5.u), Arrangement.spacedBy(2.u)) {
            repeat(3) { Box(Modifier.size(2.6.u).background(if (it == pages.currentPage) PhotoGold else Sage.copy(alpha = 0.5f), CircleShape)) }
        }
    }
}

@Composable
private fun Distance(model: Model, round: Round, fixLocation: () -> Unit) = Box(Modifier.fillMaxSize()) {
    val state = model.display()
    val fade = Modifier.alpha(if (state.isStale) 0.55f else 1f)
    Step("Vorige hole", isForward = false, round.canGoBack) { model.change(Round::back) }
    Step("Volgende hole", isForward = true, round.canGoForward) { model.change(Round::forward) }
    Label("Hole ${round.hole}", 8.6, top(11.5), weight = 700)
    Label("par ${model.hole?.par}", 7.4, top(21), PhotoGold)

    val spoken = state.toGo?.let { "${if (state.isFlag) "Vlag" else "Midden green"} $it meter" } ?: "Afstand onbekend"
    Label("${state.toGo ?: "–"}", 37, top(27.5).then(fade).clearAndSetSemantics { contentDescription = spoken }, weight = 800)
    val sides = state.front?.let { front -> state.back?.let { front to it } }
    when {
        state.toGo == null -> Unit
        state.isFlag -> {
            Label("tot de vlag", 7.4, top(63).then(fade), PhotoGold)
            if (sides != null) Label("${sides.first} voor, ${sides.second} achter", 7.4, top(71.5).then(fade))
        }
        sides == null -> Label("op de green", 8.6, top(66).then(fade), weight = 700)
        else -> Row(top(62).then(fade), Arrangement.spacedBy(9.u)) {
            Side(sides.first, "voor")
            Side(sides.second, "achter")
        }
    }
    val isFixable = model.problem != null
    if (state.toGo == null) {
        Label(
            state.note.orEmpty(), 8.6,
            top(64).padding(horizontal = 14.u).then(if (isFixable) Modifier.clickable(onClickLabel = "Herstellen", onClick = fixLocation) else Modifier),
            PhotoGold,
        )
    } else Row(top(84), Arrangement.spacedBy(2.5.u), Alignment.CenterVertically) {
        state.club?.let {
            Label(it, 9.6, Modifier.background(Gold, CircleShape).padding(horizontal = 5.5.u, vertical = 1.u).semantics { contentDescription = "Neem $it" }, Forest, 800)
        }
        (state.note ?: "met wind".takeIf { state.club != null && state.withWind })?.let { Label(it, 7, color = PhotoGold) }
    }
}

@Composable
private fun Side(meters: Int, name: String) =
    Column(Modifier.clearAndSetSemantics { contentDescription = "$name $meters meter" }, Arrangement.spacedBy((-1.5).u), horizontalAlignment = Alignment.CenterHorizontally) {
        Label("$meters", 11.5, weight = 800)
        Label(name, 7)
    }

@Composable
private fun BoxScope.Step(name: String, isForward: Boolean, isEnabled: Boolean, onClick: () -> Unit) {
    // Het tikvlak is groter dan de knop die je ziet.
    Tap(name, top(8.5).absoluteOffset(x = (if (isForward) 27 else -27).u).size(25.u), isEnabled, CircleShape, Color.Transparent, onClick) {
        Box(Modifier.size(19.u).background(Pine, CircleShape), Alignment.Center) {
            Lines(9, if (isForward) listOf(.38f to .2f, .68f to .5f, .38f to .8f) else listOf(.62f to .2f, .32f to .5f, .62f to .8f))
        }
    }
}

@Composable
private fun Strokes(model: Model, round: Round) = Box(Modifier.fillMaxSize()) {
    val hole = model.course.holes[round.hole - 1]
    val strokes = round.strokes[round.hole]
    Label("Hole ${hole.number}, par ${hole.par}", 8.6, top(8), weight = 700)
    val points = round.points(hole, model.course)?.let(::pointsText) ?: round.extraStrokes(hole, model.course)?.let { "$it extra" }
    points?.let { Label(it, 7.4, top(18), PhotoGold) }

    Tap("Slag eraf", top(30).absoluteOffset(x = (-29.5).u).size(27.u), strokes != null, CircleShape, Pine, { model.change { it.removeStroke() } }) {
        Lines(13, listOf(.1f to .5f, .9f to .5f))
    }
    Label("${strokes ?: "–"}", 34, top(26.5).clearAndSetSemantics { contentDescription = "Slagen: ${strokes ?: 0}" }, weight = 800)
    Tap("Slag erbij", top(30).absoluteOffset(x = 29.5.u).size(27.u), true, CircleShape, Gold, { model.change { it.addStroke() } }) {
        Lines(13, listOf(.1f to .5f, .9f to .5f), Forest)
        Lines(13, listOf(.5f to .1f, .5f to .9f), Forest)
    }
    Kind("Straf", "Strafslag", StrokeKind.PENALTY, model, round, top(60.5).absoluteOffset(x = (-26.5).u))
    Kind("Chip", "Chip", StrokeKind.CHIP, model, round, top(69))
    Kind("Putt", "Putt", StrokeKind.PUTT, model, round, top(60.5).absoluteOffset(x = 26.5.u))
}

@Composable
private fun Kind(name: String, spoken: String, kind: StrokeKind, model: Model, round: Round, modifier: Modifier) {
    val count = round.count(kind, onHole = round.hole)
    val color = if (count > 0) Forest else Cream
    Tap("$spoken erbij", modifier.size(25.u, 22.u), true, RoundedCornerShape(9.u), if (count > 0) Gold else Pine, { model.change { it.addStroke(kind) } }) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Label(name, 7.4, color = color)
            if (count > 0) Label("$count", 9.5, Modifier.semantics { contentDescription = "$count geteld" }, color, 800)
        }
    }
}

@Composable
private fun Holes(model: Model, round: Round, onPick: () -> Unit) {
    val list = rememberScalingLazyListState(initialCenterItemIndex = 1 + round.holes.indexOf(round.hole))
    var asks by remember { mutableStateOf(false) }
    LaunchedEffect(round.hole) { list.scrollToItem(1 + round.holes.indexOf(round.hole)) }
    WatchList(list) {
        item {
            val score = round.score(model.course)
            val toPar = if (score.toPar == 0) "par" else "%+d".format(score.toPar)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Label(if (round.strokes.isEmpty()) "Nog geen slagen" else "Totaal ${score.strokes} ($toPar)", 8.6, weight = 700)
                round.points(model.course)?.let { Label(pointsText(it), 7.4, color = PhotoGold) }
            }
        }
        items(round.holes) { number ->
            val isCurrent = number == round.hole
            val color = if (isCurrent) Forest else Cream
            RowButton("Hole $number", "par ${model.course.holes[number - 1].par}", if (isCurrent) Gold else Pine, color, "${round.strokes[number] ?: "–"}") {
                model.change { it.select(number) }
                onPick()
            }
        }
        if (!round.isFull) item {
            val other = round.loop.other.holes
            RowButton(if (model.course.isPlayedTwice) "Nog een keer rond" else "Verder met hole ${other.first} t/m ${other.last}", color = Pine, text = Cream) {
                model.change(Round::continueWithOtherLoop)
                onPick()
            }
        }
        if (asks) {
            item { Label(if (round.strokes.isEmpty()) "Stoppen met deze ronde?" else "Ronde afsluiten?", 8.6, weight = 700) }
            item { RowButton("Afsluiten", color = Gold) { model.finish() } }
            item { RowButton("Annuleer") { asks = false } }
        } else item { RowButton("Ronde afsluiten") { asks = true } }
    }
}

/** Arm omlaag. Geen meters: die kloppen niet meer zodra je loopt. */
@Composable
private fun Dimmed(round: Round, now: Instant) = Box(Modifier.fillMaxSize().background(Color.Black)) {
    Label(DateFormat.getTimeFormat(LocalContext.current).format(Date.from(now)), 10, top(14), Sage)
    Label("Hole ${round.hole}", 15, top(37), Sage, 700)
    val strokes = round.strokes[round.hole] ?: 0
    Label(if (strokes == 1) "1 slag" else "$strokes slagen", 10, top(60), Sage)
}

// MARK: Starten

@Composable
private fun Courses(courses: List<Course>, onPick: (Course) -> Unit) = WatchList {
    item { Title("Kies een baan") }
    items(courses) { course -> RowButton(course.shortName) { onPick(course) } }
}

@Composable
private fun NewRound(model: Model, course: Course, onStart: () -> Unit) = WatchList {
    fun start(loop: Loop, isFull: Boolean) {
        model.start(course, loop, isFull)
        onStart()
    }
    item {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Title("Nieuwe ronde")
            Label(course.shortName, 7.4)
        }
    }
    val chosen = model.tee(course)
    item {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Label("Tee ${chosen.label.lowercase()}", 7.4, color = PhotoGold)
            Row {
                course.tees.forEach { tee ->
                    Tap("Tee ${tee.label.lowercase()}", Modifier.size(16.5.u, 22.u), true, CircleShape, Color.Transparent, { model.choose(tee) }) {
                        val ring = if (tee == chosen) Modifier.border(1.u, PhotoGold, CircleShape).padding(2.u) else Modifier.padding(2.u)
                        Box(ring.size(11.5.u).background(tee.color, CircleShape), Alignment.Center) {
                            if (tee == chosen) Lines(7, listOf(.1f to .55f, .4f to .85f, .9f to .2f), Forest)
                        }
                    }
                }
            }
        }
    }
    if (course.isPlayedTwice) {
        item { RowButton("18 holes", "twee keer rond") { start(Loop.A, true) } }
        item { RowButton("9 holes", "één keer rond") { start(Loop.A, false) } }
    } else {
        item { RowButton("18 holes", "start op hole 1") { start(Loop.A, true) } }
        item { RowButton("18 holes", "start op hole 10") { start(Loop.B, true) } }
        item { RowButton("9 holes", "hole 1 t/m 9") { start(Loop.A, false) } }
        item { RowButton("9 holes", "hole 10 t/m 18") { start(Loop.B, false) } }
    }
}

// MARK: Bouwstenen

private val Course.shortName get() = name.removePrefix("Golfpark ")
private fun pointsText(points: Int) = if (points == 1) "1 punt" else "$points punten"

private val Tee.color: Color
    get() = when (this) {
        Tee.WHITE -> Color.White
        Tee.YELLOW -> Color(0xFFFFD60A)
        Tee.BLUE -> Color(0xFF3D8BFF)
        Tee.RED -> Color(0xFFFF4B3E)
        Tee.ORANGE -> Color(0xFFFF9F0A)
    }

/** Vaste plek op het scherm, in honderdsten van de breedte vanaf boven. */
@Composable
private fun BoxScope.top(y: Number): Modifier = Modifier.align(Alignment.TopCenter).absoluteOffset(y = y.u)

@Composable
private fun Label(text: String, size: Number, modifier: Modifier = Modifier, color: Color = Cream, weight: Int = 600, font: FontFamily? = null) {
    // De maat volgt het scherm, niet de letterinstelling: de letters zijn al zo groot als er past.
    val sp = with(LocalDensity.current) { size.u.toSp() }
    BasicText(text, modifier, TextStyle(color, sp, FontWeight(weight), fontFamily = font, lineHeight = sp * 1.1f, textAlign = TextAlign.Center, fontFeatureSettings = "tnum"))
}

/** Cormorant Garamond, zie App/Fonts/OFL.txt. Alleen voor titels: de cijfers springen in dit lettertype. */
@Composable
private fun Title(text: String) {
    val assets = LocalContext.current.assets
    Label(text, 11.5, font = remember { FontFamily(Font("CormorantGaramond-SemiBold.ttf", assets)) })
}

@Composable
private fun Tap(
    name: String, modifier: Modifier, isEnabled: Boolean, shape: Shape, color: Color, onClick: () -> Unit, content: @Composable BoxScope.() -> Unit,
) = Box(
    modifier.alpha(if (isEnabled) 1f else 0.35f).clip(shape).background(color)
        .clickable(isEnabled, role = Role.Button, onClick = onClick).semantics { contentDescription = name },
    Alignment.Center, content = content,
)

@Composable
private fun RowButton(title: String, detail: String? = null, color: Color = Cream, text: Color = Forest, value: String? = null, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clip(CircleShape).background(color).clickable(role = Role.Button, onClick = onClick)
        .heightIn(min = 23.u).padding(horizontal = 7.u, vertical = 2.u),
    Arrangement.SpaceBetween, Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) {
        Label(title, 8, color = text, weight = 700)
        detail?.let { Label(it, 6.8, color = text) }
    }
    value?.let { Label(it, 12, color = text, weight = 700) }
}

@Composable
private fun WatchList(
    state: ScalingLazyListState = rememberScalingLazyListState(initialCenterItemIndex = 1),
    content: ScalingLazyListScope.() -> Unit,
) = ScalingLazyColumn(
    Modifier.fillMaxSize().padding(horizontal = 7.u), state, PaddingValues(0.dp), verticalArrangement = Arrangement.spacedBy(2.4.u), content = content,
)

/** Een lijn door deze punten, in delen van de maat. */
@Composable
private fun Lines(size: Number, points: List<Pair<Float, Float>>, color: Color = Cream) = Canvas(Modifier.size(size.u)) {
    points.map { (x, y) -> Offset(x * this.size.width, y * this.size.height) }.zipWithNext { a, b ->
        drawLine(color, a, b, this.size.width * 0.15f, StrokeCap.Round)
    }
}
