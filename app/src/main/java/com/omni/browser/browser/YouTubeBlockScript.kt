package com.omni.browser.browser

import org.json.JSONObject

/**
 * 7.4: the YouTube half of the browser — the same job the **YTBlock** extension
 * does, done inside the page.
 *
 * Two things happen, both driven by the permanent list in
 * [com.omni.browser.data.YouTubeBlocksRepository]:
 *
 *  1. **The page itself.** A blocked `/watch?v=`, `/shorts/`, channel page or
 *     playlist is taken over: the player is hidden before it can paint, every
 *     `<video>` is paused and muted, and an Omni panel explains what was blocked
 *     with an *Undo* button (it links to `omni://unblock?key=…`, which the browser
 *     catches — no JavaScript bridge, nothing for R8 to keep).
 *
 *  2. **The feed.** Every card that links to a blocked id is hidden — home shelves,
 *     search results, the sidebar recommendations, Shorts reels, channel rows and
 *     the guide's channel entries. A MutationObserver keeps doing it while YouTube
 *     streams in more content, and `yt-navigate-finish` re-runs it on every SPA
 *     navigation, so a blocked item cannot come back by scrolling or navigating.
 *
 * The script is idempotent: every element it touches is marked with
 * `data-omni-ytblock`, so a second run costs nothing and nothing flickers.
 */
object YouTubeBlockScript {

    /** The script for one page load. [blocks] is the JSON from the repository. */
    fun build(blocks: String, url: String): String =
        BODY.replace("__BLOCKS__", blocks.ifBlank { "[]" })
            .replace("__URL__", JSONObject.quote(url))

    /** Standalone helper: the CSS a blocked page gets before anything else. */
    fun blockedCss(): String = "html,body{overflow:hidden!important}"

    // The JS never contains a `$`: it survives Kotlin raw strings untouched.
    private val BODY = """
(function () {
  try {
    var BLOCKS = __BLOCKS__;
    var START_URL = __URL__;

    function buildSets(list) {
      var sets = { v: {}, s: {}, c: {}, p: {} };
      for (var i = 0; i < list.length; i++) {
        var b = list[i];
        if (!b || !b.i) { continue; }
        var id = String(b.i).toLowerCase();
        if (b.t === 'short') { sets.s[id] = b.n || ''; }
        else if (b.t === 'channel') { sets.c[id] = b.n || ''; }
        else if (b.t === 'playlist') { sets.p[id] = b.n || ''; }
        else { sets.v[id] = b.n || ''; }
      }
      return sets;
    }

    // The list lives on the window, not in this closure: blocking one more item on
    // the page you are reading re-injects the script, and the *same* listeners must
    // pick the new ids up. A fresh closure with its own copy would keep hiding only
    // what was blocked at load time.
    var STATE = window.__omniYtState;
    if (!STATE || STATE.v !== 3) {
      STATE = { v: 3, wired: false, blocks: [], S: { v: {}, s: {}, c: {}, p: {} } };
      window.__omniYtState = STATE;
    }
    STATE.blocks = BLOCKS;
    STATE.S = buildSets(BLOCKS);

    if (window.__omniYtBlockV === 3) {
      // already wired on this document: just re-scan with the new list
      if (window.__omniYtRun) { try { window.__omniYtRun(); } catch (e) {} }
      return;
    }
    window.__omniYtBlockV = 3;
    function S() { return window.__omniYtState ? window.__omniYtState.S : STATE.S; }
    function isEmpty() { return !(window.__omniYtState && window.__omniYtState.blocks.length); }

    var CARDS = 'ytd-rich-item-renderer,ytd-video-renderer,ytd-compact-video-renderer,' +
      'ytd-grid-video-renderer,ytd-playlist-video-renderer,ytd-playlist-panel-video-renderer,' +
      'ytd-reel-item-renderer,ytd-reel-video-renderer,ytm-reel-item-renderer,' +
      'ytd-rich-grid-media,yt-lockup-view-model,ytd-compact-playlist-renderer,' +
      'ytd-channel-renderer,ytd-grid-channel-renderer,ytd-mini-channel-renderer,' +
      'ytd-guide-entry-renderer,ytd-guide-channel-entry-renderer,' +
      'ytm-video-with-context-renderer,ytm-compact-video-renderer,' +
      'ytm-channel-renderer,ytd-shelf-renderer ytd-video-renderer';

    function qsa(sel) {
      try { return Array.prototype.slice.call(document.querySelectorAll(sel)); }
      catch (e) { return []; }
    }

    function lower(v) { return v ? String(v).toLowerCase() : ''; }

    function idOfHref(href) {
      if (!href) { return null; }
      var h = String(href);
      var out = { t: '', i: '' };
      var shorts = h.match(/\/shorts\/([A-Za-z0-9_-]+)/);
      if (shorts) { out.t = 'short'; out.i = lower(shorts[1]); return out; }
      var watch = h.match(/[?&]v=([A-Za-z0-9_-]+)/);
      if (watch) { out.t = 'video'; out.i = lower(watch[1]); return out; }
      var short2 = h.match(/youtu\.be\/([A-Za-z0-9_-]+)/);
      if (short2) { out.t = 'video'; out.i = lower(short2[1]); return out; }
      var playlist = h.match(/[?&]list=([A-Za-z0-9_-]+)/);
      if (playlist) { out.t = 'playlist'; out.i = lower(playlist[1]); return out; }
      var channel = h.match(/\/(@[A-Za-z0-9_.\-]+)/);
      if (channel) { out.t = 'channel'; out.i = lower(channel[1].replace('@', '')); return out; }
      var chan = h.match(/\/(?:channel|c|user)\/([A-Za-z0-9_.\-]+)/);
      if (chan) { out.t = 'channel'; out.i = lower(chan[1]); return out; }
      return null;
    }

    function has(map, id) {
      // hasOwnProperty, so an id like "__proto__" can never read the prototype
      return !!id && Object.prototype.hasOwnProperty.call(map, id);
    }

    function isBlockedId(kind, id) {
      var sets = S();
      if (kind === 'short') { return has(sets.s, id); }
      if (kind === 'video') { return has(sets.v, id); }
      if (kind === 'channel') { return has(sets.c, id); }
      if (kind === 'playlist') { return has(sets.p, id); }
      return false;
    }

    function hide(el) {
      if (!el || el.getAttribute('data-omni-ytblock') === '1') { return; }
      el.setAttribute('data-omni-ytblock', '1');
      el.style.setProperty('display', 'none', 'important');
      el.setAttribute('aria-hidden', 'true');
    }

    // ------------------------------------------------------------- the feed
    function scrub() {
      if (isEmpty()) { return; }
      var cards = qsa(CARDS);
      for (var i = 0; i < cards.length; i++) {
        var card = cards[i];
        if (card.getAttribute('data-omni-ytblock') === '1') { continue; }
        var links = card.querySelectorAll('a[href]');
        var kill = false;
        for (var j = 0; j < links.length; j++) {
          var info = idOfHref(links[j].getAttribute('href'));
          if (info && isBlockedId(info.t, info.i)) { kill = true; break; }
        }
        if (kill) { hide(card); }
      }
      // a shelf that only held blocked items would otherwise leave an empty rail
      var shelves = qsa('ytd-shelf-renderer,ytd-rich-shelf-renderer,ytd-reel-shelf-renderer');
      for (var k = 0; k < shelves.length; k++) {
        var shelf = shelves[k];
        if (shelf.getAttribute('data-omni-ytshelf') === '1') { continue; }
        var children = shelf.querySelectorAll(CARDS);
        if (!children.length) { continue; }
        var visible = 0;
        for (var m = 0; m < children.length; m++) {
          if (children[m].getAttribute('data-omni-ytblock') !== '1') { visible++; }
        }
        if (visible === 0) {
          shelf.setAttribute('data-omni-ytshelf', '1');
          hide(shelf);
        }
      }
    }

    // ------------------------------------------------------- the page itself
    /** The blocked thing on this page, or null when the page is fine. */
    function pageInfo() {
      var info = idOfHref(String(location.pathname + location.search));
      if (!info) { return null; }
      if (!isBlockedId(info.t, info.i)) { return null; }
      return info;
    }

    function dictOf(kind) {
      return kind === 'short' ? 's' : kind === 'channel' ? 'c' :
        kind === 'playlist' ? 'p' : 'v';
    }

    function stopMedia() {
      var media = document.getElementsByTagName('video');
      for (var i = 0; i < media.length; i++) {
        var video = media[i];
        if (video.getAttribute('data-omni-paused') === '1') { continue; }
        video.setAttribute('data-omni-paused', '1');
        try {
          video.pause();
          video.muted = true;
          video.removeAttribute('autoplay');
        } catch (e) { /* a page that refuses is not a page that breaks */ }
      }
      var player = document.getElementById('movie_player');
      if (player) {
        try { player.style.setProperty('visibility', 'hidden', 'important'); } catch (e) {}
      }
      var moviePlayer = document.querySelector('ytd-player, #player, #player-container');
      if (moviePlayer) {
        try { moviePlayer.style.setProperty('visibility', 'hidden', 'important'); } catch (e) {}
      }
    }

    function showBlocked(kind, id, title, key) {
      stopMedia();
      if (document.getElementById('omni-ytblock-page')) {
        // already on screen: refresh the text, never rebuild it (that would flicker)
        var what = document.getElementById('omni-ytblock-what');
        if (what) { what.textContent = labelOf(kind) + ' · ' + id; }
        var name = document.getElementById('omni-ytblock-name');
        if (name) { name.textContent = title || ''; }
        var link = document.querySelector('#omni-ytblock-page a');
        if (link) { link.setAttribute('href', 'omni://unblock?key=' + encodeURIComponent(key)); }
        return;
      }
      var host = document.getElementById('omni-ytblock-page');
      if (!host) {
        host = document.createElement('div');
        host.id = 'omni-ytblock-page';
        host.setAttribute('style',
          'position:fixed;inset:0;z-index:2147483647;display:flex;align-items:center;' +
          'justify-content:center;background:#08080C;color:#F3F3F8;font-family:system-ui,' +
          '-apple-system,Segoe UI,sans-serif;padding:24px;text-align:center;');
        var box = document.createElement('div');
        box.setAttribute('style',
          'max-width:460px;border:1px solid #2C2C3A;border-radius:22px;padding:26px 22px;' +
          'background:#12121A;');
        var shield = document.createElement('div');
        shield.textContent = '⛔';
        shield.setAttribute('style', 'font-size:40px;line-height:1;margin-bottom:10px;');
        box.appendChild(shield);
        var heading = document.createElement('div');
        heading.textContent = 'Blocked on YouTube';
        heading.setAttribute('style',
          'font-size:19px;font-weight:700;letter-spacing:0.01em;margin-bottom:6px;');
        box.appendChild(heading);
        var what = document.createElement('div');
        what.id = 'omni-ytblock-what';
        what.setAttribute('style', 'font-size:13px;color:#9AA0B4;margin-bottom:4px;');
        box.appendChild(what);
        var name = document.createElement('div');
        name.id = 'omni-ytblock-name';
        name.setAttribute('style',
          'font-size:13px;color:#F3F3F8;margin-bottom:16px;word-break:break-word;');
        box.appendChild(name);
        var undo = document.createElement('a');
        undo.textContent = 'Undo — show it again';
        undo.setAttribute('style',
          'display:inline-block;padding:11px 20px;border-radius:14px;background:#FCEE0A;' +
          'color:#07070B;font-weight:700;font-size:13px;text-decoration:none;');
        undo.setAttribute('href', 'omni://unblock?key=' + encodeURIComponent(key));
        box.appendChild(undo);
        var foot = document.createElement('div');
        foot.textContent = 'Permanent: it stays blocked until you undo it here.';
        foot.setAttribute('style', 'font-size:11px;color:#9AA0B4;margin-top:14px;');
        box.appendChild(foot);
        host.appendChild(box);
        (document.body || document.documentElement).appendChild(host);
      }
      var whatView = document.getElementById('omni-ytblock-what');
      if (whatView) { whatView.textContent = labelOf(kind) + ' · ' + id; }
      var nameView = document.getElementById('omni-ytblock-name');
      if (nameView) { nameView.textContent = title || ''; }
      stopMedia();
    }

    function labelOf(kind) {
      return kind === 'short' ? 'Short' : kind === 'channel' ? 'Channel' :
        kind === 'playlist' ? 'Playlist' : 'Video';
    }

    function unblocked() {
      var host = document.getElementById('omni-ytblock-page');
      if (host && host.parentNode) { host.parentNode.removeChild(host); }
    }

    /**
     * One pass: clean the feed, then decide what the page itself is.
     *
     * It reads the *live* list every time, so a re-injection after a new block (or
     * an undo) changes what happens immediately, with no reload.
     */
    function run() {
      if (document.body) { scrub(); }
      var info = pageInfo();
      if (!info) {
        unblocked();
        return;
      }
      var dict = dictOf(info.t);
      var sets = S();
      showBlocked(info.t, info.i, sets[dict][info.i] || '', dict + ':' + info.i);
    }
    window.__omniYtRun = run;

    // Every navigation YouTube does in place has to be re-checked: the page is the
    // same document, so the observer would otherwise only see new cards.
    window.addEventListener('yt-navigate-finish', function () {
      // run() itself removes the panel when the new page is not blocked
      setTimeout(run, 30);
      setTimeout(run, 400);
    });
    window.addEventListener('yt-page-data-updated', function () {
      setTimeout(run, 30);
    });
    document.addEventListener('yt-navigate-finish', function () {
      setTimeout(run, 30);
    });

    if (document.body) {
      run();
    } else {
      document.addEventListener('DOMContentLoaded', run);
    }

    // The feed is infinite: watch it instead of re-scanning on a timer.
    try {
      var pending = false;
      var observer = new MutationObserver(function () {
        if (pending) { return; }
        pending = true;
        (window.requestAnimationFrame || function (fn) { setTimeout(fn, 40); })(function () {
          pending = false;
          // run, not scrub: a blocked page must also pause a player that mounts late
          try { run(); } catch (e) {}
        });
      });
      observer.observe(document.documentElement || document, {
        childList: true, subtree: true
      });
    } catch (e) { /* no observer: the page still works */ }

    // Two late passes catch a player that mounts after the page says it is ready.
    setTimeout(run, 350);
    setTimeout(run, 1400);
  } catch (e) { /* never break a page over a blocklist */ }
})();
""".trimIndent()
}
