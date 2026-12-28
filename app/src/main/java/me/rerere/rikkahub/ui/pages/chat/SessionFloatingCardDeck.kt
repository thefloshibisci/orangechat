package me.rerere.rikkahub.ui.pages.chat

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.launch
import me.rerere.rikkahub.data.listen.ListenRepository
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.reading.ReadRepository
import me.rerere.rikkahub.ui.pages.gongdu.ListenMiniBar
import me.rerere.rikkahub.ui.pages.gongdu.ReadMiniBar
import me.rerere.rikkahub.ui.pages.gongdu.SessionCapsuleHeight
import me.rerere.rikkahub.ui.pages.gongdu.SessionCapsuleShape
import me.rerere.rikkahub.ui.pages.voice.ChatCallOverlay
import me.rerere.rikkahub.ui.pages.voice.rememberChatCallOverlayTarget
import org.koin.compose.koinInject
import kotlin.math.abs
import kotlin.math.roundToInt

internal enum class FloatingCardKind {
    CALL,
    LISTEN,
    READ,
}

internal data class FloatingDeckState(val order: List<FloatingCardKind> = emptyList()) {
    fun reconcile(activeSet: Set<FloatingCardKind>): FloatingDeckState =
        copy(order = reconcileFloatingDeckOrder(order, activeSet))

    fun cycleForward(): FloatingDeckState = copy(order = cycleDeckForward(order))
    fun cycleBackward(): FloatingDeckState = copy(order = cycleDeckBackward(order))
}

/** Removes stale cards, then puts each newly active card at the top while retaining live order. */
internal fun reconcileFloatingDeckOrder(
    currentOrder: List<FloatingCardKind>,
    activeSet: Set<FloatingCardKind>,
): List<FloatingCardKind> {
    val retained = currentOrder.filter { it in activeSet }.distinct()
    return activeSet.asSequence()
        .filter { it !in retained }
        .sortedBy { it.ordinal }
        .fold(retained) { order, card -> listOf(card) + order }
}

internal fun cycleDeckForward(order: List<FloatingCardKind>): List<FloatingCardKind> =
    if (order.size < 2) order else order.drop(1) + order.first()

internal fun cycleDeckBackward(order: List<FloatingCardKind>): List<FloatingCardKind> =
    if (order.size < 2) order else listOf(order.last()) + order.dropLast(1)

internal data class SessionDeckSnapshot(
    val activeCount: Int,
    val hasAnyActive: Boolean,
    val showReading: Boolean,
    val showListening: Boolean,
)

internal fun sessionDeckHeightDp(activeCount: Int) = when (activeCount.coerceIn(0, 3)) {
    0 -> 0.dp
    1 -> 48.dp + 12.dp
    2 -> 55.dp + 12.dp
    else -> 61.dp + 12.dp
}

@Composable
internal fun SessionFloatingCardDeck(
    conversation: Conversation,
    glass: HazeState?,
    backdropColor: Color,
    onOpenListenRoom: () -> Unit,
    onOpenReadBook: (String) -> Unit,
    onDeckHeightChanged: (Int) -> Unit = {},
    onActiveFlagsChanged: (hasAny: Boolean, hasReading: Boolean, hasListening: Boolean) -> Unit = { _, _, _ -> },
) {
    val conversationId = conversation.id.toString()
    val callTarget = rememberChatCallOverlayTarget(conversation)
    val listening: ListenRepository = koinInject()
    val listenState by listening.state.collectAsStateWithLifecycle()
    val reading: ReadRepository = koinInject()
    val readSession by reading.session.collectAsStateWithLifecycle()
    val readBook by reading.currentBook.collectAsStateWithLifecycle()

    val assistantId = conversation.assistantId.toString()
    val hasCall = callTarget.targetId != null
    val hasListen = (listenState.conversationId == conversationId ||
        (assistantId.isNotBlank() && listenState.ownerAssistantId == assistantId)) &&
        listenState.current != null &&
        (listenState.playing || listenState.loading || listenState.dismissedMiniBarItemId != listenState.current?.id)
    val hasRead = readSession.conversationId == conversationId &&
        readBook?.id == readSession.bookId
    val activeSet = remember(hasCall, hasListen, hasRead) {
        buildSet {
            if (hasCall) add(FloatingCardKind.CALL)
            if (hasListen) add(FloatingCardKind.LISTEN)
            if (hasRead) add(FloatingCardKind.READ)
        }
    }
    var orderedActive by remember { mutableStateOf(reconcileFloatingDeckOrder(emptyList(), activeSet)) }
    LaunchedEffect(activeSet) {
        orderedActive = reconcileFloatingDeckOrder(orderedActive, activeSet)
    }

    val snapshot = SessionDeckSnapshot(
        activeCount = activeSet.size,
        hasAnyActive = activeSet.isNotEmpty(),
        showReading = FloatingCardKind.READ in activeSet,
        showListening = FloatingCardKind.LISTEN in activeSet,
    )
    val density = LocalDensity.current
    val targetHeight = sessionDeckHeightDp(snapshot.activeCount)
    val animatedHeight by animateDpAsState(targetHeight, animationSpec = tween(260), label = "session-deck-height")
    SideEffect {
        onDeckHeightChanged(with(density) { targetHeight.toPx().roundToInt() })
        onActiveFlagsChanged(snapshot.hasAnyActive, snapshot.showReading, snapshot.showListening)
    }

    val scope = rememberCoroutineScope()
    val dragOffset = remember { Animatable(0f) }
    var isAnimating by remember { mutableStateOf(false) }
    val commitDistancePx = with(density) { 14.dp.toPx() }
    val flingVelocityPx = with(density) { 340.dp.toPx() }

    fun runCycle(direction: Int) {
        if (direction == 0 || orderedActive.size < 2 || isAnimating) return
        scope.launch {
            isAnimating = true
            val signedDistance = direction * with(density) { 26.dp.toPx() }
            dragOffset.animateTo(
                signedDistance,
                tween(125, easing = androidx.compose.animation.core.FastOutSlowInEasing),
            )
            orderedActive = if (direction > 0) cycleDeckForward(orderedActive) else cycleDeckBackward(orderedActive)
            // Keep the handoff compact so the new front card settles right beneath the top bar.
            dragOffset.snapTo(direction * with(density) { 9.dp.toPx() })
            dragOffset.animateTo(
                0f,
                spring(dampingRatio = 0.74f, stiffness = Spring.StiffnessMedium),
            )
            isAnimating = false
        }
    }

    val depth1OffsetPx = with(density) { 7.dp.toPx() }
    val depth2OffsetPx = with(density) { 13.dp.toPx() }
    val maxDragPx = with(density) { 36.dp.toPx() }

    Box(
        contentAlignment = Alignment.TopCenter,
        modifier = Modifier
            .fillMaxWidth()
            .height(animatedHeight)
            .padding(
                horizontal = 24.dp,
                vertical = if (snapshot.hasAnyActive) 6.dp else 0.dp,
            )
            .pointerInput(orderedActive.size, isAnimating) {
                if (orderedActive.size < 2 || isAnimating) return@pointerInput
                var tracker = VelocityTracker()
                detectVerticalDragGestures(
                    onDragStart = {
                        tracker = VelocityTracker()
                    },
                    onVerticalDrag = { change, dragAmount ->
                        change.consume()
                        tracker.addPosition(change.uptimeMillis, change.position)
                        val damped = (dragOffset.value + dragAmount * .56f).coerceIn(-maxDragPx, maxDragPx)
                        scope.launch { dragOffset.snapTo(damped) }
                    },
                    onDragEnd = {
                        val velocity = tracker.calculateVelocity().y
                        val offset = dragOffset.value
                        val direction = when {
                            abs(offset) >= commitDistancePx -> if (offset > 0f) 1 else -1
                            abs(velocity) >= flingVelocityPx -> if (velocity > 0f) 1 else -1
                            else -> 0
                        }
                        if (direction == 0) {
                            scope.launch {
                                dragOffset.animateTo(
                                    0f,
                                    spring(dampingRatio = 0.74f, stiffness = Spring.StiffnessMedium),
                                )
                            }
                        } else {
                            runCycle(direction)
                        }
                    },
                    onDragCancel = {
                        scope.launch {
                            dragOffset.animateTo(
                                0f,
                                spring(dampingRatio = 0.74f, stiffness = Spring.StiffnessMedium),
                            )
                        }
                    },
                )
            },
    ) {
        orderedActive.forEachIndexed { depth, kind ->
            if (kind !in activeSet) return@forEachIndexed
            val dragFraction = if (maxDragPx > 0f) (dragOffset.value / maxDragPx).coerceIn(-1f, 1f) else 0f
            val restingAlpha = when (depth) {
                0 -> 1f
                1 -> .94f + abs(dragFraction) * .05f
                else -> .86f + abs(dragFraction) * .06f
            }
            val depthZ = when (depth) {
                0 -> 10f
                1 -> 5f
                else -> 1f
            }
            val cardScale = when (depth) {
                0 -> 1f - abs(dragFraction) * .035f
                1 -> .95f + if (dragFraction > 0f) dragFraction * .045f else 0f
                else -> .90f + if (dragFraction < 0f) (-dragFraction) * .045f else 0f
            }
            val cardY = when (depth) {
                0 -> dragOffset.value
                1 -> depth1OffsetPx * (1f - dragFraction.coerceAtLeast(0f) * .78f) +
                    if (dragFraction < 0f) dragOffset.value * .08f else 0f
                else -> depth2OffsetPx * (1f - (-dragFraction).coerceAtLeast(0f) * .62f) -
                    if (dragFraction > 0f) dragOffset.value * .10f else 0f
            }
            Box(
                Modifier
                    .widthIn(max = 380.dp)
                    .fillMaxWidth()
                    .height(SessionCapsuleHeight)
                    .zIndex(depthZ)
                    .graphicsLayer {
                        scaleX = cardScale
                        scaleY = cardScale
                        alpha = restingAlpha
                        translationY = cardY
                        rotationX = if (depth == 0) (-dragFraction * 4.5f).coerceIn(-4.5f, 4.5f) else 0f
                        cameraDistance = 24f * density.density
                        shadowElevation = when (depth) {
                            0 -> 6.dp.toPx()
                            1 -> 3.dp.toPx()
                            else -> 1.dp.toPx()
                        }
                        shape = SessionCapsuleShape
                        clip = false
                    },
            ) {
                when (kind) {
                    FloatingCardKind.CALL -> ChatCallOverlay(conversation, glass, inDeck = true)
                    FloatingCardKind.LISTEN -> ListenMiniBar(
                        conversationId = conversationId,
                        glass = glass,
                        backdropColor = backdropColor,
                        onOpen = onOpenListenRoom,
                        inDeck = true,
                        assistantId = assistantId,
                    )
                    FloatingCardKind.READ -> ReadMiniBar(
                        conversationId = conversationId,
                        onOpen = onOpenReadBook,
                        readGlass = glass,
                        backdropColor = backdropColor,
                        inDeck = true,
                    )
                }
                if (depth > 0) {
                    // Shield peeking back cards from inner button taps; tapping flips them to front.
                    Box(
                        Modifier
                            .matchParentSize()
                            .clickable(enabled = !isAnimating) { runCycle(1) },
                    )
                }
            }
        }
    }
}

