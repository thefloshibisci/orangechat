# WatermelonChatTheme v2 演示主题包

适用于 WatermelonChat 2.2.11+（`manifest.compatibility`: `minAppVersion 2.2.0`, `maxAppVersion 2.99.99`）。
规范：[docs/ORANGE_THEME_SPEC.md](../../docs/ORANGE_THEME_SPEC.md) · 接口：[docs/ORANGE_THEME_NATIVE_API.md](../../docs/ORANGE_THEME_NATIVE_API.md) · **作者指南**：[docs/WATERMELONCHAT_THEME_AUTHORING_GUIDE.md](../../docs/WATERMELONCHAT_THEME_AUTHORING_GUIDE.md)

| 文件 | 主题 | 大小 | SHA-256 |
| --- | --- | ---: | --- |
| [sunset-citrus-1.0.0.zip](sunset-citrus-1.0.0.zip) | 落日橘光（完整示例） | 4,687,982 B | `a40a29041bbc8d6f61517fc2d99e18b6a5961b85e5d5fd168a0e14f408b486c7` |
| [mint-morning-1.0.0.zip](mint-morning-1.0.0.zip) | 薄荷晨露（无自定义字体轻量示例） | 156,510 B | `b6ffccf1398a57e7b7c538ff725fa92c742b746c3e02cb16fc5fd29b956e40ca` |

预览图：`previews/sunset-citrus-preview.png`、`previews/mint-morning-preview.png`（均与 ZIP 内 `preview.png` 相同）。

## 主题内容

### 落日橘光 · `com.watermelonchat.demo.sunset`（作者：深屿）

暖橘渐变聊天背景、圆润气泡、琥珀色思考链、暖色系代码高亮；完整覆盖全部 token 组：

- `colors`：36 个 Material 角色（浅/深两套完整色板）
- `extended`：17 项语义色（输入框/状态栏/卡片边框等）
- `bubbles`：用户/助手气泡（背景、文字、1dp 描边、阴影、20dp 圆角、不透明度）
- `reasoning`：思考链容器/文字/标题/边框/圆角
- `code` + `syntax`：代码块背景/头部/边框/文字 + 15 个语法色（浅/深各一套）
- `quote`、`toolCall`、`special`：引用块、工具状态色、特殊消息/互动卡片
- `chatBackground`：自绘 `backgrounds/sunset-light.jpg` / `sunset-dark.jpg`（720×1280，crop/bottom/遮罩）
- `typography`：主字体 **站酷小薇**（ZCOOL XiaoWei，6,313,808 B）+ 次字体 **站酷快乐体**（ZCOOL KuaiLe，1,514,968 B），`scale: 1.0`
- `illustrations`：自绘空状态插图 `empty-state.png`（480×300，睡觉的小太阳）+ 16 帧动态 `loading.gif`（96×96，环绕小太阳）
- `shapes`：12 / 18 / 26 dp

### 薄荷晨露 · `com.watermelonchat.demo.mint`（作者：馨馨）

薄荷绿配色、留白气泡、晨露渐变背景与叶片；**不携带自定义字体**（验证 `typography` 为可选项时默认字体回退）：

- `colors`（浅/深完整）、`extended`、`bubbles`、`reasoning`、`code`+`syntax`、`quote`、`toolCall`、`special`、`chatBackground`（自绘 `backgrounds/mint-light.jpg` / `mint-dark.jpg`）
- `illustrations`：自绘 `empty-state.png`（薄荷芽苗）+ `loading.gif`（旋转叶片）
- `shapes`：10 / 16 / 24 dp
- 无 `typography` → 使用原生默认字体（导入零 warning）

## 怎么用

1. **原生入口**：设置 → 显示设置 → 主题外观 → 自定义主题管理 →「WatermelonChat 主题包（新版 ZIP）」→「导入 ZIP 主题包」→ 选择 ZIP → 立即应用（或稍后）。
2. **主题管理插件**：先在 设置 → 插件管理 导入 `../theme-manager-plugin/theme-manager-1.1.0.zip` 并启用，再进「主题管理」→「导入 ZIP 主题」；导入后自动进入浅/深综合预览，点「应用此主题」才会切换当前主题。
3. 应用时会清理主题外观级单点覆盖（16 项，规范 §4），保留助手自定义背景图/头像框/抽屉背景/模糊/透明度/字号等个性化设置；「恢复默认主题」回到樱花预设 + 默认动态取色。
4. 主题包只含声明式 JSON 与图片/字体，不含可执行代码；文件类型与路径受白名单限制。

## 素材与字体许可

- **主题配置、聊天背景、预览海报、空状态插图、加载 GIF**：本项目（WatermelonChat）为演示主题原创自绘（Pillow 脚本生成，无外部图片素材）。随项目以 MIT 方式提供；`manifest.license` 已注明。
- **字体**：
  - ZCOOL XiaoWei（站酷小薇）— Copyright 2018 The ZCOOL XiaoWei Project Authors（https://github.com/googlefonts/zcool-xiaowei/）
  - ZCOOL KuaiLe（站酷快乐体）— Copyright 2018 The ZCOOL KuaiLe Project Authors（https://github.com/googlefonts/zcool-kuaile/）
  - 均来自 Google Fonts 仓库 `google/fonts`（`ofl/zcoolxiaowei/`、`ofl/zcoolkuaile/`），许可为 **SIL Open Font License, Version 1.1**。
  - 许可原文：[licenses/ZCOOLXiaoWei-OFL.txt](licenses/ZCOOLXiaoWei-OFL.txt)、[licenses/ZCOOLKuaiLe-OFL.txt](licenses/ZCOOLKuaiLe-OFL.txt)。
  - 说明：v2 主题包白名单只允许 `json/ttf/otf/png/jpg/jpeg/webp/gif`（防止夹带可执行/说明文件），因此 **OFL 原文不放进 ZIP 内**，而是随本目录（`licenses/`）与源码仓库 `tools/theme-assets/licenses/` 一同分发；`manifest.license` 与主题描述中已标注字体来源与 OFL 1.1。

## 重新生成

```bash
python tools/build_demo_theme_packages.py
# 需要 Pillow；字体与许可原文位于 tools/theme-assets/{fonts,licenses}/
# 输出（确定性 ZIP，可复现）：release/watermelonchat-themes/*.zip、licenses/、previews/
```

构建脚本会：用 Pillow 自绘背景/预览/插图/GIF → 计算每个资源的 `bytes`/`sha256` 写入 `manifest.resources` → 生成 `theme.json` → 以固定时间戳确定性打包 ZIP → 复制许可原文与预览图。相同源码重复运行得到逐字节相同的 ZIP。
