package com.omni.browser.browser

/**
 * Element editor page half (6.0).
 *
 * 5.0 drew the orange/green selection box and its handles *inside the page*.
 * Two things went wrong with that: a leftover box could sit in the top-left
 * corner of a page forever and swallow taps, and the handles lived in a
 * zero-sized fixed host, so on many pages touching them did nothing.
 *
 * 6.0 keeps only the parts that must run in the page:
 *  - selecting the tapped element (a capture-phase click listener),
 *  - reporting its rectangle + the visual viewport scale, so the **native**
 *    overlay can draw a real, touchable frame,
 *  - applying the geometry the native frame hands back.
 *
 * Nothing is drawn in the page any more, and the persisted rule format is
 * unchanged: `transform: translate(dx,dy)` plus inline `width`/`height`.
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

  var current = null;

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
      var parts = inline.split(/\s+(?![^(]*\))/);
      var kept = [];
      for (var i = 0; i < parts.length; i++) {
        var p = parts[i].trim();
        if (p && p.indexOf('translate') !== 0) { kept.push(p); }
      }
      return kept.join(' ');
    } catch (e) { return ''; }
  }

  var base = '';

  function rectOf(el) {
    var r = el.getBoundingClientRect();
    var vv = window.visualViewport;
    var ox = vv ? vv.offsetLeft : 0;
    var oy = vv ? vv.offsetTop : 0;
    var t = txOf(el);
    return {
      l: r.left - ox,
      t: r.top - oy,
      w: r.width,
      h: r.height,
      vw: vv ? vv.width : document.documentElement.clientWidth,
      tx: Math.round(t.x),
      ty: Math.round(t.y),
      selector: cssPath(el),
      tag: el.tagName ? el.tagName.toLowerCase() : '',
      text: ((el.innerText || el.textContent || '').trim()).slice(0, 120),
      href: el.href ? String(el.href) : '',
      src: el.currentSrc || el.src || '',
      pageUrl: location.href,
      pageTitle: document.title
    };
  }

  function select(el) {
    if (!el) { return; }
    current = el;
    base = baseTransform(el);
    post('editor-select', rectOf(el));
  }

  function onClick(e) {
    try {
      e.preventDefault();
      e.stopPropagation();
      select(e.target);
    } catch (err) {}
  }

  document.addEventListener('click', onClick, true);

  /** The native overlay polls this: rectangle + scale + current transform. */
  window.__omniEditorRect = function () {
    try {
      if (!current || !current.isConnected) { return ''; }
      return JSON.stringify(rectOf(current));
    } catch (e) { return ''; }
  };

  function applySize(el, w, h) {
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
      el.style.setProperty('width', Math.round(w) + 'px', 'important');
      el.style.setProperty('height', Math.round(h) + 'px', 'important');
    } catch (e) {}
  }

  function applyMove(el, tx, ty) {
    try {
      var value = (base ? base + ' ' : '') +
        'translate(' + Math.round(tx) + 'px,' + Math.round(ty) + 'px)';
      el.style.setProperty('transform', value, 'important');
      el.style.setProperty('will-change', 'transform', 'important');
      if (!el.style.zIndex) { el.style.setProperty('z-index', '2', 'important'); }
    } catch (e) {}
  }

  /** Live preview from the native frame; nothing is persisted here. */
  window.__omniEditorApply = function (tx, ty, w, h) {
    try {
      if (!current) { return; }
      if (w > 0 && h > 0) { applySize(current, w, h); }
      applyMove(current, tx, ty);
    } catch (e) {}
  };

  /** Drag finished: report the geometry so the Kotlin side saves one rule. */
  window.__omniEditorFinish = function (tx, ty, w, h) {
    try {
      if (!current) { return; }
      if (w > 0 && h > 0) { applySize(current, w, h); }
      applyMove(current, tx, ty);
      post('editor-geometry', {
        selector: cssPath(current),
        tx: Math.round(tx),
        ty: Math.round(ty),
        width: Math.round(Math.max(0, w)),
        height: Math.round(Math.max(0, h))
      });
    } catch (e) {}
  };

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
    } catch (e) {}
  };

  window.__omniEditorSetStyle = function (prop, value) {
    try {
      if (!current) { return; }
      current.style.setProperty(prop, value, 'important');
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
    } catch (e) {}
  };

  window.__omniEditorReset = function () {
    try {
      if (!current) { return; }
      current.style.removeProperty('transform');
      current.style.removeProperty('width');
      current.style.removeProperty('height');
      base = '';
      post('editor-geometry', {
        selector: cssPath(current), tx: 0, ty: 0, width: 0, height: 0
      });
    } catch (e) {}
  };

  window.__omniEditorStop = function () {
    try {
      window.__omniEditorActive = false;
      document.removeEventListener('click', onClick, true);
      current = null;
      base = '';
    } catch (e) {}
  };

  post('editor-ready', {});
})();
    """.trimIndent()
}
