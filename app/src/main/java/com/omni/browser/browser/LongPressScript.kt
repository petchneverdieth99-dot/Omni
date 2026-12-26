package com.omni.browser.browser

/**
 * 9.0: finds what is under a long press. The page is asked for the element stack at the
 * finger's position (viewport coordinates, in CSS pixels), so the link, video, picture or
 * page the reader pressed is the one described, wherever the page is scrolled.
 *
 * The result is a JSON object: `href`, `text` (the link's words), `src`, `alt`, `video`,
 * `videoTitle`, `isVideo` (a video was under the finger, even one without a plain address),
 * `selection`, `word`, `pageUrl`, `pageTitle`. Only the parts that exist are present.
 *
 * 13.0: when the finger is on plain text (no link, picture or video), the word under it is
 * selected on the page (the highlight) and returned as `word`. A word is a run of letters,
 * digits, apostrophes or hyphens; scripts without spaces give the run the finger is on, up to
 * 40 characters.
 */
object LongPressScript {

    fun build(x: Int, y: Int): String = """
(function () {
  try {
    var x = $x, y = $y;
    var stack = [];
    if (document.elementsFromPoint) {
      stack = document.elementsFromPoint(x, y) || [];
    } else if (document.elementFromPoint) {
      var one = document.elementFromPoint(x, y);
      if (one) { stack = [one]; }
    }
    var link = null, image = null, video = null;
    for (var i = 0; i < stack.length && i < 60; i++) {
      var node = stack[i];
      if (!node || node.nodeType !== 1) { continue; }
      if (!link && node.closest) { link = node.closest('a[href]'); }
      if (!image && node.tagName === 'IMG') { image = node; }
      if (!video && node.tagName === 'VIDEO') { video = node; }
    }
    var isWordChar = function (ch) {
      return /[0-9A-Za-z\u00C0-\u024F\u0370-\u03FF\u0400-\u04FF\u0E00-\u0E7F\u3040-\u30FF\u3400-\u9FFF\uAC00-\uD7AF'\u2019\-]/.test(ch);
    };
    var wordAt = function (px, py) {
      try {
        var node = null, offset = 0;
        if (document.caretRangeFromPoint) {
          var caret = document.caretRangeFromPoint(px, py);
          if (caret) { node = caret.startContainer; offset = caret.startOffset; }
        } else if (document.caretPositionFromPoint) {
          var pos = document.caretPositionFromPoint(px, py);
          if (pos) { node = pos.offsetNode; offset = pos.offset; }
        }
        if (!node || node.nodeType !== 3) { return ''; }
        var parent = node.parentNode;
        if (!parent || (parent.closest && parent.closest('input, textarea, select, [contenteditable]'))) { return ''; }
        var text = String(node.data || '');
        var anchor = offset;
        if (anchor < text.length && isWordChar(text.charAt(anchor))) {
          // the finger is on the word
        } else if (anchor > 0 && isWordChar(text.charAt(anchor - 1))) {
          anchor = anchor - 1;
        } else {
          return '';
        }
        var s = anchor, e = anchor + 1;
        while (s > 0 && isWordChar(text.charAt(s - 1))) { s--; }
        while (e < text.length && isWordChar(text.charAt(e))) { e++; }
        while (s < e && /['\u2019\-]/.test(text.charAt(s))) { s++; }
        while (e > s && /['\u2019\-]/.test(text.charAt(e - 1))) { e--; }
        if (e - s > 40) { e = s + 40; }
        if (e <= s) { return ''; }
        var range = document.createRange();
        range.setStart(node, s);
        range.setEnd(node, e);
        var sel = window.getSelection();
        // 16.0: the WebView's own long press has usually selected the word already, with its
        // blue handles. Only when nothing is selected yet is the word highlighted here.
        if (!String(sel).trim()) {
          sel.removeAllRanges();
          sel.addRange(range);
        }
        return text.slice(s, e);
      } catch (err) { return ''; }
    };
    var clean = function (text) {
      return String(text || '').replace(/\s+/g, ' ').trim().slice(0, 200);
    };
    var out = {};
    out.pageUrl = String(location.href || '');
    out.pageTitle = clean(document.title);
    if (link) {
      out.href = String(link.href || '');
      out.text = clean(link.getAttribute('aria-label') || link.getAttribute('title') ||
        link.innerText || link.textContent || '');
      if (!out.text && image) { out.text = clean(image.alt || image.title || ''); }
    }
    if (image) {
      out.src = String(image.currentSrc || image.src || '');
      out.alt = clean(image.alt || image.title || '');
      out.isImage = out.src !== '';
    }
    if (video) {
      var vsrc = String(video.currentSrc || video.src || '');
      if (!vsrc && video.querySelector) {
        var source = video.querySelector('source');
        if (source) { vsrc = String(source.src || ''); }
      }
      out.video = vsrc;
      out.isVideo = true;
      out.videoTitle = clean(video.getAttribute('aria-label') || video.getAttribute('title') || '');
    }
    if (!link && !image && !video) {
      var word = wordAt(x, y);
      if (word) { out.word = word; }
    }
    var selection = window.getSelection ? String(window.getSelection()).trim() : '';
    if (selection) { out.selection = selection; }
    return JSON.stringify(out);
  } catch (e) { return '{}'; }
})()
"""
}
