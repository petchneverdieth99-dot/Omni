package com.omni.browser.browser

import com.omni.browser.data.SiteRule
import org.json.JSONArray
import org.json.JSONObject

/**
 * Builds the JavaScript that applies rules inside a page.
 *
 * The script only ever *touches the page*; it never receives or sends any app
 * data. It is generated in Kotlin from validated rule fields (selectors are
 * checked by [Blocker.isSafeSelector], CSS declarations are parsed into
 * property/value pairs and url()/expression values are rejected) so a saved
 * rule cannot smuggle arbitrary CSS or JS into the page.
 */
object RuleScript {

    const val MODE_APPLY = "apply"
    const val MODE_HIGHLIGHT = "highlight"

    fun build(rules: List<SiteRule>, mode: String = MODE_APPLY): String {
        val ruleArray = JSONArray()
        val hideSelectors = JSONArray()

        rules.forEach { rule ->
            val o = JSONObject()
            o.put("matchType", rule.matchType)
            o.put("target", rule.targetId)
            o.put("selector", if (Blocker.isSafeSelector(rule.selector)) rule.selector else "")
            o.put("hide", rule.hide)
            o.put("remove", rule.remove && mode == MODE_APPLY)
            o.put("text", rule.text.take(500))
            val decls = JSONArray()
            parseDeclarations(rule.cssText).forEach { (property, value) ->
                decls.put(JSONArray().put(property).put(value))
            }
            o.put("decls", decls)
            o.put("dx", rule.dx)
            o.put("dy", rule.dy)
            o.put("w", rule.width)
            o.put("h", rule.height)
            ruleArray.put(o)

            if (mode == MODE_APPLY && rule.hide && rule.matchType == SiteRule.MATCH_CSS &&
                Blocker.isSafeSelector(rule.selector)
            ) {
                hideSelectors.put(rule.selector)
            }
        }

        if (rules.isEmpty()) return ""
        val key = (ruleArray.toString().hashCode().toString() + "-" + mode)
        return SCRIPT
            .replace("__RULES__", ruleArray.toString())
            .replace("__HIDE_SELECTORS__", hideSelectors.toString())
            .replace("__KEY__", JSONObject.quote(key))
            .replace("__MODE__", JSONObject.quote(mode))
    }

    /** Turns "color:red; font-size: 18px" into validated pairs. */
    fun parseDeclarations(css: String): List<Pair<String, String>> {
        if (css.isBlank()) return emptyList()
        val out = ArrayList<Pair<String, String>>()
        css.split(';').forEach { part ->
            val index = part.indexOf(':')
            if (index <= 0) return@forEach
            val property = part.substring(0, index).trim().lowercase()
            val value = part.substring(index + 1).trim()
            if (!property.matches(Regex("[a-z-]{2,40}"))) return@forEach
            if (value.isEmpty() || value.length > 200) return@forEach
            val lower = value.lowercase()
            if (lower.contains("url(") || lower.contains("expression") ||
                lower.contains("javascript:") || lower.contains("@import") ||
                lower.contains("<") || lower.contains("\\")
            ) {
                return@forEach
            }
            if (out.size >= 24) return@forEach
            out.add(property to value)
        }
        return out
    }

    // The script is intentionally dependency free and defensive: every step is
    // wrapped, so a site that changed its DOM can never break the page.
    private val SCRIPT = """
(function () {
  try {
    var RULES = __RULES__;
    var HIDE_SELECTORS = __HIDE_SELECTORS__;
    var KEY = __KEY__;
    var MODE = __MODE__;
    if (window.__omniRulesKey === KEY) { return; }
    window.__omniRulesKey = KEY;
    if (window.__omniRuleObserver) {
      try { window.__omniRuleObserver.disconnect(); } catch (e) {}
      window.__omniRuleObserver = null;
    }

    function qsa(sel) {
      if (!sel) { return []; }
      try { return Array.prototype.slice.call(document.querySelectorAll(sel)); }
      catch (e) { return []; }
    }

    function dedupe(list) {
      var out = [];
      for (var i = 0; i < list.length; i++) {
        if (list[i] && out.indexOf(list[i]) < 0) { out.push(list[i]); }
      }
      return out;
    }

    var YT_BOXES = 'ytd-rich-item-renderer,ytd-video-renderer,ytd-compact-video-renderer,' +
      'ytd-grid-video-renderer,ytd-playlist-video-renderer,ytd-reel-item-renderer,' +
      'yt-lockup-view-model,ytd-rich-grid-media,ytd-compact-playlist-renderer,' +
      'ytm-video-with-context-renderer,ytm-compact-video-renderer,ytd-channel-video-player-renderer';

    function findElements(rule) {
      var out = [];
      var links, i, el;
      if (rule.matchType === 'css') {
        return qsa(rule.selector);
      }
      if (rule.matchType === 'youtubeVideo') {
        links = qsa('a[href*="' + rule.target + '"]');
        for (i = 0; i < links.length; i++) {
          el = links[i].closest(YT_BOXES) || links[i].closest('#dismissible');
          if (el) { out.push(el); }
        }
        var byAttr = qsa('[video-id="' + rule.target + '"]');
        for (i = 0; i < byAttr.length; i++) {
          out.push(byAttr[i].closest(YT_BOXES) || byAttr[i]);
        }
      } else if (rule.matchType === 'danbooruPost') {
        out = out.concat(qsa('article[data-id="' + rule.target + '"]'));
        out = out.concat(qsa('li[data-id="' + rule.target + '"]'));
        out = out.concat(qsa('div[data-id="' + rule.target + '"]'));
        out = out.concat(qsa('#post_' + rule.target));
      } else if (rule.matchType === 'redditPost') {
        out = out.concat(qsa('shreddit-post[post-id="' + rule.target + '"]'));
        out = out.concat(qsa('[data-fullname="t3_' + rule.target + '"]'));
        out = out.concat(qsa('[id="t3_' + rule.target + '"]'));
        links = qsa('a[href*="/comments/' + rule.target + '"]');
        for (i = 0; i < links.length; i++) {
          el = links[i].closest('shreddit-post, article, faceplate-tracker, [data-testid="post-container"], .Post');
          if (el) { out.push(el); }
        }
      } else if (rule.matchType === 'wtrlabItem') {
        links = qsa('a[href*="' + rule.target + '"]');
        for (i = 0; i < links.length; i++) {
          el = links[i].closest('article, li, tr, .card, .novel-item, .chapter-item, .book-item,' +
            ' .list-item, .series-item, .novel-card, .series-card, .book-card, .item, .entry, .row');
          if (!el) { el = links[i]; }
          out.push(el);
        }
        out = out.concat(qsa('[data-id="' + rule.target + '"]'));
      }
      if (rule.selector) {
        out = out.concat(qsa(rule.selector));
      }
      return dedupe(out);
    }

    function setText(el, text) {
      try {
        if (el.children.length === 0) {
          el.textContent = text;
          return;
        }
        var walker = document.createTreeWalker(el, NodeFilter.SHOW_TEXT, null);
        var node = walker.nextNode();
        while (node && (!node.nodeValue || !node.nodeValue.trim())) {
          node = walker.nextNode();
        }
        if (node) { node.nodeValue = text; }
      } catch (e) {}
    }

    function mark(el) {
      el.style.setProperty('outline', '3px solid #00e5a0', 'important');
      el.style.setProperty('outline-offset', '-3px', 'important');
      el.style.setProperty('background-color', 'rgba(0,229,160,0.25)', 'important');
      el.setAttribute('data-omni-preview', '1');
      if (!el.dataset || !el.dataset.omniTagged) {
        var badge = document.createElement('div');
        badge.setAttribute('data-omni-badge', '1');
        badge.textContent = 'Omni match';
        badge.style.cssText = 'position:absolute;z-index:2147483647;background:#00e5a0;' +
          'color:#00251a;font:600 11px sans-serif;padding:2px 6px;border-radius:4px;' +
          'pointer-events:none;transform:translateY(-18px)';
        el.style.position = el.style.position || 'relative';
        try { el.appendChild(badge); } catch (e) {}
        try { el.dataset.omniTagged = '1'; } catch (e) {}
      }
    }

    function applyRule(rule) {
      var els = findElements(rule);
      var count = 0;
      for (var i = 0; i < els.length; i++) {
        var el = els[i];
        if (!el) { continue; }
        count++;
        if (MODE === 'highlight') { mark(el); continue; }
        if (rule.remove) {
          if (el.parentNode) { el.parentNode.removeChild(el); }
          continue;
        }
        if (!el.style) { continue; }
        if (rule.hide) { el.style.setProperty('display', 'none', 'important'); }
        if (rule.text) { setText(el, rule.text); }
        if (rule.decls && rule.decls.length) {
          for (var d = 0; d < rule.decls.length; d++) {
            try { el.style.setProperty(rule.decls[d][0], rule.decls[d][1], 'important'); } catch (e) {}
          }
        }
        if (rule.dx || rule.dy) {
          el.style.setProperty('transform', 'translate(' + rule.dx + 'px,' + rule.dy + 'px)', 'important');
        }
        if (rule.w > 0) { el.style.setProperty('width', rule.w + 'px', 'important'); }
        if (rule.h > 0) { el.style.setProperty('height', rule.h + 'px', 'important'); }
      }
      return count;
    }

    function injectHideCss() {
      if (MODE !== 'apply' || !HIDE_SELECTORS || !HIDE_SELECTORS.length) { return; }
      try {
        var old = document.getElementById('omni-rule-hide');
        if (old && old.parentNode) { old.parentNode.removeChild(old); }
        var style = document.createElement('style');
        style.id = 'omni-rule-hide';
        style.textContent = HIDE_SELECTORS.join(',') + '{display:none !important;}';
        (document.head || document.documentElement).appendChild(style);
      } catch (e) {}
    }

    function applyAll() {
      if (window.__omniApplying) { return; }
      window.__omniApplying = true;
      try {
        for (var i = 0; i < RULES.length; i++) {
          try { applyRule(RULES[i]); } catch (e) {}
        }
        injectHideCss();
      } finally {
        window.__omniApplying = false;
      }
    }

    /**
     * 7.1: a preview is a *temporary* mark. It used to stay on the page after the
     * editor was closed — that is where the "frame and its handles never go away"
     * report came from. Clearing is now one function, it runs on a timer after a
     * preview, and the app can call it at any time.
     */
    function clearMarks() {
      try {
        var badges = document.querySelectorAll('[data-omni-badge]');
        for (var b = 0; b < badges.length; b++) {
          if (badges[b].parentNode) { badges[b].parentNode.removeChild(badges[b]); }
        }
        var marked = document.querySelectorAll('[data-omni-preview]');
        for (var i = 0; i < marked.length; i++) {
          var el = marked[i];
          try {
            el.style.removeProperty('outline');
            el.style.removeProperty('outline-offset');
            el.style.removeProperty('background-color');
            el.removeAttribute('data-omni-preview');
            el.removeAttribute('data-omni-tagged');
          } catch (e) { }
        }
      } catch (e) { }
    }

    window.__omniClearMarks = clearMarks;
    window.__omniApplyRules = applyAll;
    applyAll();
    if (MODE === 'highlight') { setTimeout(clearMarks, 6000); }

    if (MODE === 'apply') {
      document.addEventListener('DOMContentLoaded', applyAll);
      window.addEventListener('load', applyAll);
      if (window.MutationObserver && document.documentElement) {
        var queued = false;
        var observer = new MutationObserver(function () {
          if (queued) { return; }
          queued = true;
          setTimeout(function () { queued = false; applyAll(); }, 150);
        });
        observer.observe(document.documentElement, { childList: true, subtree: true });
        window.__omniRuleObserver = observer;
      }
      setTimeout(applyAll, 800);
      setTimeout(applyAll, 2500);
    }
  } catch (e) {
    if (window.console && console.warn) { console.warn('Omni rules skipped: ' + e); }
  }
})();
    """.trimIndent()
}
