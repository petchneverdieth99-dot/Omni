package com.omni.browser.browser

/**
 * 14.0: while the reader has pinch-zoomed in to inspect a page, the page itself stays still.
 *
 * Frozen: the document cannot be scrolled by a finger (its overflow is hidden), and a scroll
 * the page makes on its own (scroll-follow) is put back where it was. Panning the zoomed view
 * still works: that moves the visual viewport, which is not the page's scroll.
 *
 * The script is an IIFE that installs once per page, so [callScript] may be sent every time.
 * Overflow the page set itself is saved and put back exactly when the freeze ends.
 */
object PinchFreeze {

    private const val SCRIPT = """
(function () {
  if (window.__omniPinchFreeze) { return; }
  var frozen = false, fx = 0, fy = 0, savedHtml = null, savedBody = null, busy = false;
  function save(el) {
    return el.style.getPropertyValue('overflow') + '|' + el.style.getPropertyPriority('overflow');
  }
  function restore(el, value) {
    var p = value.split('|');
    if (p[0]) { el.style.setProperty('overflow', p[0], p[1]); } else { el.style.removeProperty('overflow'); }
  }
  window.__omniPinchFreeze = function (on) {
    var html = document.documentElement, body = document.body;
    if (on && !frozen && html) {
      frozen = true;
      savedHtml = save(html);
      savedBody = body ? save(body) : null;
      fx = window.pageXOffset || 0;
      fy = window.pageYOffset || 0;
      html.style.setProperty('overflow', 'hidden', 'important');
      if (body) { body.style.setProperty('overflow', 'hidden', 'important'); }
    } else if (!on && frozen) {
      frozen = false;
      if (html) { restore(html, savedHtml); }
      if (body && savedBody !== null) { restore(body, savedBody); }
      savedHtml = null;
      savedBody = null;
    }
    return frozen;
  };
  window.addEventListener('scroll', function () {
    if (!frozen || busy) { return; }
    var x = window.pageXOffset || 0, y = window.pageYOffset || 0;
    if (x !== fx || y !== fy) {
      busy = true;
      try { window.scrollTo(fx, fy); } catch (e) { /* the page cannot be scrolled: nothing to put back */ }
      busy = false;
    }
  }, { passive: true });
})();
"""

    /** Sends the freeze state to a page. The script is installed first if this page has not got it. */
    fun callScript(on: Boolean): String =
        SCRIPT + "\nwindow.__omniPinchFreeze && window.__omniPinchFreeze($on);"
}
