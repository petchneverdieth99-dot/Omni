package com.omni.browser.browser

/**
 * Full-page zoom, the way Chrome's zoom works.
 *
 * Chrome does not scale the picture of a page. It changes the **layout viewport**: at
 * 50 % the page is laid out in twice as many CSS pixels, so `window.innerWidth`, every
 * `@media` query and every grid that counts its columns from the width all change. That
 * is why a video grid goes from three columns at 80 % to two at 150 %.
 *
 * 7.x scaled `<body>` with CSS `zoom`, which changes the size of the boxes but not the
 * width the page thinks it has, so responsive layouts did not reflow.
 *
 * 8.0 does what Chrome does. The zoom is set on the page's own viewport `<meta>`:
 *
 *  - the layout width becomes `base / zoom` CSS pixels, where `base` is the width the page
 *    had at 100 %;
 *  - the initial scale becomes `zoom × screen / base`, so the page still fills the screen
 *    width and is exactly `zoom` times its 100 % size.
 *
 * The page's own viewport settings are kept (its other keys stay; width, initial and
 * min/max scale are replaced so the zoom is honoured). The page's original content is kept
 * in `data-omni-orig`, so 100 % puts it back exactly. A site that rewrites its viewport
 * while zoomed is re-zoomed by a MutationObserver. The reader keeps the same place (the
 * offset is scaled by the change in zoom).
 *
 * The script is idempotent and remembers the previous factor.
 */
object PageZoom {

    const val MIN = 25
    const val MAX = 500

    fun clamp(percent: Int): Int = percent.coerceIn(MIN, MAX)

    /**
     * Chrome's own zoom ladder.
     *
     * Chrome does not move in fixed steps: pressing + from 100 % gives 110 %, from
     * 110 % gives 125 %, from 125 % gives 150 %, and going down walks the same
     * ladder backwards (150 → 125 → 110 → 100 → 90 → 80 → 75 → 67 → 50 …).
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
     * Zoom to [percent] (25..500) for a view that is [widthDp] device-independent pixels
     * wide. [percent] 100 gives the page back its own viewport.
     *
     * The generated JavaScript never contains a `$` except the two values interpolated
     * here, so it survives Kotlin raw strings.
     */
    fun script(percent: Int, widthDp: Float): String {
        val level = clamp(percent)
        val screen = if (widthDp > 0f && widthDp.isFinite()) widthDp else 360f
        return """
(function () {
  try {
    var percent = $level;
    var screenDp = $screen;
    if (!(document.head || document.getElementsByTagName('head')[0])) { return; }

    // an earlier version scaled <body> with CSS: undo that, the viewport does the zoom now
    if (window.__omniZoom && document.body) { document.body.style.removeProperty('zoom'); }

    var oldZoom = parseFloat(window.__omniZoom || '1');
    if (!isFinite(oldZoom) || oldZoom <= 0) { oldZoom = 1; }
    var newZoom = percent / 100;
    var y = window.scrollY || window.pageYOffset || 0;
    var x = window.scrollX || window.pageXOffset || 0;

    // the layout width the page has at 100 %, measured before this zoom changes it
    if (!window.__omniBaseWidth && Math.abs(newZoom - 1) >= 0.001) {
      window.__omniBaseWidth = window.innerWidth || screenDp;
    }
    window.__omniScreenDp = screenDp;
    window.__omniZoom = String(newZoom);

    if (!window.__omniViewportApply) {
      window.__omniViewportWant = null;

      function build(original, zoom) {
        var base = window.__omniBaseWidth || window.__omniScreenDp;
        var width = Math.max(40, Math.round(base / zoom));
        var scale = zoom * window.__omniScreenDp / base;
        var parts = [
          'width=' + width,
          'initial-scale=' + scale.toFixed(4),
          'minimum-scale=0.05',
          'maximum-scale=10'
        ];
        String(original || '').split(',').forEach(function (part) {
          var key = part.split('=')[0].trim().toLowerCase();
          if (!key || key === 'width' || key === 'height' || key === 'initial-scale' ||
              key === 'minimum-scale' || key === 'maximum-scale') { return; }
          parts.push(part.trim());
        });
        return parts.join(', ');
      }

      window.__omniViewportApply = function () {
        var zoom = parseFloat(window.__omniZoom || '1');
        var head = document.head || document.getElementsByTagName('head')[0];
        if (!head) { return; }
        var meta = document.querySelector('meta[name="viewport"]');
        if (Math.abs(zoom - 1) < 0.001) {
          // 100 %: the page's own viewport comes back, exactly as it was
          if (meta && meta.hasAttribute('data-omni-orig')) {
            meta.setAttribute('content', meta.getAttribute('data-omni-orig'));
            meta.removeAttribute('data-omni-orig');
          }
          if (meta && meta.getAttribute('data-omni-added') === '1' && meta.parentNode) {
            meta.parentNode.removeChild(meta);
          }
          window.__omniViewportWant = null;
          return;
        }
        if (!meta) {
          meta = document.createElement('meta');
          meta.setAttribute('name', 'viewport');
          meta.setAttribute('data-omni-added', '1');
          head.appendChild(meta);
        }
        var current = meta.getAttribute('content') || '';
        var original;
        if (meta.hasAttribute('data-omni-orig') && current === window.__omniViewportWant) {
          // still our own write: the page's original is the one we kept
          original = meta.getAttribute('data-omni-orig');
        } else {
          // the page wrote this viewport itself: that is the new original
          original = current;
          meta.setAttribute('data-omni-orig', original);
        }
        var want = build(original, zoom);
        if (meta.getAttribute('content') !== want) { meta.setAttribute('content', want); }
        window.__omniViewportWant = want;
      };

      // a page that rewrites its viewport while zoomed is zoomed again
      try {
        window.__omniViewportWatch = new MutationObserver(function () {
          if (window.__omniViewportWant !== null && window.__omniViewportWant !== undefined) {
            window.__omniViewportApply();
          }
        });
        window.__omniViewportWatch.observe(document.head, {
          childList: true, subtree: true, attributes: true, attributeFilter: ['content', 'name']
        });
      } catch (e) { }
    }

    window.__omniViewportApply();

    // keep the same spot on the page: the offset scales with the change in zoom
    var ratio = newZoom / oldZoom;
    if (y > 0 || x > 0) {
      window.scrollTo(Math.round(x * ratio), Math.round(y * ratio));
    }

    // a page that sets its viewport a moment after load gets zoomed once more
    setTimeout(function () {
      try {
        window.__omniViewportApply();
        var ny = window.scrollY || window.pageYOffset || 0;
        if (Math.abs(ny - (y * ratio)) > 2 && y > 0) {
          window.scrollTo(Math.round(x * ratio), Math.round(y * ratio));
        }
      } catch (e) { }
    }, 450);
  } catch (e) { }
})();
""".trimIndent()
    }

    /** The same script; kept as a name the callers already use. */
    fun scriptWithRetry(percent: Int, widthDp: Float): String = script(percent, widthDp)
}
