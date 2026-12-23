package com.omni.browser.browser

/**
 * Full-page zoom, the way Chrome's zoom works: the **whole site** grows, not just
 * the letters.
 *
 * 6.0 and 6.1 only set `WebSettings.textZoom`, which re-scales text runs and
 * leaves images, buttons, video players and fixed headers at the old size — on a
 * video site that looked like nothing happened at all. Here the zoom is applied
 * to the page's `<body>` with CSS `zoom`, which Chromium honours for layout: the
 * page is laid out again at `1 / zoom` CSS pixels wide, every box scales,
 * `position: fixed` headers stay stuck to the viewport, and the page becomes
 * horizontally scrollable exactly like a desktop browser zoomed in.
 *
 * 7.0 moved the zoom from `<html>` to `<body>`: zooming the root element replaces
 * the scroll container on pages that scroll a custom element, and that is one of
 * the ways a page could stop scrolling downwards. The body is always a safe
 * thing to scale — `<html>` keeps being the scroller.
 *
 * The script is idempotent and remembers the previous factor, so re-applying a
 * new value keeps the reader at the same place instead of jumping to the top.
 */
object PageZoom {

    const val MIN = 25
    const val MAX = 500

    fun clamp(percent: Int): Int = percent.coerceIn(MIN, MAX)

    /**
     * Zoom by [percent] (25..500). [percent] 100 removes the zoom entirely.
     *
     * The generated JavaScript never contains a `$`, so it survives Kotlin raw
     * strings; the factor is the only interpolated literal.
     */
    fun script(percent: Int): String {
        val factor = clamp(percent) / 100.0
        return """
(function () {
  try {
    var z = $factor;
    var root = document.body || document.documentElement;
    if (!root) { return; }
    var old = parseFloat(window.__omniZoom || '1');
    if (!isFinite(old) || old <= 0) { old = 1; }
    var y = window.scrollY || window.pageYOffset || 0;
    var x = window.scrollX || window.pageXOffset || 0;

    if (Math.abs(z - 1) < 0.001) {
      root.style.removeProperty('zoom');
      root.style.removeProperty('text-size-adjust');
    } else {
      root.style.zoom = String(z);
    }
    window.__omniZoom = String(z);

    // keep the same spot on the page: the scroll offset is in device pixels, so it
    // scales with the factor instead of snapping back to the top.
    var ratio = z / old;
    if (y > 0 || x > 0) {
      window.scrollTo(Math.round(x * ratio), Math.round(y * ratio));
    }
  } catch (e) {}
})();
        """.trimIndent()
    }

    /**
     * Roboto-ish trick some sites need: without this a `zoom` on `<html>` can be
     * undone by the site's own viewport handling, so the value is re-asserted once
     * after load and once after a short delay.
     */
    fun scriptWithRetry(percent: Int): String {
        val body = script(percent)
        return body + """
;
(function () {
  try {
    setTimeout(function () {
      var root = document.body || document.documentElement;
      if (!root) { return; }
      var z = window.__omniZoom;
      if (!z) { return; }
      // 7.3: re-asserting the zoom re-lays the page out. The reading position is
      // captured first and put back, so this can never look like a scroll jump.
      var y = window.scrollY || window.pageYOffset || 0;
      var x = window.scrollX || window.pageXOffset || 0;
      if (parseFloat(z) === 1) { root.style.removeProperty('zoom'); }
      else { root.style.zoom = z; }
      var ny = window.scrollY || window.pageYOffset || 0;
      if (Math.abs(ny - y) > 2) {
        window.scrollTo({ top: y, left: x, behavior: 'auto' });
      }
    }, 450);
  } catch (e) {}
})();
        """.trimIndent()
    }
}
