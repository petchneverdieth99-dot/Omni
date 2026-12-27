package com.omni.browser.browser

import org.json.JSONArray

/**
 * 19.0: gets past the ads that play in a video, like YouTube's pre-roll and mid-roll ads.
 *
 * - A visible "Skip ad" button (or a short "Skip" / "ข้ามโฆษณา" label inside an ad box) is pressed.
 * - While an ad plays in the video, the ad is muted, played at 16x and moved to its end, so the
 *   reader does not have to sit through it. The ad is never touched when no ad is detected, and
 *   the video's own mute and speed come back when the ad ends.
 * - An ad video loaded from a known ad network is treated the same way.
 *
 * The script runs at the start of every page and every frame and checks every 300 ms. Any error
 * leaves the page as it was.
 */
object VideoAdSkipper {

    private val hosts: String
        get() = JSONArray(AdRules.knownAdHosts.distinct()).toString()

    /** Built once: the host list is fixed for the life of the app. */
    val SCRIPT: String by lazy { build() }

    private fun build(): String = """
(function () {
  try {
    if (window.__omniVideoAds) { return; }
    window.__omniVideoAds = true;
    var hosts = $hosts;
    var SPEED = 16;
    var SKIP_SELECTORS = '.ytp-ad-skip-button,.ytp-ad-skip-button-modern,.ytp-skip-ad-button,' +
      '.videoAdUiSkipButton,.ad-skip-button,.jw-skip,.jw-skip-button,.vjs-skip-button,' +
      '.skip-ad-button,.skip-ads,button[class*="skip-ad" i],button[class*="skipad" i],' +
      '[id*="skip-ad" i],[aria-label^="Skip ad" i]';
    var AD_SELECTORS = '.ad-showing,.ad-interrupting,.ytp-ad-player-overlay,.jw-flag-ads,.vjs-ad-playing';
    var AD_HOLDER = '[class*="ad" i],[id*="ad" i],[class*="advert" i],[id*="advert" i]';
    var SKIP_TEXT = /^(skip( ads?| ad)?|skip ad in \d+.*|ข้ามโฆษณา|ข้าม|ข้ามการโฆษณา)\s*[>»›]?$/i;

    function hostBad(h) {
      for (var i = 0; i < hosts.length; i++) {
        var d = hosts[i];
        if (h === d || h.slice(-(d.length + 1)) === '.' + d) { return true; }
      }
      return false;
    }
    function urlBad(u) {
      if (!u) { return false; }
      try { return hostBad(new URL(String(u), location.href).hostname.toLowerCase()); } catch (e) { return false; }
    }
    function visible(el) {
      var r = el.getBoundingClientRect();
      return r.width > 0 && r.height > 0;
    }
    function adShowing() {
      if (urlBad(location.href)) { return true; }
      return !!document.querySelector(AD_SELECTORS);
    }
    function clickSkip(ad) {
      var list = document.querySelectorAll(SKIP_SELECTORS);
      for (var i = 0; i < list.length; i++) {
        if (!list[i].disabled && visible(list[i])) { list[i].click(); return true; }
      }
      if (!ad) { return false; }
      var buttons = document.querySelectorAll('button,[role="button"],a');
      for (var j = 0; j < buttons.length; j++) {
        var el = buttons[j];
        var text = (el.textContent || '').replace(/\s+/g, ' ').trim();
        if (!text || text.length > 24 || !SKIP_TEXT.test(text)) { continue; }
        if (!el.closest || !el.closest(AD_HOLDER) || !visible(el)) { continue; }
        el.click();
        return true;
      }
      return false;
    }
    function playing(v) {
      if (v.paused) { return false; }
      var r = v.getBoundingClientRect();
      return r.width >= 120 && r.height >= 60;
    }
    function tame(v) {
      if (!v.__omniAd) { v.__omniAd = { muted: v.muted, rate: v.playbackRate }; }
      if (!v.muted) { v.muted = true; }
      if (v.playbackRate !== SPEED) { try { v.playbackRate = SPEED; } catch (e) { } }
      var d = v.duration;
      if (isFinite(d) && d > 0 && v.currentTime < d - 0.3) {
        try { v.currentTime = d; } catch (e) { }
      }
    }
    function release(v) {
      var saved = v.__omniAd;
      if (!saved) { return; }
      v.__omniAd = null;
      try { v.playbackRate = saved.rate; v.muted = saved.muted; } catch (e) { }
    }
    function tick() {
      try {
        var ad = adShowing();
        clickSkip(ad);
        var videos = document.querySelectorAll('video');
        for (var i = 0; i < videos.length; i++) {
          var v = videos[i];
          if ((ad || urlBad(v.currentSrc || v.src)) && playing(v)) { tame(v); } else { release(v); }
        }
      } catch (e) { }
    }
    setInterval(tick, 300);
    document.addEventListener('visibilitychange', tick);
    window.addEventListener('load', tick);
    tick();
  } catch (e) { }
})();
"""
}
