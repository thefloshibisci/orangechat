/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.service

import me.rerere.rikkahub.data.files.attachmentReferenceGuard

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.plugin.provider.TurnImageScope
import java.io.Closeable
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.uuid.Uuid

private const val TAG = "ConversationSession"
private const val IDLE_TIMEOUT_MS = 5_000L

class ConversationSession(
    val id: Uuid,
    initial: Conversation,
    private val scope: CoroutineScope,
    private val idleTimeoutMs: Long = IDLE_TIMEOUT_MS,
    private val debugLog: (String) -> Unit = { message ->
        Log.d(TAG, message)
        Unit
    },
    private val onGenerationIdle: (Uuid) -> Unit = {},
    private val onIdle: (Uuid) -> Unit,
) {
    private val lastAccessOrder = AtomicLong(0L)
    internal val lastAccessed: Long get() = lastAccessOrder.get()
    internal fun touch(order: Long) {
        lastAccessOrder.set(order)
    }
    val messageQueue = MessageQueue()
    private var queueDispatchBarriers = 0
    private val queueBarrierState = MutableStateFlow(0)
    private var cleanedUp = false
    // 会话状态
    val state = MutableStateFlow(initial)
    private val deleted = AtomicBoolean(false)
    val isDeleted: Boolean get() = deleted.get()
    internal var persistedConversation: Conversation? = null
    internal val messageJournal = ConversationMessageJournal()
    private val lifecycleEpoch = AtomicLong(0)
    internal val epoch: Long get() = lifecycleEpoch.get()

    /** Message snapshots never own request controls. Resolve them at the atomic publish point. */
    internal fun publishMessageSnapshot(snapshot: Conversation) {
        state.update { current ->
            if (current.messageNodesLoaded) snapshot.copy(config = current.config) else snapshot
        }
    }

    internal fun requireActive() {
        if (isDeleted) throw CancellationException("Conversation was deleted")
    }

    internal fun markDeleted(): List<Job> {
        val jobs = synchronized(this) {
            deleted.set(true)
            lifecycleEpoch.incrementAndGet()
            activeJobs.toList()
        }
        messageQueue.clear()
        jobs.asReversed().forEach { it.cancel() }
        return jobs
    }

    internal suspend fun initialize(
        load: suspend () -> Conversation?,
        create: suspend () -> Conversation,
    ): Conversation = withStateLock {
        if (!state.value.messageNodesLoaded) {
            val saved = load()
            val loaded = saved ?: create()
            require(loaded.id == id)
            loaded.requireMessageNodesLoaded()
            messageJournal.invalidate()
            persistedConversation = saved
            state.value = loaded
        }
        state.value
    }

    /** Keep the flow and references held by open screens alive across Undo. */
    internal suspend fun restore(persist: suspend () -> Conversation) = withContext(NonCancellable) {
        withRefSuspend {
            saveMutex.withLock {
                check(!isGenerating) { "会话仍在生成，请稍后恢复。" }
                val restored = persist()
                require(restored.id == id)
                restored.requireMessageNodesLoaded()
                lifecycleEpoch.incrementAndGet()
                messageJournal.invalidate()
                persistedConversation = restored
                state.value = restored
                synchronized(this@ConversationSession) {
                    cleanedUp = false
                    deleted.set(false)
                }
            }
        }
    }

    internal fun reopenAfterFailedDelete() {
        check(!isGenerating)
        synchronized(this) {
            cleanedUp = false
            deleted.set(false)
        }
    }

    internal suspend fun deleteAndAwait(persistDeletion: suspend () -> Unit) = withContext(NonCancellable) {
        val jobs = markDeleted()
        jobs.forEach { it.join() }
        saveMutex.withLock {
            persistDeletion()
            persistedConversation = null
            messageJournal.invalidate()
            state.value = state.value.copy(messageNodes = emptyList(), chatSuggestions = emptyList())
            cleanup()
        }
    }

    // 原子引用计数
    private val refCount = AtomicInteger(0)

    // 处理状态（如 OCR 识别中）
    val processingStatus = MutableStateFlow<String?>(null)

    // 生成任务（内聚在 session 中）
    private val _generationJob = MutableStateFlow<Job?>(null)
    private val activeJobs = mutableSetOf<Job>()
    val generationJob: StateFlow<Job?> = _generationJob.asStateFlow()
    val isGenerating: Boolean get() = synchronized(this) { activeJobs.any { !it.isCompleted } }
    val isInUse: Boolean get() = synchronized(this) {
        refCount.get() > 0 || isGenerating || queueDispatchBarriers > 0 || messageQueue.hasPendingOrInFlight
    }

    /**
     * 保存互斥锁：保护"读取最新对话状态 -> 修改 messageNodes -> 落库"这一整段操作的原子性。
     *
     * 主消息生成(sendMessage)、语音通话挂断反馈(notifyVoiceCallDeclined)、标题生成(generateTitle)、
     * 建议生成(generateSuggestion)、重新生成(regenerateAtMessage)、工具审批(handleToolApproval)
     * 都可能对同一个 conversationId 并发触发保存 —— 它们各自都是"读旧对话 -> 追加/修改自己那部分 -> 整体存"，
     * 如果不加锁，谁后存谁就会把对方刚写入的消息覆盖掉。
     *
     * 这个锁只包裹"读-改-存"这个原子动作本身，不包裹耗时的 AI 生成请求过程，
     * 避免辅助任务（标题/建议/语音反馈）因为长时间持锁而互相卡住。
     */
    val saveMutex = Mutex()

    /** Keep this session alive while serializing database loads and state/metadata saves. */
    internal suspend fun <T> withStateLock(block: suspend () -> T): T = withRefSuspend {
        attachmentReferenceGuard.beginWrite().use {
            saveMutex.withLock { requireActive(); block() }
        }
    }

    /** Persist only metadata, then patch the latest state without replacing in-flight messages. */
    internal suspend fun saveGeneratedTitle(
        title: String,
        expectedEpoch: Long = epoch,
        persist: suspend () -> Boolean,
    ) {
        withStateLock {
            if (epoch != expectedEpoch) return@withStateLock
            if (persist()) state.value = state.value.copy(title = title)
        }
    }

    internal suspend fun saveGeneratedSuggestions(
        suggestions: List<String>,
        expectedEpoch: Long = epoch,
        persist: suspend () -> Boolean,
    ) {
        withStateLock {
            if (epoch != expectedEpoch) return@withStateLock
            if (persist()) state.value = state.value.copy(chatSuggestions = suggestions)
        }
    }

    // 空闲检查任务
    private var idleCheckJob: Job? = null
    // 人工工具审批暂停期间保留同轮临时图片作用域；完成/取消/重生成/切分支/清理时关闭。
    private var pausedTurnImageScope: TurnImageScope? = null

    fun parkTurnImageScope(scope: TurnImageScope) {
        val replaced = synchronized(this) {
            if (isDeleted || cleanedUp) {
                scope
            } else {
                val old = pausedTurnImageScope
                pausedTurnImageScope = scope
                old.takeIf { it !== scope }
            }
        }
        replaced?.close()
    }

    fun takePausedTurnImageScope(expectedBranchAnchor: String): TurnImageScope? {
        var stale: TurnImageScope? = null
        val matched = synchronized(this) {
            val current = pausedTurnImageScope
            pausedTurnImageScope = null
            if (current != null && !current.isClosed && current.branchAnchorId == expectedBranchAnchor) {
                current
            } else {
                stale = current
                null
            }
        }
        stale?.close()
        return matched
    }

    fun clearPausedTurnImageScope() {
        val current = synchronized(this) {
            pausedTurnImageScope.also { pausedTurnImageScope = null }
        }
        current?.close()
    }

    fun acquire(): Int = refCount.incrementAndGet().also {
        cancelIdleCheck()
        debugLog("acquire $id (refs=$it)")
    }

    fun release(): Int = refCount.decrementAndGet().also {
        debugLog("release $id (refs=$it)")
        if (it <= 0) scheduleIdleCheck()
    }

    // 作用域 API - 短请求（REST）
    inline fun <T> withRef(block: () -> T): T {
        acquire()
        try {
            return block()
        } finally {
            release()
        }
    }

    // 作用域 API - 长连接（SSE、挂起函数）
    suspend inline fun <T> withRefSuspend(block: () -> T): T {
        acquire()
        try {
            return block()
        } finally {
            release()
        }
    }

    fun setJob(job: Job?, cancelPrevious: Boolean = true) {
        val registration = synchronized(this) {
            if (isDeleted || cleanedUp) null else registerJobLocked(job, cancelPrevious)
        }
        if (registration == null) job?.cancel() else finishJobRegistration(registration)
    }

    fun getJob(): Job? = _generationJob.value

    fun cancelJobs(): List<Job> {
        clearPausedTurnImageScope()
        return synchronized(this) { activeJobs.toList() }.also { jobs ->
            jobs.asReversed().forEach { it.cancel() }
        }
    }

    private data class JobRegistration(val job: Job?, val previous: Job?, val attachmentWrite: AutoCloseable?)

    /** The caller owns the one generation monitor; registration itself never invokes completion callbacks. */
    private fun registerJobLocked(job: Job?, cancelPrevious: Boolean): JobRegistration {
        val previous = _generationJob.value.takeIf { cancelPrevious && it !== job }
        _generationJob.value = job
        val attachmentWrite = if (job != null && activeJobs.add(job)) {
            // Tool-generated attachments can exist before their first persisted checkpoint.
            attachmentReferenceGuard.beginWrite()
        } else null
        if (job != null) cancelIdleCheck()
        return JobRegistration(job, previous, attachmentWrite)
    }

    private fun finishJobRegistration(registration: JobRegistration) {
        registration.previous?.cancel()
        val job = registration.job ?: return
        job.invokeOnCompletion {
            registration.attachmentWrite?.close()
            val wake = synchronized(this) {
                activeJobs.remove(job)
                if (_generationJob.value === job) _generationJob.value = null
                if (!cleanedUp && !isDeleted && refCount.get() <= 0 && !isInUse) scheduleIdleCheck()
                !isDeleted && !cleanedUp && !isGenerating && queueDispatchBarriers == 0
            }
            // A replaced job cannot clear its replacement, and wakeups never run under this monitor.
            if (wake) onGenerationIdle(id)
        }
    }

    /** Stop/structural edits hold this barrier through their final state checkpoint. */
    internal fun blockQueueDispatch(): Closeable {
        synchronized(this) {
            queueDispatchBarriers++
            queueBarrierState.value = queueDispatchBarriers
            cancelIdleCheck()
        }
        val closed = AtomicBoolean(false)
        return Closeable {
            if (closed.compareAndSet(false, true)) {
                val wake = synchronized(this) {
                    queueDispatchBarriers--
                    queueBarrierState.value = queueDispatchBarriers
                    if (!isInUse && refCount.get() <= 0) scheduleIdleCheck()
                    !isDeleted && !cleanedUp && queueDispatchBarriers == 0 && !isGenerating
                }
                if (wake) onGenerationIdle(id)
            }
        }
    }

    internal suspend fun awaitQueueDispatchUnblocked() {
        queueBarrierState.first { it == 0 }
    }

    internal data class SubmitResult(
        val message: QueuedMessage,
        val immediateJob: Job? = null,
    )

    private fun canDispatchNowLocked(): Boolean = !isDeleted && !cleanedUp && queueDispatchBarriers <= 0 &&
        !isGenerating && state.value.messageNodesLoaded && state.value.currentMessages.none { message ->
            message.getTools().any { it.isPending || it.canResumeExecution }
        }

    /** Dispatches directly to in-flight when idle and loaded so normal sends never flash the queue panel. */
    internal fun submitMessage(
        enqueuePending: () -> QueuedMessage?,
        enqueueInFlight: () -> QueuedMessage?,
        createJob: (QueuedMessage) -> Job,
    ): SubmitResult? {
        var failed: Pair<QueuedMessage, Throwable>? = null
        var immediateRegistration: JobRegistration? = null
        val queued = synchronized(this) {
            if (isDeleted || cleanedUp) return@synchronized null
            // A fresh send after stopping an empty queue is explicit intent to continue.
            // A manually paused backlog remains paused until the user resumes it.
            if (messageQueue.state.value.messages.isEmpty()) messageQueue.resume()
            if (canDispatchNowLocked()) {
                enqueueInFlight()?.let { direct ->
                    try {
                        immediateRegistration = registerJobLocked(createJob(direct), cancelPrevious = false)
                    } catch (error: Throwable) {
                        failed = direct to error
                    }
                    return@synchronized direct
                }
            }
            enqueuePending()
        }
        failed?.let { (message, error) ->
            messageQueue.pause()
            messageQueue.complete(message.id, error = error)
            throw error
        }
        queued ?: return null
        immediateRegistration?.let { registration ->
            finishJobRegistration(registration)
            return SubmitResult(queued, registration.job)
        }
        return SubmitResult(queued, null)
    }

    /** Atomically reserve the FIFO head and register an unstarted job before another producer can claim. */
    internal fun dispatchNextQueuedMessage(createJob: (QueuedMessage) -> Job): Job? {
        var failed: Pair<QueuedMessage, Throwable>? = null
        val registration = synchronized(this) {
            if (!canDispatchNowLocked()) return@synchronized null
            val queued = messageQueue.takeNext() ?: return@synchronized null
            try {
                registerJobLocked(createJob(queued), cancelPrevious = false)
            } catch (error: Throwable) {
                failed = queued to error
                null
            }
        }
        failed?.let { (message, error) ->
            messageQueue.pause()
            messageQueue.complete(message.id, error = error)
            throw error
        }
        registration ?: return null
        finishJobRegistration(registration)
        return registration.job
    }

    /**
     * 原子地尝试把 newJob 注册为当前会话的生成任务，仅当当前没有生成任务在进行时才成功。
     * 用于主动消息/激进模式等"低优先级"生成源：如果已有生成在跑（无论是正常聊天还是
     * 另一路主动消息），直接返回 false，调用方应放弃本次触发，而不是排队等待。
     *
     * 与 setJob() 的区别：setJob() 是明确替换旧任务（例如重新生成），普通发送进入队列；
     * tryClaimGeneration() 是"礼貌性尝试"，用于不应该打断
     * 已有生成的低优先级场景。
     *
     * 注意：调用方在拿不到 Job 引用（返回 false）时，应打印包含 conversationId 的 debug
     * 日志说明"因为会话正在生成中，跳过本次触发"，方便排查。
     */
    fun tryClaimGeneration(newJob: Job): Boolean {
        val registration = synchronized(this) {
            if (isDeleted || cleanedUp || isGenerating || queueDispatchBarriers > 0 ||
                messageQueue.hasPendingOrInFlight) null else registerJobLocked(newJob, cancelPrevious = false)
        } ?: return false
        finishJobRegistration(registration)
        return true
    }

    private fun scheduleIdleCheck() {
        if (cleanedUp || isDeleted) return
        idleCheckJob?.cancel()
        idleCheckJob = scope.launch {
            delay(idleTimeoutMs)
            if (!isInUse) {
                onIdle(id)
            }
        }
    }

    private fun cancelIdleCheck() {
        idleCheckJob?.cancel()
        idleCheckJob = null
    }

    fun cleanup() {
        val (jobs, parkedScope) = synchronized(this) {
            cleanedUp = true
            _generationJob.value = null
            idleCheckJob?.cancel()
            idleCheckJob = null
            val scopeToClose = pausedTurnImageScope
            pausedTurnImageScope = null
            activeJobs.toList() to scopeToClose
        }
        parkedScope?.close()
        messageQueue.clear()
        jobs.asReversed().forEach { it.cancel() }
    }
}

/** Serialize approval saves without cancelling an earlier approval decision. */
internal suspend fun afterPreviousGeneration(previous: Job?, block: suspend () -> Unit) {
    try {
        previous?.join()
        block()
    } catch (e: CancellationException) {
        previous?.cancel()
        withContext(NonCancellable) { previous?.join() }
        throw e
    }
}
