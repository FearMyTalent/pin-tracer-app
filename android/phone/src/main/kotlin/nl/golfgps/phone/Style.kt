package nl.golfgps.phone

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.collectIsDraggedAsState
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import nl.golfgps.core.Tee

val Forest = Color(0.078f, 0.176f, 0.141f)
/** Bijschriften op crème. Gewoon grijs is in de zon te licht. */
val Caption = Forest.copy(alpha = 0.85f)
val Pine = Color(0.157f, 0.329f, 0.263f)
val Sage = Color(0.635f, 0.725f, 0.692f)
val SoftSage = Sage.copy(alpha = 0.28f)
val Cream = Color(0.969f, 0.961f, 0.937f)
/** Alleen voor vlakken met donkere tekst en voor sierlijnen. */
val Gold = Color(0.718f, 0.608f, 0.388f)
/** Lichter goud, voor de luchtfoto en voor tekst op bosgroen: daar valt het gewone goud weg. */
val PhotoGold = Color(0.98f, 0.85f, 0.55f)
/** Rand om het water op de luchtfoto. */
val Water = Color(0.35f, 0.72f, 1f)
val Blue = Color(0.04f, 0.52f, 1f)
/** Knoppen op de luchtfoto. Bijna dicht, zodat ze in de zon leesbaar blijven. */
val OverPhoto = Forest.copy(alpha = 0.9f)

val Tee.color: Color
    get() = when (this) {
        Tee.WHITE -> Color.White
        Tee.YELLOW -> Color(1f, 0.84f, 0.04f)
        Tee.BLUE -> Blue
        Tee.RED -> Color(1f, 0.27f, 0.23f)
        Tee.ORANGE -> Color(1f, 0.62f, 0.04f)
    }

object Type {
    val small = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium)
    val body = TextStyle(fontSize = 17.sp, lineHeight = 23.sp)
    val headline = TextStyle(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold)
    val title3 = TextStyle(fontSize = 20.sp, lineHeight = 25.sp, fontWeight = FontWeight.Bold)
    val title2 = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold)
    val large = TextStyle(fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold)
}

/** Cormorant Garamond, zie App/Fonts/OFL.txt. Alleen voor titels: de cijfers springen in dit lettertype. */
@Composable
fun serif(size: Int): TextStyle {
    val assets = LocalContext.current.assets
    val family = remember { FontFamily(Font("CormorantGaramond-SemiBold.ttf", assets, FontWeight.SemiBold)) }
    return TextStyle(fontFamily = family, fontWeight = FontWeight.SemiBold, fontSize = size.sp, lineHeight = (size * 1.1).sp)
}

@Composable
fun PinTracerTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        darkColorScheme(
            primary = Gold, onPrimary = Forest, background = Forest, onBackground = Cream, surface = Forest, onSurface = Cream,
            surfaceContainer = Pine, surfaceContainerHigh = Pine, onSurfaceVariant = Cream, secondary = PhotoGold, onSecondary = Forest,
        ),
    ) {
        CompositionLocalProvider(LocalContentColor provides Cream, LocalTextStyle provides Type.body, content = content)
    }
}

/** Voor schermen waar alles naast elkaar moet passen: grote letters groeien hier maar een beetje mee. */
@Composable
fun LimitedText(content: @Composable () -> Unit) {
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.15f)), content = content)
}

/** Donkere tekst op een licht vlak. */
@Composable
fun OnCream(content: @Composable () -> Unit) = CompositionLocalProvider(LocalContentColor provides Forest, content = content)

private val pictures = LruCache<String, ImageBitmap>(8)

/** Een afbeelding uit de iPhone-app. */
@Composable
fun Picture(name: String, modifier: Modifier = Modifier, file: String = "$name.png", tint: Color? = null, scale: ContentScale = ContentScale.Fit) {
    val assets = LocalContext.current.assets
    val image = remember(file) {
        pictures.get(file) ?: assets.open("$name.imageset/$file").use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 2 })!!.asImageBitmap()
        }.also { pictures.put(file, it) }
    }
    Image(image, contentDescription = null, modifier = modifier, contentScale = scale, colorFilter = tint?.let { ColorFilter.tint(it) })
}

/** Bosgroen met hoogtelijnen. */
@Composable
fun ForestBackground(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(modifier.background(Forest)) {
        Picture("contours", Modifier.matchParentSize().alpha(0.09f), scale = ContentScale.Crop)
        content()
    }
}

private val keyboardBar = 60.dp

@Composable
private fun isKeyboardOpen() = WindowInsets.ime.getBottom(LocalDensity.current) > 0

/** Houdt een lijst boven het toetsenbord en de balk met Klaar, zodat het vak dat je invult vrij blijft. */
@Composable
fun Modifier.aboveKeyboard(): Modifier = imePadding().padding(bottom = if (isKeyboardOpen()) keyboardBar else 0.dp)

/** Vaste balk boven het toetsenbord: niet elk toetsenbord heeft een eigen toets om te sluiten. */
@Composable
fun BoxScope.CloseKeyboard() {
    if (!isKeyboardOpen()) return
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    Box(Modifier.align(Alignment.BottomCenter).imePadding().fillMaxWidth().height(keyboardBar).background(Forest).padding(horizontal = 16.dp), Alignment.CenterEnd) {
        FlatButton({ focus.clearFocus(); keyboard?.hide() }, Modifier.height(48.dp), color = PhotoGold, content = Forest) {
            Text("Klaar", Modifier.padding(horizontal = 22.dp), style = Type.headline)
        }
    }
}

/** Een lijst met invulvakken: zelf scrollen sluit het toetsenbord. */
@Composable
fun CloseKeyboardOnScroll(scroll: ScrollState) {
    val focus = LocalFocusManager.current
    // Alleen slepen met je vinger telt: Android scrolt ook zelf, om het vak boven het toetsenbord te houden.
    val isDragged by scroll.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(isDragged) { if (isDragged) focus.clearFocus() }
}

/** Groen achter de knoppen van Android, anders vallen die weg boven een crème blok. */
@Composable
fun BoxScope.NavigationShade() =
    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().windowInsetsBottomHeight(WindowInsets.navigationBars).background(Forest.copy(alpha = 0.85f)))

/** Kop boven een blok, met een gouden lijn ernaast. */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().padding(top = 18.dp, bottom = 8.dp).semantics(mergeDescendants = true) { heading() },
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Text(
            text.uppercase(), Modifier.semantics { contentDescription = text },
            PhotoGold, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 2.sp,
        )
        HorizontalDivider(Modifier.weight(1f), color = Gold.copy(alpha = 0.7f))
    }
}

/** Een blok in een lijst. Zet tussen de regels zelf een `Line`. */
@Composable
fun Block(modifier: Modifier = Modifier, color: Color = Cream, content: @Composable ColumnScope.() -> Unit) = OnCream {
    Column(modifier.fillMaxWidth().padding(bottom = 6.dp).clip(RoundedCornerShape(24.dp)).background(color), content = content)
}

@Composable
fun Line() = HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = Forest.copy(alpha = 0.15f))

/** Uitleg onder een blok. Stevig en licht, voor in de zon. */
@Composable
fun SmallPrint(text: String) =
    Text(text, Modifier.padding(horizontal = 16.dp, vertical = 6.dp), Cream.copy(alpha = 0.88f), style = Type.small.copy(fontWeight = FontWeight.SemiBold))

@Composable
fun LargeTitle(text: String) =
    Text(text, Modifier.padding(top = 12.dp).semantics { heading() }, Cream, style = serif(40))

/** Een regel die je kunt aantikken, minstens 48 dp hoog. */
@Composable
fun TapRow(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) = Row(
    modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 8.dp),
    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) { content() }

/** Knop met een eigen vlak. `label` is wat een schermlezer voorleest. */
@Composable
fun FlatButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, label: String? = null, color: Color = SoftSage, content: Color = LocalContentColor.current,
    shape: Shape = CircleShape, enabled: Boolean = true, inside: @Composable () -> Unit,
) = Box(
    modifier.alpha(if (enabled) 1f else 0.35f).clip(shape).background(color)
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .semantics(mergeDescendants = true) { if (label != null) contentDescription = label },
    Alignment.Center,
) { CompositionLocalProvider(LocalContentColor provides content) { inside() } }

@Composable
fun RoundIcon(icon: ImageVector, label: String, onClick: () -> Unit, color: Color = OverPhoto, content: Color = Cream, enabled: Boolean = true) =
    FlatButton(onClick, Modifier.size(48.dp), label, color, content, enabled = enabled) { Icon(icon, null, Modifier.size(24.dp)) }

/** Ligt er een ander scherm overheen, dan leest een schermlezer dit niet meer voor. */
fun Modifier.covered(isCovered: Boolean): Modifier = if (isCovered) clearAndSetSemantics {} else this

/** Vult een heel scherm over het vorige heen, met een titel en links een knop om te sluiten. */
@Composable
fun Page(
    title: String, onClose: () -> Unit, closeText: String? = null, isCovered: Boolean = false, action: @Composable () -> Unit = {}, content: @Composable BoxScope.() -> Unit,
) {
    BackHandler(onBack = onClose)
    // Vangt alle tikken op: eronder ligt nog een scherm. Geen `clickable`, want dan is de hele pagina een knop voor een schermlezer.
    ForestBackground(Modifier.fillMaxSize().covered(isCovered).pointerInput(Unit) { detectTapGestures {} }) {
        Column(Modifier.statusBarsPadding()) {
            Box(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 8.dp)) {
                Text(
                    title, Modifier.align(Alignment.Center).padding(horizontal = 84.dp).semantics { heading() },
                    style = serif(24), textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Box(Modifier.align(Alignment.CenterStart)) {
                    if (closeText == null) RoundIcon(Icons.Back, "Terug", onClose, Color.Transparent)
                    else TextButton(onClose) { Text(closeText, color = Cream, style = Type.body) }
                }
                Box(Modifier.align(Alignment.CenterEnd)) { action() }
            }
            Box(Modifier.weight(1f)) {
                content()
                CloseKeyboard()
            }
        }
        NavigationShade()
    }
}

@Composable
fun Ask(title: String, text: String, yes: String, danger: Boolean = false, onDismiss: () -> Unit, onYes: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title) },
    text = { Text(text) },
    dismissButton = { TextButton(onDismiss) { Text("Annuleer", color = Cream) } },
    confirmButton = {
        TextButton({ onDismiss(); onYes() }) { Text(yes, color = if (danger) Color(1f, 0.6f, 0.55f) else PhotoGold, fontWeight = FontWeight.Bold) }
    },
)

@Composable
fun TeeDot(tee: Tee, size: Dp) = Canvas(Modifier.size(size)) {
    drawCircle(tee.color)
    drawCircle(Forest.copy(alpha = 0.3f), this.size.minDimension / 2 - 0.5.dp.toPx(), style = Stroke(1.dp.toPx()))
}

@Composable
fun TeePicker(tees: List<Tee>, tee: Tee, onChoose: (Tee) -> Unit) = LimitedText {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp, horizontal = 6.dp)) {
        for (option in tees) {
            val isChosen = option == tee
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).selectable(isChosen, role = Role.RadioButton) { onChoose(option) }.padding(vertical = 6.dp),
                Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally,
            ) {
                Box(Modifier.height(40.dp), Alignment.Center) {
                    TeeDot(option, if (isChosen) 38.dp else 30.dp)
                    if (isChosen) Icon(Icons.Check, null, Modifier.size(24.dp), Forest)
                }
                Text(option.label, style = Type.small, fontWeight = if (isChosen) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
            }
        }
    }
}
