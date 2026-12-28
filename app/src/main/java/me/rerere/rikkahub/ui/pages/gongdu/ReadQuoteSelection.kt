package me.rerere.rikkahub.ui.pages.gongdu

import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setSelection
import androidx.compose.ui.semantics.textSelectionRange
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** Both handles use offsets into the unmodified paragraph, even on a continuation page. */
internal fun moveReadHandle(text: String, range: TextRange, start: Boolean, offset: Int): TextRange {
    var next = offset.coerceIn(0, text.length)
    if (next in 1 until text.length && text[next].isLowSurrogate() && text[next - 1].isHighSurrogate()) {
        next += if (start) -1 else 1
    }
    return when {
        start && next < range.end -> TextRange(next, range.end)
        !start && next > range.start -> TextRange(range.start, next)
        else -> range
    }
}

@Composable
internal fun ReadQuoteSelection(text: String, range: TextRange, onChange: (TextRange) -> Unit) {
    val scroll = rememberScrollState()
    var layout by remember(text) { mutableStateOf<TextLayoutResult?>(null) }
    val current by rememberUpdatedState(range)
    val change by rememberUpdatedState(onChange)
    val accent = MaterialTheme.colorScheme.primary
    val inset = 18.dp
    LaunchedEffect(layout?.size, text) {
        val measured = layout ?: return@LaunchedEffect
        val targetTop = measured.getCursorRect(current.start).top.roundToInt()
        scroll.scrollTo((targetTop - 24).coerceAtLeast(0))
    }
    Box(Modifier.fillMaxWidth().heightIn(max = 220.dp)
        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
        .pointerInput(text) {
            awaitEachGesture {
                val down = awaitFirstDown(pass = PointerEventPass.Initial)
                val measured = layout ?: return@awaitEachGesture
                val origin = Offset(inset.toPx(), inset.toPx() - scroll.value)
                val first = measured.getCursorRect(current.start)
                val last = measured.getCursorRect(current.end)
                val a = first.topCenter - Offset(0f, 7.dp.toPx())
                val b = last.bottomCenter + Offset(0f, 7.dp.toPx())
                val da = (down.position - origin - a).getDistance()
                val db = (down.position - origin - b).getDistance()
                if (minOf(da, db) > 30.dp.toPx()) return@awaitEachGesture
                down.consume()
                val start = da <= db
                val grip = down.position - origin - (if (start) first else last).center
                val initialScroll = scroll.value
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val pointer = event.changes.firstOrNull { it.id == down.id } ?: break
                    pointer.consume()
                    if (!pointer.pressed) break
                    val y = pointer.position.y
                    val edge = 12.dp.toPx()
                    if (y < edge) scroll.dispatchRawDelta((y - edge).coerceAtLeast(-edge))
                    else if (y > size.height - edge) scroll.dispatchRawDelta((y - size.height + edge).coerceAtMost(edge))
                    val pos = pointer.position - origin - grip + Offset(0f, (scroll.value - initialScroll).toFloat())
                    change(moveReadHandle(text, current, start, measured.getOffsetForPosition(pos)))
                }
            }
        }.verticalScroll(scroll).padding(inset)) {
        Text(text, style = MaterialTheme.typography.bodyLarge, onTextLayout = { layout = it },
            modifier = Modifier.fillMaxWidth().testTag("read-quote-selection")
                .semantics {
                    textSelectionRange = range
                    setSelection { from, to, _ ->
                        if (from < 0 || to > text.length || from >= to) false else {
                            val left = moveReadHandle(text, TextRange(0, text.length), true, from)
                            change(moveReadHandle(text, left, false, to))
                            true
                        }
                    }
                }.drawWithContent {
                    val measured = layout ?: return@drawWithContent drawContent()
                    drawPath(measured.getPathForRange(range.start, range.end), accent.copy(alpha = .22f))
                    drawContent()
                    val first = measured.getCursorRect(range.start)
                    val last = measured.getCursorRect(range.end)
                    for (rect in listOf(first, last)) drawLine(accent, rect.topCenter, rect.bottomCenter, 2.dp.toPx())
                    val topHandle = first.topCenter - Offset(0f, 7.dp.toPx())
                    val bottomHandle = last.bottomCenter + Offset(0f, 7.dp.toPx())
                    drawCircle(accent, 7.5.dp.toPx(), topHandle)
                    drawCircle(Color.White.copy(alpha = .75f), 2.5.dp.toPx(), topHandle)
                    drawCircle(accent, 7.5.dp.toPx(), bottomHandle)
                    drawCircle(Color.White.copy(alpha = .75f), 2.5.dp.toPx(), bottomHandle)
                })
    }
}
