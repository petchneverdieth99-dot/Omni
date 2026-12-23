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
    if (window.__omniYtBlockV === 3) { run(); return; }
    window.__omniYtBlockV = 3;

    var S = { v: {}, s: {}, c: {}, p: {} };
    for (var i = 0; i < BLOCKS.length; i++) {
      var b = BLOCKS[i];
      if (!b || !b.i) { continue; }
      var id = String(b.i).toLowerCase();
      if (b.t === 'short') { S.s[id] = b.n || ''; }
      else if (b.t === 'channel') { S.c[id] = b.n || ''; }
      else if (b.t === 'playlist') { S.p[id] = b.n || ''; }
      else { S.v[id] = b.n || ''; }
    }
    var EMPTY = !BLOCKS.length;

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
      if (kind === 'short') { return has(S.s, id); }
      if (kind === 'video') { return has(S.v, id); }
      if (kind === 'channel') { return has(S.c, id); }
      if (kind === 'playlist') { return has(S.p, id); }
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
      if (EMPTY) { return; }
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
    function pageBlock() {
      var href = String(location.pathname + location.search);
      var info = idOfHref(href);
      if (!info || !isBlockedId(info.t, info.i)) { return; }
      var key = (info.t === 'short' ? 's' : info.t === 'channel' ? 'c' :
        info.t === 'playlist' ? 'p' : 'v') + ':' + info.i;
      var title = S[info.t === 'short' ? 's' : info.t === 'channel' ? 'c' :
        info.t === 'playlist' ? 'p' : 'v'][info.i] || '';
      showBlocked(info.t, info.i, title, key);
    }

    function stopMedia() {
      var media = document.getElementsByTagName('video');
      for (var i = 0; i < media.length; i++) {
        try {
          media[i].pause();
          media[i].muted = true;
          media[i].removeAttribute('autoplay');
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
      if (document.getElementById('omni-ytblock-page')) { return; }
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
      if (whatView) {
        var label = kind === 'short' ? 'Short' : kind === 'channel' ? 'Channel' :
          kind === 'playlist' ? 'Playlist' : 'Video';
        whatView.textContent = label + ' · ' + id;
      }
      var nameView = document.getElementById('omni-ytblock-name');
      if (nameView) { nameView.textContent = title || ''; }
      stopMedia();
    }

    function unblocked() {
      var host = document.getElementById('omni-ytblock-page');
      if (host && host.parentNode) { host.parentNode.removeChild(host); }
    }

    function run() {
      if (document.body) { scrub(); }
      pageBlock();
    }

    // Every navigation YouTube does in place has to be re-checked: the page is the
    // same document, so the observer would otherwise only see new cards.
    window.addEventListener('yt-navigate-finish', function () {
      unblocked();
      setTimeout(run, 30);
      setTimeout(run, 400);
    });
    window.addEventListener('yt-page-data-updated', function () {
      setTimeout(run, 30);
    });
    document.addEventListener('yt-navigate-finish', function () {
      unblocked();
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
