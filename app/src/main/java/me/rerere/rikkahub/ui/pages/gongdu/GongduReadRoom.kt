package me.rerere.rikkahub.ui.pages.gongdu

import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.rememberHazeState
import dev.chrisbanes.haze.materials.HazeMaterials
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.unit.DpOffset
import android.os.Build
import android.os.SystemClock
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import me.rerere.rikkahub.ui.theme.AlertDialog
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.*
import androidx.compose.ui.graphics.Brush
import me.rerere.rikkahub.data.datastore.SettingsStore
import org.koin.compose.getKoin
import me.rerere.rikkahub.data.reading.*
import me.rerere.rikkahub.data.repository.ConversationRepository
import org.koin.compose.koinInject
import kotlin.uuid.Uuid

private class ReadInteractionClock(var lastInteractionAt: Long)

/** A local bookshelf and an explicitly shared reading session for the current conversation. */
@Composable
fun GongduReadRoom(conversationId: String, onNavigateBack: () -> Unit, onShare: (String) -> Unit, initialBookId: String? = null) {
    key(conversationId) { ReadRoom(conversationId, onNavigateBack, onShare, initialBookId) }
}

@Composable
private fun ReadRoom(conversationId: String, onNavigateBack: () -> Unit, onShare: (String) -> Unit, initialBookId: String?) {
    val repo = koinInject<ReadRepository>()
    val conversations = koinInject<ConversationRepository>()
    val library by repo.library.collectAsStateWithLifecycle()
    val currentBook by repo.currentBook.collectAsStateWithLifecycle()
    val progress by repo.progress.collectAsStateWithLifecycle()
    val annotations by repo.annotations.collectAsStateWithLifecycle()
    val settings by repo.settings.collectAsStateWithLifecycle()
    val session by repo.session.collectAsStateWithLifecycle()
    val studyAuthVersion by repo.studyAuthVersion.collectAsStateWithLifecycle()
    val loadError by repo.error.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val koin = getKoin()
    val settingsStore = remember(koin) { koin.getOrNull<SettingsStore>() }
    val appSettings = settingsStore?.settingsFlow?.collectAsStateWithLifecycle()?.value
    var managing by rememberSaveable { mutableStateOf(false) }
    var controlsVisible by remember { mutableStateOf(false) }
    var viewingBookId by rememberSaveable(conversationId) { mutableStateOf(initialBookId) }
    var assistantId by remember(conversationId) { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var feedbackError by remember { mutableStateOf(false) }
    var feedbackSerial by remember { mutableIntStateOf(0) }
    fun showFeedback(message: String, error: Boolean = false) {
        feedback = message
        feedbackError = error
        feedbackSerial++
    }
    LaunchedEffect(feedbackSerial, feedback, feedbackError) {
        if (feedback != null && !feedbackError) {
            delay(1100)
            feedback = null
        }
    }
    var panel by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<ReadBookEntry?>(null) }
    var inlineSelection by remember { mutableStateOf<ReadParagraphSelection?>(null) }
    var selection by remember { mutableStateOf<ReadParagraphSelection?>(null) }
    var selectionLocked by remember { mutableStateOf(false) }
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    var jumpSerial by remember { mutableIntStateOf(0) }
    var navigating by remember { mutableStateOf(false) }
    var progressJob by remember { mutableStateOf<Job?>(null) }
    var readingWrite by remember { mutableStateOf<Job?>(null) }
    var displayedViewport by remember { mutableStateOf<ReadViewport?>(null) }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val interaction = remember { ReadInteractionClock(SystemClock.elapsedRealtime()) }
    val book = currentBook?.takeIf { it.id == viewingBookId && it.id == session.bookId && session.conversationId == conversationId }
    val assistantName = appSettings?.assistants?.firstOrNull { it.id.toString() == assistantId }?.name?.ifBlank { "助手" } ?: "助手"
    val studyAuthorized = remember(studyAuthVersion, session, conversationId, assistantId) {
        val id = assistantId
        !id.isNullOrBlank() && repo.isStudyAuthorized(conversationId, id)
    }
    val allowReadAhead = remember(studyAuthVersion, session, conversationId, assistantId) {
        val id = assistantId
        !id.isNullOrBlank() && repo.studyAllowReadAhead(conversationId, id)
    }
    val authorized = (session.authorized && session.conversationId == conversationId && session.assistantId == assistantId) || studyAuthorized
    val ownAnnotations = annotations.filter { it.conversationId == conversationId && it.assistantId == assistantId }

    fun launchAction(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        feedback = null
        feedbackError = false
        scope.launch {
            try { block() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { showFeedback(error.message ?: "操作未完成，请重试", error = true) }
            finally { busy = false }
        }
    }
    fun leaveBook() {
        progressJob?.cancel()
        book?.let { repo.clearViewport(it.id, conversationId) }
        repo.setActive(conversationId, false, assistantId, interaction.lastInteractionAt)?.let { readingWrite = it }
        viewingBookId = null
        displayedViewport = null
        panel = null
        inlineSelection = null
        selection = null
        selectionLocked = false
    }
    fun navigate(chapter: Int, paragraph: Int = 0, offset: Int = 0, resetPage: Boolean = true) {
        if (navigating) return
        val target = book ?: return
        navigating = true
        inlineSelection = null
        displayedViewport = null
        repo.clearViewport(target.id, conversationId)
        progressJob?.cancel()
        scope.launch {
            try {
                repo.updateProgress(target.id, chapter, paragraph, conversationId, offset = offset)
                if (resetPage) jumpSerial++
            }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { showFeedback(error.message ?: "未能定位到这一段", error = true) }
            finally { navigating = false }
        }
    }
    var preview by remember(book?.id, assistantId, progress, displayedViewport, settings.mode) {
        mutableStateOf<Pair<String, String>?>(null)
    }
    fun share(
        start: Int,
        wholePage: Boolean = false,
        endParagraph: Int? = null,
        endOffset: Int? = null,
        card: () -> String,
    ) {
        try {
            feedback = null
            feedbackError = false
            val plain = card()
            val expanded = book?.let {
                contextualReadShare(
                    book = it,
                    card = plain,
                    start = start,
                    progress = progress,
                    pageMode = settings.mode != "scroll",
                    viewport = displayedViewport,
                    wholePage = wholePage,
                    endParagraph = endParagraph,
                    endOffset = endOffset,
                )
            }
            if (expanded == null) onShare(plain) else preview = plain to expanded
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) { showFeedback(error.message ?: "书摘未能带到聊天，请重试", error = true) }
    }
    fun share(target: ReadBook, chapter: Int, paragraph: Int, quote: String, note: String = "", start: Int = 0) =
        share(start) { readShareText(target, chapter, paragraph, quote, note) }
    fun saveSelectionRange(selected: ReadParagraphSelection, start: Int, end: Int, note: String, successMessage: String) {
        val id = assistantId
        if (id == null) {
            showFeedback("当前助手尚未载入，请稍后再试", error = true)
            return
        }
        val resolved = selected.resolveRange(start, end)
        if (resolved == null) {
            showFeedback("请选择有效的正文片段", error = true)
            return
        }
        launchAction {
            resolved.pieces.forEachIndexed { pieceIndex, piece ->
                repo.addAnnotation(
                    selected.bookId, conversationId, id,
                    selected.chapter, piece.paragraph, piece.start, piece.end,
                    if (pieceIndex == 0) note else "",
                )
            }
            selection = null
            inlineSelection = null
            showFeedback(successMessage)
        }
    }
    fun shareSelectionRange(selected: ReadParagraphSelection, start: Int, end: Int, note: String) {
        val selectedBook = currentBook?.takeIf { it.id == selected.bookId } ?: return
        val resolved = selected.resolveRange(start, end) ?: return
        if (resolved.startParagraph == resolved.endParagraph) {
            val source = selectedBook.chapters[selected.chapter].paragraphs[resolved.startParagraph]
            share(
                selectedBook,
                selected.chapter,
                resolved.startParagraph,
                source.substring(resolved.startOffset, resolved.endOffset),
                note,
                resolved.startOffset,
            )
        } else {
            share(
                start = resolved.startOffset,
                endParagraph = resolved.endParagraph,
                endOffset = resolved.endOffset,
            ) {
                readRangeShareText(
                    book = selectedBook,
                    chapter = selected.chapter,
                    startParagraph = resolved.startParagraph,
                    startOffset = resolved.startOffset,
                    endParagraph = resolved.endParagraph,
                    endOffset = resolved.endOffset,
                    note = note,
                )
            }
        }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) launchAction {
            val imported = repo.importBook(uri)
            showFeedback("《${imported.title}》已放入书架")
        }
    }
    LaunchedEffect(conversationId) {
        try { assistantId = conversations.getConversationById(Uuid.parse(conversationId))?.assistantId?.toString() }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) { showFeedback(error.message ?: "当前聊天未能载入，请返回后重试", error = true) }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val readingAssistant by rememberUpdatedState(assistantId)
    DisposableEffect(lifecycle, book?.id, conversationId, panel, inlineSelection, selection, deleting) {
        fun setReadingActive(active: Boolean) {
            if (active && !repo.session.value.active) interaction.lastInteractionAt = SystemClock.elapsedRealtime()
            repo.setActive(conversationId, active, readingAssistant, interaction.lastInteractionAt)
                ?.let { readingWrite = it }
        }
        fun updateActive() = setReadingActive(book != null && panel == null && inlineSelection == null && selection == null && deleting == null &&
            lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
        val observer = LifecycleEventObserver { _, _ -> updateActive() }
        lifecycle.addObserver(observer)
        updateActive()
        onDispose { lifecycle.removeObserver(observer); setReadingActive(false) }
    }
    LaunchedEffect(panel, book?.id) {
        if (panel == "contents") drawerState.open() else drawerState.close()
    }
    LaunchedEffect(drawerState) {
        snapshotFlow { drawerState.currentValue }.collect { value ->
            if (value == DrawerValue.Closed && panel == "contents") panel = null
        }
    }
    BackHandler(book != null || panel == "shelf-menu") {
        when {
            inlineSelection != null -> inlineSelection = null
            panel != null -> panel = null
            controlsVisible -> controlsVisible = false
            else -> leaveBook()
        }
    }
    val foreground by rememberUpdatedState(book != null && panel == null && inlineSelection == null && selection == null && deleting == null)
    LaunchedEffect(book?.id, conversationId, assistantId) {
        val target = book ?: return@LaunchedEffect
        val id = assistantId ?: return@LaunchedEffect
        while (true) {
            delay(30_000)
            try { repo.recordReading(target.id, conversationId, id, 30,
                foreground && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED), interaction.lastInteractionAt) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { showFeedback(error.message ?: "阅读记录未能保存", error = true) }
        }
    }

    ReadTheme(if (book == null && settings.theme !in setOf("dark", "bluecard-night")) settings.copy(theme = "shelf") else settings) {
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        if (dialogWindow != null) {
            val lightPaper = MaterialTheme.colorScheme.surface.luminance() > 0.5f
            SideEffect {
                @Suppress("DEPRECATION")
                dialogWindow.statusBarColor = android.graphics.Color.TRANSPARENT
                @Suppress("DEPRECATION")
                dialogWindow.navigationBarColor = android.graphics.Color.TRANSPARENT
                if (Build.VERSION.SDK_INT >= 29) {
                    dialogWindow.isNavigationBarContrastEnforced = false
                    dialogWindow.isStatusBarContrastEnforced = false
                }
                WindowCompat.getInsetsController(dialogWindow, dialogWindow.decorView).apply {
                    isAppearanceLightStatusBars = lightPaper
                    isAppearanceLightNavigationBars = lightPaper
                }
            }
        }
        ModalNavigationDrawer(drawerState = drawerState, gesturesEnabled = drawerState.isOpen,
            drawerContent = {
                if (book != null) ReadContents(book, progress.chapter,
                    onSelect = { navigate(it); panel = null }, onClose = { panel = null })
                else ModalDrawerSheet(Modifier.width(280.dp)) { Spacer(Modifier.height(1.dp)) }
            }) {
        val shelfHaze = rememberHazeState()
        Scaffold(
            containerColor = MaterialTheme.colorScheme.surface,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                if (book == null) Row(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 0.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    ReadRoundButton(HugeIcons.ArrowLeft01, "返回共度", onNavigateBack)
                    Text("共读室", Modifier.weight(1f), fontSize = 19.sp, fontWeight = FontWeight.Medium, fontFamily = GongduSans)
                    ReadRoundButton(HugeIcons.Add01, "书架菜单", {
                        panel = if (panel == "shelf-menu") null else "shelf-menu"
                    })
                }
            },
        ) { padding ->
            val paged = book != null && settings.mode != "scroll"
            Box(Modifier.fillMaxSize().padding(padding)
                .then(when {
                    // topBar already consumes status bar / top cutout insets when showing the bookshelf.
                    book == null -> Modifier.navigationBarsPadding()
                        .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                    !paged -> Modifier.navigationBarsPadding().displayCutoutPadding().statusBarsPadding()
                    else -> Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                })
                .background(MaterialTheme.colorScheme.surface)) {
            val shelfHazeEnabled = Build.VERSION.SDK_INT >= 31 && !androidx.compose.ui.platform.LocalScrollCaptureInProgress.current
            Column(Modifier.fillMaxSize()
                .then(if (panel == "shelf-menu" && shelfHazeEnabled) Modifier.hazeSource(shelfHaze) else Modifier)
                .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (repo.session.value.active && event.changes.any { it.pressed }) {
                            interaction.lastInteractionAt = SystemClock.elapsedRealtime()
                        }
                    }
                }
            }) {
                if (book == null) {
                    ReadShelf(library, busy, Modifier.weight(1f),
                        onImport = { importer.launch(arrayOf("text/plain", "application/epub+zip", "application/octet-stream")) },
                        onOpen = { entry -> launchAction {
                            val owner = conversations.getConversationById(Uuid.parse(conversationId))?.assistantId?.toString()
                            assistantId = owner
                            repo.openBook(entry.id, conversationId, owner)
                            viewingBookId = entry.id
                            controlsVisible = false
                            jumpSerial++
                        } }, onDelete = { deleting = it }, cover = { repo.coverImage(it) }, managing = managing)
                } else {
                    key(book.id, if (settings.mode == "scroll") progress.chapter else null, settings.mode, jumpSerial) {
                        val renderedPosition = progress
                        val renderedSettings = settings
                        ReadPage(book, progress, settings, ownAnnotations, Modifier.weight(1f),
                            paperTopInset = if (settings.mode == "scroll") 0.dp else
                                WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding(),
                            // The sheet handles its own IME. Keep the paper independent of keyboard height.
                            paperBottomInset = if (paged) WindowInsets.systemBars.union(WindowInsets.displayCutout)
                                .asPaddingValues().calculateBottomPadding() else 0.dp,
                            onBackToShelf = { leaveBook() },
                            onProgress = { chapter, paragraph ->
                                if (!navigating) {
                                    val expected = progress
                                    progressJob?.cancel()
                                    progressJob = scope.launch {
                                        try { repo.updateProgress(book.id, chapter, paragraph, conversationId, expectedProgress = expected) }
                                        catch (cancelled: CancellationException) { throw cancelled }
                                        catch (error: Exception) { showFeedback(error.message ?: "阅读进度未能保存", error = true) }
                                    }
                                }
                            }, onSelect = {
                                progressJob?.cancel()
                                selectionLocked = false
                                selection = it
                            },
                            inlineSelection = inlineSelection,
                            onInlineSelectionChange = { next ->
                                progressJob?.cancel()
                                inlineSelection = next
                                if (next != null) controlsVisible = false
                            },
                            onInlineHighlight = { sel ->
                                saveSelectionRange(sel, sel.selectionStart, sel.selectionEnd, "", "已划线")
                            },
                            onInlineRemoveHighlight = { _, matched ->
                                launchAction {
                                    repo.deleteAnnotations(matched.mapTo(mutableSetOf()) { it.id }, conversationId)
                                    inlineSelection = null
                                    showFeedback("已取消划线")
                                }
                            },
                            onInlineAnnotate = { sel ->
                                inlineSelection = null
                                selectionLocked = true
                                selection = sel
                            },
                            onInlineShare = { sel ->
                                inlineSelection = null
                                shareSelectionRange(sel, sel.selectionStart, sel.selectionEnd, "")
                            },
                            onInlineCopy = { copied ->
                                clipboard.setText(AnnotatedString(copied))
                                inlineSelection = null
                                showFeedback("已复制")
                            },
                            onPrevious = {
                                if (progress.chapter > 0) {
                                    val chapter = progress.chapter - 1
                                    val paragraph = if (settings.mode != "scroll") book.chapters[chapter].paragraphs.lastIndex else 0
                                    navigate(chapter, paragraph,
                                        if (settings.mode != "scroll") book.chapters[chapter].paragraphs[paragraph].length else 0,
                                        resetPage = settings.mode == "scroll")
                                }
                            }, onNext = {
                                if (progress.chapter < book.chapters.lastIndex) {
                                    navigate(progress.chapter + 1, resetPage = settings.mode == "scroll")
                                }
                            }, trackProgress = !navigating && session.active && inlineSelection == null && selection == null && panel == null,
                            onPosition = { position ->
                                if (!navigating) {
                                    val expected = progress
                                    progressJob?.cancel()
                                    progressJob = scope.launch {
                                        try { repo.updateProgress(book.id, position.chapter, position.paragraph, conversationId,
                                            expectedProgress = expected, offset = position.offset) }
                                        catch (cancelled: CancellationException) { throw cancelled }
                                        catch (error: Exception) { showFeedback(error.message ?: "阅读进度未能保存", error = true) }
                                    }
                                }
                            }, onNavigatePosition = { navigate(it.chapter, it.paragraph, it.offset, resetPage = false) },
                            onViewport = { viewport ->
                                if (viewport != null || panel == null && repo.session.value.active) displayedViewport = viewport
                                repo.updateViewport(book.id, conversationId, renderedPosition, viewport,
                                expectedSettings = renderedSettings) }, onToggleControls = { controlsVisible = !controlsVisible },
                            showPageButtons = false)
                    }
                }
            }
            // Status messages must not change the measured page or move the bookmark.
            Column(
                modifier = Modifier.align(if (book == null) Alignment.BottomCenter else Alignment.TopCenter)
                    .then(if (paged) Modifier.statusBarsPadding() else Modifier)
                    .padding(top = if (book == null) 0.dp else 44.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().testTag("read-loading"))
                val message = feedback ?: loadError
                val showMessage = message != null && selection == null && panel == null
                var renderedMessage by remember { mutableStateOf("") }
                var renderedError by remember { mutableStateOf(false) }
                if (message != null) {
                    renderedMessage = message
                    renderedError = feedback == null || feedbackError
                }
                AnimatedVisibility(
                    visible = showMessage,
                    enter = fadeIn(animationSpec = tween(140)),
                    exit = fadeOut(animationSpec = tween(260)),
                ) {
                    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
                    val pillBg = when {
                        renderedError -> MaterialTheme.colorScheme.errorContainer
                        dark -> Color(0xEB35312D)
                        else -> Color(0xEB2B2621)
                    }
                    val pillInk = when {
                        renderedError -> MaterialTheme.colorScheme.onErrorContainer
                        else -> Color(0xFFFFFCF6)
                    }
                    Surface(
                        color = pillBg,
                        shape = RoundedCornerShape(999.dp),
                        shadowElevation = 4.dp,
                        modifier = Modifier
                            .padding(horizontal = 24.dp, vertical = 4.dp)
                            .clickable(enabled = feedback != null) { feedback = null; feedbackError = false },
                    ) {
                        Text(
                            text = renderedMessage,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.labelLarge,
                            color = pillInk,
                        )
                    }
                }
            }
            if (book != null && controlsVisible) {
                ReadReaderControls(book, progress.chapter, settings.theme in setOf("dark", "bluecard-night"),
                    enabled = !busy && !navigating, onChapter = { navigate(it) },
                    onContents = { panel = "contents" }, onNight = { scope.launch {
                        try { repo.updateSettings(settings.copy(theme =
                            if (settings.theme in setOf("dark", "bluecard-night")) "paper" else "dark")) }
                        catch (cancelled: CancellationException) { throw cancelled }
                        catch (error: Exception) { showFeedback(error.message ?: "主题切换失败", error = true) }
                    } }, onSettings = { panel = "appearance" }, onAnnotations = { panel = "annotations" },
                    modifier = Modifier.align(Alignment.BottomCenter)
                        .then(if (paged) Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)) else Modifier))
            }
            if (panel == "shelf-menu") {
                Box(Modifier.fillMaxSize().clickable(interactionSource = null, indication = null) { panel = null }
                    .testTag("read-menu-scrim"))
                val glass = RoundedCornerShape(17.dp)
                val dark = MaterialTheme.colorScheme.surface.luminance() < .5f
                val tint = if (dark) Color(0xFF302E2D) else Color(0xFFFFFCF7)
                Box(Modifier.align(Alignment.TopEnd).padding(top = 2.dp, end = 16.dp).width(192.dp)
                    .dropShadow(glass, Shadow(10.dp, Color.Black.copy(alpha = .15f), offset = DpOffset(1.dp, 4.dp)))
                    .clip(glass)
                    .then(if (shelfHazeEnabled) Modifier.hazeEffect(shelfHaze,
                        style = HazeMaterials.ultraThin(containerColor = tint)) else Modifier)
                    .background(Brush.linearGradient(listOf(tint.copy(alpha = .90f), tint.copy(alpha = .72f))))
                    .border(1.dp, Color.White.copy(alpha = if (dark) .24f else .88f), glass).testTag("read-menu")) {
                    Column(Modifier.padding(vertical = 3.dp)) {
                        ReadShelfMenuRow(HugeIcons.BookOpen01, "共读陪伴") { panel = "study" }
                        ReadShelfMenuRow(HugeIcons.Clock02, "阅读统计") { panel = "stats" }
                        ReadShelfMenuRow(HugeIcons.Menu03, if (managing) "完成管理" else "管理书籍") {
                            managing = !managing; panel = null
                        }
                        ReadShelfMenuRow(HugeIcons.Download01, "备份与恢复") { panel = "extras" }
                    }
                }
            }
            }
        }
        }

        if (panel == "appearance") {
            var appearanceExpanded by rememberSaveable(panel) { mutableStateOf(false) }
            // Keep sheet height, corners, and drag handle steady when toggling "更多排版" so
            // expanding/collapsing animates smoothly in place without a frame-0 window snap.
            ReadSheet(
                onDismiss = { panel = null },
                error = feedback?.takeIf { feedbackError },
                fullScreen = false,
            ) {
                ReadAppearance(settings, sample = book?.chapters?.getOrNull(progress.chapter)?.let { chapter ->
                    chapter.paragraphs.getOrNull(progress.paragraph)?.takeIf { progress.paragraph !in chapter.images && it.isNotBlank() }
                        ?.drop(progress.offset).orEmpty().ifBlank { chapter.title }.take(100)
                }.orEmpty().ifBlank { "暮色落在窗边，书页上还留着一线光。" }, onDismiss = { panel = null },
                    expanded = appearanceExpanded,
                    onExpandedChange = { appearanceExpanded = it },
                    onChange = { updated -> scope.launch {
                    try {
                        displayedViewport = null
                        book?.let { repo.clearViewport(it.id, conversationId) }
                        repo.updateSettings(updated)
                    }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (error: Exception) { showFeedback(error.message ?: "外观未能保存", error = true) }
                } }, extraContent = {
                    if (book != null) {
                        HorizontalDivider()
                        ReadConsent(
                            authorized = authorized,
                            enabled = assistantId != null,
                            allowReadAhead = allowReadAhead,
                            assistantName = assistantName,
                            onAllowReadAhead = { allow ->
                                try { repo.setStudyAllowReadAhead(conversationId, checkNotNull(assistantId), allow) }
                                catch (error: Exception) { showFeedback(error.message ?: "设置未能保存", error = true) }
                            },
                            onAuthorize = { enabled ->
                                try { repo.authorizeStudy(conversationId, checkNotNull(assistantId), enabled) }
                                catch (error: Exception) { showFeedback(error.message ?: "共读设置未能保存", error = true) }
                            },
                        )
                        val scrolling = settings.mode == "scroll"
                        ReadMenuRow(HugeIcons.Message01, if (scrolling) "聊当前段" else "聊这一页",
                            enabled = if (scrolling) progress.paragraph !in book.chapters[progress.chapter].images
                            else displayedViewport != null) {
                            if (scrolling) share(book, progress.chapter, progress.paragraph,
                                book.chapters[progress.chapter].paragraphs[progress.paragraph])
                            else displayedViewport?.let { viewport ->
                                val images = book.chapters[viewport.chapter].images
                                val start = viewport.fragments.firstOrNull { it.paragraph !in images }?.start ?: 0
                                share(start, wholePage = true) { readPageShareText(book, progress, viewport) }
                            }
                        }
                        ReadMenuRow(HugeIcons.Menu03, "札记与导出") { panel = "extras" }
                        ReadMenuRow(HugeIcons.Clock02, "本书统计") { panel = "stats" }
                    }
                })
            }
        }
        if (panel == "study") {
            ReadSheet(onDismiss = { panel = null }, error = feedback?.takeIf { feedbackError }) {
                ReadSheetHeading("共读陪伴", onDismiss = { panel = null })
                ReadConsent(
                    authorized = authorized,
                    enabled = assistantId != null,
                    allowReadAhead = allowReadAhead,
                    assistantName = assistantName,
                    onAllowReadAhead = { allow ->
                        try { repo.setStudyAllowReadAhead(conversationId, checkNotNull(assistantId), allow) }
                        catch (error: Exception) { showFeedback(error.message ?: "设置未能保存", error = true) }
                    },
                    onAuthorize = { enabled ->
                        try { repo.authorizeStudy(conversationId, checkNotNull(assistantId), enabled) }
                        catch (error: Exception) { showFeedback(error.message ?: "共读设置未能保存", error = true) }
                    },
                )
                Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
                Spacer(Modifier.height(16.dp))
            }
        }
        if (panel == "stats") ReadSheet(onDismiss = { panel = null }, statistics = true) {
            ReadStatistics(repo, book?.id, conversationId, assistantId, assistantName, onDismiss = { panel = null },
                readingWrite = readingWrite, readingPosition = book?.let {
                    "第 ${progress.chapter + 1} / ${it.chapters.size} 章 · ${it.chapters[progress.chapter].title}"
                })
        }
        if (panel == "extras") ReadExtrasSheet(repo, conversationId, assistantId, onDismiss = { panel = null }, libraryOnly = book == null)
        if (panel == "annotations" && book != null) {
            ReadSheet(onDismiss = { panel = null }, error = feedback?.takeIf { feedbackError }, annotations = true) {
                ReadAnnotationList(ownAnnotations, busy,
                    onLocate = { navigate(it.chapter, it.paragraph, it.start); panel = null },
                    onDelete = { annotation -> launchAction { repo.deleteAnnotation(annotation.id, conversationId) } },
                    onShare = { annotation -> share(book, annotation.chapter, annotation.paragraph,
                        annotation.quote, annotation.note, annotation.start) },
                    onReply = { annotation, replyText, onSuccess ->
                        val id = assistantId
                        if (id == null) showFeedback("当前助手尚未载入，请稍后再试", error = true)
                        else launchAction {
                            repo.addHumanReply(annotation.id, replyText, conversationId, id)
                            onSuccess()
                            showFeedback("已留下一句回应")
                        }
                    },
                    assistantName = assistantName, book = book, onDismiss = { panel = null },
                    listModifier = Modifier.weight(1f, fill = false))
            }
        }
        selection?.let { selected ->
            fun dismissEditor() {
                if (busy) return
                feedback = null
                feedbackError = false
                selection = null
                selectionLocked = false
            }
            ReadSheet(onDismiss = ::dismissEditor, error = feedback?.takeIf { feedbackError }, editing = true) {
                ReadAnnotationEditor(selected, busy = busy, lockSelection = selectionLocked, onDismiss = ::dismissEditor, onSave = { start, end, note ->
                    saveSelectionRange(selected, start, end, note, "这一段的想法，留在书页里了")
                }, onShare = { start, end, note ->
                    shareSelectionRange(selected, start, end, note)
                })
            }
        }
        preview?.let { (plain, expanded) ->
            fun accept(text: String) {
                preview = null
                try { onShare(text) }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (error: Exception) { showFeedback(error.message ?: "分享失败", error = true) }
            }
            AlertDialog(
                onDismissRequest = { preview = null },
                title = { Text("附带已读上下文？") },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        Text("附带的原文会随书摘保存到聊天记录中。")
                        me.rerere.rikkahub.ui.components.message.ReadExcerptCard(checkNotNull(parseReadShare(expanded)))
                    }
                },
                confirmButton = { TextButton(onClick = { accept(expanded) }) { Text("附带上下文") } },
                dismissButton = { TextButton(onClick = { accept(plain) }) { Text("只带书摘") } },
            )
        }
        deleting?.let { entry ->
            AlertDialog(onDismissRequest = { if (!busy) deleting = null }, title = { Text("移出这本书？") },
                text = { Text("《${entry.title}》的本地正文、进度和批注会一起删除，原始文件保留。") },
                confirmButton = { TextButton(enabled = !busy, onClick = { launchAction {
                    repo.deleteBook(entry.id)
                    if (viewingBookId == entry.id) leaveBook()
                    deleting = null
                } }) { Text("删除本地书籍") } },
                dismissButton = { TextButton(enabled = !busy, onClick = { deleting = null }) { Text("保留") } })
        }
    }
}
