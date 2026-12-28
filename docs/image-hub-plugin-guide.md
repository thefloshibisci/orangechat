# ImageHub 共享图片工作台插件开发指南

本文面向需要在西瓜瓣（OrangeChat / WatermelonChat）中接入**原生缩略图预览**、**跨插件单项传图**及**跨窗口共享图片工作台**的插件作者。

---

## 1. 能力探测与版本兼容表

插件前端在接入前应先做运行时探测，不可按宿主版本号或插件 ID 硬编码假设能力存在：

```js
async function detectImageHub() {
    const api = window.OrangeBridge && window.OrangeBridge.imageHub;
    if (!api || typeof api.capabilities !== 'function') {
        return { supported: false, apiVersion: 0 };
    }
    const res = await api.capabilities();
    return res && res.ok ? { supported: true, ...res } : { supported: false, apiVersion: 0 };
}
```

| 宿主能力 | 探测方式 | 旧宿主兼容回退 |
|---|---|---|
| 原生私有资产缩略图 (`https://imagehub.invalid/private/...`) | `caps.capabilities.privatePreview === true` | 退回逐片 `Bridge.getData(key + '.' + i)` 拼装 |
| 跨插件单项传图（绘图 → 海螺首帧等） | `caps.capabilities.transferHandoff === true` | 退回 `Bridge.saveImageAsset(assetKey)` 保存原图 |
| 共享图片工作台读写 (`imageHub.list` / `publishAsset`) | `caps.capabilities.sharedHub === true` | 仅操作本插件私有存储 |
| 模型工具注入 `hub_image_base64` / `hub_image_mime` | `manifest.json` 声明 `imagehub.read` 与参数 `source` | 旧插件继续沿用 `chat_image_*` + `conversation_sync` |

---

## 2. 权限与标识分离规则

### 权限声明（`manifest.json` 的 `permissions` 数组）
所有权限**默认关闭**，需用户在原生弹窗或插件详情页显式授权，插件升级不会静默开通，卸载时自动撤销：

- `imagehub.read`：读取用户显式共享到工作台的图片列表与原图（**`conversation_sync` 不会自动赋予此权限**）。
- `imagehub.publish`：将**本插件自己**的分片图片资产发布到工作台（无法读取其他插件私有键）。
- `imagehub.import`：接收用户主动从工作台或其他插件交付到本插件指定素材位（如 `first_frame`）的单张图片，**无需**授予全局 `imagehub.read`。

### 标识严格分离（禁止混用）
- `attachment_id`：当前聊天分支/本轮图片（`chat_images` 工具 + `chat_image_base64`）。
- `hub_image_id`：工作台持久共享图片（`image_hub` 工具 + `hub_image_base64`）。
- `image_id`：保留给插件自身内部参数（例如 NAI 底图 ID）。
- `previewUrl`（`https://imagehub.invalid/...`）：仅限当前页面生命周期有效的临时展示地址，**禁止持久化存储当作 ID**。

### 统一错误码
`not_found_or_denied`、`source_changed`、`invalid_image`、`too_large`、`slot_occupied`、`disk_full`、`unsupported`、`cancelled`。

---

## 3. 最小示例一：绘图插件 → 视频插件首帧（无聊天、无扣费、不自动覆盖）

### A. 发送端（如绘图工坊，声明 `permissions: ["imagehub.publish"]`）

```js
// 1. 列表页原生流式缩略图预览（不再触发 96 分片 JS getData 循环）
const preview = await window.OrangeBridge.imageHub.privatePreviewUrl(assetKey, 480);
if (preview.ok) {
    imgEl.src = preview.url;
}

// 2. 点击「共享到工作台」（推荐传幂等键防止重复点击双写）
await window.OrangeBridge.imageHub.publishAsset(assetKey, {
    storageMode: 'copy', // 'copy' 独立副本 | 'ref' 跟随原图
    idempotencyKey: `publish:${assetKey}:copy`
});

// 3. 点击「用其他插件打开」（弹出宿主原生目标插件与首帧/尾帧/参考图选择器；无兼容插件时提供保存原图）
await window.OrangeBridge.imageHub.openWithPlugin({
    assetKey: assetKey,
    storageMode: 'copy'
});
```

### B. 接收端（如海螺视频插件，声明 `permissions: ["imagehub.import"]`）

```js
// 页面启动时检查是否有用户刚刚发来的单张图片交付
async function checkPendingHandoff() {
    const res = await window.OrangeBridge.imageHub.pendingTransfer();
    if (!res.ok || !res.transfer) return;

    const { ticketId, hubImageId, targetSlot, previewUrl } = res.transfer;
    // 先展示待导入缩略图（不会消耗单次票据）
    pendingPreviewImg.src = previewUrl;

    // 尝试导入到目标素材位（默认 overwrite: false）
    const requestId = `import_${ticketId}`;
    let imported = await window.OrangeBridge.imageHub.importImage({
        hubImageId,
        targetSlot,
        ticketId,
        requestId,
        overwrite: false
    });

    // 若该素材位（如 first_frame）已被占用，弹窗请用户确认覆盖后再重试
    if (!imported.ok && imported.code === 'slot_occupied') {
        const confirmed = await askUserConfirm(`素材位 ${targetSlot} 已有图片，是否覆盖？`);
        if (!confirmed) {
            await window.OrangeBridge.imageHub.consumeTransfer(ticketId);
            return;
        }
        imported = await window.OrangeBridge.imageHub.importImage({
            hubImageId,
            targetSlot,
            ticketId,
            requestId,
            overwrite: true
        });
    }

    if (imported.ok) {
        // imported.assetKey 已写入本插件自己的 PluginDataStore，完全独立且未触发任何生成/扣费
        slotPreviewImg.src = imported.previewUrl;
    }
}
```

---

## 4. 最小示例二：模型工具按 `hub_image_id` 读取工作台共享图片

在插件 `manifest.json` 中声明 `imagehub.read` 及宿主注入参数：

```json
{
  "id": "com.example.gallery",
  "name": "示例图库",
  "permissions": ["imagehub.read"],
  "tools": [
    {
      "name": "save_hub_photo",
      "description": "将图片工作台中的一张已共享图片收藏到远端图库",
      "parameters": [
        { "name": "album", "type": "string", "description": "目标相册名", "required": false },
        { "name": "image_data", "type": "string", "source": "hub_image_base64" },
        { "name": "image_mime", "type": "string", "source": "hub_image_mime" }
      ]
    }
  ]
}
```

当用户在插件详情页或弹窗中授予 `imagehub.read` 后：
1. 宿主自动向模型开放 `image_hub` 工具（`action = "list" | "preview"`），并向 `save_hub_photo` 暴露 `hub_image_id` 参数；`image_data` / `image_mime` 对模型隐藏，由宿主实时校验原图哈希后注入。
2. 缺失、无效、源图已变更（`source_changed`）或撤权后的请求会直接返回结构化错误码，**绝不回退到最近一张图**。
3. 宿主在工具输出后附带 `hub_image_input` 回执，记录 `hub_image_id`、`original_sha256`、`sha256` 及尺寸。
