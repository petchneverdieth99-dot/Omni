package com.omni.browser.browser

/**
 * Photo-editor style element editor: tap an element, then drag one of the eight
 * handles to resize it or drag the middle box to move it. Every change is
 * reported back through the JS bridge (never through app storage), and the
 * Kotlin side turns it into a normal [com.omni.browser.data.SiteRule].
 */
object EditorScript {

    val SCRIPT = """
(function () {
  if (window.__omniEditorActive) { return; }
  window.__omniEditorActive = true;

  function post(type, payload) {
    try {
      window.OmniBridge.postMessage(JSON.stringify({ type: type, payload: payload || {} }));
    } catch (e) {}
  }

  var root = document.createElement('div');
  root.id = '__omni_editor_root';
  root.style.cssText = 'all:initial;position:fixed;left:0;top:0;width:0;height:0;z-index:2147483647;';
  document.documentElement.appendChild(root);

  var box = document.createElement('div');
  box.style.cssText = 'position:absolute;box-sizing:border-box;border:2px solid #00e5a0;' +
    'background:rgba(0,229,160,0.08);display:none;pointer-events:none;';
  root.appendChild(box);

  var moveBox = document.createElement('div');
  moveBox.style.cssText = 'position:absolute;left:22px;top:22px;right:22px;bottom:22px;' +
    'border:1px dashed rgba(0,229,160,0.9);cursor:move;pointer-events:auto;touch-action:none;';
  box.appendChild(moveBox);

  var bar = document.createElement('div');
  bar.style.cssText = 'position:absolute;top:10px;left:50%;transform:translateX(-50%);' +
    'background:rgba(10,14,20,0.92);color:#d9fff4;font:500 12px sans-serif;padding:7px 12px;' +
    'border-radius:14px;white-space:nowrap;pointer-events:none;';
  bar.textContent = 'Tap an element · handles resize · middle moves';
  root.appendChild(bar);

  var dirs = ['nw', 'n', 'ne', 'e', 'se', 's', 'sw', 'w'];
  var cursors = {
    nw: 'nwse-resize', n: 'ns-resize', ne: 'nesw-resize', e: 'ew-resize',
    se: 'nwse-resize', s: 'ns-resize', sw: 'nesw-resize', w: 'ew-resize'
  };

  function placeHandle(el, dir) {
    var size = 14;
    var style = 'position:absolute;width:' + size + 'px;height:' + size + 'px;background:#ffffff;' +
      'border:2px solid #00e5a0;border-radius:4px;box-sizing:border-box;pointer-events:auto;' +
      'touch-action:none;cursor:' + cursors[dir] + ';';
    var half = '-9px';
    if (dir.indexOf('n') >= 0) style += 'top:' + half + ';';
    if (dir.indexOf('s') >= 0) style += 'bottom:' + half + ';';
    if (dir.indexOf('w') >= 0) style += 'left:' + half + ';';
    if (dir.indexOf('e') >= 0) style += 'right:' + half + ';';
    if (dir === 'n' || dir === 's') style += 'left:calc(50% - 7px);';
    if (dir === 'e' || dir === 'w') style += 'top:calc(50% - 7px);';
    el.style.cssText = style;
  }

  var current = null;
  var drag = null;
  var state = { tx: 0, ty: 0, w: 0, h: 0 };

  function cssPath(el) {
    try {
      if (el.id) { return '#' + (window.CSS && CSS.escape ? CSS.escape(el.id) : el.id); }
      var parts = [];
      var node = el;
      while (node && node.nodeType === 1 && node !== document.body && parts.length < 5) {
        var sel = node.tagName.toLowerCase();
        if (node.className && typeof node.className === 'string') {
          var cls = node.className.trim().split(/\s+/).filter(function (c) {
            return c && c.indexOf('__omni') !== 0 && /^[A-Za-z_-][A-Za-z0-9_-]*$/.test(c);
          }).slice(0, 2);
          for (var i = 0; i < cls.length; i++) { sel += '.' + cls[i]; }
        }
        var parent = node.parentElement;
        if (parent) {
          var same = [];
          for (var j = 0; j < parent.children.length; j++) {
            if (parent.children[j].tagName === node.tagName) { same.push(parent.children[j]); }
          }
          if (same.length > 1) { sel += ':nth-of-type(' + (same.indexOf(node) + 1) + ')'; }
        }
        parts.unshift(sel);
        node = parent;
      }
      return parts.join(' > ');
    } catch (e) { return ''; }
  }

  function txOf(el) {
    try {
      var t = getComputedStyle(el).transform;
      if (!t || t === 'none') { return { x: 0, y: 0 }; }
      var m = t.match(/matrix\(([^)]+)\)/);
      if (m) {
        var p = m[1].split(',').map(Number);
        return { x: p[4] || 0, y: p[5] || 0 };
      }
      var m3 = t.match(/matrix3d\(([^)]+)\)/);
      if (m3) {
        var q = m3[1].split(',').map(Number);
        return { x: q[12] || 0, y: q[13] || 0 };
      }
    } catch (e) {}
    return { x: 0, y: 0 };
  }

  function place() {
    if (!current) { return; }
    try {
      var r = current.getBoundingClientRect();
      box.style.display = 'block';
      box.style.left = r.left + 'px';
      box.style.top = r.top + 'px';
      box.style.width = Math.max(2, r.width) + 'px';
      box.style.height = Math.max(2, r.height) + 'px';
    } catch (e) {}
  }

  function describe(el) {
    var r = el.getBoundingClientRect();
    var t = txOf(el);
    return {
      selector: cssPath(el),
      tag: el.tagName ? el.tagName.toLowerCase() : '',
      text: ((el.innerText || el.textContent || '').trim()).slice(0, 120),
      href: el.href ? String(el.href) : '',
      src: el.currentSrc || el.src || '',
      left: Math.round(r.left),
      top: Math.round(r.top),
      width: Math.round(r.width),
      height: Math.round(r.height),
      tx: Math.round(t.x),
      ty: Math.round(t.y),
      pageUrl: location.href,
      pageTitle: document.title
    };
  }

  function select(el) {
    if (!el || el === current) { return; }
    current = el;
    var t = txOf(el);
    state = { tx: t.x, ty: t.y, w: 0, h: 0 };
    place();
    post('editor-select', describe(el));
  }

  function applyLive(dx, dy) {
    if (!current || !drag) { return; }
    var w = drag.width;
    var h = drag.height;
    var tx = drag.tx;
    var ty = drag.ty;
    try {
      if (drag.dir !== 'move') {
        current.style.setProperty('box-sizing', 'border-box', 'important');
        if (drag.dir.indexOf('e') >= 0) { w = drag.width + dx; }
        if (drag.dir.indexOf('w') >= 0) { w = drag.width - dx; tx = drag.tx + dx; }
        if (drag.dir.indexOf('s') >= 0) { h = drag.height + dy; }
        if (drag.dir.indexOf('n') >= 0) { h = drag.height - dy; ty = drag.ty + dy; }
        w = Math.max(12, w);
        h = Math.max(12, h);
        current.style.setProperty('width', Math.round(w) + 'px', 'important');
        current.style.setProperty('height', Math.round(h) + 'px', 'important');
      }
      if (drag.dir === 'move') { tx = drag.tx + dx; ty = drag.ty + dy; }
      if (tx !== drag.tx || ty !== drag.ty || drag.dir === 'move') {
        current.style.setProperty(
          'transform',
          'translate(' + Math.round(tx) + 'px,' + Math.round(ty) + 'px)',
          'important'
        );
      }
      state = { tx: tx, ty: ty, w: w, h: h };
      place();
    } catch (e) {}
  }

  function onMove(e) {
    if (!drag) { return; }
    e.preventDefault();
    applyLive(e.clientX - drag.startX, e.clientY - drag.startY);
  }

  function onUp() {
    if (!drag) { return; }
    window.removeEventListener('pointermove', onMove, true);
    window.removeEventListener('pointerup', onUp, true);
    drag = null;
    if (!current) { return; }
    place();
    post('editor-geometry', {
      selector: cssPath(current),
      tx: Math.round(state.tx),
      ty: Math.round(state.ty),
      width: Math.round(state.w),
      height: Math.round(state.h)
    });
  }

  function beginDrag(e, dir) {
    if (!current) { return; }
    e.preventDefault();
    e.stopPropagation();
    var r = current.getBoundingClientRect();
    var t = txOf(current);
    drag = {
      dir: dir,
      startX: e.clientX,
      startY: e.clientY,
      width: r.width,
      height: r.height,
      tx: t.x,
      ty: t.y
    };
    window.addEventListener('pointermove', onMove, true);
    window.addEventListener('pointerup', onUp, true);
  }

  for (var i = 0; i < dirs.length; i++) {
    (function (dir) {
      var handle = document.createElement('div');
      placeHandle(handle, dir);
      handle.addEventListener('pointerdown', function (e) { beginDrag(e, dir); }, true);
      box.appendChild(handle);
    })(dirs[i]);
  }

  moveBox.addEventListener('pointerdown', function (e) { beginDrag(e, 'move'); }, true);

  function onClick(e) {
    try {
      if (root.contains(e.target)) { return; }
      e.preventDefault();
      e.stopPropagation();
      select(e.target);
    } catch (err) {}
  }

  document.addEventListener('click', onClick, true);

  function reposition() { place(); }
  window.addEventListener('scroll', reposition, true);
  window.addEventListener('resize', reposition, true);

  window.__omniEditorSetText = function (text) {
    try {
      if (!current) { return; }
      if (current.children.length === 0) {
        current.textContent = text;
      } else {
        var walker = document.createTreeWalker(current, NodeFilter.SHOW_TEXT, null);
        var node = walker.nextNode();
        while (node && (!node.nodeValue || !node.nodeValue.trim())) { node = walker.nextNode(); }
        if (node) { node.nodeValue = text; }
      }
      place();
    } catch (e) {}
  };

  window.__omniEditorSetStyle = function (prop, value) {
    try {
      if (!current) { return; }
      current.style.setProperty(prop, value, 'important');
      place();
    } catch (e) {}
  };

  window.__omniEditorHide = function () {
    try { if (current) { current.style.setProperty('display', 'none', 'important'); } } catch (e) {}
  };

  window.__omniEditorRemove = function () {
    try {
      if (current && current.parentNode) { current.parentNode.removeChild(current); }
      window.__omniEditorStop();
    } catch (e) {}
  };

  window.__omniEditorMove = function (direction) {
    try {
      if (!current || !current.parentNode) { return; }
      var parent = current.parentNode;
      if (direction === 'up') {
        var prev = current.previousElementSibling;
        if (prev) { parent.insertBefore(current, prev); }
      } else {
        var next = current.nextElementSibling;
        if (next) { parent.insertBefore(next, current); }
      }
      place();
    } catch (e) {}
  };

  window.__omniEditorStop = function () {
    try {
      window.__omniEditorActive = false;
      document.removeEventListener('click', onClick, true);
      window.removeEventListener('scroll', reposition, true);
      window.removeEventListener('resize', reposition, true);
      window.removeEventListener('pointermove', onMove, true);
      window.removeEventListener('pointerup', onUp, true);
      if (root.parentNode) { root.parentNode.removeChild(root); }
      current = null;
      drag = null;
    } catch (e) {}
  };

  post('editor-ready', {});
})();
    """.trimIndent()
}
