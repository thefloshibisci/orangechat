---
name: watermelonchat-theme-author
description: 制作、修改、校验和打包 WatermelonChat 美化包（WatermelonChatTheme v2 主题包，WatermelonChat 2.2.11+）。当用户想做一个 WatermelonChat/西瓜瓣主题或美化包（换聊天背景、配色、气泡、字体、插图、圆角，或检查/修复/重新打包主题 ZIP）时使用。Use when asked to author, customize, validate, or package a WatermelonChat beautification/theme pack; works standalone with bundled templates, fonts, demo packs, and Python scripts.
---

# WatermelonChat 美化包制作（WatermelonChatTheme v2）

你要把用户的审美需求落成一个**可导入、可预览、可应用、可交付**的 WatermelonChatTheme v2 主题包 ZIP。本技能自带模板、字体、演示包与校验/打包脚本，**不依赖 WatermelonChat 仓库**（无网络也能做）。

## 产出定义

"美化包 / 主题包" = WatermelonChatTheme v2 ZIP（`format: watermelonchat-theme`, `schemaVersion: 2`），**不是**旧版 v1 JSON 主题包、不是插件、不是 APK。

交付至少包含：

1. `<slug>-<version>.zip`（最终主题包）
2. `previews/<slug>-preview.png`（ZIP 内同一张 `preview.png` 的外部副本）
3. 简短交付说明：主题 id / 名称 / 作者 / 版本 / 大小 / **实际计算**的 SHA-256、已运行哪些校验、哪些需要用户真机确认。

## 路径约定

- `<SKILL_DIR>` = **本 `SKILL.md` 所在目录**。调用任何脚本/读参考时用 `<SKILL_DIR>` 的绝对路径；不同前端的工作目录不同，不要假设 cwd 在技能目录内。
- 工作时把产物写到用户可访问的目录（默认写到当前工作目录下的 `watermelonchat-theme-output/`，或 `--out` 指定目录；修改现有包时解压到 `<workspace>/<slug>-work/`）。
- 脚本需求：`check_theme.py` / `rehash_resources.py` / `pack_theme.py` 只用 Python 3.9+ 标准库；`build_theme_from_image.py` 还需要 Pillow（`python -m pip install pillow`）。
- 内置资源：
  - `assets/demo/sunset-citrus-1.0.0.zip`（完整模板：背景/字体/插图 + 全 token，作者深屿，官方示例）
  - `assets/demo/mint-morning-1.0.0.zip`（无字体轻量模板，作者馨馨）
  - `assets/base/{sunset,mint}.json`（官方演示 theme token，图片生成器使用）
  - `assets/fonts/`：站酷小薇 + 站酷快乐体（SIL OFL 1.1，许可见 `assets/licenses/`）
  - `assets/templates/minimal-*.json`（最小起点，不是合格交付包）
- 参考文档：
  - `references/quick-reference.md`：**优先读这个**（硬规则、字段速查、验收门槛、常见错误）
  - `references/authoring-guide.md`：完整标准与教程（需要细节/示例/限制/README 模板/AI 提示词时读）

## 不可违反的硬规则（违反即返工）

1. **身份**：`manifest.id` 匹配 `^[a-z0-9][a-z0-9._-]{1,63}$`；不得是 `watermelonchat.default`；**新 id 不得包含 `orangechat`**；不要用 `com.watermelonchat.demo.*`（官方演示专属）。建议 `com.<author>.theme.<slug>`，发布后不改。
2. **作者**：`manifest.author` 必填且需为 1..80 字符的实际作者署名（如官方演示使用 **深屿** / **馨馨**，社区作者填写自己的署名）；不要留空，不要写 `OrangeChat` / `OrangeChat Demo` 占位名。用户未指定时先确认署名。
3. **格式**：`format = "watermelonchat-theme"`，`schemaVersion = 2`（整数）；新包绝不能写 `orangechat-theme`（只用于兼容旧包）。
4. **结构与白名单**：ZIP 根目录直接放 `manifest.json`、`theme.json`；根目录可再有 `preview.(png|jpg|jpeg|webp|gif)`；素材仅可放 `fonts/*.ttf|otf`、`backgrounds/*`、`illustrations/*`、`assets/*`（`assets/` 可一层子目录）内的 png/jpg/jpeg/webp/gif。**不得把 README、LICENSE/OFL 文本、源代码、`.DS_Store`、`__MACOSX` 等放进 ZIP**；纯声明式，无代码、无加密、无符号链接、无路径穿越。
5. **路径**：ZIP 内用 `/`，每段只能 ASCII `[A-Za-z0-9][A-Za-z0-9._-]{0,80}`（无空格/中文/反斜杠/括号）；条目名总长 ≤240。
6. **大小**：ZIP ≤40 MB；解压总量 ≤80 MB；条目 ≤200；两个 JSON 各 ≤512 KB；单字体 ≤12 MB；单图 ≤8 MB。
7. **预览**：交付包必须有根目录 `preview.png`（推荐 720×960、≤8 MB）；`manifest.preview` 指向它，`manifest.resources` 声明 `role: "preview"`。
8. **资源声明与哈希**：`theme.json` 引用的每个素材必须真实存在、在白名单内、在 `manifest.resources` 有 `path/type/role/bytes/sha256`，且 `bytes`/`sha256` 与实际文件**完全一致**；不引用未声明素材；不留未声明的多余文件（会 warning）。引用路径必须以 `theme.json` 里的相对路径为准。
9. **元数据**：`name` 1..80 非空；`version` 1..40（建议 semver）；`description` 必填 ≤500；`license` 必填 ≤300（写明配置/背景/字体许可）；`theme.json.id` 若写必须 = `manifest.id`；`theme.json` 与 `manifest.json` 都必须 UTF-8 无 BOM、严格 JSON（无注释、无尾逗号、无重复键）。
10. **颜色**：`#RRGGBB` 或 `#AARRGGBB`（**alpha 在前**，如 `#33000000`）。缺省/非法字段回退内置默认（不是从你写的 primary 推导）；**换整套配色时 `colors` 的 36 个角色要浅/深各写全（含 `surfaceTint`）**；其他分组也建议浅/深都写。
11. **版权**：只用用户提供/有权使用的图片、字体、插图；字体必须可再分发（OFL 等），许可原文随发布目录 `licenses/`（不放进 ZIP）；不得含隐私或冒充官方内容。
12. **如实报告**：不得编造哈希、大小、运行结果或真机测试。你能运行脚本就报告实际输出；没有真机/设备就不能声称"真机已通过"，要明确写"脚本自检通过，真机待验收"并给出验收步骤。不要用 Mock/海报冒充效果实测。

## 开始前：收集需求（能一次问清就别反复）

已知足够信息就直接做，并把假设说清楚。需要确认的变量：

| 变量 | 默认/建议 |
| --- | --- |
| 主题名 `name` | 用户给；可中文；1..80 |
| id | 用户给则校验；否则建议 `com.<深屿对应 shenyu / 馨馨对应 xinxin>.theme.<slug>`，或让用户定 |
| 作者 | 实际作者署名（1..80 字符，必须由用户明确指定，禁用 OrangeChat 占位名） |
| 版本 | `1.0.0`；更新同 id 递增 |
| 路线 | 有 1~2 张背景图且只要换背景/轻改 → 路线 A；要全套配色/气泡/字体/插图 → 路线 B |
| 图片 | 浅色 + 可选深色背景；只用用户提供的图；建议竖图 9:16（如 1080×1920）、≤8MB、jpg/png/webp/gif |
| 基底 | `sunset`（暖橘）或 `mint`（薄荷）；用户没偏好时按图片气质选并说明 |
| 字体 | 默认打包站酷小薇 + 站酷快乐体（OFL）；不需要就 `--no-fonts` |
| 输出目录 | 用户指定或当前目录 `watermelonchat-theme-output/` |

若用户只发来图片但没给文件路径，先请其把图片放到当前工作区/提供路径；不要假装读到了图片。

## 路线 A：有背景图，快速生成（首选，几步完成）

适合：换聊天背景为主、接受 `sunset`/`mint` 两套内置配色之一。

1. 确认 Python & Pillow 可用（缺 Pillow 才安装：`python -m pip install pillow`）。
2. 运行（多行命令在 PowerShell 里写成一行或改用反引号续行）：

```bash
python "<SKILL_DIR>/scripts/build_theme_from_image.py" \
  --light "D:/path/day.jpg" --dark "D:/path/night.jpg" \
  --name "海盐汽水" --id com.shenyu.theme.seasalt --author "深屿" \
  --version 1.0.0 --base mint --tagline "海盐汽水 · 清爽的夏日气泡" \
  --scale crop --alignment bottom --out "D:/path/out"
```

   选项：`--light`（必填）、`--dark`（不传则深浅复用浅图 + `#33000000` 遮罩）、`--name`、`--id`、`--author`（必填，1..80 字符非空署名，禁用 OrangeChat 占位名）、`--version`、`--tagline`、`--base sunset|mint`、`--no-fonts`、`--scale crop|fit|fill|inside|none`、`--alignment center|top|bottom|start|end|top_start|top_end|bottom_start|bottom_end`、`--out`。
2. 脚本会：把图片规范化为 JPEG（EXIF 旋转、长边 ≤1920、≤8MB）、生成 720×960 `preview.png`、拷贝字体（除非 `--no-fonts`）、写完整 36 色与全 token 的 `theme.json` 和 `manifest.json`、输出 `<out>/<slug>-<version>.zip` 与 `previews/<slug>-preview.png`。
3. 立即自检：

```bash
python "<SKILL_DIR>/scripts/check_theme.py" "<out>/<slug>-<version>.zip"
```

   必须 `基础自检通过` 且无 WARN。若失败，按提示修（多半是参数/id/环境）。
4. 有看图能力就看 `previews/<slug>-preview.png` 是否符合气质（不是必须）。
5. 给用户交付说明（见下方"交付话术"）。脚本生成的自定义包**不含演示插图/加载 GIF**（正常）；不要承诺它们存在。

> 想改生成后的配色/字体等：解压 ZIP 到工作目录 → 按路线 B 改 `theme.json` → `rehash_resources.py` → `pack_theme.py` → `check_theme.py`。

## 路线 B：完整定制 / 改现有包（全部 token 与素材可控）

适合：整套配色、气泡、思考链、代码高亮、字体、插图、圆角都要自己定；或修改已有主题。

1. **取模板**（无需网络）：
   - 完整：解压 `<SKILL_DIR>/assets/demo/sunset-citrus-1.0.0.zip` 到 `<workspace>/<slug>-work/`（直接解压到根，不要套目录）。
   - 轻量无字体：`mint-morning-1.0.0.zip`。
   - 或从 `assets/templates/minimal-*.json` 开始（记得补 preview 与完整 token）。
2. **先读** `references/quick-reference.md` 的字段速查；需要具体说明/示例/限制时读 `references/authoring-guide.md` 的对应章节（§4 token 手册、§6 逐步定制、§8 验收、§9 排错、§10 边界）。**不要猜字段名**。
3. 修改 `manifest.json`：`id`、`name`、`version`、`author`（实际作者署名）、`description`、`license`；`theme.json` 的 `id`/`name` 同步。改颜色/气泡/背景等见速查表；`colors` 浅/深各写全 36 角色（含 `surfaceTint`）。风格建议：正文/背景、气泡文字/底色保持足够对比度；深色单独设计，不要只靠默认回退。
4. 替换/新增素材：
   - 替换同名文件（最省事）：覆盖 `backgrounds/…`、`illustrations/…`、`fonts/…`、`preview.png` → 之后**必须重算哈希**。
   - 改路径/新增：放白名单目录 → 改 `theme.json` 引用 → 在 `manifest.resources` 加/改条目 → 删掉旧文件/旧条目。
   - 素材要求与推荐：背景 9:16、≤8MB；preview 720×960、≤8MB；字体 ttf/otf ≤12MB 且可再分发；插图 `emptyState`、`loading` 已接原生；`emptyChat`/`emptySearch` 仅预览/协议保留，**不要作为真机卖点**。
   - 只用用户提供/有权使用的素材；引用新素材却没有对应 resource → App warning + 回退，属不合格。
5. **重算 → 打包 → 自检**：

```bash
python "<SKILL_DIR>/scripts/rehash_resources.py" "<workspace>/<slug>-work"
python "<SKILL_DIR>/scripts/pack_theme.py" "<workspace>/<slug>-work"
python "<SKILL_DIR>/scripts/check_theme.py" "<workspace>/<slug>-<version>.zip"
```

   - `rehash_resources.py` 只更新**已声明** resources 的 `bytes`/`sha256`；新增素材要先在 `manifest.resources` 加条目（`path/type/role`）。
   - `pack_theme.py` 输出到工作目录上一级的 `<slug>-<version>.zip`，只收录白名单包内文件，自动忽略 README/licenses 等文档（这些应放 ZIP 外）；若发现白名单外但不像文档的文件会报错，移走它。
   - `check_theme.py` 是基础结构/资源/身份自检，不逐个校验颜色/数值 token；**不要只凭它通过就宣称完成**——还要看 `references/authoring-guide.md` §8（真机导入 0 warning、预览、应用、明暗、重启等）。你若无真机权限，明确列出待用户验收项。

## 改现有主题 / 检查别人给的包

- **检查 ZIP**：解压到临时目录（或直接对 ZIP 运行 `check_theme.py`；后者不开刀）。报告：FAIL / WARN / 通过项，给出最小修复建议；**未经用户同意不要覆盖原 ZIP**。需要修时复制一份到工作目录再改。
- **更新已发布主题**：保持**同一 id**，递增 `version`；重新 `rehash → pack → check → 真机验收`；同版本号不要悄悄换内容。改 id = 新主题，需告知用户重新导入。
- **收到别人做的 ZIP 要"美化/改名"**：先检查作者/许可/是否允许改；新主题用新 id，不要复用 `com.watermelonchat.demo.*`；保留原许可/素材来源说明。

## 质量门与交付话术

**结束前必须做到：**

- [ ] `check_theme.py` 退出码 0，无 FAIL、无 WARN（官方演示命名空间提示除外，但你的新主题不要用该命名空间）。
- [ ] 报告 ZIP 的**真实**路径、字节数、SHA-256（来自脚本/实际文件，不能编）。
- [ ] 报告主题 id/名称/作者/版本、基底、是否含字体/插图。
- [ ] 明确区分：**已执行**（脚本自检、是否看过预览图）vs **未执行/需用户完成**（真机导入 0 warning、预览/应用/明暗/重启验收）。
- [ ] 提醒用户：导入路径（设置 → 显示设置 → 主题外观 → 自定义主题管理 →「WatermelonChat 主题包（新版 ZIP）」→ 导入 ZIP 主题包；或主题管理插件 1.1.0 → 导入 ZIP 主题）；导入后先看是否有 warning，再预览/应用。

**交付话术模板（按实际填写）：**

> 已生成你的 WatermelonChat 美化包：
> - 主题：`海盐汽水` · `com.shenyu.theme.seasalt` · 作者 深屿 · v1.0.0（mint 基底）
> - 文件：`<绝对路径>/seasalt-1.0.0.zip`（N 字节；SHA-256 `…`）；预览 `<绝对路径>/previews/seasalt-preview.png`
> - 已执行：`check_theme.py` 通过（0 FAIL / 0 WARN）；生成预览已查看/未查看（如实写）
> - 未执行：真机验收（请按指南 §8：导入 0 warning → 浅/深预览 → 应用 → 切暗色 → 重启 → 重新应用/恢复默认）。若导入有 warning，把原文发我，我按 §9 修。
> - 不含演示插图/加载 GIF；如需加字体/插图或换整套配色，可继续改 `theme.json`/素材。

## 已知边界（不要答应用户做不到的事）

- 这是**主题包**，不能改布局、新增页面/功能、改 App 逻辑；也不要假装做成插件。
- `appearance` 不锁定系统明暗；Android 15+ 状态栏/导航栏颜色被系统忽略。
- 有效的助手独立背景图 / 用户显式背景色、显式气泡或思考链颜色、用户自定义字体等优先于主题；应用主题会重置 16 项外观覆盖，但助手背景图/头像/抽屉等保留。
- 仅协议/预览保留、原生未全接：`extended.menuBackground/dialogBackground/divider/timestampText/textPrimary`、`reasoning.collapsedBackground/expandedBackground`、`toolCall` 除 `error` 外、`illustrations.emptyChat/emptySearch`；`special` 只覆盖部分互动卡；`inputBorder` 仅 GLASS/TRANSLUCENT 生效；`code` 头部语言/操作图标仍 Material 色。
- 滚动长图不绘制背景图；GLASS 实时模糊取样不含主题背景图/overlay；启动可能 1~2 帧旧主题；GIF 极少数解码为空；通知栏/系统弹窗/插件 WebView 页面不在覆盖范围。
- 你不确定的事（原生是否已接某 token、某前端能否运行 Python、用户设备实际效果）——如实说，并指向 `references/authoring-guide.md` 的验证步骤，别编造。

## 没有代码执行/文件工具的前端（降级模式）

如果当前前端无法运行 Python/I/O：

1. 仍按本技能产出**完整可粘贴的** `manifest.json`、`theme.json`（可基于 `assets/base` 或用户已有文件），但**不要编造** `bytes`/`sha256`/ZIP 大小/测试结果。
2. 明确告诉用户：把文件按 `references/authoring-guide.md` §2 的结构保存，并在本机运行：
   `python rehash_resources.py <主题目录>` → `python pack_theme.py <主题目录>` → `python check_theme.py <zip>`，再真机验收。
3. 若用户无法本地运行任何脚本：说明"只能在能执行 Python 的前端/电脑上完成哈希与打包"，并提供逐步命令；或建议在本技能的代码环境中完成（如支持上传 ZIP 的代码解释器）。
4. 没有图片文件访问权限时，不要假装处理了图片：请用户提供图片路径/上传，或先只产出配色/模板 JSON 草稿。
