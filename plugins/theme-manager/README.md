# 主题管理（WatermelonChat 插件）

给 `WatermelonChatTheme.zip`（v2 原生主题包）用的管理界面：

- 列出已安装主题（预览图、名称、作者、版本、简介、当前使用标记、配置提示数）；
- 导入 ZIP：原生 SAF 选择 → 安全校验/解压/兼容性检查 → 进度与成功/失败/警告提示；
- 综合预览：浅色/深色两套 token 的聊天 mock（用户/AI 气泡、思考链、工具调用、代码块、引用、特殊消息、聊天背景、主/次字体、空状态/加载插图），**预览不改当前生效主题**；
- 应用（确认后清理主题外观级单点覆盖，助手个性化设置保留）、删除（当前主题先回退默认）、恢复默认主题、刷新。

## 权限与安全

- manifest 只声明 `permissions: ["theme.manage"]`，`allowedHosts: []`；
- 插件不直接读写文件系统：所有操作走 `window.OrangeBridge.themes.*` → 宿主 `ThemeWebBridge` → `OrangeThemeManager`；
- 导入/预览 ZIP 由宿主用系统文件选择器（SAF）拿 Uri，插件无法指定任意路径；
- 主题素材通过 `https://theme.invalid/...` 的宿主受信拦截 URL 只读提供（仅 `theme.manage` 插件页可访问）；
- `main.js` 不注册模型工具、不发起网络请求。

## 构建

```bash
python tools/build_theme_manager_plugin.py            # 生成并校验 ZIP
python tools/build_theme_manager_plugin.py --check    # 只校验已生成 ZIP
```

输出：`release/theme-manager-plugin/theme-manager-1.1.0.zip`（确定性打包，可复现）。

> 1.1.0：品牌更名 WatermelonChat，插件 id 改为 `com.watermelonchat.theme.manager`、作者 深屿；其余功能与 1.0.2 相同。旧插件 `com.orangechat.theme.manager` 不会自动升级，请导入本包并卸载旧插件。
>
> 1.0.2：安全审查修复——取消选择 ZIP 后立即隐藏进度条；仅预览 ZIP / 导入 / 应用加并发保护；应用失败/进行中的提示显示在预览浮层内（不再被遮罩挡住）；`scale: inside` 映射为 contain；预览展示 emptyChat/emptySearch 插图；移除不存在的 `reasoning.bgOpacity` 读取。
>
> 1.0.1：修复真机 WebView 中 `[hidden]` 被 `.tm-overlay { display:flex }` 覆盖，导致预览层与确认弹窗从进入页面起就显示且点「取消/确定」关不掉的问题（R2，见 `docs/ORANGE_THEME_STAGE2_ACCEPTANCE.md` §8）。同 id 再次导入即更新，授权与数据保留。

在「设置 → 插件管理」导入该 ZIP，启用后进入详情页的「主题管理」页面；或在「设置 → 主题」里点「打开主题管理」。
