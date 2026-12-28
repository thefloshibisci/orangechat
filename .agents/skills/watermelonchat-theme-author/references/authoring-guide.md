# WatermelonChat 美化包制作标准

> **WatermelonChatTheme v2 主题包 · 独立作者指南**
>
> | 项目 | 内容 |
> | --- | --- |
> | 文档版本 | **v1.0**（2026-12-16） |
> | 适用应用 | **WatermelonChat 2.2.11+（Android）** |
> | 包格式 | `watermelonchat-theme` / `schemaVersion: 2`（WatermelonChatTheme v2） |
> | 目标读者 | 想独立制作、送审、发布美化包的美化作者（不需要会 Kotlin，也不需要改 App 源码） |
> | 配套文档 | [主题包规范（完整字段/回退规则）](https://github.com/yuny6617/orangechat/blob/feat/native-theme-system/docs/ORANGE_THEME_SPEC.md) · [原生主题接口与插件桥接](https://github.com/yuny6617/orangechat/blob/feat/native-theme-system/docs/ORANGE_THEME_NATIVE_API.md) · [交付说明](https://github.com/yuny6617/orangechat/blob/feat/native-theme-system/release/README.md) |
> | 配套技能 | [Agent Skill 包](https://github.com/yuny6617/orangechat/raw/feat/native-theme-system/release/watermelonchat-theme-author-skill-1.0.0.zip)（把本指南 + 自包含脚本/模板/字体做成 `watermelonchat-theme-author` 技能，可安装到其他 AI 前端） |


> **技能包内副本说明**：本文件是完整的 WatermelonChat 美化包作者指南，随 `watermelonchat-theme-author` 技能一起分发。
> - 文中的官方演示包已随技能放在 `../assets/demo/`，字体在 `../assets/fonts/`，许可在 `../assets/licenses/`；仓库的相对链接已改为 GitHub 地址。
> - 路线 A 在技能内请直接运行自包含版 `../scripts/build_theme_from_image.py`（参数与 §5 基本一致；区别：`--out` 默认当前目录 `watermelonchat-theme-output/`、无需克隆仓库）。
> - `check_theme.py` / `rehash_resources.py` / `pack_theme.py` 位于 `../scripts/`。
> - 需要精简字段速查看同目录 `quick-reference.md`；AI 操作入口是技能根目录 `SKILL.md`。

**一句话标准**：美化包就是一个 **ZIP**，根目录只有 `manifest.json`、`theme.json` 和白名单内的图片/字体；**纯声明式、不含任何代码、不改 App**。它必须能在 WatermelonChat 2.2.11+ 中导入且无 warning，完成浅/深色预览并应用，真机验收通过。

> **想在其他 AI 前端里让模型自动按这套标准制作？** 用配套的 Agent Skill 包：[release/watermelonchat-theme-author-skill-1.0.0.zip](https://github.com/yuny6617/orangechat/raw/feat/native-theme-system/release/watermelonchat-theme-author-skill-1.0.0.zip)。解压得到 `watermelonchat-theme-author/`（`SKILL.md` + 速查/完整指南 + 自包含图片生成器 + 自检/重算/打包脚本 + 官方演示模板 + OFL 字体 + 许可），可放进 Claude Code / Codex / DSH 等支持 `SKILL.md` 的前端，或按技能内 README 的"通用方式"用于仅支持系统提示 + 代码工具的前端。安装/使用/测试记录见技能内 `README.md`。

> 本指南中的"美化包 / 主题包"都指 **WatermelonChatTheme v2 主题包**（下称 v2 主题包或 ZIP），不是旧版 v1 JSON 主题包、不是插件、也不是安装包。
>
> 按本指南制作，交付物应包含：`<名称>-<版本>.zip`、预览图、README、许可文件与 SHA-256。**最后一步必须真机导入验收，禁止只凭脚本/预览图判断"已测试"。**

---

## 0. 五分钟看懂

```
你的图片 / 配色 / 字体 / 插图
        │
        ├── 路线 A（新手 / 换背景为主）：tools/build_theme_from_image.py 自动生成 ZIP
        │
        └── 路线 B（完整定制）：解压官方演示包 → 改 manifest.json / theme.json / 素材
                                     → rehash_resources.py → pack_theme.py → check_theme.py
        │
        ▼
  Xxx-1.0.0.zip ──► WatermelonChat 2.2.11+ 真机导入 ──► 浅/深预览 ──► 应用
        │
        ▼
  按「发布前验收清单」逐项通过 ──► 交付 ZIP + 预览图 + README + 许可 + SHA-256
```

| 路线 | 适合谁 | 能控制什么 | 看哪节 |
| --- | --- | --- | --- |
| **A. 图片快速版** | 第一次做、主要想换聊天背景 | 背景图（浅/深）、主题名/id/作者、`sunset`/`mint` 两套配色之一、是否打包字体、背景缩放/对齐 | [§5](#5-路线-a用图片快速生成推荐新手) |
| **B. 完整定制版** | 想控制整套配色、气泡、思考链、代码高亮、字体、插图、圆角 | 全部 token（`theme.json` 全字段）+ 全部素材 | [§6](#6-路线-b完整定制从演示包或最小模板开始) |
| **AI 辅助** | 有想法，让模型帮你改配色/文案/配色校验 | 同上；AI 只负责改文件，**真机验收仍由作者完成** | [§12](#12-交给-ai-辅助制作时的提示词模板) |

**最短路径（路线 A）**

```bash
# 1) 取得仓库（含工具、字体、官方模板）
git clone -b feat/native-theme-system https://github.com/yuny6617/orangechat.git watermelonchat-themes
cd watermelonchat-themes
python -m pip install pillow

# 2) 准备 1~2 张你有权使用的背景图（建议竖图 9:16；≤8 MB）
# 3) 生成（作者按团队约定写「深屿」或「馨馨」）
python tools/build_theme_from_image.py --light "D:/Pictures/day.jpg" --dark "D:/Pictures/night.jpg" \
  --name "海盐汽水" --id com.shenyu.theme.seasalt --author "深屿" --base mint
# 4) 产物：release/custom-themes/seasalt-1.0.0.zip + previews/seasalt-preview.png
```

> 上面命令用 `\` 续行（bash / macOS / Linux）。**Windows PowerShell 不支持 `\` 续行**：请把整条命令写在一行，或把行尾 `\` 改成反引号 `` ` ``；Windows 下路径建议加引号并用 `/` 或 `\\`。下文所有多行命令同理。

然后在 WatermelonChat 真机：**设置 → 显示设置 → 主题外观 → 自定义主题管理 →「WatermelonChat 主题包（新版 ZIP）」→「导入 ZIP 主题包」** → 选择 ZIP → 预览 → 应用。或安装主题管理插件 `theme-manager-1.1.0.zip` 后在「主题管理」里导入/预览/应用。

> 说明：不同版本设置页标题可能有细微差别；截至 2.2.11 的入口为「设置 → 显示设置 → 主题外观 → 自定义主题管理」。脚本成功时也会打印同一入口。

---

## 1. 交付标准（MUST / SHOULD）

### 1.1 硬性标准（MUST — 任一条不满足即不合格）

| # | 类别 | 必须满足 |
| --- | --- | --- |
| M1 | 包形态 | 单个 `.zip`；**`manifest.json` 与 `theme.json` 直接位于 ZIP 根目录**（不能套一层 `my-theme/` 文件夹）；根目录只允许这两个文件 + 可选 `preview.(png\|jpg\|jpeg\|webp\|gif)` |
| M2 | 格式标识 | `manifest.format = "watermelonchat-theme"`；**新包不得写旧格式 `orangechat-theme`**（旧格式只用于兼容读取历史包） |
| M3 | schema | `manifest.schemaVersion = 2`（整数） |
| M4 | 主题 id | 匹配 `^[a-z0-9][a-z0-9._-]{1,63}$`；**不能是保留名 `watermelonchat.default`**；**新 id 不得包含 `orangechat`**；不要冒用官方演示命名空间 `com.watermelonchat.demo.*` |
| M5 | 作者 | `manifest.author` 必填，1..80 字符非空实际作者署名（官方演示包为「深屿」/「馨馨」）；不要写 `OrangeChat`、`OrangeChat Demo` 占位名 |
| M6 | 名称/版本 | `name` 1..80 字符且非空；`version` 1..40 字符（建议 semver，如 `1.0.0`） |
| M7 | 说明/许可 | `description` 必填、≤500 字符；`license` 必填、≤300 字符，须写明配置/素材/字体许可 |
| M8 | 预览 | 交付包**必须**有根目录 `preview.png`（推荐 720×960；png/jpg/jpeg/webp/gif，≤8 MB）；`manifest.preview` 指向它，且在 `manifest.resources` 中声明为 `role: "preview"` |
| M9 | 兼容范围 | `compatibility.minAppVersion` / `maxAppVersion` 如填写必须是合法 semver，并包含当前 2.2.11；官方演示包范围为 `min 2.2.0` / `max 2.99.99`，可直接沿用 |
| M10 | 资源声明 | `theme.json` 里**每一个被引用的素材**都必须在 `manifest.resources` 中有条目（`path/type/role/bytes/sha256`），文件真实存在于 ZIP 中，且 `bytes`、`sha256` 与实际文件**完全一致**；发布标准要求两个校验字段都写 |
| M11 | 资源引用 | 被引用的素材必须是白名单路径与类型；`preview` 必须在 ZIP 中存在；`theme.json.id` 如填写必须等于 `manifest.id`；不得引用未声明的文件 |
| M12 | 白名单内容 | 仅允许：`manifest.json`、`theme.json`、根目录 `preview.<图片>`、`fonts/*.ttf\|otf`、`backgrounds/*`、`illustrations/*`、`assets/*`（`assets/` 允许且仅允许一层子目录）内的 png/jpg/jpeg/webp/gif。**禁止** `.js/.html/.css/.svg/.txt/.md/.sh/.py/.dex` 等任何其它类型；**不得把 README、许可证原文、源码、`.DS_Store`、`__MACOSX` 打进 ZIP** |
| M13 | 路径安全 | ZIP 内路径用 `/`；**每一段只能 ASCII `[A-Za-z0-9._-]` 且以字母/数字开头、≤81 字符**（不支持空格、中文文件名、反斜杠）；不得有绝对路径、盘符、`..`/`.`/空段；条目标题总长 ≤240；**不得加密、不得含符号链接** |
| M14 | 大小限制 | 整个 ZIP ≤ **40 MB**；解压总量 ≤ **80 MB**；条目数（含目录条目）≤ **200**；`manifest.json` / `theme.json` 各 ≤ **512 KB**；单个字体 ≤ **12 MB**；单张图片 ≤ **8 MB** |
| M15 | 内容与版权 | 纯声明式，不含可执行代码/脚本/外链资源/数据收集；图片、字体、插图必须是**你有权使用**的原创/授权素材；字体许可（如 SIL OFL 原文）须随分发包放在 **ZIP 外面**；不得包含个人隐私、他人账号信息或冒充官方的内容 |
| M16 | 真实验收 | 必须在 **WatermelonChat 2.2.11+ 真机**完成导入、0 warning、浅/深预览、应用与 [§8](#8-真机验收标准发布前必须完成) 的检查；不得用 Mock/伪造结果替代 |

### 1.2 推荐标准（SHOULD — 影响审核观感与可维护性）

- **id 命名**：`com.<作者命名空间>.theme.<英文短名>`，例如 `com.shenyu.theme.seasalt`、`com.xinxin.theme.morningdew`；全小写、只用 `.` 分段，最后一段作为包内 slug 与文件名的建议来源。**发布后不要改 id**（改 id 等于另一个主题，用户要重新导入）。
- **发布文件名**：`<英文短名>-<version>.zip`，例如 `seasalt-1.0.0.zip`；配套预览 `seasalt-preview.png`。
- **浅/深两套完整设计**：`colors` 两套各写全 36 个角色，`bubbles`/`reasoning`/`code` 等两套都要调；不要只改浅色让暗色回退默认。`appearance` 不会锁定系统明暗。
- **对比度**：正文/背景、气泡文字/气泡底、`onPrimary`/`primary` 等成对颜色建议至少达到 WCAG AA（正文 4.5:1，大字/图形 3:1）；用工具或截图人工核对。
- **预览图真实**：`preview.png` 应体现实际配色/背景/字体，不要用与实际主题无关的图；推荐 720×960 竖版海报或真实主题截图。
- **资源精简**：只放实际引用的素材；没有使用的文件删除（否则 App 给出"未声明文件将被忽略"warning）。
- **包内文件名**：全小写英文 + `-`/`_`，例如 `backgrounds/seasalt-light.jpg`、`illustrations/empty-state.png`；同时保持内容与扩展名一致（jpg 文件不要命名为 png）。
- **确定性打包**：用附录 C 的 `pack_theme.py`（固定时间戳）或等价方式；不要用带 `__MACOSX`/隐藏文件的系统打包方式。
- **交付文档**：附 README（模板见 [§11](#11-交付物与发布流程)）、字体许可原文、素材来源说明、测试截图与 SHA-256。
- **版本纪律**：同一主题更新用**同一 id**、递增 `version`；修改明显则写 changelog；同版本号不要发不同内容。

### 1.3 版本与 id 变更规则

| 场景 | 做法 |
| --- | --- |
| 改配色/换背景/修 bug，仍是同一主题 | 保持 **id 不变**，递增 `version`（如 `1.0.0 → 1.1.0`）；导入同名/同 id 的新 ZIP 会更新安装 |
| 改了主题名字但设计延续 | 可以保持 id、改 `name`，或按团队约定视为新主题（换 id）；换 id 需明确告知用户重新导入 |
| 完全不同的新主题 | 新 id、新 slug、新文件名、新 preview |
| 旧包已发布 | 不要复用别人的 id；旧 id 的更新包应保持同一 `name`/作者，避免用户误认 |
| 协议/字段兼容 | 目前只有 schemaVersion 2；不要写未知版本号；`theme.json.id` 与 manifest 保持一致（或都不写 id） |

---

## 2. 包结构、资源与限制

### 2.1 推荐目录树

```
seasalt-1.0.0.zip
├── manifest.json                    # 必需（根目录）
├── theme.json                       # 必需（根目录）
├── preview.png                      # 必需（交付标准；720×960 推荐）
├── backgrounds/
│   ├── seasalt-light.jpg            # 浅色聊天背景（建议 720×1280 或更高，9:16，≤8MB）
│   └── seasalt-dark.jpg             # 深色聊天背景
├── illustrations/
│   ├── empty-state.png              # 可选：通用空状态插图
│   └── loading.gif                  # 可选：加载动图（GIF/WebP）
├── fonts/
│   ├── MyMain-Regular.ttf           # 可选：主字体（≤12MB，OFL/可再分发）
│   └── MyLabel-Regular.ttf          # 可选：次字体
└── assets/                          # 可选素材库（图片；可有一层子目录）
```

**不要**把 `README.md`、`licenses/`、素材源文件、生成脚本、截图、`__MACOSX/`、`.DS_Store` 放进 ZIP；它们应与 ZIP 一起放在发布目录里。

### 2.2 白名单

| 位置 | 允许内容 |
| --- | --- |
| 根目录 | 仅 `manifest.json`、`theme.json`、`preview.(png\|jpg\|jpeg\|webp\|gif)` |
| `fonts/`（仅一级） | `.ttf` / `.otf`（字体） |
| `backgrounds/`（仅一级） | png / jpg / jpeg / webp / gif |
| `illustrations/`（仅一级） | png / jpg / jpeg / webp / gif |
| `assets/`（一级或一层子目录） | png / jpg / jpeg / webp / gif（可选素材库） |

- 文件名规则：`[A-Za-z0-9][A-Za-z0-9._-]{0,80}`（每段，建议全小写）；**不支持中文/空格/括号**；例如 `背景.jpg`、`my bg.jpg`、`preview (1).png` 都不合法。
- 字体建议固定放 `fonts/`；不要把字体塞进 `assets/` 或 `backgrounds/`。
- 不支持 `.svg`（含矢量插画）、视频、可执行文件；加载动图建议用 GIF/WebP 且小而短（如 96×96、十几 KB）。

### 2.3 体积与数量上限（App 硬限制，超过会被拒）

| 限制项 | 上限 |
| --- | ---: |
| ZIP 文件大小 | 40 MB |
| 解压后总大小 | 80 MB |
| ZIP 条目数（含目录条目） | 200 |
| `manifest.json` / `theme.json` | 各 512 KB |
| 单个字体（ttf/otf） | 12 MB |
| 单张图片（png/jpg/jpeg/webp/gif） | 8 MB |

> 演示包 `sunset-citrus-1.0.0.zip` 4.69 MB（含两套站酷字体，合计约 7.8 MB），`mint-morning-1.0.0.zip` 156 KB（无字体）。一般图片主题远小于上限。

### 2.4 `manifest.resources` 怎么写（最常出错的地方）

`manifest.resources` 是**白名单**：`theme.json` 引用的素材即使存在于 ZIP 里，**没在 resources 声明也会被忽略并 warning**。每个资源示例（下面的 `bytes`/`sha256` 是占位示例，请用实际文件计算）：

```json
{ "path": "preview.png", "type": "image", "role": "preview", "bytes": 25796, "sha256": "d323…" }
{ "path": "backgrounds/seasalt-light.jpg", "type": "image", "role": "chatBackground.light", "bytes": 123456, "sha256": "…" }
{ "path": "backgrounds/seasalt-dark.jpg", "type": "image", "role": "chatBackground.dark", "bytes": 123456, "sha256": "…" }
{ "path": "illustrations/empty-state.png", "type": "image", "role": "illustration.emptyState", "bytes": 3535, "sha256": "…" }
{ "path": "illustrations/loading.gif", "type": "image", "role": "illustration.loading", "bytes": 11884, "sha256": "…" }
{ "path": "fonts/MyMain-Regular.ttf", "type": "font", "role": "font.main", "bytes": 6313808, "sha256": "…" }
{ "path": "fonts/MyLabel-Regular.ttf", "type": "font", "role": "font.secondary", "bytes": 1514968, "sha256": "…" }
```

| 字段 | 要求 |
| --- | --- |
| `path` | 必填；白名单内相对路径（`/` 分隔）；文件必须真实存在于 ZIP |
| `type` | 建议 `image` / `font`；App 读取为小写字符串，自定义值也可，但建议用规范值 |
| `role` | 建议：`preview`、`chatBackground.light`、`chatBackground.dark`、`illustration.emptyState`、`illustration.loading`、`illustration.emptyChat`、`illustration.emptySearch`、`font.main`、`font.secondary`；`preview` 必须为 `preview` |
| `bytes` | 实际文件字节数（整数）；发布标准要求必填且匹配 |
| `sha256` | 64 位**小写**十六进制；发布标准要求必填且匹配；改动素材后必须重算 |

**校验与回退规则（要分清阻断与 warning）：**

| 情况 | App 行为 |
| --- | --- |
| `resources` 声明了不存在于 ZIP 的文件 | **结构错误 → 拒绝导入** |
| `preview` 指向不存在/路径不允许 | **拒绝导入** |
| `theme.json` 引用未声明/缺失/不允许的素材 | warning，该素材回退默认（仍可导入，但预览/主题会缺一块 → 不合格） |
| ZIP 中出现未声明的额外文件 | warning，文件被忽略（→ 发布前删除） |
| 资源 `bytes`/`sha256` 与文件不符 | warning，该资源视为不可用并回退默认（→ 重算哈希） |
| `theme.json.id` 与 `manifest.id` 不一致 | **拒绝导入** |
| JSON 非法/含同级重复键/以 BOM 开头 | **拒绝导入** |
| 颜色写错、数值越界、枚举错 | warning，该字段回退默认（→ 修正） |

> 发布标准：**阻断错误 = 0，warning = 0**（App 导入结果与主题管理插件预览都要看）。

---

## 3. `manifest.json` 字段标准

完整示例（`bytes` / `sha256` 中的 `…` 或示例数字均为占位，必须替换为你的文件实际值；可用附录 B 生成）：

```json
{
  "format": "watermelonchat-theme",
  "schemaVersion": 2,
  "id": "com.shenyu.theme.seasalt",
  "name": "海盐汽水",
  "version": "1.0.0",
  "author": "深屿",
  "description": "海盐苏打般的清爽薄荷主题：气泡通透、留白干净，配浅浪与冰汽背景；含空状态与加载插图。",
  "license": "Theme artwork & config: MIT. Fonts: ZCOOL XiaoWei & ZCOOL KuaiLe, SIL Open Font License 1.1 (licenses/). Background image(s): provided by the theme author.",
  "preview": "preview.png",
  "compatibility": { "minAppVersion": "2.2.0", "maxAppVersion": "2.99.99" },
  "resources": [
    { "path": "preview.png", "type": "image", "role": "preview", "bytes": 25796, "sha256": "…" }
  ]
}
```

| 字段 | 必填 | 规则 / 建议 |
| --- | :---: | --- |
| `format` | ✅ | 固定 `"watermelonchat-theme"` |
| `schemaVersion` | ✅ | 固定整数 `2` |
| `id` | ✅ | 见 M4；小写、2..64 字符；全小写 `.` 分段；不要与官方演示或别人重复 |
| `name` | ✅ | 1..80 字符，可中文；显示在主题列表与预览 |
| `version` | ✅ | 1..40 字符，建议 `1.0.0`；同 id 更新递增 |
| `author` | ✅ | 标准要求 **深屿 / 馨馨**（App 本身允许省略或任意 ≤80 字符，但审核会按标准检查） |
| `description` | ✅ | ≤500 字符；超过会被 App 置空 |
| `license` | ✅ | ≤300 字符；建议主题配置/素材注明 MIT 或 CC 等，字体注明 OFL 1.1；**不要把 OFL 原文塞进 ZIP**（ZIP 不允许 txt），放在发布目录 `licenses/` |
| `preview` | ✅（交付标准） | 根目录 `preview.png/jpg/jpeg/webp/gif`；必须存在且在 resources 声明；建议 720×960 |
| `compatibility.minAppVersion` | 建议 | semver（如 `2.2.0`）；缺失则不限制下限；高于当前 App 版本会拒绝安装 |
| `compatibility.maxAppVersion` | 建议 | semver（如 `2.99.99`）；缺失则不限制上限；当前版本高于它会拒绝安装 |
| `resources` | ✅ | 数组；见 §2.4；未写引用资源会被忽略 |

**兼容性**：semver 比较按 `主.次.修订`；忽略 `v` 前缀与 `-`/`+` 后缀；`current = 2.2.11`。不兼容包会在校验阶段直接拒绝，不会安装/覆盖/改设置。

---

## 4. `theme.json` 字段标准（完整 token 手册）

### 4.1 总规则

- UTF-8 **不带 BOM**；严格 JSON（不允许同一对象出现重复键）；顶层必须是对象。
- 顶层可选：`id`（若填写必须 = manifest.id）、`name`（≤80；缺省用 manifest.name）、`appearance`（`auto` 默认 / `light` / `dark`，当前不会锁定或切换系统明暗，始终按 App 实际模式取 light/dark token）、`shapes`、`typography`、`illustrations` 以及 9 个配色/视觉分组（`colors`、`extended`、`bubbles`、`reasoning`、`code`、`quote`、`toolCall`、`special`、`chatBackground`）。
- 任何分组/字段都可省略；省略/非法/越界的部分**回退内置默认主题（Sakura 预设 + Material 默认配色）**，不一定是"你写的 primary 推导出的颜色"。**所以要换整套配色必须把 `colors` 的 36 个角色写全（light/dark 各一套；含 `surfaceTint`）**。
- 9 个分组支持两种写法：
  1. **分模式（强烈推荐）**：`{ "light": { ... }, "dark": { ... } }`；缺某端则整端回退默认。
  2. **平铺**：直接写字段（缺 `light`/`dark` 包装时），浅/深共用同一组值。除纯浅色/极简主题外不建议。
- `bubbles` 每个模式内再分 `user` / `assistant`；`code.syntax` 是嵌套对象；`shapes`、`typography`、`illustrations` 是全局单套，不分明暗。
- 颜色：`#RRGGBB`（不透明）或 `#AARRGGBB`（**alpha 在前**，Android/Compose 顺序，例如 `#80FFDD00` = 约 50% 透明黄；`#33000000` = 20% 黑遮罩）。写错 → warning + 回退。
- 数值：不要串成字符串（`cornerRadiusDp: 20`，不是 `"20"`）；超出范围 → warning + 回退。下文"默认"指缺省/非法时的回退，具体以当前 App 默认为准。

### 4.2 `colors` — Material 3 配色角色（36 个）

`light` / `dark` 各写一套（推荐全部写全）：

```text
primary                 onPrimary                 primaryContainer        onPrimaryContainer
secondary               onSecondary               secondaryContainer      onSecondaryContainer
tertiary                onTertiary                tertiaryContainer       onTertiaryContainer
error                   onError                   errorContainer          onErrorContainer
background              onBackground              surface                 onSurface
surfaceVariant          onSurfaceVariant          outline                 outlineVariant
scrim                   inverseSurface            inverseOnSurface        inversePrimary
surfaceDim              surfaceBright             surfaceContainerLowest  surfaceContainerLow
surfaceContainer        surfaceContainerHigh      surfaceContainerHighest surfaceTint
```

> 官方 `sunset-citrus-1.0.0.zip` 的 `theme.json` 写了其中 35 个常用角色（未写 `surfaceTint`，回退默认）；想完整控制可自己补上 `surfaceTint`（Material 表面色调叠加色）。36 个之外的 `colors` 键会被 App 忽略并给 warning。

**每个角色独立**：只写 `primary` 不会自动改 `primaryContainer`/`onPrimary` 等；未写角色保留默认 Sakura 值，容易造成配色打架。建议：
- `primary` / `onPrimary` 成对；`primaryContainer` / `onPrimaryContainer` 成对；`secondary`、`tertiary`、`error` 同理。
- 页面底色主要看 `background` / `surface*`；正文 `onSurface`/`onBackground`；次要文字 `onSurfaceVariant`；描边 `outline`/`outlineVariant`；`scrim` 用于遮罩；`inverse*` 用于反色提示条。
- 输入框、卡片、气泡等还有专用 token（见下），不要只靠 `colors` 猜。

### 4.3 `extended` — 扩展语义色（17 个）

| 字段 | 用途 / 现状 |
| --- | --- |
| `cardBackground` | 共享卡片背景（设置/扩展等使用共享 surface 的卡片） |
| `cardBorder` | 共享卡片边框 |
| `shadow` | 共享阴影色 |
| `selected` | 选中态底色 |
| `textSecondary` | 共享 surface 的次要文字（mutedText） |
| `inputBackground` | 聊天输入框背景（未被用户 `inputFieldColor` 覆盖时） |
| `inputBorder` | 聊天输入框边框（**仅 GLASS/TRANSLUCENT 材质下绘制**，默认 FLAT 不画） |
| `inputText` | 输入框文字与光标颜色 |
| `textPlaceholder` | 输入框占位符颜色 |
| `statusBar` / `navigationBar` | 状态栏/导航栏底色（**Android 15+ 系统强制透明，会被忽略**；旧系统生效） |
| `textPrimary` | 主文字色（预览/协议保留；正文实际由 `onSurface`/`onBackground`/气泡 `text` 决定） |
| `menuBackground`、`dialogBackground`、`divider`、`timestampText`、`specialText` | 协议值已解析并用于插件预览，原生组件目前未逐一接槽（详见 [§10](#10-已知边界不要承诺超出能力的效果)） |

### 4.4 `bubbles` — 聊天气泡

```json
"bubbles": {
  "light": {
    "user": {
      "background": "#2F9E8F", "text": "#FFFFFF", "border": "#1F7A6E", "borderWidthDp": 0,
      "shadow": { "color": "#339E8F", "elevationDp": 2 },
      "cornerRadiusDp": 20, "opacity": 1.0
    },
    "assistant": {
      "background": "#FFFFFF", "text": "#18332E", "border": "#D8EEE8", "borderWidthDp": 1,
      "shadow": { "color": "#1F0E3D3A", "elevationDp": 1 },
      "cornerRadiusDp": 20, "opacity": 1.0
    }
  },
  "dark": { "user": { … }, "assistant": { … } }
}
```

| 字段 | 范围 / 默认 | 说明 |
| --- | --- | --- |
| `background` | 颜色 | 气泡底色（可带 alpha，与 `opacity` 相乘） |
| `text` | 颜色 | 气泡内 Markdown 正文、引用、代码的默认内容色 |
| `border` | 颜色（默认透明） | 仅 `borderWidthDp > 0` 时绘制；覆盖玻璃/半透明材质默认描边 |
| `borderWidthDp` | 0..12，默认 0 | 边框宽度 |
| `shadow.color` / `shadow.elevationDp` | 颜色 / 0..24，默认 0 | 阴影色与高度 |
| `cornerRadiusDp` | 0..48，默认 16 | 气泡圆角；应用主题时用户圆角滑块会被重置为 16（生效主题值），之后用户可再调 |
| `opacity` | 0..1，默认 1 | 气泡底色透明度；用户透明度滑块非默认（>0）时以用户为准 |

**优先级与限制**：用户显式设置的 `userBubbleColor` / `assistantBubbleColor` / 气泡背景图 / 头像框优先；**一旦用户显式设置了某侧气泡颜色，该侧气泡会整体回退原样式（圆角/边框/阴影/文字色/透明度一起回退）**，不是只换颜色。在真机验收时先点「重新应用」清理旧的显式覆盖，再判断主题效果。助手/用户气泡背景图不改。

### 4.5 `reasoning` — 思考链

| 字段 | 范围 / 默认 | 说明 |
| --- | --- | --- |
| `background` | 颜色 | 思考链容器底色 |
| `text` | 颜色 | 步骤正文色 |
| `title` | 颜色 | 展开/折叠按钮图标与文字色 |
| `border` | 颜色 | 卡片描边 & 时间线竖线（alpha>0 时绘制 1dp） |
| `cornerRadiusDp` | 0..48，默认 16 | 卡片圆角 |
| `opacity` | 0..1，默认 1 | 容器不透明度；用户"思考链透明度"滑块 >0 时以用户为准 |
| `collapsedBackground` / `expandedBackground` | 颜色 | 协议保留（当前折叠/展开共用 `background`，预览按 `background` 渲染） |

工具步骤渲染在思考链时间线内并继承该容器；工具错误文字取 `toolCall.error`。用户显式 `thinkingBubbleColor` 会让思考链整体回退原样式；重新应用主题可清掉。

### 4.6 `code` — 代码块与语法高亮

| 字段 | 说明 |
| --- | --- |
| `background` | 代码块底色 |
| `text` | 普通 token 文字色（显式 `chatTextColor` 覆盖优先；代码头部语言标签/操作图标仍用 Material `onSurfaceVariant`） |
| `border` | 代码块边框色（1dp） |
| `headerBackground` | 代码块头部（语言标签/复制等操作栏）底色 |
| `syntax` | 15 个语法色对象，见下 |

`code.syntax` 的 15 个键（都写最好）：

```text
keyword  string  number  comment  function  operator  punctuation  className
property  boolean  variable  tag  attrName  attrValue  fallback
```

缺省会回退内置 Atom One Light/Dark 对应色；建议两套模式分别检查（深色背景不要用深色关键字）。

### 4.7 `quote`、`toolCall`、`special`

| 分组 | 字段 | 说明 / 现状 |
| --- | --- | --- |
| `quote` | `background`、`border`、`text` | 引用块底色、左侧 3dp 竖条 & 斜体、文字色；未启用/缺省回退 Material 值 |
| `toolCall` | `background`、`text`、`border`、`running`、`success`、`error` | `error` 已接入原生工具错误文字；其余已解析并用于插件预览，原生工具步骤卡片本体继承 `reasoning`/Material surface（状态徽标未全部单独接槽） |
| `special` | `text`、`background`、`border` | 原生仅接入 `RichChatCards` 的互动玻璃卡片/通话记录卡/礼物/红包等 `themedInteractionColors()`；少数语音/视频通话面板、通话历史、礼物动效等专用界面仍用旧色板；`special.border` 未用于硬编码白边的卡片 |

### 4.8 `chatBackground` — 聊天背景

| 字段 | 范围 / 默认 | 说明 |
| --- | --- | --- |
| `color` | 颜色或 `null`，默认 `null` | 纯色底层；`null` → 取 `colors.background` **（注意：取的是你写进 theme.json 的 `background`）**；建议始终写一个兜底色，防背景图校验失败时变默认 |
| `image` | 素材路径或 `null` | `backgrounds/…` 或 `assets/…` 图片；**必须在 `manifest.resources` 声明并通过校验**，否则 warning + 回退纯色/默认 |
| `scale` | `crop`（默认）/ `fit` / `fill` / `inside` / `none` | 对应 Compose ContentScale（`fill`→FillBounds） |
| `alignment` | `center`（默认）/ `top` / `bottom` / `start`(left) / `end`(right) / `top_start` / `top_end` / `bottom_start` / `bottom_end` | 图片对齐 |
| `opacity` | 0..1，默认 1 | 背景图透明度 |
| `overlayColor` | 颜色或 `null`，默认 `null` | 图片上的遮罩（暗化/染色，提升文字可读性） |
| `blurRadiusDp` | 0..40，默认 0 | 背景图模糊（Android 12+ 生效，低版本忽略） |

- **浅/深分别给图**：`chatBackground.light.image` 与 `chatBackground.dark.image`；只有一张图也可用，但深色建议单独调暗/加遮罩（示例脚本 `--dark` 是可选的，深色默认复用浅色图 + `#33000000` 遮罩）。
- **显示优先级**：有效的助手单独背景图 > 用户显式 `chatBackgroundColor` > 主题 `chatBackground` > 页面底色。用户已有的助手背景图/个性化设置不会被主题覆盖；验收前先确认当前会话没有助手独立背景图或用户显式背景色（或重新应用主题重置显式背景色）。
- **背景建议**：分辨率 720×1280 ~ 1440×2560（9:16）或更宽；人物/主体放中下部，避免顶部标题区和底部输入框区域有高对比文字；图片复杂时加 `overlayColor`（如 `#33000000`、`#66FFFFFF`）保证气泡与文字可读。背景图会被裁切（默认 `crop`）。
- **滚动长图合成**时不绘制任何背景图（只留纯色底层），属系统限制；`blurRadiusDp` 仅 Android 12+；`GLASS`/`TRANSLUCENT` + "实时气泡模糊"时模糊取样不含主题背景图/overlay（已知限制）。

### 4.9 `typography`、`illustrations`、`shapes`

**`typography`（全局单套）**

| 字段 | 说明 |
| --- | --- |
| `mainFont` | 主字体相对路径，建议 `fonts/xxx.ttf` / `.otf`；必须已在 `manifest.resources` 声明；≤12 MB；缺省/校验失败回退系统默认 |
| `secondaryFont` | 次字体路径，可空；缺省回退主字体/系统；只有次字体时 label 用次字体、正文保持系统默认 |
| `scale` | 0.5..2.0，默认 1.0；同步缩放 Material Typography 全部 30 个文本样式（15 标准 + 15 Emphasized），**不依赖字体是否存在** |

字体必须通过 TTF/OTF/TTC 魔数校验；运行时加载失败会 warning + 回退系统字体。主字体用于 Material display/headline/title/body 与聊天正文（用户未显式选字体时）；次字体用于 label。用户显式 SERIF/MONOSPACE/有效 CUSTOM 字体仍优先。字体许可（OFL 原文、来源链接）放在发布目录 `licenses/`，不要放 ZIP。

**`illustrations`（全局单套）**

| 字段 | 原生接入 | 说明 |
| --- | --- | --- |
| `emptyState` | ✅ | 通用空状态插图（扩展/助手扩展等空状态）；建议透明 PNG/WebP，如 480×300 |
| `loading` | ✅ | 加载动画/占位（替换默认兔子动效）；建议 GIF/WebP，如 96×96、帧数少体积小 |
| `emptyChat`、`emptySearch` | ◻️ 协议保留 | 当前仓库无通用组件，**真机不会显示**；插件预览会展示。不要仅靠它们作为发布卖点 |

素材必须为图片扩展名、已在 resources 声明、校验通过；缺失/失败 warning + 回退原 UI。演示插图/加载 GIF 属于官方演示素材；自定义主题可以自己画或不用（`illustrations` 整体可省略）。

**`shapes`（全局单套）**

`cornerSmallDp`、`cornerMediumDp`、`cornerLargeDp`，各 0..48；映射 Material Shapes（small/medium/large，extraLarge 由 large 推导），影响卡片、对话框、输入框、代码块等使用 `MaterialTheme.shapes` 的组件。气泡/思考链圆角另有自己的 token。

### 4.10 最小可用 `theme.json` 示例

（配合最小 `manifest.json`；这是**最小可导入**示例，不是完整交付样板——正式发布请加 preview 与完整字段，参考官方 `sunset` 的 `theme.json`。）

```json
{
  "id": "com.example.minimal",
  "name": "Minimal",
  "appearance": "auto",
  "colors": {
    "light": { "primary": "#1F8A70", "surface": "#F5FBF7", "background": "#EEF9F2", "onSurface": "#17201C" },
    "dark":  { "primary": "#7CD9BC", "surface": "#0F1512", "background": "#0F1512", "onSurface": "#DCEFE8" }
  },
  "bubbles": {
    "light": {
      "user": { "background": "#1F8A70", "text": "#FFFFFF", "cornerRadiusDp": 18 },
      "assistant": { "background": "#FFFFFF", "text": "#17201C" }
    },
    "dark": {
      "user": { "background": "#2FA98E", "text": "#FFFFFF" },
      "assistant": { "background": "#1A2420", "text": "#DCEFE8" }
    }
  },
  "chatBackground": { "light": { "color": "#EEF9F2" }, "dark": { "color": "#0F1512" } }
}
```

> 想要**全部字段的完整参考**：解压官方 `release/watermelonchat-themes/sunset-citrus-1.0.0.zip`，查看其中的 `theme.json`（每组分 `light`/`dark`，含 35 个常用配色角色——36 个中仅 `surfaceTint` 缺省，以及 17 个扩展色、气泡、思考链、代码 15 语法色、引用、toolCall、special、背景、字体、插图、shapes）。它是当前最完整的样板。

---

## 5. 路线 A：用图片快速生成（推荐新手）

### 5.1 准备

- Python 3.9+（推荐 3.10+）；安装 Pillow：`python -m pip install pillow`
- 克隆本仓库（工具与字体在仓库里，不能只拿走单个脚本）：
  ```bash
  git clone -b feat/native-theme-system https://github.com/yuny6617/orangechat.git watermelonchat-themes
  cd watermelonchat-themes
  python -m pip install pillow
  ```
- 准备 1~2 张**你有权使用**的聊天背景图：浅色一张、深色一张（可选）；建议 9:16 竖图（如 1080×1920），jpg/png/webp/gif；脚本会处理 EXIF 旋转、长边压到 ≤1920、重新编码 JPEG 到 ≤8 MB。

### 5.2 命令

```bash
# 完整版（浅+深不同背景，带 OFL 字体，暖色底 sunset）
python tools/build_theme_from_image.py \
  --light "D:/Pictures/day.jpg" --dark "D:/Pictures/night.jpg" \
  --name "海盐汽水" --id com.shenyu.theme.seasalt --author "深屿" \
  --version 1.0.0 --base mint --tagline "海盐汽水 · 清爽的夏日气泡" \
  --scale crop --alignment bottom

# 极简：只给一张图、同一张作深浅、不打包字体、薄荷底
python tools/build_theme_from_image.py --light "D:/Pictures/one.jpg" \
  --name "My Mint" --id com.xinxin.theme.mymint --author "馨馨" --base mint --no-fonts
```

### 5.3 参数表（与 `tools/build_theme_from_image.py` 一致）

| 参数 | 必填 | 默认 | 说明 |
| --- | :---: | --- | --- |
| `--light` | ✅ | — | 浅色背景图路径（jpg/png/webp/gif） |
| `--dark` | — | 同 `--light` | 深色背景图；不传时深色复用浅图并加 `#33000000` 遮罩 |
| `--name` | ✅ | — | 主题显示名，1..80 字符，可中文 |
| `--id` | ✅ | — | 小写 id；校验正则、保留名、`orangechat` 禁用、最后一段 slug 合法 |
| `--author` | 必填 | 无 | 1..80 字符非空作者署名（禁用 `OrangeChat` / `OrangeChat Demo`） |
| `--version` | — | `1.0.0` | 1..40 字符 `[0-9A-Za-z._+-]` |
| `--tagline` | — | 自动 | 预览海报副标题 |
| `--base` | — | `sunset` | 配色/气泡/语法基础：`sunset`（暖橘）或 `mint`（薄荷） |
| `--no-fonts` | — | 否 | 不打包站酷小薇/快乐体（字体为可选资源；用系统默认） |
| `--scale` | — | `crop` | 背景缩放：`crop` / `fit` / `fill` / `inside` / `none` |
| `--alignment` | — | `center` | `center` / `top` / `bottom` / `start` / `end` / `top_start` / `top_end` / `bottom_start` / `bottom_end` |
| `--out` | — | `release/custom-themes` | 输出目录（可选） |

### 5.4 生成什么、不生成什么

- 输出：`<out>/<slug>-<version>.zip`（slug = id 最后一段，如 `seasalt`）与 `<out>/previews/<slug>-preview.png`（720×960 自动海报，同时打进 ZIP 作为 `preview.png`）。
- ZIP 内容：`manifest.json`、`theme.json`、`preview.png`、`backgrounds/<slug>-light.jpg`、`backgrounds/<slug>-dark.jpg`、以及（未加 `--no-fonts` 时）`fonts/ZCOOLXiaoWei-Regular.ttf` + `fonts/ZCOOLKuaiLe-Regular.ttf`。**不包含**演示插图/加载 GIF（自定义包不引用它们）。
- 配色、气泡、思考链、代码、引用、工具状态、特殊消息卡、shapes 等全部继承 `--base` 预设；`appearance=auto`；`license` 为脚本内置说明（配置 MIT、背景图由作者提供、字体 OFL 1.1）。
- 脚本只负责生成；**署名/许可/素材授权/真机验收**仍由作者负责。
- 若只想改少量颜色（例如换主色）→ 解压生成后的 ZIP，按 [§6](#6-路线-b完整定制从演示包或最小模板开始) 改 `theme.json`/背景后重新打包、重算哈希。若要做整套配色/自定义插图/字体 → 直接走路线 B。

### 5.5 生成后如何修改并重新打包

无需重新运行生成器：解压 ZIP 到 `my-theme/`（确保根目录直接是 `manifest.json`/`theme.json`）→ 改文件 → 跑 `rehash_resources.py my-theme` → `pack_theme.py my-theme` → `check_theme.py …zip`（脚本见 [§7](#7-本地自检打包与脚本) 与附录）。

---

## 6. 路线 B：完整定制（从演示包或最小模板开始）

### 6.1 取得起点

**推荐**：下载/解压官方演示包作为模板（它们已包含完整 token 组、合法哈希、字体许可与示例素材），然后逐个替换：

- `release/watermelonchat-themes/sunset-citrus-1.0.0.zip`（完整：字体 + 背景 + 插图 + 完整 token 组，作者深屿）
- `release/watermelonchat-themes/mint-morning-1.0.0.zip`（无自定义字体轻量，作者馨馨）

```bash
# 在仓库根目录执行：解压完整演示包到工作目录
unzip release/watermelonchat-themes/sunset-citrus-1.0.0.zip -d my-theme
cd my-theme
# 现在 my-theme/manifest.json、my-theme/theme.json 等直接在根目录
```

或从最小模板开始：只创建 `manifest.json` + `theme.json`（见 §3/§4.10），再逐步加素材。

### 6.2 Step 1 — 改 `manifest.json` 的身份字段

1. `id`：改成你的新 id（不要用 `com.watermelonchat.demo.*`、不要含 `orangechat`、不要用保留名）。
2. `name`、`version`、`author`（深屿/馨馨）、`description`、`license`。
3. `theme.json` 的 `id`、`name` 同步改（`id` 不一致会直接拒绝导入）。
4. `resources`：如果沿用原素材路径，**不用改路径**；后面重算哈希即可。若改文件名/增删素材，见 Step 3。

### 6.3 Step 2 — 改 `theme.json` 的视觉

建议顺序：
1. **定主色** → 写全 `colors.light` 与 `colors.dark` 的 36 个角色（至少把会用到的主要 paired 角色写对；只写 primary 会混入默认 Sakura 色）。
2. **气泡** → `bubbles.light/dark.user/assistant`：底色、文字、边框、圆角、透明度、阴影。
3. **思考链 / 代码 / 引用 / 工具状态 / 特殊卡片** → `reasoning`、`code`（含 15 个 syntax）、`quote`、`toolCall`、`special`。
4. **背景** → 换图/调 `overlayColor`/`opacity`/`blurRadiusDp`/`scale`/`alignment`；别忘了 `color` 兜底。
5. **字体/插图/圆角** → `typography`、`illustrations`、`shapes`。
6. **`extended`** → 输入框、卡片、状态栏等（注意部分仅预览/受 Android 版本限制）。

每改一个分组，记住：[§4](#4-themejson-字段标准完整-token-手册) 的字段名必须完全一致（区分大小写）；不能写注释；不能有重复键；颜色必须 `#RRGGBB`/`#AARRGGBB`。

### 6.4 Step 3 — 替换/新增素材

**替换（推荐，最省事）**：保持 ZIP 内相对路径不变，直接覆盖同名文件（如仍用 `backgrounds/sunset-light.jpg`），然后 `rehash_resources.py`。缺点：文件名带旧主题名，可读性差；改文件名则按下一条。

**改文件名或新增素材**：
1. 放进白名单目录：背景 `backgrounds/<新名>.jpg`；插图 `illustrations/<新名>.png|gif`；字体 `fonts/<新名>.ttf`。
2. 在 `theme.json` 对应引用处改成新路径：`chatBackground.light.image` / `dark.image`、`typography.mainFont/secondaryFont`、`illustrations.emptyState/loading` 等。
3. 在 `manifest.resources` 中**增加对应条目**（或修改旧条目的 `path`），至少给 `path/type/role`；然后跑 `rehash_resources.py` 填好 `bytes`/`sha256`。
4. 删除不再使用的旧文件与旧 resource（否则成为未声明/未引用多余文件 → warning）。
5. 注意 `type`/`role` 建议按 §2.4；`preview` 的 role 必须是 `preview`。

**各类素材硬要求**：
- 背景图：≤8 MB，png/jpg/jpeg/webp/gif；**透明 PNG 建议先合成到不透明底图**（背景会被裁切/遮罩）；若图片 >8MB，先压缩或按路线 A 脚本规范化。
- 预览：≤8 MB，根目录 `preview.png`（或 jpg/jpeg/webp/gif）；推荐 720×960；更新 `manifest.preview` 与 resource；**改图必重算 bytes/sha**。
- 字体：`.ttf`/`.otf`，≤12 MB，必须有权再分发（常用 OFL 1.1）；APK 不内置你的字体，由主题包携带；附 OFL 原文到发布目录 `licenses/`；`manifest.license` 写明；不要用 Windows 自带不可再分发字体/商业字体。
- 插图：`emptyState`（透明 PNG/WebP）、`loading`（GIF/WebP）；避免大帧数；≤8 MB。
- 不要打包图标字体或把 OFL 文本放进 ZIP。

### 6.5 Step 4 — 重算与打包

```bash
# 在主题工作目录（或传目录路径）
python rehash_resources.py my-theme
python pack_theme.py my-theme
python check_theme.py seasalt-1.0.0.zip
```

### 6.6 Step 5 — 真机验收与交付

见 [§7](#7-本地自检打包与脚本)、[§8](#8-真机验收标准发布前必须完成)、[§11](#11-交付物与发布流程)。

---

## 7. 本地自检、打包与脚本

把附录 A/B/C 三个脚本保存到同一目录（如 `my-tools/`；只依赖 Python 3.9+ 标准库，无需 pip）：

| 脚本 | 作用 | 何时运行 |
| --- | --- | --- |
| 附录 A `check_theme.py` | 交付前基础自检：ZIP/路径/大小/格式/id/作者/preview/resources 哈希/theme 引用 | 打包后；**发布前必须 0 FAIL** |
| 附录 B `rehash_resources.py` | 按实际文件重算 `manifest.resources` 的 `bytes`/`sha256` | 改过/替换过任何素材、改过 resource path 之后 |
| 附录 C `pack_theme.py` | 把工作目录打成确定性 ZIP（只收包内合法文件；自动忽略 README/licenses 等文档） | 重算哈希之后；输出到工作目录上一级 `slug-version.zip` |

**推荐顺序**：编辑 → `rehash_resources.py` → `pack_theme.py` → `check_theme.py` →（App 导入前若有 WARN 先处理）→ 真机导入。

> `check_theme.py` 是**基础结构/标准自检**：不逐个校验颜色/数值 token（这些由 App 导入解析并给中文 warning）。因此合格发布 = `check_theme.py` 无 FAIL/建议项 + **App 导入 0 warning** + 真机验收通过。
>
> 官方演示包运行自检会看到 1 条 `com.watermelonchat.demo.*` 命名空间提醒，这是预期的；自己制作的新主题请用独立命名空间（提醒即可清零）。

---

## 8. 真机验收标准（发布前必须完成）

**测试环境**：WatermelonChat 2.2.11+（Android 真机；Android 15/16 与旧版至少一种，若宣称支持旧版则补一台/模拟器）。推荐安装主题管理插件 `release/theme-manager-plugin/theme-manager-1.1.0.zip`（新插件 id `com.watermelonchat.theme.manager`；旧 1.0.x 插件需删除/替换）。

### 8.1 导入

1. 打开 **设置 → 显示设置 → 主题外观 → 自定义主题管理**（或插件「主题管理」→ 导入 ZIP 主题）。
2. 选择你的 ZIP → 等待校验/导入；**记录导入结果与 warning 数量**。要求：**0 warning、0 error**（任何 warning 都按 [§9](#9-常见失败与排查) 修复后重测）。
3. 已安装列表应显示：正确 name、author（深屿/馨馨）、version、新 id、缩略图（preview）。旧主题仍在时不要选错。
4. 若使用插件导入：导入后会进入浅/深综合预览；**预览阶段不会切换当前主题**是正常行为，只有点「应用此主题」才生效。

### 8.2 预览（不改变当前主题）

- 浅色 + 深色两个模式都切换查看：气泡（用户/助手）、思考链、代码块（至少看一段带关键字/字符串/注释/数字/函数的代码）、引用块、输入框、卡片、特殊消息卡（如预览有）、背景图、主次字体、圆角、空状态/加载插图（若提供）。
- 预览必须与 `theme.json`/素材一致；若预览出现回退（默认 Sakura 色/默认字体/无背景），说明有 warning 或用户显式覆盖，先排查。

### 8.3 应用

1. 点「应用此主题」→ 确认；检查「当前生效的 v2 主题包」显示你的 name/author/id。
2. 回到聊天页：
   - 聊天背景、气泡、文字、输入框、思考链、代码块、引用、字体是否按预期生效；长消息/长代码滚动是否正常。
   - 发送/切换会话/进入设置/扩展/空状态等页面抽查。
3. **切换系统深色/浅色模式**（或 App 内切换）：两套 token 都正常，文字仍可读。
4. **杀进程/重启 App**：当前主题仍生效（冷启动允许 1~2 帧短暂旧主题，属已知限制）。
5. **退出/恢复/重应用**：
   - 选一个旧预设主题 → 应退出 v2；再重新应用你的主题 → 应恢复。
   - 在主题页/插件「重新应用」→ 应清理旧的用户显式单点覆盖（气泡色/背景色/字体等）后仍正常。
   - 「恢复默认主题」→ 回到樱花预设+动态取色；已装主题包不应被删除。
6. **不影响其他数据**：聊天记录、模型/Provider、助手设置、其他插件与数据保持；应用/删除主题只动主题目录。
7. 若你的主题带字体/插图：专门确认字体在 Material 文本与聊天气泡正文生效、加载/空状态图出现（`emptyChat`/`emptySearch` 当前不显示，不纳入失败）。

### 8.4 发布前验收清单（审核按此检查）

| 级别 | 检查项 | 通过标准 |
| --- | --- | --- |
| P0 | 标准自检 | `check_theme.py` 无 FAIL；无建议项（官方演示命名空间提醒除外） |
| P0 | 导入结果 | WatermelonChat 2.2.11+ 真机导入成功；**0 warning / 0 error** |
| P0 | 身份/元数据 | name / author（深屿或馨馨）/ version / id 正确；id 新、非保留、无 orangechat、独立命名空间 |
| P0 | 预览 | 浅/深两套预览正常、无回退默认；预览图与主题一致 |
| P0 | 应用 | 应用成功；当前生效信息正确；聊天页整体视觉一致（背景/气泡/字体/思考链/代码/引用等已声明项） |
| P0 | 明暗 | 系统/App 切浅色→深色→浅色，两套均可读、无刺眼白块/黑块 |
| P0 | 重启持久化 | 杀进程重启后主题仍生效 |
| P0 | 退出/恢复/重应用 | 旧预设能退出 v2；重新应用能恢复并清理单点覆盖；恢复默认可用 |
| P0 | 数据隔离 | 聊天记录/模型配置/其他插件不受影响；删除只删本主题 |
| P0 | 素材与许可 | 只用有权素材；字体许可原文随发布目录；license/description 符合标准；无隐私/可执行内容 |
| P0 | 交付完整 | ZIP + preview + README + licenses + SHA-256 齐全；文件名与版本一致 |
| P1 | 对比度 | 正文/背景、气泡文字/底色达到可读（建议 WCAG AA 4.5:1） |
| P1 | 细节 | 代码全 15 语法色、思考链 title、特殊卡、插图、圆角、字体 scale 均检查 |
| P1 | 视觉抽查 | 至少 2 个会话（长文本/代码/带工具调用）、空状态页、设置页、深色主聊天各截 1 张图归档 |
| P1 | 回退可诊断 | 了解并接受 §10 已知限制；不把未接入的协议字段当卖点 |

**验收记录建议**（随交付提交）：设备型号/Android 版本、App 版本（2.2.11 / 167）、安装包或插件版本、导入 warning 数、测试日期、截图（浅色/深色主聊天、预览、列表、代码/思考链）、`check_theme.py` 输出、ZIP 的 SHA-256。

> **禁止**：只跑脚本就宣称"已实测"；用 Mock 截图/预览海报冒充实机；隐瞒 warning 或已知限制；把不存在的原生接入（如 `emptyChat`）写成"已支持"。

---

## 9. 常见失败与排查

### 9.1 导入直接失败（结构错误）

| 提示（或现象） | 原因 | 修复 |
| --- | --- | --- |
| `不是 WatermelonChat v2 主题包：format 应为 watermelonchat-theme` | format 写错/写旧 `orangechat-theme` | 改成 `"watermelonchat-theme"` |
| `不支持的主题包格式版本 schemaVersion=…` | 不是整数 2 | 改 `"schemaVersion": 2` |
| `主题 id 不合法：…` | 大写/中文/空格/太短或太长 | 用 `^[a-z0-9][a-z0-9._-]{1,63}$`，如 `com.shenyu.theme.seasalt` |
| `主题 id 不能使用保留名：watermelonchat.default` | 用了内置保留 id | 换新 id |
| `主题包包含不在白名单路径内的文件：…` | 套了一层文件夹（`mytheme/manifest.json`）、根目录放了 README/截图、或路径不对 | 让 `manifest.json`/`theme.json` 直接在 ZIP 根；移除根目录其它文件；素材放 `backgrounds/`、`illustrations/`、`fonts/`、`assets/` |
| `主题包包含不允许的文件类型：…` 或 `不允许的目录：…` | 放了 `.md/.txt/.js/.svg`、`licenses/`、`__MACOSX/`、`previews/`、`assets/a/b.png` 超过一层等 | 只保留 [§2.2](#22-白名单) 白名单；许可/README/预览放 ZIP 外 |
| `主题包条目名含反斜杠` / `含非法路径段` / `含非 ASCII` | 用 Windows 资源管理器/压缩软件产生了 `\`、`./`、`..`、中文文件名、空格/括号 | 用附录 C 的 `pack_theme.py`；素材改 ASCII 文件名 |
| `主题包条目过大` / `文件过多` / `总大小超出` / ZIP 超过 40MB | 字体/图片太大、素材过多 | 压图到 ≤8MB、字体 ≤12MB、精简素材；ZIP ≤40MB、解压 ≤80MB、≤200 条目 |
| `manifest.json 缺少字段 …` | 必填字段漏写/为空/超长 | 对照 §3：`format/schemaVersion/id/name/version` 必填；`name`≤80、`version`≤40 |
| `…不是合法 JSON 或包含重复键` / `不能以 BOM 开头` | 尾逗号、注释、重复键、编辑器加的 BOM | 用严格 JSON；保存 UTF-8 无 BOM；删除重复 key |
| `manifest.preview 指向的文件不存在` / `不允许的路径或类型` | preview 写错/根目录没有该文件/不是 `preview.` 开头 | 根目录放 `preview.png`，`"preview":"preview.png"` |
| `manifest.resources 声明的文件不存在` | 改了资源路径/删了文件但 resources 没同步 | 同步 resources，或删掉多余声明；`rehash_resources.py` 可提前报出缺失 |
| `theme.json 的 id（…）与 manifest.json（…）不一致` | 改了一边没改另一边 | 两边一致（或 theme.json 不写 id） |
| `compatibility…` / 版本不兼容 | min/max 排除了当前 2.2.11，或格式非法 | 用 `min 2.2.0` / `max 2.99.99`；semver 合法 |
| `resources[…].sha256 不是 64 位十六进制` | sha 长度不对/含非十六进制字符；标准要求小写（App 会把大写转小写后校验） | 用 `rehash_resources.py` 生成 |

### 9.2 能导入但有 warning / 效果缺失

| warning / 现象 | 原因 | 修复 |
| --- | --- | --- |
| `资源 X 校验失败（声明 N 字节，实际 M 字节）` / `sha256 不匹配` | 改图/改字体后没重算 | 在工作目录跑 `rehash_resources.py`，重新 `pack_theme.py` |
| `以下文件未在 manifest.resources 中声明，将被忽略：…` | ZIP 里有多余文件 | 删除，或在 resources 声明（未引用的也建议删） |
| `X 引用了未在 manifest.resources 中声明的素材：…` / `素材缺失` / `路径不允许` | theme.json 引用的路径没声明、文件不在、路径/扩展名不对 | 加 resource、放对目录、改路径；检查大小写 |
| 颜色不对/回退默认 | 颜色格式错（如 `#FFF` / 少了 `#` / alpha 顺序反了）或只写部分角色 | 用 `#RRGGBB` / `#AARRGGBB`；写全 36 角色与各分组 |
| 字体没生效 | 字体没声明/哈希错/文件不是真 TTF/OTF；或用户显式选了其它字体 | 修复资源；在主题页重新应用；检查主题预览是否回退 |
| 暗色没变化/一片默认色 | 只写了 `light`；或用了平铺值；`appearance` 不会锁定模式 | 写 `dark` 一套（36 色、extended、bubbles、reasoning、code、quote、toolCall、special、chatBackground） |
| 背景图没显示 | 助手独立背景图有效（优先级更高）；用户显式 `chatBackgroundColor`；资源未声明/哈希错；`color` 只是兜底层、不会盖住图片 | 换到无助手背景的会话；重新应用主题清用户覆盖；核对 resources/哈希与 `chatBackground.*.image` |
| 预览与真机不同 | 用户显式气泡/思考链颜色/字体覆盖；材质模式 GLASS/TRANSLUCENT；Android 15 状态栏；§10 已知限制 | 重新应用主题清理覆盖；用默认 FLAT 抓验收图；不要承诺未接入项 |
| 预览图没更新 | 只改了 preview 文件没重算哈希，或缓存 | 重算/重打包；插件/页面刷新/重进；重新导入 |
| 导入后看不到字体/插图效果 | 忘记声明、路径错、字体/素材回退；`emptyChat/emptySearch` 本来不显示 | 核对 warning；只把已接入项作为卖点 |
| 点「打开主题管理」提示插件不存在 | 新插件 id 未安装（旧 1.0.2 不会自动升级） | 安装 `theme-manager-1.1.0.zip`（id `com.watermelonchat.theme.manager`）并启用；旧插件删除 |
| 主题列表找不到新主题 | 新 id 与旧不同；列表有滚动；导入没成功 | 看已安装列表/插件「刷新」；确认导入结果 |

### 9.3 快速定位口诀

1. **先看 App 的导入结果/warning 原文**（插件页也会显示 warning），90% 问题已直接指出字段/文件。
2. 再跑 `check_theme.py` 看结构性/哈希问题。
3. 资源类问题：`rehash_resources.py` → `pack_theme.py` → 重导入。
4. 视觉类问题：确认是否被用户显式覆盖/助手背景图/材质模式/已知限制影响，点「重新应用」再测。

---

## 10. 已知边界（不要承诺超出能力的效果）

> 以下是 WatermelonChat 2.2.11 的现状（部分属系统限制）；**预览插件可能展示协议字段，但原生界面不一定呈现**。撰写主题卖点与验收时如实标注。

1. **`appearance: light/dark` 不锁定系统明暗**：始终按 App 当前模式选 `light`/`dark` token；`light`/`dark` 只是声明倾向。
2. **Android 15+ 状态栏/导航栏**：系统强制 edge-to-edge，`extended.statusBar`/`navigationBar` 被忽略（旧系统才生效）。
3. **助手独立背景图优先**：有效的助手背景图（本地文件存在/网络图/content URI）优先于主题背景；失效本地路径会自动跳过；用户显式 `chatBackgroundColor` 也优先。主题不会覆盖助手头像/背景/头像框、抽屉/设置/输入框背景图等个性化设置。
4. **用户显式单点覆盖优先**：`userBubbleColor`/`assistantBubbleColor`/`thinkingBubbleColor`/`chatTextColor`/`chatBackgroundColor` 等；其中显式气泡/思考链颜色会让**该区域整体回退原样式**（不是只替换颜色）。应用主题会清理 16 项外观覆盖；之后用户可再手调。
5. **部分 token 仅协议/预览保留，未全部接原生槽**：
   - `extended.menuBackground`、`dialogBackground`、`divider`、`timestampText`、`textPrimary`（正文用 `onSurface`/`onBackground`/气泡 `text`）；
   - `reasoning.collapsedBackground`/`expandedBackground`（折叠/展开共用 `background`）；
   - `toolCall.background`/`text`/`border`/`running`/`success`（只有 `error` 接原生工具错误文字；原生工具步骤卡继承 `reasoning` 容器）；
   - `illustrations.emptyChat`/`emptySearch`（当前无对应通用组件，不显示；仅插件预览展示）；
   - `code` 头部语言标签/操作图标仍用 Material `onSurfaceVariant`；
   - `special` 只覆盖 `RichChatCards` 的互动卡；语音/视频通话面板、通话历史、部分礼物动效仍用旧色板，`special.border` 未用于部分白边卡片。
6. **输入框边框**：`extended.inputBorder` 仅在 `GLASS`/`TRANSLUCENT` 材质下绘制；默认 `FLAT` 不画边框。
7. **材质与实时模糊**：`GLASS`/`TRANSLUCENT` 叠加会改变观感；开启"实时气泡模糊"时模糊取样不含主题背景图/overlay（气泡边缘模糊到主题底色）；`FLAT` 默认不受影响。
8. **滚动截屏长图**：不绘制任何背景图（只留纯色底层）；主题背景在长图合成窗口不可见。
9. **启动首帧**：可能短暂显示旧主题 1~2 帧（异步扫描/字体加载）；属已知现象，不是导入失败。
10. **字体**：运行时加载失败会 warning + 回退系统字体；用户显式 SERIF/MONOSPACE/有效 CUSTOM 字体优先；字体不支持的字形由系统回退。
11. **GIF/插图**：依赖 Coil 动图解码；极少数"文件存在但解码失败"可能显示为空（无默认兔子回退）；损坏素材请重新导出。
12. **主题作用域**：只影响 App 原生 Compose 界面；通知栏、系统弹窗、第三方组件硬编码颜色、插件自己的 WebView 页面（除宿主注入的通用 web tokens）不在覆盖范围；v1 主题包/预设/自定义取色逻辑不变，选旧预设会退出 v2。
13. **升级/重装**：主题安装目录属应用私有目录；卸载 App 会清除已装主题；换机/重装后需重新导入 ZIP（主题包文件请自行保留）。

---

## 11. 交付物与发布流程

### 11.1 交付包（发布目录）

```text
my-theme-release/
├── seasalt-1.0.0.zip              # 主题包（必须；根目录结构见 §2）
├── seasalt-preview.png            # 与 ZIP 内 preview.png 相同（便于列表/分享）
├── README.md                      # 主题说明 + 版本 + 哈希 + 测试记录（模板见下）
├── licenses/
│   ├── MyFont-OFL.txt             # 字体许可原文（OFL 等）
│   └── 图片来源与许可.md          # 自绘/授权/CC 说明
└── source/（可选）
    ├── theme.json
    ├── manifest.json
    └── original-images/           # 原始背景/插图源文件（便于二次编辑）
```

- **ZIP 内**不要放 README/licenses/source；它们只放在 ZIP 旁边。
- 发布前重新计算并记录 `SHA-256` 与字节数；确保与最终交付的 ZIP 一致。
- 需要更新的旧版：递增 version，重新走完整验收；同一版本号不要覆盖不同内容（若必须修包，至少递增修订号并在 changelog 说明）。

### 11.2 README 模板（复制填写）

```markdown
# 海盐汽水 · com.shenyu.theme.seasalt

- 作者：深屿（或 馨馨）
- 版本：1.0.0（2026-12-16）
- 适用：WatermelonChat 2.2.11+（Android）
- 主题包：`seasalt-1.0.0.zip`（示例：4,613,597 B；SHA-256 `d323…`；以实际为准）
- 预览图：`seasalt-preview.png`（720×960）
- 格式：WatermelonChatTheme v2（`watermelonchat-theme` / schemaVersion 2）

## 设计说明
- 风格与主色：……
- 气泡/思考链/代码/引用：……
- 背景：浅色/深色分别……
- 字体：主字体……（OFL 1.1）；次字体……；无自定义字体可删本行
- 插图：emptyState / loading……

## 素材与许可
- 背景/插图：原创自绘 / 授权来源 + 链接（必须有权使用）
- 字体：……，SIL Open Font License 1.1（原文见 `licenses/`）
- 主题配置：MIT / CC-BY 等（与 manifest.license 一致）

## 测试记录（发布前填写，禁止伪造）
- 设备：OPPO PKZ110 / Android 16；WatermelonChat 2.2.11 (167)
- 导入：成功，0 warning；主题管理插件 1.1.0
- 已测：浅/深预览、应用、聊天页（气泡/背景/字体/代码/引用/思考链）、切换明暗、杀进程重启、退出 v2 与重新应用、恢复默认、数据隔离
- 截图：见附件/链接
- 自检：`check_theme.py` 通过

## 已知限制
- 仅列出与本案相关的边界（例如未使用 emptyChat/emptySearch；未测试 Android 13 等），不要写"全平台完美"。
```

### 11.3 审核/发布流程（团队约定）

1. **作者自检**：`check_theme.py` 通过 + 真机 0 warning + 完成 §8 清单，整理交付包。
2. **提交审核**：给审核人 ZIP、README、预览图、许可文件与测试记录（截图）。
3. **审核检查**：身份（id/作者/版本/许可）、结构与哈希、是否有可执行/越界/版权风险、是否诚实描述已知限制、真机复验（至少导入+预览+应用+暗色+重启）。
4. **发布**：由维护者将 ZIP/预览/许可放入 `release/` 对应目录并在发布说明列出文件名、作者、大小、SHA-256；需要时更新 `release/README.md` 与主题列表。**不要在未审核的情况下自行覆盖已发布版本。**
5. **作者署名**：统一「深屿」或「馨馨」；不接受 `OrangeChat`/`OrangeChat Demo`/其它无关署名。

---

## 12. 交给 AI 辅助制作时的提示词模板

可将本指南（或 §3–§6）与素材一起发给模型；模型负责生成/修改文件，**你负责确认真机验收与版权**。

```text
你是 WatermelonChat 美化包作者。请按《WatermelonChat 美化包制作标准 v1.0》为我制作/修改一个 WatermelonChatTheme v2 主题包（format=watermelonchat-theme, schemaVersion=2）。
- 主题名：<名称>；id：<com.xxx.theme.slug>；作者：<深屿|馨馨>；版本：<1.0.0>
- 基底：<使用官方 sunset/mint 演示包 theme.json 改 / 从最小模板>
- 想要的感觉/配色：<主色 hex、风格关键词、参考图路径>
- 背景图：<浅色图路径>、<深色图路径>（只用我提供的图）
- 字体：<不打包字体 | 指定 OFL 字体路径>；插图：<无 | 路径>
约束：
1) 不得出现 orangechat（id/文字）；author 只能写深屿或馨馨；不得使用 com.watermelonchat.demo.* 给新主题。
2) 只改主题包内文件：manifest.json、theme.json、preview.png、backgrounds/、illustrations/、fonts/；不要生成 .js/.html/.svg/.txt 进 ZIP。
3) 必须写全 colors 的 36 个角色（light+dark），并覆盖 extended/bubbles/reasoning/code/quote/toolCall/special/chatBackground；颜色用 #RRGGBB 或 #AARRGGBB（alpha 在前）。
4) 每个被引用素材都写入 manifest.resources，记录真实 bytes + sha256；preview 必须声明 role=preview。
5) 给我：完整 manifest.json、theme.json、文件清单、素材替换步骤、check_theme.py 的预期结果，以及需要我真机确认的检查项。
6) 不要声称已做真机测试；不要编造哈希/截图；未测试项明确标注"待真机验证"。
先输出计划与需要我补充的信息；确认后再生成完整文件。
```

**AI 使用注意**：
- AI 给的哈希/大小必须用本地脚本或 `rehash_resources.py` 重新计算，不能直接照抄。
- AI 生成的背景/插图需确认工具条款与版权；不要把未授权角色/商标/真人肖像做成素材。
- AI 写的主题文案/预览描述要与实际能力一致（见 §10）；发布前仍要真机走完 §8。
- AI 可能漏写暗色/写了重复键/颜色少 `#`；用 `check_theme.py` + App warning 兜底。

---

## 13. 官方模板、工具与资料

| 资源 | 位置 / GitHub 链接 |
| --- | --- |
| **Agent Skill 包（在其他 AI 前端制作）** | 本技能自身（`watermelonchat-theme-author` v1.0.0）：包含 `SKILL.md`、`references/`（指南 + 速查）、`scripts/`（图片生成/自检/重算/打包）、`assets/`（官方演示模板、OFL 字体与许可）。无需再下载；其他前端安装见技能根目录 `README.md`。 |
| 本指南 | `docs/WATERMELONCHAT_THEME_AUTHORING_GUIDE.md` · [GitHub](https://github.com/yuny6617/orangechat/blob/feat/native-theme-system/docs/WATERMELONCHAT_THEME_AUTHORING_GUIDE.md) |
| 完整主题规范（全部字段/默认/回退/接入矩阵） | [docs/ORANGE_THEME_SPEC.md](https://github.com/yuny6617/orangechat/blob/feat/native-theme-system/docs/ORANGE_THEME_SPEC.md) · [GitHub](https://github.com/yuny6617/orangechat/blob/feat/native-theme-system/docs/ORANGE_THEME_SPEC.md) |
| 原生接口/插件桥接（开发者） | [docs/ORANGE_THEME_NATIVE_API.md](https://github.com/yuny6617/orangechat/blob/feat/native-theme-system/docs/ORANGE_THEME_NATIVE_API.md) |
| 官方完整演示包（推荐模板，作者深屿） | [release/watermelonchat-themes/sunset-citrus-1.0.0.zip](../assets/demo/sunset-citrus-1.0.0.zip) · 4,687,982 B · SHA-256 `a40a29041bbc8d6f61517fc2d99e18b6a5961b85e5d5fd168a0e14f408b486c7` |
| 官方轻量演示包（无字体，作者馨馨） | [release/watermelonchat-themes/mint-morning-1.0.0.zip](../assets/demo/mint-morning-1.0.0.zip) · 156,510 B · SHA-256 `b6ffccf1398a57e7b7c538ff725fa92c742b746c3e02cb16fc5fd29b956e40ca` |
| 图片生成脚本 | `tools/build_theme_from_image.py` · 依赖 `tools/build_demo_theme_packages.py` 与 `tools/theme-assets/`（字体/OFL） |
| 官方演示包生成脚本（完整字段参考） | `tools/build_demo_theme_packages.py` |
| 主题管理插件 1.1.0（预览/导入/应用/删除） | [release/theme-manager-plugin/theme-manager-1.1.0.zip](https://github.com/yuny6617/orangechat/raw/feat/native-theme-system/release/theme-manager-plugin/theme-manager-1.1.0.zip) · 17,574 B · SHA-256 `5966f939c2b23aef0ce701fdb507eecb4d04ee19d379f1d8f7375bc3801b9e17` |
| 交付说明 / 真机验证记录 | [release/README.md](https://github.com/yuny6617/orangechat/blob/feat/native-theme-system/release/README.md) · [验收记录 §11](https://github.com/yuny6617/orangechat/blob/feat/native-theme-system/docs/ORANGE_THEME_STAGE2_ACCEPTANCE.md) |

**GitHub 下载入口（分支 `feat/native-theme-system`）**：

- 仓库：<https://github.com/yuny6617/orangechat/tree/feat/native-theme-system>
- 演示主题目录：<https://github.com/yuny6617/orangechat/tree/feat/native-theme-system/release/watermelonchat-themes>
- 主题管理插件目录：<https://github.com/yuny6617/orangechat/tree/feat/native-theme-system/release/theme-manager-plugin>
- 直接下载：<https://raw.githubusercontent.com/yuny6617/orangechat/feat/native-theme-system/release/watermelonchat-themes/sunset-citrus-1.0.0.zip> · <https://raw.githubusercontent.com/yuny6617/orangechat/feat/native-theme-system/release/watermelonchat-themes/mint-morning-1.0.0.zip> · <https://raw.githubusercontent.com/yuny6617/orangechat/feat/native-theme-system/release/theme-manager-plugin/theme-manager-1.1.0.zip> · <https://raw.githubusercontent.com/yuny6617/orangechat/feat/native-theme-system/release/watermelonchat-theme-author-skill-1.0.0.zip>

> 外部作者若只拿到本 MD：可从上方 GitHub 获取仓库/演示包/插件；附录 A–C 脚本可直接从本文复制保存，无需安装额外 Python 包（路线 A 的生成器需要 Pillow）。
>
> 文档版本：**v1.0（2026-12-16）**，对应 WatermelonChat 2.2.11 / 主题格式 schemaVersion 2。App 升级后字段/接入范围若变化，以新版本规范和实际 warning 为准。

---

## 附录 A：`check_theme.py`（交付前基础自检）

保存为 `check_theme.py`；用法：`python check_theme.py path/to/your-theme.zip`。

```python
#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""WatermelonChat 美化包基础自检（仅 Python 标准库，无需安装依赖）。

用法:
    python check_theme.py path/to/your-theme.zip

检查内容：ZIP 安全与大小限制、白名单目录/扩展名、manifest 必填字段/ID/作者/版本、
resources 声明与 bytes/sha256、preview、theme.json 的 id/素材引用等。
通过仅表示"基础标准自检无阻断错误"；颜色/数值等 token 的合法性最终以 App 导入时的中文
warning 为准（见指南 §8 / §9）。发布前请保证 App 导入为 0 warning，并完成真机验收。
"""
from __future__ import annotations

import hashlib
import json
import re
import sys
import zipfile
from pathlib import Path

MAX_ARCHIVE = 40 * 1024 * 1024
MAX_TOTAL = 80 * 1024 * 1024
MAX_ENTRIES = 200
MAX_JSON = 512 * 1024
MAX_FONT = 12 * 1024 * 1024
MAX_IMAGE = 8 * 1024 * 1024
IMAGE_EXT = {'png', 'jpg', 'jpeg', 'webp', 'gif'}
FONT_EXT = {'ttf', 'otf'}
ALLOWED_DIRS = {'fonts', 'backgrounds', 'illustrations', 'assets'}
ID_RE = re.compile(r'^[a-z0-9][a-z0-9._-]{1,63}$')
SEG_RE = re.compile(r'^[A-Za-z0-9][A-Za-z0-9._-]{0,80}$')
FORBIDDEN_AUTHORS = {'orangechat', 'orangechat demo'}
APP_VERSION = (2, 2, 11)

errors: list[str] = []
warnings: list[str] = []


def err(msg: str) -> None:
    errors.append(msg)


def warn(msg: str) -> None:
    warnings.append(msg)


def is_allowed_dir(path: str) -> bool:
    segs = path.rstrip('/').split('/')
    if len(segs) > 2 or any((not s or not SEG_RE.match(s)) for s in segs):
        return False
    return segs[0] in ALLOWED_DIRS


def is_allowed_file(path: str) -> bool:
    if path in ('manifest.json', 'theme.json'):
        return True
    segs = path.split('/')
    if len(segs) > 3 or any((not s or not SEG_RE.match(s)) for s in segs):
        return False
    ext = segs[-1].rsplit('.', 1)[-1].lower() if '.' in segs[-1] else ''
    top = segs[0]
    if len(segs) == 1:
        return top.startswith('preview.') and ext in IMAGE_EXT
    if top == 'fonts':
        return len(segs) == 2 and ext in FONT_EXT
    if top in ('backgrounds', 'illustrations', 'assets'):
        return (len(segs) == 2 or (len(segs) == 3 and top == 'assets')) and ext in IMAGE_EXT
    return False


def is_allowed_resource(path: str) -> bool:
    return is_allowed_file(path) and path not in ('manifest.json', 'theme.json')


def normalize_name(name: str) -> str:
    if not name or len(name) > 240:
        raise ValueError('条目名长度不合法（1..240）')
    if '\\' in name:
        raise ValueError(f'条目名含反斜杠（不允许）：{name}')
    if '\x00' in name or any(ord(ch) < 0x20 for ch in name):
        raise ValueError(f'条目名含控制字符：{name!r}')
    if name.startswith('/') or re.match(r'^[A-Za-z]:', name):
        raise ValueError(f'条目名不允许绝对路径：{name}')
    if any(ord(ch) > 127 for ch in name):
        raise ValueError(f'条目名含非 ASCII 字符（请用英文/数字文件名）：{name}')
    while name.startswith('./'):
        name = name[2:]
    pieces = name.split('/')
    if any(p in ('', '.', '..') for p in pieces):
        raise ValueError(f'条目名含非法路径段：{name}')
    return '/'.join(pieces)


def strict_json(raw: bytes, label: str):
    if raw.startswith(b'\xef\xbb\xbf'):
        err(f'{label} 不能以 BOM 开头')
        return None
    try:
        text = raw.decode('utf-8')
    except UnicodeDecodeError:
        err(f'{label} 不是合法 UTF-8')
        return None

    def hook(pairs):
        out = {}
        for k, v in pairs:
            if k in out:
                raise ValueError(f'重复键: {k}')
            out[k] = v
        return out

    try:
        return json.loads(text, object_pairs_hook=hook)
    except Exception as ex:  # noqa: BLE001
        err(f'{label} 不是合法 JSON 或包含重复键/同级重复字段：{ex}')
        return None


def semver(value: str):
    if not isinstance(value, str):
        return None
    cleaned = value.strip().removeprefix('v').split('-', 1)[0].split('+', 1)[0]
    parts = cleaned.split('.')
    if not parts or len(parts) > 3:
        return None
    nums = []
    for p in parts:
        if not p.isdigit():
            return None
        nums.append(int(p))
    return tuple(nums + [0] * (3 - len(nums)))


def main() -> int:
    if len(sys.argv) != 2:
        print('用法: python check_theme.py path/to/your-theme.zip')
        return 2
    zp = Path(sys.argv[1])
    if not zp.is_file():
        print(f'找不到文件: {zp}')
        return 2
    if zp.stat().st_size > MAX_ARCHIVE:
        err(f'ZIP 超过 40 MB 上限（实际 {zp.stat().st_size} 字节）')
    try:
        zf = zipfile.ZipFile(zp)
    except Exception as ex:  # noqa: BLE001
        print(f'不是合法 ZIP: {ex}')
        return 2

    with zf:
        infos = zf.infolist()
        if len(infos) > MAX_ENTRIES:
            err(f'ZIP 条目数 {len(infos)} 超过 200 上限')
        files: dict[str, zipfile.ZipInfo] = {}
        total = 0
        for info in infos:
            try:
                name = normalize_name(info.filename)
            except ValueError as ex:
                err(str(ex))
                continue
            if info.flag_bits & 0x1:
                err(f'不允许加密条目：{name}')
                continue
            if info.is_dir():
                if not is_allowed_dir(name):
                    err(f'不允许的目录：{name}')
                continue
            if not is_allowed_file(name):
                err(f'文件不在白名单路径/类型内：{name}')
                continue
            if name in files:
                err(f'重复条目：{name}')
                continue
            ext = name.rsplit('.', 1)[-1].lower() if '.' in name.split('/')[-1] else ''
            limit = MAX_JSON if name in ('manifest.json', 'theme.json') else (MAX_FONT if ext in FONT_EXT else MAX_IMAGE)
            if info.file_size > limit:
                err(f'条目过大：{name}（上限 {limit // 1024} KB）')
                continue
            files[name] = info

        data: dict[str, bytes] = {}
        for name, info in files.items():
            try:
                raw = zf.read(info)
            except Exception as ex:  # noqa: BLE001
                err(f'无法读取条目 {name}: {ex}')
                continue
            ext = name.rsplit('.', 1)[-1].lower() if '.' in name.split('/')[-1] else ''
            limit = MAX_JSON if name in ('manifest.json', 'theme.json') else (MAX_FONT if ext in FONT_EXT else MAX_IMAGE)
            if len(raw) > limit:
                err(f'条目解压后过大：{name}（上限 {limit // 1024} KB）')
                continue
            total += len(raw)
            data[name] = raw
        if total > MAX_TOTAL:
            err(f'解压总大小超过 80 MB（实际 {total} 字节）')

    for required in ('manifest.json', 'theme.json'):
        if required not in data:
            err(f'ZIP 根目录缺少必需文件：{required}（注意不要把包再套一层文件夹）')
    if errors and ('manifest.json' not in data or 'theme.json' not in data):
        return report()

    manifest = strict_json(data['manifest.json'], 'manifest.json')
    if not isinstance(manifest, dict):
        if manifest is not None:
            err('manifest.json 顶层必须是 JSON 对象')
        return report()
    theme = strict_json(data['theme.json'], 'theme.json')
    if not isinstance(theme, dict):
        if theme is not None:
            err('theme.json 顶层必须是 JSON 对象')
        return report()

    # ---------- manifest ----------
    for key in ('format', 'schemaVersion', 'id', 'name', 'version'):
        if key not in manifest:
            err(f'manifest.json 缺少必填字段：{key}')
    fmt = manifest.get('format')
    if fmt != 'watermelonchat-theme':
        if fmt == 'orangechat-theme':
            err('新包 format 必须为 watermelonchat-theme（orangechat-theme 只用于读取旧包）')
        else:
            err(f'format 必须为 watermelonchat-theme（实际 {fmt!r}）')
    schema = manifest.get('schemaVersion')
    if not isinstance(schema, int) or isinstance(schema, bool) or schema != 2:
        err(f'schemaVersion 必须为整数 2（实际 {schema!r}）')
    tid = manifest.get('id')
    if not isinstance(tid, str) or not ID_RE.match(tid):
        err(f'主题 id 不合法（需匹配 [a-z0-9][a-z0-9._-]{{1,63}}）：{tid!r}')
    else:
        if tid == 'watermelonchat.default':
            err('主题 id 不能使用保留名 watermelonchat.default')
        if 'orangechat' in tid.lower():
            err('新主题 id 不得包含 orangechat（请改用 watermelonchat 或自己的命名空间）')
        if tid.startswith('com.watermelonchat.demo.'):
            warn('id 使用了官方演示命名空间 com.watermelonchat.demo.*；自己的新主题建议用独立命名空间')
    name = manifest.get('name')
    if not isinstance(name, str) or not (1 <= len(name) <= 80) or not name.strip():
        err('manifest.name 必须是 1..80 字符的非空字符串')
    version = manifest.get('version')
    if not isinstance(version, str) or not (1 <= len(version) <= 40) or not version.strip():
        err('manifest.version 必须是 1..40 字符的非空字符串')
    elif not re.match(r'^[vV]?\d+(\.\d+){0,2}([-+].*)?$', version):
        warn(f'manifest.version 建议使用 semver（如 1.0.0），当前为 {version!r}')
    author = manifest.get('author')
    if not isinstance(author, str) or not (1 <= len(author.strip()) <= 80):
        err(f'manifest.author 必须是 1..80 字符的非空字符串（当前 {author!r}）')
    elif author.strip().lower() in FORBIDDEN_AUTHORS:
        err(f'manifest.author 不得使用 OrangeChat / OrangeChat Demo 等占位名（当前 {author!r}）')
    desc = manifest.get('description')
    if not isinstance(desc, str) or not desc.strip():
        err('manifest.description 必填（建议写清主题特色，≤500 字符）')
    elif len(desc) > 500:
        err(f'manifest.description 超过 500 字符（会被 App 置空）')
    lic = manifest.get('license')
    if not isinstance(lic, str) or not lic.strip():
        err('manifest.license 必填（写明主题配置/素材/字体许可，≤300 字符）')
    elif len(lic) > 300:
        err('manifest.license 超过 300 字符（会被 App 置空）')

    compat = manifest.get('compatibility')
    if compat is not None and not isinstance(compat, dict):
        err('compatibility 必须是对象')
    elif isinstance(compat, dict):
        lo = semver(compat.get('minAppVersion')) if compat.get('minAppVersion') is not None else None
        hi = semver(compat.get('maxAppVersion')) if compat.get('maxAppVersion') is not None else None
        for key in ('minAppVersion', 'maxAppVersion'):
            if compat.get(key) is not None and semver(compat[key]) is None:
                err(f'compatibility.{key} 不是合法版本号：{compat[key]!r}')
        if lo is not None and APP_VERSION < lo:
            err(f'compatibility.minAppVersion={compat["minAppVersion"]} 高于当前 2.2.11，将无法安装')
        if hi is not None and APP_VERSION > hi:
            err(f'compatibility.maxAppVersion={compat["maxAppVersion"]} 低于当前 2.2.11，将无法安装')

    declared: dict[str, dict] = {}
    resources = manifest.get('resources')
    if resources is None:
        resources = []
    if not isinstance(resources, list):
        err('manifest.resources 必须是数组')
        resources = []
    for idx, res in enumerate(resources):
        if not isinstance(res, dict):
            err(f'manifest.resources[{idx}] 不是对象')
            continue
        path = res.get('path')
        if not isinstance(path, str) or not is_allowed_resource(path):
            err(f'manifest.resources[{idx}].path 不在白名单内：{path!r}')
            continue
        if path in declared:
            err(f'manifest.resources 重复声明：{path}')
            continue
        if path not in data:
            err(f'manifest.resources 声明的文件不存在：{path}')
            continue
        declared[path] = res
        raw = data[path]
        if not isinstance(res.get('bytes'), int) or isinstance(res.get('bytes'), bool):
            err(f'resources[{path}].bytes 必填且必须为整数（标准要求声明字节数）')
        elif res['bytes'] != len(raw):
            err(f'resources[{path}].bytes 不符：声明 {res["bytes"]}，实际 {len(raw)}（请运行 rehash_resources.py）')
        sha = res.get('sha256')
        if not isinstance(sha, str) or not re.match(r'^[0-9a-f]{64}$', sha):
            err(f'resources[{path}].sha256 必填且须为 64 位小写十六进制（请运行 rehash_resources.py）')
        elif sha != hashlib.sha256(raw).hexdigest():
            err(f'resources[{path}].sha256 不匹配实际文件（请运行 rehash_resources.py）')

    preview = manifest.get('preview')
    if not isinstance(preview, str) or not preview.strip():
        err('manifest.preview 必填（发布交付标准要求提供预览图，如 preview.png）')
    else:
        if not preview.startswith('preview.') or preview.rsplit('.', 1)[-1].lower() not in IMAGE_EXT:
            err(f'manifest.preview 必须指向根目录的 preview.png/jpg/jpeg/webp/gif（当前 {preview!r}）')
        elif preview not in data:
            err(f'manifest.preview 指向的文件不存在：{preview}')
        else:
            if preview not in declared:
                err(f'manifest.preview 必须在 manifest.resources 中声明（path={preview}, role=preview）')
            else:
                role = declared[preview].get('role')
                if role != 'preview':
                    err(f'resources[{preview}].role 应为 preview（当前 {role!r}）')

    extra = sorted(set(data) - set(declared) - {'manifest.json', 'theme.json'})
    if extra:
        warn(f'以下文件未在 manifest.resources 声明（App 会忽略并给 warning，发布前应删除或声明）：{", ".join(extra)}')

    # ---------- theme.json 基础检查 ----------
    if 'id' in theme and theme.get('id') != tid:
        err(f'theme.json 的 id（{theme.get("id")!r}）与 manifest.json（{tid!r}）不一致')
    if 'name' in theme and (not isinstance(theme['name'], str) or len(theme['name']) > 80):
        warn('theme.json.name 超过 80 字符或不合法，将回退 manifest.name')
    if 'appearance' in theme and theme.get('appearance') not in ('auto', 'light', 'dark'):
        warn(f'theme.json.appearance 取值不合法（实际 {theme.get("appearance")!r}），App 将回退 auto')

    def check_asset_ref(label: str, ref, kind: str) -> None:
        if ref is None or ref == '':
            return
        if not isinstance(ref, str):
            err(f'{label} 必须是字符串路径')
            return
        ok = False
        if is_allowed_resource(ref) and ref in declared and ref in data:
            ok = True
        if not ok:
            err(f'{label} 引用了未声明/不存在/不允许的素材：{ref}')
            return
        ext = ref.rsplit('.', 1)[-1].lower() if '.' in ref else ''
        if kind == 'font':
            if ext not in FONT_EXT or not ref.startswith('fonts/'):
                err(f'{label} 必须是 fonts/ 下的 .ttf/.otf 字体文件：{ref}')
        else:
            if ext not in IMAGE_EXT:
                err(f'{label} 必须是图片（png/jpg/jpeg/webp/gif）：{ref}')

    typo = theme.get('typography')
    if isinstance(typo, dict):
        for key in ('mainFont', 'secondaryFont'):
            check_asset_ref(f'typography.{key}', typo.get(key), 'font')
        scale = typo.get('scale', 1)
        if not isinstance(scale, (int, float)) or isinstance(scale, bool) or not (0.5 <= float(scale) <= 2.0):
            warn(f'typography.scale 超出 0.5..2.0（当前 {scale!r}），App 将回退 1.0')
    elif typo is not None:
        warn('typography 应为对象')
    ill = theme.get('illustrations')
    if isinstance(ill, dict):
        for key in ('emptyState', 'emptyChat', 'emptySearch', 'loading'):
            check_asset_ref(f'illustrations.{key}', ill.get(key), 'image')
    elif ill is not None:
        warn('illustrations 应为对象')
    bg = theme.get('chatBackground')
    if isinstance(bg, dict):
        modes = [bg['light'], bg['dark']] if isinstance(bg.get('light'), dict) or isinstance(bg.get('dark'), dict) else [bg]
        for i, mode in enumerate(modes):
            if isinstance(mode, dict) and mode.get('image'):
                check_asset_ref(f'chatBackground[{"light/dark" if len(modes) > 1 else i}].image', mode.get('image'), 'image')
    elif bg is not None:
        warn('chatBackground 应为对象')
    if not theme.get('colors'):
        warn('theme.json 没有 colors：将全部使用内置默认配色，通常不等于你的设计')
    if not theme.get('bubbles'):
        warn('theme.json 没有 bubbles：气泡将使用内置默认样式')

    return report()


def report() -> int:
    if warnings:
        print(f'建议（{len(warnings)} 条，不阻断导入，但发布前应尽量清零）：')
        for w in warnings:
            print('  [WARN]', w)
    if errors:
        print(f'未通过（{len(errors)} 个阻断错误）：')
        for e in errors:
            print('  [FAIL]', e)
        return 1
    print('基础自检通过：未发现结构性/格式/资源哈希错误。')
    print('提醒：仍须在 WatermelonChat 2.2.11+ 真机导入，确认 0 warning 并完成预览/应用验收。')
    return 0


if __name__ == '__main__':
    sys.exit(main())
```

---

## 附录 B：`rehash_resources.py`（重算 bytes/sha256）

保存为 `rehash_resources.py`；用法：`python rehash_resources.py [主题目录]`（在主题目录运行时可不传参数）。

```python
#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""按实际文件重算主题目录中 manifest.resources 的 bytes 与 sha256。

用法（在主题工作目录，或把目录路径作为参数）:
    python rehash_resources.py
    python rehash_resources.py my-theme-folder

只更新 manifest.json 中已声明的 resources 的 bytes/sha256；如新增了素材文件，请先在
manifest.resources 里补充一条（path/type/role），再运行本脚本。若声明的文件不存在会报错退出。
"""
from __future__ import annotations

import hashlib
import json
import sys
from pathlib import Path


def main() -> int:
    root = Path(sys.argv[1] if len(sys.argv) > 1 else '.').resolve()
    manifest_path = root / 'manifest.json'
    if not manifest_path.is_file():
        print(f'找不到 {manifest_path}')
        return 2
    try:
        manifest = json.loads(manifest_path.read_text(encoding='utf-8'))
    except Exception as ex:  # noqa: BLE001
        print(f'manifest.json 不是合法 JSON: {ex}')
        return 2
    resources = manifest.get('resources')
    if not isinstance(resources, list):
        print('manifest.resources 不是数组')
        return 2

    changed = 0
    missing = []
    for res in resources:
        path = res.get('path') if isinstance(res, dict) else None
        if not isinstance(path, str) or not path:
            print('有一条 resources 缺少 path，已跳过')
            continue
        fp = root / path
        if not fp.is_file():
            missing.append(path)
            continue
        raw = fp.read_bytes()
        size = len(raw)
        sha = hashlib.sha256(raw).hexdigest()
        if res.get('bytes') != size:
            res['bytes'] = size
            changed += 1
        if res.get('sha256') != sha:
            res['sha256'] = sha
            changed += 1
    if missing:
        print('以下 resources 声明的文件不存在，未写入：')
        for p in missing:
            print('  -', p)
        return 1
    manifest_path.write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    print(f'已重算 {len(resources)} 个资源，更新 {changed} 个字段 → {manifest_path}')
    if changed == 0:
        print('（原本 bytes/sha256 已与实际文件一致）')
    return 0


if __name__ == '__main__':
    sys.exit(main())
```

---

## 附录 C：`pack_theme.py`（确定性打包）

保存为 `pack_theme.py`；用法：`python pack_theme.py 主题目录`；输出到主题目录上一级 `<slug>-<version>.zip`。

```python
#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""把主题工作目录打成 WatermelonChatTheme v2 ZIP（确定性打包，仅收录包内合法文件）。

用法:
    python pack_theme.py my-theme-folder

输出：在工作目录的上一级生成 <id最后一段>-<version>.zip。
说明：README.md、licenses/、previews/、源脚本/源图等文档类文件不会被打进 ZIP（这是正常的：
OFL 许可原文不能放进 ZIP，应随 ZIP 一起分发）。若工作目录中存在白名单之外、又不像文档的文件
（例如 fonts/x.txt、foo/bar.png），脚本会报错提示你移走它，避免带进坏文件。
"""
from __future__ import annotations

import hashlib
import json
import re
import sys
import zipfile
from pathlib import Path

SEG_RE = re.compile(r'^[A-Za-z0-9][A-Za-z0-9._-]{0,80}$')
IMAGE_EXT = {'png', 'jpg', 'jpeg', 'webp', 'gif'}
FONT_EXT = {'ttf', 'otf'}
IGNORE_TOP_DIRS = {'.git', '.idea', '.vscode', 'licenses', 'previews', '__MACOSX', 'node_modules'}
IGNORE_FILES = {'.DS_Store', 'Thumbs.db', '.gitignore', '.gitattributes'}


def is_allowed_file(path: str) -> bool:
    if path in ('manifest.json', 'theme.json'):
        return True
    segs = path.split('/')
    if len(segs) > 3 or any((not s or not SEG_RE.match(s)) for s in segs):
        return False
    ext = segs[-1].rsplit('.', 1)[-1].lower() if '.' in segs[-1] else ''
    top = segs[0]
    if len(segs) == 1:
        return top.startswith('preview.') and ext in IMAGE_EXT
    if top == 'fonts':
        return len(segs) == 2 and ext in FONT_EXT
    if top in ('backgrounds', 'illustrations', 'assets'):
        return (len(segs) == 2 or (len(segs) == 3 and top == 'assets')) and ext in IMAGE_EXT
    return False


def ignored(rel: Path) -> bool:
    parts = rel.parts
    if not parts:
        return True
    if parts[0] in IGNORE_TOP_DIRS:
        return True
    if any(p.startswith('.') for p in parts):
        return True
    name = parts[-1]
    if name in IGNORE_FILES:
        return True
    # 文档/脚本/许可/源图等非包内文件：README、LICENSE*、*.md、*.txt、*.py、*.sh、*.ps1
    if len(parts) == 1 and (name.lower().startswith(('readme', 'license', 'changelog')) or name.lower().endswith(('.md', '.txt', '.py', '.sh', '.ps1', '.bak'))):
        return True
    return False


def main() -> int:
    root = Path(sys.argv[1] if len(sys.argv) > 1 else '.').resolve()
    if not (root / 'manifest.json').is_file() or not (root / 'theme.json').is_file():
        print('工作目录根下必须同时有 manifest.json 与 theme.json')
        return 2
    try:
        manifest = json.loads((root / 'manifest.json').read_text(encoding='utf-8'))
        json.loads((root / 'theme.json').read_text(encoding='utf-8'))
    except Exception as ex:  # noqa: BLE001
        print(f'JSON 解析失败: {ex}')
        return 2
    tid = str(manifest.get('id', ''))
    version = str(manifest.get('version', ''))
    if not tid or not version:
        print('manifest 缺少 id 或 version')
        return 2
    slug = tid.split('.')[-1]

    all_files = sorted(p for p in root.rglob('*') if p.is_file())
    package_files: list[str] = []
    bad: list[str] = []
    skipped: list[str] = []
    for p in all_files:
        rel = p.relative_to(root)
        rel_posix = rel.as_posix()
        if ignored(rel):
            skipped.append(rel_posix)
            continue
        if not is_allowed_file(rel_posix):
            bad.append(rel_posix)
            continue
        package_files.append(rel_posix)
    if bad:
        print('以下文件不符合主题包白名单（未打包）；请移出工作目录或放进允许的目录/扩展名：')
        for b in bad:
            print('  -', b)
        return 1
    package_files.sort(key=lambda x: (x not in ('manifest.json', 'theme.json'), x))

    out = root.parent / f'{slug}-{version}.zip'
    with zipfile.ZipFile(out, 'w', zipfile.ZIP_DEFLATED, compresslevel=9) as zf:
        for rel in package_files:
            info = zipfile.ZipInfo(rel, date_time=(2026, 1, 1, 0, 0, 0))
            info.compress_type = zipfile.ZIP_DEFLATED
            info.external_attr = 0o644 << 16
            zf.writestr(info, (root / rel).read_bytes())
    raw = out.read_bytes()
    print(f'打包完成：{out}')
    print(f'大小 {len(raw)} 字节；SHA-256 {hashlib.sha256(raw).hexdigest()}')
    print(f'共 {len(package_files)} 个包内文件；忽略文档/许可/源文件 {len(skipped)} 个')
    if skipped:
        print('  （未打包，属正常，例如：' + ', '.join(skipped[:6]) + ('…' if len(skipped) > 6 else '') + '）')
    print('下一步：python check_theme.py ' + str(out))
    return 0


if __name__ == '__main__':
    sys.exit(main())
```
