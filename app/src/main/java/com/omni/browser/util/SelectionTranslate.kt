package com.omni.browser.util

import android.content.Context
import org.json.JSONObject

/**
 * 26.0: translate what the reader selects, without leaving the tab.
 *
 * Select a word or a paragraph on any page: a small "Translate" button appears above the
 * selection. Tapping it opens a glass card next to the text with the translation. For a single
 * word the card also shows the sentence the word is in, translated, so the word is read in its
 * context. The page side is [SCRIPT]; the phone side is [translate], which uses the same engines
 * as the full-page translation (Google when online, the phone's language packs otherwise).
 */
object SelectionTranslate {

    /** The most text one selection can send. Longer selections are cut here. */
    const val MAX_CHARS = 4000

    /** A selection of this many words or fewer is a "word": its sentence is translated too. */
    private const val WORD_MAX_WORDS = 4
    private const val WORD_MAX_CHARS = 60
    private const val SENTENCE_MAX_CHARS = 400

    /**
     * Blocking: call it on a background thread. Returns the card's data:
     * ok, word, sentence, from, to, same, error (see [SCRIPT] for how the card shows them).
     */
    fun translate(context: Context, text: String, sentence: String, source: String, target: String): JSONObject {
        val out = JSONObject()
        val isWord = text.length <= WORD_MAX_CHARS && text.trim().split(Regex("\\s+")).size <= WORD_MAX_WORDS
        val word = PageTranslator.translateSnippet(context, text, source, target)
        var sentenceText = ""
        if (isWord && sentence.isNotBlank() && sentence != text && sentence.length <= SENTENCE_MAX_CHARS) {
            // the sentence is in the same language as the word: the word's detected language is reused
            val sentenceSource = if (source.isBlank()) word.fromCode ?: "" else source
            sentenceText = PageTranslator.translateSnippet(context, sentence, sentenceSource, target).text ?: ""
        }
        val from = word.fromCode
        out.put("ok", word.text != null)
        out.put("word", word.text ?: "")
        out.put("sentence", sentenceText)
        out.put("from", if (from.isNullOrBlank()) "Auto detect" else Translator.labelFor(from))
        out.put("to", Translator.labelFor(target))
        out.put("same", word.text != null && from != null && from == target)
        out.put("error", word.reason)
        return out
    }

    /**
     * The page side. It is installed once per page; it is idempotent. It uses only textContent
     * (never innerHTML) so the page's own text cannot inject markup into the card.
     */
    val SCRIPT: String = """
(function () {
  if (window.__omniSelect) { return; }
  window.__omniSelect = true;

  var host = document.createElement('div');
  host.id = 'omni-select-host';
  host.setAttribute('style', 'all:initial;position:fixed;left:0;top:0;width:0;height:0;z-index:2147483647;pointer-events:none;');
  var root = host.attachShadow({ mode: 'open' });
  var css = ':host{all:initial}' +
    '.pill{position:fixed;display:none;pointer-events:auto;width:112px;text-align:center;box-sizing:border-box;' +
    'background:#FCEE0A;color:#07070B;font:700 12px/1 system-ui,sans-serif;letter-spacing:.08em;text-transform:uppercase;' +
    'padding:10px 8px;border:0;cursor:pointer;box-shadow:0 0 16px rgba(252,238,10,.5);' +
    'clip-path:polygon(8px 0,100% 0,100% calc(100% - 8px),calc(100% - 8px) 100%,0 100%,0 8px);}' +
    '.card{position:fixed;display:none;pointer-events:auto;box-sizing:border-box;width:min(330px,calc(100vw - 16px));' +
    'max-height:55vh;overflow:auto;background:rgba(7,7,11,.9);color:#F3F3F8;' +
    'border:1px solid rgba(252,238,10,.6);padding:14px 16px 16px;font:14px/1.45 system-ui,sans-serif;' +
    'box-shadow:0 10px 32px rgba(0,0,0,.5),0 0 18px rgba(252,238,10,.18);' +
    'clip-path:polygon(14px 0,100% 0,100% calc(100% - 14px),calc(100% - 14px) 100%,0 100%,0 14px);}' +
    '.head{display:flex;align-items:center;justify-content:space-between;gap:10px;margin-bottom:8px;}' +
    '.lang{color:#FCEE0A;font:700 11px/1.2 system-ui,sans-serif;letter-spacing:.1em;text-transform:uppercase;}' +
    '.x{background:none;border:1px solid rgba(252,238,10,.5);color:#FCEE0A;width:28px;height:28px;font:700 16px/1 system-ui,sans-serif;cursor:pointer;padding:0;}' +
    '.word{font:700 19px/1.3 system-ui,sans-serif;color:#FFFFFF;word-wrap:break-word;white-space:pre-wrap;}' +
    '.word.long{font:500 14px/1.5 system-ui,sans-serif;}' +
    '.sent{margin-top:10px;padding-top:10px;border-top:1px solid rgba(252,238,10,.25);color:#C9CAD6;white-space:pre-wrap;word-wrap:break-word;}' +
    '.note{margin-top:8px;color:#9AA0B4;font-size:12px;white-space:pre-wrap;}' +
    '.note.err{color:#FF2A6D;}';
  var style = document.createElement('style');
  style.textContent = css;
  root.appendChild(style);

  var pill = document.createElement('button');
  pill.className = 'pill';
  pill.textContent = 'Translate';
  root.appendChild(pill);

  var card = document.createElement('div');
  card.className = 'card';
  card.innerHTML = '';
  var head = document.createElement('div');
  head.className = 'head';
  var lang = document.createElement('span');
  lang.className = 'lang';
  var close = document.createElement('button');
  close.className = 'x';
  close.setAttribute('aria-label', 'Close');
  close.textContent = '\u00d7';
  head.appendChild(lang);
  head.appendChild(close);
  var wordEl = document.createElement('div');
  wordEl.className = 'word';
  var sentEl = document.createElement('div');
  sentEl.className = 'sent';
  sentEl.style.display = 'none';
  var noteEl = document.createElement('div');
  noteEl.className = 'note';
  card.appendChild(head);
  card.appendChild(wordEl);
  card.appendChild(sentEl);
  card.appendChild(noteEl);
  root.appendChild(card);

  document.documentElement.appendChild(host);

  var pending = '';
  var pendingNode = null;
  var pendingRect = null;
  var cardRect = null;
  var currentId = '';
  var timer = 0;

  function selectionInfo() {
    var sel = window.getSelection ? window.getSelection() : null;
    if (!sel || sel.rangeCount === 0 || sel.isCollapsed) { return null; }
    var text = String(sel.toString()).replace(/\s+/g, ' ').trim();
    if (!text) { return null; }
    var active = document.activeElement;
    if (active && (active.tagName === 'INPUT' || active.tagName === 'TEXTAREA' || active.isContentEditable)) { return null; }
    var range = sel.getRangeAt(0);
    var rect = range.getBoundingClientRect();
    if (!rect || (rect.width === 0 && rect.height === 0)) { return null; }
    return { text: text.slice(0, 4000), rect: rect, node: range.commonAncestorContainer };
  }

  // the sentence the selected word is in (its paragraph is the search area)
  function sentenceAround(node, text) {
    var el = node && node.nodeType === 1 ? node : (node ? node.parentElement : null);
    var block = el;
    while (block && block !== document.body && !/^(P|LI|TD|TH|BLOCKQUOTE|DD|DT|FIGCAPTION|H[1-6]|ARTICLE|SECTION)$/.test(block.tagName)) {
      block = block.parentElement;
    }
    if (!block || block === document.body) { block = el; }
    var full = block ? String(block.textContent || '').replace(/\s+/g, ' ').trim() : '';
    if (!full) { return ''; }
    var at = full.indexOf(text);
    if (at < 0) { return ''; }
    var start = at;
    var end = at + text.length;
    while (start > 0 && !/[.!?\u3002\uff01\uff1f]/.test(full.charAt(start - 1))) { start--; }
    while (end < full.length && !/[.!?\u3002\uff01\uff1f]/.test(full.charAt(end))) { end++; }
    if (end < full.length) { end++; }
    var sentence = full.slice(start, end).trim();
    if (sentence.length > 400) { sentence = full.slice(Math.max(0, at - 180), at + text.length + 180).trim(); }
    return sentence;
  }

  function placePill(rect) {
    var top = rect.top - 46;
    if (top < 8) { top = rect.bottom + 8; }
    var left = rect.left + rect.width / 2 - 56;
    left = Math.max(8, Math.min(left, window.innerWidth - 120));
    pill.style.left = left + 'px';
    pill.style.top = top + 'px';
    pill.style.display = 'block';
  }

  function placeCard(rect) {
    var vw = window.innerWidth;
    var vh = window.innerHeight;
    var w = card.offsetWidth;
    var h = card.offsetHeight;
    var left = Math.max(8, Math.min(rect.left, vw - w - 8));
    var top = rect.bottom + 10;
    if (top + h > vh - 8) { top = rect.top - h - 10; }
    if (top < 8) { top = Math.max(8, vh - h - 8); }
    card.style.left = left + 'px';
    card.style.top = top + 'px';
  }

  function hideCard() {
    card.style.display = 'none';
    currentId = '';
  }

  function refresh() {
    timer = 0;
    var info = selectionInfo();
    if (!info) {
      pill.style.display = 'none';
      pending = '';
      return;
    }
    pending = info.text;
    pendingNode = info.node;
    pendingRect = info.rect;
    placePill(info.rect);
  }

  function render(data) {
    var loading = data.loading === true;
    lang.textContent = loading ? 'Translating\u2026' : ((data.from || '') + ' \u2192 ' + (data.to || ''));
    var original = data.text || '';
    wordEl.className = 'word' + (original.length > 60 ? ' long' : '');
    if (loading) {
      wordEl.textContent = original;
      sentEl.style.display = 'none';
      noteEl.className = 'note';
      noteEl.textContent = '';
    } else if (data.ok) {
      wordEl.textContent = data.word || '';
      sentEl.textContent = data.sentence || '';
      sentEl.style.display = data.sentence ? 'block' : 'none';
      noteEl.className = 'note';
      noteEl.textContent = data.same ? 'Already in this language' : '';
    } else {
      wordEl.textContent = '';
      sentEl.style.display = 'none';
      noteEl.className = 'note err';
      noteEl.textContent = data.error || 'The translation did not work. Try again.';
    }
    card.style.display = 'block';
    if (cardRect) { placeCard(cardRect); }
  }

  // called by the phone with the result of one translation
  window.omniShowTranslation = function (raw) {
    var data = raw;
    if (typeof raw === 'string') {
      try { data = JSON.parse(raw); } catch (e) { return; }
    }
    if (!data || data.id !== currentId) { return; }
    render(data);
  };

  pill.addEventListener('pointerdown', function (e) { e.preventDefault(); e.stopPropagation(); }, true);
  pill.addEventListener('click', function (e) {
    e.preventDefault();
    e.stopPropagation();
    if (!pending) { return; }
    var text = pending;
    var rect = pendingRect;
    var context = text.split(' ').length <= 4 && text.length <= 60 ? sentenceAround(pendingNode, text) : '';
    var id = String(Date.now()) + String(Math.floor(Math.random() * 100000));
    currentId = id;
    cardRect = rect;
    pill.style.display = 'none';
    render({ loading: true, text: text });
    if (rect) { placeCard(rect); }
    try {
      window.OmniBridge.postMessage(JSON.stringify({ type: 'translate', id: id, text: text, context: context }));
    } catch (err) {
      render({ ok: false, error: 'This page cannot send the text. Reload the page and try again.' });
    }
  }, true);

  close.addEventListener('click', function (e) { e.stopPropagation(); hideCard(); });

  document.addEventListener('pointerdown', function (e) {
    if (card.style.display !== 'block') { return; }
    var path = e.composedPath ? e.composedPath() : [];
    if (path.indexOf(host) === -1) { hideCard(); }
  }, true);

  document.addEventListener('selectionchange', function () {
    if (timer) { clearTimeout(timer); }
    timer = setTimeout(refresh, 180);
  }, true);

  // a scroll moves the text away from the card and the button: both hide, and the selection
  // is shown again once the page stops moving
  window.addEventListener('scroll', function () {
    hideCard();
    pill.style.display = 'none';
    if (timer) { clearTimeout(timer); }
    timer = setTimeout(refresh, 260);
  }, { capture: true, passive: true });
})();
"""
}
