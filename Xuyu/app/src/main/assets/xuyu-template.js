/*
 * Xuyu 提示词模板兼容层（ST-Prompt-Template / EJS 子集）
 * ------------------------------------------------------------------
 * 运行在隐藏 WebView 中，使用真实 JavaScript 引擎执行角色卡 / 世界书 / 消息里的 `<% ... %>`。
 * 与 Kotlin 宿主通过 XuyuHost.postMessage 通信：宿主调用 window.__xuyuTemplateRender(reqJson)，
 * 本脚本处理完毕后回传 {op:'template.result', rid, payload}。
 *
 * 兼容范围：EJS 标签（<% %> / <%= %> / <%- %> / <%# %> / -%> / <%_ _%>）、
 * variables / getvar / setvar / incvar / decvar / delvar / insvar 及其作用域别名、
 * getChatMessages / getChatMessage / getwi / getchar / getpreset / print / define / evalTemplate /
 * parseJSON / jsonPatch / patchVariables / matchChatMessages / execute(简单命令) / _ (lodash 精简) /
 * toastr / SillyTavern.getContext() 精简门面，以及 generate / render 两种运行阶段。
 */
(function () {
  // 注意：XuyuHost 是 WebView 注入的 Java 桥对象，不能对其方法调用 .bind()（宿主对象不是普通 JS Function）
  function post(obj) {
    try {
      if (window.XuyuHost && typeof window.XuyuHost.postMessage === 'function') {
        window.XuyuHost.postMessage(JSON.stringify(obj));
      }
    } catch (_) {}
  }

  // ---------------------------------------------------------------- 基础工具
  function isObj(v) { return v !== null && typeof v === 'object' && !Array.isArray(v); }
  function isArr(v) { return Array.isArray(v); }
  function clone(v) {
    if (v === undefined || v === null || typeof v !== 'object') return v;
    try { return JSON.parse(JSON.stringify(v)); } catch (_) { return v; }
  }
  function deepMerge(target, source) {
    if (source === undefined) return target;
    if (isObj(target) && isObj(source)) {
      Object.keys(source).forEach(function (k) {
        var sv = source[k];
        if (sv === undefined) return;
        if (isObj(sv) && isObj(target[k])) deepMerge(target[k], sv);
        else if (isArr(sv) && isArr(target[k])) target[k] = mergeArray(target[k], sv);
        else target[k] = clone(sv);
      });
      return target;
    }
    return clone(source);
  }
  function mergeArray(a, b) {
    var out = a.slice();
    for (var i = 0; i < b.length; i++) {
      if (isObj(b[i]) && isObj(out[i])) out[i] = deepMerge(clone(out[i]), b[i]);
      else if (isArr(b[i]) && isArr(out[i])) out[i] = mergeArray(out[i], b[i]);
      else out[i] = clone(b[i]);
    }
    return out;
  }
  function pathTokens(path) {
    if (path === null || path === undefined) return [];
    var s = String(path);
    if (s === '') return [];
    // 支持 a.b[0].c 以及纯点路径
    var out = [];
    var re = /[^.[\]]+|\[(\d+)\]/g;
    var m;
    while ((m = re.exec(s)) !== null) {
      if (m[1] !== undefined) out.push(Number(m[1]));
      else out.push(m[0]);
    }
    return out;
  }
  function getPath(obj, path) {
    if (path === null || path === undefined || path === '') return obj;
    var toks = pathTokens(path);
    var cur = obj;
    for (var i = 0; i < toks.length; i++) {
      if (cur === null || cur === undefined) return undefined;
      cur = cur[toks[i]];
    }
    return cur;
  }
  function setPath(obj, path, value) {
    if (path === null || path === undefined || path === '') return value;
    var toks = pathTokens(path);
    if (!isObj(obj) && !isArr(obj)) obj = {};
    var cur = obj;
    for (var i = 0; i < toks.length - 1; i++) {
      var t = toks[i], next = toks[i + 1];
      if (cur[t] === null || cur[t] === undefined || typeof cur[t] !== 'object') {
        cur[t] = typeof next === 'number' ? [] : {};
      }
      cur = cur[t];
    }
    cur[toks[toks.length - 1]] = value;
    return obj;
  }
  function unsetPath(obj, path) {
    if (path === null || path === undefined || path === '') return false;
    var toks = pathTokens(path);
    var cur = obj;
    for (var i = 0; i < toks.length - 1; i++) {
      if (cur === null || cur === undefined) return false;
      cur = cur[toks[i]];
    }
    if (cur === null || cur === undefined) return false;
    var last = toks[toks.length - 1];
    if (isArr(cur) && typeof last === 'number') {
      if (last < 0 || last >= cur.length) return false;
      cur.splice(last, 1);
      return true;
    }
    if (Object.prototype.hasOwnProperty.call(cur, last)) { delete cur[last]; return true; }
    return false;
  }
  function toStr(v) {
    if (v === undefined || v === null) return '';
    if (typeof v === 'string') return v;
    if (typeof v === 'object') { try { return JSON.stringify(v); } catch (_) { return String(v); } }
    return String(v);
  }
  function escapeHtml(s) {
    return String(s)
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;')
      .replace(/'/g, '&#39;');
  }
  function safeStringify(v) {
    var seen = new WeakSet();
    try {
      return JSON.stringify(v, function (k, val) {
        if (typeof val === 'object' && val !== null) {
          if (seen.has(val)) return undefined;
          seen.add(val);
        }
        return val;
      });
    } catch (_) { return 'null'; }
  }

  // ---------------------------------------------------------------- 运行状态
  var currentBoot = null;
  var variablesCache = {};
  var globalVars = {};
  var localVars = {};
  var characterVars = {};
  var initialVars = {};
  var pendingMessageVars = null;
  var messageVars = {};        // floorIndex -> object
  var chatMessages = [];        // [{id, role, name, message, data}]
  var loreEntries = [];
  var charData = {};
  var presetPrompts = [];
  var ctxMeta = {};
  var extraDefs = {};           // define() 定义的常量/函数
  var extraBuiltins = {};       // 脚本主动 define 的内置函数
  var activeMessageId = -1;
  var cacheMergeCount = 0;
  var dirtyGlobal = false;
  var dirtyLocal = false;
  var dirtyMessages = {};
  var activeMode = 'generate';
  var evalDepth = 0;
  var activeScope = null;
  var logLines = [];

  function setDirty(scope, idx) {
    if (scope === 'global') dirtyGlobal = true;
    else if (scope === 'local') dirtyLocal = true;
    else if (scope === 'message') dirtyMessages[String(idx)] = true;
  }

  function rebuildCache() {
    var merged = {};
    deepMerge(merged, clone(globalVars));
    deepMerge(merged, clone(characterVars));
    deepMerge(merged, clone(initialVars));
    deepMerge(merged, clone(localVars));
    for (var i = 0; i < chatMessages.length && i < cacheMergeCount; i++) {
      var mv = messageVars[chatMessages[i].id];
      if (isObj(mv)) deepMerge(merged, clone(mv));
    }
    variablesCache = merged;
    return merged;
  }

  function normFloor(id) {
    var n = Number(id);
    if (!isFinite(n)) return -1;
    if (n < 0) n = chatMessages.length + n;
    return n;
  }

  function resolveMessageIndex(withMsg, indexOpt) {
    if (withMsg && typeof withMsg === 'object') {
      if (withMsg.id !== undefined && withMsg.id !== null) return normFloor(withMsg.id);
      var role = withMsg.role && withMsg.role !== 'any' ? withMsg.role : null;
      for (var i = chatMessages.length - 1; i >= 0; i--) {
        if (!role || chatMessages[i].role === role) return chatMessages[i].id;
      }
      return -1;
    }
    if (indexOpt !== undefined && indexOpt !== null) return normFloor(indexOpt);
    return activeMessageId;
  }

  function messageTreeFor(idx) {
    if (idx < 0) {
      if (!pendingMessageVars) pendingMessageVars = {};
      return pendingMessageVars;
    }
    if (!messageVars[idx]) messageVars[idx] = {};
    return messageVars[idx];
  }

  function treeForScope(scope, opts) {
    switch (scope) {
      case 'global': return globalVars;
      case 'local': return localVars;
      case 'character': return characterVars;
      case 'initial': return initialVars;
      case 'message': return messageTreeFor(resolveMessageIndex(opts && opts.withMsg, opts && opts.index));
      default: return variablesCache;
    }
  }

  function cacheAssign(key, value) {
    if (key === null || key === undefined || key === '') {
      if (isObj(value)) {
        Object.keys(variablesCache).forEach(function (k) { delete variablesCache[k]; });
        deepMerge(variablesCache, clone(value));
      }
      return;
    }
    setPath(variablesCache, key, clone(value));
  }

  // ---------------------------------------------------------------- 变量 API
  var SCOPES = ['global', 'local', 'message', 'cache', 'initial', 'character'];
  var FLAGS = ['nx', 'xx', 'n', 'nxs', 'xxs'];
  var RESULTS = ['old', 'new', 'fullcache'];

  function parseOptions(opts) {
    if (opts === undefined || opts === null) return {};
    if (typeof opts === 'string') {
      if (SCOPES.indexOf(opts) >= 0) return { scope: opts, outscope: opts };
      if (opts === 'old' || opts === 'new' || opts === 'fullcache') return { results: opts };
      return { flags: opts };
    }
    if (typeof opts === 'object') return opts;
    return {};
  }

  function readScope(opts, defScope) {
    if (opts.scope) return opts.scope;
    if (opts.outscope) return opts.outscope;
    return defScope;
  }

  function getvar(key, options) {
    var opts = parseOptions(options);
    var scope = readScope(opts, 'cache');
    var tree = treeForScope(scope, opts);
    var val = (key === null || key === undefined) ? tree : getPath(tree, key);
    if (val === undefined) return opts.defaults;
    return opts.clone ? clone(val) : val;
  }
  function setvar(key, value, options) {
    var opts = parseOptions(options);
    var scope = readScope(opts, 'message');
    var flags = opts.flags || 'n';
    var results = opts.results || 'new';
    var oldVal = (key === null || key === undefined) ? clone(variablesCache) : getPath(variablesCache, key);
    if (flags === 'nx' && oldVal !== undefined) return undefined;
    if (flags === 'xx' && oldVal === undefined) return undefined;
    var tree = treeForScope(scope, opts);
    if (flags === 'nxs' && (key === null ? Object.keys(tree).length > 0 : getPath(tree, key) !== undefined)) return undefined;
    if (flags === 'xxs' && (key === null ? Object.keys(tree).length === 0 : getPath(tree, key) === undefined)) return undefined;

    var current = (key === null || key === undefined) ? tree : getPath(tree, key);
    var newVal = value;
    if (opts.merge && isObj(current) && isObj(value)) newVal = deepMerge(clone(current), value);

    if (scope === 'cache') {
      if (key === null || key === undefined) {
        if (isObj(newVal)) {
          Object.keys(variablesCache).forEach(function (k) { delete variablesCache[k]; });
          deepMerge(variablesCache, clone(newVal));
        }
      } else {
        setPath(variablesCache, key, clone(newVal));
      }
    } else {
      if (key === null || key === undefined) {
        if (isObj(newVal)) {
          Object.keys(tree).forEach(function (k) { delete tree[k]; });
          deepMerge(tree, clone(newVal));
        }
      } else {
        setPath(tree, key, clone(newVal));
      }
      setDirty(scope, resolveMessageIndex(opts.withMsg, opts.index));
      cacheAssign(key, newVal);
    }
    if (results === 'old') return oldVal;
    if (results === 'fullcache') return variablesCache;
    return newVal;
  }
  function getLocalVar(key, options) { return getvar(key, Object.assign({}, parseOptions(options), { scope: 'local' })); }
  function getGlobalVar(key, options) { return getvar(key, Object.assign({}, parseOptions(options), { scope: 'global' })); }
  function getMessageVar(key, options) { return getvar(key, Object.assign({}, parseOptions(options), { scope: 'message' })); }
  function setLocalVar(key, value, options) { return setvar(key, value, Object.assign({}, parseOptions(options), { scope: 'local' })); }
  function setGlobalVar(key, value, options) { return setvar(key, value, Object.assign({}, parseOptions(options), { scope: 'global' })); }
  function setMessageVar(key, value, options) { return setvar(key, value, Object.assign({}, parseOptions(options), { scope: 'message' })); }

  function incvar(key, value, options) {
    if (typeof value === 'object' && value !== null) { options = value; value = 1; }
    if (value === undefined || value === null) value = 1;
    var opts = parseOptions(options);
    var inScope = opts.inscope || opts.scope || 'cache';
    var outScope = opts.outscope || opts.scope || 'message';
    var base = getvar(key, { scope: inScope, withMsg: opts.withMsg, index: opts.index });
    var num = Number(base === undefined ? (opts.defaults !== undefined ? opts.defaults : 0) : base);
    if (!isFinite(num)) num = 0;
    num += Number(value);
    if (opts.min !== undefined && opts.min !== null && num < opts.min) num = opts.min;
    if (opts.max !== undefined && opts.max !== null && num > opts.max) num = opts.max;
    return setvar(key, num, Object.assign({}, opts, { scope: outScope }));
  }
  function decvar(key, value, options) {
    if (typeof value === 'object' && value !== null) { options = value; value = 1; }
    if (value === undefined || value === null) value = 1;
    return incvar(key, -Number(value), options);
  }
  function incLocalVar(key, value, options) { return incvar(key, value, Object.assign({}, parseOptions(options), { outscope: 'local' })); }
  function incGlobalVar(key, value, options) { return incvar(key, value, Object.assign({}, parseOptions(options), { outscope: 'global' })); }
  function incMessageVar(key, value, options) { return incvar(key, value, Object.assign({}, parseOptions(options), { outscope: 'message' })); }
  function decLocalVar(key, value, options) { return decvar(key, value, Object.assign({}, parseOptions(options), { outscope: 'local' })); }
  function decGlobalVar(key, value, options) { return decvar(key, value, Object.assign({}, parseOptions(options), { outscope: 'global' })); }
  function decMessageVar(key, value, options) { return decvar(key, value, Object.assign({}, parseOptions(options), { outscope: 'message' })); }

  function delvar(key, index, options) {
    if (typeof index === 'object' && index !== null) { options = index; index = undefined; }
    var opts = parseOptions(options);
    var scope = readScope(opts, 'message');
    var tree = treeForScope(scope, opts);
    var oldVal = getPath(tree, key);
    if (oldVal === undefined) return undefined;
    if (index === undefined || index === null) unsetPath(tree, key);
    else if (isArr(oldVal)) oldVal.splice(Number(index), 1);
    else if (typeof oldVal === 'string') {
      var s = String(oldVal), i = Number(index);
      setPath(tree, key, s.slice(0, i) + s.slice(i + 1));
    } else if (isObj(oldVal)) delete oldVal[String(index)];
    if (scope !== 'cache') setDirty(scope, resolveMessageIndex(opts.withMsg, opts.index));
    unsetPath(variablesCache, key);
    return opts.results === 'old' ? oldVal : (opts.results === 'fullcache' ? variablesCache : undefined);
  }
  function insvar(key, value, index, options) {
    if (index !== null && typeof index === 'object') { options = index; index = undefined; }
    var opts = parseOptions(options);
    var scope = readScope(opts, 'message');
    var tree = treeForScope(scope, opts);
    var cur = getPath(tree, key);
    if (isArr(cur)) {
      if (index === undefined || index === null) cur.push(clone(value));
      else cur.splice(Number(index), 0, clone(value));
    } else if (typeof cur === 'string') {
      var i = index === undefined || index === null ? cur.length : Number(index);
      setPath(tree, key, cur.slice(0, i) + toStr(value) + cur.slice(i));
    } else if (isObj(cur)) {
      cur[index === undefined || index === null ? String(Date.now()) : String(index)] = clone(value);
    } else {
      setvar(key, value, Object.assign({}, opts, { scope: scope }));
      return value;
    }
    if (scope !== 'cache') setDirty(scope, resolveMessageIndex(opts.withMsg, opts.index));
    cacheAssign(key, getPath(tree, key));
    return value;
  }
  function delLocalVar(key, index, options) { return delvar(key, index, Object.assign({}, parseOptions(options), { scope: 'local' })); }
  function delGlobalVar(key, index, options) { return delvar(key, index, Object.assign({}, parseOptions(options), { scope: 'global' })); }
  function delMessageVar(key, index, options) { return delvar(key, index, Object.assign({}, parseOptions(options), { scope: 'message' })); }
  function insertLocalVar(key, value, index, options) { return insvar(key, value, index, Object.assign({}, parseOptions(options), { scope: 'local' })); }
  function insertGlobalVar(key, value, index, options) { return insvar(key, value, index, Object.assign({}, parseOptions(options), { scope: 'global' })); }
  function insertMessageVar(key, value, index, options) { return insvar(key, value, index, Object.assign({}, parseOptions(options), { scope: 'message' })); }

  // ---------------------------------------------------------------- JSON / Patch
  function parseJSON(text) {
    if (text === null || text === undefined) return null;
    if (typeof text !== 'string') return text;
    var s = text.trim();
    if (!s) return null;
    s = s.replace(/^```[a-zA-Z]*\s*/, '').replace(/\s*```$/, '');
    try { return JSON.parse(s); } catch (_) {}
    // 宽松修复：去尾逗号、单引号、未加引号的 key
    var fixed = s
      .replace(/\/\/[^\n]*/g, '')
      .replace(/,\s*([}\]])/g, '$1')
      .replace(/([{,]\s*)'([^']+)'(\s*:)/g, '$1"$2"$3')
      .replace(/:\s*'([^']*)'/g, ': "$1"')
      .replace(/([{,]\s*)([A-Za-z_$\u4e00-\u9fa5][\w$\u4e00-\u9fa5-]*)(\s*:)/g, '$1"$2"$3');
    try { return JSON.parse(fixed); } catch (_) {}
    var first = s.indexOf('{'), last = s.lastIndexOf('}');
    if (first >= 0 && last > first) {
      try { return JSON.parse(fixed.slice(first, last + 1)); } catch (_) {}
    }
    return null;
  }

  function jsonPatch(dest, ops) {
    var out = clone(dest);
    if (!isArr(ops)) return out;
    function ptrTokens(p) {
      if (!p || p === '/') return [];
      return p.split('/').slice(1).map(function (t) { return t.replace(/~1/g, '/').replace(/~0/g, '~'); });
    }
    function getParent(obj, toks) {
      var cur = obj;
      for (var i = 0; i < toks.length - 1; i++) {
        if (cur === null || cur === undefined) return null;
        cur = cur[toks[i]];
      }
      return cur;
    }
    ops.forEach(function (op) {
      if (!op || typeof op !== 'object') return;
      var toks = ptrTokens(op.path);
      var last = toks[toks.length - 1];
      var parent = toks.length ? getParent(out, toks) : null;
      switch (op.op) {
        case 'add':
          if (!toks.length) { out = clone(op.value); return; }
          if (isArr(parent)) {
            if (last === '-' || last === undefined) parent.push(clone(op.value));
            else parent.splice(Number(last), 0, clone(op.value));
          } else if (parent) parent[last] = clone(op.value);
          break;
        case 'replace':
          if (!toks.length) { out = clone(op.value); return; }
          if (parent) parent[last] = clone(op.value);
          break;
        case 'remove':
          if (parent) { if (isArr(parent)) parent.splice(Number(last), 1); else delete parent[last]; }
          break;
        case 'copy':
          var v = getPath(out, ptrTokens(op.from).join('.'));
          if (parent) parent[last] = clone(v);
          break;
        case 'move':
          var vt = ptrTokens(op.from);
          var vv = getPath(out, vt.join('.'));
          var fp = toks.length ? getParent(out, vt) : null;
          if (fp) { if (isArr(fp)) fp.splice(Number(vt[vt.length - 1]), 1); else delete fp[vt[vt.length - 1]]; }
          if (toks.length && parent) { if (isArr(parent)) parent.splice(Number(last), 0, vv); else parent[last] = vv; }
          break;
        case 'test':
          break;
      }
    });
    return out;
  }
  function patchVariables(key, change, options) {
    var opts = parseOptions(options);
    var scope = readScope(opts, 'message');
    var tree = treeForScope(scope, opts);
    var target = (key === null || key === undefined) ? tree : getPath(tree, key);
    var patched = jsonPatch(target, change);
    return setvar(key, patched, Object.assign({}, opts, { scope: scope }));
  }

  // ---------------------------------------------------------------- 聊天 / 世界书 / 角色 数据
  function getChatMessage(idx, role) {
    var i = normFloor(idx);
    if (i < 0 || i >= chatMessages.length) return '';
    var m = chatMessages[i];
    if (role && m.role !== role) return '';
    return m.message || '';
  }
  function getChatMessages(a, b, c) {
    var start = 0, end = chatMessages.length - 1, role = null;
    if (typeof b === 'number') { start = normFloor(a); end = normFloor(b); role = c || null; }
    else if (typeof a === 'number') {
      role = b || null;
      // count 形式：从末尾往前数
      start = Math.max(0, chatMessages.length - a);
      end = chatMessages.length - 1;
    } else if (typeof a === 'string' && b === undefined) {
      start = 0; end = chatMessages.length - 1;
    }
    var out = [];
    for (var i = Math.max(0, start); i <= Math.min(chatMessages.length - 1, end); i++) {
      if (role && chatMessages[i].role !== role) continue;
      out.push(chatMessages[i].message || '');
    }
    return out;
  }
  function matchChatMessages(pattern, options) {
    var opts = options || {};
    var start = opts.start !== undefined ? normFloor(opts.start) : 0;
    var end = opts.end !== undefined && opts.end !== null ? normFloor(opts.end) : chatMessages.length - 1;
    var role = opts.role || null;
    var patterns = isArr(pattern) ? pattern : [pattern];
    for (var i = Math.max(0, start); i <= Math.min(chatMessages.length - 1, end); i++) {
      var m = chatMessages[i];
      if (role && m.role !== role) continue;
      var text = m.message || '';
      var hits = patterns.filter(function (p) {
        if (p instanceof RegExp) return p.test(text);
        return text.indexOf(String(p)) >= 0;
      }).length;
      if (opts.and ? hits === patterns.length : hits > 0) return true;
    }
    return false;
  }

  function findLore(title) {
    if (title === null || title === undefined) return null;
    for (var i = 0; i < loreEntries.length; i++) {
      var e = loreEntries[i];
      if (typeof title === 'number' && Number(e.uid) === title) return e;
      if (typeof title === 'string' && (e.comment === title || String(e.uid) === title)) return e;
      if (title instanceof RegExp && title.test(e.comment || '')) return e;
    }
    return null;
  }
  function findLoreInBook(book, title) {
    if (!book) return findLore(title);
    var hit = null;
    loreEntries.forEach(function (e) {
      if (hit) return;
      var w = e.world || ctxMeta.charLoreBook || '';
      if (w && w !== book) return;
      if (typeof title === 'number' && Number(e.uid) === title) hit = e;
      else if (typeof title === 'string' && (e.comment === title || String(e.uid) === title)) hit = e;
      else if (title instanceof RegExp && title.test(e.comment || '')) hit = e;
    });
    return hit || findLore(title);
  }
  async function getwi(a, b, c) {
    var book = null, title, data = {};
    if (typeof b === 'string' || b instanceof RegExp || typeof b === 'number') { book = a; title = b; data = c || {}; }
    else { title = a; data = b || {}; }
    var entry = findLoreInBook(book, title);
    if (!entry) return '';
    return await evalTemplate(entry.content || '', data);
  }

  function charFieldLocals() {
    var c = charData || {};
    var alt = c.alternate_greetings || c.alternateGreetings || [];
    return {
      name: c.name || ctxMeta.charName || '',
      system_prompt: c.system_prompt || c.systemPrompt || '',
      personality: c.personality || '',
      description: c.description || '',
      scenario: c.scenario || '',
      first_message: c.first_mes || c.firstMes || '',
      message_example: c.mes_example || c.mesExample || '',
      creatorcomment: c.creator_notes || c.creatorNotes || '',
      creator_notes: c.creator_notes || c.creatorNotes || '',
      alternate_greetings: alt,
      tags: c.tags || [],
      depth_prompt: c.post_history_instructions || c.postHistoryInstructions || ''
    };
  }
  var DEFAULT_CHAR_DEFINE = [
    '<% if (name) { %>',
    '<<%- name %>>',
    '<% if (system_prompt) { %>System: <%- system_prompt %><% } %>',
    'name: <%- name %>',
    '<% if (personality) { %>personality: <%- personality %><% } %>',
    '<% if (description) { %>description: <%- description %><% } %>',
    '<% if (scenario) { %>scenario: <%- scenario %><% } %>',
    '<% if (message_example) { %>example:',
    '<%- message_example %><% } %>',
    '<% if (depth_prompt) { %>System: <%- depth_prompt %><% } %>',
    '</<%- name %>>',
    '<% } %>'
  ].join('\n');
  async function getchar(name, template, data) {
    if (typeof name === 'object' && name !== null && template === undefined) { data = name; name = undefined; template = undefined; }
    if (typeof template === 'object' && template !== null) { data = template; template = undefined; }
    var tmpl = template || DEFAULT_CHAR_DEFINE;
    var locals = Object.assign({}, charFieldLocals(), data || {});
    return await evalTemplate(tmpl, locals);
  }
  function getCharData() { return clone(charData || {}); }
  async function getpreset(name, data) {
    var hit = null;
    presetPrompts.forEach(function (p) {
      if (hit) return;
      if (typeof name === 'string' && p.name === name) hit = p;
      else if (name instanceof RegExp && name.test(p.name || '')) hit = p;
    });
    if (!hit) return '';
    return await evalTemplate(hit.content || '', data || {});
  }
  function getWorldInfoData() {
    return loreEntries.map(function (e) {
      return {
        uid: e.uid, key: e.key || [], keysecondary: e.keysecondary || [], comment: e.comment || '',
        content: e.content || '', constant: !!e.constant, vectorized: false, selective: false,
        order: e.order || 100, position: e.position || 0, disable: !!e.disabled, depth: e.depth || 4,
        world: e.world || ''
      };
    });
  }
  async function getEnabledWorldInfoEntries() { return getWorldInfoData(); }
  async function getWorldInfoDataAsync() { return getWorldInfoData(); }
  async function activewi(book, title) {
    var entry = findLoreInBook(typeof title === 'undefined' ? null : book, typeof title === 'undefined' ? book : title);
    return entry ? { uid: entry.uid, comment: entry.comment, content: entry.content } : null;
  }

  // ---------------------------------------------------------------- 提示词注入 / 临时正则
  var injectedPrompts = {};
  var tempRegexes = [];
  function injectPrompt(key, prompt, order, sticky, uid) {
    var k = String(key || '');
    if (!injectedPrompts[k]) injectedPrompts[k] = [];
    injectedPrompts[k].push({ prompt: String(prompt || ''), order: order === undefined ? 100 : order, uid: uid || '' });
  }
  function hasPromptsInjected(key) { return !!(injectedPrompts[String(key)] && injectedPrompts[String(key)].length); }
  function getPromptsInjected(key, postprocess) {
    var list = (injectedPrompts[String(key)] || []).slice().sort(function (a, b) { return (a.order || 0) - (b.order || 0); });
    return list.map(function (it) {
      var s = it.prompt;
      (postprocess || []).forEach(function (pp) {
        if (!pp) return;
        try {
          if (pp.search instanceof RegExp) s = s.replace(pp.search, pp.replace);
          else s = s.split(String(pp.search)).join(String(pp.replace));
        } catch (_) {}
      });
      return s;
    }).join('\n');
  }
  function activateRegex(pattern, replace, opts) {
    tempRegexes.push({ pattern: pattern, replace: replace, opts: opts || {} });
  }

  // ---------------------------------------------------------------- 宏（渲染阶段）
  function applyMacros(text) {
    if (typeof text !== 'string' || text.indexOf('{{') < 0) return text;
    var d = new Date();
    var pad = function (n) { return n < 10 ? '0' + n : '' + n; };
    return text.replace(/\{\{([^{}]+)\}\}/g, function (whole, raw) {
      var expr = raw.trim();
      var m;
      if (expr === 'char' || expr === 'charifnotgroup') return ctxMeta.charName || '';
      if (expr === 'user') return ctxMeta.userName || '';
      if (expr === 'newline' || expr === 'trim') return '\n';
      if (expr === 'lastMessageId') return String(ctxMeta.lastMessageId !== undefined ? ctxMeta.lastMessageId : -1);
      if (expr === 'date') return d.getFullYear() + '-' + pad(d.getMonth() + 1) + '-' + pad(d.getDate());
      if (expr === 'time') return pad(d.getHours()) + ':' + pad(d.getMinutes());
      if (expr === 'datetime') return d.getFullYear() + '-' + pad(d.getMonth() + 1) + '-' + pad(d.getDate()) + ' ' + pad(d.getHours()) + ':' + pad(d.getMinutes());
      if ((m = /^getvar::(.+)$/.exec(expr)) !== null) { var v = getvar(m[1].trim()); return v === undefined ? '' : toStr(v); }
      if ((m = /^getglobalvar::(.+)$/.exec(expr)) !== null) { var gv = getGlobalVar(m[1].trim()); return gv === undefined ? '' : toStr(gv); }
      if ((m = /^random::(.+)$/.exec(expr)) !== null) {
        var parts = m[1].split(',');
        return parts[Math.floor(Math.random() * parts.length)].trim();
      }
      return whole;
    });
  }

  // ---------------------------------------------------------------- EJS 编译与执行
  var compiledCache = new Map();
  var AsyncFunction = null;
  try { AsyncFunction = Object.getPrototypeOf(async function () {}).constructor; } catch (_) {}
  var MAX_CACHE = 400;

  function compileEjs(src) {
    var out = 'let __out = "";\nlet print = (...a) => { __out += a.map(x => __fmt(x)).join(""); };\n';
    var text = '';
    var i = 0, n = src.length;
    function flushText() {
      if (text) { out += '__out += ' + JSON.stringify(text) + ';\n'; text = ''; }
    }
    while (i < n) {
      var open = src.indexOf('<%', i);
      if (open < 0) { text += src.slice(i); break; }
      if (src.substr(open, 3) === '<%%') {
        text += src.slice(i, open) + '<%';
        i = open + 3;
        continue;
      }
      text += src.slice(i, open);
      var j = open + 2;
      var mode = '';
      var slurpLeft = false;
      if (src[j] === '=' || src[j] === '-' || src[j] === '#' || src[j] === '_') {
        mode = src[j];
        j++;
        if (mode === '_') { slurpLeft = true; mode = ''; if (src[j] === '=' || src[j] === '-') { mode = src[j]; j++; } }
      }
      var end = src.indexOf('%>', j);
      if (end < 0) { text += src.slice(open); break; }
      var code = src.slice(j, end);
      var trimNewline = false, slurpRight = false;
      if (code.length && code.charAt(code.length - 1) === '-') { trimNewline = true; code = code.slice(0, -1); }
      else if (code.length && code.charAt(code.length - 1) === '_') { slurpRight = true; code = code.slice(0, -1); }
      if (slurpLeft) text = text.replace(/[ \t]*$/, '');
      flushText();
      if (mode === '#') {
        // 注释
      } else if (mode === '=' || mode === '-') {
        var expr = code.trim().replace(/;\s*$/, '');
        if (expr) {
          if (mode === '=') out += '__out += __fmt(await (' + expr + '));\n';
          else out += '__out += __raw(await (' + expr + '));\n';
        }
      } else {
        out += code + '\n';
      }
      i = end + 2;
      if (slurpRight) { while (i < n && /\s/.test(src.charAt(i))) i++; }
      else if (trimNewline) {
        if (src.charAt(i) === '\r') i++;
        if (src.charAt(i) === '\n') i++;
      }
    }
    flushText();
    out += 'return __out;';
    return out;
  }

  function getTemplateFn(tmpl) {
    var hit = compiledCache.get(tmpl);
    if (hit) return hit;
    var code = compileEjs(tmpl);
    // `let __out` 与 `let print` 都声明在 with 块内：print 直接写入同块输出缓冲，且优先于 __scope 上的同名属性。
    var body = 'with (__scope) {\n' + code + '\n}';
    var fn = new AsyncFunction('__scope', body);
    if (compiledCache.size > MAX_CACHE) compiledCache.clear();
    compiledCache.set(tmpl, fn);
    return fn;
  }

  // ---------------------------------------------------------------- 精简 lodash
  var lodashLite = {
    get: function (obj, path, def) { var v = getPath(obj, path); return v === undefined ? def : v; },
    set: function (obj, path, value) { setPath(obj, path, value); return obj; },
    unset: function (obj, path) { unsetPath(obj, path); return true; },
    has: function (obj, path) { return getPath(obj, path) !== undefined; },
    cloneDeep: clone,
    merge: deepMerge,
    isEqual: function (a, b) { return safeStringify(a) === safeStringify(b); },
    escape: escapeHtml,
    unescape: function (s) { return String(s).replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&quot;/g, '"').replace(/&#39;/g, "'").replace(/&amp;/g, '&'); },
    toArray: function (v) { if (v === null || v === undefined) return []; if (isArr(v)) return v.slice(); if (typeof v === 'string') return v.split(''); if (typeof v === 'object') return Object.keys(v).map(function (k) { return v[k]; }); return [v]; },
    map: function (arr, fn) { return (isArr(arr) ? arr : lodashLite.toArray(arr)).map(fn); },
    filter: function (arr, fn) { return (isArr(arr) ? arr : lodashLite.toArray(arr)).filter(fn); },
    find: function (arr, fn) { return (isArr(arr) ? arr : lodashLite.toArray(arr)).find(fn); },
    includes: function (arr, v) { if (typeof arr === 'string') return arr.indexOf(v) >= 0; return (isArr(arr) ? arr : lodashLite.toArray(arr)).indexOf(v) >= 0; },
    some: function (arr, fn) { return (isArr(arr) ? arr : lodashLite.toArray(arr)).some(fn); },
    every: function (arr, fn) { return (isArr(arr) ? arr : lodashLite.toArray(arr)).every(fn); },
    uniq: function (arr) { return (isArr(arr) ? arr : []).filter(function (v, i, a) { return a.indexOf(v) === i; }); },
    sortBy: function (arr, fn) { return (isArr(arr) ? arr : []).slice().sort(function (a, b) { var x = typeof fn === 'function' ? fn(a) : a[fn]; var y = typeof fn === 'function' ? fn(b) : b[fn]; return x < y ? -1 : x > y ? 1 : 0; }); },
    pick: function (obj, keys) { var o = {}; (isArr(keys) ? keys : [keys]).forEach(function (k) { if (obj && k in obj) o[k] = obj[k]; }); return o; },
    omit: function (obj, keys) { var o = Object.assign({}, obj); (isArr(keys) ? keys : [keys]).forEach(function (k) { delete o[k]; }); return o; },
    random: function (a, b) { if (b === undefined) { b = a; a = 0; } return Math.floor(Math.random() * (b - a + 1)) + a; },
    sample: function (arr) { return isArr(arr) && arr.length ? arr[Math.floor(Math.random() * arr.length)] : undefined; },
    range: function (start, end, step) { if (end === undefined) { end = start; start = 0; } step = step || 1; var r = []; for (var i = start; step > 0 ? i < end : i > end; i += step) r.push(i); return r; },
    sum: function (arr) { return (isArr(arr) ? arr : []).reduce(function (a, b) { return a + Number(b || 0); }, 0); },
    isString: function (v) { return typeof v === 'string'; },
    isNumber: function (v) { return typeof v === 'number'; },
    isArray: isArr,
    isObject: function (v) { return v !== null && typeof v === 'object'; },
    isEmpty: function (v) { if (v === null || v === undefined) return true; if (typeof v === 'string' || isArr(v)) return v.length === 0; if (typeof v === 'object') return Object.keys(v).length === 0; return false; }
  };

  var fakerStub = {
    fakerEN: { lastName: function () { return ['Smith', 'Lee', 'Brown', 'Taylor'][Math.floor(Math.random() * 4)]; }, firstName: function () { return ['Alex', 'Sam', 'Jane', 'Leo'][Math.floor(Math.random() * 4)]; }, name: function () { return this.firstName() + ' ' + this.lastName(); } },
    fakerCN: { lastName: function () { return ['林', '苏', '沈', '顾'][Math.floor(Math.random() * 4)]; }, firstName: function () { return ['晚', '清', '言', '安'][Math.floor(Math.random() * 4)]; }, name: function () { return this.lastName() + this.firstName(); } }
  };

  function toastrStub() {
    var fn = function () {};
    return { info: fn, success: fn, warning: fn, error: fn, clear: fn, remove: fn };
  }

  function makeSTContext() {
    return {
      chat: chatMessages.map(function (m) { return { name: m.name, is_user: m.role === 'user', is_system: false, mes: m.message, swipe_id: 0, swipes: [m.message] }; }),
      characters: [clone(charData || {})],
      name1: ctxMeta.userName || '',
      name2: ctxMeta.charName || '',
      chatId: ctxMeta.chatId || '',
      characterId: ctxMeta.characterId || '',
      eventSource: { on: function () {}, once: function () {}, removeListener: function () {}, emit: function () {} },
      eventTypes: {},
      getCharacterCardFields: function () { return charFieldLocals(); },
      getCurrentChatId: function () { return ctxMeta.chatId || ''; },
      saveMetadata: function () {},
      saveChat: function () { return Promise.resolve(); },
      getRequestHeaders: function () { return {}; }
    };
  }

  function buildScope(extra) {
    var now = new Date();
    var pad = function (n) { return n < 10 ? '0' + n : '' + n; };
    var base = {
      variables: variablesCache,
      _: lodashLite,
      faker: fakerStub,
      toastr: toastrStub(),
      SillyTavern: makeSTContext(),
      runType: ctxMeta.runType || activeMode,
      charLoreBook: ctxMeta.charLoreBook,
      userLoreBook: ctxMeta.userLoreBook,
      chatLoreBook: ctxMeta.chatLoreBook,
      userName: ctxMeta.userName || '',
      charName: ctxMeta.charName || '',
      this_chid: ctxMeta.characterId || '',
      chatId: ctxMeta.chatId || '',
      characterId: ctxMeta.characterId || '',
      groupId: null,
      groups: [],
      charAvatar: ctxMeta.charAvatar || '',
      userAvatar: ctxMeta.userAvatar || '',
      lastUserMessageId: ctxMeta.lastUserMessageId !== undefined ? ctxMeta.lastUserMessageId : -1,
      lastCharMessageId: ctxMeta.lastCharMessageId !== undefined ? ctxMeta.lastCharMessageId : -1,
      model: ctxMeta.model || '',
      generateType: ctxMeta.generateType || '',
      lastUserMessage: ctxMeta.lastUserMessage || '',
      lastCharMessage: ctxMeta.lastCharMessage || '',
      lastMessageId: ctxMeta.lastMessageId !== undefined ? ctxMeta.lastMessageId : -1,
      now: now,
      // 常用 JS 辅助（模板里有时直接调用）
      getvar: getvar, setvar: setvar, incvar: incvar, decvar: decvar, delvar: delvar, insvar: insvar,
      getLocalVar: getLocalVar, setLocalVar: setLocalVar, incLocalVar: incLocalVar, decLocalVar: decLocalVar, delLocalVar: delLocalVar, insertLocalVar: insertLocalVar,
      getGlobalVar: getGlobalVar, setGlobalVar: setGlobalVar, incGlobalVar: incGlobalVar, decGlobalVar: decGlobalVar, delGlobalVar: delGlobalVar, insertGlobalVar: insertGlobalVar,
      getMessageVar: getMessageVar, setMessageVar: setMessageVar, incMessageVar: incMessageVar, decMessageVar: decMessageVar, delMessageVar: delMessageVar, insertMessageVar: insertMessageVar,
      getChatMessage: getChatMessage, getChatMessages: getChatMessages, matchChatMessages: matchChatMessages,
      getwi: getwi, getWorldInfo: getwi, getWorldInfoData: getWorldInfoDataAsync, getEnabledWorldInfoEntries: getEnabledWorldInfoEntries,
      getchar: getchar, getChara: getchar, getCharData: getCharData,
      getpreset: getpreset, getPresetPrompt: getpreset,
      getqr: async function () { return ''; }, getQuickReply: async function () { return ''; },
      activewi: activewi, activateWorldInfo: activewi,
      evalTemplate: function (content, data, options) { return evalTemplate(content, data, options); },
      define: function (name, value, merge) {
        var val = typeof value === 'function' ? value.bind(apiFacade) : value;
        if (merge && isObj(extraDefs[name]) && isObj(val)) deepMerge(extraDefs[name], val);
        else extraDefs[name] = val;
        if (activeScope) activeScope[name] = extraDefs[name];
      },
      parseJSON: parseJSON, jsonPatch: jsonPatch, patchVariables: patchVariables,
      injectPrompt: injectPrompt, getPromptsInjected: getPromptsInjected, hasPromptsInjected: hasPromptsInjected,
      activateRegex: activateRegex,
      execute: executeCommand,
      setVariableSchema: function () {},
      console: { log: function () {}, info: function () {}, warn: function () {}, error: function () {}, debug: function () {} },
      __fmt: function (v) {
        var s = toStr(v);
        if (activeMode !== 'render') return s;
        // 渲染阶段：<%= %> 会转义 HTML 并处理宏；<%- %> 原样输出（可输出 HTML）
        return escapeHtml(applyMacros(s));
      },
      __raw: function (v) { return toStr(v); }
    };
    // 让 `globalThis` / 常见别名在模板内可用
    base.Object = Object; base.Array = Array; base.String = String; base.Number = Number;
    base.Boolean = Boolean; base.Math = Math; base.Date = Date; base.JSON = JSON; base.RegExp = RegExp;
    base.Promise = Promise; base.Map = Map; base.Set = Set; base.Error = Error;
    base.parseInt = parseInt; base.parseFloat = parseFloat; base.isNaN = isNaN;
    base.encodeURIComponent = encodeURIComponent; base.decodeURIComponent = decodeURIComponent;
    base.setTimeout = setTimeout;
    var scope = Object.assign(base, extraDefs, extra || {});
    activeScope = scope;
    return scope;
  }

  var apiFacade = {
    getvar: getvar, setvar: setvar, incvar: incvar, decvar: decvar, delvar: delvar, insvar: insvar,
    getLocalVar: getLocalVar, setLocalVar: setLocalVar, getGlobalVar: getGlobalVar, setGlobalVar: setGlobalVar,
    getMessageVar: getMessageVar, setMessageVar: setMessageVar, getChatMessage: getChatMessage, getChatMessages: getChatMessages,
    getwi: getwi, getchar: getchar
  };

  async function evalTemplate(content, data, options) {
    if (typeof content !== 'string' || content.indexOf('<%') < 0) return content === undefined || content === null ? '' : String(content);
    if (evalDepth > 12) return content;
    evalDepth++;
    var prevScope = activeScope;
    try {
      var fn = getTemplateFn(content);
      var scope = buildScope(data || {});
      return await fn(scope);
    } finally {
      activeScope = prevScope;
      evalDepth--;
    }
  }

  // ---------------------------------------------------------------- 简易 STscript
  async function executeCommand(cmd) {
    var s = String(cmd || '').trim();
    if (!s) return '';
    var parts = s.split('|').map(function (p) { return p.trim(); }).filter(Boolean);
    var last = '';
    for (var i = 0; i < parts.length; i++) {
      var p = parts[i];
      if (p.indexOf('/ejs') === 0) {
        var body = p.slice(4).trim();
        last = await evalTemplate(body.indexOf('<%') >= 0 ? body : '<%= ' + body + ' %>', {});
      } else if (p.indexOf('/setvar') === 0) {
        var m = /key=(\S+)\s+([\s\S]*)/.exec(p);
        if (m) { setvar(m[1], m[2], { scope: 'local' }); last = m[2]; }
      } else if (p.indexOf('/setglobalvar') === 0) {
        var mg = /key=(\S+)\s+([\s\S]*)/.exec(p);
        if (mg) { setGlobalVar(mg[1], mg[2]); last = mg[2]; }
      } else if (p.indexOf('/getvar') === 0) {
        var mv = /key=(\S+)/.exec(p);
        last = mv ? toStr(getvar(mv[1], { scope: 'local' })) : '';
      } else if (p.indexOf('/getglobalvar') === 0) {
        var mgv = /key=(\S+)/.exec(p);
        last = mgv ? toStr(getGlobalVar(mgv[1])) : '';
      } else if (p.indexOf('/echo') === 0) {
        last = p.slice(5).trim();
      } else if (p.indexOf('/pass') === 0) {
        last = p.slice(5).trim();
      }
    }
    return last;
  }

  // ---------------------------------------------------------------- 请求处理
  async function renderRequest(req) {
    activeMode = req.mode === 'render' ? 'render' : 'generate';
    ctxMeta = Object.assign({}, req.context || {});
    if (!ctxMeta.runType) ctxMeta.runType = activeMode;
    globalVars = clone((req.variables && req.variables.global) || {});
    localVars = clone((req.variables && req.variables.local) || {});
    characterVars = clone((req.variables && req.variables.character) || {});
    initialVars = clone(req.initialVariables || {});
    pendingMessageVars = null;
    messageVars = {};
    chatMessages = (req.messages || []).map(function (m, i) {
      var id = m.id !== undefined ? Number(m.id) : i;
      messageVars[id] = isObj(m.data) ? clone(m.data) : (parseJSON(m.data) || {});
      return { id: id, role: m.role || 'assistant', name: m.name || '', message: m.message || '', data: messageVars[id] };
    });
    loreEntries = req.lore || [];
    charData = req.character || {};
    presetPrompts = req.preset || [];
    extraDefs = {};
    dirtyGlobal = false;
    dirtyLocal = false;
    dirtyMessages = {};
    evalDepth = 0;

    var lastId = chatMessages.length ? chatMessages[chatMessages.length - 1].id : -1;
    if (activeMode === 'render') {
      activeMessageId = ctxMeta.message_id !== undefined ? Number(ctxMeta.message_id) : lastId;
      cacheMergeCount = Math.max(0, activeMessageId);
    } else {
      activeMessageId = lastId;
      cacheMergeCount = chatMessages.length;
    }
    rebuildCache();

    var results = [];
    var items = req.items || [];
    for (var k = 0; k < items.length; k++) {
      var item = items[k];
      var text = item.text === undefined || item.text === null ? '' : String(item.text);
      var out = text, err = null;
      if (text.indexOf('<%') >= 0) {
        if (activeMode === 'render' && item.meta && item.meta.message_id !== undefined) {
          activeMessageId = Number(item.meta.message_id);
          cacheMergeCount = Math.max(0, activeMessageId);
          rebuildCache();
        }
        try {
          var fn = getTemplateFn(text);
          var scope = buildScope(item.meta || {});
          out = await fn(scope);
        } catch (e) {
          err = String((e && e.stack) || e);
          out = text;
        }
      }
      results.push({ id: item.id, output: out, error: err });
    }

    var messagesOut = {};
    Object.keys(dirtyMessages).forEach(function (floor) {
      var idx = Number(floor);
      if (idx >= 0 && messageVars[idx] !== undefined) messagesOut[floor] = messageVars[idx];
      else if (idx < 0 && pendingMessageVars) messagesOut['-1'] = pendingMessageVars;
    });
    if (pendingMessageVars && dirtyMessages['-1']) messagesOut['-1'] = pendingMessageVars;

    return {
      ok: true,
      mode: activeMode,
      results: results,
      variables: {
        global: dirtyGlobal ? globalVars : null,
        local: dirtyLocal ? localVars : null,
        messages: messagesOut
      }
    };
  }

  var chain = Promise.resolve();
  window.__xuyuTemplateRender = function (reqJsonOrObj) {
    var rid = '';
    var req;
    try {
      req = typeof reqJsonOrObj === 'string' ? JSON.parse(reqJsonOrObj) : reqJsonOrObj;
      rid = req && req.rid ? String(req.rid) : '';
    } catch (e) {
      post({ op: 'template.result', rid: rid, payload: JSON.stringify({ ok: false, error: String(e) }) });
      return;
    }
    chain = chain.then(async function () {
      var payload;
      try {
        payload = await renderRequest(req);
      } catch (e) {
        payload = { ok: false, error: String((e && e.stack) || e), results: [] };
      }
      post({ op: 'template.result', rid: rid, payload: JSON.stringify(payload) });
    }).catch(function () {});
  };

  post({ op: 'template.ready', version: '1.2.1' });
})();