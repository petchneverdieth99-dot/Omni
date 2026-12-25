package com.omni.browser.browser

import org.json.JSONArray

/**
 * 15.0: removes the ad pop-ups that sit on top of a page.
 *
 * A frame, video or embed that loads from a known ad network is removed, together with the
 * fixed or absolute box that holds it when that box covers a fifth of the screen. The reader
 * does not have to find the X. The script runs at the start of every page, before the page's
 * own scripts, and it watches for pop-ups that are added later. Any error leaves the page as it was.
 */
object AdOverlayGuard {

    private val hosts: String
        get() = JSONArray(AdRules.knownAdHosts.distinct()).toString()

    /** Built once: the host list is fixed for the life of the app. */
    val SCRIPT: String by lazy { build() }

    private fun build(): String = """
(function () {
  if (window.__omniAdGuard) { return; }
  window.__omniAdGuard = true;
  var hosts = $hosts;
  function bad(src) {
    if (!src) { return false; }
    var h;
    try { h = new URL(String(src), location.href).hostname.toLowerCase(); } catch (e) { return false; }
    for (var i = 0; i < hosts.length; i++) {
      var d = hosts[i];
      if (h === d || h.slice(-(d.length + 1)) === '.' + d) { return true; }
    }
    return false;
  }
  function holder(el) {
    var n = el;
    for (var depth = 0; n && n !== document.body && n !== document.documentElement && depth < 10; depth++) {
      var cs = getComputedStyle(n);
      if ((cs.position === 'fixed' || cs.position === 'absolute') && (parseInt(cs.zIndex, 10) || 0) >= 10) {
        var r = n.getBoundingClientRect();
        if (r.width * r.height >= 0.2 * window.innerWidth * window.innerHeight) { return n; }
      }
      n = n.parentElement;
    }
    return null;
  }
  function sweep(root) {
    try {
      if (!root || root.nodeType !== 1) { return; }
      var found = root.querySelectorAll('iframe,video,embed,object,source');
      var all = [];
      if (root.matches && root.matches('iframe,video,embed,object,source')) { all.push(root); }
      for (var i = 0; i < found.length; i++) { all.push(found[i]); }
      for (var k = 0; k < all.length; k++) {
        var el = all[k];
        var src = el.getAttribute('src') || el.getAttribute('data') || '';
        if (!bad(src)) { continue; }
        var target = el.tagName === 'SOURCE' && el.parentElement ? el.parentElement : el;
        var box = holder(target);
        (box || target).remove();
      }
    } catch (e) { }
  }
  try {
    var nativeOpen = window.open;
    window.open = function (url) {
      if (bad(url)) { return null; }
      return nativeOpen.apply(window, arguments);
    };
  } catch (e) { }
  sweep(document.documentElement);
  try {
    new MutationObserver(function (records) {
      for (var r = 0; r < records.length; r++) {
        var nodes = records[r].addedNodes;
        for (var n = 0; n < nodes.length; n++) { sweep(nodes[n]); }
      }
    }).observe(document.documentElement, { childList: true, subtree: true });
  } catch (e) { }
})();
"""
}
