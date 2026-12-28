/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.setting

import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Package01
import me.rerere.hugeicons.stroke.Refresh03
import me.rerere.hugeicons.stroke.Tools
import me.rerere.hugeicons.stroke.Share01
import me.rerere.hugeicons.stroke.Delete01
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import me.rerere.rikkahub.ui.theme.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FloatingToolbarDefaults.ScreenOffset
import androidx.compose.material3.FloatingToolbarDefaults.floatingToolbarVerticalNestedScroll
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import me.rerere.rikkahub.ui.theme.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dokar.sonner.ToastType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import me.rerere.ai.provider.Model
import me.rerere.ai.provider.ProviderManager
import me.rerere.ai.provider.ProviderSetting
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.model.ModelCapabilitySync
import me.rerere.rikkahub.R
import me.rerere.rikkahub.ui.components.ai.ProviderBalanceText
import me.rerere.rikkahub.ui.components.nav.BackButton
import me.rerere.rikkahub.ui.components.ui.AutoAIIcon
import me.rerere.rikkahub.ui.components.ui.ShareSheet
import me.rerere.rikkahub.ui.components.ui.SiliconFlowPowerByIcon
import me.rerere.rikkahub.ui.components.ui.rememberShareSheetState
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.rikkahub.ui.context.LocalToaster
import me.rerere.rikkahub.ui.pages.setting.components.ProviderConfigure
import me.rerere.rikkahub.ui.pages.setting.components.ProviderConnectionTester
import me.rerere.rikkahub.ui.pages.setting.components.SettingProviderBalanceOption
import me.rerere.rikkahub.ui.pages.setting.components.isUsingDefaultBaseUrl
import me.rerere.rikkahub.ui.pages.setting.components.modelListingError
import me.rerere.rikkahub.ui.pages.setting.components.resetBaseUrlToDefault
import me.rerere.rikkahub.utils.plus
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import kotlin.uuid.Uuid

@Composable
fun SettingProviderDetailPage(id: Uuid, vm: SettingVM = koinViewModel()) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val navController = LocalNavController.current
    val saved = settings.providers.find { it.id == id } ?: return
    var draft by remember(id) { mutableStateOf<ProviderSetting?>(null) }
    var draftBaseSettings by remember(id) { mutableStateOf<Settings?>(null) }
    val provider = draft ?: saved
    val pager = rememberPagerState { 2 }
    val scope = rememberCoroutineScope()
    val toaster = LocalToaster.current
    val resources = LocalResources.current

    fun ProviderSetting.hostOrNull(): String? = when (this) {
        is ProviderSetting.OpenAI -> baseUrl.toHttpUrlOrNull()?.host?.lowercase()
        is ProviderSetting.Google -> baseUrl.toHttpUrlOrNull()?.host?.lowercase()
        is ProviderSetting.Claude -> baseUrl.toHttpUrlOrNull()?.host?.lowercase()
        is ProviderSetting.Codex -> "chatgpt.com"
    }
    val crossHostProtocolSwitch = draft != null &&
        draft!!::class != saved::class &&
        provider.hostOrNull() != saved.hostOrNull()

    fun updateDraft(updated: ProviderSetting) {
        if (updated == saved) {
            draft = null
            draftBaseSettings = null
        } else {
            if (draftBaseSettings == null) draftBaseSettings = settings
            draft = updated
        }
    }

    val persist = { newProvider: ProviderSetting ->
        val base = draftBaseSettings ?: settings
        val newSettings = base.copy(
            providers = base.providers.map {
                if (newProvider.id == it.id) {
                    newProvider
                } else {
                    it
                }
            }
        )
        vm.updateSettings(base, newSettings)
    }
    LaunchedEffect(saved) {
        if (draft == saved) {
            draft = null
            draftBaseSettings = null
        }
    }
    val save: () -> Unit = {
        val base = draftBaseSettings ?: settings
        val toSave = provider
        val newSettings = base.copy(
            providers = base.providers.map {
                if (toSave.id == it.id) toSave else it
            }
        )
        scope.launch {
            try {
                vm.saveSettings(base, newSettings)
                draft = null
                draftBaseSettings = null
                toaster.show(resources.getString(R.string.setting_provider_page_save_success), type = ToastType.Success)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                toaster.show(e.message ?: "保存失败，请重试", type = ToastType.Error)
            }
        }
    }
    val onDelete = {
        val newSettings = settings.copy(
            providers = settings.providers - saved
        )
        vm.updateSettings(settings, newSettings)
        navController.popBackStack()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    BackButton()
                },
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AutoAIIcon(provider.name, modifier = Modifier.size(22.dp))
                        Text(text = provider.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                },
                actions = {
                    if (draft != null && pager.currentPage == 1) {
                        TextButton(onClick = save) { Text("保存") }
                    }
                    val shareSheetState = rememberShareSheetState()
                    ShareSheet(shareSheetState)
                    IconButton(
                        onClick = {
                            shareSheetState.show(saved)
                        }
                    ) {
                        Icon(HugeIcons.Share01, null)
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = pager.currentPage == 0,
                    label = { Text(stringResource(id = R.string.setting_provider_page_configuration)) },
                    icon = { Icon(HugeIcons.Tools, null) },
                    onClick = {
                        scope.launch {
                            pager.animateScrollToPage(0)
                        }
                    }
                )
                NavigationBarItem(
                    selected = pager.currentPage == 1,
                    label = { Text(stringResource(id = R.string.setting_provider_page_models)) },
                    icon = { Icon(HugeIcons.Package01, null) },
                    onClick = {
                        scope.launch {
                            pager.animateScrollToPage(1)
                        }
                    }
                )
            }
        },
        containerColor = settingsScaffoldContainerColor(),
    ) {
        HorizontalPager(
            state = pager,
            modifier = Modifier
                .padding(it)
                .consumeWindowInsets(it)
        ) { page ->
            when (page) {
                0 -> {
                    SettingProviderConfigPage(
                        provider = provider,
                        onChange = ::updateDraft,
                        onSave = save,
                        onDelete = {
                            onDelete()
                        }
                    )
                }

                // Pager prefetch must not send requests while credentials are being typed.
                1 -> if (pager.currentPage == 1) {
                    SettingProviderModelPage(
                        provider = provider,
                        requireManualFetch = crossHostProtocolSwitch,
                        onEdit = { if (draft == null) persist(it) else updateDraft(it) },
                        onEditModel = { previous, desired ->
                            if (draft == null) vm.updateProviderModel(id, previous, desired)
                            else updateDraft(provider.editModel(desired))
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingProviderConfigPage(
    provider: ProviderSetting,
    onChange: (ProviderSetting) -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit
) {
    var showDeleteDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        ProviderConfigure(
            provider = provider,
            onEdit = onChange
        )

        if (provider is ProviderSetting.OpenAI) {
            SettingProviderBalanceOption(
                provider = provider,
                balanceOption = provider.balanceOption,
                onEdit = { onChange(provider.copyProvider(balanceOption = it)) }
            )
            ProviderBalanceText(providerSetting = provider, style = MaterialTheme.typography.labelSmall)
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ProviderConnectionTester(
                internalProvider = provider,
            )

            Spacer(Modifier.weight(1f))

            if (!provider.builtIn) {
                IconButton(
                    onClick = {
                        showDeleteDialog = true
                    },
                ) {
                    Icon(HugeIcons.Delete01, null)
                }
            }

            IconButton(
                onClick = {
                    onChange(provider.resetBaseUrlToDefault())
                },
                enabled = !provider.isUsingDefaultBaseUrl(),
            ) {
                Icon(
                    imageVector = HugeIcons.Refresh03,
                    contentDescription = stringResource(R.string.setting_model_page_reset_to_default)
                )
            }

            Button(onClick = onSave) {
                Text(stringResource(R.string.setting_provider_page_save))
            }
        }

        // 硅基流动图标
        if (provider is ProviderSetting.OpenAI && provider.baseUrl.contains("siliconflow.cn")) {
            SiliconFlowPowerByIcon(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(vertical = 16.dp)
            )
        }
    }

    // Delete confirmation dialog
    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = {
                Text(stringResource(R.string.confirm_delete))
            },
            text = {
                Text(stringResource(R.string.setting_provider_page_delete_dialog_text))
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteDialog = false
                        onDelete()
                    }
                ) {
                    Text(stringResource(R.string.delete))
                }
            }
        )
    }
}

@Composable
private fun SettingProviderModelPage(
    provider: ProviderSetting,
    requireManualFetch: Boolean,
    onEdit: (ProviderSetting) -> Unit,
    onEditModel: (Model, Model) -> Unit,
) {
    ModelList(
        providerSetting = provider,
        requireManualFetch = requireManualFetch,
        onUpdateProvider = onEdit,
        onEditModel = onEditModel,
    )
}

@Composable
private fun ModelList(
    providerSetting: ProviderSetting,
    requireManualFetch: Boolean,
    onUpdateProvider: (ProviderSetting) -> Unit,
    onEditModel: (Model, Model) -> Unit,
) {
    val providerManager = koinInject<ProviderManager>()
    val capabilitySync = koinInject<ModelCapabilitySync>()
    val capabilityState by capabilitySync.state.collectAsStateWithLifecycle()
    val capabilityScope = rememberCoroutineScope()
    var modelListRefresh by remember(providerSetting.id) { mutableStateOf(0) }
    val listingProvider = remember(providerSetting) { providerSetting.copyProvider(models = emptyList()) }
    var manualFetchRequested by remember(listingProvider) { mutableStateOf(false) }
    val shouldFetch = !requireManualFetch || manualFetchRequested
    val library = remember(listingProvider, modelListRefresh, shouldFetch) {
        ModelLibraryState().also { if (!shouldFetch) it.loading = false }
    }
    var showLibrary by remember { mutableStateOf(false) }
    val refresh: () -> Unit = {
        manualFetchRequested = true
        modelListRefresh++
    }
    LaunchedEffect(library, shouldFetch) {
        if (!shouldFetch) return@LaunchedEffect
        try {
            val discovered = providerManager.getProviderByType(listingProvider).listModels(listingProvider)
                .sortedBy { it.modelId }
            library.models = discovered
            if (listingProvider is ProviderSetting.Codex) capabilitySync.applyCodexMetadata(discovered, listingProvider)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            library.error = modelListingError(e)
        } finally {
            library.loading = false
        }
    }
    var expanded by rememberSaveable { mutableStateOf(true) }
    val lazyListState = rememberLazyListState()
    val reorderableLazyListState = rememberReorderableLazyListState(lazyListState) { from, to ->
        val fromIndex = providerSetting.models.indexOfFirst { it.id == from.key }
        val toIndex = providerSetting.models.indexOfFirst { it.id == to.key }
        if (fromIndex >= 0 && toIndex >= 0) onUpdateProvider(providerSetting.moveMove(fromIndex, toIndex))
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .floatingToolbarVerticalNestedScroll(
                    expanded = expanded,
                    onExpand = { expanded = true },
                    onCollapse = { expanded = false },
                ),
            contentPadding = PaddingValues(16.dp) + PaddingValues(bottom = 128.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            state = lazyListState
        ) {
            item {
                OutlinedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (!shouldFetch) {
                            Text(
                                "已切换渠道协议与目标域名，为避免将旧渠道密钥发往新服务商，请核对 API Key 并保存后手动点击「获取可用模型」。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        library.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                        // Keep a fixed 48dp height across idle, loading, and loaded states so the page never jumps vertically.
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            if (library.loading) {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
                                ) {
                                    LinearProgressIndicator(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(3.dp),
                                    )
                                    Text(
                                        text = "正在获取可用模型…",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                    )
                                }
                            } else {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    TextButton(onClick = refresh, enabled = !library.loading) {
                                        Text(
                                            when {
                                                library.error != null || modelListRefresh > 0 -> "重新获取"
                                                else -> "获取可用模型"
                                            }
                                        )
                                    }
                                    if (shouldFetch && library.error == null) {
                                        TextButton(onClick = { showLibrary = true }) {
                                            Text("可用模型 (${library.models.size})")
                                        }
                                    }
                                }
                            }
                        }
                        if (providerSetting is ProviderSetting.Codex) {
                            Text("Codex 官方模型能力", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "点底部模型库可自由勾选或移除 Codex 官方模型；已添加且开启自动识别的模型会随刷新更新图片、工具和推理能力，原有或手动设置保留。",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        } else {
                            Text("模型能力资料", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "自动识别会让图片、工具和推理能力每日跟随 models.dev 资料更新。新模型默认开启；原有模型保留当前设置，可在编辑中开启。离线继续使用已保存的资料。",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            capabilityState.error?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                            capabilityState.lastUpdatedAt?.let {
                                Text(
                                    "资料更新于 ${java.text.DateFormat.getDateTimeInstance().format(java.util.Date(it))}",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            TextButton(
                                onClick = { capabilityScope.launch { capabilitySync.refresh(force = true) } },
                                enabled = !capabilityState.refreshing,
                            ) { Text(if (capabilityState.refreshing) "正在更新资料…" else "立即更新模型资料") }
                        }
                    }
                }
            }
            // 模型列表
            if (providerSetting.models.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .padding(vertical = 12.dp)
                            .fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = stringResource(R.string.setting_provider_page_no_models),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "打开模型库勾选，或手动输入模型 ID。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                        )
                        Button(onClick = { showLibrary = true }) { Text("从可用模型添加") }
                    }
                }
            } else {
                items(providerSetting.models, key = { it.id }) { item ->
                    ReorderableItem(
                        state = reorderableLazyListState,
                        key = item.id
                    ) { isDragging ->
                        ModelCard(
                            model = item,
                            onDelete = {
                                onUpdateProvider(providerSetting.delModel(item))
                            },
                            onEdit = onEditModel,
                            parentProvider = providerSetting,
                            modifier = Modifier
                                .longPressDraggableHandle()
                                .graphicsLayer {
                                    if (isDragging) {
                                        scaleX = 1.05f
                                        scaleY = 1.05f
                                    } else {
                                        scaleX = 1f
                                        scaleY = 1f
                                    }
                                },
                        )
                    }
                }
            }
        }
        HorizontalFloatingToolbar(
            expanded = expanded,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .offset(y = -ScreenOffset),
        ) {
            AddModelButton(
                library = library,
                showLibrary = showLibrary,
                onShowLibrary = { showLibrary = it },
                onRetry = refresh,
                selectedModels = providerSetting.models,
                onAddModel = {
                    onUpdateProvider(providerSetting.addModel(it))
                },
                onRemoveModel = {
                    onUpdateProvider(providerSetting.delModel(it))
                },
                expanded = expanded,
                parentProvider = providerSetting,
                onUpdateProvider = onUpdateProvider
            )
        }
    }
}
