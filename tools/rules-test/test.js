/*
 * DOM level tests for Omni's page scripts.
 *
 * The Kotlin builder (RuleScript.kt) is read from the repo and its JavaScript is
 * executed in jsdom against realistic snippets of the sites Omni targets. Run:
 *
 *   cd tools/rules-test && npm install && npm test
 */
const fs = require('fs');
const path = require('path');
const { JSDOM } = require('jsdom');

const ROOT = path.resolve(__dirname, '..', '..');
const RULE_KT = path.join(ROOT, 'app/src/main/java/com/omni/browser/browser/RuleScript.kt');
const PICKER_KT = path.join(ROOT, 'app/src/main/java/com/omni/browser/browser/PickerScript.kt');
const CONTEXT_KT = path.join(ROOT, 'app/src/main/java/com/omni/browser/browser/ContextScript.kt');
const EDITOR_KT = path.join(ROOT, 'app/src/main/java/com/omni/browser/browser/EditorScript.kt');

function rawString(file, marker) {
  const source = fs.readFileSync(file, 'utf8');
  const markerIndex = source.indexOf(marker);
  if (markerIndex < 0) throw new Error('marker not found in ' + file);
  const start = source.indexOf('"""', markerIndex) + 3;
  const end = source.indexOf('"""', start);
  return source.slice(start, end);
}

function buildRuleScript(rules, mode = 'apply') {
  const hideSelectors = rules
    .filter((rule) => rule.hide && rule.matchType === 'css' && rule.selector)
    .map((rule) => rule.selector);
  return rawString(RULE_KT, 'private val SCRIPT =')
    .replace('__RULES__', JSON.stringify(rules))
    .replace('__HIDE_SELECTORS__', JSON.stringify(hideSelectors))
    .replace('__KEY__', JSON.stringify('test-' + mode))
    .replace('__MODE__', JSON.stringify(mode));
}

function rulesWindow(html, url, rules, mode = 'apply') {
  const dom = new JSDOM(html, { url, runScripts: 'outside-only', pretendToBeVisual: true });
  dom.window.eval(buildRuleScript(rules, mode));
  return dom.window;
}

let failures = 0;
let checks = 0;
function check(name, condition, extra) {
  checks++;
  if (condition) {
    console.log('  ok   ' + name);
  } else {
    failures++;
    console.log('  FAIL ' + name + (extra === undefined ? '' : '  -> ' + extra));
  }
}

// ------------------------------------------------------------------ fixture
const base = { matchType: 'css', target: '', selector: '', hide: false, remove: false,
  text: '', decls: [], dx: 0, dy: 0, w: 0, h: 0 };
const rule = (overrides) => Object.assign({}, base, overrides);

console.log('YouTube video blocking');
{
  const html = `<!doctype html><html><body>
    <ytd-rich-item-renderer id="box1"><a href="/watch?v=AAA111bbb22"><img></a><h3>match</h3></ytd-rich-item-renderer>
    <ytd-rich-item-renderer id="box2"><a href="/watch?v=ZZZ999yyy88"><img></a><h3>other</h3></ytd-rich-item-renderer>
    <ytd-video-renderer id="side1"><a href="/watch?v=AAA111bbb22"><img></a></ytd-video-renderer>
  </body></html>`;
  const w = rulesWindow(html, 'https://www.youtube.com/', [
    rule({ matchType: 'youtubeVideo', target: 'AAA111bbb22', hide: true })
  ]);
  check('target video card hidden', w.document.getElementById('box1').style.display === 'none');
  check('sidebar entry hidden', w.document.getElementById('side1').style.display === 'none');
  check('other video untouched', w.document.getElementById('box2').style.display !== 'none');
}

console.log('Danbooru post blocking (remove)');
{
  const html = `<!doctype html><html><body>
    <article class="post-preview" data-id="123"></article>
    <article class="post-preview" data-id="456"></article>
  </body></html>`;
  const w = rulesWindow(html, 'https://danbooru.donmai.us/posts', [
    rule({ matchType: 'danbooruPost', target: '123', remove: true })
  ]);
  check('target post removed from DOM', w.document.querySelector('article[data-id="123"]') === null);
  check('other post still there', w.document.querySelector('article[data-id="456"]') !== null);
}

console.log('Reddit post blocking');
{
  const html = `<!doctype html><html><body>
    <shreddit-post post-id="abc123" id="p1"></shreddit-post>
    <shreddit-post post-id="xyz789" id="p2"></shreddit-post>
  </body></html>`;
  const w = rulesWindow(html, 'https://www.reddit.com/r/all/', [
    rule({ matchType: 'redditPost', target: 'abc123', hide: true })
  ]);
  check('target post hidden', w.document.getElementById('p1').style.display === 'none');
  check('other post visible', w.document.getElementById('p2').style.display !== 'none');
}

console.log('CSS rules: hide, text, colours, move, resize');
{
  const html = `<!doctype html><html><body>
    <div id="target">Original title</div>
    <div class="ad">buy things</div>
  </body></html>`;
  const w = rulesWindow(html, 'https://example.com/', [
    rule({ selector: '.ad', hide: true }),
    rule({ selector: '#target', text: 'Replaced!',
      decls: [['color', '#ff0000'], ['font-size', '20px']], dx: 10, dy: -5, w: 300, h: 40 })
  ]);
  const target = w.document.getElementById('target');
  const hideStyle = w.document.getElementById('omni-rule-hide');
  check('hide rule injected as CSS', !!hideStyle && hideStyle.textContent.indexOf('.ad') >= 0);
  check('text replaced', target.textContent.trim() === 'Replaced!', target.textContent);
  check('colour applied', target.style.getPropertyValue('color').replace(/\s/g, '').indexOf('255') >= 0 ||
    target.style.getPropertyValue('color') === '#ff0000', target.style.cssText);
  check('moved with transform', /translate\(\s*10px,\s*-5px\s*\)/.test(target.style.getPropertyValue('transform')),
    target.style.cssText);
  check('resized', target.style.getPropertyValue('width') === '300px' &&
    target.style.getPropertyValue('height') === '40px', target.style.cssText);
}

console.log('WTR-Lab novel card blocking');
{
  const html = `<!doctype html><html><body>
    <div class="novel-card" id="card1"><a href="/novel/98765">Novel A</a></div>
    <div class="novel-card" id="card2"><a href="/novel/11111">Novel B</a></div>
  </body></html>`;
  const w = rulesWindow(html, 'https://wtr-lab.com/en/series', [
    rule({ matchType: 'wtrlabItem', target: '98765', hide: true })
  ]);
  check('target card hidden', w.document.getElementById('card1').style.display === 'none',
    w.document.getElementById('card1').style.cssText);
  check('other card visible', w.document.getElementById('card2').style.display !== 'none');
}

console.log('Highlight (preview) mode never hides content');
{
  const html = `<!doctype html><html><body><div class="ad">buy things</div></body></html>`;
  const w = rulesWindow(html, 'https://example.com/', [rule({ selector: '.ad', hide: true })], 'highlight');
  const ad = w.document.querySelector('.ad');
  check('not hidden', ad.style.display !== 'none');
  check('outlined', ad.style.getPropertyValue('outline').length > 0);
}

console.log('Dynamic (lazy loaded) content');
new Promise((resolve) => {
  const dom = new JSDOM('<!doctype html><html><body><div id="feed"></div></body></html>',
    { url: 'https://www.youtube.com/', runScripts: 'outside-only', pretendToBeVisual: true });
  const w = dom.window;
  w.eval(buildRuleScript([rule({ matchType: 'youtubeVideo', target: 'LATE111vvvv', hide: true })]));
  const box = w.document.createElement('ytd-rich-item-renderer');
  box.id = 'latebox';
  box.innerHTML = '<a href="/watch?v=LATE111vvvv"></a>';
  w.document.getElementById('feed').appendChild(box);
  setTimeout(() => {
    check('late video card hidden by MutationObserver',
      w.document.getElementById('latebox').style.display === 'none',
      w.document.getElementById('latebox').style.cssText);
    resolve();
  }, 600);
}).then(() => {
  console.log('Element picker');
  const dom = new JSDOM(`<!doctype html><html><body>
      <div id="main"><article data-id="42" id="post42"><h2 class="title">Hello</h2></article></div>
    </body></html>`, { url: 'https://danbooru.donmai.us/posts/42', runScripts: 'outside-only', pretendToBeVisual: true });
  const w = dom.window;
  w.__posted = null;
  w.OmniBridge = { postMessage: (text) => { w.__posted = JSON.parse(text); } };
  w.eval(rawString(PICKER_KT, 'private val SCRIPT ='));
  const target = w.document.getElementById('post42');
  target.dispatchEvent(new w.MouseEvent('click', { bubbles: true, cancelable: true }));
  const posted = w.__posted;
  check('picker posted a message', !!posted && posted.type === 'pick');
  if (posted) {
    check('picker reported the site', posted.payload.host === 'danbooru.donmai.us', posted.payload.host);
    check('picker reported the page url', posted.payload.pageUrl.indexOf('/posts/42') > 0);
    check('picker produced a selector that matches the element', (() => {
      try {
        const found = w.document.querySelectorAll(posted.payload.selector);
        return found.length >= 1 && Array.prototype.indexOf.call(found, target) >= 0;
      } catch (e) { return false; }
    })(), posted.payload.selector);
    check('picker extracted the danbooru post id', posted.payload.danbooruPost === '42', posted.payload.danbooruPost);
    check('picker cleaned up its overlay', w.document.getElementById('omni-picker-bar') === null);
  }

  console.log('Long-press context menu');
  {
    const dom = new JSDOM(`<!doctype html><html><body>
        <a id="link" href="https://example.com/page">Read the page</a>
        <img id="pic" src="https://example.com/pic.png" alt="pic">
      </body></html>`, { url: 'https://example.com/', runScripts: 'outside-only', pretendToBeVisual: true });
    const w = dom.window;
    const posted = [];
    w.OmniBridge = { postMessage: (text) => { posted.push(JSON.parse(text)); } };
    w.eval(rawString(CONTEXT_KT, 'val SCRIPT ='));

    w.document.getElementById('link').dispatchEvent(
      new w.MouseEvent('contextmenu', { bubbles: true, cancelable: true })
    );
    const linkMessage = posted.length ? posted[posted.length - 1] : null;
    check('context script reported a long press', !!linkMessage && linkMessage.type === 'context');
    if (linkMessage) {
      check('context script reported the link', linkMessage.payload.href === 'https://example.com/page', linkMessage.payload.href);
      check('context script reported the link text', linkMessage.payload.text === 'Read the page', linkMessage.payload.text);
      check('context script reported it is not an image', linkMessage.payload.isImage === false);
    }

    w.document.getElementById('pic').dispatchEvent(
      new w.MouseEvent('contextmenu', { bubbles: true, cancelable: true })
    );
    const imageMessage = posted.length ? posted[posted.length - 1] : null;
    check('context script reported the image', !!imageMessage && imageMessage.payload.isImage === true);
    if (imageMessage) {
      check('context script reported the image address', imageMessage.payload.src === 'https://example.com/pic.png', imageMessage.payload.src);
    }
  }

  console.log('Element editor');
  {
    const dom = new JSDOM(`<!doctype html><html><body>
        <div id="card"><h2 id="title">Old title</h2><p>Body</p></div>
      </body></html>`, { url: 'https://example.com/', runScripts: 'outside-only', pretendToBeVisual: true });
    const w = dom.window;
    const posted = [];
    w.OmniBridge = { postMessage: (text) => { posted.push(JSON.parse(text)); } };
    w.eval(rawString(EDITOR_KT, 'val SCRIPT ='));

    // 6.0: the frame and handles are native views; the page must stay untouched
    check('editor draws nothing inside the page', w.document.getElementById('__omni_editor_root') === null);
    check('editor announced it is ready', posted.some((m) => m.type === 'editor-ready'));

    const title = w.document.getElementById('title');
    title.dispatchEvent(new w.MouseEvent('click', { bubbles: true, cancelable: true }));
    const selected = posted.filter((m) => m.type === 'editor-select').pop();
    check('editor reported the selected element', !!selected && selected.payload.tag === 'h2');
    if (selected) {
      check('editor produced a working selector', (() => {
        try {
          return w.document.querySelector(selected.payload.selector) === title;
        } catch (e) { return false; }
      })(), selected.payload.selector);
    }

    w.__omniEditorSetText('New title');
    check('editor replaced the text', title.textContent === 'New title', title.textContent);
    w.__omniEditorSetStyle('color', 'rgb(255, 0, 0)');
    check('editor applied a style', title.style.getPropertyValue('color') === 'rgb(255, 0, 0)', title.style.getPropertyValue('color'));
    w.__omniEditorSetStyle('width', '320px');
    check('editor applied a width', title.style.getPropertyValue('width') === '320px', title.style.getPropertyValue('width'));
    w.__omniEditorHide();
    check('editor can hide the element', title.style.getPropertyValue('display') === 'none');

    // 6.0 reporting API used by the native frame
    const rect = JSON.parse(w.__omniEditorRect());
    // jsdom has no layout, so width/height are 0 here; the shape is what matters
    check('editor reports the element rectangle',
      !!rect && rect.tag === 'h2' && rect.selector === '#title' && typeof rect.l === 'number',
      JSON.stringify(rect));
    w.__omniEditorApply(12, 34, 0, 0);
    check('editor applies a native move',
      title.style.getPropertyValue('transform').replace(/\s+/g, '').indexOf('translate(12px,34px)') >= 0,
      title.style.getPropertyValue('transform'));
    w.__omniEditorFinish(12, 34, 220, 90);
    const geometry = posted.filter((m) => m.type === 'editor-geometry').pop();
    check('editor reported the geometry to Kotlin', !!geometry && geometry.payload.tx === 12,
      JSON.stringify(geometry && geometry.payload));
    check('editor kept the resized width', title.style.getPropertyValue('width') === '220px',
      title.style.getPropertyValue('width'));

    w.__omniEditorStop();
    check('editor leaves no node behind', w.document.getElementById('__omni_editor_root') === null);
    check('editor cleared its active flag', w.__omniEditorActive === false);
  }

  // ------------------------------------------- 4.0: bot-check shim and ad guard
  const STEALTH_KT = path.join(ROOT, 'app/src/main/java/com/omni/browser/browser/StealthScript.kt');
  const ADGUARD_KT = path.join(ROOT, 'app/src/main/java/com/omni/browser/browser/AdGuardScript.kt');

  {
    const script = rawString(STEALTH_KT, 'val SCRIPT =');
    const dom = new JSDOM('<!doctype html><html><body><p>hello</p></body></html>', {
      url: 'https://example.com/', runScripts: 'outside-only', pretendToBeVisual: true
    });
    const w = dom.window;
    let threw = null;
    try { w.eval(script); } catch (e) { threw = e; }
    check('stealth shim runs without throwing', threw === null, threw && threw.message);
    check('stealth shim exposes window.chrome', !!w.chrome && typeof w.chrome === 'object');
    check('stealth shim exposes chrome.runtime', !!w.chrome && !!w.chrome.runtime);
    check('stealth shim reports the Chrome vendor', w.navigator.vendor === 'Google Inc.', w.navigator.vendor);
    check('stealth shim hides the webdriver flag', !w.navigator.webdriver);
    check('stealth shim fills navigator.plugins', w.navigator.plugins && w.navigator.plugins.length > 0);
    check('stealth shim fills the UA client hints',
      !!w.navigator.userAgentData && w.navigator.userAgentData.mobile === true && w.navigator.userAgentData.platform === 'Android');
    check('stealth shim sets the once-only flag', w.__omniShim === true);
    let secondThrew = null;
    try { w.eval(script); } catch (e) { secondThrew = e; }
    check('stealth shim is safe to run twice', secondThrew === null, secondThrew && secondThrew.message);
  }

  {
    const script = rawString(ADGUARD_KT, 'val SCRIPT: String =');
    const dom = new JSDOM(
      '<!doctype html><html><body><iframe src="https://popads.net/frame"></iframe>' +
        '<iframe src="https://example.com/embed"></iframe><div id="host"></div></body></html>',
      { url: 'https://example.com/', runScripts: 'outside-only', pretendToBeVisual: true }
    );
    const w = dom.window;
    let threw = null;
    try { w.eval(script); } catch (e) { threw = e; }
    check('ad guard runs without throwing', threw === null, threw && threw.message);
    check('ad guard sets its once-only flag', w.__omniAdGuard === true);
    const frames = w.document.querySelectorAll('iframe');
    check('ad guard removed the known ad iframe', frames.length === 1, frames.length);
    check('ad guard kept the normal iframe',
      frames.length === 1 && String(frames[0].src).indexOf('example.com/embed') >= 0);
    check('ad guard blocks a popunder without a tap', w.open('https://popads.net/x') === null);
  }

  console.log('');
  console.log((failures === 0 ? 'ALL ' + checks + ' CHECKS PASSED' : failures + ' of ' + checks + ' CHECKS FAILED'));
  process.exit(failures === 0 ? 0 : 1);
});
