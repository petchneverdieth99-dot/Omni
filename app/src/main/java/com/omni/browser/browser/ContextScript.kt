package com.omni.browser.browser

/** Reports the element long-pressed on a page so Kotlin can build the menu. */
object ContextScript {

    val SCRIPT = """
(function () {
  if (window.__omniContextInstalled) { return; }
  window.__omniContextInstalled = true;

  function post(payload) {
    try {
      window.OmniBridge.postMessage(JSON.stringify({ type: 'context', payload: payload }));
    } catch (e) {}
  }

  document.addEventListener('contextmenu', function (e) {
    try {
      var el = e.target;
      if (!el || !el.closest) { return; }
      var link = el.closest('a[href]');
      var image = el.closest('img');
      var video = el.closest('video');
      if (!link && !image && !video) { return; }
      e.preventDefault();
      var text = '';
      if (link) {
        text = (link.innerText || link.textContent || link.getAttribute('aria-label') ||
          link.title || '').trim();
      }
      if (!text) {
        text = (el.innerText || el.textContent || '').trim();
      }
      var selection = '';
      try {
        selection = String(window.getSelection() || '').trim();
      } catch (err) {}
      post({
        href: link ? String(link.href) : '',
        text: text.slice(0, 300),
        src: image ? String(image.currentSrc || image.src || '') :
          (video ? String(video.currentSrc || video.src || '') : ''),
        tag: el.tagName ? el.tagName.toLowerCase() : '',
        isImage: !!image,
        isVideo: !!video,
        selection: selection.slice(0, 300),
        pageUrl: location.href,
        pageTitle: document.title
      });
    } catch (err) {}
  }, true);
})();
    """.trimIndent()
}
