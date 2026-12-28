package me.rerere.rikkahub.ui.pages.voice

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import me.rerere.rikkahub.ui.components.ui.optionalHazeEffect
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.CallIncoming01
import me.rerere.hugeicons.stroke.Cancel01
import me.rerere.hugeicons.stroke.Mic01
import me.rerere.hugeicons.stroke.MicOff01
import me.rerere.hugeicons.stroke.VolumeHigh
import me.rerere.rikkahub.R
import me.rerere.rikkahub.ui.components.message.ReferenceGlass
import me.rerere.rikkahub.ui.components.message.interactionColors
import me.rerere.rikkahub.ui.components.message.interactionIconColorFilter
import me.rerere.rikkahub.ui.components.message.themeMascot

@Composable
internal fun GlassCallPanel(
    theme: String, name: String, status: String, duration: String, subtitle: String,
    incoming: Boolean = false, muted: Boolean = false, canControl: Boolean = true,
    speakerOn: Boolean = false, speaking: Boolean = false,
    error: String? = null,
    notice: String? = null, noticeSeq: Long = 0,
    waveform: List<Float> = emptyList(), onCollapse: (() -> Unit)? = null,
    onPrimary: () -> Unit, onSpeaker: () -> Unit = {}, onEnd: () -> Unit,
) {
    val colors = interactionColors(theme)
    val ripple = rememberInfiniteTransition(label = "callRipple")
    val ripplePhase by ripple.animateFloat(0f, 1f, infiniteRepeatable(tween(2200), RepeatMode.Restart), label = "ripplePhase")
    Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(colors.top, colors.bottom)))
        .systemBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 28.dp), contentAlignment = Alignment.Center) {
        ReferenceGlass(theme, Modifier.widthIn(max = 315.dp).fillMaxWidth().heightIn(min = 530.dp), radius = 38.dp) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    if (onCollapse != null) TextButton(onClick = onCollapse, modifier = Modifier.size(36.dp), contentPadding = PaddingValues(0.dp)) { Text("\u2199", color = colors.ink) }
                    else Spacer(Modifier.size(20.dp))
                    Text(if (incoming) "\u8BED\u97F3\u6765\u7535" else "\u8BED\u97F3\u901A\u8BDD", Modifier.background(Color.White.copy(alpha = .65f), CircleShape)
                        .border(1.dp, Color.White, CircleShape).padding(horizontal = 12.dp, vertical = 6.dp), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.size(if (onCollapse != null) 36.dp else 20.dp))
                }
                Box(Modifier.padding(top = 18.dp).size(156.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.matchParentSize()) {
                        repeat(3) { index ->
                            val phase = (ripplePhase + index / 3f) % 1f
                            drawCircle(Color.White.copy(alpha = (.50f * (1f - phase)).coerceAtLeast(.04f)),
                                size.minDimension * (.18f + .31f * phase), style = Stroke(1.dp.toPx()))
                        }
                    }
                    Box(Modifier.size(96.dp).background(Brush.linearGradient(listOf(Color.White, Color(0xFFF2EAF9), colors.bottom)), CircleShape)
                        .border(2.dp, Color.White, CircleShape), contentAlignment = Alignment.Center) {
                        Image(painterResource(themeMascot(theme)), null, Modifier.size(54.dp), colorFilter = interactionIconColorFilter(themeMascot(theme), colors.accent))
                    }
                }
                Text(name.ifBlank { "AI \u52A9\u624B" }, Modifier.padding(top = 8.dp), fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold)
                Text(status, Modifier.padding(top = 6.dp), color = colors.ink.copy(alpha = .7f), fontSize = 12.sp, lineHeight = 18.sp, textAlign = TextAlign.Center)
                if (!incoming) Text(duration, Modifier.padding(top = 10.dp).background(Color.White.copy(alpha = .55f), CircleShape)
                    .border(1.dp, Color.White, CircleShape).padding(horizontal = 18.dp, vertical = 6.dp), fontSize = 14.sp, fontWeight = FontWeight.Medium)
                if (!incoming) Row(Modifier.padding(top = 20.dp).height(24.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    (0..7).forEach { index ->
                        val liveAmplitude = waveform.getOrNull(waveform.size - 8 + index)?.coerceIn(0f, 1f)
                        val amplitude = liveAmplitude ?: if (speaking) (.12f + .48f * kotlin.math.abs(
                            kotlin.math.sin(ripplePhase * 6.283f + index * .82f))) else .3f
                        Box(Modifier.width(4.dp).height((6 + amplitude * 18).dp).background(colors.ink.copy(alpha = .55f), CircleShape))
                    }
                }
                if (subtitle.isNotBlank()) Text(subtitle, Modifier.padding(top = 12.dp).heightIn(max = 120.dp).verticalScroll(rememberScrollState()),
                    fontSize = 14.sp, lineHeight = 21.sp, textAlign = TextAlign.Center)
                error?.let { Text(it, Modifier.padding(top = 8.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center) }
                TransientCallNotice(notice, noticeSeq)
                Row(Modifier.padding(top = if (incoming) 56.dp else 30.dp).fillMaxWidth()
                    .background(Color.White.copy(alpha = .45f), RoundedCornerShape(28.dp))
                    .border(1.dp, Color.White.copy(alpha = .8f), RoundedCornerShape(28.dp)).padding(vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly) {
                    if (incoming) {
                        GlassCallButton(theme, HugeIcons.Cancel01, "\u62D2\u63A5", Color(0xFFFFA6BE), canControl, onEnd)
                        GlassCallButton(theme, HugeIcons.CallIncoming01, "\u63A5\u542C", Color(0xFF8EE0C3), canControl, onPrimary)
                    } else {
                        GlassCallButton(theme, if (muted) HugeIcons.MicOff01 else HugeIcons.Mic01, if (muted) "\u53D6\u6D88\u9759\u97F3" else "\u9759\u97F3", colors.accent.copy(alpha = .28f), canControl, onPrimary)
                        GlassCallButton(theme, if (speakerOn) HugeIcons.VolumeHigh else ImageVector.vectorResource(R.drawable.interaction_phone),
                            if (speakerOn) "\u626C\u58F0\u5668" else "\u542C\u7B52", colors.accent.copy(alpha = .48f), true, onSpeaker)
                        GlassCallButton(theme, HugeIcons.Cancel01, "\u6302\u65AD", Color(0xFFFFA6BE), true, onEnd)
                    }
                }
            }
        }
    }
}

@Composable
internal fun TransientCallNotice(text: String?, seq: Long) {
    var visible by remember { mutableStateOf(false) }
    var shown by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(text, seq) {
        if (text == null) {
            visible = false
        } else {
            shown = text
            visible = true
            kotlinx.coroutines.delay(2500)
            visible = false
            kotlinx.coroutines.delay(650)
            if (!visible) shown = null
        }
    }
    androidx.compose.animation.AnimatedVisibility(
        visible = visible,
        enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(200)),
        exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(600)),
    ) {
        Text(
            shown.orEmpty(),
            Modifier.padding(top = 8.dp).background(Color.White.copy(alpha = .7f), RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 5.dp),
            fontSize = 12.sp, lineHeight = 16.sp, color = LocalContentColor.current.copy(alpha = .85f),
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun GlassCallButton(theme: String, icon: ImageVector, label: String, tint: Color, enabled: Boolean, onClick: () -> Unit) {
    val colors = interactionColors(theme)
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Surface(onClick = onClick, enabled = enabled, shape = CircleShape, color = Color.Transparent,
            border = androidx.compose.foundation.BorderStroke(2.dp, Color.White), modifier = Modifier.size(52.dp).testTag("call-control-$label")) {
            Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color.White, tint))), contentAlignment = Alignment.Center) {
                Icon(icon, label, tint = colors.accent.copy(alpha = if (enabled) 1f else .4f), modifier = Modifier.size(24.dp))
            }
        }
        Text(label, fontSize = 10.sp, lineHeight = 14.sp, color = LocalContentColor.current.copy(alpha = .7f))
    }
}

@Composable
internal fun FloatingCallPill(theme: String, name: String = "\u5BF9\u65B9", incoming: Boolean = false,
    busy: Boolean = false, onAccept: () -> Unit = {}, onOpen: () -> Unit, onEnd: () -> Unit,
    glass: HazeState? = null,
    inDeck: Boolean = false,
) {
    val start by me.rerere.rikkahub.service.VoiceCallService.startedAtMillis.collectAsState()
    val callState by me.rerere.rikkahub.service.VoiceCallService.activeUiState.collectAsState()
    val videoCall by me.rerere.rikkahub.service.VoiceCallService.videoCallActive.collectAsState()
    var seconds by remember { mutableStateOf(0L) }
    LaunchedEffect(start) {
        while (true) {
            seconds = if (start > 0) ((System.currentTimeMillis() - start) / 1000).coerceAtLeast(0) else 0
            kotlinx.coroutines.delay(1000)
        }
    }
    val colors = interactionColors(theme)
    val backdropBlur = Modifier.optionalHazeEffect(
        state = glass,
        style = HazeStyle(
            backgroundColor = Color.Transparent,
            tint = HazeTint(Color.Transparent),
            fallbackTint = HazeTint(Color.Transparent),
            blurRadius = 5.dp,
            noiseFactor = 0f,
        ),
    )
    val context = androidx.compose.ui.platform.LocalContext.current
    val outerModifier = if (inDeck) {
        Modifier.widthIn(max = 380.dp).fillMaxWidth().height(48.dp)
    } else {
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 6.dp)
    }
    Box(outerModifier, contentAlignment = Alignment.Center) {
        ReferenceGlass(theme, Modifier.widthIn(max = 380.dp).fillMaxWidth().height(48.dp).testTag("floating-call-pill"),
            radius = 32.dp, onClick = onOpen, backdropBlur = backdropBlur) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                Box(Modifier.size(34.dp).testTag("floating-call-avatar"), contentAlignment = Alignment.Center) {
                    Box(Modifier.matchParentSize().background(Color.White.copy(alpha = .78f), CircleShape)
                        .border(1.dp, Color.White, CircleShape))
                    Image(painterResource(themeMascot(theme)), null, Modifier.size(24.dp), colorFilter = interactionIconColorFilter(themeMascot(theme), colors.accent))
                    Box(Modifier.align(Alignment.BottomEnd).offset(x = 1.dp, y = 1.dp).size(9.dp).testTag("floating-call-status")
                        .background(Color(0xFF76C9A2), CircleShape)
                        .border(1.dp, Color.White, CircleShape))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(if (incoming) name.ifBlank { "\u5BF9\u65B9" } + " \u00B7 \u7B49\u5F85\u63A5\u901A" else "${name.ifBlank { "\u5BF9\u65B9" }} \u00B7 ${when (callState.status) {
                        me.rerere.rikkahub.ui.pages.voice.VoiceCallStatus.Listening -> if (videoCall) "\u89C6\u9891\u901A\u8BDD\u4E2D" else "\u6B63\u5728\u8046\u542C"
                        me.rerere.rikkahub.ui.pages.voice.VoiceCallStatus.Processing -> "\u6B63\u5728\u601D\u8003"
                        me.rerere.rikkahub.ui.pages.voice.VoiceCallStatus.Speaking -> "\u6B63\u5728\u8BF4\u8BDD"
                        me.rerere.rikkahub.ui.pages.voice.VoiceCallStatus.Error -> "\u901A\u8BDD\u5F02\u5E38"
                        else -> "\u901A\u8BDD\u4E2D"
                    }}  %02d:%02d".format(seconds / 60, seconds % 60),
                        fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold, color = colors.ink, maxLines = 1)
                    Text(if (incoming) "\u70B9\u51FB\u67E5\u770B\u6765\u7535" else if (videoCall) "\u70B9\u51FB\u8FD4\u56DE\u89C6\u9891\u901A\u8BDD"
                        else if (callState.isMuted) "\u9EA6\u514B\u98CE\u5DF2\u9759\u97F3" else "\u70B9\u51FB\u8FD4\u56DE\u901A\u8BDD", fontSize = 9.sp,
                        lineHeight = 12.sp, color = colors.ink.copy(alpha = .72f), maxLines = 1)
                }
                if (!incoming) Row(Modifier.width(30.dp).height(22.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                    (0..3).forEach { index ->
                        val amplitude = callState.amplitudes.getOrNull(callState.amplitudes.size - 4 + index)?.coerceIn(0f, 1f) ?: .22f
                        Box(Modifier.width(3.dp).height((4 + amplitude * 14).dp).background(colors.ink.copy(alpha = .7f), CircleShape))
                    }
                }
                if (!incoming && !videoCall) IconButton(onClick = { me.rerere.rikkahub.service.VoiceCallService.toggleMute(context) }, modifier = Modifier.size(30.dp)) {
                    Icon(if (callState.isMuted) HugeIcons.MicOff01 else HugeIcons.Mic01, if (callState.isMuted) "\u53D6\u6D88\u9759\u97F3" else "\u9759\u97F3", tint = colors.ink, modifier = Modifier.size(17.dp))
                }
                if (incoming) IconButton(onClick = onAccept, enabled = !busy, modifier = Modifier.size(30.dp)) {
                    Box(Modifier.size(30.dp).background(Color(0xFF8EE0C3).copy(alpha = .7f), CircleShape), contentAlignment = Alignment.Center) {
                        Icon(HugeIcons.CallIncoming01, "\u63A5\u542C", tint = colors.ink, modifier = Modifier.size(17.dp))
                    }
                }
                IconButton(onClick = onEnd, enabled = !busy, modifier = Modifier.size(30.dp)) {
                    Icon(HugeIcons.Cancel01, "\u6302\u65AD", tint = colors.ink, modifier = Modifier.size(17.dp))
                }
            }
        }
    }
}
