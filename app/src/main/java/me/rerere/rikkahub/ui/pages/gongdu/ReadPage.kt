package me.rerere.rikkahub.ui.pages.gongdu

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.setSelection
import androidx.compose.ui.semantics.textSelectionRange
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntSize
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowLeft01
import me.rerere.hugeicons.stroke.ArrowRight01
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.withContext
import me.rerere.rikkahub.data.reading.*
import kotlin.math.roundToInt

@OptIn(FlowPreview::class)
@Composable
internal fun ReadPage(
    book: ReadBook, progress: ReadProgress, settings: ReadSettings, annotations: List<ReadAnnotation>,
    modifier: Modifier = Modifier, onProgress: (Int, Int) -> Unit,
    onSelect: (ReadParagraphSelection) -> Unit, onPrevious: () -> Unit, onNext: () -> Unit,
    trackProgress: Boolean = true, onPosition: (ReadProgress) -> Unit = { onProgress(it.chapter, it.paragraph) },
    onNavigatePosition: (ReadProgress) -> Unit = onPosition,
    onViewport: (ReadViewport?) -> Unit = {},
    onToggleControls: () -> Unit = {},
    showPageButtons: Boolean = true,
    onBackToShelf: () -> Unit = {},
    paperTopInset: androidx.compose.ui.unit.Dp = 0.dp,
    paperBottomInset: androidx.compose.ui.unit.Dp = 0.dp,
    inlineSelection: ReadParagraphSelection? = null,
    onInlineSelectionChange: ((ReadParagraphSelection?) -> Unit)? = null,
    onInlineHighlight: ((ReadParagraphSelection) -> Unit)? = null,
    onInlineRemoveHighlight: ((ReadParagraphSelection, List<ReadAnnotation>) -> Unit)? = null,
    onInlineAnnotate: ((ReadParagraphSelection) -> Unit)? = null,
    onInlineShare: ((ReadParagraphSelection) -> Unit)? = null,
    onInlineCopy: ((String) -> Unit)? = null,
) {
    val chapterIndex = progress.chapter.coerceIn(0, book.chapters.lastIndex)
    val chapter = book.chapters[chapterIndex]
    val paragraphIndex = progress.paragraph.coerceIn(0, chapter.paragraphs.lastIndex)
    val scrolling = settings.mode == "scroll"
    val bodyStyle = TextStyle(fontFamily = GongduSans, fontWeight = FontWeight.Normal, fontSynthesis = FontSynthesis.None, fontSize = settings.fontSize.sp,
        lineHeight = (settings.fontSize * settings.lineHeight).sp, letterSpacing = settings.letterSpacing.sp,
        textIndent = TextIndent(firstLine = (settings.fontSize * 2).sp),
        platformStyle = PlatformTextStyle(includeFontPadding = false))
    val latestPosition by rememberUpdatedState(onPosition)
    val latestViewport by rememberUpdatedState(onViewport)
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer(cacheSize = 12)
    var layouts by remember(book.id, chapterIndex, settings) { mutableStateOf<List<ReadLayoutPage>?>(null) }
    var settledFrame by remember(book.id) { mutableStateOf<ReadTurnFrame?>(null) }
    var columns by remember { mutableIntStateOf(1) }
    val pageIndex = readPageForPosition(layouts.orEmpty(), progress)
    val spreadStart = if (columns == 2) pageIndex / 2 * 2 else pageIndex
    val pageTotal = layouts?.size ?: 0
    val pageSettled = settledFrame?.let { it.chapterIndex == chapterIndex && it.pages == layouts &&
        it.start == spreadStart && it.columns == columns && it.style == bodyStyle } == true
    LaunchedEffect(layouts, spreadStart, columns, trackProgress, progress, settings, pageSettled) {
        val visible = layouts?.drop(spreadStart)?.take(columns)
        if (!scrolling && trackProgress && pageSettled && !visible.isNullOrEmpty()) {
            val viewport = ReadViewport(chapterIndex, spreadStart, pageTotal, visible.flatMap { it.fragments }.map {
                ReadVisibleFragment(it.paragraph, it.start, it.end)
            })
            latestViewport(viewport)
            val head = visible.first().position(chapterIndex)
            if (head != progress) latestPosition(head)
        } else latestViewport(null)
    }
    DisposableEffect(book.id, chapterIndex) { onDispose { latestViewport(null) } }
    val previousPage: () -> Unit = {
        val previous = layouts?.getOrNull((spreadStart - columns).coerceAtLeast(0))
        if (!scrolling && spreadStart > 0 && previous != null) onNavigatePosition(previous.position(chapterIndex))
        else if (chapterIndex > 0) onPrevious()
    }
    val nextPage: () -> Unit = {
        val next = layouts?.getOrNull(spreadStart + columns)
        if (!scrolling && next != null) onNavigatePosition(next.position(chapterIndex))
        else if (chapterIndex < book.chapters.lastIndex) onNext()
    }
    val previousEnabled = trackProgress && (scrolling || pageSettled) && (chapterIndex > 0 || !scrolling && spreadStart > 0)
    val nextEnabled = trackProgress && (if (scrolling) chapterIndex < book.chapters.lastIndex else
        pageSettled && pageTotal > 0 && (spreadStart + columns < pageTotal || chapterIndex < book.chapters.lastIndex))
    val tap: (Float) -> Unit = { fraction ->
        if (trackProgress) {
            if (!scrolling && settings.tapTurn && fraction < .30f) { if (previousEnabled) previousPage() }
            else if (!scrolling && settings.tapTurn && fraction > .70f) { if (nextEnabled) nextPage() }
            else onToggleControls()
        }
    }
    val latestTap by rememberUpdatedState(tap)
    val chrome = !showPageButtons
    val chromeScale = density.fontScale.coerceAtLeast(1f)
    val headingHeight = 38.dp * chromeScale
    val footerHeight = 26.dp * chromeScale
    val paperTop = if (chrome) 6.dp else 14.dp
    val paperBottom = if (chrome) 4.dp else 14.dp
    var bodyCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val renderedSlices = remember(book.id, chapterIndex, settings.mode) {
        mutableStateMapOf<ReadRenderedSliceKey, ReadRenderedSlice>()
    }
    val handleLongPressSelection: (ReadParagraphSelection) -> Unit = { built ->
        if (onInlineSelectionChange != null) onInlineSelectionChange(built)
        else onSelect(built)
    }
    Column(modifier.fillMaxWidth().testTag("read-page")) {
        if (chrome && scrolling) ReadPageHeading(chapter.title, trackProgress, onBackToShelf)
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(horizontal = if (chrome) 0.dp else 4.dp)
            .testTag("read-body").clipToBounds()
            .onGloballyPositioned { bodyCoordinates = it }
            .pointerInput(Unit) {
                detectTapGestures(onTap = { latestTap(it.x / size.width) })
            }) {
            if (scrolling) {
                val state = rememberLazyListState(initialFirstVisibleItemIndex = paragraphIndex)
                var initialLayout by remember(chapterIndex) { mutableStateOf(true) }
                LaunchedEffect(book.id, chapterIndex) {
                    if (progress.offset > 0 && !chapter.images.containsKey(paragraphIndex)) {
                        val width = with(density) { (maxWidth - 32.dp).roundToPx() }.coerceAtLeast(1)
                        val result = measurer.measure(chapter.paragraphs[paragraphIndex], bodyStyle,
                            constraints = androidx.compose.ui.unit.Constraints(maxWidth = width))
                        val offset = progress.offset.coerceIn(0, chapter.paragraphs[paragraphIndex].lastIndex)
                        state.scrollToItem(paragraphIndex, result.getLineTop(result.getLineForOffset(offset)).roundToInt())
                    }
                    initialLayout = false
                }
                val lineOffsets = remember(book.id, chapterIndex) { mutableMapOf<Int, androidx.compose.ui.text.TextLayoutResult>() }
                LaunchedEffect(book.id, chapterIndex, trackProgress, initialLayout) {
                    if (trackProgress && !initialLayout) snapshotFlow {
                        val paragraph = state.firstVisibleItemIndex.coerceIn(chapter.paragraphs.indices)
                        val layout = lineOffsets[paragraph]
                        val offset = layout?.let {
                            val line = it.getLineForVerticalPosition(state.firstVisibleItemScrollOffset.toFloat())
                            it.getLineStart(line)
                        } ?: 0
                        ReadProgress(chapterIndex, paragraph, offset)
                    }.distinctUntilChanged().debounce(250).collect { latestPosition(it) }
                }
                Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxSize()) {
                    LazyColumn(Modifier.fillMaxSize().testTag("read-scroll"), state = state, userScrollEnabled = trackProgress,
                        contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(settings.paragraphSpacing.dp)) {
                        itemsIndexed(chapter.paragraphs) { index, text ->
                            val imageId = chapter.images[index]
                            if (imageId != null) ReadBookImage(book.images[imageId], Modifier.fillMaxWidth().heightIn(min = 130.dp, max = 320.dp))
                            else ReadParagraphText(text, annotations.filter { it.chapter == chapterIndex && it.paragraph == index },
                                0, text.length, bodyStyle, Modifier.fillMaxWidth().testTag("read-paragraph-$index"),
                                enabled = trackProgress, onLayout = { lineOffsets[index] = it },
                                onSliceBounds = { measured, coords ->
                                    renderedSlices[ReadRenderedSliceKey(index, 0)] =
                                        ReadRenderedSlice(index, 0, text.length, measured, coords)
                                },
                                onSliceDisposed = { renderedSlices.remove(ReadRenderedSliceKey(index, 0)) },
                                onTap = { latestTap(it) },
                                onSelect = { from, to ->
                                    handleLongPressSelection(buildScrollReadSelection(book.id, chapterIndex, chapter, index, from, to))
                                })

                        }
                    }
                }
            } else {
                val count = if (settings.mode == "spread" && maxWidth >= 680.dp) 2 else 1
                SideEffect { columns = count }
                val pageWidth = ((maxWidth - if (count == 2) 16.dp else 0.dp) / count).coerceAtMost(560.dp)
                val width = with(density) { (pageWidth - if (chrome) 40.dp else 32.dp).roundToPx() }.coerceAtLeast(1)
                val height = with(density) {
                    maxHeight.roundToPx() - paperTop.roundToPx() - paperBottom.roundToPx() -
                        if (chrome) paperTopInset.roundToPx() + paperBottomInset.roundToPx() +
                            headingHeight.roundToPx() + footerHeight.roundToPx() else 0
                }.coerceAtLeast(1)
                val gap = with(density) { settings.paragraphSpacing.dp.roundToPx() }
                val imageHeight = minOf(height, (width * .85f).roundToInt())
                val adjacentLayouts = remember(book.id, settings, width, height, count) {
                    mutableStateMapOf<Int, List<ReadLayoutPage>>()
                }
                LaunchedEffect(chapter, settings, bodyStyle, width, height, gap) {
                    layouts = null
                    latestViewport(null)
                    layouts = adjacentLayouts[chapterIndex] ?: withContext(Dispatchers.Default) {
                        paginateReadChapter(chapter, measurer, bodyStyle, width, height, gap, imageHeight)
                    }
                    adjacentLayouts[chapterIndex] = checkNotNull(layouts)
                    adjacentLayouts.keys.filter { kotlin.math.abs(it - chapterIndex) > 1 }.forEach { adjacentLayouts.remove(it) }
                }
                val ready = layouts
                val frame = ready?.takeIf { it.isNotEmpty() }?.let {
                    ReadTurnFrame(chapterIndex, chapter, it, spreadStart, count, pageWidth,
                        with(density) { imageHeight.toDp() }, bodyStyle, settings.paragraphSpacing, height)
                }
                LaunchedEffect(frame, settings.pageTurn) {
                    if (frame == null || settings.pageTurn != "curl") return@LaunchedEffect
                    val targets = buildList {
                        if (spreadStart == 0 && chapterIndex > 0) add(chapterIndex - 1)
                        if (spreadStart + count >= frame.pages.size && chapterIndex < book.chapters.lastIndex) add(chapterIndex + 1)
                    }
                    targets.filterNot { adjacentLayouts.containsKey(it) }.forEach { index ->
                        adjacentLayouts[index] = withContext(Dispatchers.Default) {
                            paginateReadChapter(book.chapters[index], measurer, bodyStyle, width, height, gap, imageHeight)
                        }
                    }
                }
                ReadTurnStage(frame, settings.pageTurn, trackProgress, previousPage, nextPage,
                    onSettled = {
                        settledFrame = it
                        // Revoke the readable range in the gesture callback itself. Waiting for
                        // recomposition leaves a stale viewport during the first dragged frame.
                        if (it == null) latestViewport(null)
                    }, neighbor = { direction ->
                        frame?.let { source ->
                            val target = source.start + direction * source.columns
                            if (target in source.pages.indices) source.copy(start = target)
                            else {
                                val index = chapterIndex + direction
                                adjacentLayouts[index]?.takeIf { it.isNotEmpty() }?.let { pages ->
                                    source.copy(chapterIndex = index, chapter = book.chapters[index], pages = pages,
                                        start = if (direction > 0) 0 else pages.lastIndex / count * count)
                                }
                            }
                        }
                    }) { rendered, interactive ->
                    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
                    if (chrome) {
                        Spacer(Modifier.height(paperTopInset))
                        ReadPageHeading(rendered.chapter.title, interactive, onBackToShelf)
                    }
                    Row(Modifier.weight(1f).fillMaxWidth().testTag(if (rendered.columns == 2) "read-spread" else "read-single-page"),
                    horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally)) {
                    repeat(rendered.columns) { column ->
                        val page = rendered.pages.getOrNull(rendered.start + column)
                        val visibleFragments = (0 until rendered.columns).mapNotNull { col ->
                            rendered.pages.getOrNull(rendered.start + col)
                        }.flatMap { it.fragments }
                        Surface(color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.width(rendered.pageWidth).fillMaxHeight().testTag("read-paper-$column")) {
                            Column(Modifier.fillMaxSize().padding(start = if (chrome) 20.dp else 16.dp,
                                end = if (chrome) 20.dp else 16.dp, top = paperTop, bottom = paperBottom)
                                .clipToBounds(), verticalArrangement = Arrangement.spacedBy(rendered.paragraphSpacing.dp)) {
                                page?.fragments?.forEach { fragment ->
                                    val source = rendered.chapter.paragraphs[fragment.paragraph]
                                    if (fragment.image) ReadBookImage(book.images[rendered.chapter.images[fragment.paragraph]],
                                        Modifier.fillMaxWidth().height(rendered.imageHeight))
                                    else {
                                        val end = source.substring(fragment.start, fragment.end).trimEnd('\n', '\r').length + fragment.start
                                        ReadParagraphText(source, annotations.filter {
                                            it.chapter == rendered.chapterIndex && it.paragraph == fragment.paragraph
                                        }, fragment.start, end, rendered.style,
                                            Modifier.fillMaxWidth().testTag("read-paragraph-${fragment.paragraph}"),
                                            enabled = interactive,
                                            onSliceBounds = { measured, coords ->
                                                if (rendered.chapterIndex == chapterIndex) {
                                                    renderedSlices[ReadRenderedSliceKey(fragment.paragraph, fragment.start)] =
                                                        ReadRenderedSlice(fragment.paragraph, fragment.start, end, measured, coords)
                                                }
                                            },
                                            onSliceDisposed = {
                                                if (rendered.chapterIndex == chapterIndex) {
                                                    renderedSlices.remove(ReadRenderedSliceKey(fragment.paragraph, fragment.start))
                                                }
                                            },
                                            onTap = { latestTap(it) }, onSelect = { from, to ->
                                                handleLongPressSelection(buildPagedReadSelection(
                                                    bookId = book.id,
                                                    chapterIndex = rendered.chapterIndex,
                                                    chapter = rendered.chapter,
                                                    visibleFragments = visibleFragments,
                                                    tappedFragment = fragment,
                                                    from = from,
                                                    to = to,
                                                ))
                                            })

                                    }
                                }
                            }
                        }
                    }
                    }
                    if (chrome) ReadPaperFooter(
                        if (rendered.columns == 2) "${rendered.start + 1}–${minOf(rendered.start + 2, rendered.pages.size)} / ${rendered.pages.size} 页"
                        else "${rendered.start + 1} / ${rendered.pages.size} 页",
                        interactive, previousEnabled, nextEnabled, previousPage, nextPage, onToggleControls)
                    if (chrome) Spacer(Modifier.height(paperBottomInset))
                }
                }
            }
            if (settings.readingRuler) ReadRuler()
            if (inlineSelection != null && onInlineSelectionChange != null) {
                ReadInlineSelectionOverlay(
                    selection = inlineSelection,
                    annotations = annotations,
                    slices = renderedSlices,
                    bodyCoordinates = bodyCoordinates,
                    onSelectionChange = onInlineSelectionChange,
                    onHighlight = onInlineHighlight,
                    onRemoveHighlight = onInlineRemoveHighlight,
                    onAnnotate = onInlineAnnotate,
                    onShare = onInlineShare,
                    onCopy = onInlineCopy,
                    modifier = Modifier.matchParentSize(),
                )
            }
        }
        if (showPageButtons || scrolling) Box(Modifier.fillMaxWidth().height((if (showPageButtons) 68.dp else 32.dp) * density.fontScale.coerceAtLeast(1f))) {
            if (!showPageButtons) {
                var time by remember { mutableStateOf(java.time.LocalTime.now()) }
                LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(30_000); time = java.time.LocalTime.now() } }
                Text(time.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm")), fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.CenterStart).padding(start = 20.dp))
            }
            Text(if (scrolling) "${chapterIndex + 1} / ${book.chapters.size} 章" else if (pageTotal == 0) "排版中" else
                if (columns == 2) "${spreadStart + 1}–${minOf(spreadStart + 2, pageTotal)} / $pageTotal 页" else "${pageIndex + 1} / $pageTotal 页",
                fontFamily = GongduSans, fontSize = 12.sp, lineHeight = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(if (showPageButtons) Alignment.BottomCenter else Alignment.CenterEnd)
                    .padding(horizontal = 20.dp, vertical = 3.dp).testTag("read-page-number")
                    .semantics {
                        customActions = buildList {
                            add(CustomAccessibilityAction("阅读工具") { onToggleControls(); true })
                            if (previousEnabled) add(CustomAccessibilityAction(if (scrolling) "上一章" else "上一页") { previousPage(); true })
                            if (nextEnabled) add(CustomAccessibilityAction(if (scrolling) "下一章" else "下一页") { nextPage(); true })
                        }
                    })
            // Small arrows give keyboard and switch users a direct alternative to gestures.
            if (showPageButtons) {
            IconButton(onClick = previousPage, enabled = previousEnabled,
                modifier = Modifier.align(Alignment.TopStart)) {
                Icon(HugeIcons.ArrowLeft01, if (scrolling) "上一章" else "上一页", Modifier.size(15.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .65f))
            }
            IconButton(onClick = nextPage, enabled = nextEnabled,
                modifier = Modifier.align(Alignment.TopStart).padding(start = 48.dp)) {
                Icon(HugeIcons.ArrowRight01, if (scrolling) "下一章" else "下一页", Modifier.size(15.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .65f))
            }
            }
        }
    }
}

@Composable
private fun ReadPageHeading(title: String, enabled: Boolean, onBack: () -> Unit) {
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    Box(Modifier.fillMaxWidth().height(38.dp * fontScale).padding(horizontal = 20.dp),
        contentAlignment = Alignment.CenterStart) {
        Text("‹  $title", fontFamily = GongduSans, fontSize = 13.sp, maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxSize().wrapContentHeight()
                .clickable(enabled = enabled, onClick = onBack)
                .semantics { contentDescription = "返回书架" })
    }
}

@Composable
private fun ReadPaperFooter(label: String, interactive: Boolean, previousEnabled: Boolean, nextEnabled: Boolean,
    previous: () -> Unit, next: () -> Unit, tools: () -> Unit) {
    var time by remember { mutableStateOf(java.time.LocalTime.now()) }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(30_000); time = java.time.LocalTime.now() } }
    Row(Modifier.fillMaxWidth().height(26.dp * LocalDensity.current.fontScale.coerceAtLeast(1f))
        .padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(time.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm")), fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(label, fontFamily = GongduSans, fontSize = 12.sp, lineHeight = 16.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag("read-page-number").semantics {
                if (interactive) customActions = buildList {
                    add(CustomAccessibilityAction("阅读工具") { tools(); true })
                    if (previousEnabled) add(CustomAccessibilityAction("上一页") { previous(); true })
                    if (nextEnabled) add(CustomAccessibilityAction("下一页") { next(); true })
                }
            })
    }
}

@Composable
private fun ReadParagraphText(
    source: String, annotations: List<ReadAnnotation>, start: Int, end: Int, style: TextStyle,
    modifier: Modifier, enabled: Boolean = true, onLayout: (TextLayoutResult) -> Unit = {},
    onSliceBounds: ((TextLayoutResult, LayoutCoordinates) -> Unit)? = null,
    onSliceDisposed: (() -> Unit)? = null,
    onTap: (Float) -> Unit, onSelect: (Int, Int) -> Unit,
) {
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val sliceReporter by rememberUpdatedState(onSliceBounds)
    val sliceDisposer by rememberUpdatedState(onSliceDisposed)
    DisposableEffect(start, end) {
        onDispose { sliceDisposer?.invoke() }
    }
    val valid = annotations.filter { it.start >= 0 && it.end <= source.length && it.start < it.end &&
        source.substring(it.start, it.end) == it.quote && it.end > start && it.start < end }
    val tap by rememberUpdatedState(onTap)
    val select by rememberUpdatedState(onSelect)
    Text(source.substring(start, end), style = if (start == 0) style else style.copy(textIndent = TextIndent.None),
        color = LocalReadPalette.current.body,
        onTextLayout = {
            layout = it
            onLayout(it)
            coords?.takeIf { c -> c.isAttached }?.let { c -> sliceReporter?.invoke(it, c) }
        },
        modifier = modifier
            .onGloballyPositioned {
                coords = it
                layout?.let { measured -> sliceReporter?.invoke(measured, it) }
            }
            .drawBehind {
            val measured = layout ?: return@drawBehind
            valid.forEach { note ->
                val from = maxOf(note.start, start) - start
                val to = minOf(note.end, end) - start
                val tint = when {
                    note.author == "assistant" -> Color(0xFFA7B8D6)
                    note.note.isBlank() && note.replies.isEmpty() -> Color(0xFFE3C89E)
                    else -> Color(0xFFDFACC0)
                }
                if (from < to) {
                    val firstLine = measured.getLineForOffset(from)
                    val lastLine = measured.getLineForOffset(to - 1)
                    for (line in firstLine..lastLine) {
                        val a = maxOf(from, measured.getLineStart(line))
                        val b = minOf(to, measured.getLineEnd(line, visibleEnd = true))
                        if (a < b) {
                            val first = measured.getBoundingBox(a)
                            val last = measured.getBoundingBox(b - 1)
                            val top = first.top + first.height * .57f
                            drawRoundRect(tint.copy(alpha = .45f), Offset(minOf(first.left, last.left), top),
                                androidx.compose.ui.geometry.Size(kotlin.math.abs(last.right - first.left).coerceAtLeast(2f),
                                    first.height * .34f), CornerRadius(3.dp.toPx()))
                            if (line == firstLine && note.start >= start)
                                drawCircle(tint, 2.5.dp.toPx(), Offset(first.left, top))
                        }
                    }
                }
            }
        }.pointerInput(enabled, start, end, source) {
            if (enabled && end > start) detectTapGestures(onTap = { tap(it.x / size.width) }, onLongPress = { point ->
                val measured = layout ?: return@detectTapGestures
                val offset = measured.getOffsetForPosition(point).coerceIn(0, end - start - 1)
                val word = measured.getWordBoundary(offset)
                if (word.collapsed) select(start, end) else select(start + word.min, start + word.max)
            })
        }.semantics {
            if (enabled) onLongClick("留下页边话") { select(start, end); true }
        })
}

@Composable
private fun BoxWithConstraintsScope.ReadRuler() {
    val density = LocalDensity.current
    val limit = with(density) { (maxHeight - 44.dp).roundToPx() }.coerceAtLeast(0).toFloat()
    var y by remember { mutableFloatStateOf(limit * .35f) }
    val step = with(density) { 24.dp.toPx() }
    Box(Modifier.offset { IntOffset(0, y.coerceIn(0f, limit).roundToInt()) }.fillMaxWidth().height(44.dp)
        .background(MaterialTheme.colorScheme.primary.copy(alpha = .10f))
        .draggable(rememberDraggableState { y = (y + it).coerceIn(0f, limit) }, Orientation.Vertical)
        .semantics {
            contentDescription = "阅读尺，可上下拖动"
            customActions = listOf(CustomAccessibilityAction("上移阅读尺") { y = (y - step).coerceIn(0f, limit); true },
                CustomAccessibilityAction("下移阅读尺") { y = (y + step).coerceIn(0f, limit); true })
        }.testTag("read-ruler"))
}

private data class ReadRenderedSliceKey(val paragraph: Int, val sourceStart: Int)

private data class ReadRenderedSlice(
    val paragraph: Int,
    val sourceStart: Int,
    val sourceEnd: Int,
    val layout: TextLayoutResult,
    val coordinates: LayoutCoordinates,
)

private data class ReadPositionedSegment(
    val segment: ReadSelectionSegment,
    val slice: ReadRenderedSlice,
    val topLeftInBody: Offset,
    val boundsInBody: Rect,
)

/** Updates an on-page selection range, allowing handles to cross smoothly without collapsing to empty. */
internal fun moveInlineReadSelectionHandle(
    text: String,
    start: Int,
    end: Int,
    movingStart: Boolean,
    rawOffset: Int,
): Pair<TextRange, Boolean> {
    if (text.isEmpty()) return TextRange.Zero to movingStart
    val curStart = minOf(start, end).coerceIn(0, text.length)
    val curEnd = maxOf(start, end).coerceIn(curStart, text.length)
    var next = rawOffset.coerceIn(0, text.length)
    if (next in 1 until text.length && text[next].isLowSurrogate() && text[next - 1].isHighSurrogate()) {
        next += if (movingStart) -1 else 1
    }
    return if (movingStart) {
        when {
            next < curEnd -> TextRange(next, curEnd) to true
            next > curEnd -> TextRange(curEnd, next) to false
            else -> TextRange(curStart, curEnd) to true
        }
    } else {
        when {
            next > curStart -> TextRange(curStart, next) to false
            next < curStart -> TextRange(next, curStart) to true
            else -> TextRange(curStart, curEnd) to false
        }
    }
}

/** Picks the rendered paragraph slice closest to a dragged finger, handling inter-paragraph gaps and 2-column spreads. */
internal fun pickClosestSliceIndex(point: Offset, bounds: List<Rect>): Int {
    if (bounds.isEmpty()) return -1
    bounds.indexOfFirst { it.contains(point) }.takeIf { it >= 0 }?.let { return it }
    var bestIndex = 0
    var bestScore = Float.POSITIVE_INFINITY
    bounds.forEachIndexed { index, rect ->
        val dx = when {
            point.x < rect.left -> rect.left - point.x
            point.x > rect.right -> point.x - rect.right
            else -> 0f
        }
        val dy = when {
            point.y < rect.top -> rect.top - point.y
            point.y > rect.bottom -> point.y - rect.bottom
            else -> 0f
        }
        // Weight horizontal distance slightly heavier so spread mode stays in the user's column.
        val score = dx * 1.8f + dy
        if (score < bestScore) {
            bestScore = score
            bestIndex = index
        }
    }
    return bestIndex
}

/** Finds human annotations in the current chapter overlapping the active inline selection. */
internal fun findOverlappingReadHighlights(
    selection: ReadParagraphSelection,
    annotations: List<ReadAnnotation>,
): List<ReadAnnotation> {
    val resolved = selection.resolveRange(selection.selectionStart, selection.selectionEnd) ?: return emptyList()
    val matched = linkedMapOf<String, ReadAnnotation>()
    resolved.pieces.forEach { piece ->
        annotations.forEach { ann ->
            if (ann.author == "human" &&
                ann.chapter == selection.chapter &&
                ann.paragraph == piece.paragraph &&
                ann.start < piece.end &&
                ann.end > piece.start
            ) {
                matched[ann.id] = ann
            }
        }
    }
    return matched.values.toList()
}

@Composable
private fun ReadInlineSelectionOverlay(
    selection: ReadParagraphSelection,
    annotations: List<ReadAnnotation>,
    slices: Map<ReadRenderedSliceKey, ReadRenderedSlice>,
    bodyCoordinates: LayoutCoordinates?,
    onSelectionChange: (ReadParagraphSelection?) -> Unit,
    onHighlight: ((ReadParagraphSelection) -> Unit)?,
    onRemoveHighlight: ((ReadParagraphSelection, List<ReadAnnotation>) -> Unit)?,
    onAnnotate: ((ReadParagraphSelection) -> Unit)?,
    onShare: ((ReadParagraphSelection) -> Unit)?,
    onCopy: ((String) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val accent = readSettingColors().ink
    val dark = MaterialTheme.colorScheme.surface.luminance() < .5f
    val currentSelection by rememberUpdatedState(selection)
    val latestOnChange by rememberUpdatedState(onSelectionChange)
    var draggingHandle by remember { mutableStateOf(false) }
    var bodySizePx by remember { mutableStateOf(IntSize.Zero) }
    var toolbarSizePx by remember { mutableStateOf(IntSize.Zero) }

    val positioned = remember(selection, slices.toMap(), bodyCoordinates) {
        val body = bodyCoordinates?.takeIf { it.isAttached } ?: return@remember emptyList()
        selection.segments.mapNotNull { seg ->
            val slice = slices[ReadRenderedSliceKey(seg.paragraph, seg.sourceStart)]
                ?.takeIf { it.coordinates.isAttached }
                ?: return@mapNotNull null
            val topLeft = runCatching { body.localPositionOf(slice.coordinates, Offset.Zero) }.getOrNull()
                ?: return@mapNotNull null
            val rect = Rect(
                left = topLeft.x,
                top = topLeft.y,
                right = topLeft.x + slice.layout.size.width.toFloat(),
                bottom = topLeft.y + slice.layout.size.height.toFloat(),
            )
            ReadPositionedSegment(seg, slice, topLeft, rect)
        }
    }

    val selStart = minOf(selection.selectionStart, selection.selectionEnd).coerceIn(0, selection.selectionText.length)
    val selEnd = maxOf(selection.selectionStart, selection.selectionEnd).coerceIn(selStart, selection.selectionText.length)
    val overlappingHighlights = remember(selection, selStart, selEnd, annotations) {
        findOverlappingReadHighlights(selection, annotations)
    }

    fun cursorRectForDisplayOffset(displayOffset: Int, isEnd: Boolean): Rect? {
        if (positioned.isEmpty()) return null
        val target = if (isEnd) {
            positioned.lastOrNull { displayOffset in (it.segment.displayStart + 1)..it.segment.displayEnd }
                ?: positioned.firstOrNull { displayOffset in it.segment.displayStart..it.segment.displayEnd }
        } else {
            positioned.firstOrNull { displayOffset in it.segment.displayStart until it.segment.displayEnd }
                ?: positioned.firstOrNull { displayOffset in it.segment.displayStart..it.segment.displayEnd }
        } ?: return null
        val localLen = (target.segment.displayEnd - target.segment.displayStart).coerceAtLeast(0)
        val localOffset = (displayOffset - target.segment.displayStart).coerceIn(0, localLen)
        val localRect = target.slice.layout.getCursorRect(localOffset)
        return localRect.translate(target.topLeftInBody)
    }

    val startCursor = cursorRectForDisplayOffset(selStart, isEnd = false)
    val endCursor = cursorRectForDisplayOffset(selEnd, isEnd = true)
    val handleStemPx = with(density) { 8.dp.toPx() }
    val handleRadiusPx = with(density) { 8.dp.toPx() }
    val handleTouchRadiusPx = with(density) { 36.dp.toPx() }
    val startHandleCenter = startCursor?.let { Offset(it.left, it.top - handleStemPx) }
    val endHandleCenter = endCursor?.let { Offset(it.left, it.bottom + handleStemPx) }
    val pillMarginPx = with(density) { 12.dp.toPx() }
    val verticalGapPx = with(density) { 22.dp.toPx() }
    val fallbackWidth = with(density) { 248.dp.roundToPx() }
    val fallbackHeight = with(density) { 44.dp.roundToPx() }
    val barW = toolbarSizePx.width.takeIf { it > 0 } ?: fallbackWidth
    val barH = toolbarSizePx.height.takeIf { it > 0 } ?: fallbackHeight
    val anchorX = when {
        startCursor != null && endCursor != null -> (startCursor.left + endCursor.left) / 2f
        startCursor != null -> startCursor.left
        else -> bodySizePx.width / 2f
    }
    val minX = pillMarginPx
    val maxX = (bodySizePx.width - barW - pillMarginPx).coerceAtLeast(minX)
    val pillX = (anchorX - barW / 2f).coerceIn(minX, maxX)
    val topLimit = with(density) { 10.dp.toPx() }
    val bottomLimit = (bodySizePx.height - barH - with(density) { 12.dp.toPx() }).coerceAtLeast(topLimit)
    val preferredAbove = startCursor?.let { it.top - verticalGapPx - barH }
    val preferredBelow = endCursor?.let { it.bottom + verticalGapPx }
    val pillY = when {
        preferredAbove != null && preferredAbove >= topLimit -> preferredAbove
        preferredBelow != null && preferredBelow <= bottomLimit -> preferredBelow
        else -> (bodySizePx.height / 2f - barH / 2f).coerceIn(topLimit, bottomLimit)
    }
    val toolbarHitPaddingPx = with(density) { 4.dp.toPx() }
    val toolbarBounds = if (!draggingHandle) {
        Rect(
            left = pillX - toolbarHitPaddingPx,
            top = pillY - toolbarHitPaddingPx,
            right = pillX + barW + toolbarHitPaddingPx,
            bottom = pillY + barH + toolbarHitPaddingPx,
        )
    } else {
        Rect.Zero
    }
    val latestPositioned by rememberUpdatedState(positioned)
    val latestStartHandle by rememberUpdatedState(startHandleCenter)
    val latestEndHandle by rememberUpdatedState(endHandleCenter)
    val latestToolbarBounds by rememberUpdatedState(toolbarBounds)

    Box(
        modifier = modifier
            .testTag("read-inline-selection-overlay")
            .onSizeChanged { bodySizePx = it }
            .semantics {
                textSelectionRange = TextRange(selStart, selEnd)
                setSelection { from, to, _ ->
                    val text = currentSelection.selectionText
                    if (from < 0 || to > text.length || from >= to) false else {
                        latestOnChange(currentSelection.copy(selectionStart = from, selectionEnd = to))
                        true
                    }
                }
            }
            .pointerInput(selection.bookId, selection.chapter) {
                val touchSlop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(pass = PointerEventPass.Initial)
                    val a = latestStartHandle
                    val b = latestEndHandle
                    val da = a?.let { (down.position - it).getDistance() } ?: Float.POSITIVE_INFINITY
                    val db = b?.let { (down.position - it).getDistance() } ?: Float.POSITIVE_INFINITY
                    if (minOf(da, db) <= handleTouchRadiusPx) {
                        down.consume()
                        var movingStart = da <= db
                        draggingHandle = true
                        try {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val pointer = event.changes.firstOrNull { it.id == down.id } ?: break
                                pointer.consume()
                                if (!pointer.pressed) break
                                val items = latestPositioned
                                if (items.isEmpty()) continue
                                val probe = if (movingStart) {
                                    pointer.position + Offset(0f, handleStemPx)
                                } else {
                                    pointer.position - Offset(0f, handleStemPx)
                                }
                                val sliceIdx = pickClosestSliceIndex(probe, items.map { it.boundsInBody })
                                if (sliceIdx !in items.indices) continue
                                val target = items[sliceIdx]
                                val localPoint = probe - target.topLeftInBody
                                val localOffset = target.slice.layout.getOffsetForPosition(localPoint)
                                    .coerceIn(0, (target.segment.displayEnd - target.segment.displayStart).coerceAtLeast(0))
                                val displayOffset = target.segment.displayStart + localOffset
                                val cur = currentSelection
                                val (nextRange, nextMovingStart) = moveInlineReadSelectionHandle(
                                    text = cur.selectionText,
                                    start = cur.selectionStart,
                                    end = cur.selectionEnd,
                                    movingStart = movingStart,
                                    rawOffset = displayOffset,
                                )
                                movingStart = nextMovingStart
                                if (nextRange.start != cur.selectionStart || nextRange.end != cur.selectionEnd) {
                                    latestOnChange(cur.copy(selectionStart = nextRange.start, selectionEnd = nextRange.end))
                                }
                            }
                        } finally {
                            draggingHandle = false
                        }
                    } else if (latestToolbarBounds.contains(down.position)) {
                        // Let the floating action bar handle clicks normally.
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Final)
                            val pointer = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!pointer.pressed) break
                        }
                    } else {
                        // Tap anywhere outside handles & floating pill dismisses selection cleanly without triggering page turns.
                        down.consume()
                        val startPos = down.position
                        var moved = false
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val pointer = event.changes.firstOrNull { it.id == down.id } ?: break
                            pointer.consume()
                            if ((pointer.position - startPos).getDistance() > touchSlop) moved = true
                            if (!pointer.pressed) {
                                if (!moved) {
                                    latestOnChange(null)
                                }
                                break
                            }
                        }
                    }
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            positioned.forEach { item ->
                val overlapStart = maxOf(selStart, item.segment.displayStart)
                val overlapEnd = minOf(selEnd, item.segment.displayEnd)
                if (overlapStart < overlapEnd) {
                    val localStart = overlapStart - item.segment.displayStart
                    val localEnd = overlapEnd - item.segment.displayStart
                    val path = item.slice.layout.getPathForRange(localStart, localEnd)
                    path.translate(item.topLeftInBody)
                    drawPath(path, accent.copy(alpha = if (dark) .32f else .22f))
                }
            }
            val barWidth = 2.dp.toPx()
            startCursor?.let { rect ->
                drawLine(accent, Offset(rect.left, rect.top), Offset(rect.left, rect.bottom), barWidth)
                val center = Offset(rect.left, rect.top - handleStemPx)
                drawCircle(accent, handleRadiusPx, center)
                drawCircle(Color.White.copy(alpha = .82f), 2.8.dp.toPx(), center)
            }
            endCursor?.let { rect ->
                drawLine(accent, Offset(rect.left, rect.top), Offset(rect.left, rect.bottom), barWidth)
                val center = Offset(rect.left, rect.bottom + handleStemPx)
                drawCircle(accent, handleRadiusPx, center)
                drawCircle(Color.White.copy(alpha = .82f), 2.8.dp.toPx(), center)
            }
        }

        if (!draggingHandle) {
            val pillShape = RoundedCornerShape(999.dp)
            val pillBg = if (dark) Color(0xFF33302C) else Color(0xFF2B2621)
            val pillInk = if (dark) Color(0xFFF3ECE1) else Color(0xFFFFFCF6)
            val selectedText = selection.selectionText.substring(selStart, selEnd)
            val valid = selectedText.isNotBlank()

            Row(
                modifier = Modifier
                    .offset { IntOffset(pillX.roundToInt(), pillY.roundToInt()) }
                    .onSizeChanged { toolbarSizePx = it }
                    .dropShadow(pillShape, Shadow(12.dp, Color.Black.copy(alpha = .24f), offset = DpOffset(0.dp, 4.dp)))
                    .clip(pillShape)
                    .background(pillBg, pillShape)
                    .border(.75.dp, Color.White.copy(alpha = if (dark) .18f else .14f), pillShape)
                    .padding(horizontal = 6.dp, vertical = 4.dp)
                    .testTag("read-inline-action-bar"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (overlappingHighlights.isNotEmpty() && onRemoveHighlight != null) {
                    ReadInlineActionChip("取消划线", pillInk, enabled = valid, tag = "read-inline-action-unhighlight") {
                        onRemoveHighlight(selection, overlappingHighlights)
                    }
                } else if (onHighlight != null) {
                    ReadInlineActionChip("划线", pillInk, enabled = valid, tag = "read-inline-action-highlight") {
                        onHighlight(selection)
                    }
                }
                if (onAnnotate != null) {
                    ReadInlineActionChip("批注", pillInk, enabled = valid, tag = "read-inline-action-annotate") {
                        onAnnotate(selection)
                    }
                }
                if (onShare != null) {
                    ReadInlineActionChip("和助手聊", pillInk, enabled = valid, tag = "read-inline-action-share") {
                        onShare(selection)
                    }
                }
                if (onCopy != null) {
                    ReadInlineActionChip("复制", pillInk, enabled = valid, tag = "read-inline-action-copy") {
                        onCopy(selectedText)
                    }
                }
            }
        }
    }
}

@Composable
private fun ReadInlineActionChip(
    label: String,
    ink: Color,
    enabled: Boolean,
    tag: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 7.dp)
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = if (enabled) ink else ink.copy(alpha = .42f),
            maxLines = 1,
        )
    }
}
