package com.omni.browser.browser

import android.webkit.WebView

/**
 * 11.0: an infinite feed (Reddit, X, Instagram and any site that loads more as you scroll)
 * is read in pages of 20, like a numbered novel list.
 *
 * The page script finds the feed's repeated items, shows 20 of them at a time and puts a page
 * bar after the last shown item: previous, the page numbers, next, and how many items are
 * shown. Items outside the page are hidden with a class, never removed, so the site's own
 * infinite scroll keeps working. Asking for a page that is not loaded yet scrolls the page to
 * its end, which is what the site's loader needs, and waits for the new items. A page can have
 * no limit: the number of pages grows with the feed.
 *
 * The script is installed once per page and turned on or off with [apply]. It does nothing on a
 * page without a feed.
 */
object FeedPager {

    /** Items per page (31.0: 10, was 20). */
    const val PAGE_SIZE = 10

    fun enableScript(): String = SCRIPT + ";window.__omniFeedPager && window.__omniFeedPager.set(true);"

    fun disableScript(): String = "window.__omniFeedPager && window.__omniFeedPager.set(false);"

    /** Turns the pager on or off for a page that is a web address. */
    fun apply(view: WebView, on: Boolean) {
        if (!view.url.orEmpty().startsWith("http")) return
        try {
            view.evaluateJavascript(if (on) enableScript() else disableScript(), null)
        } catch (t: Throwable) {
            // a page that is going away needs no change
        }
    }

    val SCRIPT: String = """
(function () {
  if (window.__omniFeedPager) { return; }

  var PAGE = 10;
  var MIN_ITEMS = 6;
  var MIN_TEXT = 20;
  var HIDDEN = 'omni-feed-hidden';
  var STYLE_ID = 'omni-feed-pager-style';
  var BAR_ID = 'omni-feed-pager';
  var MARK = 'data-omni-feed';

  var enabled = false;
  var page = 1;
  var items = [];
  var bar = null;
  var lastTotal = 0;
  var genericParent = null;
  var genericCount = 0;
  var genericList = [];
  var busy = false;
  var endReached = false;
  var lastHref = location.href;
  var timer = 0;
  var observer = null;

  // feeds whose items are known by name (checked first)
  var KNOWN = [
    'shreddit-post',
    '[data-testid="cellInnerDiv"]',
    'main article'
  ];
  var SKIP = { NAV: 1, HEADER: 1, FOOTER: 1, ASIDE: 1, SCRIPT: 1, STYLE: 1, NOSCRIPT: 1, TEMPLATE: 1, FORM: 1 };
  var TEXT_TAGS = { P: 1, SPAN: 1, FONT: 1, B: 1, I: 1, EM: 1, STRONG: 1, SMALL: 1, BLOCKQUOTE: 1, H1: 1, H2: 1, H3: 1, H4: 1, H5: 1, H6: 1, TD: 1, TH: 1, TR: 1, BR: 1, IMG: 1, A: 1 };
  var CARD_PARTS = 'a[href], img, video, picture';
  var CHROME_ROLES = { navigation: 1, banner: 1, contentinfo: 1, complementary: 1, dialog: 1, menu: 1, menubar: 1, search: 1 };

  function textLength(el) {
    return String(el.textContent || '').replace(/\s+/g, ' ').trim().length;
  }

  // true when the element is not part of the page's navigation, header, footer or a dialog
  function inContent(el) {
    for (var n = el; n && n !== document.documentElement; n = n.parentElement) {
      if (SKIP[n.tagName]) { return false; }
      var role = n.getAttribute ? n.getAttribute('role') : null;
      if (role && CHROME_ROLES[role]) { return false; }
    }
    return true;
  }

  function knownItems(root) {
    for (var k = 0; k < KNOWN.length; k++) {
      var found = Array.prototype.slice.call(root.querySelectorAll(KNOWN[k])).filter(inContent);
      if (found.length >= MIN_ITEMS) { return found; }
    }
    return [];
  }

  // the largest set of same-looking siblings whose items carry text: the feed
  function genericItems(root) {
    var best = [];
    var all = root.getElementsByTagName('*');
    var limit = Math.min(all.length, 6000);
    for (var i = 0; i < limit; i++) {
      var parent = all[i];
      if (parent.childElementCount < MIN_ITEMS || SKIP[parent.tagName]) { continue; }
      var groups = {};
      var keys = [];
      var kids = parent.children;
      for (var j = 0; j < kids.length; j++) {
        var child = kids[j];
        if (SKIP[child.tagName]) { continue; }
        var cls = typeof child.className === 'string' ? child.className.split(' ')[0] : '';
        var key = child.tagName + '.' + cls;
        if (!groups[key]) { groups[key] = []; keys.push(key); }
        groups[key].push(child);
      }
      for (var g = 0; g < keys.length; g++) {
        var list = groups[keys[g]];
        if (list.length < MIN_ITEMS || list.length <= best.length) { continue; }
        // a feed item is a card: it has a link or media. Paragraphs and headings are prose
        // (a novel, an article), never a feed, so they are never paged.
        if (TEXT_TAGS[list[0].tagName]) { continue; }
        var withText = 0;
        for (var m = 0; m < list.length; m++) {
          if (textLength(list[m]) >= MIN_TEXT && list[m].querySelector(CARD_PARTS)) { withText++; }
        }
        if (withText < list.length * 0.8) { continue; }
        if (!inContent(parent)) { continue; }
        best = list;
      }
    }
    return best;
  }

  // known names are cheap to look up, so they are read every time. The generic scan is the
  // heavy part: its result is kept while the feed's parent keeps the same number of children.
  function findItems() {
    var root = document.querySelector('main, [role="main"]') || document.body;
    if (!root) { return []; }
    var list = knownItems(root);
    if (!list.length && document.body) { list = knownItems(document.body); }
    if (list.length) { return list; }
    if (genericParent && isConnected(genericParent) &&
        genericParent.childElementCount === genericCount && genericList.length) {
      return genericList.filter(isConnected);
    }
    list = genericItems(root);
    if (list.length) {
      genericParent = list[0].parentNode;
      genericCount = genericParent ? genericParent.childElementCount : 0;
      genericList = list;
    } else {
      genericParent = null;
      genericList = [];
    }
    return list;
  }

  function isConnected(el) {
    return !!el && (el.isConnected === undefined ? document.documentElement.contains(el) : el.isConnected);
  }

  function setHidden(el, hide) {
    if (hide) {
      el.classList.add(HIDDEN);
    } else {
      el.classList.remove(HIDDEN);
    }
  }

  function ensureStyle() {
    if (document.getElementById(STYLE_ID)) { return; }
    var style = document.createElement('style');
    style.id = STYLE_ID;
    style.textContent =
      '.' + HIDDEN + '{display:none !important}' +
      '#' + BAR_ID + '{display:flex;flex-wrap:wrap;align-items:center;justify-content:center;gap:6px;' +
      'margin:16px auto;padding:10px 12px;box-sizing:border-box;max-width:100%;border-radius:12px;' +
      'background:rgba(127,127,127,.14);color:inherit;font:14px/1.3 system-ui,-apple-system,Roboto,sans-serif}' +
      '#' + BAR_ID + ' button{min-width:36px;height:36px;padding:0 10px;box-sizing:border-box;' +
      'border:1px solid rgba(127,127,127,.4);border-radius:9px;background:transparent;color:inherit;' +
      'font:inherit;cursor:pointer}' +
      '#' + BAR_ID + ' button[aria-current="page"]{background:rgba(127,127,127,.32);font-weight:700}' +
      '#' + BAR_ID + ' button:disabled{opacity:.4;cursor:default}' +
      '#' + BAR_ID + ' .omni-feed-gap{padding:0 4px;opacity:.6}' +
      '#' + BAR_ID + ' .omni-feed-info{flex-basis:100%;text-align:center;font-size:12px;opacity:.7;margin-top:4px}' +
      '#' + BAR_ID + ' .omni-feed-jump{display:flex;align-items:center;gap:6px;margin:0}' +
      '#' + BAR_ID + ' .omni-feed-jump input{width:76px;height:36px;box-sizing:border-box;padding:0 8px;' +
      'border:1px solid rgba(127,127,127,.4);border-radius:9px;background:transparent;color:inherit;font:inherit}';
    (document.head || document.documentElement).appendChild(style);
  }

  // 31.0: the page the reader is on is kept per address for this tab. A reload or a back
  // step brings the reader back to it; a fresh visit starts at the first page.
  function pageKey() {
    return 'omni-feed-page|' + location.origin + location.pathname + location.search;
  }

  function rememberPage(n) {
    try { sessionStorage.setItem(pageKey(), String(n)); } catch (e) { }
  }

  function recalledPage() {
    try { return parseInt(sessionStorage.getItem(pageKey()), 10) || 1; } catch (e) { return 1; }
  }

  function cameBack() {
    try {
      var nav = performance.getEntriesByType && performance.getEntriesByType('navigation')[0];
      return !!nav && (nav.type === 'reload' || nav.type === 'back_forward');
    } catch (e) { return false; }
  }

  // the number box: type a page number and press Go (or the keyboard's Go / Done)
  var jumpForm = null;
  function getJumpForm() {
    if (jumpForm) { return jumpForm; }
    var form = document.createElement('form');
    form.className = 'omni-feed-jump';
    form.addEventListener('submit', function (event) {
      event.preventDefault();
      event.stopPropagation();
      jumpTo();
    });
    var input = document.createElement('input');
    input.type = 'number';
    input.min = '1';
    input.inputMode = 'numeric';
    input.placeholder = 'Page';
    input.setAttribute('aria-label', 'Go to page');
    form.appendChild(input);
    var go = document.createElement('button');
    go.type = 'submit';
    go.textContent = 'Go';
    form.appendChild(go);
    jumpForm = form;
    return form;
  }

  function jumpTo() {
    var input = jumpForm ? jumpForm.querySelector('input') : null;
    var n = input ? parseInt(input.value, 10) : NaN;
    if (input) { input.value = ''; }
    if (n >= 1) { goTo(n); }
  }

  function pageNumbers(current, last) {
    var out = [];
    var from = Math.max(1, current - 2);
    var to = Math.min(last, current + 2);
    if (from > 1) {
      out.push(1);
      if (from > 2) { out.push(0); }
    }
    for (var n = from; n <= to; n++) { out.push(n); }
    if (to < last) {
      if (to < last - 1) { out.push(0); }
      out.push(last);
    }
    return out;
  }

  function makeButton(label, action, disabled, current) {
    var b = document.createElement('button');
    b.type = 'button';
    b.textContent = label;
    b.setAttribute('data-page', action);
    if (disabled) { b.disabled = true; }
    if (current) { b.setAttribute('aria-current', 'page'); }
    return b;
  }

  function onBarClick(event) {
    event.stopPropagation();
    var target = event.target;
    var button = target && target.closest ? target.closest('button') : null;
    if (!button || button.disabled || !button.hasAttribute('data-page')) { return; }
    event.preventDefault();
    var action = button.getAttribute('data-page');
    if (action === 'prev') {
      goTo(page - 1);
    } else if (action === 'next') {
      goTo(page + 1);
    } else {
      goTo(parseInt(action, 10));
    }
  }

  function removeBar() {
    var old = bar || document.getElementById(BAR_ID);
    bar = null;
    if (old && old.parentNode) { old.parentNode.removeChild(old); }
  }

  // draws the bar when its state changed, and keeps it right after the last shown item
  function renderBar(total, pages, start, end, anchor) {
    if (total <= PAGE) { removeBar(); return; }
    if (!bar) {
      bar = document.createElement('nav');
      bar.id = BAR_ID;
      bar.setAttribute('aria-label', 'Feed pages');
      bar.addEventListener('click', onBarClick);
    }
    var key = [total, pages, page, busy ? 1 : 0, endReached ? 1 : 0].join('|');
    if (bar.getAttribute('data-key') !== key) {
      bar.setAttribute('data-key', key);
      while (bar.firstChild) { bar.removeChild(bar.firstChild); }
      bar.appendChild(makeButton('\u2039', 'prev', busy || page <= 1, false));
      var numbers = pageNumbers(page, pages);
      for (var i = 0; i < numbers.length; i++) {
        if (numbers[i] === 0) {
          var gap = document.createElement('span');
          gap.className = 'omni-feed-gap';
          gap.textContent = '\u2026';
          bar.appendChild(gap);
        } else {
          bar.appendChild(makeButton(String(numbers[i]), String(numbers[i]), busy, numbers[i] === page));
        }
      }
      bar.appendChild(makeButton('\u203A', 'next', busy, false));
      bar.appendChild(getJumpForm());
      var info = document.createElement('div');
      info.className = 'omni-feed-info';
      info.textContent = 'Page ' + page + ' \u00B7 items ' + (start + 1) + '\u2013' + end +
        (busy ? ' \u00B7 loading more\u2026' : (endReached ? ' \u00B7 end of feed' : ''));
      bar.appendChild(info);
    }
    if (anchor && anchor.parentNode && anchor.nextSibling !== bar) {
      anchor.parentNode.insertBefore(bar, anchor.nextSibling);
    }
  }

  // one pass: finds the feed, hides everything outside the current page, draws the bar
  function sync() {
    timer = 0;
    if (!enabled) { return; }
    if (location.href !== lastHref) {
      lastHref = location.href;
      page = 1;
      endReached = false;
    }
    var found = findItems();
    if (!found.length) {
      found = items.filter(isConnected);
    }
    var previous = items;
    items = found;
    // items that left the feed show again
    for (var p = 0; p < previous.length; p++) {
      if (found.indexOf(previous[p]) < 0) { setHidden(previous[p], false); }
    }
    var total = items.length;
    if (total === 0) { removeBar(); lastTotal = 0; return; }
    if (total > lastTotal) { endReached = false; }
    lastTotal = total;
    var pages = Math.max(1, Math.ceil(total / PAGE));
    if (page > pages) { page = pages; }
    var start = (page - 1) * PAGE;
    var end = Math.min(total, start + PAGE);
    for (var i = 0; i < total; i++) {
      items[i].setAttribute(MARK, '1');
      setHidden(items[i], i < start || i >= end);
    }
    renderBar(total, pages, start, end, items[end - 1]);
  }

  function schedule() {
    if (!timer) { timer = setTimeout(sync, 250); }
  }

  // the page is at its end: the site's own loader adds more items
  function waitForMore(before, done) {
    var started = Date.now();
    (function poll() {
      if (findItems().length > before || Date.now() - started > 2500) { done(); return; }
      setTimeout(poll, 150);
    })();
  }

  function loadUntil(need, attempts, target) {
    var count = findItems().length;
    if (count >= need) {
      showPage(target);
      return;
    }
    if (attempts >= 8) {
      busy = false;
      endReached = true;
      sync();
      return;
    }
    try {
      window.scrollTo(0, document.documentElement.scrollHeight);
    } catch (e) { }
    waitForMore(count, function () {
      loadUntil(need, attempts + 1, target);
    });
  }

  function showPage(target) {
    busy = false;
    page = target;
    endReached = false;
    rememberPage(page);
    sync();
    var first = items[(page - 1) * PAGE];
    if (first) {
      var top = first.getBoundingClientRect().top + (window.pageYOffset || 0) - 72;
      try {
        window.scrollTo({ top: Math.max(0, top), left: 0, behavior: 'instant' });
      } catch (e) {
        window.scrollTo(0, Math.max(0, top));
      }
    }
  }

  function goTo(target) {
    if (busy || !enabled || target < 1) { return; }
    var need = (target - 1) * PAGE + 1;
    if (items.length >= need) {
      showPage(target);
      return;
    }
    busy = true;
    sync();
    loadUntil(need, 0, target);
  }

  // the pager's own changes (its bar, its style) do not start a new pass
  function isBarNode(node) {
    return !!node && node.nodeType === 1 && (node.id === BAR_ID || node.id === STYLE_ID);
  }

  function inBar(node) {
    if (!node) { return false; }
    if (node.nodeType !== 1) { node = node.parentNode; }
    return !!node && (node.id === BAR_ID || (node.closest && !!node.closest('#' + BAR_ID)));
  }

  function onMutations(records) {
    for (var i = 0; i < records.length; i++) {
      var record = records[i];
      if (inBar(record.target)) { continue; }
      var onlyOurs = true;
      var nodes = [record.addedNodes, record.removedNodes];
      for (var n = 0; n < nodes.length; n++) {
        for (var k = 0; k < nodes[n].length; k++) {
          if (!isBarNode(nodes[n][k])) { onlyOurs = false; }
        }
      }
      if (onlyOurs && (record.addedNodes.length || record.removedNodes.length)) { continue; }
      if (!record.addedNodes.length && !record.removedNodes.length) { continue; }
      schedule();
      return;
    }
  }

  function enable() {
    enabled = true;
    var restore = cameBack() ? recalledPage() : 1;
    page = 1;
    endReached = false;
    busy = false;
    if (!observer && typeof MutationObserver !== 'undefined') {
      observer = new MutationObserver(onMutations);
    }
    if (observer) { observer.observe(document.documentElement, { childList: true, subtree: true }); }
    ensureStyle();
    sync();
    // a reload or a back step: the reader goes back to the page they were on
    if (restore > 1) { goTo(restore); }
  }

  function disable() {
    enabled = false;
    if (observer) { observer.disconnect(); }
    if (timer) { clearTimeout(timer); timer = 0; }
    for (var i = 0; i < items.length; i++) {
      items[i].classList.remove(HIDDEN);
      items[i].removeAttribute(MARK);
    }
    items = [];
    removeBar();
    page = 1;
    busy = false;
    endReached = false;
  }

  window.__omniFeedPager = {
    set: function (on) {
      if (on) { enable(); } else { disable(); }
      return enabled;
    }
  };
})();
""".trimIndent()
}
