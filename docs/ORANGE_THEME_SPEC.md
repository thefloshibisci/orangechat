# WatermelonChatTheme v2 主题包规范

> 适用版本：WatermelonChat 2.2.11+（`watermelonchat-theme` / `schemaVersion: 2`）
> 相关实现：`app/src/main/java/me/rerere/rikkahub/theme/orange/`
> 相关文档：[原生主题接口与插件桥接](ORANGE_THEME_NATIVE_API.md) · [美化包作者指南（独立制作标准）](WATERMELONCHAT_THEME_AUTHORING_GUIDE.md)

WatermelonChatTheme v2 是**纯声明式主题包**（`WatermelonChatTheme.zip`）：一套 ZIP 里用 `manifest.json` + `theme.json` 描述整套视觉（Material 配色角色、聊天气泡、思考链、代码高亮、引用块、工具调用状态、特殊消息卡片、聊天背景、主/次字体、空状态/加载插图、圆角），不包含任何可执行代码。v1 的 JSON 主题包（`ThemePackageReader`）保持原样并行存在，两者互不影响：v2 用独立设置字段 `orangeThemeId` 跟踪生效主题，v1 仍走 `themeId` / `customThemes`。

- 演示包：`release/watermelonchat-themes/sunset-citrus-1.0.0.zip`（完整）与 `mint-morning-1.0.0.zip`（无自定义字体的轻量示例）
- 生成脚本：`tools/build_demo_theme_packages.py`（自绘素材 + OFL 字体）
- 插件：`plugins/theme-manager` → `release/theme-manager-plugin/theme-manager-1.1.0.zip`

---

## 1. ZIP 结构与安全白名单

一个合法的 `WatermelonChatTheme.zip`（UTF-8 文件名，`/` 分隔）：

```
manifest.json                       # 必需，包清单（根目录）
theme.json                          # 必需，主题 token（根目录）
preview.png                         # 可选，清单预览图（根目录 preview.(png|jpg|jpeg|webp|gif)）
fonts/<name>.ttf | .otf             # 可选，字体
backgrounds/<name>.png|jpg|jpeg|webp|gif
illustrations/<name>.png|jpg|jpeg|webp|gif
assets/<name>.<image>               # 可选资源库
assets/<subdir>/<name>.<image>      # 仅 assets/ 允许一层子目录
```

| 限制 | 值 | 说明 |
| --- | --- | --- |
| ZIP 文件大小 | 40 MB | `OrangeThemeZipReader.MAX_ARCHIVE_BYTES`，流式超限即中止 |
| 解压后总大小 | 80 MB | `MAX_TOTAL_BYTES` |
| 条目数 | 200 | `MAX_ENTRIES`（含目录条目） |
| manifest.json / theme.json | 各 512 KB | `MAX_JSON_BYTES` |
| 单字体（ttf/otf） | 12 MB | `MAX_FONT_BYTES` |
| 单图片（png/jpg/jpeg/webp/gif） | 8 MB | `MAX_IMAGE_BYTES` |

**拒绝以下内容（整个导入失败并给出中文原因）：**

- 非白名单扩展名：仅 `json / ttf / otf / png / jpg / jpeg / webp / gif`；`.js`、`.html`、`.svg`、`.txt`、`.sh`、`.dex` 等一律拒绝；
- 不在白名单目录下的文件（如 `ui/index.html`、根目录任意文件、`fonts/` 下的图片、`backgrounds/` 下的 `.ttf`、`fonts/a/b.ttf` 等）；
- 绝对路径（`/x`、`C:/x`）、反斜杠路径、含 NUL/控制字符、空段、`.`/`..` 段、超长名字（>240）；
- 重复条目（按规范化名称）、目录条目声明为文件等异常；
- 不支持的 `schemaVersion`（非 2）、`format` 不是 `watermelonchat-theme`（旧版 `orangechat-theme` 仅作兼容读取）、非法 `id`、缺失必填 manifest 字段、不兼容的 `compatibility` 范围；
- manifest / theme JSON 中**同级重复键**（含 `\u` 转义后等价的重复键，由 `StrictJson.requireUniqueKeys` 检查）；
- 字体/图片实际字节与 `manifest.resources` 声明的 `bytes` / `sha256` 不一致——**不失败**，见 §5 回退规则。

> 运行时解压目标目录是应用私有隔离目录（`filesDir/themes/.staging-<uuid>` 或预览缓存），每个条目解压前会复核 canonical path 必须位于目标目录内（Zip Slip 防护），且解压是流式限量的（不信任 ZIP 头部声明的大小）。

ZIP 不允许加密、不允许符号链接（ZIP 条目按普通文件流读取）。目录条目仅允许 `fonts/`、`backgrounds/`、`illustrations/`、`assets/`（及 `assets/<subdir>/`），会被跳过。

---

## 2. `manifest.json`

严格校验的必填字段：`format`、`schemaVersion`、`id`、`name`、`version`。未知的顶层键会被忽略（便于向后兼容扩展）。

```json
{
  "format": "watermelonchat-theme",
  "schemaVersion": 2,
  "id": "com.watermelonchat.demo.sunset",
  "name": "落日橘光",
  "version": "1.0.0",
  "author": "深屿",
  "description": "完整示例主题：…",
  "license": "Theme artwork & config: MIT. Fonts: ZCOOL XiaoWei & ZCOOL KuaiLe, SIL OFL 1.1.",
  "preview": "preview.png",
  "compatibility": { "minAppVersion": "2.2.0", "maxAppVersion": "2.99.99" },
  "resources": [
    { "path": "preview.png", "type": "image", "role": "preview", "bytes": 99296, "sha256": "5a1e…" },
    { "path": "fonts/ZCOOLXiaoWei-Regular.ttf", "type": "font", "role": "font.main", "bytes": 6313808, "sha256": "…" },
    { "path": "backgrounds/sunset-light.jpg", "type": "image", "role": "chatBackground.light", "bytes": 22520, "sha256": "…" }
  ]
}
```

| 字段 | 类型 | 必填 | 规则 |
| --- | --- | --- | --- |
| `format` | string | ✅ | 必须等于 `watermelonchat-theme`（v1 JSON 主题包不认这个格式，反之 v2 也不认 v1）。**兼容**：读取端仍接受旧包 `orangechat-theme`（仅向后兼容已安装/旧 ZIP；新包一律写 `watermelonchat-theme`） |
| `schemaVersion` | int | ✅ | 必须等于 `2`；其他值 → `不支持的 unsupported 版本` 错误（用于未来 v3 协商） |
| `id` | string | ✅ | 正则 `[a-z0-9][a-z0-9._-]{1,63}`；作为隔离目录名与 `orangeThemeId`；不能是内置保留 `watermelonchat.default` |
| `name` | string | ✅ | 1..80 字符 |
| `version` | string | ✅ | 1..40 字符（建议 semver，如 `1.0.0`） |
| `author` | string | — | ≤80 字符 |
| `description` | string | — | ≤500 字符 |
| `license` | string | — | ≤300 字符；建议写明主题配置/素材与字体许可（字体 OFL 原文随分发包附带）。超过 300 时置空 |
| `preview` | string | — | 根目录 `preview.(png\|jpg\|jpeg\|webp\|gif)`，必须真实存在且已声明/校验通过，否则导入失败或预览置空 |
| `compatibility.minAppVersion` | semver | — | 低于当前西瓜瓣版本 → 拒绝安装 |
| `compatibility.maxAppVersion` | semver | — | 当前版本高于它 → 拒绝安装 |
| `resources[]` | array | — | 见下 |

`resources[]` 元素：

| 字段 | 说明 |
| --- | --- |
| `path` | 必须是 §1 白名单路径且真实存在于 ZIP 中，否则整个包拒绝 |
| `type` | 自由字符串，示例 `image` / `font` / `file` |
| `role` | 自由字符串，示例 `preview` / `font.main` / `font.secondary` / `chatBackground.light` / `chatBackground.dark` / `illustration.emptyState` / `illustration.loading` |
| `bytes` | 可选；若存在且与实际大小不符 → 该资源判为**校验失败**（警告 + 被引用处回退内置默认） |
| `sha256` | 可选；64 位小写十六进制；若存在且不匹配 → 同上 |

**版本兼容规则**（`OrangeThemeZipReader.checkCompatibility`，按 semver 主/次/修订比较，忽略 `v` 前缀与 `-`/`+` 后缀）：

- `current = BuildConfig.VERSION_NAME`（本仓库 2.2.11）；
- `current < minAppVersion` → 不兼容：`主题包要求西瓜瓣 ≥ X，当前为 Y`；
- `current > maxAppVersion` → 不兼容：`主题包仅兼容西瓜瓣 ≤ X，当前为 Y`；
- 缺失某端 → 该端不限制；版本号格式非法 → 导入失败（manifest 结构错误）。

不兼容的包在**校验阶段就直接拒绝**：不会安装、不会覆盖已装主题、不会改当前设置。

---

## 3. `theme.json`

所有分组都可选；缺失的组/字段回退到**内置默认主题**（由 `OrangeThemeDefaults` 从 Sakura 预设与当前 Material 配色生成，自动跟随浅/深色）。非法值/越界数值不会导致崩溃或整包失败：产生一条中文 warning 并回退该字段默认值。

`theme.json` 可选顶层 `id`（若存在必须与 manifest 一致，否则结构错误）、`name`（≤80 字符，缺省用 manifest.name）、`appearance`：

| `appearance` | 语义 |
| --- | --- |
| `auto`（默认）/缺省 | 跟随 App 当前浅色/深色模式，分别取 `light` / `dark` 两套 token |
| `light` / `dark` | 协议预留：声明主题期望的明暗倾向；**当前运行时不会锁定或切换 App 明暗模式**（两套 token 仍按 App 实际模式选取） |

> 每个分组（`colors`、`extended`、`bubbles`、`reasoning`、`code`、`quote`、`toolCall`、`special`、`chatBackground`）支持两种写法：
>
> 1. 分模式：`{ "light": {...}, "dark": {...} }`（推荐；缺某端则该端整组回退默认）
> 2. 不分模式（平铺）：直接写字段，浅/深两套使用同一组值。
>
> `bubbles` 内部固定再分 `user` / `assistant` 两组；`code.syntax` 是嵌套对象；`shapes` / `typography` / `illustrations` 是全局单套（不分明暗）。

颜色格式：`#RRGGBB`（不透明）或 `#AARRGGBB`（带 alpha，Android 顺序：前两位 alpha）。示例 `#E56B2C`、`#1AFFE7D2`。颜色解析失败 → warning + 默认值。

### 3.1 `colors` — Material 3 配色角色（36 个）

`primary` `onPrimary` `primaryContainer` `onPrimaryContainer`
`secondary` `onSecondary` `secondaryContainer` `onSecondaryContainer`
`tertiary` `onTertiary` `tertiaryContainer` `onTertiaryContainer`
`error` `onError` `errorContainer` `onErrorContainer`
`background` `onBackground` `surface` `onSurface` `surfaceVariant` `onSurfaceVariant`
`outline` `outlineVariant` `scrim` `inverseSurface` `inverseOnSurface` `inversePrimary`
`surfaceDim` `surfaceBright` `surfaceContainerLowest` `surfaceContainerLow` `surfaceContainer` `surfaceContainerHigh` `surfaceContainerHighest` `surfaceTint`

未写的角色保留内置默认主题对应角色（不是从你写的 `primary` 自动推导）。官方演示 `theme.json` 写了其中 35 个常用角色（未写 `surfaceTint`，回退默认）；想完整控制可补写 `surfaceTint`。

### 3.2 `extended` — Material 角色之外的语义色（17 个）

| 字段 | 用途 / 接入点 |
| --- | --- |
| `cardBackground` | 共享卡片背景（`PackageSurfaceTokens.cardBackground`，设置/扩展等使用 `packageCardBackground` 的卡片） |
| `cardBorder` | 共享卡片边框 |
| `menuBackground` | 菜单/弹层背景（协议保留 + 预览展示） |
| `dialogBackground` | 对话框背景（协议保留 + 预览展示） |
| `inputBackground` | 聊天输入框背景（`ChatInput`，未设 `inputFieldColor` 时） |
| `inputBorder` | 聊天输入框边框（`useMaterialBorder` 模式） |
| `divider` | 分割线（协议保留 + 预览展示） |
| `shadow` | 共享阴影色（`PackageSurfaceTokens.shadow`） |
| `selected` | 选中态底色（`PackageSurfaceTokens.selected`） |
| `statusBar` | 状态栏颜色（`window.statusBarColor`，Android 15+ 系统强制透明，见 §6） |
| `navigationBar` | 导航栏颜色（同上） |
| `textPrimary` | 主文字色（协议保留；实际正文颜色由 `onSurface`/`onBackground`/气泡 `text` 决定） |
| `textSecondary` | 次要文字色（共享 surface 的 `mutedText`） |
| `textPlaceholder` | 输入框占位符颜色（`ChatInput`） |
| `inputText` | 输入框文字 & 光标颜色（`ChatInput`） |
| `timestampText` | 时间戳颜色（协议保留 + 预览展示） |
| `specialText` | 特殊消息文字色（协议保留；`special` 组用于互动卡片） |

### 3.3 `bubbles` — 聊天气泡

```json
"bubbles": {
  "light": {
    "user": {
      "background": "#E56B2C", "text": "#FFFFFF", "border": "#C9581E", "borderWidthDp": 0,
      "shadow": { "color": "#40B84A14", "elevationDp": 2 },
      "cornerRadiusDp": 20, "opacity": 1.0
    },
    "assistant": {
      "background": "#FFFDFB", "text": "#2C1D14", "border": "#F0D6C4", "borderWidthDp": 1,
      "shadow": { "color": "#1F8A4B20", "elevationDp": 1 },
      "cornerRadiusDp": 20, "opacity": 1.0
    }
  },
  "dark": { "user": {…}, "assistant": {…} }
}
```

| 字段 | 范围 / 默认 | 说明 |
| --- | --- | --- |
| `background` | 颜色；默认用户 `secondaryContainer`、助手 `surfaceContainerHigh` | 气泡底色（可带 alpha，与 `opacity` 相乘） |
| `text` | 颜色；默认用户 `onSecondaryContainer`、助手 `onSurface` | 气泡内 Markdown 正文/引用/code 的默认内容色 |
| `border` | 颜色；默认透明 | 仅 `borderWidthDp > 0` 时绘制；覆盖玻璃/半透明材质的默认描边 |
| `borderWidthDp` | 0..12，默认 0 | 边框宽度 |
| `shadow.color` | 颜色；默认 `#000000` | 阴影颜色 |
| `shadow.elevationDp` | 0..24，默认 0 | 阴影高度（`Modifier.shadow`，不裁剪气泡形状） |
| `cornerRadiusDp` | 0..48，默认 16 | 气泡圆角（主题应用时 `bubbleCornerRadius` 被重置为 16 → 用主题值；用户之后可拖动滑块覆盖） |
| `opacity` | 0..1，默认 1 | 气泡整体底色透明度（用户把"气泡透明度"滑块调离 0 后用用户值） |

优先级：`displaySetting.userBubbleColor/assistantBubbleColor`（用户显式单点覆盖，非空时）> 主题 `bubbles` > Material 角色默认。**注意（R4 审查后如实说明）**：当前实现中一旦用户显式设置了该侧气泡颜色，该侧气泡会整体回退原气泡样式（圆角/边框/阴影/文字色/透明度也一起回退），而不是只替换颜色；清除该覆盖（或重新应用主题）即可恢复整套主题气泡。助手/用户气泡背景图（`userBubbleImagePath`/`assistantBubbleImagePath`）与头像框仍按原逻辑生效。主题 `cornerRadiusDp`/`opacity` 仅在用户对应滑块为默认哨兵（圆角=16、透明度=0）时生效；用户之后调到其它值即用用户值。

### 3.4 `reasoning` — 思考链

| 字段 | 范围 / 默认 | 说明 |
| --- | --- | --- |
| `background` | 颜色；默认 `surfaceContainer` | 思考链卡片容器色 |
| `text` | 颜色；默认 `onSurfaceVariant` | 步骤正文色 |
| `title` | 颜色；默认 `primary` | 展开/折叠按钮图标与文字色 |
| `collapsedBackground` / `expandedBackground` | 颜色；缺省 = `background` | 协议保留（当前折叠/展开共用 `background`；预览按 `background` 渲染） |
| `border` | 颜色；默认 `outlineVariant` | 卡片描边 & 时间线竖线（alpha>0 时绘制 1dp 边框） |
| `cornerRadiusDp` | 0..48，默认 16 | 卡片圆角 |
| `opacity` | 0..1，默认 1 | 容器不透明度（与背景 alpha 相乘；用户"思考链透明度"滑块 >0 时用用户值） |

工具调用步骤渲染在思考链时间线内，继承该容器；工具错误文字色取 `toolCall.error`。用户显式 `thinkingBubbleColor` 仍优先于主题；与气泡同理，显式设置该颜色后思考链整体回退原样式（圆角/边框/文字色/透明度也回退），并非只替换颜色；用户"思考链透明度"滑块默认 0（哨兵）时才用主题 `opacity`。

### 3.5 `code` — 代码块与语法高亮

| 字段 | 说明 |
| --- | --- |
| `background` | 代码块底色 |
| `text` | 代码普通 token（标识符/空白等）文字色；**显式 `chatTextColor` 优先**（R4：经 `HighlightText(color=…)` 真正生效；头部语言标签/操作图标仍用 Material `onSurfaceVariant`） |
| `border` | 代码块边框色（1dp） |
| `headerBackground` | 代码块头部（语言标签/复制等操作栏）底色 |
| `syntax` | 15 个语法色：`keyword` `string` `number` `comment` `function` `operator` `punctuation` `className` `property` `boolean` `variable` `tag` `attrName` `attrValue` `fallback` |

`syntax` 通过 `OrangeThemeDefaults.syntaxPalette()` 转换为 `HighlightTextColorPalette` 驱动高亮；未写字段沿用内置 Atom One Light/Dark 对应色。代码块仍使用 Material `large` 形状。

### 3.6 `quote` — 引用块

`background`、`border`（左侧 3dp 竖条 & 文字斜体）、`text`。未启用主题包/字段缺失回退原 Material 值。

### 3.7 `toolCall` — 工具调用状态色

`background` `text` `border` `running` `success` `error`。

- **已接入原生**：`error` → 工具步骤错误文字色（`ChatMessageTools`）；
- `background` / `text` / `border` / `running` / `success` 已解析并在主题管理插件的综合预览中呈现；原生工具步骤卡片本体使用 `reasoning`/Material surface 角色，状态徽标暂未全部单独接槽（见 §6 接入矩阵）。

### 3.8 `special` — 特殊消息 / 互动卡片

`text`、`background`、`border`。接入 `RichChatCards` 的 `themedInteractionColors()`：互动玻璃卡片（`InteractionGlass`）、通话记录卡片、礼物/红包面板等的渐变底色、正文与强调色。未启用主题包时回退内置 sakura/lavender/ice 三套色板。

**覆盖范围（R4 审查后如实说明）**：原生接入目前限于 `RichChatCards.kt` 内这些互动卡；`InteractionGiftDesign.kt`、`ChatMessageAudioBubbles.kt`、`GlassCallPanel.kt`、`VideoCallPage.kt`、`CallHistoryPage.kt` 里直接调用旧 `interactionColors()` 的少数专用界面（语音/视频通话中面板、通话历史、部分礼物动效）仍使用旧色板，暗色 v2 主题下这些专用界面可能出现浅色卡片；`special.border` 也尚未用于 `RichChatCards` 中硬编码白色描边的两类卡片。属已知限制，见 §6。

### 3.9 `chatBackground` — 聊天背景

| 字段 | 范围 / 默认 | 说明 |
| --- | --- | --- |
| `color` | 颜色，可空；默认 null | 纯色底层；null → `scheme.background` |
| `image` | 素材路径（`backgrounds/…` 或 `assets/…`，必须是图片扩展名），可空 | 背景图；必须在 `manifest.resources` 中声明且校验通过，否则 warning + 回退纯色/默认 |
| `scale` | `crop`（默认） / `fit` / `fill` / `inside` / `none` | 映射 Compose `ContentScale`（`fill`→`FillBounds`） |
| `alignment` | `center`（默认） / `top` / `bottom` / `start`（`left`） / `end`（`right`） / `top_start`（`topstart`/`top-left`） / `top_end` / `bottom_start` / `bottom_end` | 图片对齐 |
| `opacity` | 0..1，默认 1 | 背景图透明度 |
| `overlayColor` | 颜色，可空；默认 null | 图片之上的叠加遮罩（可做暗化/暖色滤镜） |
| `blurRadiusDp` | 0..40，默认 0 | 背景图模糊（Android 12+ 生效；低版本自动忽略） |

**显示优先级**：助手单独背景图（`assistant.background`，且**本地文件存在/可用**、非滚动截屏中）> 用户显式 `chatBackgroundColor` > 主题 `chatBackground` > 页面底色。若 `assistant.background` 是失效的本地路径（例如恢复旧备份或换应用包名后绝对路径不存在），会自动跳过该助手背景并让位给主题/纯色背景（`isAssistantBackgroundUsable`；真机 R3），不会"吞掉"主题背景；网络图/content URI/未知格式仍按原逻辑优先。v2 主题生效时不再绘制旧 `pearltide` 预设自带背景图。助手背景图的透明度/渐变逻辑保持不变。

**边界（R4 审查）**：滚动长图合成窗口（MIUI `LocalScrollCaptureInProgress`）内不绘制任何背景图（助手/主题/pearltide），只保留纯色底层，避免长图合成重复叠图；`blurRadiusDp` 仅 Android 12+ 生效、低版本忽略。**已知限制**：`GLASS`/`TRANSLUCENT` 材质 + 开启"实时气泡模糊"时，气泡背后的模糊取样层只包含 `baseColor`/`assistant.background`（不含主题背景图与 overlay），因此该模式下气泡边缘会模糊到主题底色而非主题背景插画；`FLAT` 模式（默认）不受影响。

### 3.10 `typography` — 主/次字体

| 字段 | 说明 |
| --- | --- |
| `mainFont` | 主字体相对路径（仅 `fonts/x.ttf` / `fonts/x.otf`；`assets/` 只允许图片），可空；需在 `manifest.resources` 中声明 | 
| `secondaryFont` | 次字体路径，可空（缺省回退主字体 / 系统默认；只有次字体时 label 用次字体，正文保持系统默认） | 
| `scale` | 0.5..2.0，默认 1.0；对 Material Typography **全部 30 个文本样式**（15 个标准 + 15 个 `*Emphasized`）字号/行高按比例缩放，**不依赖字体是否存在** |

字体通过 `FontFamily(Font(File))` 加载；加载前校验字体文件魔数（TTF/OTF/TTC），空壳/非字体字节 → warning + 回退系统默认字体；运行时加载失败同样 warning。接入点：

- Material `Typography`：主字体 → display/headline/title/body（含 Emphasized）；次字体 → label 类（含 Emphasized）；`scale` 同步缩放；只有次字体时也生效。
- 聊天消息正文（`ChatMessage`）：用户未显式选字体（`chatFontFamily == DEFAULT`，或 CUSTOM 但文件失效）时使用主题 `mainFont`；显式 SERIF / MONOSPACE / 有效 CUSTOM 仍优先。
- 插件预览页通过 `@font-face` 使用同一字体文件。

### 3.11 `illustrations` — 空状态 / 加载插图

| 字段 | 说明 | 原生接入 |
| --- | --- | --- |
| `emptyState` | 通用空状态插图（PNG/WebP/JPG/GIF） | ✅ `ExtensionEmptyState`（扩展/助手扩展等页面的空状态） |
| `emptyChat` | 聊天列表空状态插图 | 协议保留（当前仓库无通用聊天空状态组件；插件预览展示） |
| `emptySearch` | 搜索空结果插图 | 协议保留（同上） |
| `loading` | 加载动画/占位素材（GIF/WebP 动图） | ✅ `RabbitLoadingIndicator`（提供时替换默认兔子动效；`useAppIconStyleLoadingIndicator` 开关不再影响主题加载图） |

GIF 依赖 Coil 的动图解码（App 已配置）；静态图直接显示。素材缺失/校验失败 → warning 并回退原有默认 UI。

### 3.12 `shapes` — 圆角

`cornerSmallDp`、`cornerMediumDp`、`cornerLargeDp`（各 0..48）。v2 主题生效时映射为 Material `Shapes`（small/medium/large；extraLarge 由 large 推导），影响卡片、对话框、输入框、代码块等使用 `MaterialTheme.shapes` 的组件。旧 v1 主题包的 shapes 逻辑保持原样。

---

## 4. 运行时优先级与"选项 B"重置策略

**主题包生效条件**：`settings.orangeThemeId` 非空且对应主题安装目录能通过完整校验。此时 `RikkahubTheme` 用主题的 `mode(darkTheme)` 驱动：

1. `colorScheme` = 主题 `colors`（浅/深各一套）→ 被显式覆盖项再叠加：`primaryColor`、`globalTextColor`、界面透明度（`interfaceSurfaceOpacity` / `popupSurfaceOpacity`）；AMOLED 纯黑逻辑沿用。
2. `Typography` = 主题字体/缩放（见 §3.10）。
3. `Shapes` = 主题 `shapes`。
4. `LocalOrangeThemeSpec` / `LocalOrangeModeTokens` 下发给组件（气泡、思考链、代码、引用、输入框、背景、插图、状态栏、共享 surface 角色）。
5. `dynamicColor` 被忽略（应用主题时已置 false）；旧 `themeId` / v1 `customThemes` 仍保留在设置里但不参与 v2 生效时的绘制。
6. `orangeThemeId` 为空 / 主题损坏 → **完全回到原有逻辑**（预设主题 / 动态取色 / v1 包 / 自定义取色），不改动任何旧设置。
7. **退出 v2 的旧入口（R4 修复）**：在「设置→主题」选择旧预设/自定义主题/旧版 v1 主题包、在旧主题选择页切换、或应用插件 Web UI 主题包时，都会同时把 `orangeThemeId = null`（等于退出 v2）；「使用中」标记也只在这些入口且 `orangeThemeId == null` 时高亮，避免"选了没反应/旧主题仍显示使用中"。
8. **显式文字色覆盖**：`chatTextColor` 同时作用于正文、引用块与代码块（R4 修复：普通 token/引用文字尊重已指定的 `LocalTextStyle.color`，不再被主题 `quote.text`/`code.text` 覆盖）；`globalTextColor` 仅改写 Material scheme 的 `onSurface*`，不会改写气泡/引用/代码等 v2 专用 token（需要整体改色请用主题 token 或先清 `globalTextColor`）。
9. **字体加载前/首帧**：`OrangeThemeManager` 首次扫描异步进行；`OrangeThemeUiState.registryLoaded=false` 时不产生"主题不存在/已损坏"假警告（R4 修复）。首帧仍可能短暂显示旧预设再切到 v2 主题（启动瞬间 1~2 帧，属已知限制）。

**应用 v2 主题（`apply(id)`，默认 `resetDisplayOverrides = true`）**会：

- 设 `orangeThemeId = id`、`dynamicColor = false`；
- 把**主题外观级单点覆盖**重置为默认值（这样整套主题才可见）：
  `primaryColor`、`globalTextColor`、`chatTextColor`、`userBubbleColor`、`assistantBubbleColor`、`thinkingBubbleColor`、`chatBubbleTransparency=0`、`thinkingChainTransparency=0`、`bubbleCornerRadius=16`、`userBubbleImagePath=""`、`assistantBubbleImagePath=""`、`bubbleImageOverlayEnabled=false`、`chatBackgroundColor=null`、`inputFieldColor=null`、`chatFontFamily=DEFAULT`、`customFontPath=""`（共 16 项，见 `ORANGE_THEME_RESET_FIELDS`）。

**保留不动**（个性化 & 全局设置）：每个助手/用户的头像与头像框（`userAvatarFramePath`、`aiAvatarFramePath`、偏移/缩放）、助手背景图与透明度、抽屉/设置页/输入框背景图（`drawerBackgroundPath`、`settingsBackgroundPath`、`inputBackgroundPath`）、模糊与界面透明度（`enableBlurEffect`、`interfaceBlurRadius`、`interfaceSurfaceOpacity`、`popupSurfaceOpacity`、`chatBubbleRealtimeBlur` 等）、字号比例、思考链字号、聊天显示模式、`materialMode`、代码块/行号/自动换行、`sendOnEnter`、快捷消息、模型/Provider 配置、聊天记录、其他插件数据等。

**恢复默认主题（`restoreDefault()`）**：`orangeThemeId=null`、`themeId=PresetThemes[0].id`、"樱花" 预设、`dynamicColor=true`，并执行同一批 16 项外观覆盖重置；不删除任何已安装主题包。

**删除主题（`deleteTheme(id)`）**：仅删除该主题的隔离目录；若删的是当前生效主题，先执行 `restoreDefault()`（含外观覆盖重置）再删目录；内置默认 `watermelonchat.default` 不可删。

**用户之后手改**：应用主题后，用户仍可在设置里重新调气泡颜色、圆角、透明度、字体等；这些显式值与主题的优先级遵循"用户显式覆盖 > 主题 token"（见各节说明）。再点一次"应用"会重新清空这些单点覆盖。

---

## 5. 回退与容错规则（不崩溃、不中断使用）

| 情形 | 行为 |
| --- | --- |
| `theme.json` 缺失某组/字段 | 使用内置默认主题对应值（不产生 warning） |
| 颜色格式错误 | warning + 该字段回退默认 |
| 数值越界（如 `cornerRadiusDp: 999`、`opacity: 5`） | warning + 该字段回退默认 |
| 枚举值非法（`scale`/`alignment`/`appearance`） | warning + 回退默认 |
| `manifest.resources` 的 `bytes`/`sha256` 与实际不符 | warning；该资源视为不可用：被引用的背景图/字体/插图等回退默认，`preview` 置空 |
| `theme.json` 引用了缺失/未声明/不在白名单的素材 | warning + 该引用回退默认（不阻断导入）。**R4 起未在 `manifest.resources` 声明的文件即使存在于 ZIP 中也不会被引用**（`resolveResource` 检查 declared），背景图/插图还会检查必须是图片扩展名（`resolveImage`） |
| ZIP 中存在未在 `manifest.resources` 声明的额外文件 | warning（列名）；解压后不使用，不会进入素材供给白名单（`theme.invalid` 只提供 **spec 实际引用且通过校验** 的素材：preview/主次字体/插图/浅深色聊天背景；R4 修复前可能被任意白名单文件供给） |
| manifest 声明了但 ZIP 中不存在的资源 | **结构错误**（manifest 不自洽）→ 拒绝导入 |
| `theme.json.id` 与 manifest.id 不一致 | 结构错误 → 拒绝导入 |
| JSON 重复键 / 非法 JSON / 未知顶层结构错误 | 拒绝导入（`invalid_package`） |
| 已安装主题目录在磁盘上损坏/被删，但 `orangeThemeId` 仍指向它 | 启动/切换时该主题不可用：`activeSpec=null`、`activeId=null`、`activeWarning` 提示，`RikkahubTheme` 自动回退内置默认主题；**不自动改写**用户的 `orangeThemeId`（修好目录/重新安装后可恢复；用户重新应用或删除时清理）；`apply(id)` 会**重新校验磁盘**，损坏/缺失返回 `not_found` 并刷新注册表/发出 warning（R4 修复；旧实现只信内存缓存） |
| 安装/更新过程中失败（IO、校验） | 暂存目录清理；同名旧主题保留（先改名备份，失败回滚）；设置不变；返回 `code` + 中文 `message`；更新采用"旧目录→`.backup-*`、暂存→正式目录"的尽量原子替换，进程被杀后下次启动会恢复仍是合法主题的备份或清理残留暂存（R4 新增） |
| 字体验证通过但运行时加载失败 | warning + 回退系统字体，其余主题照常生效 |

所有 warning 都会在导入结果、已安装主题详情、主题管理插件预览中展示。

---

## 6. 接入矩阵与已知限制（2.2.11）

| 区域 / token | 状态 | 位置 |
| --- | --- | --- |
| Material 配色（36 角色）+ `primary`/文字色显式覆盖 | ✅ | `ui/theme/Theme.kt` → `RikkahubTheme` |
| Material `Typography`（主/次字体 + scale，30 个样式含 Emphasized） | ✅ | `buildOrangeTypography` in `theme/orange/OrangeThemeLocals.kt`（R4 补齐 Emphasized/仅次字体/无字体 scale） |
| Material `Shapes` | ✅ | `Theme.kt`（`spec.shapes.toShapes()`） |
| 气泡：背景/文字/边框/阴影/圆角/透明度 | ✅ | `ChatMessageBubbles.kt` + `ChatMessageBubbleSurface.kt`（FLAT、GLASS、气泡背景图分支均支持主题描边/阴影；文字色经 `LocalContentColor`） |
| 思考链：背景/文字/标题/边框/圆角/透明度 | ✅ | `ChainOfThought.kt` |
| 代码块：背景/边框/头部/文字/15 语法色 | ✅ | `HighlightCodeBlock.kt` + `HighlightText(color=…)` + `OrangeThemeDefaults.syntaxPalette`（R4：普通 token 真正使用 `code.text`；显式 `chatTextColor` 优先） |
| 引用块：背景/左条/文字 | ✅ | `MarkdownNew.kt` `HtmlBlockquote` |
| 输入框：背景/边框/文字/占位符/光标 | ✅ / ⚠️ | `ChatInput.kt`：背景/文字/占位符/光标全模式生效；**边框 `inputBorder` 仅在 `GLASS`/`TRANSLUCENT` 材质模式绘制**（`useMaterialBorder`），默认 `FLAT` 模式不绘制主题边框 |
| 聊天背景图/纯色/透明度/遮罩/模糊/对齐 | ✅ | `Background.kt`（助手背景图 > 用户纯色 > 主题） |
| 特殊消息互动卡片 | ⚠️ 部分 | `RichChatCards.kt` `themedInteractionColors`（互动玻璃卡/通话汇总卡/礼物/红包等）；`InteractionGiftDesign`、`ChatMessageAudioBubbles`、`GlassCallPanel`、`VideoCallPage`、`CallHistoryPage` 中仍直接调用旧 `interactionColors()` 的专用界面未全部接槽；`special.border` 未用于硬编码白边的卡片 |
| 工具错误文字色 `toolCall.error` | ✅ | `ChatMessageTools.kt` |
| 空状态插图 `illustrations.emptyState` | ✅ | `ExtensionEmptyState`（`ExtensionContent.kt`） |
| 加载插图/GIF `illustrations.loading` | ✅ | `RabbitLoadingIndicator`（`RabbitLoading.kt`） |
| 聊天正文主字体 | ✅ | `ChatMessage.kt`（未显式选字体时） |
| 状态栏/导航栏颜色 | ⚠️ 部分 | `< Android 15` 生效；Android 15+ 系统强制 edge-to-edge，颜色 token 被系统忽略。图标明暗：v2 按对应 bar token 亮度判断（R4 修复，允许浅色主题配深色栏），非 v2 保持上游 `!darkTheme`；仅在 v2 生效时写 `window.statusBarColor/navigationBarColor`，退出 v2 时恢复透明，避免影响未启用 v2 的页面（R4） |
| `extended` 卡片/选中/阴影/次要文字 | ✅（经共享 `PackageSurfaceTokens` 的现有消费方） | `Theme.kt` |
| `extended.menuBackground` / `dialogBackground` / `divider` / `timestampText` / `textPrimary` | ◻️ 协议值已解析（预览呈现），原生组件目前用 Material 角色/原逻辑，未逐一把它们改接 | — |
| `reasoning.collapsedBackground` / `expandedBackground` | ◻️ 协议保留（原生折叠/展开共用 `background`） | — |
| `toolCall.background` / `text` / `border` / `running` / `success` | ◻️ 已解析并用于插件预览；原生工具步骤卡片继承 `reasoning` 容器，未单独接槽 | — |
| `illustrations.emptyChat` / `emptySearch` | ◻️ 协议保留（当前仓库无通用聊天/搜索空状态组件，不强行造页面）；插件预览展示 | — |
| 插件 WebView 内的 `--oc-*` CSS 变量 | ◻️ 未新增（插件仍可用宿主注入的 web theme tokens；v2 主题主要作用于原生界面） | — |
| 通知栏/系统弹窗/第三方 Compose 组件中硬编码色 | ⚠️ 不在主题覆盖范围 | — |

已知限制：

1. `appearance: light/dark` 不锁定 App 明暗模式；主题始终按 App 当前模式取 `light`/`dark` token。
2. Android 15+（targetSdk 37）系统强制 edge-to-edge，`window.statusBarColor/navigationBarColor` 被系统忽略；主题状态栏/导航栏色仅在旧系统上可见。
3. 若用户把 `materialMode` 设为 `TRANSLUCENT`/`GLASS`，气泡与思考链仍应用主题底色/描边，但材质叠加（半透明底/玻璃高光）会改变最终观感；主题不重置 `materialMode`。此外开启"实时气泡模糊"（`chatBubbleRealtimeBlur`，仅 GLASS）时，实时模糊取样片段只包含 `baseColor`/`assistant.background`，**不含主题背景图/overlay**，气泡边缘会模糊到主题底色而非插画。
4. 每助手自定义背景图/头像/头像框、抽屉背景等个性化设置始终优先/保留，主题不会覆盖它们；**有效**的助手单独背景图优先于主题背景（失效本地路径会自动跳过，R3）。
5. v2 主题不改变旧 v1 主题包/预设/自定义取色的任何行为；选择旧预设/旧主题包/插件 Web UI 主题时会自动退出 v2（清 `orangeThemeId`，R4）。旧 `themeId` 在 v2 生效期间仅保留不消费。
6. 主题素材仅经原生管理器和受信桥接 URL 提供（仅 spec 实际引用且通过校验的素材；主题 id 正则 + 预览 token 正则 + canonical 路径三重校验），不暴露真实文件路径；声明 `theme.manage` 的插件 WebView 除 `theme.invalid` 外禁止 http(s) 子资源；插件无法读取任意路径（R4 加固）。
7. 用户显式气泡颜色/思考链颜色会让该区域整体回退原样式（见 §3.3/§3.4），不是只换颜色。
8. `special` 只覆盖 `RichChatCards` 的互动卡；少数通话/礼物动效专用界面仍用旧色板（见 §3.8）。输入框 `inputBorder` 仅 GLASS/TRANSLUCENT 模式生效。
9. `globalTextColor` 只改写 Material `onSurface*`，不能覆盖 v2 气泡/引用/代码专用 token；AMOLED 纯黑只改写 scheme `background/surface`，不会覆盖主题 `chatBackground.color` 或其它扩展 token。
10. 启动首帧可能短暂显示旧主题再切到 v2（管理器异步扫描）；`registryLoaded=false` 期间不再出现假警告（R4），但闪烁未消除。`state` 首次加载与字体加载在主线程之外完成。
11. 运行时 `GIF/插图损坏但文件存在` 时可能解码为空（无默认兔子回退）；极少见。

---

## 7. 最小可用示例

`manifest.json`：

```json
{
  "format": "watermelonchat-theme",
  "schemaVersion": 2,
  "id": "com.example.minimal",
  "name": "Minimal",
  "version": "1.0.0",
  "resources": []
}
```

`theme.json`：

```json
{
  "colors": {
    "light": { "primary": "#1F8A70", "surface": "#F5FBF7" },
    "dark":  { "primary": "#7CD9BC", "surface": "#0F1512" }
  },
  "bubbles": {
    "light": {
      "user": { "background": "#1F8A70", "text": "#FFFFFF", "cornerRadiusDp": 18 },
      "assistant": { "background": "#FFFFFF", "text": "#17201C" }
    }
  },
  "chatBackground": { "light": { "color": "#EEF9F2" }, "dark": { "color": "#0F1512" } }
}
```

其余全部回退内置默认。打包为 ZIP（`manifest.json`、`theme.json` 放在根目录即可），从「设置 → 显示设置 → 主题外观 → 自定义主题管理 → WatermelonChat 主题包（新版 ZIP）→ 导入 ZIP 主题包」导入，或安装主题管理插件后在其页面导入/预览/应用。

完整字段示例见 `tools/build_demo_theme_packages.py` 的 `sunset_theme()`（全部 token 组）与 `mint_theme()`（无字体轻量版）。

---

## 8. 用自己的图片制作主题

聊天背景就是普通图片资源（`backgrounds/<name>.jpg|png|webp|gif`，≤8MB），任何你有权使用的图片都可以做成主题包：

```bash
python tools/build_theme_from_image.py --light my-light.jpg [--dark my-dark.jpg] \
  --name "我的主题" --id com.example.mytheme --author "我" --base sunset
# 输出 release/custom-themes/<slug>-<version>.zip + previews/<slug>-preview.png
```

工具会规范化用户图片（EXIF 旋转、长边 ≤1920、JPEG ≤8MB）、生成预览海报、把图片写入 `backgrounds/` 并在 `manifest.resources` 中登记 bytes/sha256；配色/气泡/思考链/代码/引用/输入框等沿用 `--base`（`sunset` 暖色或 `mint` 薄荷）预设；`--no-fonts` 不打包站酷字体。演示插图/加载 GIF 属于演示主题素材，**自定义包不会包含也不引用它们**。脚本会校验 `--name`（1..80 非空）、`--id`（末尾点段也必须是合法文件名段，且拒绝保留 id `watermelonchat.default`）、`--version`（1..40，字母数字 `._+-`）、`--scale`/`--alignment` 枚举。也可以直接把图片与风格需求发给模型，由模型生成 ZIP 并调整 `colors`/`extended`。只使用你有权使用的图片；`manifest.license` 会注明背景图由主题作者提供。
