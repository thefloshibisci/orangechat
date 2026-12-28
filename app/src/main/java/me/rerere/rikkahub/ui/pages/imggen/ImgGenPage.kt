/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.imggen

import me.rerere.rikkahub.ui.pages.setting.settingsScaffoldContainerColor

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import me.rerere.rikkahub.ui.theme.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ContainedLoadingIndicator
import me.rerere.rikkahub.ui.theme.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import me.rerere.rikkahub.ui.theme.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import me.rerere.rikkahub.ui.theme.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemContentType
import androidx.paging.compose.itemKey
import coil3.compose.AsyncImage
import com.dokar.sonner.ToastType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.rerere.ai.provider.ModelType
import me.rerere.ai.ui.ImageAspectRatio
import me.rerere.ai.ui.ImageGenerationQuality
import me.rerere.common.android.appTempFolder
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Add01
import me.rerere.hugeicons.stroke.ArrowDown01
import me.rerere.hugeicons.stroke.ArrowUp01
import me.rerere.hugeicons.stroke.ArrowUp02
import me.rerere.hugeicons.stroke.Cancel01
import me.rerere.hugeicons.stroke.Colors
import me.rerere.hugeicons.stroke.Copy01
import me.rerere.hugeicons.stroke.Delete01
import me.rerere.hugeicons.stroke.FloppyDisk
import me.rerere.hugeicons.stroke.Image03
import me.rerere.hugeicons.stroke.Tick01
import me.rerere.hugeicons.stroke.Tools
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.ai.tools.ImageFaceLockPrompt
import me.rerere.rikkahub.data.ai.tools.ImagePersonaSlot
import me.rerere.rikkahub.data.datastore.ImagePersonaReference
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.files.FileUtils
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.ui.components.ai.ModelSelector
import me.rerere.rikkahub.ui.components.nav.BackButton
import me.rerere.rikkahub.ui.components.ui.FormItem
import me.rerere.rikkahub.ui.components.ui.ImagePreviewDialog
import me.rerere.rikkahub.ui.context.LocalToaster
import me.rerere.rikkahub.utils.ImageUtils
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import java.io.File
import kotlin.uuid.Uuid

@Composable
fun ImageGenPage(
    modifier: Modifier = Modifier,
    vm: ImgGenVM = koinViewModel()
) {
    val pagerState = rememberPagerState { 2 }
    val scope = rememberCoroutineScope()

    val isGenerating by vm.isGenerating.collectAsStateWithLifecycle()
    var showCancelDialog by remember { mutableStateOf(false) }
    BackHandler(isGenerating) {
        showCancelDialog = true
    }
    if (showCancelDialog) {
        CancelDialog(
            onDismiss = { showCancelDialog = false },
            onConfirm = {
                showCancelDialog = false
                vm.cancelGeneration()
            }
        )
    }

    Scaffold(
        containerColor = settingsScaffoldContainerColor(),
        topBar = {
            TopAppBar(
                title = {
                    Text(stringResource(R.string.imggen_page_title))
                },
                navigationIcon = {
                    BackButton()
                },
                actions = {
                    IconButton(onClick = vm::startNewSession) {
                        Icon(
                            imageVector = HugeIcons.Add01,
                            contentDescription = "New session"
                        )
                    }
                }
            )
        },
        bottomBar = {
            BottomBar(pagerState, scope)
        },
    ) { innerPadding ->
        HorizontalPager(
            state = pagerState,
            modifier = modifier
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
        ) { page ->
            when (page) {
                0 -> ImageGenScreen(vm = vm)
                1 -> ImageGalleryScreen(vm = vm)
            }
        }
    }
}

@Composable
private fun CancelDialog(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.imggen_page_cancel_generation_title)) },
        text = { Text(stringResource(R.string.imggen_page_cancel_generation_message)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.imggen_page_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.imggen_page_cancel))
            }
        }
    )
}

@Composable
private fun BottomBar(
    pagerState: PagerState,
    scope: CoroutineScope
) {
    NavigationBar {
        NavigationBarItem(
            selected = 0 == pagerState.currentPage,
            label = {
                Text(stringResource(R.string.imggen_page_title))
            },
            icon = {
                Icon(HugeIcons.Colors, null)
            },
            onClick = {
                scope.launch {
                    pagerState.animateScrollToPage(0)
                }
            }
        )

        NavigationBarItem(
            selected = 1 == pagerState.currentPage,
            label = {
                Text(stringResource(R.string.imggen_page_gallery))
            },
            icon = {
                Icon(HugeIcons.Image03, null)
            },
            onClick = {
                scope.launch {
                    pagerState.animateScrollToPage(1)
                }
            }
        )
    }
}

@Composable
private fun ImageGenScreen(
    vm: ImgGenVM,
) {
    val prompt by vm.prompt.collectAsStateWithLifecycle()
    val numberOfImages by vm.numberOfImages.collectAsStateWithLifecycle()
    val aspectRatio by vm.aspectRatio.collectAsStateWithLifecycle()
    val quality by vm.quality.collectAsStateWithLifecycle()
    val selectedFaceLockRoles by vm.selectedFaceLockRoles.collectAsStateWithLifecycle()
    val isGenerating by vm.isGenerating.collectAsStateWithLifecycle()
    val currentGeneratedImages by vm.currentGeneratedImages.collectAsStateWithLifecycle()
    val referenceImages by vm.referenceImages.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val settings by vm.settingsStore.settingsFlow.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = LocalResources.current
    val filesManager: FilesManager = koinInject()
    val scope = rememberCoroutineScope()
    val toaster = LocalToaster.current
    var showSettingsSheet by remember { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val personaSlots = remember(settings.assistants, settings.displaySetting.userNickname, settings.imageGenerationPersonaRefs) {
        ImageFaceLockPrompt.listPersonaSlots(settings)
    }

    LaunchedEffect(error) {
        error?.let { errorMessage ->
            toaster.show(message = errorMessage, type = ToastType.Error)
            vm.clearError()
        }
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .imePadding()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState()),
        ) {
            if (isGenerating && currentGeneratedImages.isEmpty()) {
                ContainedLoadingIndicator(
                    modifier = Modifier.align(Alignment.Center)
                )
            } else if (currentGeneratedImages.size == 1) {
                val image = currentGeneratedImages.first()
                var showPreview by remember(image.filePath) { mutableStateOf(false) }
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    AsyncImage(
                        model = File(image.filePath),
                        contentDescription = null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 180.dp, max = 460.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { showPreview = true },
                        contentScale = ContentScale.Fit,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AssistChip(
                            onClick = {
                                scope.launch {
                                    runCatching {
                                        filesManager.saveMessageImage(context, "file://${image.filePath}")
                                    }.onSuccess {
                                        toaster.show(
                                            message = resources.getString(R.string.imggen_page_image_saved_success),
                                            type = ToastType.Success,
                                        )
                                    }.onFailure { e ->
                                        toaster.show(
                                            message = resources.getString(R.string.imggen_page_save_failed, e.message),
                                            type = ToastType.Error,
                                        )
                                    }
                                }
                            },
                            label = { Text(stringResource(R.string.imggen_page_save)) },
                            leadingIcon = {
                                Icon(
                                    imageVector = HugeIcons.FloppyDisk,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        )
                        AssistChip(
                            onClick = {
                                vm.useGeneratedImageAsReference(image.filePath)
                                toaster.show(
                                    message = resources.getString(R.string.imggen_page_added_as_reference),
                                    type = ToastType.Success,
                                )
                            },
                            label = { Text(stringResource(R.string.imggen_page_use_as_reference)) },
                            leadingIcon = {
                                Icon(
                                    imageVector = HugeIcons.Image03,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        )
                    }
                }
                if (showPreview) {
                    ImagePreviewDialog(
                        images = listOf(image.filePath),
                        onDismissRequest = { showPreview = false },
                    )
                }
            } else if (currentGeneratedImages.size > 1) {
                val previewRatio = aspectRatio.widthToHeight.coerceIn(0.6f, 1.8f)
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    currentGeneratedImages.chunked(2).forEach { rowImages ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            rowImages.forEach { image ->
                                var showPreview by remember(image.filePath) { mutableStateOf(false) }
                                AsyncImage(
                                    model = File(image.filePath),
                                    contentDescription = null,
                                    modifier = Modifier
                                        .weight(1f)
                                        .aspectRatio(previewRatio)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { showPreview = true },
                                    contentScale = ContentScale.Crop
                                )
                                if (showPreview) {
                                    val allPaths = currentGeneratedImages.map { it.filePath }
                                    val start = currentGeneratedImages.indexOf(image).coerceAtLeast(0)
                                    val ordered = allPaths.drop(start) + allPaths.take(start)
                                    ImagePreviewDialog(
                                        images = ordered,
                                        onDismissRequest = { showPreview = false },
                                    )
                                }
                            }
                            if (rowImages.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
        InputBar(
            prompt = prompt,
            vm = vm,
            isGenerating = isGenerating,
            numberOfImages = numberOfImages,
            aspectRatio = aspectRatio,
            quality = quality,
            personaSlots = personaSlots,
            selectedFaceLockRoles = selectedFaceLockRoles,
            referenceImages = referenceImages,
            settings = settings,
            onShowSettings = { showSettingsSheet = true },
            modifier = Modifier
        )
    }

    if (showSettingsSheet) {
        SettingsBottomSheet(
            vm = vm,
            settings = settings,
            numberOfImages = numberOfImages,
            aspectRatio = aspectRatio,
            quality = quality,
            personaSlots = personaSlots,
            scope = scope,
            sheetState = sheetState,
            onDismiss = { showSettingsSheet = false }
        )
    }
}

@Composable
private fun InputBar(
    prompt: String,
    vm: ImgGenVM,
    isGenerating: Boolean,
    numberOfImages: Int,
    aspectRatio: ImageAspectRatio,
    quality: ImageGenerationQuality,
    personaSlots: List<ImagePersonaSlot>,
    selectedFaceLockRoles: Set<String>,
    referenceImages: List<String>,
    settings: Settings,
    onShowSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val imagePickerLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { selectedUris ->
            if (selectedUris.isNotEmpty()) {
                scope.launch {
                    val paths = selectedUris.mapNotNull { uri ->
                        withContext(Dispatchers.IO) {
                            runCatching {
                                val bitmap = ImageUtils.loadOptimizedBitmap(context, uri, maxSize = 2048)
                                    ?: error("Failed to decode image")
                                val pngBytes = FileUtils.compressBitmapToPng(bitmap)
                                bitmap.recycle()
                                val file = File(context.appTempFolder, "imggen_ref_${Uuid.random()}.png")
                                file.writeBytes(pngBytes)
                                file.absolutePath
                            }.getOrNull()
                        }
                    }
                    vm.addReferenceImages(paths)
                }
            }
        }

    val configuredFaceLockSlots = remember(personaSlots) {
        personaSlots.mapNotNull { slot ->
            val firstFile = slot.storedImagePaths.firstNotNullOfOrNull { vm.resolvePersonaImageFile(it) }
            firstFile?.let { slot to it }
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val qualityText = qualityLabel(quality)
            val summaryText = buildString {
                append(aspectRatio.ratio)
                append(" · ")
                append(stringResource(R.string.imggen_page_count_chip, numberOfImages))
                if (quality != ImageGenerationQuality.AUTO) {
                    append(" · ")
                    append(qualityText)
                }
            }
            AssistChip(
                onClick = onShowSettings,
                label = { Text(summaryText, maxLines = 1) },
            )

            if (configuredFaceLockSlots.isEmpty()) {
                AssistChip(
                    onClick = onShowSettings,
                    label = { Text(stringResource(R.string.imggen_page_face_lock_setup_chip), maxLines = 1) },
                )
            } else {
                configuredFaceLockSlots.forEach { (slot, previewFile) ->
                    val selected = slot.roleKey in selectedFaceLockRoles
                    FilterChip(
                        selected = selected,
                        onClick = { vm.toggleFaceLockRole(slot.roleKey) },
                        leadingIcon = {
                            AsyncImage(
                                model = previewFile,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(CircleShape),
                            )
                        },
                        label = {
                            Text(
                                text = stringResource(R.string.imggen_page_face_lock_role_chip, slot.shortLabel),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )
                }
            }
        }

        if (referenceImages.isNotEmpty()) {
            ReferenceImagesRow(
                images = referenceImages,
                onRemove = vm::removeReferenceImage
            )
        }

        OutlinedTextField(
            value = prompt,
            onValueChange = vm::updatePrompt,
            placeholder = { Text(stringResource(R.string.imggen_page_prompt_placeholder)) },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 140.dp),
            minLines = 1,
            maxLines = 5,
            shape = MaterialTheme.shapes.large,
            textStyle = MaterialTheme.typography.bodySmall,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ModelSelector(
                modelId = settings.imageGenerationModelId,
                providers = settings.providers,
                type = ModelType.IMAGE,
                onlyIcon = true,
                onSelect = { model ->
                    scope.launch {
                        vm.settingsStore.update { oldSettings ->
                            oldSettings.copy(imageGenerationModelId = model.id)
                        }
                    }
                }
            )

            IconButton(
                onClick = onShowSettings
            ) {
                Icon(HugeIcons.Tools, contentDescription = stringResource(R.string.imggen_page_settings_title))
            }

            IconButton(
                onClick = { imagePickerLauncher.launch("image/*") }
            ) {
                Icon(
                    imageVector = HugeIcons.Add01,
                    contentDescription = "Add reference image"
                )
            }

            Spacer(modifier = Modifier.weight(1f))

            val canSend = prompt.isNotBlank()
            Surface(
                onClick = {
                    if (!isGenerating) {
                        vm.submitGeneration()
                    } else {
                        vm.cancelGeneration()
                    }
                },
                enabled = isGenerating || canSend,
                modifier = Modifier.size(40.dp),
                shape = CircleShape,
                color = when {
                    isGenerating -> MaterialTheme.colorScheme.errorContainer
                    !canSend -> MaterialTheme.colorScheme.surfaceContainerHigh
                    else -> MaterialTheme.colorScheme.primary
                },
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (isGenerating) HugeIcons.Cancel01 else HugeIcons.ArrowUp02,
                        contentDescription = stringResource(R.string.imggen_page_generate_image),
                        tint = when {
                            isGenerating -> MaterialTheme.colorScheme.onErrorContainer
                            !canSend -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                            else -> MaterialTheme.colorScheme.onPrimary
                        },
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ReferenceImagesRow(
    images: List<String>,
    onRemove: (String) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        images.forEach { image ->
            Surface(
                modifier = Modifier.size(56.dp),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Box {
                    AsyncImage(
                        model = File(image),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )

                    Surface(
                        onClick = { onRemove(image) },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(3.dp)
                            .size(20.dp),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.55f),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = HugeIcons.Delete01,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.inverseOnSurface,
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ImageGalleryScreen(
    vm: ImgGenVM,
) {
    val generatedImages = vm.generatedImages.collectAsLazyPagingItems()
    val context = LocalContext.current
    val resources = LocalResources.current
    val filesManager: FilesManager = koinInject()
    val clipboardManager = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val toaster = LocalToaster.current
    val pullToRefreshState = rememberPullToRefreshState()

    PullToRefreshBox(
        isRefreshing = false,
        onRefresh = { generatedImages.refresh() },
        state = pullToRefreshState
    ) {
        if (generatedImages.itemCount == 0) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = HugeIcons.Image03,
                        contentDescription = null,
                        modifier = Modifier.size(64.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = stringResource(R.string.imggen_page_no_generated_images),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(
                    count = generatedImages.itemCount,
                    key = generatedImages.itemKey { it.id },
                    contentType = generatedImages.itemContentType { "GeneratedImage" }
                ) { index ->
                    val image = generatedImages[index]
                    image?.let {
                        var showPreview by remember { mutableStateOf(false) }

                        Card(
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column {
                                AsyncImage(
                                    model = File(it.filePath),
                                    contentDescription = null,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(1f)
                                        .clickable { showPreview = true },
                                    contentScale = ContentScale.Crop
                                )

                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Column {
                                        Text(
                                            text = it.model,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = it.prompt.take(20) + if (it.prompt.length > 20) "..." else "",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2
                                        )
                                    }

                                    Row {
                                        IconButton(
                                            onClick = {
                                                clipboardManager.setText(AnnotatedString(it.prompt))
                                                toaster.show(
                                                    message = "Prompt copied to clipboard",
                                                    type = ToastType.Success
                                                )
                                            },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                imageVector = HugeIcons.Copy01,
                                                contentDescription = "Copy prompt",
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }

                                        IconButton(
                                            onClick = {
                                                scope.launch {
                                                    try {
                                                        filesManager.saveMessageImage(context, "file://${it.filePath}")
                                                        toaster.show(
                                                            message = resources.getString(R.string.imggen_page_image_saved_success),
                                                            type = ToastType.Success
                                                        )
                                                    } catch (e: Exception) {
                                                        toaster.show(
                                                            message = resources.getString(
                                                                R.string.imggen_page_save_failed,
                                                                e.message
                                                            ),
                                                            type = ToastType.Error
                                                        )
                                                    }
                                                }
                                            },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                imageVector = HugeIcons.FloppyDisk,
                                                contentDescription = stringResource(R.string.imggen_page_save),
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }

                                        IconButton(
                                            onClick = { vm.deleteImage(it) },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                imageVector = HugeIcons.Delete01,
                                                contentDescription = stringResource(R.string.imggen_page_delete),
                                                modifier = Modifier.size(16.dp),
                                                tint = MaterialTheme.colorScheme.error
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (showPreview) {
                            ImagePreviewDialog(
                                images = listOf(it.filePath),
                                onDismissRequest = { showPreview = false }
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun SettingsBottomSheet(
    vm: ImgGenVM,
    settings: Settings,
    numberOfImages: Int,
    aspectRatio: ImageAspectRatio,
    quality: ImageGenerationQuality,
    personaSlots: List<ImagePersonaSlot>,
    scope: CoroutineScope,
    sheetState: SheetState,
    onDismiss: () -> Unit
) {
    var pendingUploadRoleKey by remember { mutableStateOf<String?>(null) }
    val personaImagePicker =
        rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { selectedUris ->
            val roleKey = pendingUploadRoleKey
            pendingUploadRoleKey = null
            if (roleKey != null && selectedUris.isNotEmpty()) {
                vm.addPersonaReferenceImages(roleKey, selectedUris)
            }
        }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.98f),
        dragHandle = null,
    ) {
        var aspectRatioMenuExpanded by remember { mutableStateOf(false) }
        val swappedAspectRatio = remember(aspectRatio) { swapAspectRatioOrientation(aspectRatio) }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp)
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.imggen_page_settings_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        imageVector = HugeIcons.Cancel01,
                        contentDescription = stringResource(R.string.cancel),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            FormItem(
                label = { Text(stringResource(R.string.imggen_page_model_selection)) },
                description = { Text(stringResource(R.string.imggen_page_model_selection_desc)) }
            ) {
                ModelSelector(
                    modelId = settings.imageGenerationModelId,
                    providers = settings.providers,
                    type = ModelType.IMAGE,
                    onlyIcon = false,
                    onSelect = { model ->
                        scope.launch {
                            vm.settingsStore.update { oldSettings ->
                                oldSettings.copy(imageGenerationModelId = model.id)
                            }
                        }
                    }
                )
            }

            FormItem(
                label = { Text(stringResource(R.string.imggen_page_generation_count)) },
                description = { Text(stringResource(R.string.imggen_page_generation_count_desc)) }
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    (1..4).forEach { count ->
                        FilterChip(
                            selected = numberOfImages == count,
                            onClick = { vm.updateNumberOfImages(count) },
                            label = { Text(stringResource(R.string.imggen_page_count_chip, count)) }
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.imggen_page_aspect_ratio),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                )
                val density = LocalDensity.current
                var dropdownTriggerWidthPx by remember { mutableIntStateOf(0) }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(modifier = Modifier.widthIn(min = 172.dp, max = 224.dp)) {
                        Surface(
                            onClick = { aspectRatioMenuExpanded = !aspectRatioMenuExpanded },
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(
                                1.dp,
                                if (aspectRatioMenuExpanded) {
                                    MaterialTheme.colorScheme.outline.copy(alpha = 0.85f)
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f)
                                },
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 42.dp)
                                .onSizeChanged { dropdownTriggerWidthPx = it.width }
                                .testTag("imggen-aspect-dropdown"),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 13.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = formatAspectRatioDropdownLabel(aspectRatioLabel(aspectRatio)),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(6.dp))
                                Icon(
                                    imageVector = if (aspectRatioMenuExpanded) HugeIcons.ArrowUp01 else HugeIcons.ArrowDown01,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        DropdownMenu(
                            expanded = aspectRatioMenuExpanded,
                            onDismissRequest = { aspectRatioMenuExpanded = false },
                            shape = RoundedCornerShape(14.dp),
                            containerColor = me.rerere.rikkahub.ui.theme.popupContainerColor(MaterialTheme.colorScheme.surface),
                            tonalElevation = 0.dp,
                            shadowElevation = 6.dp,
                            border = BorderStroke(
                                1.dp,
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                            ),
                            modifier = Modifier
                                .width(with(density) { dropdownTriggerWidthPx.toDp() }.coerceAtLeast(196.dp))
                                .heightIn(max = 320.dp),
                        ) {
                            ImageAspectRatio.entries.forEach { ratio ->
                                val selected = aspectRatio == ratio
                                DropdownMenuItem(
                                    modifier = Modifier
                                        .padding(horizontal = 6.dp, vertical = 1.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .then(
                                            if (selected) {
                                                Modifier.background(
                                                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                                                    RoundedCornerShape(10.dp),
                                                )
                                            } else {
                                                Modifier
                                            }
                                        ),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    text = {
                                        Text(
                                            text = formatAspectRatioDropdownLabel(aspectRatioLabel(ratio)),
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                            color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer
                                            else MaterialTheme.colorScheme.onSurface,
                                        )
                                    },
                                    trailingIcon = if (selected) {
                                        {
                                            Icon(
                                                imageVector = HugeIcons.Tick01,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                            )
                                        }
                                    } else null,
                                    onClick = {
                                        vm.updateAspectRatio(ratio)
                                        aspectRatioMenuExpanded = false
                                    },
                                )
                            }
                        }
                    }
                    Surface(
                        onClick = { swappedAspectRatio?.let { vm.updateAspectRatio(it) } },
                        enabled = swappedAspectRatio != null,
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(
                            alpha = if (swappedAspectRatio != null) 0.92f else 0.45f,
                        ),
                        border = BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.outlineVariant.copy(
                                alpha = if (swappedAspectRatio != null) 0.72f else 0.35f,
                            ),
                        ),
                        modifier = Modifier
                            .heightIn(min = 42.dp)
                            .testTag("imggen-aspect-swap"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Text(
                                text = "⇄",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface.copy(
                                    alpha = if (swappedAspectRatio != null) 0.90f else 0.38f,
                                ),
                            )
                            Text(
                                text = "横竖互换",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface.copy(
                                    alpha = if (swappedAspectRatio != null) 0.90f else 0.38f,
                                ),
                            )
                        }
                    }
                }
            }

            FormItem(
                label = { Text(stringResource(R.string.imggen_page_quality)) },
                description = { Text(stringResource(R.string.imggen_page_quality_desc)) }
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ImageGenerationQuality.entries.forEach { tier ->
                        FilterChip(
                            selected = quality == tier,
                            onClick = { vm.updateQuality(tier) },
                            label = { Text(qualityLabel(tier)) }
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            FormItem(
                label = { Text(stringResource(R.string.imggen_page_persona_refs_title)) },
                description = { Text(stringResource(R.string.imggen_page_persona_refs_desc)) }
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    personaSlots.forEach { slot ->
                        PersonaReferenceSlotCard(
                            slot = slot,
                            resolveFile = vm::resolvePersonaImageFile,
                            onUploadClick = {
                                pendingUploadRoleKey = slot.roleKey
                                personaImagePicker.launch("image/*")
                            },
                            onRemoveImage = { storedPath ->
                                vm.removePersonaReferenceImage(slot.roleKey, storedPath)
                            },
                            onNoteChange = { note ->
                                vm.updatePersonaAppearanceNote(slot.roleKey, note)
                            },
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}

@Composable
private fun PersonaReferenceSlotCard(
    slot: ImagePersonaSlot,
    resolveFile: (String) -> File?,
    onUploadClick: () -> Unit,
    onRemoveImage: (String) -> Unit,
    onNoteChange: (String) -> Unit,
) {
    val validImages = remember(slot.storedImagePaths) {
        slot.storedImagePaths.mapNotNull { stored ->
            resolveFile(stored)?.let { stored to it }
        }
    }
    var previewIndex by remember { mutableStateOf<Int?>(null) }
    var noteDraft by remember(slot.roleKey) { mutableStateOf(slot.appearanceNote) }
    var noteFocused by remember(slot.roleKey) { mutableStateOf(false) }
    val latestExternalNote by rememberUpdatedState(slot.appearanceNote)
    val latestOnNoteChange by rememberUpdatedState(onNoteChange)

    LaunchedEffect(slot.appearanceNote, noteFocused) {
        if (!noteFocused && noteDraft != slot.appearanceNote) {
            noteDraft = slot.appearanceNote
        }
    }

    LaunchedEffect(noteDraft) {
        if (noteDraft != latestExternalNote) {
            delay(300)
            if (noteDraft != latestExternalNote) {
                latestOnNoteChange(noteDraft)
            }
        }
    }

    DisposableEffect(slot.roleKey) {
        onDispose {
            if (noteDraft != latestExternalNote) {
                latestOnNoteChange(noteDraft)
            }
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = slot.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${validImages.size}/${ImagePersonaReference.MAX_IMAGES_PER_ROLE}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                FilledTonalButton(
                    onClick = onUploadClick,
                    enabled = validImages.size < ImagePersonaReference.MAX_IMAGES_PER_ROLE,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Icon(
                        imageVector = HugeIcons.Add01,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.imggen_page_persona_upload),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }

            if (validImages.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    validImages.forEachIndexed { idx, (storedPath, file) ->
                        Surface(
                            modifier = Modifier
                                .size(60.dp)
                                .clickable { previewIndex = idx },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                        ) {
                            Box {
                                AsyncImage(
                                    model = file,
                                    contentDescription = slot.displayName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                                Surface(
                                    onClick = { onRemoveImage(storedPath) },
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(3.dp)
                                        .size(20.dp),
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.6f),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = HugeIcons.Delete01,
                                            contentDescription = stringResource(R.string.imggen_page_delete),
                                            tint = MaterialTheme.colorScheme.inverseOnSurface,
                                            modifier = Modifier.size(12.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = noteDraft,
                    onValueChange = { next ->
                        noteDraft = next.take(300)
                    },
                    placeholder = {
                        Text(
                            text = stringResource(R.string.imggen_page_persona_note_placeholder),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { state ->
                            val wasFocused = noteFocused
                            noteFocused = state.isFocused
                            if (wasFocused && !state.isFocused && noteDraft != latestExternalNote) {
                                latestOnNoteChange(noteDraft)
                            }
                        },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall,
                    shape = RoundedCornerShape(10.dp),
                )
            }
        }
    }

    previewIndex?.let { index ->
        if (validImages.isNotEmpty()) {
            val allPaths = validImages.map { it.second.absolutePath }
            val start = index.coerceIn(0, allPaths.lastIndex)
            val ordered = allPaths.drop(start) + allPaths.take(start)
            ImagePreviewDialog(
                images = ordered,
                onDismissRequest = { previewIndex = null },
            )
        }
    }
}

internal fun swapAspectRatioOrientation(ratio: ImageAspectRatio): ImageAspectRatio? = when (ratio) {
    ImageAspectRatio.PORTRAIT_3_4 -> ImageAspectRatio.LANDSCAPE_4_3
    ImageAspectRatio.LANDSCAPE_4_3 -> ImageAspectRatio.PORTRAIT_3_4
    ImageAspectRatio.PORTRAIT_2_3 -> ImageAspectRatio.LANDSCAPE_3_2
    ImageAspectRatio.LANDSCAPE_3_2 -> ImageAspectRatio.PORTRAIT_2_3
    ImageAspectRatio.PORTRAIT_4_5 -> ImageAspectRatio.LANDSCAPE_5_4
    ImageAspectRatio.LANDSCAPE_5_4 -> ImageAspectRatio.PORTRAIT_4_5
    ImageAspectRatio.PORTRAIT -> ImageAspectRatio.LANDSCAPE
    ImageAspectRatio.LANDSCAPE -> ImageAspectRatio.PORTRAIT
    ImageAspectRatio.SQUARE, ImageAspectRatio.ULTRAWIDE_21_9 -> null
}

internal fun formatAspectRatioDropdownLabel(rawLabel: String): String {
    val trimmed = rawLabel.trim()
    val firstSpace = trimmed.indexOf(' ')
    if (firstSpace <= 0) return trimmed
    val ratio = trimmed.substring(0, firstSpace).trim()
    val desc = trimmed.substring(firstSpace + 1).trim()
    return if (desc.isEmpty()) ratio else "$ratio  ·  $desc"
}

@Composable
private fun aspectRatioLabel(ratio: ImageAspectRatio): String = stringResource(
    when (ratio) {
        ImageAspectRatio.SQUARE -> R.string.imggen_page_aspect_ratio_square
        ImageAspectRatio.PORTRAIT_3_4 -> R.string.imggen_page_aspect_ratio_3_4
        ImageAspectRatio.LANDSCAPE_4_3 -> R.string.imggen_page_aspect_ratio_4_3
        ImageAspectRatio.PORTRAIT_2_3 -> R.string.imggen_page_aspect_ratio_2_3
        ImageAspectRatio.LANDSCAPE_3_2 -> R.string.imggen_page_aspect_ratio_3_2
        ImageAspectRatio.PORTRAIT_4_5 -> R.string.imggen_page_aspect_ratio_4_5
        ImageAspectRatio.LANDSCAPE_5_4 -> R.string.imggen_page_aspect_ratio_5_4
        ImageAspectRatio.LANDSCAPE -> R.string.imggen_page_aspect_ratio_landscape
        ImageAspectRatio.PORTRAIT -> R.string.imggen_page_aspect_ratio_portrait
        ImageAspectRatio.ULTRAWIDE_21_9 -> R.string.imggen_page_aspect_ratio_21_9
    }
)

@Composable
private fun qualityLabel(quality: ImageGenerationQuality): String = stringResource(
    when (quality) {
        ImageGenerationQuality.AUTO -> R.string.imggen_page_quality_auto
        ImageGenerationQuality.LOW -> R.string.imggen_page_quality_low
        ImageGenerationQuality.MEDIUM -> R.string.imggen_page_quality_medium
        ImageGenerationQuality.HIGH -> R.string.imggen_page_quality_high
    }
)
