# WatermelonChatTheme v2 快速参考（WorkBuddy 版速查表）

> WorkBuddy 版说明：为满足 3 MB 上架限制，**不内置字体与完整演示包**；模板在 `assets/templates/`（无字体），图片生成默认不打包字体，可选 `--fonts-dir`。本包已按 WorkBuddy 规范清理为无外链文本。
> 完整说明、示例与验收步骤见同目录 `workbuddy-guide.md`。本页用于快速回忆字段与规则。

## 1. 硬规则速查

- 包 = ZIP；根目录必须有 `manifest.json` + `theme.json`；根目录只可再有 `preview.<png|jpg|jpeg|webp|gif>`。
- `manifest.format = "watermelonchat-theme"`；`schemaVersion = 2`；新包禁止 `orangechat-theme`。
- `id`：`^[a-z0-9][a-z0-9._-]{1,63}$`；不能是 `watermelonchat.default`；新 id 不含 `orangechat`；不用 `com.watermelonchat.demo.*`；建议 `com.<author>.theme.<slug>`；发布后不改。
- `author`：必填，1..80 字符非空实际作者署名；禁用 `OrangeChat`、`OrangeChat Demo`。
- `name` 1..80；`version` 1..40（semver 建议）；`description` 必填 ≤500；`license` 必填 ≤300。
- 交付包必须有根目录 `preview.png`（推荐 720×960、≤8MB），`manifest.preview` 指向它，且 `manifest.resources` 里 `role: "preview"`。
- 白名单：`fonts/*.ttf|otf`、`backgrounds/*`、`illustrations/*`、`assets/*`（`assets/` 可一层子目录）内图片 png/jpg/jpeg/webp/gif；根目录预览图。其余一律不放（README/licenses/源码/`.DS_Store`/`__MACOSX` 都放 ZIP 外）。
- ZIP 路径：`/` 分隔；每段 ASCII `[A-Za-z0-9][A-Za-z0-9._-]{0,80}`；无空格/中文/反斜杠/`..`；总条目名 ≤240；不加密。
- 上限：ZIP ≤40MB；解压总量 ≤80MB；条目 ≤200；JSON 各 ≤512KB；单字体 ≤12MB；单图 ≤8MB。
- 每个被 `theme.json` 引用的素材都必须在 `manifest.resources` 声明 `path/type/role/bytes/sha256`（bytes 整数、sha 64 位小写十六进制、与实际文件一致）；未声明/缺失/哈希错 → 回退 + warning；声明的文件不存在/预览缺失/JSON 错/id 不一致 → 拒绝导入。
- 所有素材需有权使用；字体 OFL 等许可原文放 ZIP 外 `licenses/`。
- 发布门槛：`scripts/check_theme.py` 无 FAIL、无 WARN + App 导入 0 warning + 真机验收清单全过；不得伪造。
- `theme.json`：UTF-8 无 BOM；严格 JSON 无重复键；顶层对象。
- 颜色：`#RRGGBB` / `#AARRGGBB`（**alpha 在前**）；非法/越界字段 warning + 回退内置默认；不回退到你写的颜色，所以 `colors` 36 个角色要写全（含 `surfaceTint`），浅/深各一套。
- `appearance`：`auto`（默认）/`light`/`dark`；当前只声明倾向，**不锁定**系统明暗。

## 2. `manifest.json` 字段

| 字段 | 必填 | 要点 |
| --- | :---: | --- |
| `format` | ✅ | `watermelonchat-theme` |
| `schemaVersion` | ✅ | 整数 `2` |
| `id` | ✅ | 见上；与 `theme.json.id`（如写）一致 |
| `name` | ✅ | 1..80 |
| `version` | ✅ | 1..40，建议 semver |
| `author` | ✅（标准） | 1..80 字符非空署名 |
| `description` | ✅（标准） | ≤500 |
| `license` | ✅（标准） | ≤300 |
| `preview` | ✅（交付标准） | `preview.png`（根目录） |
| `compatibility` | 建议 | `minAppVersion: "2.2.0"`, `maxAppVersion: "2.99.99"` |
| `resources[]` | ✅ | `{path,type,role,bytes,sha256}`；preview 的 role=preview |

## 3. `theme.json` 字段速查

分组模式：推荐 `{ "light": {...}, "dark": {...} }`；也可平铺（浅/深共用）。`bubbles` 内再分 `user`/`assistant`；`code.syntax` 嵌套；`shapes`/`typography`/`illustrations` 全局单套。

### colors（36 个，light/dark 各写全；未写回退默认 Sakura，不会自动推导）
`primary onPrimary primaryContainer onPrimaryContainer secondary onSecondary secondaryContainer onSecondaryContainer tertiary onTertiary tertiaryContainer onTertiaryContainer error onError errorContainer onErrorContainer background onBackground surface onSurface surfaceVariant onSurfaceVariant outline outlineVariant scrim inverseSurface inverseOnSurface inversePrimary surfaceDim surfaceBright surfaceContainerLowest surfaceContainerLow surfaceContainer surfaceContainerHigh surfaceContainerHighest surfaceTint`

### extended（17）
`cardBackground cardBorder menuBackground dialogBackground inputBackground inputBorder divider shadow selected statusBar navigationBar textPrimary textSecondary textPlaceholder inputText timestampText specialText`
- 已接原生：cardBackground/cardBorder/shadow/selected/textSecondary、inputBackground/inputBorder(GLASS/TRANSLUCENT)/inputText/textPlaceholder、statusBar/navigationBar(Android<15)。
- menuBackground/dialogBackground/divider/timestampText/textPrimary：协议/预览保留。

### bubbles（每模式 user / assistant）
`background`(色) `text`(色) `border`(色) `borderWidthDp`(0..12) `shadow{color,elevationDp(0..24)}` `cornerRadiusDp`(0..48) `opacity`(0..1)
- 用户显式气泡颜色会让该侧整体回退原样式；重新应用主题可清理。

### reasoning
`background text title collapsedBackground expandedBackground border cornerRadiusDp(0..48) opacity(0..1)`
- collapsed/expanded 目前共用 background。

### code
`background text border headerBackground syntax{ keyword string number comment function operator punctuation className property boolean variable tag attrName attrValue fallback }`（15 个 syntax）

### quote / toolCall / special
- quote：`background border text`
- toolCall：`background text border running success error`（原生只接了 error；其余预览/保留）
- special：`text background border`（原生只接 RichChatCards 部分互动卡）

### chatBackground
`color`(可 null) `image`(路径/可 null) `scale`(crop|fit|fill|inside|none) `alignment`(center|top|bottom|start|end|top_start|top_end|bottom_start|bottom_end) `opacity`(0..1) `overlayColor`(可 null) `blurRadiusDp`(0..40)
- `color: null` → `colors.background`；背景图必须在 resources 声明；助手独立背景图 / 用户 `chatBackgroundColor` 优先于主题背景。

### typography（全局）
`mainFont`（fonts/ 下 ttf/otf 路径）`secondaryFont` `scale`(0.5..2.0，默认 1.0)

### illustrations（全局）
`emptyState`（已接原生）、`loading`（已接原生）、`emptyChat`/`emptySearch`（协议保留，真机不显示）

### shapes（全局）
`cornerSmallDp` `cornerMediumDp` `cornerLargeDp`（0..48）

### 可选顶层
`id`（若写必须 = manifest.id）、`name`（≤80）、`appearance`（auto|light|dark）

## 4. 标准命令（路径相对技能目录 `<SKILL_DIR>`）

```bash
# 图片 → 主题（需 Pillow）
python "<SKILL_DIR>/scripts/build_theme_from_image.py" \
  --light "day.jpg" --dark "night.jpg" \
  --name "海盐汽水" --id com.shenyu.theme.seasalt --author "深屿" --base mint \
  --out "/path/to/output"

# 改过/新增素材后（工作目录内运行或传目录）
python "<SKILL_DIR>/scripts/rehash_resources.py" my-theme
# 确定性打包 → 输出到 my-theme 上一级的 <slug>-<version>.zip
python "<SKILL_DIR>/scripts/pack_theme.py" my-theme
# 交付前自检（必须无 FAIL、无 WARN）
python "<SKILL_DIR>/scripts/check_theme.py" "/path/to/seasalt-1.0.0.zip"
```

> WorkBuddy 版图片生成默认不打包字体；如需字体加 `--fonts-dir <含两套站酷 ttf 的目录>`，模板在 `assets/templates/{sunset-light,mint-light}/`（直接复制目录到工作区再改）。

## 5. 发布门槛（P0）速查

- `check_theme.py` 通过（0 FAIL、0 WARN）。
- 真机（WatermelonChat 2.2.11+）导入成功、**0 warning / 0 error**。
- name / author（明确署名、非空且非 OrangeChat 占位名）/ version / id 正确；id 独立命名空间、无 orangechat、非保留名。
- 浅/深预览正常、应用成功；聊天页背景/气泡/文字/输入框/思考链/代码/引用/字体生效。
- 切换浅→深→浅正常可读；杀进程重启仍生效；旧预设能退出 v2、重新应用可恢复并清单点覆盖；恢复默认可用。
- 聊天/模型配置/其他插件不受影响；素材有权使用、许可随附。
- 交付：ZIP + preview + README（含 SHA-256）+ licenses + 测试记录。

## 6. 常见错误速查

| 现象/提示 | 处理 |
| --- | --- |
| `format 应为 watermelonchat-theme` | 改 format；不要写 `orangechat-theme` |
| `不在白名单路径内` / `不允许的文件类型` / 套了一层文件夹 | 根放 manifest/theme；README/licenses/源文件移出 ZIP；用 `pack_theme.py` |
| `条目名含反斜杠/含非法路径段/非 ASCII` | 用 ASCII 文件名；`pack_theme.py` 打包 |
| `manifest.json 缺少字段` / 非法 JSON / 重复键 / BOM | 对照 §2；严格 JSON、UTF-8 无 BOM |
| `resources 声明的文件不存在` / `preview 指向的文件不存在` | 同步 resources 与文件；preview 放根目录 |
| `资源 X 校验失败` / 未声明素材 warning | 运行 `rehash_resources.py`；把引用素材加进 resources |
| 暗色/背景/字体没生效/回退 | 检查 light+dark 是否都写、素材是否声明+哈希、用户显式覆盖/助手背景、重新应用主题 |
| `打开主题管理` 提示插件不存在 | 安装主题管理插件 1.1.0（`com.watermelonchat.theme.manager`）并启用 |
| 新主题列表找不到 | 新 id 与旧不同；看已安装列表/刷新；确认导入成功 |

## 7. 已知边界（摘要）

- `appearance` 不锁定明暗；Android 15+ 状态栏/导航栏 token 被系统忽略。
- 助手有效独立背景图、用户显式 `chatBackgroundColor` 优先于主题背景；用户显式气泡/思考链颜色使该区域整体回退原样式。
- 仅预览/协议保留：`extended.menuBackground/dialogBackground/divider/timestampText/textPrimary`、`reasoning.collapsedBackground/expandedBackground`、`toolCall` 除 error 外、`illustrations.emptyChat/emptySearch`；`code` 头部标签/操作图标仍 Material onSurfaceVariant；`special` 仅部分互动卡。
- `inputBorder` 仅 GLASS/TRANSLUCENT 绘制；GLASS 实时模糊取样不含主题背景图/overlay；滚动长图不绘制背景图；启动可能闪 1~2 帧旧主题。
- 只作用于原生 Compose 界面；通知栏/系统弹窗/插件 WebView 页面等不在范围。
