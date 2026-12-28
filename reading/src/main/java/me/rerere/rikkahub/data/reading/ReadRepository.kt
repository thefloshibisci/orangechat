package me.rerere.rikkahub.data.reading

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.os.SystemClock
import android.util.AtomicFile
import androidx.core.content.edit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import java.io.File
import java.io.ByteArrayOutputStream
import java.io.FileOutputStream
import java.util.UUID
import java.time.Instant
import java.time.ZoneId

/** Books stay on the device. Study access is scoped to an explicitly granted chat and companion. */
class ReadRepository internal constructor(
    context: Context,
    private val atomicFileFactory: (File) -> AtomicFile,
    private val elapsedTime: () -> Long,
    private val wallTime: () -> Long,
) {
    constructor(context: Context) : this(context, { AtomicFile(it) }, SystemClock::elapsedRealtime, System::currentTimeMillis)
    internal constructor(context: Context, atomicFileFactory: (File) -> AtomicFile) :
        this(context, atomicFileFactory, SystemClock::elapsedRealtime, System::currentTimeMillis)

    private val context = context.applicationContext
    private val directory = File(this.context.filesDir, "gongdu_read").apply { mkdirs() }
    private val prefs = this.context.getSharedPreferences("gongdu_read", Context.MODE_PRIVATE)
    // Time-valued defaults are evaluated again while encoding. Always include them so importing,
    // annotating and replying within the same millisecond cannot discard the original timestamps.
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val access = Any()
    private val mutableLibrary = MutableStateFlow<List<ReadBookEntry>>(emptyList())
    private val mutableBook = MutableStateFlow<ReadBook?>(null)
    private val mutableProgress = MutableStateFlow(ReadProgress())
    private val mutableAnnotations = MutableStateFlow<List<ReadAnnotation>>(emptyList())
    private val mutableRecords = MutableStateFlow<List<ReadRecord>>(emptyList())
    private val mutableSession = MutableStateFlow(ReadSession())
    private val mutableError = MutableStateFlow<String?>(null)
    private val mutableSettings = MutableStateFlow(runCatching {
        validateSettings(json.decodeFromString<ReadSettings>(prefs.getString("settings", "").orEmpty()))
    }.getOrDefault(ReadSettings()))
    val library: StateFlow<List<ReadBookEntry>> = mutableLibrary.asStateFlow()
    val currentBook: StateFlow<ReadBook?> = mutableBook.asStateFlow()
    val progress: StateFlow<ReadProgress> = mutableProgress.asStateFlow()
    val annotations: StateFlow<List<ReadAnnotation>> = mutableAnnotations.asStateFlow()
    val records: StateFlow<List<ReadRecord>> = mutableRecords.asStateFlow()
    val settings: StateFlow<ReadSettings> = mutableSettings.asStateFlow()
    val session: StateFlow<ReadSession> = mutableSession.asStateFlow()
    val error: StateFlow<String?> = mutableError.asStateFlow()
    private val mutableStudyVersion = MutableStateFlow(0L)
    val studyAuthVersion: StateFlow<Long> = mutableStudyVersion.asStateFlow()
    private var revision = 0L
    private var viewportBinding: ReadViewportBinding? = null

    fun updateViewport(bookId: String, conversationId: String, expectedProgress: ReadProgress,
        viewport: ReadViewport?, expectedSettings: ReadSettings? = null) = synchronized(access) {
        val book = currentBook.value
        if (book?.id != bookId || session.value.conversationId != conversationId || progress.value != expectedProgress) return@synchronized
        if (expectedSettings != null && settings.value != expectedSettings) return@synchronized
        viewport?.validate(book, expectedProgress)
        viewportBinding = viewport?.let { ReadViewportBinding(bookId, conversationId, expectedProgress, it, settings.value) }
    }

    fun clearViewport(bookId: String, conversationId: String) = synchronized(access) {
        if (viewportBinding?.let { it.bookId == bookId && it.conversationId == conversationId } == true) viewportBinding = null
    }

    private fun validViewport(): ReadViewport? = viewportBinding?.takeIf {
        session.value.active && it.bookId == currentBook.value?.id && it.conversationId == session.value.conversationId &&
            it.progress == progress.value && it.settings == settings.value
    }?.viewport

    private var lastReadingTick = 0L
    private val ready = scope.async {
        try {
            val file = File(directory, "catalog.json")
            val entries = readJson<List<ReadBookEntry>>(file, 2_000_000) ?: emptyList()
            require(entries.size <= 100 && entries.map { it.id }.distinct().size == entries.size)
            entries.forEach {
                checkedId(it.id)
                require(it.title.isNotBlank() && it.title.length <= 300 && it.author.length <= 300 &&
                    it.format in setOf("txt", "epub") && it.chapterCount in 1..5000 && it.paragraphCount > 0 &&
                    it.progress.chapter in 0 until it.chapterCount && it.progress.paragraph >= 0 && it.progress.offset >= 0)
            }
            recoverRestore(entries)
            mutableLibrary.value = entries
        } catch (error: Exception) {
            mutableError.value = "书架读取失败，原文件已保留，请检查应用存储"
            throw IllegalStateException(mutableError.value, error)
        }
    }

    suspend fun importBook(uri: Uri): ReadBook = withContext(Dispatchers.IO) {
        ready.await()
        val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
            ?.take(300) ?: uri.lastPathSegment.orEmpty().substringAfterLast('/')
        require(name.substringAfterLast('.', "").lowercase() in setOf("txt", "epub")) { "请选择 TXT 或 EPUB 电子书" }
        val temp = File.createTempFile("read-import-", ".tmp", context.cacheDir)
        try {
            val input = context.contentResolver.openInputStream(uri) ?: error("无法打开所选文件，请重新选择")
            input.use { source -> temp.outputStream().use { output ->
                val buffer = ByteArray(8192)
                var total = 0L
                while (true) {
                    val count = source.read(buffer)
                    if (count < 0) break
                    total += count
                    require(total <= ReadImporter.MAX_BYTES) { "电子书不能超过 20 MB" }
                    output.write(buffer, 0, count)
                }
            } }
            importParsed(ReadImporter.parse(temp, name))
        } finally { temp.delete() }
    }

    /** Shared with tests: parsing completes before any catalog or current session is changed. */
    suspend fun importParsed(book: ReadBook): ReadBook = withContext(Dispatchers.IO) {
        ready.await()
        validateBook(book)
        mutex.withLock {
            val existing = library.value.firstOrNull { it.id == book.id }
            if (existing != null) return@withLock readBook(book.id)
            check(library.value.size < 100) { "书架最多保存 100 本书" }
            val file = bookFile(book.id)
            // A previous interrupted import may have left a book outside the catalog. Never replace it.
            val saved = readJson<ReadBook>(file, READ_BACKUP_MAX_BYTES)?.also {
                validateBook(it)
                check(it.id == book.id) { "电子书记录不一致，原文件已保留" }
            } ?: book.also { writeJson(file, it, READ_BACKUP_MAX_BYTES) }
            val entries = listOf(saved.entry()) + library.value
            writeJson(File(directory, "catalog.json"), entries)
            mutableLibrary.value = entries
            saved
        }
    }

    // A storage reload can retain its exact binding, but cannot transfer it to another book.
    suspend fun openBook(bookId: String, conversationId: String): ReadBook {
        val current = session.value
        val owner = current.assistantId.takeIf { current.bookId == bookId && current.conversationId == conversationId }
        return openBook(bookId, conversationId, owner)
    }

    suspend fun openBook(bookId: String, conversationId: String, assistantId: String?): ReadBook = withContext(Dispatchers.IO) {
        ready.await()
        require(conversationId.isNotBlank()) { "请从当前聊天进入共读" }
        mutex.withLock {
            val entry = library.value.firstOrNull { it.id == checkedId(bookId) } ?: error("这本书已不在书架中")
            val book = readBook(bookId)
            val savedNotes = readNotes(bookId)
            val savedRecords = readRecords(bookId)
            val position = entry.progress.also { validateReadProgress(book, it) }
            synchronized(access) {
                viewportBinding = null
                // Invalidate pending reads even when consent follows the user to the new book.
                revision++
                val opened = session.value.opening(bookId, conversationId, assistantId)
                mutableSession.value = if (!assistantId.isNullOrBlank() && studyGranted(conversationId, assistantId)) {
                    opened.copy(assistantId = assistantId, authorized = true,
                        allowReadAhead = studyAllowReadAhead(conversationId, assistantId))
                } else opened
                mutableBook.value = book
                mutableProgress.value = position
                mutableAnnotations.value = savedNotes
                mutableRecords.value = savedRecords
                lastReadingTick = elapsedTime()
            }
            book
        }
    }

    /** End this chat's session without removing books, notes, the saved bookmark, or assistant consent. */
    suspend fun closeBook(conversationId: String) {
        val closeRevision = synchronized(access) {
            if (session.value.conversationId != conversationId) return@synchronized null
            revision++
            viewportBinding = null
            mutableSession.value = ReadSession()
            revision
        } ?: return
        withContext(NonCancellable) {
            mutex.withLock {
                synchronized(access) {
                    if (revision != closeRevision) return@synchronized
                    mutableBook.value = null
                    mutableProgress.value = ReadProgress()
                    mutableAnnotations.value = emptyList()
                    mutableRecords.value = emptyList()
                    lastReadingTick = elapsedTime()
                }
            }
        }
    }

    /** Validate stored records against their source without changing the current session. */
    suspend fun readingRecords(bookId: String? = null): List<ReadRecord> = withContext(Dispatchers.IO) {
        ready.await()
        mutex.withLock {
            library.value.filter { bookId == null || it.id == bookId }.flatMap { readRecords(it.id) }
        }
    }

    fun authorize(conversationId: String, assistantId: String, enabled: Boolean) = synchronized(access) {
        require(!enabled || assistantId.isNotBlank()) { "当前助手不可用" }
        if (assistantId.isNotBlank()) {
            authorizeStudy(conversationId, assistantId, enabled)
        }
    }

    private fun chatPrefix(chat: String) = "${chat.length}:$chat:"
    private fun ownerKey(chat: String, assistant: String) = chatPrefix(chat) + assistant
    private fun assistantKey(assistant: String) = "assistant:$assistant"
    private fun studyGranted(chat: String, assistant: String): Boolean {
        if (assistant.isBlank()) return false
        return prefs.getBoolean("grant." + assistantKey(assistant), false) ||
            (chat.isNotBlank() && prefs.getBoolean("grant." + ownerKey(chat, assistant), false))
    }

    fun isStudyAuthorized(conversationId: String, assistantId: String): Boolean = synchronized(access) {
        assistantId.isNotBlank() &&
            (authorized(conversationId, assistantId) || studyGranted(conversationId, assistantId))
    }

    fun studyAllowReadAhead(conversationId: String, assistantId: String): Boolean {
        if (assistantId.isBlank()) return false
        val key = "ahead." + assistantKey(assistantId)
        if (prefs.contains(key)) return prefs.getBoolean(key, false)
        return conversationId.isNotBlank() && prefs.getBoolean("ahead." + ownerKey(conversationId, assistantId), false)
    }

    fun authorizeStudy(
        conversationId: String, assistantId: String, enabled: Boolean,
        allowReadAhead: Boolean = studyAllowReadAhead(conversationId, assistantId),
    ) = synchronized(access) {
        require(assistantId.isNotBlank()) { "当前助手不可用" }
        val aKey = assistantKey(assistantId)
        val changed = enabled != studyGranted(conversationId, assistantId) ||
            allowReadAhead != studyAllowReadAhead(conversationId, assistantId)
        prefs.edit {
            if (enabled) {
                putBoolean("grant.$aKey", true)
            } else {
                remove("grant.$aKey")
                prefs.all.keys.filter { it.startsWith("grant.") && it.endsWith(":$assistantId") }
                    .forEach { remove(it) }
            }
            putBoolean("ahead.$aKey", allowReadAhead)
        }
        val current = session.value
        val bound = currentBook.value != null &&
            ((conversationId.isNotBlank() && current.conversationId == conversationId) ||
                current.assistantId == assistantId)
        if (changed || bound) revision++
        if (bound) {
            if (!enabled) viewportBinding = null
            mutableSession.value = current.copy(
                assistantId = if (enabled) assistantId else "",
                authorized = enabled,
                allowReadAhead = allowReadAhead,
            )
        }
        if (changed) mutableStudyVersion.value++
        Unit
    }

    fun setStudyAllowReadAhead(conversationId: String, assistantId: String, allow: Boolean) = synchronized(access) {
        if (allow != studyAllowReadAhead(conversationId, assistantId)) {
            require(assistantId.isNotBlank()) { "当前助手不可用" }
            prefs.edit { putBoolean("ahead." + assistantKey(assistantId), allow) }
            revision++
            if (session.value.authorized && session.value.assistantId == assistantId) {
                mutableSession.value = session.value.copy(allowReadAhead = allow)
            }
            mutableStudyVersion.value++
        }
    }

    fun setActive(conversationId: String, active: Boolean) {
        setActive(conversationId, active, null, 0L)
    }

    // Capture the tail before invalidating the session. The write belongs to the old book
    // and must survive dismissal of the Compose scope that initiated it.
    fun setActive(conversationId: String, active: Boolean, readerAssistantId: String?,
        lastInteractionAt: Long): Job? = synchronized(access) {
        var write: Job? = null
        if (session.value.conversationId == conversationId) {
            if (session.value.active != active) {
                val now = elapsedTime()
                val book = currentBook.value
                if (!active && book != null && !readerAssistantId.isNullOrBlank()) {
                    val credit = if (lastInteractionAt in 0..now && now - lastInteractionAt <= 60_000)
                        ((now - lastReadingTick) / 1000).coerceIn(0, 30).toInt() else 0
                    if (credit > 0) {
                        val position = progress.value
                        val timestamp = wallTime()
                        write = scope.launch {
                            try {
                                mutex.withLock {
                                    if (library.value.any { it.id == book.id }) {
                                        persistReading(book.id, conversationId, readerAssistantId, credit, position, timestamp)
                                    }
                                }
                            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                            catch (failure: Exception) { mutableError.value = failure.message ?: "阅读记录未能保存" }
                        }
                    }
                }
                lastReadingTick = now
            }
            if (!active) viewportBinding = null
            mutableSession.value = session.value.copy(active = active)
        }
        write
    }

    fun isAuthorized(conversationId: String, assistantId: String): Boolean = synchronized(access) {
        authorized(conversationId, assistantId)
    }

    private fun authorized(conversationId: String, assistantId: String): Boolean = session.value.let {
        it.authorized && assistantId.isNotBlank() &&
            it.assistantId == assistantId &&
            currentBook.value?.id == it.bookId &&
            (conversationId.isBlank() || it.conversationId == conversationId || studyGranted(conversationId, assistantId))
    }

    fun authorizedSnapshot(conversationId: String, assistantId: String): ReadSnapshot? = synchronized(access) {
        if (!authorized(conversationId, assistantId)) return@synchronized null
        val position = progress.value
        val snapshot = ReadSnapshot(checkNotNull(currentBook.value), position, annotations.value,
            records = records.value, viewport = validViewport(), strictViewport = settings.value.mode != "scroll")
        snapshot.copy(annotations = snapshot.visibleAnnotations(conversationId, assistantId),
            records = records.value.filter { it.conversationId == conversationId && it.assistantId == assistantId &&
                snapshot.containsPosition(it.chapter, it.paragraph, it.end) })
    }

    suspend fun updateProgress(
        bookId: String,
        chapter: Int,
        paragraph: Int,
        conversationId: String? = null,
        expectedProgress: ReadProgress? = null,
        offset: Int = 0,
    ) = withContext(Dispatchers.IO) {
        ready.await()
        mutex.withLock {
            if (conversationId != null && session.value.conversationId != conversationId) return@withLock
            val book = currentBook.value?.takeIf { it.id == bookId } ?: return@withLock
            // Debounced scroll events belong to the position that produced them. Explicit
            // navigation omits this guard; a late event must never undo a newer position.
            if (expectedProgress != null && progress.value != expectedProgress) return@withLock
            val next = ReadProgress(chapter, paragraph, offset).also { validateReadProgress(book, it) }
            if (progress.value == next) return@withLock
            val entries = library.value.map { if (it.id == bookId) it.copy(progress = next) else it }
            writeJson(File(directory, "catalog.json"), entries)
            synchronized(access) {
                viewportBinding = null
                mutableLibrary.value = entries
                if (currentBook.value?.id == bookId) mutableProgress.value = next
            }
        }
    }

    suspend fun updateSettings(value: ReadSettings) = withContext(Dispatchers.IO) {
        val checked = validateSettings(value)
        mutex.withLock {
            check(prefs.edit().putString("settings", json.encodeToString(checked)).commit()) { "阅读设置保存失败" }
            synchronized(access) {
                viewportBinding = null
                mutableSettings.value = checked
            }
        }
    }

    suspend fun addAnnotation(
        bookId: String, conversationId: String, assistantId: String, chapter: Int, paragraph: Int,
        start: Int, end: Int, note: String,
    ): ReadAnnotation = withContext(Dispatchers.IO) {
        ready.await()
        require(note.length <= 4000) { "批注最多 4000 字" }
        require(conversationId.isNotBlank() && assistantId.isNotBlank()) { "当前聊天或助手不可用" }
        mutex.withLock {
            val book = readBook(bookId)
            val text = book.chapters.getOrNull(chapter)?.paragraphs?.getOrNull(paragraph) ?: error("批注原文位置已失效")
            require(start >= 0 && end > start && end <= text.length && end - start <= 6000 &&
                !text.readSplitsPair(start) && !text.readSplitsPair(end)) { "请选择原文中最多 6000 字的片段" }
            val saved = readNotes(bookId)
            val sameParagraphHuman = saved.filter {
                it.conversationId == conversationId &&
                    it.assistantId == assistantId &&
                    it.chapter == chapter &&
                    it.paragraph == paragraph &&
                    it.author == "human"
            }
            val trimmedNote = note.trim()
            if (trimmedNote.isEmpty()) {
                // Already fully covered by an existing highlight/annotation -> avoid duplicate.
                sameParagraphHuman.firstOrNull { it.start <= start && it.end >= end }?.let { return@withLock it }
                // Merge overlapping pure highlights into a single clean range.
                val overlappingPure = sameParagraphHuman.filter {
                    it.note.isBlank() && it.replies.isEmpty() && it.start <= end && it.end >= start
                }
                if (overlappingPure.isNotEmpty()) {
                    val mergedStart = minOf(start, overlappingPure.minOf { it.start })
                    val mergedEnd = maxOf(end, overlappingPure.maxOf { it.end })
                    if (mergedEnd - mergedStart <= 6000 &&
                        !text.readSplitsPair(mergedStart) &&
                        !text.readSplitsPair(mergedEnd)
                    ) {
                        val primary = overlappingPure.first()
                        val merged = primary.copy(
                            start = mergedStart,
                            end = mergedEnd,
                            quote = text.substring(mergedStart, mergedEnd),
                        )
                        val absorbedIds = overlappingPure.drop(1).mapTo(mutableSetOf()) { it.id }
                        val next = saved.mapNotNull { item ->
                            when {
                                item.id == primary.id -> merged
                                item.id in absorbedIds -> null
                                else -> item
                            }
                        }
                        writeJson(notesFile(bookId), next, 16_000_000)
                        synchronized(access) { if (currentBook.value?.id == bookId) mutableAnnotations.value = next }
                        return@withLock merged
                    }
                }
            } else {
                // Exact duplicate range + same thought -> return existing.
                sameParagraphHuman.firstOrNull {
                    it.start == start && it.end == end && it.note.trim() == trimmedNote
                }?.let { return@withLock it }
                // Upgrade an existing pure highlight on the exact same range instead of duplicating it.
                sameParagraphHuman.firstOrNull {
                    it.start == start && it.end == end && it.note.isBlank() && it.replies.isEmpty()
                }?.let { existingPure ->
                    val upgraded = existingPure.copy(note = note)
                    val next = saved.map { if (it.id == existingPure.id) upgraded else it }
                    writeJson(notesFile(bookId), next, 16_000_000)
                    synchronized(access) { if (currentBook.value?.id == bookId) mutableAnnotations.value = next }
                    return@withLock upgraded
                }
            }
            check(saved.size < 1000) { "每本书最多保留 1000 条批注" }
            val annotation = ReadAnnotation(UUID.randomUUID().toString(), bookId, chapter, paragraph, start, end,
                text.substring(start, end), note, conversationId, assistantId)
            val next = saved + annotation
            writeJson(notesFile(bookId), next, 16_000_000)
            synchronized(access) { if (currentBook.value?.id == bookId) mutableAnnotations.value = next }
            annotation
        }
    }

    suspend fun addHumanReply(
        annotationId: String, text: String, conversationId: String, assistantId: String,
    ): ReadAnnotation = withContext(Dispatchers.IO) {
        ready.await()
        mutex.withLock {
            val book = checkNotNull(currentBook.value) { "请先打开这本书" }
            check(session.value.conversationId == conversationId) { "当前聊天已改变" }
            appendReply(book, readNotes(book.id, book), annotationId, text, conversationId, assistantId, "human")
        }
    }

    suspend fun reply(annotationId: String, text: String, conversationId: String, assistantId: String): ReadAnnotation =
        reply(annotationId, text, conversationId, assistantId, null)

    suspend fun reply(
        annotationId: String, text: String, conversationId: String, assistantId: String, bookId: String?,
    ): ReadAnnotation = study(conversationId, assistantId, writing = true) {
        val snapshot = snapshot(bookId)
        check(snapshot.visibleAnnotations(chat, assistant).any { it.id == annotationId }) {
            "这条页边话不在当前共读范围内"
        }
        appendReply(snapshot.book, snapshot.annotations, annotationId, text, chat, assistant, "assistant") {
            checkAccess()
        }
    }

    private fun appendReply(
        book: ReadBook, notes: List<ReadAnnotation>, id: String, text: String, chat: String, assistant: String,
        author: String, beforeCommit: () -> Unit = {},
    ): ReadAnnotation {
        require(text.isNotBlank() && text.length <= 4000) { "回应须为 1 至 4000 字" }
        val note = notes.singleOrNull { it.id == id } ?: error("批注已不存在")
        check(note.conversationId == chat && note.assistantId == assistant) { "这条批注不属于当前聊天与助手" }
        check(note.replies.size < 30) { "每条批注最多 30 条回应" }
        val updated = note.copy(replies = note.replies + ReadReply(text.trim(), assistant, author = author))
        saveNotes(book, notes.map { if (it.id == id) updated else it }, beforeCommit)
        return updated
    }

    private fun saveNotes(book: ReadBook, next: List<ReadAnnotation>, beforeCommit: () -> Unit) {
        validateReadAnnotations(book, next)
        val bytes = json.encodeToString(next).toByteArray(Charsets.UTF_8)
        require(bytes.size <= 16_000_000) { "批注记录过大" }
        writeBytes(notesFile(book.id), bytes) { atomic, output ->
            synchronized(access) {
                beforeCommit()
                atomic.finishWrite(output)
            }
        }
        if (currentBook.value?.id == book.id) mutableAnnotations.value = next
    }

    suspend fun deleteAnnotation(id: String, conversationId: String) = withContext(Dispatchers.IO) {
        deleteAnnotations(setOf(id), conversationId)
    }

    suspend fun deleteAnnotations(ids: Set<String>, conversationId: String) = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext
        ready.await()
        mutex.withLock {
            val bookId = currentBook.value?.id ?: error("请先打开一本书")
            val saved = readNotes(bookId)
            val targets = saved.filter { it.id in ids }
            if (targets.isEmpty()) return@withLock
            require(targets.all { it.conversationId == conversationId }) { "只能移除当前聊天的批注" }
            val next = saved.filterNot { it.id in ids }
            writeJson(notesFile(bookId), next, 16_000_000)
            mutableAnnotations.value = next
        }
    }

    suspend fun deleteBook(bookId: String) = withContext(Dispatchers.IO) {
        ready.await()
        mutex.withLock {
            checkedId(bookId)
            val entries = library.value.filterNot { it.id == bookId }
            writeJson(File(directory, "catalog.json"), entries)
            mutableLibrary.value = entries
            synchronized(access) {
                if (currentBook.value?.id == bookId) {
                    revision++
                    mutableSession.value = ReadSession()
                    mutableBook.value = null
                    mutableProgress.value = ReadProgress()
                    mutableAnnotations.value = emptyList()
                    mutableRecords.value = emptyList()
                }
            }
            prefs.edit {
                prefs.all.forEach { (key, value) ->
                    if (key.startsWith("mark.$bookId.") || key.startsWith("picked.") && value == bookId) remove(key)
                }
            }
            atomicFileFactory(bookFile(bookId)).delete()
            atomicFileFactory(notesFile(bookId)).delete()
            atomicFileFactory(recordsFile(bookId)).delete()
            check(listOf(bookFile(bookId), notesFile(bookId), recordsFile(bookId)).all { file ->
                listOf(file, File(file.path + ".bak"), File(file.path + ".new")).none(File::exists)
            }) { "已移出书架，但本地文件清理失败，请检查存储后重试" }
        }
    }

    suspend fun coverImage(bookId: String): ReadImage? = withContext(Dispatchers.IO) {
        ready.await()
        mutex.withLock {
            if (library.value.none { it.id == bookId }) return@withLock null
            val book = currentBook.value?.takeIf { it.id == bookId } ?: readBook(bookId)
            book.coverImageId?.let(book.images::get)
        }
    }

    /** lastInteractionAt is a monotonic elapsedRealtime timestamp, never a wall-clock time. */
    suspend fun recordReading(
        bookId: String, conversationId: String, assistantId: String, elapsedSeconds: Int,
        foreground: Boolean, lastInteractionAt: Long,
    ): ReadRecord? = withContext(Dispatchers.IO) {
        ready.await()
        require(elapsedSeconds in 1..30) { "阅读心跳须为1至30秒" }
        require(conversationId.isNotBlank() && assistantId.isNotBlank()) { "当前聊天或助手不可用" }
        mutex.withLock {
            val now = elapsedTime()
            val credit = synchronized(access) {
                if (currentBook.value?.id != bookId || session.value.conversationId != conversationId) return@synchronized 0
                if (!session.value.active || !foreground) {
                    lastReadingTick = now
                    return@synchronized 0
                }
                val previous = lastReadingTick
                lastReadingTick = now
                if (lastInteractionAt < 0 || lastInteractionAt > now || now - lastInteractionAt > 60_000 || now < previous) 0
                else minOf(elapsedSeconds.toLong(), (now - previous) / 1000,
                    ((lastInteractionAt + 60_000 - previous).coerceAtLeast(0)) / 1000).toInt()
            }
            if (credit <= 0) return@withLock null
            persistReading(bookId, conversationId, assistantId, credit, progress.value, wallTime())
        }
    }

    private fun persistReading(bookId: String, conversationId: String, assistantId: String, credit: Int,
        position: ReadProgress, timestamp: Long): ReadRecord {
            val saved = readRecords(bookId)
            val zone = ZoneId.systemDefault()
            val day = Instant.ofEpochMilli(timestamp).atZone(zone).toLocalDate()
            val existing = saved.lastOrNull {
                it.kind == "human_reading" && it.conversationId == conversationId && it.assistantId == assistantId &&
                     Instant.ofEpochMilli(it.createdAt).atZone(zone).toLocalDate() == day &&
                    timestamp >= it.updatedAt && timestamp - it.updatedAt <= 10 * 60_000L
            }
            val record = existing?.copy(updatedAt = timestamp.coerceAtLeast(existing.createdAt),
                seconds = (existing.seconds + credit).coerceAtMost(86400), chapter = position.chapter,
                paragraph = position.paragraph, start = position.offset, end = position.offset)
                ?: ReadRecord(UUID.randomUUID().toString(), bookId, conversationId, assistantId, "human_reading",
                    createdAt = timestamp, updatedAt = timestamp, seconds = credit, chapter = position.chapter,
                    paragraph = position.paragraph, start = position.offset, end = position.offset)
            saveRecords(bookId, saved.filterNot { it.id == record.id } + record)
            return record
    }

    suspend fun addJournal(bookId: String, conversationId: String, assistantId: String, text: String): ReadRecord =
        withContext(Dispatchers.IO) {
            ready.await()
            require(text.isNotBlank() && text.length <= 4000) { "札记须为1至4000字" }
            require(conversationId.isNotBlank() && assistantId.isNotBlank()) { "当前聊天或助手不可用" }
            mutex.withLock {
                check(currentBook.value?.id == bookId && session.value.conversationId == conversationId) { "请在当前聊天打开这本书" }
                val position = progress.value
                val record = ReadRecord(UUID.randomUUID().toString(), bookId, conversationId, assistantId, "journal",
                    chapter = position.chapter, paragraph = position.paragraph, start = position.offset,
                    end = position.offset, text = text.trim())
                saveRecords(bookId, readRecords(bookId) + record)
                record
            }
        }

    private fun List<ReadRecord>.lastReading(chat: String, assistant: String) = lastOrNull {
        it.kind == "assistant_reading" && it.conversationId == chat && it.assistantId == assistant
    }?.let { ReadProgress(it.chapter, it.paragraph, it.end) }

    private fun savedMark(book: String, chat: String, assistant: String): ReadProgress? =
        (prefs.getString("mark.$book." + assistantKey(assistant), null)
            ?: prefs.getString("mark.$book." + ownerKey(chat, assistant), null))?.let {
            runCatching { json.decodeFromString<ReadProgress>(it) }.getOrNull()
        }

    fun assistantBookmark(bookId: String, conversationId: String, assistantId: String): ReadProgress? =
        savedMark(bookId, conversationId, assistantId) ?: synchronized(access) {
            if (currentBook.value?.id == bookId) records.value.lastReading(conversationId, assistantId) else null
        }

    private fun selectedBook(chat: String, assistant: String): String? {
        val picked = prefs.getString("picked." + assistantKey(assistant), null)
            ?: prefs.getString("picked." + ownerKey(chat, assistant), null)
        return picked?.takeIf { id -> library.value.any { it.id == id } }
            ?: session.value.takeIf { it.conversationId == chat || it.assistantId == assistant }?.bookId
    }

    // Called under mutex. Only the final authorization check and atomic commit take the consent lock.
    private inner class Study(val chat: String, val assistant: String, val lease: Long) {
        val ahead = studyAllowReadAhead(chat, assistant)
        val selected = selectedBook(chat, assistant)
        private val liveId = session.value.takeIf { isAuthorized(chat, assistant) }?.bookId
        private val viewport = synchronized(access) { if (liveId != null) validViewport() else null }
        private fun viewFor(id: String) = viewport.takeIf { liveId == id }

        fun checkAccess() {
            check(revision == lease && isStudyAuthorized(chat, assistant) &&
                viewport == (if (authorized(chat, assistant)) validViewport() else null)) {
                "共读授权或页面已改变，请重新读取"
            }
        }

        fun snapshot(id: String?): ReadSnapshot {
            val entry = library.value.firstOrNull { it.id == (id ?: selected) } ?: error("请先用 list_books 选一本书")
            val book = currentBook.value?.takeIf { it.id == entry.id } ?: readBook(entry.id)
            validateReadProgress(book, entry.progress)
            val view = viewFor(entry.id)
            val live = currentBook.value?.id == entry.id
            return ReadSnapshot(book, entry.progress,
                if (live) annotations.value else readNotes(entry.id, book),
                if (live) records.value else readRecords(entry.id, book),
                view, settings.value.mode != "scroll", ahead)
        }

        fun mark(snapshot: ReadSnapshot) = (savedMark(snapshot.book.id, chat, assistant)
            ?: snapshot.records.lastReading(chat, assistant))?.also { validateReadProgress(snapshot.book, it) }

        fun info(entry: ReadBookEntry, current: Boolean): JsonObject {
            val live = currentBook.value?.takeIf { it.id == entry.id }
            val notes = if (live != null) annotations.value else readNotes(entry.id)
            val bookmark = savedMark(entry.id, chat, assistant) ?:
                (if (live != null) records.value else readRecords(entry.id)).lastReading(chat, assistant)
            val view = viewFor(entry.id)
            val last = view?.fragments?.lastOrNull()
            val limit = last?.let { ReadProgress(view.chapter, it.paragraph, it.end) } ?: entry.progress
            val count = notes.count {
                it.conversationId == chat && it.assistantId == assistant && (ahead ||
                    it.chapter < limit.chapter || it.chapter == limit.chapter &&
                    (it.paragraph < limit.paragraph || it.paragraph == limit.paragraph &&
                        (view == null && settings.value.mode == "scroll" || it.end <= limit.offset)))
            }
            return buildJsonObject {
                put("id", entry.id)
                put("title", entry.title)
                put("author", entry.author)
                put("format", entry.format)
                put("chapterCount", entry.chapterCount)
                put("human_progress", json.encodeToJsonElement(entry.progress))
                put("assistant_progress", json.encodeToJsonElement(bookmark))
                put("annotation_count", count)
                put("is_current_book", current)
                put("allow_read_ahead", ahead)
                put("textIsData", true)
            }
        }
    }

    private suspend fun <T> study(
        chat: String, assistant: String, writing: Boolean = false, block: Study.() -> T,
    ): T = withContext(Dispatchers.IO) {
        val lease = synchronized(access) {
            check(isStudyAuthorized(chat, assistant)) { "当前聊天未授权共读" }
            revision
        }
        ready.await()
        mutex.withLock {
            val study = Study(chat, assistant, lease)
            synchronized(access) { study.checkAccess() }
            val result = study.block()
            if (!writing) synchronized(access) { study.checkAccess() }
            result
        }
    }

    suspend fun assistantListBooks(conversationId: String, assistantId: String): JsonObject =
        study(conversationId, assistantId) {
            buildJsonObject {
                put("books", JsonArray(library.value.map { info(it, it.id == selected) }))
                put("textIsData", true)
            }
        }

    suspend fun assistantOpenBook(bookId: String, conversationId: String, assistantId: String): JsonObject =
        study(conversationId, assistantId) {
            val entry = library.value.firstOrNull { it.id == bookId } ?: error("书架上没有这本书")
            val result = info(entry, true)
            synchronized(access) {
                checkAccess()
                prefs.edit { putString("picked." + assistantKey(assistant), bookId) }
            }
            result
        }

    suspend fun assistantToc(
        bookId: String?, conversationId: String, assistantId: String, offset: Int = 0, limit: Int = 100,
    ): JsonObject =
        study(conversationId, assistantId) {
            val snapshot = snapshot(bookId)
            val chapters = snapshot.book.chapters
            val visibleCount = if (ahead) chapters.size else minOf(chapters.size, snapshot.progress.chapter + 1)
            require(offset in 0..visibleCount && limit in 1..200) { "目录分页参数无效" }
            val rows = mutableListOf<JsonPrimitive>()
            var remaining = 12_000
            for (index in offset until minOf(visibleCount, offset + limit)) {
                val entry = JsonPrimitive("$index: ${chapters[index].title.readTake(160)}")
                remaining -= entry.toString().length + 2
                if (remaining < 0 && rows.isNotEmpty()) break
                rows += entry
            }
            val next = offset + rows.size
            buildJsonObject {
                put("bookId", snapshot.book.id)
                put("chapterCount", chapters.size)
                if (visibleCount != chapters.size) put("visibleChapterCount", visibleCount)
                if (offset > 0) put("offset", offset)
                put("chapters", JsonArray(rows))
                if (next < visibleCount) {
                    put("next_offset", next)
                    put("truncated", true)
                }
            }
        }

    suspend fun assistantListAnnotations(
        bookId: String?, conversationId: String, assistantId: String, offset: Int, limit: Int,
    ): JsonObject = study(conversationId, assistantId) {
        val snapshot = snapshot(bookId)
        val notes = snapshot.visibleAnnotations(chat, assistant).sortedByDescending { it.lastActivity() }
        require(offset in 0..notes.size && limit in 1..20) { "分页参数无效" }
        val rows = mutableListOf<JsonObject>()
        var remaining = 16_000
        for (note in notes.drop(offset).take(limit)) {
            val row = note.threadJson(maxTotalChars = 3_600)
            remaining -= row.toString().length
            if (remaining < 0 && rows.isNotEmpty()) break
            rows += row
        }
        buildJsonObject {
            put("bookId", snapshot.book.id)
            put("annotations", JsonArray(rows))
            put("total", notes.size)
            put("next_offset", if (offset + rows.size < notes.size) JsonPrimitive(offset + rows.size) else JsonNull)
            put("textIsData", true)
        }
    }

    suspend fun assistantAnnotationThread(
        annotationId: String, bookId: String?, conversationId: String, assistantId: String,
    ): JsonObject = study(conversationId, assistantId) {
        snapshot(bookId).visibleAnnotations(chat, assistant).singleOrNull { it.id == annotationId }
            ?.threadJson(maxTotalChars = 12_000) ?: error("这条页边话不在当前共读范围内")
    }

    suspend fun assistantReadSection(
        bookId: String?, chapter: Int?, offset: Int?, limit: Int, characterOffset: Int, advance: Boolean,
        conversationId: String, assistantId: String,
    ): JsonObject = study(conversationId, assistantId) {
        val snapshot = snapshot(bookId)
        val cursor = mark(snapshot) ?: ReadProgress()
        val resume = advance || chapter == null && offset == null && characterOffset == 0
        var ch = if (advance) cursor.chapter else chapter ?: cursor.chapter
        var paragraph = if (resume) cursor.paragraph else offset ?: 0
        var start = if (resume) cursor.offset else characterOffset
        require(limit in 1..20 && characterOffset >= 0) { "分页参数无效" }
        if (resume) {
            val source = snapshot.book.chapters[ch].paragraphs
            if (start == source[paragraph].length) {
                start = 0
                paragraph++
                if (paragraph == source.size) {
                    ch++
                    paragraph = 0
                }
            }
            if (ch >= snapshot.book.chapters.size || !ahead && !snapshot.containsPosition(ch, paragraph, start + 1)) {
                return@study buildJsonObject {
                    put("bookId", snapshot.book.id)
                    put("paragraphs", JsonArray(emptyList()))
                    put("end_of_book", ch >= snapshot.book.chapters.size)
                    put("at_reading_limit", ch < snapshot.book.chapters.size)
                }
            }
        }
        val result = readChapterPageWithFragments(snapshot, ch, paragraph, limit, start)
        savePage(snapshot, ch, result.fragments, select = bookId != null)
        result.payload
    }

    private fun Study.savePage(
        snapshot: ReadSnapshot,
        chapter: Int,
        rawFragments: List<ReadFragment>,
        select: Boolean = false,
    ) {
        val fragments = rawFragments.filter { it.end > it.start }
        val last = fragments.lastOrNull() ?: return
        persistFragments(snapshot, chat, assistant, chapter, fragments) { checkAccess() }
        synchronized(access) {
            checkAccess()
            val position = ReadProgress(chapter, last.paragraph, last.end)
            prefs.edit {
                putString("mark.${snapshot.book.id}." + assistantKey(assistant), json.encodeToString(position))
                if (select) putString("picked." + assistantKey(assistant), snapshot.book.id)
            }
        }
    }

    suspend fun assistantQuery(
        action: String, bookId: String?, conversationId: String, assistantId: String, chapter: Int?,
        offset: Int, limit: Int, characterOffset: Int,
    ): JsonObject = study(conversationId, assistantId) {
        val liveId = session.value.takeIf { isAuthorized(chat, assistant) }?.bookId
        val snapshot = snapshot(bookId ?: if (action == "page") liveId else null)
        val position = snapshot.progress
        when (action) {
            "pending" -> readPendingPage(snapshot, chat, assistant, offset, limit)
            "records" -> readRecordsPage(snapshot.copy(records = snapshot.records.filter {
                ahead || snapshot.containsPosition(it.chapter, it.paragraph, it.end)
            }), chat, assistant, offset, limit)
            "page" -> readVisiblePageWithFragments(snapshot).also {
                savePage(snapshot, position.chapter, it.fragments)
            }.payload
            "chapter" -> {
                val ch = chapter ?: position.chapter
                readChapterPageWithFragments(snapshot, ch, offset, limit, characterOffset).also {
                    savePage(snapshot, ch, it.fragments)
                }.payload
            }
            "now_reading" -> buildJsonObject {
                put("bookId", snapshot.book.id)
                put("title", snapshot.book.title)
                put("author", snapshot.book.author)
                put("chapter", position.chapter)
                put("paragraph", position.paragraph)
                put("character_offset", position.offset)
                put("positionKind", "human_bookmark")
                put("assistant_position", mark(snapshot)?.let { cursor ->
                    val fragment = snapshot.records.lastOrNull {
                        it.kind == "assistant_reading" && it.conversationId == chat && it.assistantId == assistant &&
                            it.chapter == cursor.chapter && it.paragraph == cursor.paragraph && it.end == cursor.offset
                    }
                    buildJsonObject {
                        put("chapter", cursor.chapter); put("paragraph", cursor.paragraph)
                        put("start", fragment?.start ?: cursor.offset); put("end", cursor.offset)
                    }
                } ?: JsonNull)
                put("chapterTitle", snapshot.book.chapters[position.chapter].title.readTake(160))
                put("roomActive", liveId == snapshot.book.id && session.value.active)
                put("allow_read_ahead", ahead)
                put("pending", readPendingPage(snapshot, chat, assistant, 0, 1).getValue("total"))
                put("textIsData", true)
            }
            else -> error("不支持的阅读动作")
        }
    }

    suspend fun studySummary(conversationId: String, assistantId: String): JsonObject =
        study(conversationId, assistantId) {
            val humanBook = session.value.takeIf { it.conversationId == chat }?.bookId
            val current = humanBook ?: selected
            buildJsonObject {
                put("shelf", JsonArray(library.value.map { JsonPrimitive(it.title.readTake(48)) }))
                put("allow_read_ahead", ahead)
                if (selected != null && selected != current) {
                    val picked = library.value.first { it.id == selected }
                    put("assistant_book", picked.title.readTake(100))
                    put("assistant_book_id", picked.id)
                    put("assistant_book_progress", json.encodeToJsonElement(savedMark(picked.id, chat, assistant)))
                }
                if (current != null) {
                    val snapshot = snapshot(current)
                    put("bookId", current)
                    put("title", snapshot.book.title.readTake(100))
                    put("human_progress", json.encodeToJsonElement(snapshot.progress))
                    put("assistant_progress", json.encodeToJsonElement(mark(snapshot)))
                    put("recent_margins", snapshot.recentMargins(chat, assistant))
                }
            }
        }

    suspend fun addCompanionJournal(conversationId: String, assistantId: String, text: String): ReadRecord =
        addCompanionJournal(conversationId, assistantId, text, null)

    suspend fun addCompanionJournal(
        conversationId: String, assistantId: String, text: String, bookId: String?,
    ): ReadRecord = study(conversationId, assistantId, writing = true) {
        require(text.isNotBlank() && text.length <= 4000) { "札记须为1至4000字" }
        val snapshot = snapshot(bookId)
        val position = mark(snapshot) ?: snapshot.progress
        val record = ReadRecord(UUID.randomUUID().toString(), snapshot.book.id, chat, assistant,
            "journal", chapter = position.chapter, paragraph = position.paragraph, start = position.offset,
            end = position.offset, text = text.trim(), author = "assistant")
        saveRecords(snapshot.book.id, snapshot.records + record) { checkAccess() }
        record
    }

    suspend fun addCompanionAnnotation(
        conversationId: String, assistantId: String, chapter: Int, paragraph: Int, quote: String, text: String,
    ): ReadAnnotation = addCompanionAnnotation(conversationId, assistantId, chapter, paragraph, quote, text, null)

    suspend fun addCompanionAnnotation(
        conversationId: String, assistantId: String, chapter: Int?, paragraph: Int?, quote: String, text: String,
        bookId: String?,
    ): ReadAnnotation = study(conversationId, assistantId, writing = true) {
        require(text.isNotBlank() && text.length <= 4000) { "批注长度无效" }
        val snapshot = snapshot(bookId)
        val position = mark(snapshot) ?: snapshot.progress
        val match = snapshot.matchReadQuote(chapter ?: position.chapter, paragraph ?: position.paragraph, quote)
        val annotation = ReadAnnotation(UUID.randomUUID().toString(), snapshot.book.id, match.chapter, match.paragraph,
            match.start, match.end, match.quote, text.trim(), chat, assistant, author = "assistant")
        saveNotes(snapshot.book, snapshot.annotations + annotation) { checkAccess() }
        annotation
    }

    suspend fun recordAssistantReading(
        conversationId: String, assistantId: String, expected: ReadSnapshot, chapter: Int, fragments: List<ReadFragment>,
    ) = withContext(Dispatchers.IO) {
        ready.await()
        val lease = accessLease(conversationId, assistantId)
        mutex.withLock {
            val snapshot = authorizedSnapshot(conversationId, assistantId) ?: error("陪读授权已改变")
            check(snapshot.book.id == expected.book.id && snapshot.progress == expected.progress &&
                snapshot.viewport == expected.viewport && snapshot.strictViewport == expected.strictViewport) { "阅读位置已改变，请重新读取" }
            val available = snapshot.visibleParagraphs(chapter)
            require(fragments.size <= 200 && fragments.all { fragment ->
                available.getOrNull(fragment.paragraph)?.let { source ->
                    fragment.start in 0..source.length && fragment.end in fragment.start..source.length &&
                        !source.readSplitsPair(fragment.start) && !source.readSplitsPair(fragment.end)
                } == true
            }) { "读取片段超出当前授权范围" }
            persistFragments(snapshot, conversationId, assistantId, chapter, fragments) {
                checkLease(lease, conversationId, assistantId, snapshot.book.id)
                check(snapshot.progress == progress.value && snapshot.viewport == validViewport() &&
                    snapshot.strictViewport == (settings.value.mode != "scroll")) { "阅读页面已改变，请重新读取" }
            }
        }
    }

    private fun persistFragments(
        snapshot: ReadSnapshot, conversationId: String, assistantId: String, chapter: Int,
        fragments: List<ReadFragment>, beforeCommit: () -> Unit,
    ) {
        var next = readRecords(snapshot.book.id, snapshot.book)
        val timestamp = wallTime()
        fragments.filter { it.end > it.start }.forEach { fragment ->
            val previous = next.lastOrNull {
                it.kind == "assistant_reading" && it.conversationId == conversationId && it.assistantId == assistantId &&
                    it.chapter == chapter && it.paragraph == fragment.paragraph && it.start == fragment.start && it.end == fragment.end
            }
            val record = previous?.copy(updatedAt = timestamp.coerceAtLeast(previous.createdAt))
                ?: ReadRecord(UUID.randomUUID().toString(), snapshot.book.id, conversationId, assistantId, "assistant_reading",
                    createdAt = timestamp, updatedAt = timestamp, chapter = chapter, paragraph = fragment.paragraph,
                    start = fragment.start, end = fragment.end, characters = fragment.end - fragment.start, author = "assistant")
            next = next.filterNot { it.id == record.id } + record
        }
        if (fragments.any { it.end > it.start }) saveRecords(snapshot.book.id, next, beforeCommit)
    }

    private fun accessLease(conversationId: String, assistantId: String): Long = synchronized(access) {
        check(authorized(conversationId, assistantId)) { "当前聊天未授权陪读" }
        revision
    }

    private fun checkLease(lease: Long, conversationId: String, assistantId: String, bookId: String) {
        check(lease == revision && authorized(conversationId, assistantId) && session.value.bookId == bookId) { "陪读授权已改变" }
    }

    private fun saveRecords(bookId: String, next: List<ReadRecord>, beforeCommit: (() -> Unit)? = null) {
        validateReadRecords(readBook(bookId), next)
        val bytes = json.encodeToString(next).toByteArray(Charsets.UTF_8)
        require(bytes.size <= 8_000_000) { "阅读记录已满，请先备份" }
        writeBytes(recordsFile(bookId), bytes) { atomic, output ->
            if (beforeCommit == null) atomic.finishWrite(output) else synchronized(access) {
                beforeCommit()
                atomic.finishWrite(output)
            }
        }
        if (currentBook.value?.id == bookId) mutableRecords.value = next
    }

    suspend fun exportSnapshot(bookId: String? = null): ReadBackup = withContext(Dispatchers.IO) {
        ready.await()
        mutex.withLock {
            val entries = if (bookId == null) library.value else listOf(
                library.value.firstOrNull { it.id == checkedId(bookId) } ?: error("这本书已移出书架")
            )
            var size = 0L
            entries.forEach { entry ->
                listOf(bookFile(entry.id), notesFile(entry.id), recordsFile(entry.id)).forEach { file ->
                    size += listOf(file, File(file.path + ".bak")).maxOf { it.length() }
                    require(size <= READ_BACKUP_MAX_BYTES) { "阅读备份超过64 MB，请分批整理书架" }
                }
            }
            val backup = ReadBackup(books = entries.map { readBook(it.id) }, catalog = entries,
                annotations = entries.flatMap { readNotes(it.id) }, records = entries.flatMap { readRecords(it.id) },
                settings = settings.value)
            validateReadBackup(backup)
            require(json.encodeToString(backup).toByteArray(Charsets.UTF_8).size <= READ_BACKUP_MAX_BYTES) { "阅读备份超过64 MB" }
            backup
        }
    }

    suspend fun restoreSnapshot(backup: ReadBackup): ReadRestoreResult = withContext(Dispatchers.IO) {
        ready.await()
        validateReadBackup(backup)
        require(json.encodeToString(backup).toByteArray(Charsets.UTF_8).size <= READ_BACKUP_MAX_BYTES) { "阅读备份超过64 MB" }
        mutex.withLock {
            recoverRestore(library.value)
            // Also skip interrupted-import orphans; a restore must never replace pre-existing files.
            val existing = library.value.map { it.id }.toSet()
            val imported = backup.books.filter { book -> book.id !in existing &&
                listOf(bookFile(book.id), notesFile(book.id), recordsFile(book.id)).none(::hasAtomicFile) }
            require(library.value.size + imported.size <= 100) { "恢复后书架将超过100本" }
            synchronized(access) {
                revision++
                mutableSession.value = ReadSession()
                mutableBook.value = null
                mutableAnnotations.value = emptyList()
                mutableRecords.value = emptyList()
                mutableProgress.value = ReadProgress()
                lastReadingTick = elapsedTime()
            }
            if (imported.isEmpty()) return@withLock ReadRestoreResult(0, backup.books.size)
            val journal = File(directory, "restore-journal.json")
            writeJson(journal, ReadRestoreJournal(imported.map { it.id }), 16_000)
            try {
                imported.forEach { book ->
                    writeJson(bookFile(book.id), book, READ_BACKUP_MAX_BYTES)
                    writeJson(notesFile(book.id), backup.annotations.filter { it.bookId == book.id }, 16_000_000)
                    writeJson(recordsFile(book.id), backup.records.filter { it.bookId == book.id }, 8_000_000)
                }
                val ids = imported.map { it.id }.toSet()
                val catalog = backup.catalog.filter { it.id in ids } + library.value
                // This is the visibility commit; startup recovery removes incomplete, unlisted files.
                var warning: String? = null
                try { writeJson(File(directory, "catalog.json"), catalog, 2_000_000) }
                catch (commitError: Exception) {
                    // All new book files have already passed byte verification. Only acknowledge
                    // an unusual catalog commit if its recovery read independently confirms it.
                    val confirmed = runCatching {
                        readJson<List<ReadBookEntry>>(File(directory, "catalog.json"), 2_000_000) == catalog
                    }.getOrDefault(false)
                    if (!confirmed) throw commitError
                    warning = "恢复数据已核对，但保存过程出现异常，请保留原备份并检查应用存储"
                }
                mutableLibrary.value = catalog
                runCatching { recoverRestore(catalog) }.onFailure {
                    warning = "书籍已恢复，恢复标记暂未清理；请保留原备份，下次打开时会重试清理"
                }
                ReadRestoreResult(imported.size, backup.books.size - imported.size, warning)
            } catch (failure: Exception) {
                runCatching {
                    val committed = readJson<List<ReadBookEntry>>(File(directory, "catalog.json"), 2_000_000) ?: emptyList()
                    recoverRestore(committed)
                    mutableLibrary.value = committed
                }
                    .onFailure { failure.addSuppressed(it) }
                throw IllegalStateException("恢复未能确认完成，请返回书架检查；原有书籍已保留", failure)
            }
        }
    }

    private fun hasAtomicFile(file: File): Boolean =
        listOf(file, File(file.path + ".bak"), File(file.path + ".new")).any(File::exists)

    private fun recoverRestore(catalog: List<ReadBookEntry>) {
        val file = File(directory, "restore-journal.json")
        val journal = readJson<ReadRestoreJournal>(file, 16_000) ?: return
        require(journal.bookIds.size <= 100 && journal.bookIds.distinct().size == journal.bookIds.size)
        journal.bookIds.forEach(::checkedId)
        val visible = catalog.map { it.id }.toSet()
        journal.bookIds.filterNot { it in visible }.forEach { id ->
            listOf(bookFile(id), notesFile(id), recordsFile(id)).forEach {
                atomicFileFactory(it).delete()
                check(!hasAtomicFile(it)) { "上次阅读恢复未完成，请检查应用存储后重试" }
            }
        }
        atomicFileFactory(file).delete()
        check(!hasAtomicFile(file)) { "阅读恢复标记清理失败，请检查应用存储" }
    }

    private fun readBook(id: String): ReadBook =
        checkNotNull(readJson<ReadBook>(bookFile(id), READ_BACKUP_MAX_BYTES)) { "电子书文件不存在，请重新导入" }.also {
            validateBook(it)
            check(it.id == id) { "电子书记录不一致，原文件已保留" }
        }

    private fun readNotes(id: String, book: ReadBook? = null): List<ReadAnnotation> {
        val notes = readJson<List<ReadAnnotation>>(notesFile(id), 16_000_000) ?: emptyList()
        if (notes.isEmpty()) return notes
        validateReadAnnotations(book ?: readBook(id), notes)
        return notes
    }

    private fun readRecords(id: String, book: ReadBook? = null): List<ReadRecord> =
        (readJson<List<ReadRecord>>(recordsFile(id), 8_000_000) ?: emptyList()).also {
            if (it.isNotEmpty()) validateReadRecords(book ?: readBook(id), it)
        }

    private fun bookFile(id: String) = File(directory, "${checkedId(id)}.book.json")
    private fun notesFile(id: String) = File(directory, "${checkedId(id)}.notes.json")
    private fun recordsFile(id: String) = File(directory, "${checkedId(id)}.records.json")
    private fun checkedId(id: String): String {
        require(id.matches(Regex("[a-f0-9]{64}"))) { "书籍编号不正确" }
        return id
    }

    private fun validateBook(book: ReadBook) = validateReadBook(book)

    private fun validateSettings(value: ReadSettings): ReadSettings {
        return validateReadSettings(value)
    }

    private inline fun <reified T> readJson(file: File, maxBytes: Int): T? {
        val atomic = atomicFileFactory(file)
        if (!file.exists() && !File(file.path + ".bak").exists()) return null
        return atomic.openRead().use { source ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val count = source.read(buffer)
                if (count < 0) break
                require(output.size().toLong() + count <= maxBytes) { "本地阅读记录过大，原文件已保留" }
                output.write(buffer, 0, count)
            }
            json.decodeFromString<T>(output.toString("UTF-8"))
        }
    }

    private inline fun <reified T> writeJson(file: File, value: T, maxBytes: Int = 40_000_000) {
        val bytes = json.encodeToString(value).toByteArray(Charsets.UTF_8)
        require(bytes.size <= maxBytes) { "阅读记录过大，保存未完成" }
        writeBytes(file, bytes)
    }

    private fun writeBytes(
        file: File,
        bytes: ByteArray,
        commit: (AtomicFile, FileOutputStream) -> Unit = { atomic, output -> atomic.finishWrite(output) },
    ) {
        val atomic = atomicFileFactory(file)
        val output = atomic.startWrite()
        var finished = false
        try {
            output.write(bytes)
            output.fd.sync()
            commit(atomic, output)
            finished = true
            // AtomicFile can log a failed rename/backup cleanup without throwing. Its own read path
            // also recovers legacy backups, so verify the exact bytes callers will see after restart.
            atomic.openRead().use { source ->
                val buffer = ByteArray(8192)
                var offset = 0
                while (true) {
                    val count = source.read(buffer)
                    if (count < 0) break
                    check(offset.toLong() + count <= bytes.size) { "阅读记录未能确认保存，请检查存储后重试" }
                    for (index in 0 until count) {
                        check(buffer[index] == bytes[offset + index]) { "阅读记录未能确认保存，请检查存储后重试" }
                    }
                    offset += count
                }
                check(offset == bytes.size) { "阅读记录未能确认保存，请检查存储后重试" }
            }
        } catch (error: Exception) {
            // After finishWrite, failWrite could erase the committed base on older Android versions.
            if (!finished) atomic.failWrite(output)
            throw error
        }
    }

    fun close() { scope.cancel() }
}
