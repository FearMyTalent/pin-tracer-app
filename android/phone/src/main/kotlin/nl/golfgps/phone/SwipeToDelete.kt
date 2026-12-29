package nl.golfgps.phone

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Naar links vegen toont de knop Verwijder. Pas een tik daarop verwijdert. */
@Composable
fun SwipeToDelete(onDelete: () -> Unit, content: @Composable () -> Unit) {
    val scope = rememberCoroutineScope()
    val shift = remember { Animatable(0f) }
    val open = with(LocalDensity.current) { -112.dp.toPx() }
    Box(Modifier.semantics { customActions = listOf(CustomAccessibilityAction("Verwijder") { onDelete(); true }) }) {
        if (shift.value < 0f) Box(Modifier.matchParentSize().padding(bottom = 6.dp), Alignment.CenterEnd) {
            FlatButton(
                { scope.launch { shift.snapTo(0f) }; onDelete() }, Modifier.width(106.dp).fillMaxHeight(),
                color = Color(0.75f, 0.15f, 0.12f), content = Color.White, shape = RoundedCornerShape(24.dp),
            ) { Text("Verwijder", style = Type.headline) }
        }
        Box(
            Modifier.offset { IntOffset(shift.value.roundToInt(), 0) }.draggable(
                rememberDraggableState { scope.launch { shift.snapTo((shift.value + it).coerceIn(open * 1.2f, 0f)) } }, Orientation.Horizontal,
                onDragStopped = { velocity -> shift.animateTo(if (shift.value + velocity * 0.1f < open / 2) open else 0f) },
            ),
        ) { content() }
    }
}
