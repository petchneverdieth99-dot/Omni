package com.omni.browser.browser

/**
 * Page-side half of the ad protection.
 *
 * The network filter stops the ad requests, this stops the tricks that survive
 * the network: popunders created without a tap, and self-opening iframes that
 * point at a known ad exchange.
 */
object AdGuardScript {

    /**
     * The list lives inside the script as a plain JS array so the exact same
     * text can be executed by the jsdom test suite (tools/rules-test).
     */
    val SCRIPT: String = """
(function () {
  try {
    if (window.__omniAdGuard) return;
    window.__omniAdGuard = true;

    var lastGesture = 0;
    var mark = function () { lastGesture = Date.now(); };
    var events = ['pointerdown', 'touchstart', 'mousedown', 'click', 'keydown', 'wheel', 'scroll'];
    for (var i = 0; i < events.length; i++) {
      try { document.addEventListener(events[i], mark, true); } catch (e) { }
    }

    var bad = ["popads", "popcash", "popmyads", "onclick", "onclck", "adsterra", "hilltop",
      "clickadu", "exoclick", "juicyads", "tsyndicate", "realsrv", "propeller",
      "adcash", "bidvertiser", "clicksor", "mgid", "revcontent", "zergnet",
      "trafficjunky", "awempire", "ero-advertising", "illicitspot", "adxpansion",
      // 6.0: the networks that kept forcing whole tabs away
      "clickaine", "adnium", "trafficfactory", "traffichaus", "adf.ly", "shorte.st",
      "ouo.io", "linkvertise", "safelinkconverter", "ad-maven", "pemsrv", "srvtrck",
      "pub2srv", "dtscout", "adnxs", "taboola", "outbrain", "popunder", "pushnami",
      // 8.0: the adult pop-under chain (a tap opens a landing page, which forwards to a cam site)
      "wantboobs", "hornystudents", "sexpops", "plugrush", "adultadworld",
      // 19.0: the trash-tab ad tags
      "vampsferring", "guza888b", "av-th.net", "ck9=eyj", "pubadx"];

    function isBad(url) {
      if (!url) return false;
      var lower = String(url).toLowerCase();
      if (/click_id=pop\d/.test(lower)) return true;
      for (var i = 0; i < bad.length; i++) {
        if (lower.indexOf(bad[i]) >= 0) return true;
      }
      return false;
    }

    // popunders: window.open without a fresh tap
    var realOpen = window.open;
    window.open = function () {
      if (Date.now() - lastGesture > 1200) return null;
      try { return realOpen.apply(window, arguments); } catch (e) { return null; }
    };

    // self-opening ad iframes, including ones added later by the page
    function sweep(root) {
      try {
        if (!root || !root.querySelectorAll) return;
        var frames = root.querySelectorAll('iframe[src]');
        for (var i = 0; i < frames.length; i++) {
          if (isBad(frames[i].src)) {
            try { frames[i].remove(); } catch (e) { }
          }
        }
      } catch (e) { }
    }

    // 6.0: a tap on a link must not be able to leave the site through an ad
    // network — that is what "an ad trashed my tab" looked like.
    try {
      document.addEventListener('click', function (e) {
        try {
          var node = e.target;
          while (node && node.tagName !== 'A') { node = node.parentElement; }
          if (!node) return;
          var href = node.href || '';
          if (isBad(href)) {
            e.preventDefault();
            e.stopPropagation();
          }
        } catch (err) { }
      }, true);
    } catch (err) { }

    sweep(document);
    try {
      var observer = new MutationObserver(function (records) {
        for (var i = 0; i < records.length; i++) {
          var added = records[i].addedNodes;
          for (var j = 0; j < added.length; j++) {
            var node = added[j];
            if (!node || node.nodeType !== 1) continue;
            if (node.tagName === 'IFRAME' && isBad(node.src)) {
              try { node.remove(); } catch (e) { }
            } else if (node.querySelectorAll) {
              sweep(node);
            }
          }
        }
      });
      observer.observe(document.documentElement, { childList: true, subtree: true });
    } catch (e) { }
  } catch (e) { }
})();
"""
}
