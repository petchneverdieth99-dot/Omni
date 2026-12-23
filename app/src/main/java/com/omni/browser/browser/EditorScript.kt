package com.omni.browser.browser

/**
 * Photo-editor style element editor: tap an element, then drag one of the eight
 * handles to resize it or drag anywhere inside the selection to move it.
 *
 * Every change is reported back through the JS bridge (never through app
 * storage), and the Kotlin side turns it into a normal
 * [com.omni.browser.data.SiteRule] whose geometry format is unchanged:
 * `translate(dx,dy)` for the move, inline `width`/`height` for the resize. That
 * keeps rules written by 4.x readable in 5.0 and the other way round.
 *
 * 5.0 changes:
 *  - the move surface covers the whole selection instead of a 22px inset box, so
 *    small targets (a player's pause button) can actually be moved;
 *  - handles have a 26px touch area around a 16px dot, which is what made the
 *    old ones nearly impossible to grab on a phone;
 *  - the element's own `transform` is preserved and the offset is appended, and
 *    flex/grid children get the extra properties they need for resizing to stick;
 *  - a live "width × height" badge shows what the drag is doing.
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

  // The editor lives inside one fixed, zero-sized, fully transparent host. It is
  // never visible on its own: everything drawn is a child positioned in viewport
  // coordinates, so nothing can leak a tinted square into the page corner.
  var root = document.createElement('div');
  root.id = '__omni_editor_root';
  root.style.cssText = 'all:initial;position:fixed;left:0;top:0;width:0;height:0;' +
    'z-index:2147483647;background:transparent;border:0;overflow:visible;';
  document.documentElement.appendChild(root);

  var box = document.createElement('div');
  box.style.cssText = 'position:absolute;box-sizing:border-box;border:2px solid #00e5a0;' +
    'background:rgba(0,229,160,0.08);display:none;pointer-events:none;overflow:visible;';
  root.appendChild(box);

  // whole-area move surface, sits under the handles
  var moveBox = document.createElement('div');
  moveBox.style.cssText = 'position:absolute;left:0;top:0;right:0;bottom:0;' +
    'border:0;background:transparent;cursor:move;pointer-events:auto;touch-action:none;';
  box.appendChild(moveBox);

  var sizeTag = document.createElement('div');
  sizeTag.style.cssText = 'position:absolute;left:0;bottom:100%;margin-bottom:3px;' +
    'background:rgba(4,35,27,0.94);color:#d9fff4;font:600 11px monospace;padding:2px 6px;' +
    'border-radius:5px;white-space:nowrap;pointer-events:none;';
  box.appendChild(sizeTag);

  var hint = document.createElement('div');
  hint.style.cssText = 'position:fixed;left:8px;right:8px;bottom:10px;text-align:center;' +
    'background:rgba(10,14,20,0.92);color:#d9fff4;font:500 12px sans-serif;padding:8px 12px;' +
    'border-radius:14px;pointer-events:none;z-index:2147483647;';
  hint.textContent = 'Tap an element · drag a square handle to resize · drag inside to move';
  root.appendChild(hint);

  var dirs = ['nw', 'n', 'ne', 'e', 'se', 's', 'sw', 'w'];
  var cursors = {
    nw: 'nwse-resize', n: 'ns-resize', ne: 'nesw-resize', e: 'ew-resize',
    se: 'nwse-resize', s: 'ns-resize', sw: 'nesw-resize', w: 'ew-resize'
  };

  function placeHandle(el, dir) {
    var dot = 16;
    var hit = 26;
    var style = 'position:absolute;width:' + hit + 'px;height:' + hit + 'px;' +
      'margin-left:' + (-hit / 2) + 'px;margin-top:' + (-hit / 2) + 'px;' +
      'pointer-events:auto;touch-action:none;background:transparent;' +
      'cursor:' + cursors[dir] + ';z-index:5;' +
      // the visible dot is a child so the hit area stays big
      'padding:0;border:0;';
    if (dir.indexOf('n') >= 0) style += 'top:0;';
    if (dir.indexOf('s') >= 0) style += 'top:100%;';
    if (dir.indexOf('w') >= 0) style += 'left:0;';
    if (dir.indexOf('e') >= 0) style += 'left:100%;';
    if (dir === 'n' || dir === 's') style += 'left:50%;';
    if (dir === 'e' || dir === 'w') style += 'top:50%;';
    el.style.cssText = style;
    var dotEl = document.createElement('div');
    dotEl.style.cssText = 'position:absolute;left:' + ((hit - dot) / 2) + 'px;top:' +
      ((hit - dot) / 2) + 'px;width:' + dot + 'px;height:' + dot + 'px;background:#ffffff;' +
      'border:2px solid #00e5a0;border-radius:4px;box-sizing:border-box;pointer-events:none;';
    el.appendChild(dotEl);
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
            return c && c.indexOf('__omni') !== 0 && c.indexOf('omni-') !== 0 &&
              /^[A-Za-z_-][A-Za-z0-9_-]*$/.test(c);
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

  function baseTransform(el) {
    try {
      var inline = el.style.transform || '';
      // keep everything except translate(), which is ours to control
      var parts = inline.split(/\s+(?![^(]*\))/);
      var kept = [];
      for (var i = 0; i < parts.length; i++) {
        var p = parts[i].trim();
        if (p && p.indexOf('translate') !== 0) { kept.push(p); }
      }
      return kept.join(' ');
    } catch (e) { return ''; }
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
      sizeTag.textContent = Math.round(r.width) + ' × ' + Math.round(r.height);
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
    state = { tx: t.x, ty: t.y, w: Math.round(el.getBoundingClientRect().width), h: Math.round(el.getBoundingClientRect().height) };
    hint.style.display = 'none';
    place();
    post('editor-select', describe(el));
  }

  function prepareForResize(el) {
    try {
      el.style.setProperty('box-sizing', 'border-box', 'important');
      el.style.setProperty('max-width', 'none', 'important');
      el.style.setProperty('max-height', 'none', 'important');
      el.style.setProperty('min-width', '0', 'important');
      el.style.setProperty('min-height', '0', 'important');
      var parent = el.parentElement;
      if (parent) {
        var display = getComputedStyle(parent).display || '';
        if (display.indexOf('flex') >= 0 || display.indexOf('grid') >= 0) {
          el.style.setProperty('flex', '0 0 auto', 'important');
          el.style.setProperty('align-self', 'auto', 'important');
          el.style.setProperty('justify-self', 'auto', 'important');
        }
      }
    } catch (e) {}
  }

  function applyTransform(el, tx, ty) {
    try {
      var base = (drag && drag.base) ? drag.base : '';
      var value = (base ? base + ' ' : '') +
        'translate(' + Math.round(tx) + 'px,' + Math.round(ty) + 'px)';
      el.style.setProperty('transform', value, 'important');
      el.style.setProperty('will-change', 'transform', 'important');
      // a transformed element is its own containing block: keep it above siblings
      // that would otherwise paint over the moved copy
      if (!el.style.zIndex) { el.style.setProperty('z-index', '2', 'important'); }
    } catch (e) {}
  }

  function applyLive(dx, dy) {
    if (!current || !drag) { return; }
    var w = drag.width;
    var h = drag.height;
    var tx = drag.tx;
    var ty = drag.ty;
    try {
      if (drag.dir !== 'move') {
        prepareForResize(current);
        if (drag.dir.indexOf('e') >= 0) { w = drag.width + dx; }
        if (drag.dir.indexOf('w') >= 0) { w = drag.width - dx; tx = drag.tx + dx; }
        if (drag.dir.indexOf('s') >= 0) { h = drag.height + dy; }
        if (drag.dir.indexOf('n') >= 0) { h = drag.height - dy; ty = drag.ty + dy; }
        w = Math.max(24, w);
        h = Math.max(16, h);
        current.style.setProperty('width', Math.round(w) + 'px', 'important');
        current.style.setProperty('height', Math.round(h) + 'px', 'important');
      } else {
        tx = drag.tx + dx;
        ty = drag.ty + dy;
      }
      if (tx !== drag.tx || ty !== drag.ty || drag.dir === 'move') {
        applyTransform(current, tx, ty);
      }
      state = { tx: Math.round(tx), ty: Math.round(ty), w: Math.round(w), h: Math.round(h) };
      place();
    } catch (e) {}
  }

  function onMove(e) {
    if (!drag) { return; }
    try {
      e.preventDefault();
      e.stopPropagation();
    } catch (err) {}
    applyLive(e.clientX - drag.startX, e.clientY - drag.startY);
  }

  function onUp() {
    if (!drag) { return; }
    window.removeEventListener('pointermove', onMove, true);
    window.removeEventListener('pointerup', onUp, true);
    window.removeEventListener('pointercancel', onUp, true);
    drag = null;
    if (!current) { return; }
    place();
    post('editor-geometry', {
      selector: cssPath(current),
      tx: Math.round(state.tx),
      ty: Math.round(state.ty),
      width: Math.round(Math.max(0, state.w)),
      height: Math.round(Math.max(0, state.h))
    });
  }

  function beginDrag(e, dir) {
    if (!current) { return; }
    try {
      e.preventDefault();
      e.stopPropagation();
    } catch (err) {}
    var r = current.getBoundingClientRect();
    var t = txOf(current);
    drag = {
      dir: dir,
      startX: e.clientX,
      startY: e.clientY,
      width: r.width,
      height: r.height,
      tx: t.x,
      ty: t.y,
      base: baseTransform(current)
    };
    window.addEventListener('pointermove', onMove, true);
    window.addEventListener('pointerup', onUp, true);
    window.addEventListener('pointercancel', onUp, true);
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

  /** Snaps the selection back to its original geometry (used by "Reset"). */
  window.__omniEditorReset = function () {
    try {
      if (!current) { return; }
      current.style.removeProperty('transform');
      current.style.removeProperty('width');
      current.style.removeProperty('height');
      state = { tx: 0, ty: 0, w: 0, h: 0 };
      place();
      post('editor-geometry', {
        selector: cssPath(current), tx: 0, ty: 0, width: 0, height: 0
      });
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
      window.removeEventListener('pointercancel', onUp, true);
      if (root.parentNode) { root.parentNode.removeChild(root); }
      current = null;
      drag = null;
    } catch (e) {}
  };

  post('editor-ready', {});
})();
    """.trimIndent()
}
