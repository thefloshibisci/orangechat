package me.rerere.rikkahub.ui.pages.gongdu

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.border
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.*
import me.rerere.rikkahub.data.reading.*

internal data class ReadPalette(val paper: Color, val sheet: Color, val ink: Color, val body: Color, val muted: Color)
internal val LocalReadPalette = staticCompositionLocalOf {
    ReadPalette(Color(0xFFFFFCF3), Color(0xFFF4F1EA), Color(0xFF2C2A26), Color(0xFF333333), Color(0xFF76726A))
}

@Composable
internal fun ReadTheme(settings: ReadSettings, content: @Composable () -> Unit) {
    val dark = settings.theme in setOf("dark", "bluecard-night")
    val palette = if (dark) ReadPalette(Color(0xFF1A1A1A), Color(0xFF242424), Color(0xFFDDDDDD), Color(0xFFCCCCCC), Color(0xFFA39F97))
        else ReadPalette(when (settings.theme) { "shelf" -> Color(0xFFFAF7F2); "white" -> Color(0xFFFEFDFC); else -> Color(0xFFF1E8D9) },
            Color(0xFFE8DECE), Color(0xFF292720), Color(0xFF292720), Color(0xFF746E63))
    val base = if (dark) darkColorScheme() else lightColorScheme()
    val colors = base.copy(primary = palette.ink, onPrimary = palette.paper, primaryContainer = palette.sheet,
        onPrimaryContainer = palette.ink, secondary = palette.muted, secondaryContainer = palette.sheet,
        onSecondaryContainer = palette.ink, surface = palette.paper, onSurface = palette.ink,
        onSurfaceVariant = palette.muted, surfaceContainerLowest = palette.paper, surfaceContainerLow = palette.paper,
        surfaceContainer = palette.sheet, surfaceContainerHigh = palette.sheet, surfaceContainerHighest = palette.sheet,
        outline = palette.muted, outlineVariant = palette.muted.copy(alpha = .20f))
    val t = MaterialTheme.typography
    fun androidx.compose.ui.text.TextStyle.readType(weight: FontWeight = FontWeight.Normal) = copy(
        fontFamily = GongduSans, fontWeight = weight, fontSynthesis = FontSynthesis.None)
    CompositionLocalProvider(LocalReadPalette provides palette) {
        MaterialTheme(colorScheme = colors, typography = t.copy(
            bodyLarge = t.bodyLarge.readType(), bodyMedium = t.bodyMedium.readType(), bodySmall = t.bodySmall.readType(),
            titleLarge = t.titleLarge.readType(FontWeight.Medium), titleMedium = t.titleMedium.readType(FontWeight.Medium),
            titleSmall = t.titleSmall.readType(FontWeight.Medium),
            displayLarge = t.displayLarge.readType(FontWeight.Medium), displayMedium = t.displayMedium.readType(FontWeight.Medium),
            displaySmall = t.displaySmall.readType(FontWeight.Medium),
            headlineLarge = t.headlineLarge.readType(FontWeight.Medium), headlineMedium = t.headlineMedium.readType(FontWeight.Medium),
            headlineSmall = t.headlineSmall.readType(FontWeight.Medium), labelLarge = t.labelLarge.readType(FontWeight.Medium),
            labelMedium = t.labelMedium.readType(), labelSmall = t.labelSmall.readType()), content = content)
    }
}

@Composable
internal fun ReadRoundButton(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick = onClick, modifier = modifier.size(48.dp)) {
        val dark = MaterialTheme.colorScheme.surface.luminance() < .5f
        Box(Modifier.size(36.dp)
            .dropShadow(CircleShape, Shadow(6.dp, Color.Black.copy(alpha = .09f), offset = DpOffset(0.dp, 2.dp)))
            .background(if (dark) Color(0xFF302E2C) else Color(0xFFFFFCF8), CircleShape)
            .border(.75.dp, Color.White.copy(alpha = if (dark) .14f else .72f), CircleShape),
            contentAlignment = Alignment.Center) { Icon(icon, label, Modifier.size(17.dp)) }
    }
}

@Composable
internal fun ReadSheetHeading(title: String, onDismiss: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
        IconButton(onClick = onDismiss) { Icon(HugeIcons.Cancel01, "关闭$title", Modifier.size(21.dp)) }
    }
}

@Composable
internal fun ReadShelf(
    books: List<ReadBookEntry>, busy: Boolean, modifier: Modifier = Modifier,
    onImport: () -> Unit, onOpen: (ReadBookEntry) -> Unit, onDelete: (ReadBookEntry) -> Unit,
    cover: suspend (String) -> ReadImage? = { null }, managing: Boolean = false,
) {
    val palette = LocalReadPalette.current
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val coverRatio = .72f
        val gridGap = 14.dp
        val columns = if (maxWidth < 600.dp) GridCells.Fixed(3) else GridCells.Adaptive(128.dp)
        LazyVerticalGrid(columns, Modifier.fillMaxSize().testTag("read-shelf"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(gridGap), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (books.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.fillMaxWidth().padding(top = 36.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Icon(HugeIcons.BookOpen01, null, Modifier.size(42.dp), tint = palette.muted)
                    Text("书架还空着", fontSize = 21.sp, fontWeight = FontWeight.Medium)
                    Text("选一本书，留一点页边话给彼此。", color = palette.muted, fontSize = 14.sp)
                    OutlinedButton(onClick = onImport, enabled = !busy) { Text("导入一本书") }
                    Text("TXT · EPUB", color = palette.muted, fontSize = 12.sp)
                }
            }
            items(books, key = { it.id }) { book ->
                val image by produceState<ReadImage?>(null, book.id) {
                    try { value = cover(book.id) }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) { value = null }
                }
                val dark = MaterialTheme.colorScheme.surface.luminance() < .5f
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.padding(bottom = 2.dp)) {
                        ReadBook3DCover(
                            book = book,
                            image = image,
                            dark = dark,
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth().aspectRatio(coverRatio)
                                .testTag("read-book-${book.id}")
                                .semantics { contentDescription = "继续读《${book.title}》" },
                            onClick = { onOpen(book) },
                        )
                        if (managing) IconButton(onClick = { onDelete(book) }, enabled = !busy,
                            modifier = Modifier.align(Alignment.TopStart).testTag("read-delete-${book.id}")) {
                            Surface(modifier = Modifier.offset(x = (-7).dp, y = (-7).dp), shape = CircleShape, color = Color.Black.copy(alpha = .48f)) {
                                Icon(HugeIcons.Cancel01, "移出书架《${book.title}》", Modifier.padding(5.dp).size(9.dp), tint = Color.White)
                            }
                        }
                    }
                    Text(book.title, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium,
                        minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("第 ${book.progress.chapter + 1} / ${book.chapterCount} 章", fontSize = 12.sp, color = palette.muted)
                }
            }
            if (books.isNotEmpty()) item {
                val addShape = RoundedCornerShape(topStart = 3.dp, bottomStart = 3.dp, topEnd = 8.dp, bottomEnd = 8.dp)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = onImport, enabled = !busy,
                        modifier = Modifier.fillMaxWidth().aspectRatio(coverRatio),
                        shape = addShape, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                        Icon(HugeIcons.Add01, "导入一本书", Modifier.size(26.dp), tint = palette.muted)
                    }
                    Text("导入书籍", fontSize = 13.sp, color = palette.muted)
                }
            }
        }
    }
}

private data class BookClothTone(val top: Color, val bottom: Color, val ink: Color, val sub: Color, val band: Color)

private val BookClothTones = listOf(
    BookClothTone(Color(0xFFECE3D5), Color(0xFFD6C8B2), Color(0xFF3A3228), Color(0xFF6B6052), Color(0xFFBCAB93)),
    BookClothTone(Color(0xFFDEE5DF), Color(0xFFC3CFC6), Color(0xFF2B3A31), Color(0xFF56665C), Color(0xFFA7B8AC)),
    BookClothTone(Color(0xFFE0E5EE), Color(0xFFC4CEDE), Color(0xFF2B3445), Color(0xFF556074), Color(0xFFA7B5CB)),
    BookClothTone(Color(0xFFECE0E4), Color(0xFFD7C2CA), Color(0xFF422D35), Color(0xFF6F5660), Color(0xFFC1A8B2)),
    BookClothTone(Color(0xFFEAE1D9), Color(0xFFD2C0B1), Color(0xFF3E3027), Color(0xFF6E5C50), Color(0xFFBBA493)),
)

/** Hardcover-style 3D book jacket with subtle page-block thickness, embossed spine groove, and soft directional shadow. */
@Composable
private fun ReadBook3DCover(
    book: ReadBookEntry,
    image: ReadImage?,
    dark: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val coverShape = RoundedCornerShape(topStart = 3.dp, bottomStart = 3.dp, topEnd = 8.dp, bottomEnd = 8.dp)
    val pageBlockShape = RoundedCornerShape(topStart = 2.dp, bottomStart = 3.dp, topEnd = 7.dp, bottomEnd = 7.dp)
    val tone = remember(book.id, book.title) {
        BookClothTones[(book.title.hashCode().and(0x7FFFFFFF)) % BookClothTones.size]
    }
    val pageBase = if (dark) Color(0xFF3A3732) else Color(0xFFF6F1E7)
    val pageEdge = if (dark) Color(0xFF262421) else Color(0xFFDFD6C7)
    val shadowColor = if (dark) Color.Black.copy(alpha = .45f) else Color(0x363A2E24)

    Box(modifier.clickable(enabled = enabled, onClick = onClick)) {
        // Soft directional cast shadow and visible right/bottom page-block thickness.
        Box(
            Modifier.fillMaxSize()
                .padding(start = 2.dp, top = 2.dp)
                .dropShadow(pageBlockShape, Shadow(8.dp, shadowColor, offset = DpOffset(2.dp, 5.dp)))
                .background(Brush.horizontalGradient(listOf(pageEdge, pageBase, pageEdge)), pageBlockShape)
                .border(.5.dp, pageEdge, pageBlockShape),
        )
        // Main front cover slightly inset from bottom-right to expose crisp paper-block pages.
        Surface(
            shape = coverShape,
            color = if (dark) Color(0xFF2E2C29) else tone.top,
            modifier = Modifier.fillMaxSize()
                .padding(end = 3.dp, bottom = 3.dp)
                .dropShadow(coverShape, Shadow(3.dp, shadowColor.copy(alpha = .65f), offset = DpOffset(1.dp, 2.dp))),
        ) {
            Box(Modifier.fillMaxSize()) {
                if (image != null) {
                    ReadBookImage(image, Modifier.fillMaxSize(), cover = true)
                } else {
                    Column(
                        Modifier.fillMaxSize()
                            .background(Brush.linearGradient(listOf(tone.top, tone.bottom)))
                            .padding(start = 13.dp, end = 9.dp, top = 11.dp, bottom = 10.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Box(Modifier.width(18.dp).height(1.5.dp).background(tone.band, CircleShape))
                            Text(book.title, fontFamily = GongduSans, fontSize = 14.sp, lineHeight = 18.sp,
                                fontWeight = FontWeight.Medium, color = tone.ink, maxLines = 3,
                                overflow = TextOverflow.Ellipsis)
                        }
                        Text(book.author.ifBlank { book.format.uppercase() },
                            fontSize = 10.sp, lineHeight = 13.sp, maxLines = 1,
                            overflow = TextOverflow.Ellipsis, color = tone.sub)
                    }
                }
                // Delicate 3D spine curvature + debossed hinge groove on the left edge.
                Box(
                    Modifier.fillMaxHeight().fillMaxWidth(.11f).align(Alignment.CenterStart)
                        .background(Brush.horizontalGradient(listOf(
                            Color.Black.copy(alpha = .16f),
                            Color.White.copy(alpha = .24f),
                            Color.Black.copy(alpha = .11f),
                            Color.White.copy(alpha = .16f),
                            Color.Transparent,
                        ))),
                )
                // Subtle glossy rim along top/left edges for realistic hardcover depth.
                Box(
                    Modifier.fillMaxSize()
                        .border(.6.dp, Brush.linearGradient(listOf(
                            Color.White.copy(alpha = if (dark) .16f else .55f),
                            Color.Transparent,
                            Color.Black.copy(alpha = .10f),
                        )), coverShape),
                )
            }
        }
    }
}

/** Compact book-cover thumbnail matching the 3D hardcover shelf jacket for drawers and headers. */
@Composable
internal fun ReadMiniBookCover(
    bookId: String,
    title: String,
    author: String,
    format: String,
    image: ReadImage?,
    dark: Boolean,
    modifier: Modifier = Modifier,
) {
    val coverShape = RoundedCornerShape(topStart = 2.dp, bottomStart = 2.dp, topEnd = 6.dp, bottomEnd = 6.dp)
    val tone = remember(bookId, title) {
        BookClothTones[(title.hashCode().and(0x7FFFFFFF)) % BookClothTones.size]
    }
    val shadowColor = if (dark) Color.Black.copy(alpha = .40f) else Color(0x2E3A2E24)
    Surface(
        shape = coverShape,
        color = if (dark) Color(0xFF2E2C29) else tone.top,
        modifier = modifier
            .dropShadow(coverShape, Shadow(4.dp, shadowColor, offset = DpOffset(1.dp, 2.dp))),
    ) {
        Box(Modifier.fillMaxSize()) {
            if (image != null) {
                ReadBookImage(image, Modifier.fillMaxSize(), cover = true)
            } else {
                Box(
                    Modifier.fillMaxSize()
                        .background(Brush.linearGradient(listOf(tone.top, tone.bottom))),
                ) {
                    // Subtle hardcover diagonal sheen reminiscent of classic cloth book jackets.
                    Box(
                        Modifier.fillMaxSize()
                            .background(Brush.linearGradient(listOf(
                                Color.White.copy(alpha = if (dark) .06f else .22f),
                                Color.Transparent,
                                Color.Black.copy(alpha = .08f),
                            ))),
                    )
                    Column(
                        Modifier.fillMaxSize().padding(start = 7.dp, end = 4.dp, top = 6.dp, bottom = 5.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Box(Modifier.width(10.dp).height(1.dp).background(tone.band, CircleShape))
                        Text(
                            title.trimStart('《').take(4),
                            fontFamily = GongduSans,
                            fontSize = 8.sp,
                            lineHeight = 9.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = tone.ink.copy(alpha = .82f),
                            maxLines = 2,
                            overflow = TextOverflow.Clip,
                        )
                    }
                }
            }
            // Delicate 3D spine crease on left edge.
            Box(
                Modifier.fillMaxHeight().fillMaxWidth(.15f).align(Alignment.CenterStart)
                    .background(Brush.horizontalGradient(listOf(
                        Color.Black.copy(alpha = .16f),
                        Color.White.copy(alpha = .22f),
                        Color.Black.copy(alpha = .10f),
                        Color.Transparent,
                    ))),
            )
            Box(
                Modifier.fillMaxSize()
                    .border(.5.dp, Color.White.copy(alpha = if (dark) .16f else .50f), coverShape),
            )
        }
    }
}

internal data class ReadSettingColors(val ink: Color, val wash: Color, val paper: Color, val edge: Color)

@Composable
internal fun readSettingColors(): ReadSettingColors {
    val dark = MaterialTheme.colorScheme.surface.luminance() < .5f
    return if (dark) ReadSettingColors(Color(0xFFDFBE9B), Color(0xFF3D332C), Color(0xFF262422), Color(0xFF544A40))
    else ReadSettingColors(Color(0xFF705238), Color(0xFFE7D8C8), Color(0xFFFBF7EF), Color(0xFFCCBEAD))
}

/**
 * Keeps inner verticalScroll from oscillating with Material3 ModalBottomSheet's shifting surface
 * coordinates during downward drag, while the sticky drag handle + heading bar dismisses smoothly.
 */
internal class ReadSheetInnerScrollGuard(
    private val canScrollInternally: () -> Boolean,
) : NestedScrollConnection {
    override fun onPostScroll(
        consumed: Offset,
        available: Offset,
        source: NestedScrollSource,
    ): Offset = if (canScrollInternally() && available.y != 0f) {
        Offset(0f, available.y)
    } else {
        Offset.Zero
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity =
        if (canScrollInternally() && available.y != 0f) Velocity(0f, available.y) else Velocity.Zero
}

@Composable
internal fun ReadAppearance(
    settings: ReadSettings,
    onChange: (ReadSettings) -> Unit,
    onDismiss: () -> Unit = {},
    sample: String = "暮色落在窗边，书页上还留着一线光。",
    expanded: Boolean? = null,
    onExpandedChange: ((Boolean) -> Unit)? = null,
    extraContent: @Composable ColumnScope.() -> Unit = {},
) {
    var localAdvanced by rememberSaveable { mutableStateOf(false) }
    val advanced = expanded ?: localAdvanced
    val setAdvanced: (Boolean) -> Unit = { next ->
        localAdvanced = next
        onExpandedChange?.invoke(next)
    }
    var lineHeight by remember(settings.lineHeight) { mutableFloatStateOf(settings.lineHeight) }
    var letterSpacing by remember(settings.letterSpacing) { mutableFloatStateOf(settings.letterSpacing) }
    var paragraphSpacing by remember(settings.paragraphSpacing) { mutableFloatStateOf(settings.paragraphSpacing.toFloat()) }
    val dark = settings.theme in setOf("dark", "bluecard-night")
    val colors = readSettingColors()
    val accent = colors.ink
    val rule = colors.edge
    val scrollState = rememberScrollState()
    val scrollGuard = remember(scrollState) {
        ReadSheetInnerScrollGuard { scrollState.maxValue > 0 }
    }
    val arrowRotation by animateFloatAsState(
        targetValue = if (advanced) -90f else 90f,
        animationSpec = tween(220, easing = FastOutSlowInEasing),
        label = "read-more-layout-arrow",
    )
    Column(
        Modifier.fillMaxWidth().testTag("read-appearance"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // Keep heading outside verticalScroll so DragHandle + header form a jitter-free sheet drag zone.
        ReadSheetHeading("阅读设置", onDismiss)
        Column(
            Modifier.fillMaxWidth()
                .weight(1f, fill = false)
                .nestedScroll(scrollGuard)
                .verticalScroll(scrollState),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val paperShape = RoundedCornerShape(topStart = 3.dp, bottomStart = 3.dp, topEnd = 12.dp, bottomEnd = 12.dp)
            Column(Modifier.fillMaxWidth()
                .graphicsLayer {}
                .dropShadow(paperShape, Shadow(3.dp, Color.Black.copy(alpha = .08f), offset = DpOffset(0.dp, 2.dp)))
                .background(colors.paper, paperShape).border(.75.dp, rule, paperShape).padding(horizontal = 14.dp)) {
                Text(sample, Modifier.padding(top = 12.dp, bottom = 8.dp), fontFamily = GongduSans,
                    fontSize = settings.fontSize.sp, lineHeight = (settings.fontSize * lineHeight).sp,
                    letterSpacing = letterSpacing.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                HorizontalDivider(color = rule)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("字号", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = accent)
                    TextButton(onClick = { onChange(settings.copy(fontSize = settings.fontSize - 1)) }, enabled = settings.fontSize > 14) { Text("A−") }
                    TextButton(onClick = { onChange(settings.copy(fontSize = 20)) }, modifier = Modifier.testTag("read-font-default")
                        .semantics { contentDescription = "恢复默认字号20" }) { Text(settings.fontSize.toString(), fontSize = 18.sp) }
                    TextButton(onClick = { onChange(settings.copy(fontSize = settings.fontSize + 1)) }, enabled = settings.fontSize < 30) { Text("A+") }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                ReadSettingSegments("纸色", listOf("日间", "夜间"), if (dark) 1 else 0, colors, capsules = true) {
                    onChange(settings.copy(theme = if (it == 0) "paper" else "dark"))
                }
                ReadSettingSegments("翻页", listOf("滑动", "点按"), if (settings.tapTurn) 1 else 0, colors, capsules = true) {
                    onChange(settings.copy(tapTurn = it == 1))
                }
            }
            ReadTurnOptions(settings, onChange)
            HorizontalDivider(color = rule.copy(alpha = .65f))
            Row(
                Modifier.fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(role = Role.Button) { setAdvanced(!advanced) }
                    .padding(horizontal = ReadSettingRowInset),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(if (advanced) "收起更多排版" else "更多排版", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                Icon(HugeIcons.ArrowRight01, null, Modifier.size(16.dp).rotate(arrowRotation), tint = accent)
            }
            AnimatedVisibility(
                visible = advanced,
                enter = expandVertically(animationSpec = tween(240, easing = FastOutSlowInEasing)) +
                    fadeIn(animationSpec = tween(180)),
                exit = shrinkVertically(animationSpec = tween(220, easing = FastOutSlowInEasing)) +
                    fadeOut(animationSpec = tween(140)),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ReadSpacingSlider("行距", "%.1f".format(lineHeight), lineHeight, 1.4f..2.4f, accent,
                        { lineHeight = it }, { onChange(settings.copy(lineHeight = lineHeight)) })
                    ReadSpacingSlider("字距", "%.1f".format(letterSpacing), letterSpacing, 0f..3f, accent,
                        { letterSpacing = it }, { onChange(settings.copy(letterSpacing = letterSpacing)) })
                    ReadSpacingSlider("段距", paragraphSpacing.toInt().toString(), paragraphSpacing, 8f..36f, accent,
                        { paragraphSpacing = it }, { onChange(settings.copy(paragraphSpacing = paragraphSpacing.toInt())) })
                    val modes = listOf("scroll", "page", "spread")
                    ReadSettingSegments("版式", listOf("上下滚动", "单页翻读", "双页对读"), modes.indexOf(settings.mode), colors) {
                        onChange(settings.copy(mode = modes[it]))
                    }
                    ReadSettingSwitchRow("阅读尺", "显示阅读尺", settings.readingRuler,
                        onChange = { onChange(settings.copy(readingRuler = it)) })
                }
            }
            extraContent()
            Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun ReadSettingSegments(label: String, labels: List<String>, selected: Int, colors: ReadSettingColors, capsules: Boolean = false, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.widthIn(min = 50.dp), style = MaterialTheme.typography.bodyMedium)
        Row(Modifier.weight(1f).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(if (capsules) 8.dp else 6.dp)) {
            labels.forEachIndexed { index, text ->
                val active = index == selected
                val ink = MaterialTheme.colorScheme.onSurface
                // Keep clip, ripple, fill, and border on a single layer to avoid double-framed press effects.
                Box(Modifier.weight(1f).heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier.fillMaxWidth().heightIn(min = 36.dp)
                            .then(if (capsules) Modifier.testTag("read-capsule-$text") else Modifier)
                            .clip(CircleShape)
                            .background(if (active) colors.wash else Color.Transparent, CircleShape)
                            .then(
                                if (capsules) Modifier.border(
                                    1.dp,
                                    if (active) colors.ink.copy(alpha = .55f) else colors.edge,
                                    CircleShape,
                                ) else Modifier
                            )
                            .selectable(active, role = Role.RadioButton) { onSelect(index) }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (active) colors.ink else if (capsules) ink else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReadSpacingSlider(label: String, displayValue: String, value: Float, range: ClosedFloatingPointRange<Float>,
    accent: Color, onValueChange: (Float) -> Unit, onFinish: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Slider(value, onValueChange, valueRange = range, onValueChangeFinished = onFinish,
            modifier = Modifier.weight(1f).semantics { contentDescription = "阅读$label" },
            thumb = { Box(Modifier.size(16.dp).background(accent, CircleShape)) },
            track = {
                val fraction = ((value - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
                Box(Modifier.fillMaxWidth().height(3.dp).clip(CircleShape).background(accent.copy(alpha = .20f))) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(fraction).background(accent))
                }
            })
        Text(displayValue, modifier = Modifier.widthIn(min = 26.dp), style = MaterialTheme.typography.labelMedium, color = accent)
    }
}

private val ReadSettingRowInset = 2.dp

@Composable
internal fun ReadSettingSwitchRow(label: String, actionLabel: String, checked: Boolean,
    supportingText: String? = null, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
        .toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
        .semantics { contentDescription = actionLabel }
        .padding(horizontal = ReadSettingRowInset, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 10.dp)) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            if (supportingText != null) Text(supportingText, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val colors = readSettingColors()
        Switch(checked, onCheckedChange = null, enabled = enabled, modifier = Modifier.testTag("read-toggle-$actionLabel"),
            colors = SwitchDefaults.colors(checkedTrackColor = colors.ink, checkedThumbColor = colors.paper,
                uncheckedTrackColor = colors.paper, uncheckedBorderColor = colors.edge,
                uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant))
    }
}

@Composable
internal fun ReadMenuRow(icon: ImageVector, text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(enabled = enabled, onClick = onClick).padding(horizontal = ReadSettingRowInset),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Icon(icon, null, Modifier.size(21.dp))
        Text(text, Modifier.weight(1f), fontSize = 16.sp,
            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
        Icon(HugeIcons.ArrowRight01, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun ReadShelfMenuRow(icon: ImageVector, text: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onClick)
        .padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        Icon(icon, null, Modifier.size(17.dp))
        Text(text, Modifier.weight(1f), fontSize = 15.sp, lineHeight = 19.sp)
        Icon(HugeIcons.ArrowRight01, null, Modifier.size(11.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
