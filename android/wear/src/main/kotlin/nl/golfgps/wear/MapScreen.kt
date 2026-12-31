package nl.golfgps.wear

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.Paint
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import nl.golfgps.core.Coordinate
import nl.golfgps.core.HazardKind
import nl.golfgps.core.centroid
import kotlin.math.exp

private val Water = Color(0xFF1C6FD0).copy(alpha = 0.8f)
private val WaterEdge = Color(0xFF9FD2FF)
private val Sand = Color(0xFFFFE9B0)
private val GreenFill = Color(0xFF7FE08A).copy(alpha = 0.45f)
private val You = Color(0xFF0A84FF)

/** Luchtfoto van PDOK / Beeldmateriaal.nl (CC BY 4.0), gemaakt met tools/fetch_holes.py. */
private class Photo(val image: Bitmap, val northWest: Coordinate, val northEast: Coordinate, val southWest: Coordinate) {
    companion object {
        fun load(assets: AssetManager, name: String): Photo {
            val index = Model.json.decodeFromString<Map<String, List<Double>>>(assets.open("holes/index.json").bufferedReader().use { it.readText() })
            val (south, west, north, east) = index.getValue(name)
            val image = assets.open("holes/$name.webp").use { BitmapFactory.decodeStream(it) }
            return Photo(image, Coordinate(north, west), Coordinate(north, east), Coordinate(south, west))
        }
    }
}

/** De hole van jou tot en met de green, op de luchtfoto. */
@Composable
internal fun HoleMap(model: Model, onClose: () -> Unit) = Box(Modifier.fillMaxSize().background(Forest)) {
    val hole = model.hole ?: return@Box
    val state = model.display()
    val from = state.from ?: return@Box
    val course = model.course
    var camera by remember(hole.number) { mutableStateOf(Camera()) }
    // Ingezoomd blijft de kaart liggen en loop jij over de kaart.
    val held = remember(hole.number, camera.isZoomed) { from }
    val view = remember(from, hole, camera.isZoomed) { HoleView(from, hole, if (camera.isZoomed) held else from) }
    val arcs = remember(view, camera) { view.arcs(camera) }
    val flag = camera.at(view.at(model.phone.flags[hole.number] ?: centroid(hole.green)))
    val player = camera.at(view.player)
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    BackHandler(camera.isZoomed) { camera = Camera() }
    val name = course.photo(hole.number)
    val assets = LocalContext.current.assets
    // Eén foto tegelijk in het geheugen.
    val photo by produceState<Photo?>(null, name) {
        value = null
        value = withContext(Dispatchers.IO) { Photo.load(assets, name) }
    }
    val water = remember(view) { course.hazards.filter { it.kind == HazardKind.WATER }.map { path(view, it.outline) } }
    val bunkers = remember(view) { course.hazards.filter { it.kind == HazardKind.BUNKER }.map { path(view, it.outline) } }
    val green = remember(view) { path(view, hole.green) }
    val width = with(LocalDensity.current) { 100.u.toPx() }
    val fade = if (state.isStale) 0.55f else 1f
    val spoken = "Kaart van hole ${hole.number}, ${state.toGo} meter tot ${if (state.isFlag) "de vlag" else "midden green"}"

    Box(
        Modifier.fillMaxSize()
            .onRotaryScrollEvent {
                // Een klik van de draairing is ongeveer een derde keer groter.
                camera = camera.moved(exp(it.verticalScrollPixels / width))
                true
            }
            .focusRequester(focus).focusable()
            .pointerInput(hole.number) {
                detectTapGestures(onDoubleTap = { camera = if (camera.isZoomed) Camera() else camera.moved(2.5f, it * (100f / size.width)) })
            }
            .pointerInput(hole.number) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var moved = Offset.Zero
                    do {
                        val event = awaitPointerEvent()
                        val pan = event.calculatePan()
                        moved += pan
                        // Niet ingezoomd is slepen met één vinger voor het sluiten van de kaart.
                        val isMoving = event.changes.count { it.pressed } > 1 || camera.isZoomed && moved.getDistance() > viewConfiguration.touchSlop
                        if (isMoving && event.changes.any { it.positionChanged() }) {
                            val unit = 100f / size.width
                            val around = event.calculateCentroid(useCurrent = false)
                            camera = camera.moved(event.calculateZoom(), if (around.isSpecified) around * unit else Camera.MIDDLE, pan * unit)
                            event.changes.forEach { it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .clearAndSetSemantics { contentDescription = spoken }
            // Anders ziet Wear OS schuiven naar rechts als teruggaan.
            .then(if (camera.isZoomed) Modifier.systemGestureExclusion() else Modifier),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            // Alles hieronder in honderdsten van de schermbreedte.
            scale(size.width / 100, Offset.Zero) {
                val corner = camera.at(Offset.Zero)
                withTransform({
                    translate(corner.x, corner.y)
                    scale(camera.zoom, camera.zoom, Offset.Zero)
                }) {
                    photo?.let { draw(it, view) }
                    drawRect(Forest.copy(alpha = 0.14f), size = Size(100f, 100f))
                    // Randen worden niet dikker als je inzoomt.
                    val thin = 1 / camera.zoom
                    // Eerst alle randen, dan alle vullingen: vlakken die elkaar raken worden zo één vlak.
                    water.forEach { line(it, WaterEdge, 1.6f * thin) }
                    water.forEach { drawPath(it, Water) }
                    bunkers.forEach { line(it, Forest, 2.4f * thin) }
                    bunkers.forEach {
                        line(it, Sand, thin)
                        drawPath(it, Sand)
                    }
                    drawPath(green, GreenFill)
                    line(green, Color.White, 0.8f * thin)
                }
                for (arc in arcs) {
                    val path = Path().apply { arc.points.forEachIndexed { index, p -> if (index == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) } }
                    line(path, Forest, 1.9f)
                    line(path, PhotoGold, 0.9f)
                }
                flag(flag)
                drawCircle(Color.White.copy(alpha = fade), 3f, player)
                drawCircle(You.copy(alpha = fade), 2.2f, player)
            }
        }
        for (arc in arcs) arc.label?.let { place ->
            Box(Modifier.at(place).background(Forest, RoundedCornerShape(2.5.u)), Alignment.Center) { Label("${arc.meters}", 6.1, color = PhotoGold, weight = 700) }
        }
        Column(Modifier.at(view.box).background(Forest, RoundedCornerShape(4.u)), Arrangement.Center, Alignment.CenterHorizontally) {
            Label("${state.toGo}", 8.8, Modifier.alpha(fade), weight = 800)
            Label("meter", 4.6, color = PhotoGold)
        }
    }
    if (camera.isZoomed) {
        Tap("Hele hole", Modifier.absoluteOffset(24.u, 83.5.u).size(26.u, 16.5.u), true, RectangleShape, Color.Transparent, { camera = Camera() }) {
            Box(Modifier.absoluteOffset(5.5.u).size(12.5.u).background(PhotoGold, CircleShape), Alignment.Center) {
                Lines(6.5, listOf(0f to .3f, .3f to .3f, .3f to 0f), Forest, 0.14f)
                Lines(6.5, listOf(1f to .3f, .7f to .3f, .7f to 0f), Forest, 0.14f)
                Lines(6.5, listOf(0f to .7f, .3f to .7f, .3f to 1f), Forest, 0.14f)
                Lines(6.5, listOf(1f to .7f, .7f to .7f, .7f to 1f), Forest, 0.14f)
            }
        }
    }
    Tap("Sluit de kaart", Modifier.absoluteOffset((if (camera.isZoomed) 50 else 37).u, 83.5.u).size(26.u, 16.5.u), true, RectangleShape, Color.Transparent, onClose) {
        Box(Modifier.absoluteOffset((if (camera.isZoomed) -5.5 else 0).u).size(12.5.u).background(Forest, CircleShape), Alignment.Center) {
            Lines(5.5, listOf(.1f to .1f, .9f to .9f))
            Lines(5.5, listOf(.9f to .1f, .1f to .9f))
        }
    }
}

@Composable
private fun Modifier.at(place: Rect) = absoluteOffset(place.left.u, place.top.u).size(place.width.u, place.height.u)

private fun path(view: HoleView, ring: List<Coordinate>) = Path().apply {
    ring.map(view::at).forEachIndexed { index, p -> if (index == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }
    close()
}

private fun DrawScope.line(path: Path, color: Color, width: Float) = drawPath(path, color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))

private fun DrawScope.draw(photo: Photo, view: HoleView) = drawIntoCanvas { canvas ->
    val (w, h) = photo.image.width.toFloat() to photo.image.height.toFloat()
    val corners = listOf(photo.northWest, photo.northEast, photo.southWest).map(view::at).flatMap { listOf(it.x, it.y) }.toFloatArray()
    val matrix = Matrix().apply { setPolyToPoly(floatArrayOf(0f, 0f, w, 0f, 0f, h), 0, corners, 0, 3) }
    canvas.nativeCanvas.drawBitmap(photo.image, matrix, Paint(Paint.FILTER_BITMAP_FLAG))
}

private fun DrawScope.flag(foot: Offset) {
    val top = foot - Offset(0f, 8f)
    val cloth = Path().apply {
        moveTo(top.x, top.y)
        lineTo(top.x + 5.5f, top.y + 2f)
        lineTo(top.x, top.y + 4f)
        close()
    }
    drawLine(Forest, foot, top, 1.8f, StrokeCap.Round)
    line(cloth, Forest, 1.2f)
    drawLine(Color.White, foot, top, 0.8f, StrokeCap.Round)
    drawPath(cloth, PhotoGold)
}
