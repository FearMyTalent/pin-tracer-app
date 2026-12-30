package nl.golfgps.phone

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import nl.golfgps.core.Course
import nl.golfgps.core.Loop
import nl.golfgps.core.Round
import nl.golfgps.core.points

private enum class HomeTab(val title: String, val icon: ImageVector) {
    COURSES("Banen", Icons.Flag), ROUNDS("Rondes", Icons.Card), BAG("Tas", Icons.Golf), MORE("Meer", Icons.Settings)
}

private enum class MorePage { HANDICAP, NEWS, INFO }

@Composable
fun HomeScreen() {
    val model = LocalModel.current
    var tab by rememberSaveable { mutableStateOf(HomeTab.COURSES) }
    var barIsSmall by remember(tab) { mutableStateOf(false) }
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    /** Begintijd van de geopende ronde. */
    var opened by rememberSaveable { mutableStateOf<Long?>(null) }
    var page by rememberSaveable { mutableStateOf<MorePage?>(null) }
    /** Club waarvan de gemeten slagen open staan. */
    var shotsOf by rememberSaveable { mutableStateOf<String?>(null) }

    BackHandler(tab != HomeTab.COURSES) { tab = HomeTab.COURSES }
    ForestBackground(Modifier.fillMaxSize()) {
        val scroll = remember(tab) { ScrollState(0) }
        val step = with(LocalDensity.current) { 48.dp.roundToPx() }
        // Naar beneden scrollen maakt de balk klein, naar boven weer groot. In stappen, zodat een trilling niet telt.
        LaunchedEffect(scroll) {
            var last = 0
            snapshotFlow { scroll.value / step }.collect {
                if (it != last) barIsSmall = it > last
                last = it
            }
        }
        Box(Modifier.fillMaxSize().covered(chosen != null || opened != null || page != null || shotsOf != null)) {
            when (tab) {
                HomeTab.COURSES -> Courses(scroll) { chosen = it }
                HomeTab.ROUNDS -> Rounds(scroll) { opened = it }
                HomeTab.BAG -> Box(Modifier.statusBarsPadding()) { ClubList(scroll, isUnderBar = true) { shotsOf = it } }
                HomeTab.MORE -> More(scroll) { page = it }
            }
            NavigationShade()
            HomeBar(tab, barIsSmall, Modifier.align(Alignment.BottomStart)) { if (barIsSmall) barIsSmall = false else tab = it }
            CloseKeyboard()
        }

        model.courses.firstOrNull { it.id == chosen }?.let { course -> StartScreen(course) { chosen = null } }
        model.history.firstOrNull { it.startedOn.toEpochMilli() == opened }?.let { round -> ScorecardPage(round, { opened = null }) }
        shotsOf?.let { ShotsPage(it) { shotsOf = null } }
        when (page) {
            MorePage.HANDICAP -> Page("Mijn handicap", { page = null }) {
                PageList { HandicapFields(model.player, "Mijn handicap") { model.player = it } }
            }
            MorePage.NEWS -> ChangelogScreen { page = null }
            MorePage.INFO -> InfoScreen { page = null }
            null -> {}
        }
    }
}

/** Inhoud van een scherm dat je kunt scrollen. */
@Composable
fun PageList(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val scroll = rememberScrollState()
    CloseKeyboardOnScroll(scroll)
    Column(
        modifier.fillMaxSize().aboveKeyboard().verticalScroll(scroll).navigationBarsPadding().padding(horizontal = 16.dp).padding(bottom = 24.dp),
        content = content,
    )
}

/** Zwevende balk onder het beginscherm. Klein tijdens het scrollen: alleen het gekozen tabblad blijft over. */
@Composable
private fun HomeBar(tab: HomeTab, isSmall: Boolean, modifier: Modifier, onChoose: (HomeTab) -> Unit) = LimitedText {
    Box(modifier.navigationBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp).then(if (isSmall) Modifier else Modifier.fillMaxWidth()), Alignment.Center) {
        Row(
            Modifier.shadow(10.dp, CircleShape).clip(CircleShape).background(Pine).border(1.dp, Cream.copy(alpha = 0.18f), CircleShape)
                .animateContentSize().padding(5.dp).widthIn(max = 380.dp),
        ) {
            for (item in HomeTab.entries) {
                val isChosen = item == tab
                if (!isChosen && isSmall) continue
                FlatButton(
                    { onChoose(item) }, (if (isSmall) Modifier.width(56.dp) else Modifier.weight(1f)).height(52.dp).semantics { selected = isChosen },
                    if (isSmall) "Toon de tabbladen" else item.title, if (isChosen) PhotoGold else Color.Transparent, if (isChosen) Forest else Cream,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(item.icon, null, Modifier.size(24.dp))
                        if (!isSmall) Text(item.title, fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }
        }
    }
}

/** Een tabblad: is de grote titel uit beeld gescrold, dan staat hij klein bovenaan. */
@Composable
private fun TabPage(title: String, scroll: ScrollState, after: Int, content: @Composable ColumnScope.() -> Unit) = Box(Modifier.fillMaxSize()) {
    Column(Modifier.verticalScroll(scroll).statusBarsPadding().navigationBarsPadding().padding(horizontal = 16.dp).padding(bottom = 88.dp), content = content)
    val limit = with(LocalDensity.current) { after.dp.roundToPx() }
    AnimatedVisibility(scroll.value > limit, enter = fadeIn(), exit = fadeOut()) {
        Column(Modifier.background(Forest).statusBarsPadding().clearAndSetSemantics {}) {
            Text(title, Modifier.fillMaxWidth().padding(vertical = 7.dp), style = serif(24), textAlign = TextAlign.Center)
            HorizontalDivider(color = Gold.copy(alpha = 0.7f))
        }
    }
}

@Composable
private fun Courses(scroll: ScrollState, onChoose: (String) -> Unit) = TabPage("Pin Tracer", scroll, after = 120) {
    val model = LocalModel.current
    var asksToDiscard by remember { mutableStateOf(false) }
    val away = with(LocalDensity.current) { 110.dp.toPx() }
    Column(
        // Krimpt terwijl het onder de statusbalk schuift.
        Modifier.fillMaxWidth().padding(top = 20.dp).graphicsLayer {
            val gone = (scroll.value / away).coerceIn(0f, 1f)
            alpha = 1 - gone
            scaleX = 1 - 0.4f * gone
            scaleY = scaleX
            transformOrigin = TransformOrigin(0.5f, 1f)
        },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box {
            Picture("mark", Modifier.height(92.dp), tint = Cream)
            Picture("flag", Modifier.height(92.dp), tint = PhotoGold)
        }
        Text("Pin Tracer", style = serif(46))
    }
    val round = model.round
    if (round != null) {
        SectionTitle("Lopende ronde")
        SwipeToDelete({ asksToDiscard = true }) {
            Block(color = Gold) {
                TapRow({ model.isPlaying = true }) {
                    Column(Modifier.weight(1f)) {
                        Text("Verder op hole ${round.hole}", style = Type.title2)
                        Text("${model.course.name}, ${model.course.label(round)}", style = Type.small)
                    }
                    Icon(Icons.Play, null, Modifier.size(30.dp))
                }
            }
        }
    }
    CourseList("Gepinde banen", model.pinnedCourses, onChoose)
    CourseList(if (model.pinnedCourses.isEmpty()) "Kies je golfbaan" else "Andere banen", model.otherCourses, onChoose)
    if (asksToDiscard) Ask(
        "Ronde verwijderen?", "Deze ronde en je slagen worden niet bewaard.", "Verwijder", danger = true, onDismiss = { asksToDiscard = false },
    ) { model.discard() }
}

@Composable
private fun CourseList(title: String, courses: List<Course>, onChoose: (String) -> Unit) {
    if (courses.isEmpty()) return
    SectionTitle(title)
    Block {
        courses.forEachIndexed { index, course ->
            if (index > 0) HorizontalDivider(color = Forest.copy(alpha = 0.15f))
            CourseRow(course) { onChoose(course.id) }
        }
    }
}

/** Ingedrukt houden op een baan: meteen beginnen, met je vaste tee en zonder medespelers. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CourseRow(course: Course, onClick: () -> Unit) {
    val model = LocalModel.current
    val isPinned = course.id in model.pinned
    var opensMenu by remember { mutableStateOf(false) }
    val holes = if (course.isPlayedTwice) course.holes.take(9) else course.holes
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f).combinedClickable(role = Role.Button, onLongClickLabel = "Meteen beginnen", onLongClick = { opensMenu = true }, onClick = onClick)) {
            // De foto groeit mee met een naam van twee regels.
            Picture(course.id, Modifier.matchParentSize().wrapContentWidth(Alignment.Start).width(104.dp), "${course.id}.jpg", scale = ContentScale.Crop)
            Column(Modifier.heightIn(min = 84.dp).padding(start = 118.dp, top = 8.dp, bottom = 8.dp), Arrangement.Center) {
                Text(course.name, style = serif(24))
                Text("${holes.size} holes, par ${holes.sumOf { it.par }}", color = Caption, style = Type.small)
            }
            DropdownMenu(opensMenu, { opensMenu = false }, containerColor = Pine) {
                @Composable fun item(text: String, action: () -> Unit) =
                    DropdownMenuItem({ Text(text, color = Cream, style = Type.body) }, { opensMenu = false; action() })
                val round = model.round
                if (round != null && model.course.id == course.id) item("Verder op hole ${round.hole}") { model.isPlaying = true }
                if (round?.playedHoles?.isNotEmpty() == true) {
                    Text("Je lopende ronde wordt bewaard bij Rondes", Modifier.padding(12.dp, 6.dp), PhotoGold, style = Type.small)
                }
                if (course.isPlayedTwice) {
                    item("Start één keer rond") { model.start(Loop.A, on = course) }
                    item("Start twee keer rond") { model.start(Loop.A, isFull = true, on = course) }
                } else {
                    item("Start hole 1 t/m 9") { model.start(Loop.A, on = course) }
                    item("Start hole 10 t/m 18") { model.start(Loop.B, on = course) }
                    item("Start 18 holes") { model.start(Loop.A, isFull = true, on = course) }
                }
            }
        }
        FlatButton(
            { model.togglePin(course) }, Modifier.size(52.dp, 60.dp), if (isPinned) "Losmaken: ${course.name}" else "Pinnen: ${course.name}",
            Color.Transparent, if (isPinned) Pine else Caption,
        ) { Icon(if (isPinned) Icons.PinFill else Icons.Pin, null, Modifier.size(24.dp)) }
    }
}

@Composable
private fun Rounds(scroll: ScrollState, onOpen: (Long) -> Unit) = Box(Modifier.fillMaxSize()) {
    val model = LocalModel.current
    val played = (model.pinnedCourses + model.otherCourses).filter { course -> model.history.any { it.course == course.id } }
    TabPage("Rondes", scroll, after = 50) {
        LargeTitle("Rondes")
        for (course in played) {
            SectionTitle(course.name)
            for (round in model.history.filter { it.course == course.id }) {
                key(round.startedOn) {
                    SwipeToDelete({ model.forget(round) }) {
                        Block { TapRow({ onOpen(round.startedOn.toEpochMilli()) }) { HistoryRow(round, course) } }
                    }
                }
            }
        }
    }
    if (played.isEmpty()) EmptyRounds()
}

@Composable
private fun BoxScope.EmptyRounds() = Column(
    Modifier.align(Alignment.Center).padding(32.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally,
) {
    Icon(Icons.Card, null, Modifier.size(48.dp), Sage)
    Text("Nog geen rondes", style = Type.title2)
    Text("Sluit je een ronde af, dan staat hij hier.", color = Sage, style = Type.small, textAlign = TextAlign.Center)
}

@Composable
private fun HistoryRow(round: Round, course: Course) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
    val score = round.score(course)
    TeeDot(round.tee, 12.dp)
    Column(Modifier.weight(1f)) {
        Text(dateText(round.startedOn, "d MMMM yyyy"), style = Type.headline)
        val points = round.points(course)?.let { ", ${pointsText(it)}" }.orEmpty()
        Text("${round.strokes.size} holes, tee ${round.tee.label.lowercase()}$points", color = Caption, style = Type.small)
    }
    Column(horizontalAlignment = Alignment.End) {
        Text("${score.strokes}", style = Type.title2)
        Text(score.toParText, color = Pine, style = Type.small)
    }
    Icon(Icons.Forward, null, Modifier.size(20.dp), Caption)
}

@Composable
private fun More(scroll: ScrollState, onOpen: (MorePage) -> Unit) = TabPage("Meer", scroll, after = 50) {
    val model = LocalModel.current
    @Composable fun gold(icon: ImageVector) = Box(Modifier.size(36.dp).clip(CircleShape).background(Gold), Alignment.Center) { Icon(icon, null, Modifier.size(22.dp)) }
    LargeTitle("Meer")
    Block(Modifier.padding(top = 14.dp)) {
        TapRow({ onOpen(MorePage.HANDICAP) }) {
            gold(Icons.Person)
            Text("Mijn handicap", Modifier.weight(1f))
            Text(model.player.handicap?.let(::handicapText) ?: "Vul in", color = Caption)
        }
        Line()
        TapRow({ onOpen(MorePage.INFO) }) {
            gold(Icons.Settings)
            Text("Info en instellingen", Modifier.weight(1f))
        }
    }
    Block(Modifier.padding(top = 14.dp)) {
        TapRow({ onOpen(MorePage.NEWS) }) {
            Text("Versie $currentVersion", Modifier.weight(1f))
            Text("Wat is er nieuw", color = Caption)
        }
    }
}
