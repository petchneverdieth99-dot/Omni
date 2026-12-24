package com.omni.browser.browser

/**
 * 9.0: finds what is under a long press. The page is asked for the element stack at the
 * finger's position (viewport coordinates, in CSS pixels), so the link, video, picture or
 * page the reader pressed is the one described, wherever the page is scrolled.
 *
 * The result is a JSON object: `href`, `text` (the link's words), `src`, `alt`, `video`,
 * `videoTitle`, `isVideo` (a video was under the finger, even one without a plain address),
 * `selection`, `pageUrl`, `pageTitle`. Only the parts that exist are present.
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
    var selection = window.getSelection ? String(window.getSelection()).trim() : '';
    if (selection) { out.selection = selection; }
    return JSON.stringify(out);
  } catch (e) { return '{}'; }
})()
"""
}
