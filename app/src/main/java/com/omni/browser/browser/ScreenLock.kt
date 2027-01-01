package com.omni.browser.browser

/**
 * 30.6: Screen Lock Focus. It is on by default (Settings can turn it off).
 *
 * While it is on, the page does not move unless the reader moved it. A scroll is kept when it is
 * the reader's own:
 *  - a finger on the screen (one finger; two fingers, a pinch, do not move the page);
 *  - the momentum after a finger lifts: the page keeps going in the SAME direction the reader
 *    dragged, for as long as it keeps moving (34.0: an opposite move is never kept, and a slow
 *    release no longer snaps the page back to where the finger lifted);
 *  - a key press or a wheel step;
 *  - a browser move that came with a change in the page's height (the text in view stays put);
 *  - a tapped link or button, a find, a focused field and the app's own restore of a saved place.
 * Anything else is put back where the reader left it.
 *
 * 33.0: a page zoomed in by a pinch is locked: no momentum and no stray move is kept while zoomed.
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
  var gestureDir = 0;
  var momentumDir = 0;
  var momentumUntil = 0;
  var momentumCap = 0;
  var allowUntil = 0;
  var pos = window.pageYOffset || 0;
  var lastHeight = -1;
  var heightChangedAt = 0;
  var zoomedIn = false;

  // 33.0: set by the app while the reader has pinch-zoomed in. A zoomed page must not drift back.
  window.__omniScreenLockZoom = function (on) {
    zoomedIn = !!on;
    if (zoomedIn) { momentumUntil = 0; }
  };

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
    gestureDir = 0;
    momentumUntil = 0;
  }, { passive: true, capture: true });

  window.addEventListener('touchmove', function (e) {
    var t = now();
    lastInputAt = t;
    if (!e.touches) { return; }
    fingers = e.touches.length;
    if (e.touches.length === 1) {
      var cy = e.touches[0].clientY;
      if (lastMoveY !== null) {
        // a finger moving up (d > 0) moves the page down
        var d = lastMoveY - cy;
        if (d !== 0) { gestureDir = d > 0 ? 1 : -1; }
        if (t > lastMoveT) { velocity = d / (t - lastMoveT); }
      }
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
    // the momentum keeps the direction of the reader's drag
    momentumDir = gestureDir;
    momentumCap = t + 4000;
    // a fast release may keep moving for a while; a slow one gets a short tail
    momentumUntil = Math.min(t + (Math.abs(velocity) > 0.05 ? 400 : 120), momentumCap);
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
    // 34.0: momentum that goes the way the reader dragged is the reader's; it is extended while
    // the page keeps moving. A move the other way is never kept.
    var inMomentum = !zoomedIn && momentumDir !== 0 && t < momentumUntil &&
      (cur - pos) * momentumDir > 0;
    var allowed = t < allowUntil ||
      t - heightChangedAt < 150 ||
      fingers === 1 ||
      t < userUntil ||
      inMomentum;
    if (allowed) {
      if (inMomentum) { momentumUntil = Math.min(t + 400, momentumCap); }
      pos = cur;
      return;
    }
    try { window.scrollTo({ top: pos, left: window.pageXOffset || 0, behavior: 'instant' }); }
    catch (err) { window.scrollTo(0, pos); }
  }, { passive: true });
})();
""".trimIndent()
}
