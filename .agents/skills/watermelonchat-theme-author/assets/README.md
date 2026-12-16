# 内置资源与许可

本目录内的素材随 `watermelonchat-theme-author` 技能一起分发，便于离线制作主题。

| 路径 | 内容 | 来源 / 许可 |
| --- | --- | --- |
| `demo/sunset-citrus-1.0.0.zip` | 官方完整演示主题（落日橘光，作者深屿；含站酷字体、背景、自绘插图/加载 GIF、全 token） | WatermelonChat `release/watermelonchat-themes/`；主题配置与自绘素材 MIT；字体 SIL OFL 1.1（`licenses/`） |
| `demo/mint-morning-1.0.0.zip` | 官方轻量演示主题（薄荷晨露，作者馨馨；无自定义字体） | 同上（不含字体） |
| `base/sunset.json` / `base/mint.json` | 从官方演示包 `theme.json` 提取的 token 基底（图片生成器使用） | 同上 |
| `fonts/ZCOOLXiaoWei-Regular.ttf` | 站酷小薇 Regular（主字体示例） | Copyright 2018 The ZCOOL XiaoWei Project Authors；SIL Open Font License 1.1，原文 `licenses/ZCOOLXiaoWei-OFL.txt` |
| `fonts/ZCOOLKuaiLe-Regular.ttf` | 站酷快乐体 Regular（次字体示例） | Copyright 2018 The ZCOOL KuaiLe Project Authors；SIL Open Font License 1.1，原文 `licenses/ZCOOLKuaiLe-OFL.txt` |
| `templates/` | 最小 manifest/theme 起点 | 仅作起点，不是合格交付包；见 `templates/README.md` |

**使用注意**

- 通过路线 A 生成的主题默认会把两套 OFL 字体打进 ZIP；字体许可原文**不要放进 ZIP**（ZIP 白名单不允许 `.txt`），应随你的发布目录放在 `licenses/` 中，并在发布 README 注明。
- 官方演示包里的插图/加载 GIF 只属于官方示例素材；自定义主题请自己创作或另行取得授权，不要直接拿演示插图冒充自己的原创。复用官方组合时请保留 MIT/OFL 归属说明。
- 用别人的图片/字体/角色形象前先确认授权；本技能不授予任何第三方素材的额外权利。
