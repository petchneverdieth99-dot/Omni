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
     * 7.4: Chrome's own zoom ladder.
     *
     * Chrome does not move in fixed steps: pressing + from 100 % gives 110 %, from
     * 110 % gives 125 %, from 125 % gives 150 %, and going down walks the same
     * ladder backwards (150 → 125 → 110 → 100 → 90 → 80 → 75 → 67 → 50 …). Using
     * the identical list is what makes "Zoom" in Omni feel like Chrome's.
     */
    val LEVELS = intArrayOf(
        25, 33, 40, 50, 67, 75, 80, 90, 100, 110, 125, 150, 175, 200, 250, 300, 400, 500
    )

    /** The next level up from [percent] (Chrome clamps at 500 %). */
    fun zoomIn(percent: Int): Int {
        val current = clamp(percent)
        for (level in LEVELS) {
            if (level > current) return level
        }
        return MAX
    }

    /** The next level down from [percent] (Chrome stops at 25 %). */
    fun zoomOut(percent: Int): Int {
        val current = clamp(percent)
        for (index in LEVELS.indices.reversed()) {
            if (LEVELS[index] < current) return LEVELS[index]
        }
        return MIN
    }

    /** A value that is not on the ladder snaps to the level at or below it. */
    fun snap(percent: Int): Int {
        val current = clamp(percent)
        var best = LEVELS[0]
        for (level in LEVELS) {
            if (level <= current) best = level
        }
        return best
    }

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
