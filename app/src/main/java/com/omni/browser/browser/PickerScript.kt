package com.omni.browser.browser

/**
 * The in-page element picker.
 *
 * It is injected only when the user asks for it, it never exposes app data,
 * and the only thing it sends back is a description of the tapped element
 * (selector + a few attribute hints) through the strictly validated bridge.
 */
object PickerScript {

    fun build(): String = SCRIPT

    private val SCRIPT = """
(function () {
  try {
    if (window.__omniPickerActive) { return true; }
    window.__omniPickerActive = true;

    var overlay = document.createElement('div');
    overlay.id = 'omni-picker-overlay';
    overlay.style.cssText = 'position:fixed;z-index:2147483646;pointer-events:none;border:2px solid #00e5a0;' +
      'background:rgba(0,229,160,0.18);border-radius:3px;display:none;box-sizing:border-box;left:0;top:0;' +
      'width:0;height:0;';

    var label = document.createElement('div');
    label.id = 'omni-picker-label';
    label.style.cssText = 'position:fixed;z-index:2147483647;pointer-events:none;background:#04231b;' +
      'color:#00e5a0;font:600 11px monospace;padding:2px 6px;border-radius:3px;display:none;' +
      'max-width:92vw;overflow:hidden;white-space:nowrap;text-overflow:ellipsis;';

    var bar = document.createElement('div');
    bar.id = 'omni-picker-bar';
    bar.style.cssText = 'position:fixed;left:0;right:0;bottom:0;z-index:2147483647;background:#08130f;' +
      'color:#e8fff8;font:13px sans-serif;padding:12px 14px;display:flex;gap:12px;align-items:center;' +
      'box-shadow:0 -2px 14px rgba(0,0,0,.55);border-top:1px solid #00e5a0;';
    bar.innerHTML = '<span style="flex:1;line-height:1.35">Omni picker: tap the element you want to change.</span>' +
      '<button id="omni-picker-cancel" style="background:#00e5a0;color:#04231b;border:0;border-radius:6px;' +
      'padding:8px 14px;font:600 13px sans-serif">Cancel</button>';

    var style = document.createElement('style');
    style.id = 'omni-picker-style';
    style.textContent = '#omni-picker-overlay,#omni-picker-label{pointer-events:none}' +
      'html.__omni-picking,html.__omni-picking *{cursor:crosshair !important}';

    function attach() {
      try {
        (document.body || document.documentElement).appendChild(overlay);
        (document.body || document.documentElement).appendChild(label);
        (document.body || document.documentElement).appendChild(bar);
        (document.head || document.documentElement).appendChild(style);
        document.documentElement.classList.add('__omni-picking');
      } catch (e) {}
    }

    function stop() {
      try {
        window.__omniPickerActive = false;
        document.documentElement.classList.remove('__omni-picking');
        document.removeEventListener('click', onClick, true);
        document.removeEventListener('pointermove', onMove, true);
        document.removeEventListener('touchstart', onTouch, true);
        document.removeEventListener('keydown', onKey, true);
        [overlay, label, bar, style].forEach(function (node) {
          if (node && node.parentNode) { node.parentNode.removeChild(node); }
        });
      } catch (e) {}
    }

    function highlight(el) {
      if (!el || !el.getBoundingClientRect) { return; }
      var r = el.getBoundingClientRect();
      overlay.style.display = 'block';
      overlay.style.left = r.left + 'px';
      overlay.style.top = r.top + 'px';
      overlay.style.width = Math.max(r.width, 2) + 'px';
      overlay.style.height = Math.max(r.height, 2) + 'px';
      label.style.display = 'block';
      label.textContent = describeTag(el) + '  ' + Math.round(r.width) + 'x' + Math.round(r.height);
      var top = r.top - 20;
      if (top < 4) { top = Math.min(r.bottom + 4, window.innerHeight - 24); }
      label.style.left = Math.max(4, Math.min(r.left, window.innerWidth - 160)) + 'px';
      label.style.top = top + 'px';
    }

    function describeTag(el) {
      var tag = el.tagName ? el.tagName.toLowerCase() : '?';
      if (el.id) { return tag + '#' + el.id; }
      var cls = (typeof el.className === 'string' ? el.className : '').trim().split(/\s+/).slice(0, 2).join('.');
      return cls ? tag + '.' + cls : tag;
    }

    function escapeIdent(value) {
      if (window.CSS && CSS.escape) { return CSS.escape(value); }
      return String(value).replace(/[^a-zA-Z0-9_-]/g, function (ch) { return '\\' + ch; });
    }

    function uniqueSelector(selector) {
      try { return document.querySelectorAll(selector).length === 1; } catch (e) { return false; }
    }

    function cssPath(el) {
      if (!el || el.nodeType !== 1) { return ''; }
      try {
        if (el.id && uniqueSelector('#' + escapeIdent(el.id))) {
          return '#' + escapeIdent(el.id);
        }
        var attrs = ['data-id', 'post-id', 'data-fullname', 'data-testid', 'data-post-id',
          'name', 'itemprop', 'aria-label', 'href', 'src', 'role'];
        for (var a = 0; a < attrs.length; a++) {
          var value = el.getAttribute(attrs[a]);
          if (!value || value.length > 140) { continue; }
          var candidate = el.tagName.toLowerCase() + '[' + attrs[a] + '="' +
            value.replace(/"/g, '\\"') + '"]';
          if (uniqueSelector(candidate)) { return candidate; }
        }
        var parts = [];
        var node = el;
        for (var depth = 0; node && node.nodeType === 1 && node !== document.documentElement; depth++) {
          var tag = node.tagName.toLowerCase();
          var index = 1;
          var sibling = node;
          while (sibling.previousElementSibling) {
            sibling = sibling.previousElementSibling;
            if (sibling.tagName === node.tagName) { index++; }
          }
          parts.unshift(tag + ':nth-of-type(' + index + ')');
          var partial = parts.join(' > ');
          if (uniqueSelector(partial)) { return partial; }
          node = node.parentElement;
          if (depth > 14) { break; }
        }
        return parts.join(' > ');
      } catch (e) {
        return el.tagName ? el.tagName.toLowerCase() : '';
      }
    }

    function firstHref(el) {
      try {
        if (!el || !el.closest) { return ''; }
        var anchor = el.closest('a[href]');
        if (anchor) { return anchor.href || ''; }
        var inner = el.querySelector('a[href]');
        if (inner) { return inner.href || ''; }
      } catch (e) {}
      return '';
    }

    function collectHints(el) {
      var hints = { href: '', youtubeVideo: '', danbooruPost: '', redditPost: '', wtrlabItem: '' };
      try {
        hints.href = firstHref(el);
        var videoAttr = el.closest('[video-id]');
        if (videoAttr) { hints.youtubeVideo = videoAttr.getAttribute('video-id') || ''; }
        if (!hints.youtubeVideo && hints.href) {
          var match = hints.href.match(/[?&]v=([A-Za-z0-9_-]{6,20})/);
          if (match) { hints.youtubeVideo = match[1]; }
        }
        if (!hints.youtubeVideo && location.hostname.indexOf('youtube') >= 0) {
          var watch = location.href.match(/[?&]v=([A-Za-z0-9_-]{6,20})/);
          if (watch) { hints.youtubeVideo = watch[1]; }
        }
        if (location.hostname.indexOf('danbooru') >= 0) {
          var postNode = el.closest('[data-id]');
          if (postNode) { hints.danbooruPost = postNode.getAttribute('data-id') || ''; }
          if (!hints.danbooruPost) {
            var postMatch = hints.href.match(/\/posts\/(\d+)/);
            if (postMatch) { hints.danbooruPost = postMatch[1]; }
          }
        }
        var postIdNode = el.closest('[post-id]');
        if (postIdNode) { hints.redditPost = postIdNode.getAttribute('post-id') || ''; }
        if (!hints.redditPost) {
          var fullname = el.closest('[data-fullname^="t3_"]');
          if (fullname) { hints.redditPost = (fullname.getAttribute('data-fullname') || '').substring(3); }
        }
        if (!hints.redditPost) {
          var commentMatch = hints.href.match(/\/comments\/([a-z0-9]{4,10})/i);
          if (commentMatch) { hints.redditPost = commentMatch[1]; }
        }
        if (location.hostname.indexOf('wtr-lab') >= 0) {
          var novelMatch = hints.href.match(/novel\/(\d+)/) || hints.href.match(/\/(\d{3,})\//);
          if (novelMatch) { hints.wtrlabItem = novelMatch[1]; }
        }
      } catch (e) {}
      return hints;
    }

    function describe(el) {
      var rect = el.getBoundingClientRect ? el.getBoundingClientRect() : { width: 0, height: 0 };
      var hints = collectHints(el);
      var text = '';
      try { text = (el.innerText || el.textContent || '').trim(); } catch (e) {}
      return {
        selector: cssPath(el),
        tag: el.tagName ? el.tagName.toLowerCase() : '',
        id: el.id || '',
        classes: (typeof el.className === 'string' ? el.className : '').slice(0, 200),
        text: text.slice(0, 200),
        width: Math.round(rect.width),
        height: Math.round(rect.height),
        pageUrl: location.href,
        host: location.hostname,
        title: document.title.slice(0, 120),
        youtubeVideo: hints.youtubeVideo,
        danbooruPost: hints.danbooruPost,
        redditPost: hints.redditPost,
        wtrlabItem: hints.wtrlabItem,
        href: hints.href.slice(0, 300)
      };
    }

    function targetFromEvent(event) {
      var target = event.target;
      if (!target || target.nodeType !== 1) { return null; }
      if (target.closest && target.closest('#omni-picker-bar')) { return null; }
      return target;
    }

    function onMove(event) {
      var target = targetFromEvent(event);
      if (target) { highlight(target); }
    }

    function onTouch(event) {
      try {
        var touch = event.touches && event.touches[0];
        var target = touch ? document.elementFromPoint(touch.clientX, touch.clientY) : null;
        if (target) { highlight(target); }
      } catch (e) {}
    }

    function onClick(event) {
      var target = targetFromEvent(event);
      if (!target) { return; }
      try {
        event.preventDefault();
        event.stopPropagation();
        if (event.stopImmediatePropagation) { event.stopImmediatePropagation(); }
      } catch (e) {}
      var data = null;
      try { data = describe(target); } catch (e) {}
      if (data) {
        try {
          if (window.OmniBridge && window.OmniBridge.postMessage) {
            window.OmniBridge.postMessage(JSON.stringify({ type: 'pick', payload: data }));
          }
        } catch (e) {}
      }
      stop();
    }

    function onKey(event) {
      if (event.key === 'Escape') { stop(); }
    }

    attach();
    document.addEventListener('click', onClick, true);
    document.addEventListener('pointermove', onMove, true);
    document.addEventListener('touchstart', onTouch, true);
    document.addEventListener('keydown', onKey, true);
    var cancel = document.getElementById('omni-picker-cancel');
    if (cancel) {
      cancel.addEventListener('click', function (event) {
        event.preventDefault();
        event.stopPropagation();
        stop();
      }, true);
    }
    return true;
  } catch (e) {
    return false;
  }
})();
    """.trimIndent()
}
