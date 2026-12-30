package nl.golfgps.phone

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
import android.util.LruCache
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import nl.golfgps.core.Club
import nl.golfgps.core.Coordinate
import nl.golfgps.core.Course
import nl.golfgps.core.Fix
import nl.golfgps.core.Hazard
import nl.golfgps.core.HazardKind
import nl.golfgps.core.Hole
import nl.golfgps.core.centroid
import nl.golfgps.core.contains
import nl.golfgps.core.distance
import nl.golfgps.core.distanceMark
import nl.golfgps.core.distanceMarks
import nl.golfgps.core.playDirection
import java.io.IOException
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Hoogte van de balk die boven over de kaart ligt, onder de statusbalk. */
val mapHeader = 72.dp
/** Zo ver ligt het paneel onderin over de kaart heen. */
val panelOverlap = 28.dp

/** Alles wat de kaart laat zien. */
class MapContent(
    val course: Course,
    val hole: Hole,
    val tee: Coordinate,
    val hazards: List<Hazard>,
    /** De bogen om de 50 meter. */
    val showsLines: Boolean,
    /** Beginpunt van het beeld en van de meetlijn. Verouderd: wel voor het beeld, niet om te meten. */
    val position: Coordinate?,
    val isStale: Boolean,
    val target: Coordinate?,
    val club: Club?,
    val closeUp: Boolean,
    /** Helling van de green, met de vlag op een stok. */
    val showsSlope: Boolean,
    /** `null` is het midden van de green. */
    val flag: Coordinate?,
    /** Plek volgens de gps. */
    val gps: Fix?,
    /** De speler heeft zijn plek zelf aangewezen: verberg de gps-stip. */
    val isLocked: Boolean,
    val following: Boolean,
    /** Houdt onderin plek voor de balk van slagen meten, ook als die er nog niet staat. Anders verspringt de kaart bij elke plus. */
    val leavesRoomForShots: Boolean,
) {
    val green = centroid(hole.green)
}

class MapActions(
    val onMove: () -> Unit, val onTap: (Coordinate?) -> Unit, val onDoubleTap: (Coordinate) -> Unit, val onFlag: (Coordinate?) -> Unit,
)

fun slopeFile(course: Course, hole: Hole) = "slopes/${course.id}-${hole.number}.webp"

/** Wat er tussen twee beelden onthouden wordt. */
private class MapMemory {
    class Framed(val hole: Int, val closeUp: Boolean, val start: Coordinate, val size: IntSize, val bottom: Dp)

    var camera by mutableStateOf<MapCamera?>(null)
    /** De vlag tijdens het slepen. */
    var dragged by mutableStateOf<Coordinate?>(null)
    var framed: Framed? = null
    /** Vanaf hier zijn de afstandslijnen getekend. */
    var origin: Coordinate? = null
    var originHole = 0
}

@Composable
fun HoleMap(content: MapContent, actions: MapActions, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val assets = LocalContext.current.assets
    val tiles = remember { Tiles(assets) }
    DisposableEffect(tiles) { onDispose { tiles.close() } }
    val painter = remember(density.density) { MapPainter(density.density, tiles) }
    val memory = remember { MapMemory() }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val statusBar = WindowInsets.statusBars.getTop(density)
    val slope = remember(content.showsSlope, content.course.id, content.hole.number) {
        if (content.showsSlope) loadBitmap(assets, slopeFile(content.course, content.hole)) else null
    }

    // Voor het tekenen, anders staat de nieuwe hole een beeld lang in het oude kader.
    if (!content.following) {
        memory.framed = null
    } else if (size != IntSize.Zero) {
        val start = frameStart(content.hole, content.tee, content.position)
        val old = memory.framed
        val bottom = panelOverlap + if (content.leavesRoomForShots) 128.dp else 64.dp
        // Pas na 15 m lopen opnieuw inzoomen, anders beweegt de kaart bij elke gps-meting.
        if (old == null || old.hole != content.hole.number || old.closeUp != content.closeUp || old.size != size || old.bottom != bottom || distance(old.start, start) >= 15) {
            memory.framed = MapMemory.Framed(content.hole.number, content.closeUp, start, size, bottom)
            val insets = with(density) {
                MapInsets(statusBar + mapHeader.toPx().toDouble(), bottom.toPx().toDouble(), if (content.closeUp) 0.0 else 76.dp.toPx().toDouble())
            }
            memory.camera = frame(content.hole, start, content.closeUp, size.width.toDouble(), size.height.toDouble(), insets)
        }
    }
    val origin = if (content.isStale) null else content.position
    // Pas na 3 m opnieuw tekenen, anders trillen de lijnen bij elke gps-meting. Zonder actuele plek blijven ze staan, net als de afstanden.
    val old = memory.origin
    if (memory.originHole != content.hole.number || old == null || (origin != null && distance(old, origin) >= 3)) {
        memory.origin = origin
        memory.originHole = content.hole.number
    }

    val shown by rememberUpdatedState(content)
    val act by rememberUpdatedState(actions)
    Box(
        modifier
            .clipToBounds()
            .onSizeChanged { size = it }
            .semantics {
                contentDescription = "Kaart van hole ${content.hole.number}"
                stateDescription = if (content.isLocked) "Vastgezette plek" else if (content.closeUp) "Green" else "Hele hole"
            }
            .pointerInput(Unit) { mapGestures(memory, { shown }, { act }) }
            .drawBehind {
                val camera = memory.camera ?: return@drawBehind
                drawIntoCanvas { painter.draw(it.nativeCanvas, camera, content, memory.origin, memory.dragged, slope) }
            },
    )
}

private suspend fun PointerInputScope.mapGestures(memory: MapMemory, shown: () -> MapContent, act: () -> MapActions) {
    var lastTap = 0L
    var before: Coordinate? = null
    fun MapCamera.place(at: Offset) = toMap(MapPoint(at.x.toDouble(), at.y.toDouble())).toCoordinate()

    awaitEachGesture {
        val down = awaitFirstDown()
        val first = memory.camera ?: return@awaitEachGesture

        // Slepen kan alleen met de green groot in beeld, en alleen vanaf de vlag. De voet van de vlag is linksonder.
        val foot = first.toScreen((shown().flag ?: shown().green).toMap())
        val isOnFlag = shown().closeUp &&
            hypot(foot.x + 13.dp.toPx() - down.position.x, foot.y - 20.dp.toPx() - down.position.y) < 36.dp.toPx()
        var end = down
        if (isOnFlag) {
            var place: Coordinate? = null
            while (true) {
                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                if (change == null || change.isConsumed) {
                    // Afgebroken, bijvoorbeeld door een oproep: dan blijft hij waar hij stond.
                    memory.dragged = null
                    return@awaitEachGesture
                }
                end = change
                val moved = change.position - down.position
                if (place != null || moved.getDistance() > viewConfiguration.touchSlop) {
                    place = first.toMap(MapPoint(foot.x + moved.x, foot.y + moved.y)).toCoordinate()
                    memory.dragged = place
                    change.consume()
                }
                if (!change.pressed) {
                    // Buiten de green zet de vlag terug in het midden.
                    place?.let { new -> act().onFlag(new.takeIf { contains(shown().hole.green, it) }) }
                    break
                }
            }
            memory.dragged = null
            if (place != null) return@awaitEachGesture
        }

        val course = shown().course.holes.flatMap { it.line }.map { it.toMap() }
        val meter = pointsPerMeter(shown().tee.lat)
        val area = MapArea.of(course).grown(50 * meter)
        val screen = min(size.width, size.height)
        // Dichterbij dan dit is de foto (25 cm per punt) alleen nog wazig, verder weg dan de hele baan valt er niets te zien.
        val farthest = screen / (1.5 * max(area.right - area.left, area.bottom - area.top))
        val scales = min(farthest, first.scale)..max(screen / (20 * meter), first.scale)

        var isMoving = false
        var zoom = 1f
        var pan = Offset.Zero
        var turn = 0f
        while (!isOnFlag) {
            val event = awaitPointerEvent()
            if (event.changes.any { it.isConsumed }) return@awaitEachGesture
            event.changes.firstOrNull { it.id == down.id }?.let { end = it }
            if (!isMoving) {
                zoom *= event.calculateZoom()
                turn += event.calculateRotation()
                pan += event.calculatePan()
                val span = event.calculateCentroidSize(useCurrent = false)
                isMoving = max(max(abs(1 - zoom) * span, abs(turn * PI.toFloat() * span / 180)), pan.getDistance()) > viewConfiguration.touchSlop
                if (isMoving) act().onMove()
            } else {
                val to = event.calculateCentroid(useCurrent = true)
                val from = event.calculateCentroid(useCurrent = false)
                if (to != Offset.Unspecified && from != Offset.Unspecified) {
                    memory.camera = memory.camera?.moved(
                        MapPoint(from.x.toDouble(), from.y.toDouble()), MapPoint(to.x.toDouble(), to.y.toDouble()),
                        event.calculateZoom().toDouble(), event.calculateRotation().toDouble(), scales, area,
                    )
                }
                event.changes.forEach { if (it.positionChanged()) it.consume() }
            }
            if (event.changes.none { it.pressed }) break
        }
        if (isMoving) return@awaitEachGesture

        val camera = memory.camera ?: return@awaitEachGesture
        val now = SystemClock.uptimeMillis()
        if (now - lastTap < 400) {
            // De eerste tik heeft al een punt gemeten: zet dat terug.
            lastTap = 0
            memory.framed = null
            act().onTap(before)
            act().onDoubleTap(camera.place(end.position))
            return@awaitEachGesture
        }
        lastTap = now
        val target = shown().target
        before = target
        // Een tik op het richtpunt zelf haalt de meting weg.
        val isOnTarget = target != null &&
            camera.toScreen(target.toMap()).let { hypot(it.x - end.position.x, it.y - end.position.y) } <= 24.dp.toPx()
        act().onTap(if (isOnTarget) null else camera.place(end.position))
    }
}

private fun loadBitmap(assets: AssetManager, path: String): Bitmap? =
    try { assets.open(path).use { BitmapFactory.decodeStream(it) } } catch (_: IOException) { null }

/** De luchtfoto's uit de app zelf. Leest ze buiten de hoofdthread en laat de kaart daarna opnieuw tekenen. */
private class Tiles(private val assets: AssetManager) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val reader = Dispatchers.IO.limitedParallelism(4)
    private val known = LruCache<String, Bitmap>(200) // ongeveer 50 MB
    /** Wordt gelezen, of bestaat niet. */
    private val asked = mutableSetOf<String>()
    private val missing = mutableSetOf<String>()
    private var loaded by mutableIntStateOf(0)

    fun close() = scope.cancel()

    /** Laat de kaart meekijken: verandert dit, dan tekent hij opnieuw. */
    fun watch() = loaded

    fun get(z: Int, x: Int, y: Int, load: Boolean): Bitmap? {
        val path = "tiles/$z/$x/$y.jpg"
        known.get(path)?.let { return it }
        if (load && path !in missing && asked.add(path)) scope.launch {
            val tile = withContext(reader) { loadBitmap(assets, path) }
            asked -= path
            if (tile == null) missing += path else known.put(path, tile)
            loaded++
        }
        return null
    }
}

private class MapPainter(private val dp: Float, private val tiles: Tiles) {
    private val photo = Paint(Paint.FILTER_BITMAP_FLAG)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val letters = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.CENTER
    }

    private fun fill(color: Color) = fill.apply { this.color = color.toArgb() }
    private fun stroke(color: Color, width: Float) = stroke.apply {
        this.color = color.toArgb()
        strokeWidth = width * dp
    }

    private fun MapCamera.at(p: Coordinate) = toScreen(p.toMap()).let { Offset(it.x.toFloat(), it.y.toFloat()) }

    private fun MapCamera.path(points: List<Coordinate>, close: Boolean) = Path().apply {
        points.forEachIndexed { index, point ->
            val p = at(point)
            if (index == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
        }
        if (close) close()
    }

    fun draw(canvas: Canvas, camera: MapCamera, content: MapContent, origin: Coordinate?, dragged: Coordinate?, slope: Bitmap?) {
        canvas.drawColor(Forest.toArgb())
        canvas.save()
        canvas.translate((camera.width / 2).toFloat(), (camera.height / 2).toFloat())
        canvas.rotate(-camera.heading.toFloat())
        drawPhoto(canvas, camera)
        // Passend op de rechthoek om de green plus 12 meter, zie tools/fetch_slopes.py.
        if (slope != null) {
            val area = MapArea.of(content.hole.green.map { it.toMap() }).grown(12 * pointsPerMeter(content.hole.green[0].lat))
            canvas.drawBitmap(slope, null, camera.around(area), photo)
        }
        canvas.restore()

        // Bij de helling blijven alleen de randen over: goud betekent daar steil.
        val isSloped = slope != null
        fun shape(ring: List<Coordinate>, color: Color, width: Float) {
            val path = camera.path(ring, close = true)
            if (!isSloped) canvas.drawPath(path, fill(color.copy(alpha = 0.25f)))
            canvas.drawPath(path, stroke(color, width))
        }
        for (hazard in content.hazards) shape(hazard.outline, if (hazard.kind == HazardKind.WATER) Water else PhotoGold, 2.5f)
        shape(content.hole.green, Color.White, if (isSloped) 2.5f else 4f)

        val marks = if (content.showsLines && origin != null) distanceMarks(origin, content.hole) else emptyList()
        for (mark in marks) canvas.drawPath(camera.path(mark.arc, close = false), stroke(PhotoGold, 2f))
        val reach = if (origin != null && content.club != null) distanceMark(content.club.meters, origin, content.hole) else null
        if (reach != null) canvas.drawPath(camera.path(reach.arc, close = false), stroke(Cream, 4f))
        val position = if (content.isStale) null else content.position
        if (content.target != null && position != null) {
            canvas.drawPath(camera.path(listOf(position, content.target), close = false), stroke(Color.White, 2f))
        }

        drawSigns(canvas, camera, content)
        for (mark in marks) label(canvas, camera.at(mark.arc.first()), "${mark.meters} m", PhotoGold, isLeft = true)
        if (reach != null) label(canvas, camera.at(reach.arc.last()), "${content.club!!.name} ${reach.meters} m", Cream, isLeft = false)
        if (content.isLocked && content.position != null) dot(canvas, camera.at(content.position))
        if (!content.isLocked && content.gps != null && content.gps.accuracy >= 0) {
            val place = camera.at(content.gps.position)
            val halo = content.gps.accuracy * pointsPerMeter(content.gps.position.lat) * camera.scale
            canvas.drawCircle(place.x, place.y, halo.toFloat(), fill(Blue.copy(alpha = 0.15f)))
            dot(canvas, place)
        }
        content.target?.let { target(canvas, camera.at(it)) }
        aim(canvas, camera, content)
        val foot = camera.at(dragged ?: content.flag ?: content.green)
        if (isSloped) pole(canvas, foot) else flag(canvas, foot)
    }

    /** Rechthoek op de kaart, ten opzichte van het midden van het beeld. */
    private fun MapCamera.around(area: MapArea) = RectF(
        ((area.left - center.x) * scale).toFloat(), ((area.top - center.y) * scale).toFloat(),
        ((area.right - center.x) * scale).toFloat(), ((area.bottom - center.y) * scale).toFloat(),
    )

    private fun drawPhoto(canvas: Canvas, camera: MapCamera) {
        tiles.watch()
        val z = (20 + log2(camera.scale)).roundToInt().coerceIn(14, 19)
        val side = WORLD / (1 shl z)
        val view = MapArea.of(
            listOf(0.0 to 0.0, camera.width to 0.0, 0.0 to camera.height, camera.width to camera.height)
                .map { (x, y) -> camera.toMap(MapPoint(x, y)) },
        )
        val reach = side * camera.scale * 0.71 // van het midden van een tegel tot de hoek
        for (x in floor(view.left / side).toInt()..floor(view.right / side).toInt()) {
            for (y in floor(view.top / side).toInt()..floor(view.bottom / side).toInt()) {
                val middle = camera.toScreen(MapPoint((x + 0.5) * side, (y + 0.5) * side))
                if (middle.x < -reach || middle.x > camera.width + reach || middle.y < -reach || middle.y > camera.height + reach) continue
                val place = camera.around(MapArea(x * side, y * side, (x + 1) * side, (y + 1) * side))
                // Een halve punt groter, anders blijven er dunne naden tussen de tegels.
                place.inset(-0.5f, -0.5f)
                val tile = tiles.get(z, x, y, load = true)
                if (tile != null) canvas.drawBitmap(tile, null, place, photo) else drawCoarse(canvas, z, x, y, place)
            }
        }
    }

    /** Zolang de scherpe foto er nog niet is: het stuk van een grovere foto die er al wel is. */
    private fun drawCoarse(canvas: Canvas, z: Int, x: Int, y: Int, place: RectF) {
        for (up in 1..min(3, z - 14)) {
            val tile = tiles.get(z - up, x shr up, y shr up, load = false) ?: continue
            val part = tile.width shr up
            val left = (x and ((1 shl up) - 1)) * part
            val top = (y and ((1 shl up) - 1)) * part
            return canvas.drawBitmap(tile, Rect(left, top, left + part, top + part), place, photo)
        }
    }

    /** B voor bunker, druppel voor water. Liggen er veel bij elkaar, dan valt er een weg. De rand blijft altijd staan. */
    private fun drawSigns(canvas: Canvas, camera: MapCamera, content: MapContent) {
        val drawn = mutableListOf<Offset>()
        for (hazard in content.hazards) {
            val middle = centroid(hazard.outline)
            // Bij een kromme sloot ligt het midden op het land: neem dan de oever het dichtst bij de green.
            val place = camera.at(if (contains(hazard.outline, middle)) middle else hazard.outline.minBy { distance(it, content.green) })
            if (drawn.any { (it - place).getDistance() < 21 * dp }) continue
            drawn += place
            if (hazard.kind == HazardKind.WATER) {
                canvas.drawCircle(place.x, place.y, 10 * dp, fill(Blue))
                val drop = Path().apply {
                    moveTo(place.x, place.y - 6 * dp)
                    cubicTo(place.x + 2 * dp, place.y - 3 * dp, place.x + 4 * dp, place.y - dp, place.x + 4 * dp, place.y + 1.5f * dp)
                    arcTo(RectF(place.x - 4 * dp, place.y - 2.5f * dp, place.x + 4 * dp, place.y + 5.5f * dp), 0f, 180f)
                    cubicTo(place.x - 4 * dp, place.y - dp, place.x - 2 * dp, place.y - 3 * dp, place.x, place.y - 6 * dp)
                }
                canvas.drawPath(drop, fill(Color.White))
            } else {
                canvas.drawCircle(place.x, place.y, 10 * dp, fill(PhotoGold))
                text(canvas, "B", place.x, place.y, 13f, Forest)
            }
        }
    }

    private fun text(canvas: Canvas, text: String, x: Float, y: Float, size: Float, color: Color) {
        letters.textSize = size * dp
        letters.color = color.toArgb()
        canvas.drawText(text, x, y - (letters.ascent() + letters.descent()) / 2, letters)
    }

    /** Naast de lijn, zodat het getal niet over de fairway valt. De club rechts, de meters links. */
    private fun label(canvas: Canvas, at: Offset, text: String, color: Color, isLeft: Boolean) {
        letters.textSize = 15 * dp
        val width = letters.measureText(text) + 10 * dp
        val left = if (isLeft) at.x - width else at.x
        canvas.drawRoundRect(left, at.y - 11 * dp, left + width, at.y + 11 * dp, 6 * dp, 6 * dp, fill(OverPhoto))
        text(canvas, text, left + width / 2, at.y, 15f, color)
    }

    private fun dot(canvas: Canvas, at: Offset) {
        canvas.drawCircle(at.x, at.y, 11 * dp, fill(Color.White))
        canvas.drawCircle(at.x, at.y, 8 * dp, fill(Blue))
    }

    private fun target(canvas: Canvas, at: Offset) {
        for ((color, extra) in listOf(Forest to 2.5f, Color.White to 0f)) {
            val paint = stroke(color, 3f + extra)
            canvas.drawCircle(at.x, at.y, 10 * dp, paint)
            for ((dx, dy) in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) {
                canvas.drawLine(at.x + dx * 6 * dp, at.y + dy * 6 * dp, at.x + dx * 14 * dp, at.y + dy * 14 * dp, paint)
            }
        }
    }

    /** Vast pijltje net voor de tee, in de speelrichting van de hole. */
    private fun aim(canvas: Canvas, camera: MapCamera, content: MapContent) {
        val tee = camera.at(content.tee)
        val arrow = Path().apply {
            fillType = Path.FillType.EVEN_ODD
            // Eerst de buitenrand, dan het gat.
            for (corners in listOf(
                listOf(0f to 0f, 5.77f to 15f, 0f to 11.54f, -5.77f to 15f), listOf(0f to 3.55f, 3.25f to 12f, 0f to 10.06f, -3.25f to 12f),
            )) {
                corners.forEachIndexed { index, (x, y) -> if (index == 0) moveTo(x * dp, (y - 30) * dp) else lineTo(x * dp, (y - 30) * dp) }
                close()
            }
        }
        canvas.save()
        canvas.translate(tee.x, tee.y)
        canvas.rotate((playDirection(content.tee, content.hole) - camera.heading).toFloat())
        // Een dun donker randje eromheen, voor op droog gras.
        canvas.drawPath(arrow, stroke(Forest, 2f))
        canvas.drawPath(arrow, fill(PhotoGold))
        canvas.restore()
    }

    private fun flag(canvas: Canvas, foot: Offset) = flag(canvas, foot, height = 28f, width = 20f, PhotoGold)

    /** Wit en op een hogere stok: het goud valt weg op de kleuren van de helling. De voet staat op de plek zelf. */
    private fun pole(canvas: Canvas, foot: Offset) {
        flag(canvas, foot, height = 43f, width = 26f, Cream)
        canvas.drawCircle(foot.x, foot.y, 3.7f * dp, fill(Forest))
        canvas.drawCircle(foot.x, foot.y, 2.5f * dp, fill(Cream))
    }

    private fun flag(canvas: Canvas, foot: Offset, height: Float, width: Float, color: Color) {
        val top = foot.y - height * dp
        val cloth = Path().apply {
            moveTo(foot.x, top)
            lineTo(foot.x + width * dp, top + width * 0.35f * dp)
            lineTo(foot.x, top + width * 0.73f * dp)
            close()
        }
        // Eerst alles donker en dikker, dat wordt het randje.
        for ((shade, extra) in listOf(Forest to 2.5f, color to 0f)) {
            canvas.drawLine(foot.x, foot.y, foot.x, top, stroke(shade, 2.5f + extra))
            canvas.drawPath(cloth, stroke(shade, 0.5f + extra))
            canvas.drawPath(cloth, fill(shade))
        }
    }
}
