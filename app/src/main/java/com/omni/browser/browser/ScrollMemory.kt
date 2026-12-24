package com.omni.browser.browser

import android.content.Context

/**
 * 7.10: keeps the reader's place, and can lock it.
 *
 * Memory: the page reports its scroll position over the bridge (throttled). The app keeps the
 * last position per address in its own preferences, so a reload or an app restart comes back to
 * the same place instead of the top. The page is not allowed to overwrite a saved place while the
 * page is still being put back (the content is still loading, so an early position is short).
 *
 * Lock: from the right sidebar, the reader can lock the current position. While locked, any
 * single upward move of 300 px or more (a jump nobody's finger made, such as a focus that drags the
 * page up) is undone. Normal scrolling, with a finger or a fling, is not affected. The lock ends
 * when the page changes address, or when it is unlocked.
 */
object ScrollMemory {

    private const val PREFS = "omni_scroll_memory"
    private const val MAX_AGE_MS = 14L * 24 * 60 * 60 * 1000
    private const val MAX_ENTRIES = 400

    /** The address the position belongs to: http(s) only, without the fragment. */
    fun keyOf(url: String?): String? {
        if (url == null || !(url.startsWith("http://") || url.startsWith("https://"))) return null
        return url.substringBefore('#')
    }

    fun save(context: Context, url: String?, y: Int) {
        val key = keyOf(url) ?: return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val editor = prefs.edit()
        if (y <= 0) {
            editor.remove(key)
        } else {
            editor.putString(key, "$y|${System.currentTimeMillis()}")
        }
        editor.apply()
        if (prefs.all.size > MAX_ENTRIES) prune(context)
    }

    /** The saved position for this address, or null when there is none or it is older than 14 days. */
    fun savedY(context: Context, url: String?): Int? {
        val key = keyOf(url) ?: return null
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(key, null) ?: return null
        val parts = raw.split('|')
        if (parts.size != 2) return null
        val y = parts[0].toIntOrNull() ?: return null
        val at = parts[1].toLongOrNull() ?: return null
        if (System.currentTimeMillis() - at > MAX_AGE_MS || y <= 0) return null
        return y
    }

    private fun prune(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val editor = prefs.edit()
        val now = System.currentTimeMillis()
        val entries = prefs.all.mapNotNull { (key, value) ->
            val at = (value as? String)?.substringAfter('|')?.toLongOrNull()
            if (at == null || now - at > MAX_AGE_MS) {
                editor.remove(key)
                null
            } else {
                key to at
            }
        }
        // still too many: drop the oldest hundred
        if (entries.size > MAX_ENTRIES) {
            entries.sortedBy { it.second }.take(100).forEach { editor.remove(it.first) }
        }
        editor.apply()
    }

    fun restoreCall(y: Int): String =
        "window.__omniScrollRestore && window.__omniScrollRestore($y)"

    fun lockCall(on: Boolean): String =
        "window.__omniScrollLock && window.__omniScrollLock($on)"

    /** 12.0: a page that was not restored starts at its top, and is held there for a moment. */
    fun startAtTopCall(): String = "window.__omniScrollTop && window.__omniScrollTop()"

    val SCRIPT: String = """
(function () {
  if (window.__omniScrollMemory) { return; }
  window.__omniScrollMemory = true;

  var restoring = false;
  var sendTimer = 0;
  var lastSent = -1;
  // 11.0: counts the page changes, so a put-back that is still running gives up at once
  var generation = 0;
  var tapAt = 0;
  // 12.0: a page that has just started is held at the top until the reader touches it
  var holdUntil = 0;
  var readerTouched = false;

  function post(obj) {
    try {
      var bridge = window.OmniBridge;
      if (!bridge || typeof bridge.postMessage !== 'function') { return; }
      bridge.postMessage(JSON.stringify(obj));
    } catch (e) { }
  }

  function save() {
    sendTimer = 0;
    if (restoring) { return; }
    var y = Math.round(window.pageYOffset || 0);
    if (y === lastSent) { return; }
    lastSent = y;
    post({ type: 'scroll-memory', y: y });
  }

  function scheduleSave() {
    if (!sendTimer) { sendTimer = setTimeout(save, 600); }
  }

  window.addEventListener('scroll', scheduleSave, { passive: true });
  window.addEventListener('pagehide', save);
  document.addEventListener('visibilitychange', function () {
    if (document.visibilityState === 'hidden') { save(); }
  });

  // ------------------------------------------------------------ new page
  // A page that moves to another address inside the same document (a next-page button in a
  // web app or a single-page site) starts at the top, like a new page does. Only a page
  // change that follows the reader's own tap or back/forward counts: an infinite-scroll
  // site that rewrites its address while the reader scrolls does not move the page.
  // Only a tap on a link counts as a reader's page change. A scroll ends with a touch too, so
  // touches are not counted: an infinite feed that rewrites its address while being read
  // does not jump to the top.
  document.addEventListener('click', function (event) {
    var target = event.target;
    if (target && target.closest && target.closest('a[href]')) { tapAt = Date.now(); }
  }, true);
  // the reader's own touches end the hold below
  ['touchstart', 'wheel', 'keydown', 'mousedown'].forEach(function (name) {
    window.addEventListener(name, function () { readerTouched = true; }, { passive: true, capture: true });
  });
  // The address of the page, without its #fragment: a path or a query change (?page=2) is a
  // new page. A page that rewrites its address while the reader scrolls is not, which is why
  // only a change that follows the reader's own tap or back/forward counts.
  var lastAddress = location.pathname + location.search;
  function pageChanged(byReader) {
    var address = location.pathname + location.search;
    if (address === lastAddress) { return; }
    lastAddress = address;
    if (!byReader && Date.now() - tapAt > 3000) { return; }
    generation++;
    restoring = false;
    startAtTop();
  }

  // Puts the page at its top and holds it there for 2.5 s, so a page that scrolls itself
  // to an old place while it loads does not carry the reader down. A #fragment (a jump to a
  // section) is not held, and any touch by the reader releases the hold at once.
  function startAtTop() {
    locked = false;
    readerTouched = false;
    holdUntil = location.hash ? 0 : Date.now() + 2500;
    lastSent = -1;
    try { window.scrollTo({ top: 0, left: 0, behavior: 'instant' }); } catch (e) { window.scrollTo(0, 0); }
    lastY = lastGoodY = 0;
    save();
  }
  window.__omniScrollTop = function () { startAtTop(); };
  var pushStateOrig = history.pushState;
  var replaceStateOrig = history.replaceState;
  history.pushState = function () {
    var result = pushStateOrig.apply(this, arguments);
    pageChanged(false);
    return result;
  };
  history.replaceState = function () {
    var result = replaceStateOrig.apply(this, arguments);
    pageChanged(false);
    return result;
  };
  window.addEventListener('popstate', function () { pageChanged(true); });

  // ------------------------------------------------------------ put back
  // Called by the app with the saved position. Keeps trying while the page loads
  // its content, for up to 30 seconds. Stops at once if the reader touches the page.
  window.__omniScrollRestore = function (target) {
    target = Math.round(Number(target) || 0);
    if (target <= 0 || restoring) { return; }
    restoring = true;
    var started = Date.now();
    var userMoved = false;
    var myGeneration = generation;
    var events = ['touchstart', 'wheel', 'keydown', 'mousedown'];
    function userTouched() { userMoved = true; }
    for (var i = 0; i < events.length; i++) {
      window.addEventListener(events[i], userTouched, { passive: true, capture: true });
    }
    function finish(ok) {
      restoring = false;
      for (var j = 0; j < events.length; j++) {
        window.removeEventListener(events[j], userTouched, true);
      }
      if (ok || userMoved) { lastSent = -1; save(); }
    }
    function tick() {
      if (userMoved || myGeneration !== generation) { finish(false); return; }
      window.scrollTo({ top: target, left: 0, behavior: 'instant' });
      var now = window.pageYOffset || 0;
      if (Math.abs(now - target) <= 2) { finish(true); return; }
      if (Date.now() - started > 30000) { finish(false); return; }
      setTimeout(tick, 250);
    }
    tick();
  };

  // ------------------------------------------------------------------ lock
  var locked = false;
  var lockHref = '';
  var lastY = window.pageYOffset || 0;
  var lastGoodY = lastY;

  window.__omniScrollLock = function (on) {
    locked = !!on;
    lockHref = location.href;
    lastY = lastGoodY = window.pageYOffset || 0;
    return locked;
  };

  window.addEventListener('scroll', function () {
    var now = window.pageYOffset || 0;
    if (Date.now() < holdUntil && !readerTouched && now > 0 && !restoring) {
      try { window.scrollTo({ top: 0, left: 0, behavior: 'instant' }); } catch (e) { window.scrollTo(0, 0); }
      lastY = lastGoodY = 0;
      return;
    }
    if (locked && location.href !== lockHref) { locked = false; }   // a new page is not held
    if (locked && !restoring && lastY - now >= 300) {
      window.scrollTo({ top: lastGoodY, left: 0, behavior: 'instant' });
      lastY = lastGoodY;
      return;
    }
    lastY = now;
    lastGoodY = now;
  }, { passive: true });
})();
""".trimIndent()
}
