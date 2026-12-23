package com.omni.browser.browser

/**
 * Finds the videos a page can actually hand over, together with what a download
 * panel needs to show: title, thumbnail, resolution, duration and the stream
 * variants (144p … 1080p) with their bitrate.
 */
object VideoScanner {

    val SCRIPT = """
(function () {
  try {
    function abs(url) {
      try { return new URL(url, location.href).href; } catch (e) { return url || ''; }
    }
    function nearestTitle(video) {
      try {
        var node = video;
        for (var depth = 0; depth < 6 && node; depth++) {
          var scope = node.closest ? node.closest('[aria-label],figure,article,section,li') : null;
          if (scope) {
            var label = scope.getAttribute('aria-label');
            if (label && label.trim().length > 2) return label.trim().slice(0, 140);
            var heading = scope.querySelector && scope.querySelector('h1,h2,h3,[title]');
            if (heading) {
              var t = (heading.getAttribute('title') || heading.textContent || '').trim();
              if (t.length > 2) return t.slice(0, 140);
            }
          }
          node = node.parentElement;
        }
      } catch (e) { }
      var meta = document.querySelector('meta[property="og:title"], meta[name="twitter:title"]');
      if (meta && meta.content) return meta.content.slice(0, 140);
      return (document.title || 'Video').slice(0, 140);
    }
    function nearestPoster(video) {
      try {
        if (video && video.poster) return abs(video.poster);
        var scope = video && video.closest ? video.closest('figure,article,section,li,div') : null;
        if (scope) {
          var img = scope.querySelector && scope.querySelector('img');
          if (img) return abs(img.currentSrc || img.src || '');
        }
      } catch (e) { }
      var meta = document.querySelector('meta[property="og:image"], meta[name="twitter:image"]');
      return meta && meta.content ? abs(meta.content) : '';
    }
    var out = [];
    var seen = {};
    var videos = document.querySelectorAll('video');
    for (var i = 0; i < videos.length; i++) {
      var video = videos[i];
      var sources = [];
      var main = video.currentSrc || video.src || '';
      if (main) sources.push(abs(main));
      var children = video.querySelectorAll('source');
      for (var s = 0; s < children.length; s++) {
        var src = children[s].src || children[s].getAttribute('src');
        if (src) sources.push(abs(src));
      }
      sources = sources.filter(function (url, index) {
        return url && sources.indexOf(url) === index && seen[url] !== true;
      });
      for (var k = 0; k < sources.length; k++) seen[sources[k]] = true;
      if (!sources.length) continue;
      out.push({
        title: nearestTitle(video),
        poster: nearestPoster(video),
        duration: Math.round(video.duration || 0),
        width: video.videoWidth || 0,
        height: video.videoHeight || 0,
        pageUrl: location.href,
        sources: sources
      });
      if (out.length >= 8) break;
    }
    // Plain anchors that point straight at a file are worth listing too.
    var links = document.querySelectorAll('a[href$=".mp4"],a[href$=".webm"],a[href$=".m3u8"],a[href$=".mpd"]');
    for (var a = 0; a < links.length && out.length < 10; a++) {
      var href = abs(links[a].href);
      if (!href || seen[href]) continue;
      seen[href] = true;
      out.push({
        title: (links[a].textContent || href.substring(href.lastIndexOf('/') + 1)).trim().slice(0, 140),
        poster: '',
        duration: 0,
        width: 0,
        height: 0,
        pageUrl: location.href,
        sources: [href]
      });
    }
    // 6.0: players that feed a MediaSource never attach a URL to <video>, but the
    // media requests are still visible to the page — list those too.
    try {
      var entries = performance.getEntriesByType('resource') || [];
      for (var r = 0; r < entries.length && out.length < 12; r++) {
        var name = entries[r].name || '';
        var lower = name.toLowerCase();
        if (lower.indexOf('.mp4') < 0 && lower.indexOf('.webm') < 0 &&
            lower.indexOf('.m3u8') < 0 && lower.indexOf('.mpd') < 0) continue;
        if (seen[name]) continue;
        seen[name] = true;
        out.push({
          title: ((document.title || 'Video') + ' · ' + (name.split('?')[0].split('/').pop() || '')).slice(0, 140),
          poster: nearestPoster(null),
          duration: 0,
          width: 0,
          height: 0,
          pageUrl: location.href,
          sources: [name]
        });
      }
    } catch (e) { }
    return JSON.stringify(out);
  } catch (e) {
    return '[]';
  }
})()
"""

    /** One playable quality of a stream. */
    data class Variant(
        val label: String,
        val height: Int,
        val bandwidth: Int,
        val url: String,
        val bytes: Long = 0L
    )
}
