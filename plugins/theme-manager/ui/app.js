/* 主题管理插件 · 前端逻辑（纯展示与调用原生主题接口，不直接读写任何主题存储） */
(function () {
  'use strict';

  var THEME_ASSET_PREFIX = 'https://theme.invalid/';

  var state = {
    themes: [],
    activeId: null,
    activeWarning: null,
    preview: null,
    previewCanApply: false,
    previewMode: 'light',
    busy: false,
    applying: false,
    initialized: false
  };

  function $(id) { return document.getElementById(id); }

  function el(tag, className, text) {
    var node = document.createElement(tag);
    if (className) node.className = className;
    if (text !== undefined && text !== null) node.textContent = text;
    return node;
  }

  function esc(value) {
    return String(value === undefined || value === null ? '' : value)
      .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;').replace(/'/g, '&#39;');
  }

  /* ---------- 颜色工具：原生输出 #AARRGGBB ---------- */
  function parseHex(hex) {
    if (!hex || typeof hex !== 'string') return null;
    var h = hex.replace('#', '').trim();
    if (h.length === 8) {
      return { a: parseInt(h.slice(0, 2), 16) / 255, r: parseInt(h.slice(2, 4), 16), g: parseInt(h.slice(4, 6), 16), b: parseInt(h.slice(6, 8), 16) };
    }
    if (h.length === 6) {
      return { a: 1, r: parseInt(h.slice(0, 2), 16), g: parseInt(h.slice(2, 4), 16), b: parseInt(h.slice(4, 6), 16) };
    }
    return null;
  }

  function cssColor(hex, extraAlpha) {
    var c = parseHex(hex);
    if (!c) return 'transparent';
    var a = Math.max(0, Math.min(1, c.a * (extraAlpha === undefined ? 1 : extraAlpha)));
    return 'rgba(' + c.r + ',' + c.g + ',' + c.b + ',' + a.toFixed(4) + ')';
  }

  function mix(hex, alpha) { return cssColor(hex, alpha); }

  function px(v, fallback) {
    return (typeof v === 'number' && isFinite(v) ? v : fallback) + 'px';
  }

  function assetUrl(base, rel) {
    if (!rel) return null;
    if (/^https?:\/\//i.test(rel) || rel.indexOf('data:') === 0) return rel;
    return base + String(rel).split('/').map(encodeURIComponent).join('/');
  }

  /* ---------- 原生桥接 ---------- */
  function themesBridge() {
    if (!window.OrangeBridge || !window.OrangeBridge.themes) {
      throw new Error('当前宿主未提供主题管理接口（需要包含 WatermelonChatTheme v2 支持的西瓜瓣版本）');
    }
    return window.OrangeBridge.themes;
  }

  function callBridge(method, args) {
    var bridge = themesBridge();
    if (typeof bridge[method] !== 'function') {
      return Promise.reject(new Error('宿主缺少主题接口：' + method));
    }
    return Promise.resolve(bridge[method].apply(bridge, args || []));
  }

  /* ---------- 进度 ---------- */
  var PROGRESS_TEXT = {
    validating: '正在校验主题包（格式、版本兼容性、安全和体积检查）…',
    importing: '正在导入主题包到隔离目录…',
    extracting: '正在解压并解析主题配置与素材…',
    installing: '正在写入隔离目录并原子替换…',
    completed: '安装完成',
    ready: '主题包校验通过，正在生成预览…'
  };

  window.__orangeThemeProgress = function (stage) {
    if (!stage) { hideProgress(); return; }
    showProgress(PROGRESS_TEXT[stage] || ('正在处理：' + stage));
  };

  function showProgress(text) {
    $('progressText').textContent = text;
    $('progress').hidden = false;
  }
  function hideProgress() { $('progress').hidden = true; }

  /* ---------- 通知 ---------- */
  var noticeTimer = null;
  function showNotice(kind, text, warnings) {
    var node = $('notice');
    node.className = 'tm-notice is-' + kind;
    node.innerHTML = esc(text || '');
    if (warnings && warnings.length) {
      var ul = document.createElement('ul');
      warnings.forEach(function (w) { ul.appendChild(el('li', '', w)); });
      node.appendChild(ul);
    }
    node.hidden = false;
    if (noticeTimer) clearTimeout(noticeTimer);
    if (kind === 'success' || kind === 'info') {
      noticeTimer = setTimeout(function () { if (!node.hidden) node.hidden = true; }, 9000);
    }
  }
  function clearNotice() { $('notice').hidden = true; }

  /* ---------- 列表 ---------- */
  function loadThemes() {
    return callBridge('list').then(function (res) {
      if (!res || !res.ok) throw new Error((res && res.message) || '读取主题列表失败');
      state.themes = res.themes || [];
      state.activeId = res.activeId || null;
      state.activeWarning = res.activeWarning || null;
      renderActive();
      renderList();
    });
  }

  function renderActive() {
    var card = $('activeCard');
    var active = state.themes.filter(function (t) { return t.active; })[0];
    if (!active) {
      card.hidden = true;
      if (state.activeWarning) showNotice('warn', state.activeWarning);
      return;
    }
    card.hidden = false;
    $('activeName').textContent = active.name + (active.version ? ' · v' + active.version : '');
    $('activeMeta').textContent = (active.author ? '作者：' + active.author + ' · ' : '') + '主题 id：' + active.id;
  }

  function previewUrlFor(theme) {
    if (!theme || !theme.previewFileName) return null;
    return THEME_ASSET_PREFIX + 'installed/' + encodeURIComponent(theme.id) + '/' +
      String(theme.previewFileName).split('/').map(encodeURIComponent).join('/');
  }

  function renderList() {
    var list = $('themeList');
    list.innerHTML = '';
    var themes = state.themes || [];
    $('count').textContent = themes.length ? '共 ' + themes.length + ' 个' : '';
    $('emptyList').hidden = themes.length > 0;
    themes.forEach(function (theme) {
      var card = el('article', 'tm-theme-card' + (theme.active ? ' is-active' : ''));

      var thumb = el('div', 'tm-thumb');
      var url = previewUrlFor(theme);
      if (url) {
        var img = document.createElement('img');
        img.alt = '';
        img.src = url;
        img.onerror = function () { img.remove(); thumb.textContent = '🎨'; };
        thumb.appendChild(img);
      } else {
        thumb.textContent = '🎨';
      }
      card.appendChild(thumb);

      var main = el('div', 'tm-theme-main');
      var titleRow = el('div', 'tm-theme-title-row');
      titleRow.appendChild(el('h3', 'tm-theme-name', theme.name || theme.id));
      if (theme.active) titleRow.appendChild(el('span', 'tm-badge is-active', '当前使用'));
      if (theme.warningCount > 0) titleRow.appendChild(el('span', 'tm-badge is-warn', theme.warningCount + ' 条提示'));
      main.appendChild(titleRow);

      var meta = [];
      if (theme.author) meta.push('作者 ' + theme.author);
      if (theme.version) meta.push('v' + theme.version);
      meta.push('id ' + theme.id);
      main.appendChild(el('p', 'tm-theme-meta', meta.join(' · ')));

      if (theme.description) main.appendChild(el('p', 'tm-theme-desc', theme.description));

      var actions = el('div', 'tm-theme-actions');
      var btnPreview = el('button', 'tm-btn tm-btn-small tm-btn-soft', '预览');
      btnPreview.type = 'button';
      btnPreview.addEventListener('click', function () { previewInstalled(theme.id); });
      actions.appendChild(btnPreview);

      var btnApply = el('button', 'tm-btn tm-btn-small tm-btn-primary', theme.active ? '重新应用' : '应用');
      btnApply.type = 'button';
      btnApply.addEventListener('click', function () { askApply(theme.id, theme.name || theme.id); });
      actions.appendChild(btnApply);

      var btnDelete = el('button', 'tm-btn tm-btn-small tm-btn-danger', '删除');
      btnDelete.type = 'button';
      btnDelete.addEventListener('click', function () { askDelete(theme); });
      actions.appendChild(btnDelete);

      main.appendChild(actions);
      card.appendChild(main);
      list.appendChild(card);
    });
  }

  /* ---------- 预览 ---------- */
  function previewInstalled(id) {
    showProgress('正在读取主题并生成预览…');
    callBridge('preview', [id]).then(function (res) {
      hideProgress();
      if (!res || !res.ok) { showNotice('error', (res && res.message) || '读取主题预览失败'); return; }
      openPreview(res.preview, true, 'installed');
    }).catch(function (e) {
      hideProgress();
      showNotice('error', e.message || String(e));
    });
  }

  function previewZip() {
    if (state.busy) return;
    state.busy = true;
    clearNotice();
    showProgress('请选择要预览的 WatermelonChatTheme.zip（不会安装）…');
    callBridge('previewZip').then(function (res) {
      state.busy = false;
      hideProgress();
      if (!res || !res.ok) {
        if (res && res.code === 'cancelled') { showNotice('info', res.message || '已取消选择 ZIP'); return; }
        showNotice('error', (res && res.message) || 'ZIP 预览失败');
        return;
      }
      openPreview(res.preview, false, 'zip');
    }).catch(function (e) {
      state.busy = false;
      hideProgress();
      showNotice('error', e.message || String(e));
    });
  }

  function injectFontFaces(model) {
    var style = document.getElementById('tm-font-style');
    if (!style) {
      style = document.createElement('style');
      style.id = 'tm-font-style';
      document.head.appendChild(style);
    }
    var css = '';
    if (model.assets && model.assets.mainFont) {
      css += "@font-face{font-family:'OCThemeMain';src:url('" + model.assets.mainFont + "');font-display:swap;}";
    }
    if (model.assets && model.assets.secondaryFont) {
      css += "@font-face{font-family:'OCThemeSecondary';src:url('" + model.assets.secondaryFont + "');font-display:swap;}";
    }
    style.textContent = css;
    $('pvChat').style.fontFamily = (model.assets && model.assets.mainFont)
      ? "'OCThemeMain', " + "'Noto Sans SC', 'PingFang SC', sans-serif"
      : "'Noto Sans SC', 'PingFang SC', 'Microsoft YaHei', sans-serif";
  }

  function openPreview(preview, canApply, source) {
    state.preview = preview;
    state.previewCanApply = !!canApply && source === 'installed';
    state.previewMode = 'light';
    $('pvName').textContent = preview.name || preview.id;
    $('pvMeta').textContent = [preview.author ? '作者 ' + preview.author : '', preview.version ? 'v' + preview.version : '', preview.compatibilityMessage || '']
      .filter(Boolean).join(' · ');

    var notice = $('pvNotice');
    var parts = [];
    if (preview.description) parts.push(preview.description);
    if (!canApply) parts.push('这是「仅预览」的 ZIP：还没有安装，应用前请先点「导入 ZIP 主题」。');
    notice.textContent = parts.join('\n');
    notice.hidden = !parts.length;
    if (preview.warnings && preview.warnings.length) {
      notice.hidden = false;
      notice.className = 'tm-notice is-warn';
      notice.innerHTML = esc((parts.length ? parts.join('\n') + '\n' : '') + '配置提示（' + preview.warnings.length + ' 条，已回退默认）：');
      var ul = document.createElement('ul');
      preview.warnings.slice(0, 8).forEach(function (w) { ul.appendChild(el('li', '', w)); });
      if (preview.warnings.length > 8) ul.appendChild(el('li', '', '… 其余 ' + (preview.warnings.length - 8) + ' 条'));
      notice.appendChild(ul);
    } else {
      notice.className = 'tm-notice is-info';
    }

    $('pvApply').hidden = !state.previewCanApply;
    $('pvApply').textContent = '应用此主题';
    $('pvCancel').textContent = state.previewCanApply ? '返回列表' : '关闭预览';
    injectFontFaces(preview);
    // 用 setPreviewMode 而不是直接 renderMock：重置浅/深按钮的选中态（上次预览可能停在深色）。
    setPreviewMode('light');
    $('previewOverlay').hidden = false;
  }

  function closePreview() {
    $('previewOverlay').hidden = true;
    state.preview = null;
    state.previewCanApply = false;
  }

  function setPreviewMode(mode) {
    state.previewMode = mode === 'dark' ? 'dark' : 'light';
    $('pvModeLight').className = state.previewMode === 'light' ? 'is-on' : '';
    $('pvModeDark').className = state.previewMode === 'dark' ? 'is-on' : '';
    renderMock();
  }

  function renderMock() {
    var model = state.preview;
    if (!model) return;
    var modeName = state.previewMode;
    var cfg = model[modeName] || model.light;
    if (!cfg) return;
    var scheme = cfg.scheme || {};
    var ext = cfg.extended || {};
    var bubbles = cfg.bubbles || {};
    var userB = bubbles.user || {};
    var aiB = bubbles.assistant || {};
    var reasoning = cfg.reasoning || {};
    var code = cfg.code || {};
    var syntax = code.syntax || {};
    var quote = cfg.quote || {};
    var tool = cfg.toolCall || {};
    var special = cfg.special || {};
    var bg = cfg.chatBackground || {};
    var assets = model.assets || {};

    var chat = $('pvChat');
    chat.style.background = cssColor(scheme.background || '#FFF7F5');
    chat.style.color = cssColor(ext.textPrimary || scheme.onSurface || '#2a2622');

    var bgLayer = $('pvBg');
    bgLayer.style.background = 'none';
    bgLayer.style.backgroundColor = bg.color ? cssColor(bg.color) : 'transparent';
    bgLayer.style.opacity = '1';
    bgLayer.style.filter = 'none';
    var bgImage = bg.image ? assetUrl(model.assetBase, bg.image) : null;
    if (bgImage) {
      bgLayer.style.backgroundImage = 'url("' + bgImage + '")';
      bgLayer.style.backgroundSize = bg.scale === 'fit' ? 'contain'
      : (bg.scale === 'inside' ? 'contain'
        : (bg.scale === 'fill' ? '100% 100%' : (bg.scale === 'none' ? 'auto' : 'cover')));
      bgLayer.style.backgroundPosition = alignToCss(bg.alignment);
      bgLayer.style.opacity = String(typeof bg.opacity === 'number' ? bg.opacity : 1);
      if (bg.blurRadiusDp && window.CSS && CSS.supports && CSS.supports('filter', 'blur(2px)')) {
        bgLayer.style.filter = 'blur(' + bg.blurRadiusDp + 'px)';
      }
    }
    var overlay = $('pvBgOverlay');
    overlay.style.background = bg.overlayColor ? cssColor(bg.overlayColor) : 'transparent';

    $('pvTopTitle').style.color = cssColor(ext.textPrimary || scheme.onSurface);
    $('pvTopSub').style.color = cssColor(ext.timestampText || ext.textSecondary);
    $('pvTopTitle').style.fontFamily = "'OCThemeSecondary', 'OCThemeMain', sans-serif";
    $('pvTopSub').style.fontFamily = "'OCThemeSecondary', 'OCThemeMain', sans-serif";

    var msgs = $('pvMsgs');
    msgs.innerHTML = '';

    function addRow(row) { msgs.appendChild(row); }
    function bubbleRow(isUser, bubbleCfg, contentNodes, timeText) {
      var row = el('div', 'tm-mock-row' + (isUser ? ' is-user' : ''));
      if (!isUser) {
        var av = el('div', 'tm-mock-avatar', 'AI');
        av.style.background = cssColor(scheme.primaryContainer || scheme.primary);
        av.style.color = cssColor(scheme.onPrimaryContainer || scheme.onPrimary);
        row.appendChild(av);
      }
      var col = el('div', 'tm-mock-col');
      contentNodes.forEach(function (n) { col.appendChild(n); });
      if (timeText) {
        var t = el('div', 'tm-mock-time', timeText);
        t.style.color = cssColor(ext.timestampText || ext.textSecondary);
        col.appendChild(t);
      }
      row.appendChild(col);
      return row;
    }
    function styledBubble(cfgBubble, text) {
      var b = el('div', 'tm-mock-bubble', text);
      var alpha = (typeof cfgBubble.opacity === 'number' ? cfgBubble.opacity : 1);
      b.style.background = cssColor(cfgBubble.background || '#eee', alpha);
      b.style.color = cssColor(cfgBubble.text || '#222');
      b.style.borderRadius = px(cfgBubble.cornerRadiusDp, 16);
      var bw = typeof cfgBubble.borderWidthDp === 'number' ? cfgBubble.borderWidthDp : 0;
      if (bw > 0 && cfgBubble.border) b.style.border = bw + 'px solid ' + cssColor(cfgBubble.border);
      else b.style.border = '1px solid transparent';
      if (cfgBubble.shadowElevationDp && cfgBubble.shadowElevationDp > 0) {
        b.style.boxShadow = '0 ' + cfgBubble.shadowElevationDp + 'px ' + (cfgBubble.shadowElevationDp * 2.2) + 'px ' + cssColor(cfgBubble.shadowColor || '#00000040');
      }
      return b;
    }

    // 日期
    var day = el('div', 'tm-mock-day', '今天 20:40 · 主题预览');
    day.style.color = cssColor(ext.timestampText || ext.textSecondary);
    addRow(day);

    // 用户气泡
    var userTime = el('div', 'tm-mock-time', '已送达');
    userTime.style.color = cssColor(ext.timestampText || ext.textSecondary);
    var userRow = bubbleRow(true, userB, [styledBubble(userB, '这个主题好好看，气泡和背景都换了吗？')], '20:40');
    addRow(userRow);

    // AI：思考链
    var think = el('div', 'tm-mock-think');
    think.style.background = cssColor(reasoning.background || '#f3ede8');
    think.style.color = cssColor(reasoning.text || '#6b5b4f');
    think.style.borderRadius = px(reasoning.cornerRadiusDp, 12);
    if (reasoning.border) think.style.border = '1px solid ' + cssColor(reasoning.border);
    think.style.opacity = String(typeof reasoning.opacity === 'number' ? Math.max(0.2, reasoning.opacity) : 1);
    var thinkHead = el('div', 'tm-mock-think-head');
    var thinkTitle = el('span', '', '✦ 思考了 2 步（已展开）');
    thinkTitle.style.color = cssColor(reasoning.title || reasoning.text);
    thinkHead.appendChild(thinkTitle);
    thinkHead.appendChild(el('span', '', '▾'));
    think.appendChild(thinkHead);
    ['先确认用户想要的整套视觉风格', '检查气泡、思考链与代码块的对比度'].forEach(function (text, i) {
      var step = el('div', 'tm-mock-think-step');
      var dot = el('span', 'tm-mock-think-dot');
      dot.style.background = cssColor(reasoning.title || reasoning.text);
      step.appendChild(dot);
      step.appendChild(el('span', '', (i + 1) + '. ' + text));
      think.appendChild(step);
    });

    // AI：工具调用
    var toolChip = el('div', 'tm-mock-tool');
    toolChip.style.background = cssColor(tool.background || '#f4f0eb');
    toolChip.style.color = cssColor(tool.text || '#3d352e');
    toolChip.style.borderColor = cssColor(tool.border || '#ddd');
    toolChip.innerHTML = '<span>🛠 调用工具 <b>search_web</b></span><span style="color:' + cssColor(tool.success || '#2e7d32') + '">● 已完成</span>';
    var toolChip2 = el('div', 'tm-mock-tool');
    toolChip2.style.background = cssColor(tool.background || '#f4f0eb');
    toolChip2.style.color = cssColor(tool.text || '#3d352e');
    toolChip2.style.borderColor = cssColor(tool.border || '#ddd');
    toolChip2.innerHTML = '<span>🎨 调用工具 <b>apply_theme</b></span><span style="color:' + cssColor(tool.running || '#b45309') + '">● 运行中</span>';

    // AI：正文气泡（含引用块 + 代码块）
    var aiBubble = styledBubble(aiB, '');
    aiBubble.style.padding = '9px 12px';
    var p = el('div', '', '已经换好啦～整套主题会一起改变：主色、气泡、思考链、代码块、聊天背景和字体。');
    aiBubble.appendChild(p);
    var q = el('div', 'tm-mock-quote', '「所见即所得：预览里看到的配色，就是应用后的聊天界面。」');
    q.style.background = cssColor(quote.background || '#f0ece7');
    q.style.borderLeftColor = cssColor(quote.border || '#c08457');
    q.style.color = cssColor(quote.text || '#5b5148');
    q.style.marginTop = '7px';
    aiBubble.appendChild(q);
    var codeBox = el('div', 'tm-mock-code');
    codeBox.style.background = cssColor(code.background || '#2b2118');
    codeBox.style.color = cssColor(code.text || '#f3e9dc');
    codeBox.style.borderColor = cssColor(code.border || '#5a452f');
    codeBox.style.marginTop = '7px';
    var codeHead = el('div', 'tm-mock-code-head', 'kotlin · ThemePreview.kt');
    codeHead.style.background = cssColor(code.headerBackground || '#3a2c1e');
    codeHead.style.color = cssColor(code.text || '#f3e9dc');
    codeBox.appendChild(codeHead);
    var pre = document.createElement('pre');
    pre.innerHTML =
      '<span style="color:' + cssColor(syntax.keyword || '#c678dd') + '">val</span> theme = <span style="color:' + cssColor(syntax.function || '#61afef') + '">OrangeTheme</span>.<span style="color:' + cssColor(syntax.function || '#61afef') + '">preview</span>()\n' +
      '<span style="color:' + cssColor(syntax.property || '#e06c75') + '">theme</span>.<span style="color:' + cssColor(syntax.function || '#61afef') + '">apply</span>(<span style="color:' + cssColor(syntax.string || '#98c379') + '">"com.example.sunset"</span>)\n' +
      '<span style="color:' + cssColor(syntax.comment || '#5c6370') + '">// 切换后即时生效，无需重启</span>';
    codeBox.appendChild(pre);
    aiBubble.appendChild(codeBox);
    addRow(bubbleRow(false, aiB, [think, toolChip, toolChip2, aiBubble], '20:41'));

    // 特殊消息 / 互动卡片
    var specialRow = el('div', 'tm-mock-row is-user');
    var sp = el('div', 'tm-mock-special');
    sp.style.background = cssColor(special.background || '#fff3e8');
    sp.style.color = cssColor(special.text || '#b45309');
    sp.style.borderColor = cssColor(special.border || '#f0d5bc');
    sp.textContent = '🎁 特殊消息 · 互动玻璃卡片（special token）';
    specialRow.appendChild(sp);
    addRow(specialRow);

    // 空状态插图 / 加载插图
    if (assets.emptyState) {
      var eBox = el('div', 'tm-mock-empty');
      var eImg = document.createElement('img');
      eImg.className = 'tm-mock-illus';
      eImg.src = assets.emptyState;
      eImg.alt = '空状态插图';
      eBox.appendChild(eImg);
      var eText = el('div', '', '空状态插图（illustrations.emptyState）');
      eText.style.color = cssColor(ext.textSecondary || '#7d746c');
      eBox.appendChild(eText);
      addRow(eBox);
    }
    if (assets.loading) {
      var lBox = el('div', 'tm-mock-empty');
      var lImg = document.createElement('img');
      lImg.className = 'tm-mock-illus';
      lImg.style.maxHeight = '48px';
      lImg.style.width = '48px';
      lImg.src = assets.loading;
      lImg.alt = '加载动画';
      lBox.appendChild(lImg);
      var lText = el('div', '', '加载动画（illustrations.loading）');
      lText.style.color = cssColor(ext.textSecondary || '#7d746c');
      lBox.appendChild(lText);
      addRow(lBox);
    }
    [['emptyChat', '聊天空状态插图（illustrations.emptyChat）'], ['emptySearch', '搜索空状态插图（illustrations.emptySearch）']].forEach(function (pair) {
      if (!assets[pair[0]]) return;
      var box = el('div', 'tm-mock-empty');
      var img = document.createElement('img');
      img.className = 'tm-mock-illus';
      img.src = assets[pair[0]];
      img.alt = pair[1];
      box.appendChild(img);
      var txt = el('div', '', pair[1]);
      txt.style.color = cssColor(ext.textSecondary || '#7d746c');
      box.appendChild(txt);
      addRow(box);
    });

    // 输入框
    var input = $('pvInput');
    input.style.background = cssColor(ext.inputBackground || scheme.surfaceContainerHigh || '#f2eeea');
    input.style.borderColor = cssColor(ext.inputBorder || '#e0d8d0');
    input.style.color = cssColor(ext.inputText || ext.textPrimary);
    input.style.fontFamily = "'OCThemeSecondary', 'OCThemeMain', sans-serif";
    $('pvPlaceholder').style.color = cssColor(ext.textPlaceholder || '#a89a8c');
    var send = $('pvSend');
    send.style.background = cssColor(scheme.primary || '#b05a3c');
    send.style.color = cssColor(scheme.onPrimary || '#ffffff');
  }

  function alignToCss(alignment) {
    var map = {
      center: 'center center', top: 'center top', bottom: 'center bottom',
      start: 'left center', end: 'right center',
      topstart: 'left top', top_start: 'left top', topend: 'right top', top_end: 'right top',
      bottomstart: 'left bottom', bottom_start: 'left bottom', bottomend: 'right bottom', bottom_end: 'right bottom'
    };
    return map[alignment] || 'center center';
  }

  /* ---------- 确认对话框 ---------- */
  var dialogConfirm = null;
  function showDialog(title, body, okLabel, danger, onOk) {
    $('dlgTitle').textContent = title;
    $('dlgBody').textContent = body;
    $('dlgOk').textContent = okLabel || '确定';
    $('dlgOk').className = 'tm-btn ' + (danger ? 'tm-btn-danger' : 'tm-btn-primary');
    dialogConfirm = onOk;
    $('dialogOverlay').hidden = false;
  }
  function closeDialog() { $('dialogOverlay').hidden = true; dialogConfirm = null; }

  $('dlgCancel').addEventListener('click', function () { closeDialog(); });
  $('dlgOk').addEventListener('click', function () {
    var fn = dialogConfirm;
    closeDialog();
    if (fn) fn();
  });
  $('dialogOverlay').addEventListener('click', function (e) { if (e.target === $('dialogOverlay')) closeDialog(); });

  /* 预览浮层盖住了主页面 #progress/#notice；应用失败/进行中的信息要显示在浮层内的 #pvNotice。 */
  function setPreviewNotice(kind, text) {
    var pv = $('pvNotice');
    if (!pv || $('previewOverlay').hidden) return;
    pv.className = 'tm-notice is-' + kind;
    pv.textContent = text;
    pv.hidden = false;
  }

  function askApply(id, name) {
    if (state.applying) return;
    showDialog(
      '应用主题「' + name + '」？',
      '将立即切换整套视觉：配色、聊天气泡、思考链、代码块、聊天背景、字体与插图。\n\n应用时会清理你之前手动调过的主题外观单点覆盖（气泡色/背景色/文字色/输入框色/圆角/透明度/字体选择等）；每个助手单独设置的头像/背景图、头像框、抽屉背景等个性化设置不受影响。\n\n之后可随时「恢复默认主题」回到原生默认外观。',
      '应用',
      false,
      function () { doApply(id); }
    );
  }

  function doApply(id) {
    if (state.applying) return;
    state.applying = true;
    setPreviewNotice('info', '正在应用主题并刷新界面…');
    showProgress('正在应用主题并刷新界面…');
    callBridge('apply', [id, { resetDisplayOverrides: true }]).then(function (res) {
      state.applying = false;
      hideProgress();
      if (!res || !res.ok) {
        var msg = (res && res.message) || '应用主题失败';
        showNotice('error', msg);
        setPreviewNotice('error', msg + '（当前主题未切换，可重试或关闭预览）');
        return;
      }
      closePreview();
      showNotice('success', (res.message || '已应用主题') + '。当前聊天界面已即时刷新。');
      return loadThemes();
    }).catch(function (e) {
      state.applying = false;
      hideProgress();
      var msg = e.message || String(e);
      showNotice('error', msg);
      setPreviewNotice('error', msg + '（当前主题未切换，可重试或关闭预览）');
    });
  }

  function askDelete(theme) {
    var active = !!theme.active;
    showDialog(
      '删除主题「' + (theme.name || theme.id) + '」？',
      active
        ? '这是当前正在使用的主题。删除会先把外观安全回退到原生默认主题，再清理该主题的隔离目录。\n\n不会影响其他主题、预设主题、聊天记录、模型配置或其他插件。'
        : '只会删除该主题自己的隔离目录，不会影响其他主题、预设主题、聊天记录、模型配置或其他插件。',
      '删除',
      true,
      function () { doDelete(theme.id); }
    );
  }

  function doDelete(id) {
    showProgress('正在删除主题…');
    callBridge('remove', [id]).then(function (res) {
      hideProgress();
      if (!res || !res.ok) {
        showNotice('error', (res && res.message) || '删除主题失败');
        return;
      }
      showNotice('success', res.message || '已删除主题');
      closePreview();
      return loadThemes();
    }).catch(function (e) {
      hideProgress();
      showNotice('error', e.message || String(e));
    });
  }

  function doRestoreDefault() {
    showDialog(
      '恢复原生默认主题？',
      '将清空当前生效的 v2 主题包，回到内置默认主题（樱花预设 + 默认动态取色），并把主题外观级单点覆盖还原为默认值。\n\n已安装的主题包不会被删除；聊天记录、模型配置与其他设置不受影响。',
      '恢复默认',
      false,
      function () {
        showProgress('正在恢复原生默认主题…');
        callBridge('restoreDefault').then(function (res) {
          hideProgress();
          if (!res || !res.ok) { showNotice('error', (res && res.message) || '恢复默认失败'); return; }
          closePreview();
          showNotice('success', res.message || '已恢复原生默认主题');
          return loadThemes();
        }).catch(function (e) {
          hideProgress();
          showNotice('error', e.message || String(e));
        });
      }
    );
  }

  /* ---------- 导入 ---------- */
  function doImportZip() {
    if (state.busy) return;
    state.busy = true;
    clearNotice();
    $('btnImport').disabled = true;
    showProgress('请选择 WatermelonChatTheme.zip…');
    callBridge('importZip').then(function (res) {
      if (!res || !res.ok) {
        hideProgress();
        if (res && res.code === 'cancelled') { showNotice('info', res.message || '已取消选择 ZIP'); return null; }
        showNotice('error', (res && res.message) || '导入失败');
        return null;
      }
      showNotice('success',
        '已安装「' + ((res.details && res.details.name) || res.themeId) + '」' +
        ((res.warnings && res.warnings.length) ? '（' + res.warnings.length + ' 条配置提示，已自动回退默认值）' : '，校验全部通过') +
        '。尚未切换当前主题；正在打开预览…',
        res.warnings);
      return loadThemes().then(function () {
        return callBridge('preview', [res.themeId]).then(function (pv) {
          if (pv && pv.ok) openPreview(pv.preview, true, 'installed');
        });
      });
    }).catch(function (e) {
      hideProgress();
      showNotice('error', e.message || String(e));
    }).then(function () {
      state.busy = false;
      $('btnImport').disabled = false;
      hideProgress();
    });
  }

  /* ---------- 事件绑定 ---------- */
  function bind() {
    $('btnImport').addEventListener('click', doImportZip);
    $('btnPreviewZip').addEventListener('click', previewZip);
    $('btnRefresh').addEventListener('click', function () {
      showProgress('正在刷新主题列表…');
      loadThemes().then(function () { hideProgress(); }).catch(function (e) {
        hideProgress();
        showNotice('error', e.message || String(e));
      });
    });
    $('btnRestore').addEventListener('click', doRestoreDefault);
    $('pvClose').addEventListener('click', closePreview);
    $('pvCancel').addEventListener('click', closePreview);
    $('pvModeLight').addEventListener('click', function () { setPreviewMode('light'); });
    $('pvModeDark').addEventListener('click', function () { setPreviewMode('dark'); });
    $('pvApply').addEventListener('click', function () {
      if (state.preview && state.previewCanApply) askApply(state.preview.id, state.preview.name || state.preview.id);
    });
    document.addEventListener('keydown', function (event) {
      if (event.key !== 'Escape') return;
      if (!$('dialogOverlay').hidden) { closeDialog(); return; }
      if (!$('previewOverlay').hidden) closePreview();
    });
  }

  function init() {
    if (state.initialized) return;
    state.initialized = true;
    bind();
    showProgress('正在读取已安装主题…');
    loadThemes().then(function () { hideProgress(); }).catch(function (e) {
      hideProgress();
      showNotice('error', e.message || String(e));
    });
  }

  function whenBridgeReady() {
    if (window.OrangeBridge && window.OrangeBridge.themes) { init(); return; }
    var tries = 0;
    var timer = setInterval(function () {
      tries++;
      if (window.OrangeBridge && window.OrangeBridge.themes) {
        clearInterval(timer); init();
      } else if (tries > 40) {
        clearInterval(timer);
        init();
      }
    }, 150);
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', whenBridgeReady);
  } else {
    whenBridgeReady();
  }
})();
