# WorkBuddy 版：WatermelonChat 美化包制作与上架指南

> 适用：WatermelonChat 2.2.11+ 的 WatermelonChatTheme v2 主题包（`watermelonchat-theme` / `schemaVersion: 2`）
> 本文件是 WorkBuddy 技能包内的完整参考；字段速查见 `quick-reference.md`。**包内不放任何外部链接**（WorkBuddy 市场上架规范要求）。

---

## 1. 本版与通用 Agent Skill 版的区别（为什么这样打包）

本技能同时有"通用版"（含站酷字体、完整演示包、可离线带字体生成，约 9.5 MB）与"WorkBuddy 版"（本包）。WorkBuddy 开放平台技能包要求：

| 项目 | WorkBuddy 要求 | 本包做法 |
| --- | --- | --- |
| `SKILL.md` 位置 | 必须在 ZIP 根层（不能只包一层文件夹） | 根层直接有 `SKILL.md`、`scripts/`、`references/`、`assets/` |
| Frontmatter 必填 8 字段 | `name`、`display_name`、`display_name_en`、`description`、`description_zh`、`description_en`、`version`、`author` | 全部填好；`version: 1.0.0`（三段）；`examples_zh`/`examples_en` 各 3 条（单行流式列表，平台上限 3 条） |
| 展示名字数 | `display_name` ≤ 15 字符 | `西瓜瓣美化包制作`（8 字）；`display_name_en` 用 15 字符内的 `WatermelonTheme` |
| 包大小 | 技能包 ≤ **3 MB** | 本包约 0.5 MB（不含字体/demo ZIP） |
| 外链 | 包内所有文本**不得包含完整网页链接/协议头**（一票否决） | 全部文本（含脚本、参考、JSON）零外链；你给用户的成品主题 ZIP 也不要加外链 |
| 示例数量 | `examples_zh`/`examples_en` 各最多 3 条 | 各 3 条，单行 `["…", "…", "…"]` |
| 正文长度 | SKILL.md 正文需足够（平台要求 ≥200 字） | 本文与 SKILL.md 远大于此 |

**本 Skill 可以怎么用：**

1. **WorkBuddy 桌面/IDE 本地技能**：把本包解压到 `.codebuddy/skills/watermelonchat-theme-author/`（项目）或用户级技能目录，或通过 WorkBuddy 的「导入技能/上传技能」入口导入。
2. **WorkBuddy 开放平台/市场**：用本包 ZIP 上传；上传前不要改根层结构、不要额外加 README/外链文件。需要更新时改 `VERSION` 与 frontmatter `version` 后重新打包。
3. **其他 Agent Skills 前端**（Claude Code、Codex、DSH 等）：本包的 `SKILL.md` 正文同样可被识别；若你的前端需要完整离线字体/演示模板，用通用版技能包。

**限制（WorkBuddy 版）：**

- 不内置字体：图片生成默认**不打包字体**（使用 App 默认字体）；要站酷字体可自己下载并 `--fonts-dir`。
- 不内置官方演示 ZIP：内置两份**无字体模板目录**（`assets/templates/sunset-light/`、`mint-light/`），含完整 token、预览、背景、插图；`sunset-light` 为官方落日橘光的无字体模板，`mint-light` 为薄荷晨露轻量模板。模板 id 是占位 `com.watermelonchat.template.*`，**发布前必须改**。
- 不随包放 OFL 许可原文：因为 fonts 不在包内；若你自行打包字体，必须把许可原文放发布目录 `licenses/`。

---

## 2. 交付标准（硬规则）

| # | 必须满足 |
| --- | --- |
| M1 | 美化包 = 单个 ZIP；根目录直接放 `manifest.json` + `theme.json`；根目录只可再有 `preview.<png\|jpg\|jpeg\|webp\|gif>` |
| M2 | `manifest.format = "watermelonchat-theme"`；`schemaVersion = 2`（整数）；新包不能写 `orangechat-theme` |
| M3 | `id` 匹配 `^[a-z0-9][a-z0-9._-]{1,63}$`；不能是 `watermelonchat.default`；**新 id 不含 `orangechat`**；不要用 `com.watermelonchat.demo.*`；建议 `com.<命名空间>.theme.<slug>`；模板占位 id 必须替换 |
| M4 | `author` 必填，1..80 字符非空实际作者署名；不能写 OrangeChat / OrangeChat Demo 占位名 |
| M5 | `name` 1..80 非空；`version` 1..40（建议三段 semver）；`description` 必填 ≤500；`license` 必填 ≤300 |
| M6 | 必须有根目录 `preview.png`（推荐 720×960，≤8 MB）；`manifest.preview` 指向它；`manifest.resources` 中 `role` 为 `preview` |
| M7 | 每个被引用的素材必须在 `manifest.resources` 中声明 `path/type/role/bytes/sha256`（64 位小写十六进制），实际存在且 `bytes`/`sha256` 一致；不留未声明多余文件 |
| M8 | 素材白名单：`fonts/*.ttf\|otf`、`backgrounds/*`、`illustrations/*`、`assets/*`（`assets/` 允许一层子目录）内的 png/jpg/jpeg/webp/gif；根目录预览图。其余（README、许可、源码、`.DS_Store`、`__MACOSX`）不得进 ZIP |
| M9 | ZIP 路径：`/` 分隔；每段 ASCII `[A-Za-z0-9][A-Za-z0-9._-]{0,80}`；无空格/中文/反斜杠/`..`；条目名总长 ≤240；不加密、无符号链接 |
| M10 | 上限：ZIP ≤40 MB；解压总量 ≤80 MB；条目 ≤200；两 JSON 各 ≤512 KB；单字体 ≤12 MB；单图 ≤8 MB |
| M11 | `theme.json` UTF-8 无 BOM、严格 JSON（无注释/尾逗号/重复键/顶层层级错误）；`theme.json.id` 若写必须 = `manifest.id` |
| M12 | 颜色 `#RRGGBB` 或 `#AARRGGBB`（alpha 在前）；换整套配色时 `colors` 36 角色浅/深各写全（含 `surfaceTint`）；其他分组建议两套都写 |
| M13 | 素材、字体有权使用；字体许可随发布目录（ZIP 外 `licenses/`）；无隐私/可执行代码/冒充官方 |
| M14 | 必须真机（WatermelonChat 2.2.11+）导入 0 warning、预览/应用/暗色/重启等验收；无真机权限时如实标"待用户验收"，不得伪造 |

**模板说明**：`assets/templates/*` 自带 `preview.png`、背景、插图、完整 token，但 `id`/`name` 是模板占位；发布前至少改 `id`、`name`、`version`、`description`、`license`、`preview`（与背景可自行替换），并按 §5 重算/打包/自检。

---

## 3. 包结构、资源与资源声明

```
mytheme-1.0.0.zip
├── manifest.json
├── theme.json
├── preview.png
├── backgrounds/seasalt-light.jpg / seasalt-dark.jpg
├── illustrations/empty-state.png / loading.gif     # 可选
├── fonts/MyFont-Regular.ttf / MyLabel-Regular.ttf  # 可选；本技能版默认不打包
└── assets/<可选素材>/...
```

**`manifest.resources`**：`theme.json` 引用的素材即使存在于 ZIP 里，**没在 resources 声明也会被忽略并 warning**；声明了但 ZIP 中不存在 → 拒绝导入。推荐角色：

| 用途 | path 示例 | type | role |
| --- | --- | --- | --- |
| 预览 | `preview.png` | image | `preview` |
| 浅色背景 | `backgrounds/x-light.jpg` | image | `chatBackground.light` |
| 深色背景 | `backgrounds/x-dark.jpg` | image | `chatBackground.dark` |
| 空状态插图 | `illustrations/empty.png` | image | `illustration.emptyState` |
| 加载插图 | `illustrations/loading.gif` | image | `illustration.loading` |
| 主字体 | `fonts/x.ttf` | font | `font.main` |
| 次字体 | `fonts/y.ttf` | font | `font.secondary` |

- `bytes` 必须实际字节数；`sha256` 必须 64 位小写十六进制且匹配；改任何素材后跑 `rehash_resources.py`。
- 校验失败（bytes/sha 不符）→ warning + 该素材回退默认；未声明的多余文件 → warning 被忽略；声明的文件缺失 / 预览不存在 / JSON 错 / id 不一致 / format 错 → **拒绝导入**。
- 发布标准：阻断错误 = 0、warning = 0。

---

## 4. 字段手册在哪

- **`references/quick-reference.md`**：包含 `manifest` 全部字段、`theme.json` 全部 token（`colors` 36、`extended` 17、`bubbles`、`reasoning`、`code`+15 `syntax`、`quote`/`toolCall`/`special`、`chatBackground`、`typography`、`illustrations`、`shapes`）及范围/默认/现状；**改主题前先读它**。
- 关键提醒：
  - 36 个 `colors` 角色（含 `surfaceTint`）独立解析；**未写角色保留内置默认 Sakura 值，不是从 primary 推导**。官方模板（base/sunset、base/mint）只有 35 个常用角色（无 `surfaceTint`）；图片生成器会自动补 `surfaceTint = primary`。用模板手动改时，想完整控制可补 `"surfaceTint"`。
  - 配色组支持 `{light:{...}, dark:{...}}`（推荐）或平铺（浅深共用）；`bubbles` 内再分 `user`/`assistant`；`code.syntax` 嵌套；`shapes`/`typography`/`illustrations` 全局单套。
  - 缺省/非法/越界字段会 warning + 回退内置默认；不阻断导入，但发布标准要求 0 warning。
  - `appearance`（auto/light/dark）不锁定系统明暗；始终按 App 当前模式取 light/dark token。
  - 仅协议/预览保留、原生未全接：`extended.menuBackground/dialogBackground/divider/timestampText/textPrimary`、`reasoning.collapsedBackground/expandedBackground`、`toolCall` 除 `error` 外、`illustrations.emptyChat/emptySearch`；`special` 仅部分互动卡；`inputBorder` 仅 GLASS/TRANSLUCENT 模式绘制；`code` 头部语言/操作图标仍 Material 色。**不要把这些当卖点**。

---

## 5. 路线 A：有背景图，快速生成

**准备**：Python 3.9+；Pillow（`python -m pip install pillow`）；1~2 张有权使用的背景图（建议 9:16 竖图、≤8MB、jpg/png/webp/gif）。不需要联网、不需要克隆 WatermelonChat 仓库。**Windows PowerShell 不支持 `\` 续行：把命令写成一行，或把行尾 `\` 换成反引号。**

```bash
# 默认：不打包字体（App 默认字体）；预览海报会尝试用系统中文字体
python "<SKILL_DIR>/scripts/build_theme_from_image.py" \
  --light "D:/pics/day.jpg" --dark "D:/pics/night.jpg" \
  --name "海盐汽水" --id com.shenyu.theme.seasalt --author "深屿" \
  --version 1.0.0 --base mint --tagline "海盐汽水 · 清爽的夏日气泡" \
  --out "D:/out"

# 可选：要打包站酷字体（需自己准备 OFL 字体目录；含两个固定文件名）
python "<SKILL_DIR>/scripts/build_theme_from_image.py" ... \
  --fonts-dir "D:/fonts"   # 需要 ZCOOLXiaoWei-Regular.ttf + ZCOOLKuaiLe-Regular.ttf
```

- 参数：`--light`（必填）、`--dark`（不传则复用浅图 + `#33000000` 遮罩）、`--name`、`--id`、`--author`（必填，1..80 字符非空署名，禁用 OrangeChat 占位名）、`--version`、`--tagline`、`--base sunset|mint`、`--fonts-dir`、`--no-fonts`、`--preview-font`、`--scale crop|fit|fill|inside|none`、`--alignment center|top|bottom|start|end|top_start|top_end|bottom_start|bottom_end`、`--out`。
- 生成物：`<out>/<slug>-<version>.zip` + `<out>/previews/<slug>-preview.png`；主题内含 36 色（含 `surfaceTint`）、全部 token、预览、背景、可选字体；**不含演示插图/加载 GIF**（正常）。
- 预览海报若中文显示方块：用 `--preview-font "C:/Windows/Fonts/msyh.ttc"` 指定一个中文字体，或 Linux 装 Noto/文泉驿中文字体。不影响主题包本体（主题里无字体，App 用系统字体）。
- 字体许可：若 `--fonts-dir` 打包了字体，发布时把对应 OFL 原文放 ZIP 外的 `licenses/`，并在发布 README 写明。
- 生成后立刻自检：

```bash
python "<SKILL_DIR>/scripts/check_theme.py" "D:/out/seasalt-1.0.0.zip"
```

---

## 6. 路线 B：完整定制（从模板文件夹开始）

1. **复制模板**（不要直接改 `assets/templates/` 原件）：
   - 完整：复制 `<SKILL_DIR>/assets/templates/sunset-light/` 的内容到 `<workspace>/my-theme/`（让 `manifest.json` 直接在工作目录根）。
   - 轻量：`<SKILL_DIR>/assets/templates/mint-light/`。
   - 模板结构：`manifest.json` + `theme.json` + `preview.png` + `backgrounds/` + `illustrations/`，**无字体**。
2. **改身份**：`manifest.json` 的 `id`（从 `com.watermelonchat.template.sunset` 改成自己的，例如 `com.shenyu.theme.seasalt`）、`name`、`version`、`author`（深屿/馨馨）、`description`、`license`；`theme.json` 的 `id`/`name` 同步（不一致会拒绝导入）。
3. **改视觉**：按 `quick-reference.md` 改 `colors`（浅/深各写全 36 角色）、`extended`、`bubbles`、`reasoning`、`code`、`quote`、`toolCall`、`special`、`chatBackground`、`shapes` 等；`typography`/`illustrations` 按需。保持正文/背景、气泡文字/底色对比度可读；深色单独调。
4. **换素材**：
   - 替换同名文件（`backgrounds/sunset-light.jpg` 等）→ 只改图，然后重算哈希；
   - 或改路径/改名：放对目录 → 改 `theme.json` 引用 → 在 `manifest.resources` 增加/更新条目 → 删旧文件/旧条目；
   - 换 `preview.png` 用你自己的 720×960 海报或实机截图（不要冒充实际效果）；改 preview 后同样要重算哈希；
   - 加字体（可选）：把 `.ttf/.otf` 放 `fonts/`，`manifest.resources` 加 `type: font, role: font.main/font.secondary`，`theme.json.typography` 填路径；≤12MB，必须可再分发；OFL 原文放发布目录 `licenses/`。
   - 插图建议：`emptyState`（透明 PNG/WebP，如 480×300）、`loading`（GIF/WebP，如 96×96、帧数少）；≤8MB。`emptyChat`/`emptySearch` 不显示，别硬推。
5. **重算 → 打包 → 自检**：

```bash
python "<SKILL_DIR>/scripts/rehash_resources.py" "<workspace>/my-theme"
python "<SKILL_DIR>/scripts/pack_theme.py" "<workspace>/my-theme"
python "<SKILL_DIR>/scripts/check_theme.py" "<workspace>/seasalt-1.0.0.zip"
```

   - `rehash_resources.py`：只更新**已声明** resources 的 bytes/sha256；新增素材先加声明再运行。
   - `pack_theme.py`：输出到工作目录上一级 `<slug>-<version>.zip`；只收白名单内包文件，自动忽略 README、licenses、previews 等文档；白名单外但不像文档的文件会报错 → 移出工作目录。**包内不要放 README/许可**（放 ZIP 旁边）。
   - `check_theme.py`：基础结构/身份/资源/哈希/引用自检；不逐个校验颜色/数值；最终以 App 导入 warning 为准。

---

## 7. 真机验收（发布前必须完成）

环境：WatermelonChat 2.2.11+ 真机（Android）。建议装主题管理插件 1.1.0（用于导入/预览/应用/删除）。

1. 导入：设置 → 显示设置 → 主题外观 → 自定义主题管理 →「WatermelonChat 主题包（新版 ZIP）」→「导入 ZIP 主题包」，或主题管理插件 →「导入 ZIP 主题」。要求 **0 warning / 0 error**。
2. 预览浅/深：气泡、思考链、代码（关键字/字符串/注释/数字/函数）、引用、输入框、卡片、特殊消息卡、背景、字体、圆角、空状态/加载插图（若提供）。
3. 应用：当前生效显示你的 name/author/id；回聊天页检查背景、气泡、文字、输入框、思考链、代码、引用、字体；长消息/长代码滚动。
4. 明暗：切浅→深→浅，文字可读，无刺眼白/黑块。
5. 杀进程/重启：主题仍生效（首帧允许 1~2 帧旧主题）。
6. 退出/恢复/重应用：选旧预设应退出 v2；重新应用恢复并清用户显式单点覆盖；恢复默认回樱花预设、不删已装主题。
7. 数据隔离：聊天记录、模型/Provider、助手设置、其他插件/数据不变；删除只删该主题目录。
8. 字体/插图：字体在 Material 文本与聊天气泡正文生效；`emptyState`/`loading` 出现；`emptyChat`/`emptySearch` 不显示属正常。

**P0 验收清单**：自检 0 FAIL/0 WARN；真机导入 0 warning；身份正确（author 深屿/馨馨、非模板 id）；浅/深预览无回退；应用成功；明暗可读；重启持久化；退出/重应用/恢复默认可用；数据隔离；素材有权/许可齐；交付 ZIP+preview+README+SHA-256 完整。

**不能做**：只跑脚本就称"已实测"；用预览海报或 Mock 当截图；隐瞒 warning/已知限制；把 `emptyChat`/`emptySearch`、toolCall 未接项等说成已支持。

---

## 8. WorkBuddy 上架自检（若发布到 WorkBuddy 平台）

- [ ] ZIP 根层直接有 `SKILL.md`（本包即为这种结构；如需自定义，不要套一层 `watermelonchat-theme-author/`）。
- [ ] `SKILL.md` frontmatter 有 8 个必填字段：`name`、`display_name`、`display_name_en`、`description`、`description_zh`、`description_en`、`version`（三段）、`author`；`examples_zh`/`examples_en` 各 ≤3 条（单行列表）。
- [ ] `display_name` ≤15 字符；`display_name_en` 也尽量 ≤15。
- [ ] 包 ≤3 MB（本包约 0.5 MB）。
- [ ] 包内**所有文本无协议头/完整外链**（SKILL.md、参考文档、脚本、JSON、模板全部检查）；无 Token/密钥。
- [ ] 正文 ≥200 字、指令明确、引用文件路径正确（`references/...`、`scripts/...`、`assets/...`）。
- [ ] 账号下 `name` 全局唯一（若被占用，改名并同步文件名/脚本引用或换命名空间）。
- [ ] 不把用户主题包/预览/个人数据打进技能包。

本技能包生成时由打包脚本自动审计：根层 `SKILL.md`、必填字段、examples≤3、大小≤3MB、全包无外链、脚本语法/自检。上架后若平台改规则，以平台最新报错为准。

---

## 9. 常见错误速查

| 现象/提示 | 处理 |
| --- | --- |
| `format 应为 watermelonchat-theme` | 改为新 format；不要写旧 `orangechat-theme` |
| `不在白名单路径内` / `不允许的文件类型` / 套了一层文件夹 | 根层放 manifest/theme；README/许可/源文件移出 ZIP；用 `pack_theme.py` |
| `条目名含反斜杠/非法路径段/非 ASCII` | 改 ASCII 文件名；用 `pack_theme.py` |
| `manifest.json 缺少字段` / JSON 非法 / 重复键 / BOM | 对照速查表；严格 JSON、UTF-8 无 BOM |
| `resources 声明的文件不存在` / `preview 指向的文件不存在` | 同步 resources 与文件；preview 放根目录并声明 role=preview |
| `资源 X 校验失败` / 未声明素材 / 多余文件 warning | 运行 `rehash_resources.py`；引用素材补进 resources；删多余文件 |
| 暗色/背景/字体没生效或回退 | 检查 light+dark 都写、素材声明+哈希、用户显式覆盖/助手背景图、重新应用主题 |
| 中文预览显示方块 | `--preview-font` 指定中文字体文件 |
| 模板 id 没改就发布 | 模板 id 是占位 `com.watermelonchat.template.*`；必须换自己的独立命名空间 |
| 主题列表找不到新主题 | 新 id 与旧不同；刷新/看已安装列表；确认导入成功 |
| 想加字体但包太大 | 字体本就不在 WorkBuddy 版内置；用 `--fonts-dir` 单独打字体版主题（主题 ZIP 可到 40MB）；技能包本身不装字体 |

---

## 10. 交付 README 模板

```markdown
# 海盐汽水 · com.shenyu.theme.seasalt

- 作者：深屿（或 馨馨）
- 版本：1.0.0（2026-12-16）
- 适用：WatermelonChat 2.2.11+（Android）
- 主题包：`seasalt-1.0.0.zip`（N 字节；SHA-256 以实际为准）
- 预览：`seasalt-preview.png`
- 格式：WatermelonChatTheme v2（watermelonchat-theme / schemaVersion 2）

## 风格
- 主色/配色：……
- 气泡/思考链/代码/引用：……
- 背景：浅色…… 深色……
- 字体：无自定义字体 / 站酷字体……（OFL 1.1，许可见 licenses/）
- 插图：emptyState / loading……

## 素材许可
- 背景/插图：自绘或授权来源；仅使用有权素材
- 字体：……（OFL 原文见 licenses/）；无字体则本行省略
- 主题配置：MIT（与 manifest.license 一致）

## 测试记录（禁止伪造）
- 设备/系统：……；WatermelonChat 2.2.11（167）
- 导入：成功，0 warning；已用主题管理插件 1.1.0 / 原生入口
- 已测：浅/深预览、应用、聊天页、明暗切换、杀进程重启、退出 v2 与重新应用、恢复默认、数据隔离
- 截图：……
- 自检：check_theme.py 通过

## 已知限制
- 按实际写（如用了 emptyChat/emptySearch 则说明当前不显示；未在低版本 Android 测等）
```

## 11. 署名与复审

- `author` 只写 **深屿** 或 **馨馨**；新主题 id 不含 `orangechat`、不用 `com.watermelonchat.demo.*` / `com.watermelonchat.template.*`。
- 发布前把 `check_theme.py` 输出、真机截图、SHA-256、发布 README 一并留档；同 id 更新要递增版本并重走验收。
- 如你修改了本技能包，请同步更新 `SKILL.md` frontmatter 的 `version`（三段式）与包内 `VERSION`（如保留）并重新跑打包审计。
