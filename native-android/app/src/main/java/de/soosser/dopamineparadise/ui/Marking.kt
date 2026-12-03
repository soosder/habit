package de.soosser.dopamineparadise.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object MarkingMode {
    var enabled by mutableStateOf(false)
    var selected by mutableStateOf<String?>(null)
    val devBounds = mutableMapOf<Any, Rect>()
}

private class MarkBounds {
    var rect: Rect? = null
}

fun Modifier.markable(id: String): Modifier {
    val element = MarkingElement(id)
    return this
        .then(element)
        .onGloballyPositioned { element.bounds.rect = it.boundsInRoot() }
}

private class MarkingElement(private val id: String) : ModifierNodeElement<MarkingNode>() {
    val bounds = MarkBounds()

    override fun create() = MarkingNode(id, bounds)
    override fun update(node: MarkingNode) {
        node.id = id
        node.bounds = bounds
    }

    override fun equals(other: Any?): Boolean = other === this
    override fun hashCode(): Int = System.identityHashCode(this)
}

private class MarkingNode(var id: String, var bounds: MarkBounds) : Modifier.Node(), PointerInputModifierNode, DrawModifierNode {
    private var downSeen = false
    private var downOverDev = false

    private fun isOverDevButton(pointerEvent: PointerEvent): Boolean {
        val rb = bounds.rect ?: return false
        if (MarkingMode.devBounds.isEmpty()) return false
        return pointerEvent.changes.any { change ->
            val rootPos = rb.topLeft + change.position
            MarkingMode.devBounds.values.any { it.contains(rootPos) }
        }
    }

    override fun onPointerEvent(pointerEvent: PointerEvent, pass: PointerEventPass, bounds: IntSize) {
        if (!MarkingMode.enabled || pass != PointerEventPass.Initial) return
        pointerEvent.changes.forEach { it.consume() }
        when (pointerEvent.type) {
            PointerEventType.Press -> {
                downSeen = true
                downOverDev = isOverDevButton(pointerEvent)
            }
            PointerEventType.Release -> {
                if (downSeen && !downOverDev) MarkingMode.selected = id
                downSeen = false
                downOverDev = false
            }
            PointerEventType.Enter -> {
                downSeen = false
                downOverDev = false
            }
        }
    }

    override fun onCancelPointerInput() {}

    override fun ContentDrawScope.draw() {
        drawContent()
        if (MarkingMode.enabled && MarkingMode.selected == id) {
            drawRoundRect(
                color = Color(0xFFFFD166),
                topLeft = Offset.Zero,
                size = size,
                cornerRadius = CornerRadius(10.dp.toPx()),
                style = Stroke(width = 3.dp.toPx())
            )
        }
    }
}

@Composable
private fun MarkingDevButton(label: String, active: Boolean = false, onClick: () -> Unit) {
    val boundsKey = remember { Any() }
    DisposableEffect(boundsKey) {
        onDispose { MarkingMode.devBounds.remove(boundsKey) }
    }
    Box(
        modifier = Modifier
            .size(44.dp)
            .onGloballyPositioned { MarkingMode.devBounds[boundsKey] = it.boundsInRoot() }
            .clip(CircleShape)
            .background(if (active) Color(0xFFFFD166) else Color(0xFF0B1020).copy(alpha = 0.88f))
            .border(1.dp, Color.White.copy(alpha = 0.3f), CircleShape)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var released = false
                    while (!released) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            released = true
                            val p = change.position
                            if (p.x >= 0f && p.x <= size.width && p.y >= 0f && p.y <= size.height) onClick()
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (active) Color(0xFF0B1020) else Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.Black
        )
    }
}

@Composable
fun MarkingControls() {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (MarkingMode.enabled) {
            MarkingDevButton("Kopie") {
                MarkingMode.selected?.let {
                    clipboard.setText(AnnotatedString(it))
                    Toast.makeText(context, "Markierung kopiert", Toast.LENGTH_SHORT).show()
                }
            }
        }
        MarkingDevButton(
            label = "Mark",
            active = MarkingMode.enabled
        ) {
            MarkingMode.enabled = !MarkingMode.enabled
            if (!MarkingMode.enabled) MarkingMode.selected = null
        }
    }
}
