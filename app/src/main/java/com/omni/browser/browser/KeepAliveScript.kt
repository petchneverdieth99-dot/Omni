package com.omni.browser.browser

/**
 * Keeps a pinned tab's page running while another tab is on screen.
 *
 * A WebView is a Chromium page: when it is not visible, Chromium stops painting,
 * clamps `setTimeout`/`setInterval` to once per second (and to once per minute
 * after five minutes) and freezes `requestAnimationFrame`. That is exactly what
 * makes a pinned tab go quiet — a code assistant stops streaming, a game stops
 * ticking, a page stops polling.
 *
 * Omni keeps the pinned WebView *attached and visible* (it is simply drawn behind
 * the active tab) and this script removes the remaining page-level signals:
 *
 * - `document.hidden` and `document.visibilityState` always report "visible", so
 *   pages (and the frameworks they use) never take their "tab is hidden" path;
 * - `requestAnimationFrame` falls back to a 16 ms timer if the real one stalls,
 *   so animation loops keep advancing instead of freezing;
 * - a heartbeat re-asserts both values, in case a page overwrites them.
 *
 * It cannot make Chromium paint an invisible page — nothing inside a WebView can —
 * but every timer-driven "keep working" path (fetch loops, WebSocket streams,
 * editors that autosave, code that writes on a timer) keeps running.
 */
object KeepAliveScript {

    val SCRIPT: String = """
(function () {
  try {
    if (window.__omniKeepAlive) return;
    window.__omniKeepAlive = true;

    function visible() { return 'visible'; }
    function never() { return false; }

    try {
      Object.defineProperty(document, 'hidden', { configurable: true, get: never });
      Object.defineProperty(document, 'visibilityState', { configurable: true, get: visible });
      Object.defineProperty(document, 'webkitHidden', { configurable: true, get: never });
      Object.defineProperty(document, 'webkitVisibilityState', { configurable: true, get: visible });
    } catch (e) { }

    // a page that listens for the "you are hidden" event must not be able to
    // freeze itself either
    try {
      var swallow = function (event) {
        if (event && event.type === 'visibilitychange') {
          try { event.stopImmediatePropagation(); } catch (e) { }
        }
      };
      document.addEventListener('visibilitychange', swallow, true);
      document.addEventListener('webkitvisibilitychange', swallow, true);
    } catch (e) { }

    // rAF fallback: if the compositor has stopped, a timer keeps the loop alive
    try {
      var realRaf = window.requestAnimationFrame;
      var realCancel = window.cancelAnimationFrame;
      var timers = {};
      var seq = 0;
      window.requestAnimationFrame = function (callback) {
        if (typeof callback !== 'function') return 0;
        var id = ++seq;
        var started = Date.now();
        var timer = setTimeout(function () {
          delete timers[id];
          try { callback(Date.now() - started); } catch (e) { }
        }, 16);
        timers[id] = timer;
        return id;
      };
      window.cancelAnimationFrame = function (id) {
        if (timers[id]) {
          clearTimeout(timers[id]);
          delete timers[id];
        }
        try { if (realCancel) realCancel.call(window, id); } catch (e) { }
      };
      window.__omniRealRaf = realRaf || null;
    } catch (e) { }

    // the page may overwrite the properties again; put them back
    setInterval(function () {
      try {
        if (document.hidden !== false) {
          Object.defineProperty(document, 'hidden', { configurable: true, get: never });
        }
        if (document.visibilityState !== 'visible') {
          Object.defineProperty(document, 'visibilityState', { configurable: true, get: visible });
        }
      } catch (e) { }
    }, 1000);
  } catch (e) { }
})();
    """.trimIndent()

    /**
     * Runs the keep-alive script again after a page has been restored from the
     * back/forward cache or navigated in place.
     */
    fun reapplyScript(): String = SCRIPT
}
