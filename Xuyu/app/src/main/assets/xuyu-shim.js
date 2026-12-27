/*
 * 絮语 Xuyu · 角色卡前端兼容层 (TavernHelper / 酒馆助手 subset)
 *
 * Runs inside the WebView that hosts a card's HTML frontend or its card scripts.
 * The host injects window.__XUYU_BOOT__ before this file and calls window.__xuyuUpdateJson()
 * whenever the chat snapshot changes. Everything that mutates chat state is sent to the host
 * through XuyuHost.postMessage(); writes are acknowledged through window.__xuyuReply().
 */
(function () {
  'use strict';

  var HOST = window.XuyuHost || { postMessage: function () {} };
  var BOOT = window.__XUYU_BOOT__ || {};
  var MODE = BOOT.mode || 'message';
  var CURRENT_MSG_ID = typeof BOOT.currentMessageId === 'number' ? BOOT.currentMessageId : -1;
  var SCRIPT_ID = BOOT.scriptId || null;
  var state = BOOT.state || {
    chatId: '', characterName: '', userName: '',
    messages: [], variables: { chat: {}, global: {}, character: {}, script: {}, message: {} }, streaming: false
  };
  if (!state.variables) state.variables = { chat: {}, global: {}, character: {}, script: {}, message: {} };
  if (!state.variables.script) state.variables.script = {};
  if (!state.variables.message) state.variables.message = {};
  if (!state.variables.chat) state.variables.chat = {};
  if (!state.variables.global) state.variables.global = {};
  if (!state.variables.character) state.variables.character = {};
  if (!state.messages) state.messages = [];

  // ---------------------------------------------------------------- utilities
  function clone(v) {
    if (v === undefined) return undefined;
    try { return JSON.parse(JSON.stringify(v)); } catch (e) { return v; }
  }
  function noop() {}
  function charName() { return state.characterName || BOOT.characterName || ''; }
  function userName() { return state.userName || BOOT.userName || ''; }
  function findMsg(id) {
    var ms = state.messages || [];
    for (var i = 0; i < ms.length; i++) if (ms[i].message_id === id) return ms[i];
    return null;
  }
  function resolveMsgId(mid) {
    if (typeof mid === 'string') mid = parseInt(mid, 10);
    if (isNaN(mid)) mid = -1;
    var last = (state.messages || []).length - 1;
    return mid < 0 ? last + 1 + mid : mid;
  }
  function toText(v) {
    if (v === undefined || v === null) return '';
    if (typeof v === 'string') return v;
    if (typeof v === 'number' || typeof v === 'boolean') return String(v);
    try { return JSON.stringify(v); } catch (e) { return String(v); }
  }
  function getPath(root, path) {
    if (!root) return undefined;
    var parts = String(path).replace(/\[(\d+)\]/g, '.$1').split('.');
    var node = root;
    for (var i = 0; i < parts.length; i++) {
      if (parts[i] === '') continue;
      if (node === null || node === undefined || typeof node !== 'object') return undefined;
      if (!Object.prototype.hasOwnProperty.call(node, parts[i])) return undefined;
      node = node[parts[i]];
    }
    return node;
  }
  function logErr(e) {
    var msg = (e && (e.stack || e.message)) || String(e);
    try { console.error(msg); } catch (_) {}
    try { HOST.postMessage(JSON.stringify({ op: 'log', level: 'error', message: String(msg).slice(0, 2000) })); } catch (_) {}
    showError(msg);
  }
  function showError(msg) {
    if (MODE !== 'message') return;
    try {
      var el = document.getElementById('__xuyu_err__');
      if (!el) {
        el = document.createElement('div');
        el.id = '__xuyu_err__';
        el.style.cssText = 'position:relative;z-index:2147483647;margin:6px 0 0;padding:6px 10px;border-radius:10px;' +
          'background:rgba(180,40,40,.14);color:#c0392b;font:11px/1.5 system-ui,sans-serif;word-break:break-all;opacity:.85;';
        (document.body || document.documentElement).appendChild(el);
      }
      el.textContent = '前端脚本出错：' + String(msg).split('\n')[0].slice(0, 180);
      scheduleMeasure();
    } catch (_) {}
  }
  window.addEventListener('error', function (ev) {
    logErr(ev.error || (ev.message + ' @' + (ev.filename || 'inline') + ':' + ev.lineno));
  });
  window.addEventListener('unhandledrejection', function (ev) { logErr(ev.reason); });

  // ---------------------------------------------------------------- transport
  var pending = {};
  var seq = 1;
  function sendRaw(obj) {
    try { HOST.postMessage(JSON.stringify(obj)); } catch (e) { logErr(e); }
  }
  function post(op, payload) {
    var msg = { op: op };
    if (payload) for (var k in payload) if (Object.prototype.hasOwnProperty.call(payload, k)) msg[k] = payload[k];
    sendRaw(msg);
  }
  function rpc(op, payload) {
    return new Promise(function (resolve, reject) {
      var id = 'r' + (seq++);
      pending[id] = { resolve: resolve, reject: reject };
      var msg = { op: op, __rid: id };
      if (payload) for (var k in payload) if (Object.prototype.hasOwnProperty.call(payload, k)) msg[k] = payload[k];
      try { HOST.postMessage(JSON.stringify(msg)); } catch (e) { delete pending[id]; reject(e); }
    });
  }
  window.__xuyuReply = function (id, ok, value) {
    var p = pending[id];
    if (!p) return;
    delete pending[id];
    if (ok) p.resolve(value); else p.reject(new Error(value || 'host rejected the operation'));
  };

  // ---------------------------------------------------------------- auto height
  var lastHeight = 0;
  var lastFitWidth = 0;
  var measureTimer = null;

  // Preset display HTML is often authored for a desktop-width SillyTavern message body.
  // Fit it to the phone width instead of clipping/clipping horizontally: clamp over-wide boxes,
  // let nowrap rows wrap, and break long unbroken runs when needed.
  function fitPageWidth(force) {
    if (MODE !== 'message') return;
    var b = document.body, h = document.documentElement;
    if (!b || !h) return;
    var vw = h.clientWidth || window.innerWidth || 0;
    if (!vw) return;
    var docOverflow = b.scrollWidth > vw + 2 || h.scrollWidth > vw + 2;
    if (!force && vw === lastFitWidth && !docOverflow) return;
    lastFitWidth = vw;
    var els;
    try { els = b.querySelectorAll('*'); } catch (_) { return; }
    for (var pass = 0; pass < 3; pass++) {
      var changed = false;
      for (var i = 0; i < els.length; i++) {
        var el = els[i];
        var tag = el.tagName ? String(el.tagName).toLowerCase() : '';
        if (tag === 'script' || tag === 'style' || tag === 'link' || tag === 'meta' || tag === 'br' || tag === 'wbr' || tag === 'title') continue;
        if (el.closest && el.closest('svg')) continue;
        var cs;
        try { cs = window.getComputedStyle(el); } catch (_) { continue; }
        if (!cs || cs.display === 'none') continue;
        var rect = el.getBoundingClientRect();
        var pw = el.parentElement ? el.parentElement.clientWidth : vw;
        if (!pw || pw <= 0) pw = vw;
        var tooWide = rect.width > vw + 1.5;
        var overParent = el !== b && el !== h && rect.width > pw + 1.5;
        var overflowBox = el.clientWidth > 0 && el.scrollWidth > el.clientWidth + 2;
        var nowrap = cs.whiteSpace === 'nowrap' || cs.whiteSpace === 'pre';
        var clipped = (cs.overflowX === 'hidden' || cs.overflowX === 'clip') && overflowBox;
        if (!tooWide && !overParent && !clipped && !(overflowBox && nowrap)) continue;
        if (tooWide || overParent) {
          el.style.setProperty('max-width', '100%', 'important');
          el.style.setProperty('min-width', '0', 'important');
          if (cs.flexShrink === '0') el.style.setProperty('flex-shrink', '1', 'important');
        }
        if ((tooWide || overParent || clipped || overflowBox) && nowrap) {
          el.style.setProperty('white-space', 'normal', 'important');
        }
        if (tooWide || overParent || clipped || (overflowBox && nowrap)) {
          el.style.setProperty('overflow-wrap', 'anywhere', 'important');
          el.style.setProperty('word-break', 'break-word', 'important');
        }
        changed = true;
      }
      if (!changed) break;
    }
    // Last resort for direct children that still poke past the viewport.
    var kids = b.children || [];
    for (var k = 0; k < kids.length; k++) {
      var kid = kids[k];
      if (!kid || !kid.tagName) continue;
      var kt = String(kid.tagName).toLowerCase();
      if (kt === 'style' || kt === 'script' || kt === 'link') continue;
      var kr;
      try { kr = kid.getBoundingClientRect(); } catch (_) { continue; }
      if (kr.width > vw + 1.5) {
        kid.style.setProperty('max-width', '100%', 'important');
        kid.style.setProperty('min-width', '0', 'important');
        kid.style.setProperty('overflow-wrap', 'anywhere', 'important');
        kid.style.setProperty('word-break', 'break-word', 'important');
      }
    }
  }

  function measureNow() {
    if (MODE !== 'message') return;
    var b = document.body, h = document.documentElement;
    if (!b) return;
    fitPageWidth(false);
    var height = Math.ceil(Math.max(
      b.scrollHeight, b.offsetHeight, b.getBoundingClientRect ? b.getBoundingClientRect().height : 0,
      h ? h.scrollHeight : 0, h ? h.offsetHeight : 0,
      h && h.getBoundingClientRect ? h.getBoundingClientRect().height : 0
    ));
    if (height > 0 && Math.abs(height - lastHeight) >= 2) {
      lastHeight = height;
      post('resize', { height: height });
    }
  }
  function scheduleMeasure() {
    if (measureTimer) return;
    measureTimer = setTimeout(function () { measureTimer = null; measureNow(); }, 60);
  }
  function startResize() {
    fitPageWidth(true);
    measureNow();
    if (window.ResizeObserver && document.body) {
      try { new ResizeObserver(scheduleMeasure).observe(document.body); } catch (_) {}
    }
    setInterval(scheduleMeasure, 900);
    window.addEventListener('load', function () {
      fitPageWidth(true);
      setTimeout(measureNow, 50);
      setTimeout(function () { fitPageWidth(true); measureNow(); }, 400);
    });
    window.addEventListener('resize', function () { fitPageWidth(true); scheduleMeasure(); });
  }

  // ---------------------------------------------------------------- events
  var listeners = {};
  function eventOn(type, fn) {
    if (typeof fn !== 'function') return { stop: noop };
    if (!listeners[type]) listeners[type] = [];
    if (listeners[type].indexOf(fn) < 0) listeners[type].push(fn);
    return { stop: function () { eventRemoveListener(type, fn); } };
  }
  function eventOnce(type, fn) {
    var wrap = function () { eventRemoveListener(type, wrap); return fn.apply(null, arguments); };
    wrap.__orig = fn;
    return eventOn(type, wrap);
  }
  function eventRemoveListener(type, fn) {
    var arr = listeners[type];
    if (!arr) return;
    var i = arr.indexOf(fn);
    if (i >= 0) arr.splice(i, 1);
    for (var k = 0; k < arr.length; k++) { if (arr[k].__orig === fn) { arr.splice(k, 1); break; } }
  }
  function eventMakeFirst(type, fn) {
    eventRemoveListener(type, fn);
    if (!listeners[type]) listeners[type] = [];
    listeners[type].unshift(fn);
    return { stop: function () { eventRemoveListener(type, fn); } };
  }
  function eventMakeLast(type, fn) {
    eventRemoveListener(type, fn);
    if (!listeners[type]) listeners[type] = [];
    listeners[type].push(fn);
    return { stop: function () { eventRemoveListener(type, fn); } };
  }
  function eventEmit(type) {
    var args = Array.prototype.slice.call(arguments, 1);
    var arr = (listeners[type] || []).slice();
    for (var i = 0; i < arr.length; i++) {
      try {
        var r = arr[i].apply(null, args);
        if (r && typeof r.catch === 'function') r.catch(logErr);
      } catch (e) { logErr(e); }
    }
  }
  function eventClearEvent(type) { delete listeners[type]; }
  function eventClearListener(fn) {
    for (var t in listeners) {
      if (!Object.prototype.hasOwnProperty.call(listeners, t)) continue;
      eventRemoveListener(t, fn);
    }
  }
  function eventClearAll() { listeners = {}; }
  window.__xuyuEvent = function (type, argsJson) {
    var args = [];
    try { args = JSON.parse(argsJson || '[]'); } catch (_) {}
    eventEmit.apply(null, [type].concat(args));
  };
  window.__xuyuButton = function (scriptId, name) {
    eventEmit(String(scriptId) + '_' + String(name));
  };

  // ---------------------------------------------------------------- snapshot sync
  function emitDiff(prev, cur) {
    if (!prev || !cur) return;
    if (prev.chatId !== cur.chatId) eventEmit('chat_id_changed', cur.chatId);
    var pm = prev.messages || [], cm = cur.messages || [];
    if (prev.currentMessageId !== cur.currentMessageId) {
      CURRENT_MSG_ID = typeof cur.currentMessageId === 'number' ? cur.currentMessageId : -1;
    }
    var max = Math.max(pm.length, cm.length);
    for (var i = 0; i < max; i++) {
      var a = pm[i], b = cm[i];
      if (a && !b) { eventEmit('message_deleted', i); continue; }
      if (!a && b) {
        if (b.role === 'user') {
          eventEmit('message_sent', i);
          eventEmit('user_message_rendered', i);
        } else {
          eventEmit('message_received', i);
          eventEmit('character_message_rendered', i, 'normal');
        }
        eventEmit('message_updated', i);
        continue;
      }
      if (a && b) {
        if (a.message !== b.message || a.name !== b.name) {
          eventEmit('message_edited', i);
          eventEmit('message_updated', i);
          if (a.message !== b.message) {
            eventEmit('stream_token_received', b.message, i);
            if (b.role !== 'user') eventEmit('character_message_rendered', i, 'normal');
          }
        } else if ((a.role !== b.role) || (!!a.is_hidden !== !!b.is_hidden) || (JSON.stringify(a.data || {}) !== JSON.stringify(b.data || {})) || (JSON.stringify(a.extra || {}) !== JSON.stringify(b.extra || {}))) {
          eventEmit('message_updated', i);
        }
        var asw = (a.swipes || []).length, bsw = (b.swipes || []).length;
        if (a.swipe_id !== b.swipe_id || asw !== bsw) eventEmit('message_swiped', i);
        if (asw > bsw) eventEmit('message_swipe_deleted', i);
      }
    }
    try {
      var pvJson = JSON.stringify((prev.variables && prev.variables.chat) || {});
      var cvJson = JSON.stringify((cur.variables && cur.variables.chat) || {});
      if (pvJson !== cvJson) {
        var cv = (cur.variables && cur.variables.chat) || {};
        var mvuData = {
          stat_data: clone(cv.stat_data || {}),
          display_data: clone(cv.display_data || cv.stat_data || {}),
          initialized_lorebooks: clone(cv.initialized_lorebooks || {})
        };
        eventEmit('mag_variable_update_ended', mvuData);
        try { document.dispatchEvent(new CustomEvent('mag_variable_update_ended', { detail: mvuData })); } catch (_) {}
      }
    } catch (_) {}
    if (!!prev.streaming !== !!cur.streaming) {
      if (cur.streaming) {
        eventEmit('generation_started', 'xuyu');
      } else {
        eventEmit('generation_stopped', 'xuyu');
        var last = cm[cm.length - 1];
        eventEmit('generation_ended', last ? last.message : '', 'xuyu');
      }
    }
  }
  function applyUpdate(next) {
    if (!next) return;
    var prev = state;
    state = next;
    if (!state.variables) state.variables = prev.variables;
    if (!state.variables.script) state.variables.script = {};
    if (!state.variables.message) state.variables.message = {};
    emitDiff(prev, state);
  }
  window.__xuyuUpdate = applyUpdate;
  window.__xuyuUpdateJson = function (json) {
    try { applyUpdate(typeof json === 'string' ? JSON.parse(json) : json); } catch (e) { logErr(e); }
  };

  // ---------------------------------------------------------------- variables
  function getVariablesRaw(option) {
    option = option || {};
    var type = option.type || 'chat';
    var v = state.variables;
    if (type === 'chat') return clone(v.chat || {});
    if (type === 'global') return clone(v.global || {});
    if (type === 'character') return clone(v.character || {});
    if (type === 'preset') return {};
    if (type === 'script') {
      var sid = option.script_id || SCRIPT_ID || '';
      return clone((v.script || {})[sid] || {});
    }
    if (type === 'message') {
      var mid = resolveMsgId(option.message_id === undefined || option.message_id === null ? -1 : option.message_id);
      var map = v.message || {};
      if (map[mid] !== undefined) return clone(map[mid]);
      var m = findMsg(mid);
      if (m && m.data) return clone(m.data);
      var chatVars = v.chat || {};
      return chatVars.stat_data || chatVars.display_data ? { stat_data: clone(chatVars.stat_data || {}), display_data: clone(chatVars.display_data || chatVars.stat_data || {}) } : {};
    }
    throw new Error('unsupported variable scope: ' + type);
  }
  function replaceVariablesRaw(vars, option) {
    option = option || {};
    var type = option.type || 'chat';
    var value = clone(vars);
    if (value === null || typeof value !== 'object' || Array.isArray(value)) value = {};
    var v = state.variables;
    var payload = { type: type, value: value };
    if (type === 'chat') {
      v.chat = value;
    } else if (type === 'global') {
      v.global = value;
    } else if (type === 'character') {
      v.character = value;
    } else if (type === 'preset') {
      throw new Error('preset variables are read-only');
    } else if (type === 'script') {
      var sid = option.script_id || SCRIPT_ID || '';
      v.script[sid] = value;
      payload.script_id = sid;
    } else if (type === 'message') {
      var mid = resolveMsgId(option.message_id === undefined || option.message_id === null ? -1 : option.message_id);
      v.message[mid] = value;
      var m = findMsg(mid);
      if (m) m.data = value;
      payload.message_id = mid;
    } else {
      throw new Error('unsupported variable scope: ' + type);
    }
    rpc('vars.replace', payload).catch(logErr);
    if (value && value.stat_data !== undefined) {
      var mvuEventData = { stat_data: clone(value.stat_data), display_data: clone(value.display_data || value.stat_data || {}) };
      try { eventEmit('mag_variable_update_ended', mvuEventData); } catch (_) {}
      try {
        document.dispatchEvent(new CustomEvent('mag_variable_update_ended', { detail: mvuEventData }));
      } catch (_) {}
    }
    return undefined;
  }
  function updateVariablesWithRaw(fn, option) {
    var current = getVariablesRaw(option);
    var result = fn(clone(current));
    if (result && typeof result.then === 'function') {
      return result.then(function (next) { replaceVariablesRaw(next, option); return clone(next); });
    }
    replaceVariablesRaw(result, option);
    return clone(result);
  }
  function insertOrAssignRaw(vars, option) {
    var cur = getVariablesRaw(option);
    if (vars) for (var k in vars) if (Object.prototype.hasOwnProperty.call(vars, k)) cur[k] = clone(vars[k]);
    replaceVariablesRaw(cur, option);
    return clone(cur);
  }
  function insertRaw(vars, option) {
    var cur = getVariablesRaw(option);
    if (vars) for (var k in vars) if (Object.prototype.hasOwnProperty.call(vars, k) && !(k in cur)) cur[k] = clone(vars[k]);
    replaceVariablesRaw(cur, option);
    return clone(cur);
  }
  function deleteVariableRaw(path, option) {
    var cur = getVariablesRaw(option);
    var parts = String(path).replace(/\[(\d+)\]/g, '.$1').split('.');
    var node = cur, ok = true;
    for (var i = 0; i < parts.length - 1; i++) {
      if (node === null || typeof node !== 'object' || !(parts[i] in node)) { ok = false; break; }
      node = node[parts[i]];
    }
    var leaf = parts[parts.length - 1];
    if (ok && node && typeof node === 'object' && (leaf in node)) delete node[leaf]; else ok = false;
    if (ok) replaceVariablesRaw(cur, option);
    return { variables: cur, delete_occurred: ok };
  }
  function getAllVariablesRaw() {
    var out = {};
    function assign(src) { if (!src) return; for (var k in src) if (Object.prototype.hasOwnProperty.call(src, k)) out[k] = clone(src[k]); }
    assign(state.variables.global);
    assign(state.variables.character);
    assign(state.variables.chat);
    var last = resolveMsgId(-1);
    if (state.variables.message && state.variables.message[last]) assign(state.variables.message[last]);
    return out;
  }

  // ---------------------------------------------------------------- messages
  function publicMsg(m, includeSwipes) {
    var o = {
      message_id: m.message_id,
      name: m.name,
      role: m.role,
      is_hidden: !!m.is_hidden,
      message: m.message,
      data: clone(m.data || {}),
      extra: clone(m.extra || {})
    };
    if (includeSwipes) {
      o.swipe_id = m.swipe_id || 0;
      o.swipes = clone(m.swipes || [m.message]);
      o.swipes_data = clone(m.swipes_data || []);
      o.swipes_info = clone(m.swipes_info || []);
    }
    return o;
  }
  function getChatMessages(range, option) {
    option = option || {};
    var last = (state.messages || []).length - 1;
    var lo, hi;
    if (range === undefined || range === null) { lo = 0; hi = last; }
    else if (typeof range === 'number') { var n = resolveMsgId(range); lo = n; hi = n; }
    else {
      var s = String(range).replace(/\{\{\s*lastMessageId\s*\}\}/gi, String(last)).trim();
      if (s.indexOf('-') > 0) {
        var p = s.split('-');
        lo = parseInt(p[0], 10); hi = parseInt(p[1], 10);
        if (lo < 0) lo = last + 1 + lo;
        if (hi < 0) hi = last + 1 + hi;
      } else {
        lo = hi = resolveMsgId(parseInt(s, 10));
      }
    }
    if (isNaN(lo)) lo = 0;
    if (isNaN(hi)) hi = last;
    var out = [];
    var ms = state.messages || [];
    for (var i = 0; i < ms.length; i++) {
      var m = ms[i];
      if (m.message_id < lo || m.message_id > hi) continue;
      if (option.role && option.role !== 'all' && m.role !== option.role) continue;
      if (option.hide_state === 'unhidden' && m.is_hidden) continue;
      if (option.hide_state === 'hidden' && !m.is_hidden) continue;
      out.push(publicMsg(m, !!option.include_swipes));
    }
    return out;
  }
  function normalizePatch(item) {
    var o = { message_id: resolveMsgId(item.message_id) };
    if (item.message !== undefined) o.message = String(item.message);
    if (item.name !== undefined) o.name = String(item.name);
    if (item.role !== undefined) o.role = String(item.role);
    if (item.is_hidden !== undefined) o.is_hidden = !!item.is_hidden;
    if (item.data !== undefined) o.data = clone(item.data);
    if (item.extra !== undefined) o.extra = clone(item.extra);
    if (item.swipes !== undefined) o.swipes = clone(item.swipes);
    if (item.swipe_id !== undefined) o.swipe_id = item.swipe_id;
    return o;
  }
  function setChatMessagesRaw(list, option) {
    if (!Array.isArray(list)) list = [list];
    var items = [], count = 0;
    for (var i = 0; i < list.length; i++) {
      var it = list[i];
      if (!it || it.message_id === undefined) continue;
      var patch = normalizePatch(it);
      items.push(patch);
      count++;
      var m = findMsg(patch.message_id);
      if (m) {
        if (patch.message !== undefined) m.message = patch.message;
        if (patch.name !== undefined) m.name = patch.name;
        if (patch.role !== undefined) m.role = patch.role;
        if (patch.is_hidden !== undefined) m.is_hidden = patch.is_hidden;
        if (patch.data !== undefined) { m.data = patch.data; state.variables.message[m.message_id] = patch.data; }
        if (patch.extra !== undefined) m.extra = patch.extra;
        if (patch.swipes !== undefined) m.swipes = patch.swipes;
        if (patch.swipe_id !== undefined) m.swipe_id = patch.swipe_id;
      }
    }
    if (!items.length) return Promise.resolve(0);
    return rpc('messages.set', { items: items }).then(function () { return count; });
  }
  function setChatMessageRaw(a, b, c) {
    if (a && typeof a === 'object') return setChatMessagesRaw([a], b);
    var patch = { message_id: b, message: String(a) };
    if (c && c.swipe_id !== undefined) patch.swipe_id = c.swipe_id;
    return setChatMessagesRaw([patch], c);
  }
  function createChatMessagesRaw(list, option) {
    option = option || {};
    if (!Array.isArray(list)) list = [list];
    var items = [];
    for (var i = 0; i < list.length; i++) {
      var it = list[i] || {};
      items.push({
        name: it.name !== undefined ? String(it.name) : undefined,
        role: it.role !== undefined ? String(it.role) : undefined,
        is_hidden: it.is_hidden !== undefined ? !!it.is_hidden : undefined,
        message: it.message !== undefined ? String(it.message) : '',
        data: clone(it.data || {}),
        extra: clone(it.extra || {})
      });
    }
    var pos = option.insert_before !== undefined ? option.insert_before : (option.insert_at !== undefined ? option.insert_at : 'end');
    if (typeof pos === 'number' && pos < 0) pos = resolveMsgId(pos);
    return rpc('messages.create', { items: items, position: pos });
  }
  function deleteChatMessagesRaw(ids, option) {
    if (!Array.isArray(ids)) ids = [ids];
    var resolved = [];
    for (var i = 0; i < ids.length; i++) {
      var id = resolveMsgId(ids[i]);
      if (resolved.indexOf(id) < 0) resolved.push(id);
    }
    state.messages = (state.messages || []).filter(function (m) { return resolved.indexOf(m.message_id) < 0; });
    return rpc('messages.delete', { ids: resolved }).then(function () {});
  }
  function getLastMessageId() { return (state.messages || []).length - 1; }
  function getCurrentMessageId() { return MODE === 'message' ? CURRENT_MSG_ID : -1; }

  // ---------------------------------------------------------------- macros
  function macroReplace(text) {
    if (typeof text !== 'string') return text;
    var s = text;
    s = s.replace(/\{\{\s*char\s*\}\}/gi, charName()).replace(/\{\{\s*user\s*\}\}/gi, userName());
    s = s.replace(/\{\{\s*getvar::([\s\S]*?)\s*\}\}/g, function (_, key) {
      key = key.trim();
      var v = getPath(state.variables.chat, key);
      if (v === undefined) v = getPath(state.variables.character, key);
      return v === undefined ? '' : toText(v);
    });
    s = s.replace(/\{\{\s*getglobalvar::([\s\S]*?)\s*\}\}/g, function (_, key) {
      var v = getPath(state.variables.global, key.trim());
      return v === undefined ? '' : toText(v);
    });
    s = s.replace(/\{\{\s*lastMessageId\s*\}\}/gi, String(getLastMessageId()));
    s = s.replace(/\{\{\s*newline\s*\}\}/gi, '\n');
    s = s.replace(/\{\{\s*(time|date|weekday|datetime)\s*\}\}/gi, function (_, kind) {
      var d = new Date(), k = kind.toLowerCase();
      if (k === 'date') return d.getFullYear() + '-' + ('0' + (d.getMonth() + 1)).slice(-2) + '-' + ('0' + d.getDate()).slice(-2);
      if (k === 'time') return ('0' + d.getHours()).slice(-2) + ':' + ('0' + d.getMinutes()).slice(-2);
      if (k === 'weekday') return ['周日', '周一', '周二', '周三', '周四', '周五', '周六'][d.getDay()];
      return d.toLocaleString();
    });
    s = s.replace(/\{\{\s*random::([\s\S]*?)\s*\}\}/gi, function (_, list) {
      var parts;
      try { parts = JSON.parse('[' + list + ']'); } catch (e) { parts = list.split(','); }
      return parts.length ? String(parts[Math.floor(Math.random() * parts.length)]).replace(/^\s+|\s+$/g, '') : '';
    });
    return s;
  }

  // ---------------------------------------------------------------- toastr (local overlay)
  var toastBox = null;
  function ensureToastBox() {
    if (toastBox && document.body) return toastBox;
    toastBox = document.createElement('div');
    toastBox.id = '__xuyu_toasts__';
    toastBox.style.cssText = 'position:fixed;left:0;right:0;bottom:14px;z-index:2147483646;display:flex;flex-direction:column;align-items:center;gap:6px;pointer-events:none;';
    if (document.body) document.body.appendChild(toastBox);
    return toastBox;
  }
  function toast(kind, text) {
    try {
      var box = ensureToastBox();
      var el = document.createElement('div');
      var bg = kind === 'error' ? 'rgba(40,40,48,.94)' : (kind === 'success' ? 'rgba(22,110,80,.94)' : 'rgba(40,40,48,.94)');
      el.style.cssText = 'max-width:82%;padding:8px 14px;border-radius:14px;color:#fff;font:13px/1.45 system-ui,sans-serif;background:' + bg + ';box-shadow:0 4px 16px rgba(0,0,0,.22);transition:opacity .3s;word-break:break-word;';
      el.textContent = String(text == null ? '' : text);
      box.appendChild(el);
      setTimeout(function () { el.style.opacity = '0'; setTimeout(function () { if (el.parentNode) el.parentNode.removeChild(el); }, 320); }, 3200);
    } catch (_) {}
  }
  var toastr = {
    info: function (m) { toast('info', m); }, success: function (m) { toast('success', m); },
    warning: function (m) { toast('warn', m); }, warn: function (m) { toast('warn', m); },
    error: function (m) { toast('error', m); }, clear: function () { if (toastBox) toastBox.innerHTML = ''; }
  };

  // ---------------------------------------------------------------- slash commands
  function splitPipe(command) {
    var parts = [], cur = '', quote = null, depth = 0;
    for (var i = 0; i < command.length; i++) {
      var ch = command[i];
      if (quote) { cur += ch; if (ch === quote && command[i - 1] !== '\\') quote = null; continue; }
      if (ch === '"' || ch === "'" || ch === '`') { quote = ch; cur += ch; continue; }
      if (ch === '{') depth++;
      if (ch === '}') depth = Math.max(0, depth - 1);
      if (ch === '|' && depth === 0) { parts.push(cur); cur = ''; continue; }
      cur += ch;
    }
    parts.push(cur);
    return parts;
  }
  function unquote(s) {
    s = String(s == null ? '' : s).replace(/^\s+|\s+$/g, '');
    if (s.length >= 2 && ((s[0] === '"' && s[s.length - 1] === '"') || (s[0] === "'" && s[s.length - 1] === "'") || (s[0] === '`' && s[s.length - 1] === '`'))) return s.slice(1, -1);
    return s;
  }
  function setVarCmd(kind, rest) {
    var m = rest.match(/^\s*([^=\s]+)\s*=\s*([\s\S]*)$/);
    if (!m) return '';
    var key = m[1], value = unquote(m[2]);
    var opt = { type: (kind === 'global') ? 'global' : 'chat' };
    var cur = getVariablesRaw(opt);
    if (kind === 'add') {
      var old = parseFloat(cur[key]); var add = parseFloat(value);
      cur[key] = isNaN(old) ? value : (isNaN(add) ? old : old + add);
    } else cur[key] = value;
    replaceVariablesRaw(cur, opt);
    return value;
  }
  function getVarCmd(kind, rest) {
    var key = rest.replace(/^\s+|\s+$/g, '');
    var opt = { type: (kind === 'global') ? 'global' : 'chat' };
    var cur = getVariablesRaw(opt);
    var v = getPath(cur, key);
    return v === undefined ? '' : toText(v);
  }
  function runSlashPart(part) {
    var s = String(part == null ? '' : part).trim();
    if (!s) return Promise.resolve('');
    if (s[0] !== '/') return Promise.resolve(s);
    var m = s.match(/^(\/[A-Za-z0-9_-]+)\s*([\s\S]*)$/);
    if (!m) return Promise.resolve(s);
    var name = m[1].toLowerCase(), rest = m[2];
    if (name === '/pass' || name === '/return') return Promise.resolve(rest);
    if (name === '/echo') { toast('info', rest); return Promise.resolve(rest); }
    if (name === '/send' || name === '/sendas' || name === '/message') {
      var text = unquote(rest.replace(/^[^|\s]+\s+/, function (x) { return x; }));
      if (!String(rest).trim()) return Promise.resolve('');
      var sendText = String(rest).trim();
      return rpc('chat.send', { text: sendText }).then(function () { return ''; }, function (e) { logErr(e); return ''; });
    }
    if (name === '/trigger' || name === '/triggerawait' || name === '/regenerate' || name === '/regen') {
      return rpc('chat.regenerate', {}).then(function () { return ''; }, function (e) { logErr(e); return ''; });
    }
    if (name === '/stop' || name === '/abort') {
      return rpc('chat.stop', {}).then(function () { return ''; });
    }
    if (name === '/set' || name === '/setvar') return Promise.resolve(setVarCmd('chat', rest));
    if (name === '/setglobalvar') return Promise.resolve(setVarCmd('global', rest));
    if (name === '/addvar') return Promise.resolve(setVarCmd('add', rest));
    if (name === '/getvar') return Promise.resolve(getVarCmd('chat', rest));
    if (name === '/getglobalvar') return Promise.resolve(getVarCmd('global', rest));
    if (name === '/sys' || name === '/comment') return Promise.resolve('');
    if (name === '/hide') {
      var last = getLastMessageId();
      if (last >= 0) return setChatMessagesRaw([{ message_id: last, is_hidden: true }]).then(function () { return ''; });
      return Promise.resolve('');
    }
    if (name === '/unhide') {
      var lid = getLastMessageId();
      if (lid >= 0) return setChatMessagesRaw([{ message_id: lid, is_hidden: false }]).then(function () { return ''; });
      return Promise.resolve('');
    }
    return Promise.resolve('');
  }
  function triggerSlash(command) {
    command = String(command == null ? '' : command);
    var parts = splitPipe(command);
    var chain = Promise.resolve('');
    parts.forEach(function (part) {
      chain = chain.then(function (prev) {
        return runSlashPart(part.replace(/\{\{\s*pipe\s*\}\}/g, prev));
      });
    });
    return chain.catch(function (e) { logErr(e); return ''; });
  }

  // ---------------------------------------------------------------- MVU shim
  var Mvu = {
    getMvuData: function (option) {
      option = option || {};
      var type = option.type || 'message';
      var vars = type === 'message'
        ? getVariablesRaw({ type: 'message', message_id: option.message_id === undefined || option.message_id === null ? -1 : option.message_id })
        : getVariablesRaw({ type: type });
      vars = vars || {};
      var chatVars = getVariablesRaw({ type: 'chat' }) || {};
      var out = clone(vars) || {};
      if (out.stat_data === undefined) out.stat_data = clone(chatVars.stat_data || {});
      if (out.display_data === undefined) out.display_data = clone(chatVars.display_data || out.stat_data || {});
      if (out.initialized_lorebooks === undefined) out.initialized_lorebooks = clone(chatVars.initialized_lorebooks || {});
      return out;
    },
    replaceMvuData: function (data, option) {
      option = option || {};
      var type = option.type || 'message';
      var mid = option.message_id === undefined || option.message_id === null ? -1 : option.message_id;
      var vars = type === 'message' ? getVariablesRaw({ type: 'message', message_id: mid }) : getVariablesRaw({ type: type });
      vars = clone(vars) || {};
      if (data && typeof data === 'object') {
        for (var k in data) if (Object.prototype.hasOwnProperty.call(data, k)) vars[k] = clone(data[k]);
      }
      if (type === 'message') replaceVariablesRaw(vars, { type: 'message', message_id: mid });
      else if (type === 'chat' || type === 'global' || type === 'character' || type === 'script') replaceVariablesRaw(vars, { type: type, script_id: option.script_id });
      return Promise.resolve();
    },
    parseMessage: function (message, old_data) {
      // 宿主已在消息完成时解析 _.set 等命令；前端调用时返回原数据即可
      return Promise.resolve(old_data);
    },
    events: {
      VARIABLE_INITIALIZED: 'mag_variable_initiailized',
      VARIABLE_UPDATE_STARTED: 'mag_variable_update_started',
      VARIABLE_UPDATE_ENDED: 'mag_variable_update_ended',
      VARIABLE_UPDATE_FAILED: 'mag_variable_update_failed',
      COMMAND_PARSED: 'mag_command_parsed',
      BEFORE_MESSAGE_UPDATE: 'mag_before_message_update'
    },
    isDuringGenerating: function () { return !!state.streaming; }
  };

  // ---------------------------------------------------------------- SillyTavern facade
  var eventTypes = {
    APP_READY: 'app_ready', APP_INITIALIZED: 'app_initialized',
    MESSAGE_SENT: 'message_sent', MESSAGE_RECEIVED: 'message_received', MESSAGE_EDITED: 'message_edited',
    MESSAGE_DELETED: 'message_deleted', MESSAGE_SWIPED: 'message_swiped', MESSAGE_SWIPE_DELETED: 'message_swipe_deleted',
    MESSAGE_UPDATED: 'message_updated', CHAT_CHANGED: 'chat_id_changed', CHAT_CREATED: 'chat_created',
    GENERATION_STARTED: 'generation_started', GENERATION_STOPPED: 'generation_stopped', GENERATION_ENDED: 'generation_ended',
    GENERATION_AFTER_COMMANDS: 'generation_after_commands', STREAM_TOKEN_RECEIVED: 'stream_token_received',
    CHARACTER_MESSAGE_RENDERED: 'character_message_rendered', USER_MESSAGE_RENDERED: 'user_message_rendered',
    CHAT_COMPLETION_SETTINGS_READY: 'chat_completion_settings_ready', WORLD_INFO_ACTIVATED: 'world_info_activated',
    PRESET_CHANGED: 'preset_changed', MESSAGE_IFRAME_RENDER_STARTED: 'message_iframe_render_started',
    MESSAGE_IFRAME_RENDER_ENDED: 'message_iframe_render_ended'
  };
  var iframeEvents = {
    MESSAGE_IFRAME_RENDER_STARTED: 'message_iframe_render_started',
    MESSAGE_IFRAME_RENDER_ENDED: 'message_iframe_render_ended',
    GENERATION_ENDED: 'js_generation_ended',
    STREAM_TOKEN_RECEIVED_INCREMENTALLY: 'js_stream_token_received_incrementally',
    STREAM_TOKEN_RECEIVED_FULLY: 'js_stream_token_received_fully'
  };
  function stChat() {
    return (state.messages || []).map(function (m) {
      return {
        mes: m.message, is_user: m.role === 'user', is_system: m.role === 'system', name: m.name, send_date: '',
        swipes: clone(m.swipes || [m.message]), swipe_id: m.swipe_id || 0, extra: clone(m.extra || {}),
        variables: clone(m.data || {}), data: clone(m.data || {}), is_hidden: !!m.is_hidden
      };
    });
  }
  function extSettings() {
    try { return JSON.parse(localStorage.getItem('xuyu_ext_settings') || '{}'); } catch (e) { return {}; }
  }
  function saveExtSettings() {
    try { localStorage.setItem('xuyu_ext_settings', JSON.stringify(extensionSettings)); } catch (e) {}
  }
  var extensionSettings = extSettings();
  var chatCompletionSettings = {};
  var eventSource = {
    on: eventOn, once: eventOnce, emit: eventEmit, removeListener: eventRemoveListener,
    makeFirst: eventMakeFirst, makeLast: eventMakeLast, clearEvent: eventClearEvent, clearAll: eventClearAll
  };
  function getContext() {
    return {
      chatId: state.chatId || '', chat: stChat(), characters: [BOOT.character || {}], characterId: 0,
      name1: userName(), name2: charName(), charactersList: [BOOT.character || {}],
      chat_metadata: { variables: clone(state.variables.chat || {}), world: null },
      chatMetadata: { variables: clone(state.variables.chat || {}), world: null },
      eventSource: eventSource, eventTypes: eventTypes, events: eventTypes,
      extensionSettings: extensionSettings, chatCompletionSettings: chatCompletionSettings,
      saveSettingsDebounced: function () { saveExtSettings(); },
      getCharacterCardFields: function () { return BOOT.charFields || {}; },
      getCurrentChatId: function () { return state.chatId || ''; },
      substituteParams: macroReplace, messageFormatting: function (t) { return t; },
      saveChat: function () { return Promise.resolve(); }, saveMetadata: function () { return Promise.resolve(); },
      this_chid: 0, characters_: null, groups: [], groupId: null, powerUserSettings: {},
      loadWorldInfo: function () { return Promise.resolve(null); },
      SlashCommandParser: { commands: [], addCommandObject: function (c) { this.commands.push(c); } },
      SlashCommand: { fromProps: function (p) { return p; } }
    };
  }
  var SillyTavern = {
    getContext: getContext,
    eventSource: eventSource, event_types: eventTypes,
    saveSettingsDebounced: function () { saveExtSettings(); },
    getCharacters: function () { return [BOOT.character || {}]; },
    getCurrentChatId: function () { return state.chatId || ''; },
    substituteParams: macroReplace
  };
  window.SillyTavern = SillyTavern;
  window.eventSource = eventSource;
  window.event_types = eventTypes;
  window.extension_settings = extensionSettings;
  window.tavern_events = eventTypes;
  window.iframe_events = iframeEvents;
  window.chat = stChat();
  window.name1 = userName();
  window.name2 = charName();
  window.toastr = toastr;
  window.toast = toast;

  // ---------------------------------------------------------------- TavernHelper surface
  function getScriptId() { return SCRIPT_ID || ''; }
  function getScriptName() { return (BOOT.scriptInfo && BOOT.scriptInfo.name) || ''; }
  function getScriptInfo() { return clone(BOOT.scriptInfo || { id: getScriptId(), name: getScriptName(), info: '', content: '', enabled: true, button: { enabled: false, buttons: [] } }); }
  function getCharData(name) {
    if (name !== undefined && name !== null && String(name) !== charName()) return null;
    return clone(BOOT.character || null);
  }
  function getCharAvatarPath() { return (BOOT.avatars && BOOT.avatars.char) || ''; }
  function getUserAvatarPath() { return (BOOT.avatars && BOOT.avatars.user) || ''; }
  function getIframeName() { return MODE === 'script' ? 'TH-script-' + getScriptId() : 'TH-message-' + getCurrentMessageId(); }
  function getWorldbook() { return []; }

  function regexSourceCode(source) {
    if (source === undefined || source === null) return 0;
    if (typeof source === 'number') return source;
    var v = String(source).toLowerCase();
    if (v === 'user_input') return 1;
    if (v === 'ai_output') return 2;
    if (v === 'slash_command') return 3;
    if (v === 'world_info') return 5;
    if (v === 'reasoning') return 6;
    return parseInt(v, 10) || 0;
  }
  function regexDestinationName(destination) {
    if (destination === undefined || destination === null) return '';
    var v = String(destination).toLowerCase();
    if (v === 'display' || v === '1') return 'display';
    if (v === 'prompt' || v === '2') return 'prompt';
    return v;
  }
  /** TavernHelper.formatAsTavernRegexedString: apply the active preset/card regex scripts in JS. */
  function formatAsTavernRegexedString(text, source, destination) {
    var out = String(text == null ? '' : text);
    var list = BOOT.regexScripts || [];
    var src = regexSourceCode(source);
    var dst = regexDestinationName(destination);
    for (var i = 0; i < list.length; i++) {
      var sc = list[i] || {};
      if (sc.disabled || !sc.findRegex) continue;
      var placements = Array.isArray(sc.placement) ? sc.placement : [];
      if (src && placements.length && placements.map(Number).indexOf(src) < 0) continue;
      if (dst === 'display' && sc.promptOnly) continue;
      if (dst === 'prompt' && sc.markdownOnly) continue;
      var pattern = String(sc.findRegex);
      if (sc.substituteRegex === 1 || sc.substituteRegex === 2) pattern = macroReplace(pattern);
      var literal = /^\/([\s\S]*)\/([a-z]*)$/i.exec(pattern);
      var body = literal ? literal[1] : pattern;
      var flags = literal ? (literal[2] || '') : 'g';
      try {
        var re = new RegExp(body, flags);
        var rep = String(sc.replaceString == null ? '' : sc.replaceString).replace(/\{\{match\}\}/g, '$$&');
        out = out.replace(re, rep);
      } catch (_) { continue; }
      var trims = Array.isArray(sc.trimStrings) ? sc.trimStrings : [];
      for (var t = 0; t < trims.length; t++) {
        if (trims[t]) out = out.split(String(trims[t])).join('');
      }
    }
    return out;
  }

  var TavernHelper = {
    getVariables: getVariablesRaw,
    replaceVariables: replaceVariablesRaw,
    updateVariablesWith: updateVariablesWithRaw,
    insertOrAssignVariables: insertOrAssignRaw,
    insertVariables: insertRaw,
    deleteVariable: deleteVariableRaw,
    getAllVariables: getAllVariablesRaw,
    getChatMessages: getChatMessages,
    setChatMessages: setChatMessagesRaw,
    setChatMessage: setChatMessageRaw,
    createChatMessages: createChatMessagesRaw,
    deleteChatMessages: deleteChatMessagesRaw,
    getLastMessageId: getLastMessageId,
    getCurrentMessageId: getCurrentMessageId,
    triggerSlash: triggerSlash,
    eventOn: eventOn,
    eventOnce: eventOnce,
    eventEmit: eventEmit,
    eventEmitAndWait: eventEmit,
    eventMakeFirst: eventMakeFirst,
    eventMakeLast: eventMakeLast,
    eventRemoveListener: eventRemoveListener,
    eventClearEvent: eventClearEvent,
    eventClearListener: eventClearListener,
    eventClearAll: eventClearAll,
    eventOnButton: eventOn,
    substitudeMacros: macroReplace,
    substituteParams: macroReplace,
    getCharacterNames: function () { return [charName()]; },
    getCharacterIds: function () { return [BOOT.characterId || '']; },
    getCurrentCharacterName: function () { return charName(); },
    getCurrentCharacterId: function () { return BOOT.characterId || ''; },
    getCharData: getCharData,
    getCharacter: function (name) { return Promise.resolve(getCharData(name)); },
    getCharAvatarPath: getCharAvatarPath,
    getUserAvatarPath: getUserAvatarPath,
    getIframeName: getIframeName,
    getMessageId: function () { return getCurrentMessageId(); },
    reloadIframe: function () { location.reload(); },
    formatAsDisplayedMessage: function (text) { return macroReplace(String(text == null ? '' : text)); },
    formatAsTavernRegexedString: formatAsTavernRegexedString,
    getScriptId: getScriptId,
    getScriptName: getScriptName,
    getScriptInfo: getScriptInfo,
    replaceScriptInfo: function (info) { BOOT.scriptInfo = clone(info); },
    getScriptButtons: function () { return (BOOT.scriptInfo && BOOT.scriptInfo.button && BOOT.scriptInfo.button.buttons) || []; },
    getWorldbook: getWorldbook,
    getLorebook: getWorldbook,
    getWorldbookNames: function () { return []; },
    getLorebookNames: function () { return []; },
    getTavernRegexes: function () { return clone(BOOT.regexScripts || []); },
    isCharacterTavernRegexesEnabled: function () { return true; },
    getTavernHelperVersion: function () { return '4.11.3 (xuyu)'; },
    getTavernVersion: function () { return '1.12.0 (xuyu)'; },
    getPresetNames: function () { return BOOT.presetName ? [String(BOOT.presetName)] : []; },
    getModelList: function () { return Promise.resolve([]); },
    generate: function () { return Promise.reject(new Error('generate is not supported in this build')); },
    generateRaw: function () { return Promise.reject(new Error('generate is not supported in this build')); },
    Mvu: Mvu,
    SillyTavern: SillyTavern,
    tavern_events: eventTypes,
    event_types: eventTypes,
    iframe_events: iframeEvents,
    iframe: {
      self: function () { return getIframeName(); },
      list: function () { return [getIframeName()]; },
      broadcast: function () { return Promise.resolve(); },
      emitTo: function () { return Promise.resolve(); }
    }
  };
  window.TavernHelper = TavernHelper;
  ['getVariables', 'replaceVariables', 'updateVariablesWith', 'insertOrAssignVariables', 'insertVariables', 'deleteVariable',
    'getAllVariables', 'getChatMessages', 'setChatMessages', 'setChatMessage', 'createChatMessages', 'deleteChatMessages',
    'getLastMessageId', 'getCurrentMessageId', 'triggerSlash', 'eventOn', 'eventOnce', 'eventEmit', 'eventEmitAndWait',
    'eventMakeFirst', 'eventMakeLast', 'eventRemoveListener', 'eventClearEvent', 'eventClearListener', 'eventClearAll',
    'eventOnButton', 'substitudeMacros', 'getCharData', 'getCharacter', 'getCharAvatarPath', 'getUserAvatarPath',
    'getIframeName', 'getMessageId', 'reloadIframe', 'formatAsDisplayedMessage', 'formatAsTavernRegexedString',
    'getCharacterNames', 'getCharacterIds', 'getCurrentCharacterName', 'getCurrentCharacterId', 'getScriptId',
    'getScriptName', 'getScriptInfo', 'getWorldbook', 'getLorebook', 'getTavernHelperVersion', 'getTavernVersion'
  ].forEach(function (name) {
    try { window[name] = TavernHelper[name]; } catch (_) {}
  });
  window.Mvu = Mvu;

  // ---------------------------------------------------------------- card scripts (script host mode)
  function normalizeButtons(list) {
    if (!Array.isArray(list)) return [];
    var out = [];
    for (var i = 0; i < list.length; i++) {
      var b = list[i];
      if (!b) continue;
      if (typeof b === 'string') { out.push({ name: b, visible: true }); continue; }
      var name = b.name !== undefined ? b.name : b.button_name;
      if (name === undefined || name === null || name === '') continue;
      out.push({ name: String(name), visible: b.visible === undefined ? true : !!b.visible });
    }
    return out;
  }
  function makeScriptScope(sc) {
    var bound = {};
    bound.getScriptId = function () { return sc.id; };
    bound.getScriptName = function () { return sc.name || ''; };
    bound.getScriptInfo = function () { return { id: sc.id, name: sc.name || '', info: sc.info || '', content: '', enabled: true }; };
    bound.replaceScriptInfo = function (info) { if (info && info.name) sc.name = info.name; if (info && info.info !== undefined) sc.info = info.info; };
    bound.getScriptButtons = function () { return sc.buttons || []; };
    bound.replaceScriptButtons = function (list) {
      sc.buttons = normalizeButtons(list);
      rpc('script.buttons', { scriptId: sc.id, buttons: sc.buttons }).catch(logErr);
    };
    bound.updateScriptButtonsWith = function (fn) {
      var next = fn(clone(sc.buttons || []));
      if (next && typeof next.then === 'function') return next.then(function (v) { bound.replaceScriptButtons(v); return clone(v); });
      bound.replaceScriptButtons(next);
      return clone(next);
    };
    bound.appendInexistentScriptButtons = function (list) {
      var cur = (sc.buttons || []).slice();
      normalizeButtons(list).forEach(function (b) {
        var exists = false;
        for (var i = 0; i < cur.length; i++) if (cur[i].name === b.name) exists = true;
        if (!exists) cur.push(b);
      });
      bound.replaceScriptButtons(cur);
    };
    bound.getButtonEvent = function (name) { return String(sc.id) + '_' + String(name); };
    bound.eventOnButton = function (name, fn) { return eventOn(String(sc.id) + '_' + String(name), fn); };
    bound.getVariables = function (option) {
      option = option || {};
      if (!option.type || option.type === 'script') {
        var o = {};
        for (var k in option) if (Object.prototype.hasOwnProperty.call(option, k)) o[k] = option[k];
        o.type = 'script';
        o.script_id = o.script_id || sc.id;
        return getVariablesRaw(o);
      }
      return getVariablesRaw(option);
    };
    bound.replaceVariables = function (vars, option) {
      option = option || {};
      if (!option.type || option.type === 'script') {
        var o = {};
        for (var k in option) if (Object.prototype.hasOwnProperty.call(option, k)) o[k] = option[k];
        o.type = 'script';
        o.script_id = o.script_id || sc.id;
        option = o;
      }
      return replaceVariablesRaw(vars, option);
    };
    bound.updateVariablesWith = function (fn, option) {
      option = option || {};
      if (!option.type || option.type === 'script') {
        var o = {};
        for (var k in option) if (Object.prototype.hasOwnProperty.call(option, k)) o[k] = option[k];
        o.type = 'script';
        o.script_id = o.script_id || sc.id;
        option = o;
      }
      return updateVariablesWithRaw(fn, option);
    };
    if (typeof Proxy === 'undefined') {
      for (var k in window) { try { if (!(k in bound)) bound[k] = window[k]; } catch (_) {} }
      bound.window = window;
      bound.document = window.document;
      return bound;
    }
    return new Proxy(bound, {
      has: function (target, key) {
        if (key === Symbol.unscopables) return false;
        return true;
      },
      get: function (target, key) {
        if (key === Symbol.unscopables) return undefined;
        if (key in target) return target[key];
        var v = window[key];
        if (typeof v === 'function' && (key === 'setTimeout' || key === 'setInterval' || key === 'clearTimeout' || key === 'clearInterval' || key === 'requestAnimationFrame' || key === 'cancelAnimationFrame' || key === 'fetch')) {
          try { return v.bind(window); } catch (_) { return v; }
        }
        return v;
      },
      set: function (target, key, value) {
        if (key in target) { target[key] = value; return true; }
        try { window[key] = value; return true; } catch (_) { target[key] = value; return true; }
      }
    });
  }
  var AsyncFunction = Object.getPrototypeOf(function () {}).constructor;
  function runCardScript(sc) {
    var scope = makeScriptScope(sc);
    var code = 'with (__scope) { return (async function () {\n' + String(sc.content || '') + '\n}).call(window); }';
    try {
      var fn = new AsyncFunction('__scope', code);
      var result = fn(scope);
      if (result && typeof result.catch === 'function') result.catch(function (e) {
        logErr('脚本「' + (sc.name || sc.id) + '」：' + ((e && e.message) || e));
      });
    } catch (e) {
      logErr('脚本「' + (sc.name || sc.id) + '」启动失败：' + ((e && e.message) || e));
    }
  }
  function startScripts() {
    var list = BOOT.scripts || [];
    for (var i = 0; i < list.length; i++) {
      if (list[i] && list[i].enabled !== false) runCardScript(list[i]);
    }
  }

  // ---------------------------------------------------------------- boot
  function boot() {
    if (MODE === 'message') {
      try { document.dispatchEvent(new Event('message_iframe_render_started')); } catch (_) {}
      eventEmit('message_iframe_render_started', getIframeName());
    } else {
      // Card scripts share one host: run each enabled script in its own async wrapper.
      startScripts();
    }
    // Let inline <script> tags of the user HTML finish first, then announce readiness.
    setTimeout(function () {
      eventEmit('app_ready');
      post('ready', { mode: MODE, iframe: getIframeName() });
      measureNow();
    }, 0);
  }
  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', function () { startResize(); });
  } else {
    startResize();
  }
  boot();
})();