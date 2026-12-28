# 最小模板（仅作起点）

`minimal-manifest.json` + `minimal-theme.json` 是最小可导入结构，**不是合格的发布交付包**：

- 没有 `preview.png`（交付标准要求必须有并在 `manifest.resources` 声明）；
- 只写了少量 `colors` 角色，其余会回退内置默认（容易配色不一致）；
- 没有自定义背景/字体/插图。

正式制作请二选一：

1. **图片快速路线**：用 `scripts/build_theme_from_image.py`（会自动生成 preview、背景、字体与完整 36 色/全 token）。
2. **完整定制路线**：解压 `assets/demo/sunset-citrus-1.0.0.zip` 或 `mint-morning-1.0.0.zip` 作为模板（含完整 token、preview、字体/插图示例）。

使用最小模板时：复制到工作目录 → 把 `id`/`name` 改成你的主题（两处 id 要一致）→ 添加 preview 与资源声明 → 按 `references/authoring-guide.md` §4 补全 token → 用 `scripts/rehash_resources.py`、`scripts/pack_theme.py`、`scripts/check_theme.py` 校验。
