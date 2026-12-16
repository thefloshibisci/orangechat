# WatermelonChat 美化包制作技能（Agent Skill）

> `watermelonchat-theme-author` · v1.0.0 · 2026-12-16
> 让任意支持 Agent Skills / 文件与代码工具的 AI 前端，都能独立制作 **WatermelonChatTheme v2** 美化包（WatermelonChat 2.2.11+）。

这是一个**自包含的 Agent Skill 包**：一个 `SKILL.md` + 参考文档 + 可直接运行的 Python 脚本 + 官方演示模板/基底 token/字体/许可。**不需要克隆 WatermelonChat 仓库、不需要联网**即可生成、校验、打包一个合规的主题 ZIP。

## 1. 包里有什么

```text
watermelonchat-theme-author/
├── SKILL.md                       # 技能入口（给 AI 读的操作手册 + 硬规则 + 工作流）
├── README.md                      # 本文件：安装、使用、测试记录、许可
├── references/
│   ├── quick-reference.md         # 速查表：硬规则/字段/命令/验收/排错（优先读）
│   └── authoring-guide.md         # 完整作者指南（人读/细节：标准、字段手册、教程、验收、限制、模板）
├── scripts/
│   ├── build_theme_from_image.py  # 图片 → 主题 ZIP（需 Pillow；自包含）
│   ├── check_theme.py             # 交付前基础自检（仅标准库）
│   ├── rehash_resources.py        # 重算 manifest.resources 的 bytes/sha256
│   └── pack_theme.py              # 确定性打包（只收包内白名单文件）
└── assets/
    ├── demo/
    │   ├── sunset-citrus-1.0.0.zip    # 官方完整示例（深屿；全 token/字体/背景/插图）
    │   └── mint-morning-1.0.0.zip     # 官方轻量示例（馨馨；无字体）
    ├── base/
    │   ├── sunset.json             # 图片生成器用的完整 token 基底（来自官方演示）
    │   └── mint.json
    ├── fonts/                      # 站酷小薇 + 站酷快乐体（SIL OFL 1.1）
    ├── licenses/                   # 两套 OFL 许可原文 + 素材说明
    └── templates/                  # 最小 manifest/theme 起点（不是合格交付包）
```

## 2. 安装 / 在别的前端里使用

### 方式 A：支持 Agent Skills（`SKILL.md`）的前端

把**整个 `watermelonchat-theme-author/` 文件夹**（或解压技能 ZIP 得到的同名目录）放入该前端的 skills 目录，重启/刷新后即可在对话中用自然语言触发（例如"用 watermelonchat-theme-author 帮我做一个薄荷色美化包"）。

常见放置位置（以对应前端当前版本文档为准）：

| 前端 | 建议位置 |
| --- | --- |
| Claude Code（项目级 / 个人级） | `<repo>/.claude/skills/watermelonchat-theme-author/` 或 `~/.claude/skills/watermelonchat-theme-author/` |
| Codex / 支持 `.agents/skills` 的前端 | `<repo>/.agents/skills/watermelonchat-theme-author/` 或 `~/.agents/skills/watermelonchat-theme-author/` |
| DeepSeek Harness（DSH） | `~/.dsh/skills/watermelonchat-theme-author/`（Windows：`C:\Users\<你>\.dsh\skills\`） |
| 其他支持 Agent Skills 的前端 | 按该前端规定的 skills 目录放置整个文件夹；若支持"导入技能/ZIP"直接导入发布 ZIP |
| 只支持"自定义指令/系统提示"的前端（如部分聊天客户端） | 见方式 B |

安装命令示例（把 ZIP 解压到 skills 目录；ZIP 顶层已包含 `watermelonchat-theme-author/`）：

```bash
unzip watermelonchat-theme-author-skill-1.0.0.zip -d ~/.claude/skills/
# 或：unzip ... -d ~/.agents/skills/
```

> 若前端运行在容器/远程环境，注意让工作目录可写，并确保它能调用 `python`（图片生成需要 Pillow）。

### 方式 B：不支持 Skills、但支持系统提示 + 文件/代码工具的前端

1. 新建助手/会话，把 `SKILL.md` **全文**粘入系统提示/自定义指令（或作为主要知识文件）。
2. 把 `references/`、`scripts/`、`assets/` 解压到一个工作目录，并在对话里告诉 AI 该目录路径（或一起上传为项目文件）。
3. 让 AI 按 `SKILL.md` 的路线 A/B 执行；若它不能执行代码，你就在本机运行它给出的 `python scripts/...` 命令。

### 方式 C：没有代码执行能力的前端（纯聊天）

仍然可以使用 `references/authoring-guide.md` 与 `assets/templates/` 让模型帮你设计 `manifest.json` / `theme.json` / 配色文案，但**哈希、ZIP 打包、自检必须由你在能运行 Python 的电脑上完成**：

```bash
# 在解压后的主题工作目录旁放着本技能的 scripts/
python rehash_resources.py my-theme
python pack_theme.py my-theme
python check_theme.py seasalt-1.0.0.zip
```

模型在无工具环境中不能算真实哈希/不能做真机验收——技能里已明确要求它不要编造。

### 方式 D：在另一台电脑/另一个聊天里直接复制使用

把 `watermelonchat-theme-author/` 目录或发布 ZIP 发过去即可；全部脚本、模板、字体、许可都在其中。路线 A 只需安装 Pillow（`python -m pip install pillow`）；`check/rehash/pack` 不需任何第三方包。

## 3. 快速使用示例

装好技能后，在支持它的前端里直接说：

- "用 watermelonchat-theme-author 帮我做一个 **薄荷海盐** 主题，浅色用 `D:/pics/day.jpg`、深色用 `D:/pics/night.jpg`，作者深屿。"
- "把官方 sunset 模板改成 **海盐汽水**：id `com.shenyu.theme.seasalt`，主色换成 `#2F9E8F`，保留字体，更新背景，重新打包并自检。"
- "帮我检查这个主题 ZIP 为什么导入有 warning：`.../xxx.zip`，修好再打包。"

AI 会按 `SKILL.md` 的路线执行（图片生成 / 完整定制 / 检查修复），交付真实 ZIP + 预览 + 校验结果，并说明哪些真机验收需你完成。

## 4. 已做的验证（技能内置脚本与产物）

本技能 v1.0.0 打包前已在本地实际执行：

- `build_theme_from_image.py`（自包含版）：
  - mint 基底 + 双背景 + 字体 → 生成 `com.shenyu.theme.seasalt`（`author: 深屿`），`check_theme.py` 通过；含 36 色（含 `surfaceTint`）、背景/字体/preview、无演示残留；
  - sunset 基底 + 单背景 + `--no-fonts` + `author: 馨馨` → 通过自检（无字体资源）。
- `check_theme.py` 对官方两个演示包：结构/哈希通过（仅 "官方演示命名空间" 提示，符合预期）。
- `pack_theme.py` 重打官方 sunset 演示工作目录 → 与原 ZIP 逐字节相同（SHA-256 `a40a2904…`），证明打包确定性；`rehash_resources.py` 正常重算。
- 反例测试：旧 format、非法作者、资源哈希不符、套一层目录、未声明文件等都能按预期被自检脚本/指南指出。
- **未做**：技能脚本本身没有在"别的前端"逐一安装测试（各前端 Skills 支持与路径以其官方文档为准）；真机导入/应用验收也需使用者按指南 §8 在 WatermelonChat 2.2.11+ 上完成（本次技能构建未重新做真机安装；R5 主题系统的真机验证见仓库验收记录 §11）。

## 5. 设计边界

- 本技能只做 **WatermelonChatTheme v2 主题包**（`watermelonchat-theme` / schemaVersion 2，WatermelonChat 2.2.11+）；不做 v1 JSON 主题包、不做插件、不做/修改 APK。
- 新包 `author` 按团队标准只写 **深屿** 或 **馨馨**；`id` 不得含 `orangechat`、不得用 `watermelonchat.default` 或 `com.watermelonchat.demo.*`。
- 素材版权与字体许可由制作者负责；随包自带 OFL 字体仅可用于符合 OFL 的分发（原文见 `assets/licenses/`），不要打包进主题 ZIP 的 `licenses/`（ZIP 不允许 txt，应随 ZIP 放在发布目录）。
- 原生接入限制（`emptyChat/emptySearch` 不显示、`special` 部分接入、`inputBorder` 仅部分材质、Android 15+ 状态栏忽略等）以 `references/authoring-guide.md` §10 为准；不要承诺未接入效果。

## 6. 许可与致谢

- 技能脚本与文档：随 WatermelonChat 主题项目提供，供制作/校验美化包使用（MIT 风格；见仓库 LICENSE）。
- 官方演示主题：配置/自绘素材为 MIT；站酷小薇（ZCOOL XiaoWei）与站酷快乐体（ZCOOL KuaiLe）字体为 **SIL Open Font License 1.1**，许可原文见 `assets/licenses/`。
- 演示包模板来源：WatermelonChat `release/watermelonchat-themes/`（`sunset-citrus-1.0.0.zip`、`mint-morning-1.0.0.zip`）；完整规范与真机记录见仓库 `docs/ORANGE_THEME_SPEC.md` 与 `docs/ORANGE_THEME_STAGE2_ACCEPTANCE.md`。
