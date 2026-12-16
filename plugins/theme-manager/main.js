/*
 * 主题管理 · 插件入口
 *
 * 本插件不注册任何模型工具，也不发起网络请求；全部能力在 WebView 页面
 * ui/index.html 中通过 window.OrangeBridge.themes.*（原生主题管理器）完成。
 * 需要 manifest.permissions 中的 theme.manage，宿主原生层会再次校验。
 */
var THEME_MANAGER_PLUGIN = {
  id: 'com.watermelonchat.theme.manager',
  version: '1.1.0',
  entry: 'ui/index.html'
};

exports.THEME_MANAGER_PLUGIN = THEME_MANAGER_PLUGIN;
