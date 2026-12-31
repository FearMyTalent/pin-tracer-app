package nl.golfgps.phone

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import nl.golfgps.core.Advice
import nl.golfgps.core.Club
import nl.golfgps.core.Coordinate
import nl.golfgps.core.GreenDistances
import nl.golfgps.core.HazardKind
import nl.golfgps.core.Hole
import nl.golfgps.core.Loop
import nl.golfgps.core.Reading
import nl.golfgps.core.Round
import nl.golfgps.core.StrokeKind
import nl.golfgps.core.Wind
import nl.golfgps.core.advice
import nl.golfgps.core.bearing
import nl.golfgps.core.distance
import nl.golfgps.core.extraStrokes
import nl.golfgps.core.greenDistances
import nl.golfgps.core.hazardsAhead
import nl.golfgps.core.measure
import nl.golfgps.core.isOnTee
import nl.golfgps.core.playDirection
import nl.golfgps.core.points
import java.time.Duration
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class Sheet { INFO, CARD, CLUBS }

/** Wat het scherm toont bij de huidige gps-toestand. */
private class Display(model: AppModel, hole: Hole, tee: Coordinate, wind: Wind?) {
    var origin: Coordinate? = null
        private set
    var isStale = false
        private set
    var notice: String? = null
        private set
    val problem = if (model.spot == null) model.location.problem else null

    init {
        val reading = model.reading
        origin = reading.origin(tee)
        val fix = model.location.fix
        val fromTee = "gemeten vanaf tee ${model.round?.tee?.label?.lowercase().orEmpty()}"
        when {
            model.spot != null -> notice = "Plek vastgezet"
            problem != null -> {
                origin = tee
                notice = (if (problem == LocationSource.Problem.IMPRECISE) "Zet precieze locatie aan" else "Locatie uit") + ": $fromTee"
            }
            else -> {
                when (reading) {
                    is Reading.Good -> {}
                    is Reading.Approximate -> notice = "± ${reading.meters} m"
                    is Reading.Poor -> {
                        isStale = true
                        notice = "Gps onnauwkeurig (± ${reading.meters} m)"
                    }
                    is Reading.Searching -> if (reading.last == null) {
                        notice = "Geen gps: $fromTee"
                    } else {
                        origin = reading.last
                        isStale = true
                        notice = "Geen gps. Houd je telefoon vrij"
                    }
                    Reading.Away -> notice = "Niet op de baan: $fromTee"
                }
                if (fix != null && reading !is Reading.Searching) {
                    val age = Duration.between(fix.time, model.now).seconds
                    if (model.location.isRestarting) notice = "Zoekt je plek opnieuw"
                    else if (age > 10 && reading != Reading.Away) notice = "Laatste meting $age s geleden"
                }
            }
        }
    }

    val green: GreenDistances? = origin?.let { greenDistances(it, hole.green) }
    /** Alleen als de speler de vlag heeft verplaatst. */
    val toFlag: Int? = origin?.let { from -> model.flag?.let { distance(from, it).roundToInt() } }
    /** Het grote getal: tot de vlag, of tot het midden van de green. */
    val toGo: Int? = toFlag ?: green?.middle
    val advice: Advice? = if (model.showsClubs) origin?.let {
        advice(it, hole, model.clubs, wind, model.flag, model.target, isOnTee(it, tee, model.round?.strokes?.get(hole.number) ?: 0), model.showsCaddie)
    } else null
    /** De kant die je op slaat: naar je eigen punt, of zoals de hole loopt. */
    val aim: Double = (origin ?: tee).let { from ->
        model.target?.takeIf { advice?.reason is Advice.Reason.Target }?.let { bearing(from, it) } ?: playDirection(from, hole)
    }
    val title = if (toFlag == null) "Midden green" else "Vlag"
}

@Composable
fun HoleScreen(round: Round) {
    val model = LocalModel.current
    val hole = model.hole ?: return
    val tee = hole.tees[round.tee] ?: return
    var sheet by rememberSaveable { mutableStateOf<Sheet?>(null) }
    /** De lijst met alle holes staat open, links van dit scherm. */
    var opensHoles by remember { mutableStateOf(false) }
    /** Op het eenvoudige scherm: de kaart staat open. */
    var opensMap by remember(round.hole, model.showsSimple) { mutableStateOf(false) }
    var editsNote by remember { mutableStateOf(false) }
    val drawer = 290.dp
    val slide by animateDpAsState(if (opensHoles) drawer else 0.dp, label = "holes")

    LaunchedEffect(round.course) {
        while (true) {
            if (model.showsWind && model.showsClubs) model.weather.refresh(model.course)
            delay(10_000)
        }
    }
    BackHandler {
        if (opensHoles) opensHoles = false else if (model.showsSimple && opensMap) opensMap = false else model.isPlaying = false
    }

    // Donkere Android-knoppen op het crème paneel, lichte op de groene schermen.
    val view = LocalView.current
    val activity = LocalActivity.current
    val isOnCream = sheet == null && !opensHoles && (!model.showsSimple || opensMap)
    DisposableEffect(isOnCream) {
        val bars = activity?.window?.let { WindowCompat.getInsetsController(it, view) }
        bars?.isAppearanceLightNavigationBars = isOnCream
        onDispose { bars?.isAppearanceLightNavigationBars = false }
    }

    Box(Modifier.fillMaxSize()) {
        LimitedText {
            if (slide > 0.dp) HoleDrawer(round, Modifier.width(drawer)) { number ->
                opensHoles = false
                if (number != round.hole) model.show { it.select(number) }
            }
            Box(Modifier.offset(x = slide).covered(opensHoles || sheet != null)) {
                Playing(
                    round, hole, tee, isSimple = model.showsSimple && !opensMap, onMap = { opensMap = it },
                    onSheet = { sheet = it }, onHoles = { opensHoles = true }, onNote = { editsNote = true },
                )
            }
            if (opensHoles) Box(
                Modifier.fillMaxSize().padding(start = drawer).background(Color.Black.copy(alpha = 0.35f))
                    .draggable(rememberDraggableState {}, Orientation.Horizontal, onDragStarted = { opensHoles = false })
                    .clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Sluit de lijst") { opensHoles = false }
                    .semantics { contentDescription = "Sluit de lijst" },
            )
        }
        when (sheet) {
            Sheet.INFO -> InfoScreen { sheet = null }
            Sheet.CLUBS -> {
                var shotsOf by rememberSaveable { mutableStateOf<String?>(null) }
                Page("Mijn tas", { sheet = null }, "Sluit", isCovered = shotsOf != null) { ClubList(rememberScrollState()) { shotsOf = it } }
                shotsOf?.let { ShotsPage(it) { shotsOf = null } }
            }
            Sheet.CARD -> CardSheet(round) { sheet = null }
            null -> {}
        }
    }
    if (editsNote) NoteDialog(hole.number, model.note, { editsNote = false }) { model.note = it }
}

@Composable
private fun Playing(
    round: Round, hole: Hole, tee: Coordinate, isSimple: Boolean,
    onMap: (Boolean) -> Unit, onSheet: (Sheet) -> Unit, onHoles: () -> Unit, onNote: () -> Unit,
) {
    val model = LocalModel.current
    val wind = if (model.showsWind && model.showsClubs) model.weather.wind(model.course, model.now) else null
    val state = Display(model, hole, tee, wind)
    /** Voor wie plus en min tellen: 0 ben je zelf, daarna de medespelers. */
    var seat by remember(round.hole, round.partners.size) { mutableIntStateOf(0) }

    val panel = @Composable {
        SwipePanel(round, isSimple) {
            val next = round.nextHole
            if (model.asksForNextHole && next != null) NextHoleBar(next)
            if (isSimple) {
                FlatButton({ onMap(true) }, Modifier.fillMaxWidth().height(56.dp), color = Pine, content = Cream, shape = RoundedCornerShape(22.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Map, null)
                        Text("Kaart", style = Type.title3)
                    }
                }
            } else {
                if (model.note.isNotEmpty()) NoteLine(model.note, onNote)
                Distances(state, hole)
                // Ook zonder actuele plek: als de regel verdwijnt, verspringt de kaart.
                val reason = state.advice?.text
                if (reason != null) ReasonLine(reason, wind, state.aim, state.isStale)
                else if (wind != null) WindLine(wind, state.aim, state.toGo, state.isStale)
            }
            if (round.partners.isNotEmpty()) SeatPicker(round, seat) { seat = it }
            StrokeCounter(round, hole, seat, isSimple)
            if (model.showsPenalties || model.showsPutts) KindButtons(round, seat)
            Navigation(round, onHoles) { onSheet(Sheet.CARD) }
        }
    }
    ForestBackground(Modifier.fillMaxSize()) {
        if (isSimple) Column(Modifier.systemBarsPadding()) {
            SimpleHeader(hole, { model.isPlaying = false }) { onSheet(Sheet.INFO) }
            BigNumber(state, Modifier.weight(1f))
            panel()
        } else Layout({
            Box { MapPanel(round, hole, tee, state, onMap, onSheet, onHoles, onNote) }
            panel()
        }) { (map, panel), limits ->
            // Het paneel gaat voor op de kaart. Op een heel klein scherm schuift het paneel zelf.
            val bottom = panel.measure(limits.copy(minHeight = 0, maxHeight = (limits.maxHeight - 240.dp.roundToPx()).coerceAtLeast(0)))
            val top = limits.maxHeight - bottom.height + panelOverlap.roundToPx()
            val picture = map.measure(Constraints.fixed(limits.maxWidth, top))
            layout(limits.maxWidth, limits.maxHeight) {
                picture.place(0, 0)
                bottom.place(0, limits.maxHeight - bottom.height)
            }
        }
    }
}

/** Vegen over het paneel gaat naar de vorige of volgende hole. Begint de veeg op een knop, dan telt die niet mee. */
@Composable
private fun SwipePanel(round: Round, isSimple: Boolean, content: @Composable () -> Unit) {
    val model = LocalModel.current
    val now by rememberUpdatedState(round)
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    var pull by remember { mutableFloatStateOf(0f) }
    val shift = remember { Animatable(0f) }
    var width by remember { mutableIntStateOf(1) }
    val threshold = with(LocalDensity.current) { 120.dp.toPx() }
    val shape = if (isSimple) RoundedCornerShape(28.dp) else RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

    OnCream {
        Box(
            Modifier.fillMaxWidth().padding(horizontal = if (isSimple) 10.dp else 0.dp).clip(shape).background(Cream)
                .onSizeChanged { width = it.width }
                .draggable(
                    rememberDraggableState { pull += it }, Orientation.Horizontal,
                    onDragStopped = { velocity ->
                        // Waar de veeg zou uitkomen als hij doorging.
                        val end = pull + velocity * 0.2f
                        val isForward = end < 0
                        val from = pull
                        pull = 0f
                        scope.launch {
                            if (abs(end) > threshold && (if (isForward) now.canGoForward else now.canGoBack)) {
                                haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                                model.show { if (isForward) it.forward() else it.back() }
                                shift.snapTo(if (isForward) width.toFloat() else -width.toFloat())
                            } else {
                                shift.snapTo(from)
                            }
                            shift.animateTo(0f)
                        }
                    },
                ),
        ) {
            Column(
                Modifier
                    .graphicsLayer {
                        // Aan het eind van de ronde geeft het paneel nog maar een beetje mee.
                        val gives = if (pull < 0) now.canGoForward else now.canGoBack
                        translationX = shift.value + if (gives) pull else pull / 6
                    }
                    .then(if (isSimple) Modifier else Modifier.navigationBarsPadding())
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = if (isSimple) 12.dp else 16.dp).padding(top = 12.dp, bottom = 8.dp),
                Arrangement.spacedBy(if (isLowScreen()) 7.dp else 10.dp),
            ) { content() }
        }
    }
}

/** Op een lagere telefoon krijgt het paneel minder hoogte, zodat er kaart overblijft. */
@Composable
private fun isLowScreen() = LocalConfiguration.current.screenHeightDp < 800

@Composable
private fun HoleBadge(hole: Hole) = Box(Modifier.size(48.dp, 40.dp).clip(RoundedCornerShape(12.dp)).background(Gold), Alignment.Center) {
    Text("${hole.number}", Modifier.semantics { contentDescription = "Hole ${hole.number}" }, Forest, style = Type.title2.copy(fontSize = 27.sp))
}

@Composable
private fun SimpleHeader(hole: Hole, onHome: () -> Unit, onInfo: () -> Unit) =
    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        RoundIcon(Icons.Home, "Naar het beginscherm", onHome)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            HoleBadge(hole)
            Text("Par ${hole.par}", style = Type.title2)
        }
        RoundIcon(Icons.Info, "Info en instellingen", onInfo)
    }

/** De afstand tot het midden van de green, zo breed als het scherm toelaat. */
@Composable
private fun BigNumber(state: Display, modifier: Modifier) = Column(modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 10.dp)) {
    val label = state.toGo?.let { "${state.title} $it meter" } ?: "Afstand onbekend"
    Column(
        Modifier.weight(1f).alpha(if (state.isStale) 0.4f else 1f).clearAndSetSemantics { contentDescription = label },
        Arrangement.Center, Alignment.CenterHorizontally,
    ) {
        BasicText(
            state.toGo.orDash(), Modifier.weight(1f, fill = false).fillMaxWidth(),
            TextStyle(Cream, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, fontFeatureSettings = "tnum"),
            maxLines = 1, autoSize = TextAutoSize.StepBased(60.sp, 260.sp, 4.sp),
        )
        Row(Modifier.padding(horizontal = 28.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            HorizontalDivider(Modifier.weight(1f), 3.dp, Gold)
            Text("meter", color = PhotoGold, style = Type.title2.copy(fontSize = 28.sp, lineHeight = 34.sp))
            HorizontalDivider(Modifier.weight(1f), 3.dp, Gold)
        }
    }
    // Houdt altijd plek, anders verspringt het getal.
    if (LocalModel.current.measuresShots) Box(Modifier.fillMaxWidth().height(56.dp)) { ShotBar() }
    Box(Modifier.fillMaxWidth().heightIn(min = 44.dp), Alignment.Center) { Notice(state) }
}

/** De kaart met alles wat eroverheen ligt. */
@Composable
private fun MapPanel(
    round: Round, hole: Hole, tee: Coordinate, state: Display,
    onMap: (Boolean) -> Unit, onSheet: (Sheet) -> Unit, onHoles: () -> Unit, onNote: () -> Unit,
) {
    val model = LocalModel.current
    val context = LocalContext.current
    val slopes = remember { context.assets.list("slopes").orEmpty().toSet() }
    // Net als clubadvies mag de helling niet zomaar bij een wedstrijd. Hole 2 van De Loonsche Duynen is nieuwer dan de hoogtemeting.
    val showsSlope = model.showsSlope && model.showsClubs && model.closeUp && slopeFile(model.course, hole).substringAfter("/") in slopes
    /** De clublijst op de kaart. Bij elke hole begint hij weer dicht. */
    var opensClubs by remember(round.hole) { mutableStateOf(false) }
    // Een kaart die net opengaat, heeft nog geen beeld van de hole.
    LaunchedEffect(Unit) { model.following = true }

    HoleMap(
        MapContent(
            course = model.course, hole = hole, tee = tee,
            hazards = model.course.hazards.filter { if (it.kind == HazardKind.WATER) model.showsWater else model.showsBunkers },
            showsLines = model.showsLines, position = state.origin, isStale = state.isStale, target = model.target,
            club = if (model.showsClubs) model.clubs.firstOrNull { it.name == model.club } else null, closeUp = model.closeUp,
            showsSlope = showsSlope, flag = model.flag, gps = model.location.fix, isLocked = model.spot != null, following = model.following,
            leavesRoomForShots = model.measuresShots,
        ),
        MapActions({ model.following = false }, { model.target = it }, model::lock) { model.flag = it },
        Modifier.fillMaxSize(),
    )
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 10.dp).padding(bottom = panelOverlap + 12.dp), Arrangement.spacedBy(10.dp)) {
        Header(round, hole, onHoles)
        Row(Modifier.weight(1f).fillMaxWidth(), Arrangement.SpaceBetween) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (model.showsSimple) Pill("Groot getal", Icons.Back) { onMap(false) }
                model.target?.let { target ->
                    val reading = if (state.problem == null) model.reading else Reading.Searching(null)
                    val text = measure(reading, tee, target)?.let { "$it m" } ?: "Geen gps"
                    FlatButton({ model.target = null }, Modifier.height(48.dp), "$text, verwijder de meting", OverPhoto, Cream) {
                        Row(Modifier.padding(horizontal = 14.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                            Icon(Icons.Close, null, Modifier.size(22.dp))
                            Text(text, style = Type.title2)
                        }
                    }
                }
            }
            if (model.showsClubs) ClubStrip(opensClubs, state.advice?.club, { opensClubs = !opensClubs }) { onSheet(Sheet.CLUBS) }
        }
        // Boven de knoppen, zodat die blijven staan als er een melding bij komt.
        if (state.notice != null) Box(Modifier.fillMaxWidth(), Alignment.Center) { Notice(state) }
        ShotBar()
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            if (showsSlope) SlopeLegend(isNarrow = !model.following)
            Spacer(Modifier.weight(1f))
            if (!model.following) RoundIcon(Icons.Location, "Terug naar de hole", { model.following = true })
            Pill(if (model.closeUp) "Hele hole" else "Green", if (model.closeUp) Icons.Shrink else Icons.Flag) {
                model.closeUp = !model.closeUp
                model.following = true
            }
            MoreMenu(onSheet, onNote)
        }
    }
}

@Composable
private fun Header(round: Round, hole: Hole, onHoles: () -> Unit) = Row(
    Modifier.padding(top = 4.dp).fillMaxWidth().height(56.dp).clip(RoundedCornerShape(18.dp)).background(OverPhoto)
        .clickable(role = Role.Button, onClickLabel = "Toont alle holes", onClick = onHoles).padding(horizontal = 8.dp),
    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    HoleBadge(hole)
    Column(Modifier.weight(1f)) {
        Text("Par ${hole.par}  ·  SI ${hole.strokeIndex}", style = Type.headline, maxLines = 1)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            TeeDot(round.tee, 10.dp)
            Text("${hole.lengths[round.tee]?.let { "$it m" } ?: "–"} vanaf ${round.tee.label.lowercase()}", style = Type.small, maxLines = 1)
        }
    }
    Icon(Icons.ListNumber, null, Modifier.padding(8.dp).size(24.dp))
}

@Composable
private fun Pill(title: String, icon: ImageVector, onClick: () -> Unit) = FlatButton(onClick, Modifier.height(48.dp), color = OverPhoto, content = Cream) {
    Row(Modifier.padding(horizontal = 14.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(20.dp))
        Text(title, style = Type.small, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/** Alles wat je niet bij elke slag nodig hebt. */
@Composable
private fun MoreMenu(onSheet: (Sheet) -> Unit, onNote: () -> Unit) {
    val model = LocalModel.current
    var isOpen by remember { mutableStateOf(false) }
    Box {
        RoundIcon(Icons.More, "Meer", { isOpen = true }, PhotoGold, Forest)
        DropdownMenu(isOpen, { isOpen = false }, containerColor = Pine) {
            @Composable fun item(text: String, icon: ImageVector, action: () -> Unit) = DropdownMenuItem(
                { Text(text, style = Type.body) }, { isOpen = false; action() }, leadingIcon = { Icon(icon, null, tint = Cream) },
            )
            item("Beginscherm", Icons.Home) { model.isPlaying = false }
            item("Scorekaart", Icons.Card) { onSheet(Sheet.CARD) }
            item("Notitie", Icons.Note, onNote)
            item("Gps opnieuw", Icons.Refresh) { model.resetGps() }
            item("Instellingen", Icons.Settings) { onSheet(Sheet.INFO) }
        }
    }
}

/** Een kleur per graad, gelijk aan tools/fetch_slopes.py. */
private val slopeColors = listOf(0xFF2F6B52, 0xFF8FA574, 0xFFE9CB80, 0xFFC98B3C, 0xFF9C4A22).map { Color(it) }

@Composable
private fun SlopeLegend(isNarrow: Boolean) = Row(
    Modifier.height(48.dp).clip(CircleShape).background(OverPhoto).padding(horizontal = 10.dp)
        .clearAndSetSemantics { contentDescription = "Helling: donkergroen is vlak, goud is steiler, roestbruin is het steilst" },
    Arrangement.spacedBy(5.dp), Alignment.CenterVertically,
) {
    val bold = Type.small.copy(fontWeight = FontWeight.Bold)
    Text("Vlak", style = bold)
    // Met de knop voor je plek erbij is er minder ruimte.
    Row(horizontalArrangement = Arrangement.spacedBy(1.dp)) { for (color in slopeColors) Box(Modifier.size(if (isNarrow) 5.dp else 12.dp, 14.dp).background(color)) }
    Text("Steil", style = bold)
}

/** Knoppen per club. Goud is het advies tot de vlag, crème de gekozen club. */
@Composable
private fun ClubStrip(isOpen: Boolean, advice: Club?, onToggle: () -> Unit, onEdit: () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    val model = LocalModel.current
    val shape = RoundedCornerShape(12.dp)
    FlatButton(
        onToggle, Modifier.size(54.dp, 48.dp), if (isOpen) "Clublijst inklappen" else "Clublijst uitklappen",
        if (isOpen) Cream else OverPhoto, if (isOpen) Forest else Cream, shape,
    ) { Icon(Icons.Club, null, Modifier.size(36.dp)) }
    AnimatedVisibility(isOpen) {
        val scroll = rememberScrollState()
        val clubs = model.clubs
        // Het advies in het midden van de lijst.
        LaunchedEffect(advice?.name, scroll.maxValue) {
            val index = clubs.indexOf(advice)
            if (index >= 0 && scroll.maxValue in 1..<Int.MAX_VALUE) scroll.animateScrollTo(scroll.maxValue * index / clubs.size)
        }
        Column(Modifier.verticalScroll(scroll), Arrangement.spacedBy(6.dp)) {
            for (club in clubs) {
                val isChosen = club.name == model.club
                val isAdvice = club == advice
                FlatButton(
                    { model.club = if (isChosen) null else club.name }, Modifier.size(54.dp, 44.dp).semantics { selected = isChosen },
                    "${club.name}, ${club.meters} meter${if (isAdvice) ", advies" else ""}",
                    if (isChosen) Cream else if (isAdvice) PhotoGold else OverPhoto, if (isChosen || isAdvice) Forest else Cream, shape,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(club.name, style = Type.headline.copy(lineHeight = 19.sp))
                        Text("${club.meters}", fontSize = 12.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            FlatButton(onEdit, Modifier.size(54.dp, 44.dp), "Clubs: vul in hoe ver je elke club slaat", OverPhoto, Cream, shape) {
                Text("Clubs", style = Type.small, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun Notice(state: Display) {
    val model = LocalModel.current
    val context = LocalContext.current
    val text = state.notice ?: return
    val isLocked = model.spot != null
    Row(
        Modifier.clip(CircleShape).background(if (isLocked) PhotoGold else OverPhoto).heightIn(min = 36.dp).padding(horizontal = 14.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) {
        val color = if (isLocked) Forest else Cream
        if (isLocked) Icon(Icons.Lock, null, Modifier.size(18.dp), color)
        else if (model.location.isRestarting) Icon(Icons.Refresh, null, Modifier.size(18.dp), color)
        Text(text, Modifier.weight(1f, fill = false), color, style = Type.small)
        @Composable fun link(title: String, action: () -> Unit) = Box(Modifier.heightIn(min = 44.dp).clickable(role = Role.Button, onClick = action), Alignment.Center) {
            Text(title, color = color, style = Type.small, fontWeight = FontWeight.Bold, textDecoration = TextDecoration.Underline)
        }
        if (isLocked) link("Losmaken") { model.unlock() }
        else if (state.problem != null) link("Instellingen") {
            context.startActivity(
                if (state.problem == LocationSource.Problem.OFF) Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
                else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
            )
        }
    }
}

@Composable
private fun Distances(state: Display, hole: Hole) = Column(Modifier.fillMaxWidth().alpha(if (state.isStale) 0.4f else 1f), horizontalAlignment = Alignment.CenterHorizontally) {
    val model = LocalModel.current
    val green = state.green
    val front = green?.front.orDash()
    val back = green?.back.orDash()
    val label = if (green == null) "Afstand onbekend" else "${state.title} ${state.toGo} meter, voor $front, achter $back"
    val isTiny = LocalConfiguration.current.screenHeightDp < 700
    // Hoog genoeg voor twee adviesvlakken: anders verspringt de kaart als er een bij komt.
    Box(Modifier.fillMaxWidth().heightIn(min = if (state.advice == null) 0.dp else if (isTiny) 86.dp else 98.dp)) {
        Column(Modifier.align(Alignment.Center).clearAndSetSemantics { contentDescription = label }, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(state.title, color = Caption, style = Type.small)
            val size = if (isTiny) 54 else if (isLowScreen()) 64 else 76
            Text(state.toGo.orDash(), fontSize = size.sp, lineHeight = (size + 2).sp, fontWeight = FontWeight.Bold)
        }
        val origin = state.origin
        if (model.showsHazards && origin != null) Column(Modifier.align(Alignment.CenterStart), Arrangement.spacedBy(4.dp)) {
            for (hazard in hazardsAhead(origin, hole)) {
                val isWater = hazard.kind == HazardKind.WATER
                val name = if (isWater) "Water" else "Bunker"
                Row(
                    Modifier.clearAndSetSemantics { contentDescription = "$name, ${hazard.near} tot ${hazard.far} meter" },
                    Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(20.dp).clip(CircleShape).background(if (isWater) Blue else Gold), Alignment.Center) {
                        Text(name.take(1), color = if (isWater) Color.White else Forest, fontSize = 12.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold)
                    }
                    Text("${hazard.near}–${hazard.far}", style = Type.small, fontWeight = FontWeight.Bold)
                }
            }
        }
        val advice = state.advice
        if (advice != null) Column(Modifier.align(Alignment.CenterEnd), Arrangement.spacedBy(3.dp)) {
            val club = advice.club
            val differs = club != advice.byMeters
            val tile = Modifier.width(76.dp)
            if (differs) Column(
                tile.clip(RoundedCornerShape(12.dp)).background(SoftSage).padding(vertical = 1.dp)
                    .clearAndSetSemantics { contentDescription = "Op meters: ${advice.byMeters.name}" },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("Op meters", fontSize = 12.sp, lineHeight = 13.sp, fontWeight = FontWeight.Medium)
                Text(advice.byMeters.name, fontSize = 16.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold)
            }
            Column(
                tile.clip(RoundedCornerShape(18.dp)).background(Gold).padding(vertical = if (differs) 2.dp else 8.dp)
                    .clearAndSetSemantics { contentDescription = "Advies: ${club.name}, ${club.meters} meter" },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val small = if (differs) Type.small.copy(fontSize = 12.sp, lineHeight = 14.sp) else Type.small
                Text("Advies", style = small)
                Text(club.name, fontSize = if (differs) 24.sp else 30.sp, lineHeight = if (differs) 25.sp else 36.sp, fontWeight = FontWeight.Bold)
                // Met twee vlakken past deze regel niet op een lage telefoon. De meters staan ook in de clublijst.
                if (!differs || !isTiny) Text("${club.meters} m", style = small)
            }
        }
    }
    // Onder het adviesvlak, want ernaast past hij niet op een smalle telefoon.
    Text(buildAnnotatedString {
        fun part(name: String, value: String) {
            append("$name ")
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(value) }
        }
        part("Voor", front)
        if (state.toFlag != null) part("  Midden", green?.middle.orDash())
        part("  Achter", back)
    }, Modifier.clearAndSetSemantics {}, style = Type.body.copy(fontSize = 16.sp))
}

@Composable
private fun NoteLine(note: String, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 32.dp).clickable(role = Role.Button, onClickLabel = "Wijzigt de notitie", onClick = onClick),
    Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
) {
    Icon(Icons.Note, null, Modifier.size(20.dp))
    Text(note, style = Type.small, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun NoteDialog(hole: Int, note: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var draft by remember { mutableStateOf(note) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Notitie bij hole $hole") },
        text = { OutlinedTextField(draft, { draft = it }, Modifier.semantics { contentDescription = "Notitie" }, placeholder = { Text("Bijvoorbeeld: links houden") }) },
        dismissButton = { TextButton(onDismiss) { Text("Annuleer", color = Cream) } },
        confirmButton = { TextButton({ onSave(draft); onDismiss() }) { Text("Bewaar", color = PhotoGold, fontWeight = FontWeight.Bold) } },
    )
}

/** Waarom dit het advies is. Op de plek van de windregel, met de wind er klein naast: zo verspringt de kaart niet. */
@Composable
private fun ReasonLine(reason: String, wind: Wind?, direction: Double, isStale: Boolean) = Row(
    Modifier.fillMaxWidth().alpha(if (isStale) 0.4f else 1f).clip(CircleShape).background(SoftSage).heightIn(min = 28.dp).padding(horizontal = 14.dp),
    Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
) {
    val bold = Type.small.copy(fontWeight = FontWeight.Bold)
    Text(reason, Modifier.weight(1f), style = bold, maxLines = 2)
    val speed = wind?.speed?.roundToInt() ?: 0
    if (wind != null && speed > 0) {
        Icon(Icons.Up, null, Modifier.size(18.dp).rotate(wind.turn(direction).toFloat()))
        Text("$speed m/s", Modifier.semantics { contentDescription = "Wind $speed meter per seconde" }, style = bold)
    }
}

/** Wind ten opzichte van de speelrichting: pijltje omhoog is wind mee. */
@Composable
private fun WindLine(wind: Wind, direction: Double, meters: Int?, isStale: Boolean) = Row(
    Modifier.fillMaxWidth().heightIn(min = 28.dp).alpha(if (isStale) 0.4f else 1f),
    Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
) {
    val speed = wind.speed.roundToInt()
    val plays = meters?.let { wind.plays(it, direction) }
    // Bij een putt of een tikje naar de green zegt het niets.
    val distance = if (plays == meters || (meters ?: 0) < 30) "" else ", speelt als $plays m"
    val side = when (wind.side(direction)) {
        Wind.Side.BEHIND -> "mee"
        Wind.Side.AGAINST -> "tegen"
        Wind.Side.LEFT -> "van links"
        Wind.Side.RIGHT -> "van rechts"
    }
    if (speed > 0) Box(Modifier.size(28.dp).clip(CircleShape).background(Gold), Alignment.Center) {
        Icon(Icons.Up, null, Modifier.size(20.dp).rotate(wind.turn(direction).toFloat()))
    }
    Text(if (speed == 0) "Geen wind" else "Wind $speed m/s $side$distance", style = Type.small, fontWeight = FontWeight.Bold)
}

@Composable
private fun NextHoleBar(next: Int) {
    val model = LocalModel.current
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Gold).padding(start = 16.dp, top = 8.dp, end = 8.dp, bottom = 8.dp),
        Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
    ) {
        Text("Naar hole $next?", Modifier.weight(1f), style = Type.title3)
        FlatButton({ model.stay() }, Modifier.size(72.dp, 48.dp), color = Cream, shape = shape) { Text("Nee", style = Type.headline) }
        FlatButton({ model.show { it.forward() } }, Modifier.size(72.dp, 48.dp), color = Pine, content = Cream, shape = shape) { Text("Ja", style = Type.headline) }
    }
}

@Composable
private fun SeatPicker(round: Round, seat: Int, onChoose: (Int) -> Unit) = Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    round.names.zip(round.seats).forEachIndexed { index, (name, player) ->
        val count = player.strokes[round.hole].orDash()
        FlatButton(
            { onChoose(index) }, Modifier.weight(1f).height(44.dp).semantics { selected = index == seat }, "$name, $count slagen",
            if (index == seat) Gold else SoftSage, shape = RoundedCornerShape(14.dp),
        ) {
            Row(Modifier.padding(horizontal = 6.dp), Arrangement.spacedBy(5.dp)) {
                Text(name, Modifier.weight(1f, fill = false), style = Type.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(count, style = Type.small, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StrokeCounter(round: Round, hole: Hole, seat: Int, isSimple: Boolean) {
    val model = LocalModel.current
    val own = round.roundOf(seat)
    val strokes = own.strokes[round.hole]
    val extra = own.extraStrokes(hole, model.course)
    val points = own.points(hole, model.course)
    var opensMenu by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(SoftSage).padding(start = 16.dp, top = 8.dp, end = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(if (seat == 0) "Slagen" else "Slagen ${round.names[seat]}", style = Type.title3, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!isSimple && extra != null) {
                val gap = if (LocalConfiguration.current.screenWidthDp < 400) "\n" else ", "
                Text("$extra extra${points?.let { gap + pointsText(it) }.orEmpty()}", color = Caption, style = Type.small, maxLines = 2)
            }
        }
        FlatButton(
            { model.setStrokes((strokes ?: 0) - 1, seat) }, Modifier.size(72.dp, 54.dp), "Slag eraf", Sage.copy(alpha = 0.55f), shape = shape, enabled = strokes != null,
        ) { Icon(Icons.Minus, null, Modifier.size(32.dp)) }
        Text(
            strokes.orDash(), Modifier.widthIn(min = 60.dp).semantics { contentDescription = "Slagen: ${strokes ?: 0}" },
            fontSize = 36.sp, lineHeight = 42.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
        )
        Box(
            Modifier.size(72.dp, 54.dp).clip(shape).background(Gold)
                .combinedClickable(role = Role.Button, onLongClickLabel = "Par of strafslag invullen", onLongClick = { opensMenu = true }) {
                    model.addStroke(StrokeKind.PLAIN, seat)
                }
                .semantics { contentDescription = "Slag erbij" },
            Alignment.Center,
        ) {
            Icon(Icons.Plus, null, Modifier.size(32.dp))
            DropdownMenu(opensMenu, { opensMenu = false }, containerColor = Pine) {
                DropdownMenuItem({ Text("Par (${hole.par} slagen)", color = Cream, style = Type.body) }, {
                    opensMenu = false
                    model.setStrokes(hole.par, seat)
                })
                DropdownMenuItem({ Text("Slag met strafslag (+2)", color = Cream, style = Type.body) }, {
                    opensMenu = false
                    model.addStroke(StrokeKind.PLAIN, seat)
                    model.addStroke(StrokeKind.PENALTY, seat)
                })
            }
        }
    }
}

/** Strafslag, chip of putt: telt één slag en onthoudt wat het was. */
@Composable
private fun KindButtons(round: Round, seat: Int) = Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    val model = LocalModel.current
    val kinds = listOfNotNull(
        if (model.showsPenalties) "Strafslag" to StrokeKind.PENALTY else null,
        if (model.showsPutts) "Chip" to StrokeKind.CHIP else null, if (model.showsPutts) "Putt" to StrokeKind.PUTT else null,
    )
    for ((name, kind) in kinds) {
        val count = round.roundOf(seat).count(kind, onHole = round.hole)
        FlatButton(
            { model.addStroke(kind, seat) }, Modifier.weight(1f).height(48.dp).semantics { stateDescription = "$count geteld" }, "$name erbij",
            if (count > 0) Gold else SoftSage, shape = RoundedCornerShape(16.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(name, fontWeight = FontWeight.SemiBold, maxLines = 1)
                if (count > 0) Text("$count", style = Type.title3)
            }
        }
    }
}

@Composable
private fun Navigation(round: Round, onHoles: () -> Unit, onCard: () -> Unit) = Row(
    Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
) {
    val model = LocalModel.current
    RoundIcon(Icons.Back, "Vorige hole", { model.show { it.back() } }, SoftSage, Forest, round.canGoBack)
    Text("Hole ${round.hole}", Modifier.clip(CircleShape).clickable(role = Role.Button, onClickLabel = "Toont alle holes", onClick = onHoles).padding(4.dp, 12.dp), style = Type.title3, maxLines = 1)
    if (round.canGoForward || round.isFull) {
        RoundIcon(Icons.Forward, "Volgende hole", { model.show { it.forward() } }, SoftSage, Forest, round.canGoForward)
        Spacer(Modifier.weight(1f))
    } else {
        val next = model.course.label(round.loop.other).replaceFirstChar { it.lowercase() }
        Box(Modifier.weight(1f).heightIn(min = 48.dp).clickable(role = Role.Button) { model.show { it.continueWithOtherLoop() } }, Alignment.CenterStart) {
            Text(if (model.course.isPlayedTwice) "Nog een keer rond" else "Verder met $next", style = Type.small.copy(lineHeight = 17.sp), fontWeight = FontWeight.Bold, maxLines = 2)
        }
    }
    val score = round.score(model.course)
    FlatButton(onCard, Modifier.height(48.dp)) {
        Text(
            if (round.playedHoles.isEmpty()) "Scorekaart" else "Totaal ${score.strokes} (${score.toParText})",
            Modifier.padding(horizontal = 14.dp), style = Type.headline.copy(fontSize = 16.sp), maxLines = 1,
        )
    }
}

/** Alle holes met je eigen slagen. Tik op een hole om erheen te gaan. */
@Composable
private fun HoleDrawer(round: Round, modifier: Modifier, onSelect: (Int) -> Unit) {
    val model = LocalModel.current
    val scroll = rememberScrollState()
    LaunchedEffect(scroll.maxValue) { if (round.loop == Loop.B && scroll.maxValue < Int.MAX_VALUE) scroll.scrollTo(scroll.maxValue) }
    ForestBackground(modifier.fillMaxHeight()) {
        Column(Modifier.verticalScroll(scroll).systemBarsPadding().padding(horizontal = 14.dp)) {
            for (loop in Loop.entries) {
                SectionTitle(model.course.label(loop))
                for (number in loop.holes) {
                    val hole = model.course.holes[number - 1]
                    val isCurrent = number == round.hole
                    val strokes = round.strokes[number]
                    val label = "Hole $number, par ${hole.par}${strokes?.let { ", $it slagen" }.orEmpty()}"
                    FlatButton(
                        { onSelect(number) }, Modifier.fillMaxWidth().height(44.dp).semantics { selected = isCurrent }, label,
                        if (isCurrent) Gold else Color.Transparent, if (isCurrent) Forest else Cream, RoundedCornerShape(12.dp),
                    ) {
                        Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("$number", Modifier.width(46.dp), style = Type.title3)
                            Text("Par ${hole.par}", Modifier.weight(1f), style = Type.small)
                            Text(strokes.orDash(), style = Type.title3)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CardSheet(round: Round, onClose: () -> Unit) {
    val model = LocalModel.current
    var asksToFinish by remember { mutableStateOf(false) }
    val isEmpty = round.playedHoles.isEmpty()
    ScorecardPage(round, onClose, closeText = "Sluit", onSelect = { number ->
        onClose()
        model.show { it.select(number) }
    }) {
        FlatButton({ asksToFinish = true }, Modifier.fillMaxWidth().height(52.dp), color = Gold, content = Forest) { Text("Ronde afsluiten", style = Type.headline) }
    }
    if (asksToFinish) Ask(
        if (isEmpty) "Stoppen met deze ronde?" else "Ronde afsluiten?",
        if (isEmpty) "Je hebt nog geen slagen ingevuld." else "Je score wordt bewaard bij Rondes.",
        if (isEmpty) "Stoppen" else "Afsluiten", onDismiss = { asksToFinish = false },
    ) { model.finish() }
}
