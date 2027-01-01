package com.omni.browser.browser

/**
 * 30.6: Screen Lock Focus. It is on by default (Settings can turn it off).
 *
 * While it is on, the page does not move unless the reader moved it. A scroll is kept only when
 * it is the reader's own: a finger on the screen (one finger; two fingers, a pinch, do not move
 * the page), a key press or a wheel step, a fling the reader started, or a browser move that
 * came with a change in the page's height (the text in view stays where it is). Anything else
 * is put back where the reader left it. A tapped link or button, a find, a focused field and the
 * app's own restore of a saved place are allowed to move the page.
 *
 * It runs before the page's own scripts, in the top frame only, and it keeps no state after a
 * page ends. Nothing is sent anywhere.
 */
object ScreenLock {

    val SCRIPT: String = """
(function () {
  if (window.__omniScreenLock || window.top !== window) { return; }
  window.__omniScreenLock = true;

  var fingers = 0;
  var lastInputAt = 0;
  var userUntil = 0;
  var lastMoveY = null;
  var lastMoveT = 0;
  var velocity = 0;
  var flingUntil = 0;
  var flingCap = 0;
  var flingDir = 0;
  var allowUntil = 0;
  var pos = window.pageYOffset || 0;
  var lastHeight = -1;
  var heightChangedAt = 0;

  // 33.0: set by the app while the reader has pinch-zoomed in. A zoomed page must not drift back.
  var zoomedIn = false;
  window.__omniScreenLockZoom = function (on) { zoomedIn = !!on; };

  function now() { return Date.now(); }
  function on() { return window.__omniScreenLockOn !== false; }

  // ms > 0: the page may move for that long (the app's restore, a find, a tapped link).
  // ms = 0 ends that allowance.
  window.__omniAllowScroll = function (ms) { allowUntil = ms > 0 ? now() + ms : 0; };

  window.addEventListener('touchstart', function (e) {
    fingers = e.touches ? e.touches.length : 1;
    lastInputAt = now();
    lastMoveY = null;
    lastMoveT = now();
    velocity = 0;
    flingUntil = 0;
  }, { passive: true, capture: true });

  window.addEventListener('touchmove', function (e) {
    var t = now();
    lastInputAt = t;
    if (!e.touches) { return; }
    fingers = e.touches.length;
    if (e.touches.length === 1) {
      var cy = e.touches[0].clientY;
      if (lastMoveY !== null && t > lastMoveT) { velocity = (lastMoveY - cy) / (t - lastMoveT); }
      lastMoveY = cy;
      lastMoveT = t;
    }
  }, { passive: true, capture: true });

  function released(e) {
    fingers = e && e.touches ? e.touches.length : 0;
    if (fingers > 0) { return; }
    var t = now();
    lastInputAt = t;
    if (t - lastMoveT > 100) { velocity = 0; }
    if (Math.abs(velocity) > 0.3) {
      flingDir = velocity > 0 ? 1 : -1;
      flingCap = t + 4000;
      flingUntil = Math.min(t + 350, flingCap);
    } else {
      flingUntil = 0;
    }
    velocity = 0;
    lastMoveY = null;
  }
  window.addEventListener('touchend', released, { passive: true, capture: true });
  window.addEventListener('touchcancel', released, { passive: true, capture: true });

  function stepped() { var t = now(); lastInputAt = t; userUntil = t + 700; }
  window.addEventListener('wheel', stepped, { passive: true, capture: true });
  window.addEventListener('keydown', stepped, true);
  window.addEventListener('mousedown', stepped, true);

  // a tap on a link or a button may move the page to the place the reader asked for
  window.addEventListener('click', function () { allowUntil = now() + 1500; }, true);
  // a field that takes focus may be brought into view above the keyboard
  window.addEventListener('focusin', function (e) {
    var el = e.target;
    if (el && (el.tagName === 'INPUT' || el.tagName === 'TEXTAREA' || el.isContentEditable)) {
      allowUntil = now() + 1500;
    }
  }, true);

  window.addEventListener('scroll', function () {
    var t = now();
    var cur = window.pageYOffset || 0;
    if (cur === pos) { return; }
    if (!on()) { pos = cur; return; }
    var h = document.documentElement ? document.documentElement.scrollHeight : 0;
    if (h !== lastHeight) {
      if (lastHeight !== -1) { heightChangedAt = t; }
      lastHeight = h;
    }
    var allowed = t < allowUntil ||
      t - heightChangedAt < 150 ||
      fingers === 1 ||
      (fingers === 0 && !zoomedIn && t - lastInputAt < 60) ||
      t < userUntil ||
      (t < flingUntil && !zoomedIn && (cur - pos) * flingDir >= 0);
    if (allowed) {
      if (t < flingUntil) { flingUntil = Math.min(t + 350, flingCap); }
      pos = cur;
      return;
    }
    try { window.scrollTo({ top: pos, left: window.pageXOffset || 0, behavior: 'instant' }); }
    catch (err) { window.scrollTo(0, pos); }
  }, { passive: true });
})();
""".trimIndent()
}
