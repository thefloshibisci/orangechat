# WorkBuddy 版技能包（`watermelonchat-theme-author`）

面向 **WorkBuddy / CodeBuddy 技能生态**的合规版本。和通用 Agent Skills 版功能相同（图片生成 / 模板定制 / 自检 / 重算 / 打包），但按 WorkBuddy 规范重新打包：

| 项目 | 通用版 | WorkBuddy 版（本包） |
| --- | --- | --- |
| 发布 ZIP | `release/watermelonchat-theme-author-skill-1.0.0.zip`（9,459,645 B） | **`release/watermelonchat-theme-author-workbuddy-1.0.0.zip`（351,779 B）** |
| ZIP 结构 | 顶层文件夹 `watermelonchat-theme-author/` | **根层直接**：`SKILL.md` + `scripts/` + `references/` + `assets/` |
| Frontmatter | `name` + `description`（通用 Agent Skills） | **8 个必填字段** + `examples_zh`/`examples_en` 各 3 条、单行流式 |
| 体积 | 9.46 MB（含字体 + 官方完整演示包） | **0.34 MB**（≤3 MB 限制；不含字体/完整演示包） |
| 外链 | 文档含仓库/下载链接 | **包内所有文本零外链**（WorkBuddy 市场上架规则） |
| 字体 | 内置站酷小薇 + 快乐体，默认打包 | 不内置；默认不打包字体（用 App 默认字体），可选 `--fonts-dir` 打包用户自备 OFL 字体 |
| 模板 | 两个官方演示 ZIP（含字体/无字体） | 两个**无字体模板目录**：`assets/templates/sunset-light/`（落日橘光·深屿，全 token + 背景/插图/预览）与 `mint-light/`（薄荷晨露·馨馨）；id 为占位 `com.watermelonchat.template.*`，发布前必须改 |

- SHA-256（WorkBuddy 版 ZIP）：`0dc9318ee7aa90ea374bee153351ea56d024b5ab9e220bae3967b8343a77d4d1`
- 源目录（仓库内，便于后续维护）：`.codebuddy/skills/watermelonchat-theme-author/`
- 构建/审计：`python tools/build_workbuddy_theme_author_skill.py`（`--check` 审计现有发布 ZIP）
  - 自动检查：根层 `SKILL.md`、8 个必填字段、`examples` ≤3、`display_name` ≤15、正文 ≥200、包 ≤3 MB、全包文本/二进制无 `http://`/`https://` 外链。

## Frontmatter（已写入 `SKILL.md`）

```yaml
name: watermelonchat-theme-author
display_name: 西瓜瓣美化包制作
display_name_en: WatermelonTheme
description: 制作、修改、校验和打包 WatermelonChat 美化包（WatermelonChatTheme v2 主题包，WatermelonChat 2.2.11+）……（139 字符，含触发词）
description_zh: 按 WatermelonChat 官方标准从图片或模板制作、校验、打包 v2 美化包；内置脚本与模板，可离线完成。
description_en: Create, validate, and package WatermelonChatTheme v2 beautification packs from images or templates, offline-ready with bundled scripts.
examples_zh: ["…", "…", "…"]   # 3 条，单行
examples_en: ["…", "…", "…"]   # 3 条，单行
version: 1.0.0
author: 深屿
```

> WorkBuddy 开放平台的校验以平台实际报错为准；若要求补充 `allowed-tools`、图标或其它字段，按平台提示在 `SKILL.md` 补充并重新跑构建脚本审计。

## 安装 / 上传

1. **WorkBuddy 桌面（本机）**：解压到用户技能目录 `~/.workbuddy/skills/watermelonchat-theme-author/`（Windows：`C:\Users\<你>\.workbuddy\skills\`），或通过 WorkBuddy 的「上传技能 / 导入技能」选择本 ZIP。本次已在本机 `C:\Users\Administrator\.workbuddy\skills\watermelonchat-theme-author\` 安装一份。
2. **WorkBuddy Code / CodeBuddy（项目级）**：解压到项目 `.codebuddy/skills/watermelonchat-theme-author/`（本仓库已经带源目录）。
3. **WorkBuddy 开放平台/技能市场**：上传 `watermelonchat-theme-author-workbuddy-1.0.0.zip`（**不要改根层结构、不要加 README/外链**）。若平台要求唯一 `name` 被占用，需改名并同步内部引用后重新审计。
4. **其他 Agent Skills 前端**：本 `SKILL.md` 正文也可用；若要带字体/完整演示包的离线版，用通用版 ZIP。

## 使用差异（重要）

- 图片生成默认**不打包字体**；需要站酷字体时：`--fonts-dir "<含两套站酷 ttf 的目录>"`（字体可从 WatermelonChat 仓库 `tools/theme-assets/fonts/` 获取；OFL 1.1）。**打包字体后，许可原文要随发布目录 `licenses/`，不能放进主题 ZIP。**
- 预览海报：脚本自动找系统中文字体（Windows 微软雅黑/黑体/宋体等；macOS PingFang 等；Linux Noto/文泉驿等）；找不到时可用 `--preview-font` 指定。
- 模板是**目录**，不是 ZIP：复制 `assets/templates/sunset-light/` 或 `mint-light/` 到工作区再改；**模板 id `com.watermelonchat.template.*` 是占位，交付前必须换掉**。
- 完整规则/字段/验收见技能包内 `references/quick-reference.md` 与 `references/workbuddy-guide.md`；操作入口是根层 `SKILL.md`。

## 验证记录（本次构建）

- 构建审计通过：根层 `SKILL.md`；8 字段齐全；examples zh/en 各 3；`display_name` 8 字；`display_name_en` 15 字符；包 351,779 B；23 个文件；全包（文本+二进制）无 `http://`/`https://`；SHA 见上。
- 用 PyYAML 解析 frontmatter：字段类型/长度/示例数量正确。
- 干净解压后实测：`build_theme_from_image.py`（mint 双背景、无字体）生成 → `check_theme.py` 通过（36 色、无演示残留）；带 `--fonts-dir` 生成 → 通过；复制 `sunset-light` 模板 → 改 id/name → `rehash → pack → check` 通过。
- 未做：没有在 WorkBuddy 客户端里实际点「上传技能」验证（本机已按 `~/.workbuddy/skills` 安装；平台校验以官方为准）；主题成品仍需按指南在 WatermelonChat 2.2.11+ 真机验收。
- **QQ 发送**：见 `release/qq/README.md`（QQ 可能拦截带脚本/嵌套压缩包的 ZIP；用 `.zip.txt` 副本或链接）。
