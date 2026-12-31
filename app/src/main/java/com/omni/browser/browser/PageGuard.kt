package com.omni.browser.browser

/**
 * 7.1: the page guard.
 *
 * One script that is injected into every page and answers three complaints:
 *
 * 1. **The blue square that says "Skip to content".** That is the site's own
 *    skip-navigation link. It is supposed to be invisible until a keyboard
 *    focuses it, but in a WebView it often ends up painted in the top-left
 *    corner, on top of the page, with the browser's blue focus ring around it —
 *    and its whole job is to jump the page somewhere. It is hidden here and
 *    taken out of the tab order, so it can neither show nor be tapped.
 * 2. **Scrolling is never touched.** 7.1 and 7.3 had a guard that scrolled the page
 *    back whenever it moved up without a finger. On long galleries that fought the
 *    site's own layout and looked like a loop (down, up, down, up). It is gone:
 *    the page keeps its own scroll position, as in Chrome.
 * 3. **Chrome left on the page by older builds.** Overlay nodes from the deleted
 *    element editor (and the preview badges rules can draw) are removed, together
 *    with inline accent-coloured outlines, on load and whenever the page mutates —
 *    so a selection frame with its eight handles cannot survive an edit.
 *
 * The script is idempotent: it keeps one `<style>` tag, one set of listeners and
 * one observer, and re-running it only re-runs the cleanup.
 */
object PageGuard {

    /**
     * 7.7: releases the page's focused element when the WebView loses focus.
     * (Kept, but 7.8 shows the page re-focuses its logo itself, so see the focus hold below.)
     *
     * When the WebView takes focus again (every touch asks for it), Chromium
     * restores focus to the element that had it and scrolls that element into view.
     * If that element sits near the top of the page, the page jumps back to the top
     * — on every other touch. Blurring it while the WebView is unfocused means the
     * restore has nothing to scroll to.
     */
    val RELEASE_FOCUS: String = """
(function () {
  try {
    var active = document.activeElement;
    if (active && active !== document.body && active !== document.documentElement &&
        typeof active.blur === 'function') {
      active.blur();
    }
  } catch (e) { }
})();
"""

    val SCRIPT: String = """
(function () {
  try {
    var doc = document;
    var root = doc.documentElement;
    if (!root) { return; }

    // ---------------------------------------------------------------- styling
    if (!doc.getElementById('__omni_guard_css')) {
      var style = doc.createElement('style');
      style.id = '__omni_guard_css';
      style.textContent =
        // the site tap highlight used to paint over leftover nodes
        '*{-webkit-tap-highlight-color:transparent !important}' +
        // the page keeps its own scrolling; nothing here may freeze it.
        // 7.3: no overscroll-behavior on the root — on Android WebView it can make a
        // gallery's own scroll snap back, which looked like "scrolling bounces".
        'html,body{touch-action:auto}' +
        // skip-navigation links are for keyboards only; in a WebView they are a
        // blue square in the corner that steals the first tap
        'a[href^="#"]:is([class*="skip" i],[id*="skip" i],[class*="screen-reader" i],' +
        '[class*="sr-only" i],[class*="visually-hidden" i],[class*="visuallyhidden" i])' +
        '{display:none !important;visibility:hidden !important;pointer-events:none !important}' +
        '[class*="skip-link" i],[id*="skip-link" i],[class*="skip-to-content" i]' +
        '{display:none !important;pointer-events:none !important}' +
        // 7.2: the blue square that appeared *on the site's logo* after every tap
        // was the focus ring the WebView paints on the link it just activated.
        // Links, buttons and tabindex targets never draw one now; text fields keep
        // theirs, because there you need to see where you are typing.
        '*:focus:not(:focus-visible){outline:none !important}' +
        'a:focus,a:focus-visible,button:focus,button:focus-visible,' +
        '[role="button"]:focus,[role="button"]:focus-visible,' +
        '[tabindex]:focus,[tabindex]:focus-visible,' +
        'summary:focus,label:focus,img:focus,' +
        '[role="link"]:focus,[role="link"]:focus-visible' +
        '{outline:none !important;box-shadow:none !important;' +
        '-webkit-focus-ring-color:transparent !important}' +
        'a:focus::-moz-focus-inner{border:0 !important}';
      (doc.head || root).appendChild(style);
    }

    // 7.5: hide without changing the layout. display:none takes a box out of the
    // flow, and when that box sits above the reader the text under it moves — the
    // jump the reader saw. visibility keeps the box where it is.
    function hideWithoutReflow(el) {
      el.style.setProperty('visibility', 'hidden', 'important');
      el.style.setProperty('pointer-events', 'none', 'important');
    }

    var SKIP_TEXT = /skip\s+(to\s+)?(the\s+)?(main\s+)?content|skip\s+to\s+main|skip\s+navigation|skip\s+to\s+the\s+content/i;
    var SKIP_ATTR = /skip|screen-?reader|sr-only|visually-?hidden/i;

    function looksLikeSkipLink(el) {
      try {
        // 7.5: the text of a big container is the whole page; only short, shallow
        // nodes can be a skip link, so only those are read.
        var text = el.children.length <= 2 ? (el.textContent || '').replace(/\s+/g, ' ').trim() : '';
        if (text.length > 0 && text.length <= 60 && SKIP_TEXT.test(text)) { return true; }
        var label = el.getAttribute && el.getAttribute('aria-label');
        if (label && SKIP_TEXT.test(label)) { return true; }
        var cls = (el.className && typeof el.className === 'string') ? el.className : '';
        var id = el.id || '';
        var href = el.getAttribute ? (el.getAttribute('href') || '') : '';
        if (href.charAt(0) === '#' && SKIP_ATTR.test(cls + ' ' + id)) { return true; }
        return false;
      } catch (e) { return false; }
    }

    function killSkipLinks() {
      var nodes = doc.querySelectorAll('a, button, [role="link"], [role="button"], span, div');
      for (var i = 0; i < nodes.length; i++) {
        var el = nodes[i];
        if (!looksLikeSkipLink(el)) { continue; }
        try {
          hideWithoutReflow(el);
          el.setAttribute('tabindex', '-1');
          el.setAttribute('aria-hidden', 'true');
          if (doc.activeElement === el && el.blur) { el.blur(); }
        } catch (e) { }
      }
    }

    // ------------------------------------------------------- leftover overlays
    var OMNI_IDS = ['__omni_editor_root', '__omni_hygiene_root', 'omni-picker-overlay',
                    'omni-picker-label', 'omni-picker-bar', 'omni-picker-style',
                    'omni-zoom-badge', 'omni-rule-handles'];
    var OMNI_MARKS = ['data-omni-preview', 'data-omni-rule', 'data-omni-editor',
                      'data-omni-handle', 'data-omni-tagged', 'data-omni-tag'];
    var ACCENTS = ['#fcee0a', 'rgb(252, 238, 10)', 'rgb(252,238,10)', '#00e5a0',
                   'rgb(0, 229, 160)', 'rgb(0,229,160)'];

    function stripAccentFrame(el) {
      try {
        if (!el || !el.style || !el.style.cssText) { return; }
        var text = el.style.cssText.toLowerCase();
        var hit = false;
        for (var a = 0; a < ACCENTS.length; a++) {
          if (text.indexOf(ACCENTS[a]) >= 0) { hit = true; break; }
        }
        if (!hit) { return; }
        el.style.removeProperty('outline');
        el.style.removeProperty('outline-offset');
        el.style.removeProperty('border');
        el.style.removeProperty('border-color');
        el.style.removeProperty('box-shadow');
        el.style.removeProperty('cursor');
      } catch (e) { }
    }

    function scrubOverlays() {
      for (var i = 0; i < OMNI_IDS.length; i++) {
        var node = doc.getElementById(OMNI_IDS[i]);
        while (node && node.parentNode) {
          node.parentNode.removeChild(node);
          node = doc.getElementById(OMNI_IDS[i]);
        }
      }
      for (var m = 0; m < OMNI_MARKS.length; m++) {
        var tagged = doc.querySelectorAll('[' + OMNI_MARKS[m] + ']');
        for (var t = 0; t < tagged.length; t++) {
          var el = tagged[t];
          try {
            stripAccentFrame(el);
            el.style.removeProperty('background-color');
            el.removeAttribute(OMNI_MARKS[m]);
          } catch (e) { }
        }
      }
      // a preview badge is a tiny absolutely positioned chip we add ourselves
      var chips = doc.querySelectorAll('div, span');
      for (var c = 0; c < chips.length; c++) {
        var chip = chips[c];
        var txt = (chip.textContent || '').trim();
        if (chip.children.length) { continue; }
        if (txt !== 'Omni match' && txt !== 'Omni rule') { continue; }
        try { if (chip.parentNode) { chip.parentNode.removeChild(chip); } } catch (e) { }
      }
      stripAccentFrame(doc.documentElement);
      stripAccentFrame(doc.body);
      var styled = doc.querySelectorAll('[style]');
      for (var s = 0; s < styled.length; s++) { stripAccentFrame(styled[s]); }
    }

    // ------------------------------------------------------- focus left behind
    //
    // Tapping the site's logo (or any link) used to leave it focused, and the
    // WebView then drew a blue/grey rectangle around it — the "square that appears
    // on the logo". Links are blurred after the tap that opened them, and a focused
    // skip/reader-only node is hidden outright. Text fields are left alone.
    function isTextField(el) {
      if (!el) { return false; }
      var tag = (el.tagName || '').toLowerCase();
      if (tag === 'input' || tag === 'textarea' || tag === 'select') { return true; }
      return !!(el.isContentEditable);
    }

    function dropFocus() {
      try {
        var el = doc.activeElement;
        if (!el || el === doc.body || el === doc.documentElement) { return; }
        if (isTextField(el)) { return; }
        var tag = (el.tagName || '').toLowerCase();
        if (tag === 'a' || tag === 'button' || tag === 'summary' || tag === 'label' ||
            el.hasAttribute('tabindex') || el.getAttribute('role') === 'link' ||
            el.getAttribute('role') === 'button') {
          if (looksLikeSkipLink(el)) { hideWithoutReflow(el); }
          if (el.blur) { el.blur(); }
        }
      } catch (e) { }
    }

    // ------------------------------------------------- suggestion lists keep the field
    //
    // 17.x: a tap on an item of a suggestion list (Gender, Tags, Genre and similar) used to
    // blur the text field first, so the list closed before the tap landed. While a text field
    // has focus, a press on a list item no longer moves the focus, so the list stays open and
    // the item is chosen.
    if (!window.__omniSuggestKeep) {
      window.__omniSuggestKeep = true;
      var SUGGEST_SEL = '[role="listbox"],[role="option"],[role="menu"],[role="menuitem"],' +
        '[role="combobox"] ~ *,[class*="suggest" i],[class*="autocomplete" i],' +
        '[class*="typeahead" i],[class*="listbox" i],[class*="dropdown-menu" i],' +
        '[class*="select-menu" i],[id*="suggest" i],[id*="autocomplete" i],' +
        '[class*="select2" i],[class*="choices" i],[class*="chosen" i],[class*="multiselect" i],' +
        '[class*="taglist" i],[class*="tag-list" i],[class*="genre" i],[class*="gender" i]';
      // 30.6: any item of a list that opens over the page (a combobox panel, a dropdown, a tag
      // picker) counts too, however the site names its classes
      var LIST_SEL = 'li,[role="listitem"],[role="presentation"],label,[data-value],' +
        '[class*="option" i],[class*="item" i],[class*="chip" i],[class*="tag" i],[class*="choice" i],' +
        '[class*="pick" i],[class*="select" i],[class*="dropdown" i],[class*="combo" i]';
      var isFieldEl = function (el) {
        if (!el) { return false; }
        var tag = (el.tagName || '').toLowerCase();
        return tag === 'input' || tag === 'textarea' || !!el.isContentEditable;
      };
      // an element that is laid over the page (absolute or fixed), or inside one
      var overPage = function (el) {
        for (var n = el, depth = 0; n && n !== doc.body && n !== doc.documentElement && depth < 12; n = n.parentElement, depth++) {
          var position = window.getComputedStyle(n).position;
          if (position === 'absolute' || position === 'fixed') { return true; }
        }
        return false;
      };
      var keepField = function (event) {
        try {
          var target = event.target;
          if (!isFieldEl(doc.activeElement) || isFieldEl(target)) { return; }
          if (!target || !target.closest) { return; }
          if (!target.closest(SUGGEST_SEL)) {
            var item = target.closest(LIST_SEL);
            if (!item || !overPage(item)) { return; }
          }
          // the press is taken here: the field keeps the cursor, and the item still gets its tap
          if (event.cancelable) { event.preventDefault(); }
        } catch (e) { }
      };
      doc.addEventListener('pointerdown', keepField, { capture: true, passive: false });
      doc.addEventListener('mousedown', keepField, { capture: true, passive: false });
    }

    if (!window.__omniFocusGuard) {
      window.__omniFocusGuard = true;
      var pointerEvents = ['click', 'touchend', 'pointerup', 'mouseup'];
      for (var p = 0; p < pointerEvents.length; p++) {
        window.addEventListener(pointerEvents[p], function () {
          setTimeout(dropFocus, 60);
        }, { passive: true, capture: true });
      }
      doc.addEventListener('focusin', function (event) {
        var el = event && event.target;
        if (!el || !looksLikeSkipLink(el)) { return; }
        try {
          hideWithoutReflow(el);
          if (el.blur) { el.blur(); }
        } catch (e) { }
      }, true);
    }

    // ------------------------------------------------------------- scroll: none
    //
    // 7.5: there is deliberately no scroll code here at all. The 7.1 and 7.3 guards
    // scrolled the page back whenever it moved upward without a finger on it. On
    // nhentai and hentaiforce a gallery moves by itself while its images load, so
    // the guard "corrected" a move the reader never made, the site reacted to the
    // correction, and the page went down, up, down, up on every scroll. The page
    // keeps its own scroll position, exactly as in Chrome.

    // ------------------------------------------------ focus never jumps the page
    //
    // 7.8: the scroll-jump log showed the same thing every time. A few milliseconds
    // after a touch, the page focused the site's logo link (a.navbar-brand, at the
    // top of the document), and the page jumped to the top with it. A focus call
    // scrolls the element into view. Focus on an element that is entirely above
    // the viewport is never wanted to scroll the reader, so it is taken without the
    // scroll. Focus itself still moves, exactly as before; only the scroll is held.
    if (!window.__omniFocusHold && window.HTMLElement && HTMLElement.prototype.focus) {
      window.__omniFocusHold = true;
      var nativeFocus = HTMLElement.prototype.focus;
      HTMLElement.prototype.focus = function (options) {
        try {
          var box = this.getBoundingClientRect();
          if (box.bottom < 0 && !(options && options.preventScroll)) {
            options = Object.assign({}, options || {}, { preventScroll: true });
            if (window.__omniJumpNote) {
              var where = String(new Error().stack || '').split('\n').slice(2, 4).join(' | ');
              window.__omniJumpNote('focus-held', 'script focus() on ' + ((this.tagName || '') + ' ' + (this.className || '')).trim() + ' from ' + where.slice(0, 200));
            }
          }
        } catch (e) { }
        return nativeFocus.call(this, options);
      };
    }

    // 7.9: whoever focuses an element above the reader, a focus that moves the
    // reader up is undone. The reader's last known position is kept from the scroll
    // events; a focus that lands above it, and leaves the page higher by more than
    // 150 px, is put back. A finger on the element itself is left alone.
    if (!window.__omniFocusUndo) {
      window.__omniFocusUndo = true;
      var keptY = window.pageYOffset || 0;
      var touchedNode = null;
      window.addEventListener('scroll', function () {
        keptY = window.pageYOffset || 0;
      }, { passive: true });
      window.addEventListener('touchstart', function (event) {
        touchedNode = event.target;
      }, { passive: true, capture: true });
      document.addEventListener('focusin', function (event) {
        try {
          var el = event.target;
          if (!el || !el.getBoundingClientRect) { return; }
          var box = el.getBoundingClientRect();
          var nowY = window.pageYOffset || 0;
          var wasAbove = (box.top + nowY) + box.height <= keptY + 1;
          if (!wasAbove || nowY > keptY - 150) { return; }
          if (touchedNode && el.contains && el.contains(touchedNode)) { return; }
          window.scrollTo(0, keptY);
          if (window.__omniJumpNote) {
            window.__omniJumpNote('focus-undone', 'focus on ' + ((el.tagName || '') + ' ' + (el.className || '')).trim() + ' moved the reader from ' + keptY + ' to ' + nowY + ', put back');
          }
        } catch (e) { }
      }, true);
    }

    // ----------------------------------------------------- scroll jump recorder
    //
    // 7.6: this only observes. When the page moves up (a large upward scroll right
    // after a downward one — with or without a finger on it), the DOM changes
    // of the last two seconds are sent to the app's "Scroll jump log". Nothing on
    // the page is changed here.
    if (!window.__omniJumpRec) {
      window.__omniJumpRec = true;
      var jumpRecent = [];
      var jumpTouch = 0;
      var jumpY = window.pageYOffset || 0;
      var jumpDy = 0;
      var jumpSent = [];
      function jumpDescribe(node) {
        try {
          if (!node) { return '-'; }
          if (node.nodeType !== 1) { return '#' + node.nodeName; }
          var s = String(node.tagName || '').toLowerCase();
          if (node.id) { s += '#' + String(node.id).slice(0, 40); }
          var cls = typeof node.className === 'string' ? node.className : '';
          if (cls) { s += '.' + cls.trim().split(' ').slice(0, 3).join('.').slice(0, 60); }
          return s;
        } catch (e) { return '?'; }
      }
      function jumpNote(kind, text) {
        var now = Date.now();
        jumpRecent.push({ t: now, k: kind, d: String(text).slice(0, 160) });
        var cut = now - 2000;
        while (jumpRecent.length && jumpRecent[0].t < cut) { jumpRecent.shift(); }
        if (jumpRecent.length > 150) { jumpRecent.splice(0, jumpRecent.length - 150); }
      }
      function jumpTouched() { jumpTouch = Date.now(); }
      var jumpTouchEvents = ['touchstart', 'touchmove', 'touchend', 'wheel', 'mousedown', 'keydown'];
      for (var jt = 0; jt < jumpTouchEvents.length; jt++) {
        window.addEventListener(jumpTouchEvents[jt], jumpTouched, { passive: true, capture: true });
      }
      window.addEventListener('resize', function () {
        jumpNote('resize', 'viewport ' + window.innerWidth + 'x' + window.innerHeight);
      }, { passive: true });
      window.addEventListener('focusin', function (event) {
        jumpNote('focus', jumpDescribe(event.target));
      }, true);
      window.__omniJumpNote = jumpNote;
      try {
        var jumpObserver = new MutationObserver(function (records) {
          var limit = Math.min(records.length, 60);
          for (var m = 0; m < limit; m++) {
            var rec = records[m];
            if (rec.type === 'attributes') {
              var value = rec.target.getAttribute ? rec.target.getAttribute(rec.attributeName) : '';
              jumpNote('attr', jumpDescribe(rec.target) + ' ' + rec.attributeName + '=' + String(value).slice(0, 80));
            } else if (rec.addedNodes.length || rec.removedNodes.length) {
              jumpNote('nodes', jumpDescribe(rec.target) + ' +' + rec.addedNodes.length + ' -' + rec.removedNodes.length);
            }
          }
        });
        jumpObserver.observe(document, {
          childList: true, subtree: true, attributes: true, attributeFilter: ['style', 'class', 'hidden']
        });
      } catch (e) { }
      window.addEventListener('scroll', function () {
        try {
          var now = Date.now();
          var y = window.pageYOffset || 0;
          var before = jumpY;
          var dy = y - jumpY;
          var prevDy = jumpDy;
          jumpY = y;
          jumpDy = dy;
          // a jump: a big upward step, right after the page was moving down, with no finger
          if (dy > -150 || prevDy < -10) { return; }
          jumpSent = jumpSent.filter(function (t) { return now - t < 60000; });
          if (jumpSent.length >= 30) { return; }
          jumpSent.push(now);
          var bridge = window.OmniBridge;
          if (!bridge || typeof bridge.postMessage !== 'function') { return; }
          var notes = jumpRecent.filter(function (n) { return now - n.t <= 1500; }).slice(-30);
          bridge.postMessage(JSON.stringify({
            type: 'scroll-jump',
            from: before,
            to: y,
            dy: dy,
            touchAgoMs: now - jumpTouch,
            touched: now - jumpTouch < 700,
            activeEl: jumpDescribe(document.activeElement),
            docHeight: document.documentElement ? document.documentElement.scrollHeight : 0,
            viewport: window.innerHeight,
            notes: notes
          }));
        } catch (err) { }
      }, { passive: true });
    }

    // ---------------------------------------------------------------- run + keep
    function cleanup() {
      try { killSkipLinks(); } catch (e) { }
      try { scrubOverlays(); } catch (e) { }
    }

    cleanup();
    if (doc.readyState === 'loading') {
      doc.addEventListener('DOMContentLoaded', cleanup);
    }
    window.addEventListener('load', cleanup);

    if (!window.__omniGuardObserver && doc.body) {
      var queued = false;
      var observer = new MutationObserver(function () {
        if (queued) { return; }
        queued = true;
        setTimeout(function () { queued = false; cleanup(); }, 700);
      });
      try {
        observer.observe(doc.body, { childList: true, subtree: true });
        window.__omniGuardObserver = observer;
      } catch (e) { }
    }
    setTimeout(cleanup, 500);
    setTimeout(cleanup, 1800);
    setTimeout(cleanup, 4000);
    setTimeout(cleanup, 9000);
  } catch (e) {
    if (window.console && console.warn) { console.warn('Omni page guard skipped: ' + e); }
  }
})();
    """.trimIndent()
}
