/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.imggen

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.cachedIn
import androidx.paging.map
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import me.rerere.ai.provider.ImageEditParams
import me.rerere.ai.provider.ImageGenerationParams
import me.rerere.ai.provider.ProviderManager
import me.rerere.ai.ui.ImageAspectRatio
import me.rerere.ai.ui.ImageGenerationItem
import me.rerere.ai.ui.ImageGenerationQuality
import me.rerere.common.android.appTempFolder
import me.rerere.rikkahub.data.ai.tools.ImageFaceLockPrompt
import me.rerere.rikkahub.data.datastore.ImagePersonaReference
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.datastore.findModelById
import me.rerere.rikkahub.data.datastore.findProvider
import me.rerere.rikkahub.data.db.entity.GenMediaEntity
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.data.repository.GenMediaRepository
import me.rerere.rikkahub.plugin.imagehub.ImageHubProducers
import me.rerere.rikkahub.plugin.imagehub.ImageHubService
import java.io.File
import kotlin.coroutines.cancellation.CancellationException
import kotlin.uuid.Uuid

@Serializable
data class GeneratedImage(
    val id: Int,
    val prompt: String,
    val filePath: String,
    val timestamp: Long,
    val model: String
)

private fun GenMediaEntity.toGeneratedImage(filesManager: FilesManager): GeneratedImage {
    val imagesDir = filesManager.getImagesDir()
    val fullPath = File(imagesDir, this.path.removePrefix("images/")).absolutePath

    return GeneratedImage(
        id = this.id,
        prompt = this.prompt,
        filePath = fullPath,
        timestamp = this.createAt,
        model = this.modelId
    )
}

class ImgGenVM(
    context: Application,
    val settingsStore: SettingsStore,
    val providerManager: ProviderManager,
    val genMediaRepository: GenMediaRepository,
    private val filesManager: FilesManager,
    private val imageHubService: ImageHubService? = null,
) : AndroidViewModel(context) {
    private val _prompt = MutableStateFlow("")
    val prompt: StateFlow<String> = _prompt

    private val _numberOfImages = MutableStateFlow(1)
    val numberOfImages: StateFlow<Int> = _numberOfImages

    private val _aspectRatio = MutableStateFlow(settingsStore.settingsFlow.value.imageGenerationAspectRatio)
    val aspectRatio: StateFlow<ImageAspectRatio> = _aspectRatio
    private var aspectRatioChanged = false

    private val _quality = MutableStateFlow(settingsStore.settingsFlow.value.imageGenerationQuality)
    val quality: StateFlow<ImageGenerationQuality> = _quality
    private var qualityChanged = false

    private val _selectedFaceLockRoles = MutableStateFlow<Set<String>>(emptySet())
    val selectedFaceLockRoles: StateFlow<Set<String>> = _selectedFaceLockRoles

    init {
        // The chosen ratio and quality are saved defaults shared with the chat generate_image tool.
        viewModelScope.launch {
            val saved = settingsStore.settingsFlowRaw.first()
            // A delayed disk read must not undo a choice already made on this screen.
            if (!aspectRatioChanged) _aspectRatio.value = saved.imageGenerationAspectRatio
            if (!qualityChanged) _quality.value = saved.imageGenerationQuality
        }
    }

    private val _isGenerating = MutableStateFlow(false)
    val isGenerating: StateFlow<Boolean> = _isGenerating
    private var cancelJob: Job? = null

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    private val _currentGeneratedImages = MutableStateFlow<List<GeneratedImage>>(emptyList())
    val currentGeneratedImages: StateFlow<List<GeneratedImage>> = _currentGeneratedImages

    private val _referenceImages = MutableStateFlow<List<String>>(emptyList())
    val referenceImages: StateFlow<List<String>> = _referenceImages

    val pager = Pager(
        config = PagingConfig(pageSize = 20, enablePlaceholders = false),
        pagingSourceFactory = { genMediaRepository.getAllMedia() }
    )
    val generatedImages: Flow<PagingData<GeneratedImage>> = pager.flow
        .map { pagingData ->
            pagingData.map { entity -> entity.toGeneratedImage(filesManager) }
        }
        .cachedIn(viewModelScope)

    fun updatePrompt(prompt: String) {
        _prompt.value = prompt
    }

    fun updateNumberOfImages(count: Int) {
        _numberOfImages.value = count.coerceIn(1, 4)
    }

    fun updateAspectRatio(aspectRatio: ImageAspectRatio) {
        aspectRatioChanged = true
        _aspectRatio.value = aspectRatio
        viewModelScope.launch {
            settingsStore.update { it.copy(imageGenerationAspectRatio = aspectRatio) }
        }
    }

    fun updateQuality(quality: ImageGenerationQuality) {
        qualityChanged = true
        _quality.value = quality
        viewModelScope.launch {
            settingsStore.update { it.copy(imageGenerationQuality = quality) }
        }
    }

    fun toggleFaceLockRole(roleKey: String) {
        _selectedFaceLockRoles.value = if (roleKey in _selectedFaceLockRoles.value) {
            _selectedFaceLockRoles.value - roleKey
        } else {
            _selectedFaceLockRoles.value + roleKey
        }
    }

    fun resolvePersonaImageFile(storedPath: String): File? =
        filesManager.resolvePersonaReferenceFile(storedPath)

    fun addPersonaReferenceImages(roleKey: String, uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            try {
                val currentSettings = settingsStore.settingsFlow.first()
                val existing = currentSettings.imageGenerationPersonaRefs
                    .firstOrNull { it.roleKey == roleKey }
                val existingValid = existing?.imagePaths.orEmpty()
                    .filter { filesManager.resolvePersonaReferenceFile(it) != null }
                val remaining = (ImagePersonaReference.MAX_IMAGES_PER_ROLE - existingValid.size)
                    .coerceAtLeast(0)
                if (remaining == 0) {
                    _error.value = "每个角色最多上传 ${ImagePersonaReference.MAX_IMAGES_PER_ROLE} 张人设参考图"
                    return@launch
                }
                val savedPaths = mutableListOf<String>()
                var firstFailure: String? = null
                for (uri in uris.take(remaining)) {
                    runCatching {
                        filesManager.savePersonaReferenceFromUri(uri)
                    }.onSuccess { storedPath ->
                        savedPaths.add(storedPath)
                    }.onFailure { err ->
                        if (err is CancellationException) throw err
                        Log.e(TAG, "Failed to save persona reference image", err)
                        if (firstFailure == null) firstFailure = err.message
                    }
                }
                if (savedPaths.isNotEmpty()) {
                    settingsStore.update { old ->
                        val others = old.imageGenerationPersonaRefs.filterNot { it.roleKey == roleKey }
                        val prev = old.imageGenerationPersonaRefs.firstOrNull { it.roleKey == roleKey }
                        val mergedPaths = (prev?.imagePaths.orEmpty().filter {
                            filesManager.resolvePersonaReferenceFile(it) != null
                        } + savedPaths).distinct().take(ImagePersonaReference.MAX_IMAGES_PER_ROLE)
                        val updatedEntry = ImagePersonaReference(
                            roleKey = roleKey,
                            imagePaths = mergedPaths,
                            appearanceNote = prev?.appearanceNote.orEmpty(),
                        )
                        old.copy(imageGenerationPersonaRefs = others + updatedEntry)
                    }
                }
                if (firstFailure != null && savedPaths.isEmpty()) {
                    _error.value = firstFailure
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.e(TAG, "addPersonaReferenceImages failed", e)
                _error.value = e.message ?: "上传人设参考图失败"
            }
        }
    }

    fun removePersonaReferenceImage(roleKey: String, storedPath: String) {
        viewModelScope.launch {
            try {
                filesManager.deletePersonaReferenceFile(storedPath)
                var remainingCount = 0
                settingsStore.update { old ->
                    val others = old.imageGenerationPersonaRefs.filterNot { it.roleKey == roleKey }
                    val prev = old.imageGenerationPersonaRefs.firstOrNull { it.roleKey == roleKey }
                    val updatedPaths = prev?.imagePaths.orEmpty().filterNot { it == storedPath }
                    remainingCount = updatedPaths.size
                    val updatedList = if (updatedPaths.isEmpty() && prev?.appearanceNote.isNullOrBlank()) {
                        others
                    } else {
                        others + ImagePersonaReference(
                            roleKey = roleKey,
                            imagePaths = updatedPaths,
                            appearanceNote = prev?.appearanceNote.orEmpty(),
                        )
                    }
                    old.copy(imageGenerationPersonaRefs = updatedList)
                }
                if (remainingCount == 0) {
                    _selectedFaceLockRoles.value = _selectedFaceLockRoles.value - roleKey
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.e(TAG, "removePersonaReferenceImage failed", e)
                _error.value = e.message ?: "删除人设参考图失败"
            }
        }
    }

    fun updatePersonaAppearanceNote(roleKey: String, note: String) {
        val trimmed = note.take(300)
        viewModelScope.launch {
            settingsStore.update { old ->
                val others = old.imageGenerationPersonaRefs.filterNot { it.roleKey == roleKey }
                val prev = old.imageGenerationPersonaRefs.firstOrNull { it.roleKey == roleKey }
                val paths = prev?.imagePaths.orEmpty()
                val updatedList = if (paths.isEmpty() && trimmed.isBlank()) {
                    others
                } else {
                    others + ImagePersonaReference(
                        roleKey = roleKey,
                        imagePaths = paths,
                        appearanceNote = trimmed,
                    )
                }
                old.copy(imageGenerationPersonaRefs = updatedList)
            }
        }
    }

    fun useGeneratedImageAsReference(filePath: String) {
        viewModelScope.launch {
            val copied = withContext(Dispatchers.IO) {
                runCatching {
                    val src = File(filePath)
                    require(src.isFile && src.length() > 0L)
                    val ext = src.extension.lowercase().takeIf { it in setOf("png", "jpg", "jpeg", "webp") } ?: "png"
                    val dst = File(getApplication<Application>().appTempFolder, "imggen_ref_${Uuid.random()}.$ext")
                    src.copyTo(dst, overwrite = true)
                    dst.absolutePath
                }.getOrNull()
            }
            if (copied != null) {
                addReferenceImages(listOf(copied))
            }
        }
    }

    fun addReferenceImages(paths: List<String>) {
        _referenceImages.value = (_referenceImages.value + paths).distinct().take(MAX_REFERENCE_IMAGES)
    }

    fun removeReferenceImage(path: String) {
        _referenceImages.value = _referenceImages.value.filterNot { it == path }
        deleteReferenceFiles(listOf(path))
    }

    fun clearReferenceImages() {
        deleteReferenceFiles(_referenceImages.value)
        _referenceImages.value = emptyList()
    }

    fun clearError() {
        _error.value = null
    }

    fun startNewSession() {
        cancelJob?.cancel()
        clearReferenceImages()
        _selectedFaceLockRoles.value = emptySet()
        _prompt.value = ""
        _currentGeneratedImages.value = emptyList()
        _error.value = null
        _isGenerating.value = false
    }

    fun submitGeneration() {
        if (_prompt.value.isBlank()) return
        cancelJob?.cancel()
        cancelJob = viewModelScope.launch {
            try {
                _isGenerating.value = true
                _error.value = null
                _currentGeneratedImages.value = emptyList()

                val settings = settingsStore.settingsFlow.first()
                val model = settings.findModelById(settings.imageGenerationModelId)
                    ?: throw IllegalStateException("No model selected")

                val provider = model.findProvider(settings.providers)
                    ?: throw IllegalStateException("Provider not found")

                val providerSetting = settings.providers.find { it.id == provider.id }
                    ?: throw IllegalStateException("Provider setting not found")

                val allSlots = ImageFaceLockPrompt.listPersonaSlots(settings)
                val orderedSelectedRoles = allSlots
                    .map { it.roleKey }
                    .filter { it in _selectedFaceLockRoles.value }
                val faceLock = ImageFaceLockPrompt.resolveSelection(
                    requestedRoles = orderedSelectedRoles,
                    slots = allSlots,
                    resolveFile = filesManager::resolvePersonaReferenceFile,
                )

                val manualRefPaths = _referenceImages.value.filter { File(it).isFile }
                val combinedImages = (faceLock.allImageFiles.map { it.absolutePath } + manualRefPaths)
                    .distinct()
                    .take(MAX_REFERENCE_IMAGES)
                val extraRefCount = (combinedImages.size - faceLock.allImageFiles.size).coerceAtLeast(0)
                val effectivePrompt = ImageFaceLockPrompt.buildFaceLockPrompt(
                    userPrompt = _prompt.value,
                    resolvedSlots = faceLock.resolvedSlots,
                    extraReferenceCount = extraRefCount,
                )

                val providerImpl = providerManager.getProviderByType(provider)
                val isEdit = combinedImages.isNotEmpty()
                val result = if (isEdit) {
                    providerImpl.editImage(
                        providerSetting,
                        ImageEditParams(
                            model = model,
                            prompt = effectivePrompt,
                            images = combinedImages,
                            numOfImages = _numberOfImages.value,
                            aspectRatio = _aspectRatio.value,
                            quality = _quality.value,
                            customHeaders = model.customHeaders,
                            customBody = model.customBodies,
                        )
                    )
                } else {
                    providerImpl.generateImage(
                        providerSetting,
                        ImageGenerationParams(
                            model = model,
                            prompt = effectivePrompt,
                            numOfImages = _numberOfImages.value,
                            aspectRatio = _aspectRatio.value,
                            quality = _quality.value,
                            customHeaders = model.customHeaders,
                            customBody = model.customBodies,
                        )
                    )
                }

                val newImages = mutableListOf<GeneratedImage>()
                result.items.forEachIndexed { index, item ->
                    val imageFile = saveImageToStorage(
                        item = item,
                        prompt = _prompt.value,
                        modelName = model.displayName,
                        index = index,
                        type = if (isEdit) GenMediaEntity.TYPE_IMAGE_EDIT else GenMediaEntity.TYPE_IMAGE_GENERATION,
                    )
                    newImages.add(
                        GeneratedImage(
                            id = 0,
                            prompt = _prompt.value,
                            filePath = imageFile.absolutePath,
                            timestamp = System.currentTimeMillis(),
                            model = model.displayName
                        )
                    )
                }

                _currentGeneratedImages.value = newImages
            } catch (e: Exception) {
                if (e is CancellationException) return@launch
                Log.e(TAG, "Failed to generate/edit image", e)
                _error.value = e.message ?: "Unknown error occurred"
            } finally {
                _isGenerating.value = false
            }
        }
    }

    fun generateImage() = submitGeneration()

    fun editImage() = submitGeneration()

    fun cancelGeneration() {
        cancelJob?.cancel()
    }

    private suspend fun saveImageToStorage(
        item: ImageGenerationItem,
        prompt: String,
        modelName: String,
        index: Int,
        type: String = GenMediaEntity.TYPE_IMAGE_GENERATION,
        sourcePaths: String? = null,
    ): File {
        val imagesDir = filesManager.getImagesDir()

        val timestamp = System.currentTimeMillis()
        val safeModel = modelName
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .take(40)
            .ifBlank { "model" }
        val ext = when (item.mimeType.lowercase().substringBefore(';').trim()) {
            "image/jpeg", "image/jpg" -> "jpg"
            "image/webp" -> "webp"
            else -> "png"
        }
        val filename = "${timestamp}_${safeModel}_$index.$ext"
        val imageFile = File(imagesDir, filename)

        val createdFile = filesManager.createImageFileFromBase64(
            item.data.filterNot(Char::isWhitespace),
            imageFile.absolutePath,
        )

        // Save to database with relative path
        val relativePath = "images/${imageFile.name}"
        val entity = GenMediaEntity(
            path = relativePath,
            modelId = modelName,
            prompt = prompt,
            createAt = timestamp,
            type = type,
            sourcePaths = sourcePaths,
        )
        genMediaRepository.insertMedia(entity)

        val hubToolName = if (type == GenMediaEntity.TYPE_IMAGE_EDIT) "imggen_edit" else "imggen_generate"
        runCatching {
            imageHubService?.registerGeneratedFile(
                fileName = createdFile.name,
                producerPluginId = ImageHubProducers.NATIVE_IMGGEN,
                toolName = hubToolName,
            )
        }.onFailure { err ->
            if (err is CancellationException) throw err
            Log.w(TAG, "Failed to register generated image provenance in ImageHub", err)
        }

        return createdFile
    }

    fun deleteImage(image: GeneratedImage) {
        viewModelScope.launch {
            try {
                // Delete from database first
                genMediaRepository.deleteMedia(image.id)

                // Then delete the file
                val file = File(image.filePath)
                if (file.exists()) {
                    file.delete()
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to delete image", e)
                _error.value = "Failed to delete image"
            }
        }
    }

    private fun deleteReferenceFiles(paths: List<String>) {
        viewModelScope.launch {
            paths.forEach { path ->
                val file = File(path)
                if (file.exists()) {
                    file.delete()
                }
            }
        }
    }

    companion object {
        private const val TAG = "ImgGenVM"
        private const val MAX_REFERENCE_IMAGES = 16
    }
}
