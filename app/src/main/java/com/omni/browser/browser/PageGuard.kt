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
 * 2. **Pages that jump back to the top on their own.** A scroll guard notices a
 *    jump to the top that no finger caused and puts the offset back. A real swipe,
 *    a wheel or a key press always counts as "the reader meant it".
 * 3. **Chrome left on the page by older builds.** Overlay nodes from the deleted
 *    element editor (and the preview badges rules can draw) are removed, together
 *    with inline accent-coloured outlines, on load and whenever the page mutates —
 *    so a selection frame with its eight handles cannot survive an edit.
 *
 * The script is idempotent: it keeps one `<style>` tag, one set of listeners and
 * one observer, and re-running it only re-runs the cleanup.
 */
object PageGuard {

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

    var SKIP_TEXT = /skip\s+(to\s+)?(the\s+)?(main\s+)?content|skip\s+to\s+main|skip\s+navigation|skip\s+to\s+the\s+content/i;
    var SKIP_ATTR = /skip|screen-?reader|sr-only|visually-?hidden/i;

    function looksLikeSkipLink(el) {
      try {
        var text = (el.textContent || '').replace(/\s+/g, ' ').trim();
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
          el.style.setProperty('display', 'none', 'important');
          el.style.setProperty('visibility', 'hidden', 'important');
          el.style.setProperty('pointer-events', 'none', 'important');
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
          if (looksLikeSkipLink(el)) {
            el.style.setProperty('display', 'none', 'important');
            el.style.setProperty('visibility', 'hidden', 'important');
          }
          if (el.blur) { el.blur(); }
        }
      } catch (e) { }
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
          el.style.setProperty('display', 'none', 'important');
          el.style.setProperty('visibility', 'hidden', 'important');
          if (el.blur) { el.blur(); }
        } catch (e) { }
      }, true);
    }

    // ------------------------------------------------------------- scroll guard
    if (!window.__omniScrollGuard) {
      window.__omniScrollGuard = true;
      var lastY = window.pageYOffset || 0;
      var lastAt = Date.now();
      var lastGesture = 0;
      var restoreUntil = 0;
      var restores = 0;
      var windowStart = Date.now();
      function gesture() { lastGesture = Date.now(); }
      var events = ['touchstart', 'touchmove', 'touchend', 'pointerdown', 'pointermove',
                    'wheel', 'keydown', 'mousedown'];
      for (var e = 0; e < events.length; e++) {
        window.addEventListener(events[e], gesture, { passive: true, capture: true });
      }
      window.addEventListener('scroll', function () {
        try {
          var y = window.pageYOffset || 0;
          var now = Date.now();
          var wentUp = lastY - y;
          var since = now - lastAt;
          if (now - windowStart > 10000) { windowStart = now; restores = 0; }
          if (now < restoreUntil) {
            lastY = y;
            lastAt = now;
            return;
          }
          // 7.3: an *upward teleport* with nothing under the finger is the page (or
          // an ad being removed above the reading position), not the reader — the
          // offset goes back. This used to fire only near the very top, which is why
          // a gallery could still jump half a screen up in the middle of a chapter.
          // A fling moves in small steps, a swipe always counts as a gesture, and the
          // guard stands down after three restores in ten seconds.
          var noGesture = now - lastGesture > 700;
          if (wentUp > 150 && since < 120 && noGesture && lastY > 200 && restores < 3) {
            restores++;
            restoreUntil = now + 450;
            var target = lastY;
            lastY = y;
            lastAt = now;
            window.scrollTo({ top: target, left: window.pageXOffset || 0, behavior: 'auto' });
            return;
          }
          lastY = y;
          lastAt = now;
        } catch (err) { }
      }, { passive: true });

      // any touch cancels a pending restore: the reader is in charge
      window.addEventListener('touchstart', function () { restoreUntil = 0; },
        { passive: true, capture: true });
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
        setTimeout(function () { queued = false; cleanup(); }, 250);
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
