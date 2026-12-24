package com.omni.browser.browser

/**
 * 10.0: stops the page's own context menu over links, pictures and videos, so the long press
 * is answered once, by the app (see LongPressScript). It no longer reports the element: the
 * app asks for it at the press position, which knows the video and the picture too.
 */
object ContextScript {

    val SCRIPT = """
(function () {
  if (window.__omniContextInstalled) { return; }
  window.__omniContextInstalled = true;

  document.addEventListener('contextmenu', function (e) {
    try {
      var el = e.target;
      if (!el || !el.closest) { return; }
      if (el.closest('a[href], img, video')) { e.preventDefault(); }
    } catch (err) { }
  }, true);
})();
    """.trimIndent()
}
