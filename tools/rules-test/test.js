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
const CONTEXT_KT = path.join(ROOT, 'app/src/main/java/com/omni/browser/browser/ContextScript.kt');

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
  console.log('Long-press: the page menu is suppressed, the app answers once');
  {
    const dom = new JSDOM(`<!doctype html><html><body>
        <a id=\"link\" href=\"https://example.com/page\">Read the page</a>
        <img id=\"pic\" src=\"https://example.com/pic.png\" alt=\"pic\">
        <video id=\"clip\" src=\"blob:clip\"></video>
        <p id=\"plain\">words</p>
      </body></html>`, { url: 'https://example.com/', runScripts: 'outside-only', pretendToBeVisual: true });
    const w = dom.window;
    const posted = [];
    w.OmniBridge = { postMessage: (text) => { posted.push(JSON.parse(text)); } };
    w.eval(rawString(CONTEXT_KT, 'val SCRIPT ='));
    const press = (id) => {
      const event = new w.MouseEvent('contextmenu', { bubbles: true, cancelable: true });
      w.document.getElementById(id).dispatchEvent(event);
      return event.defaultPrevented;
    };
    check('a link keeps the native menu off', press('link') === true);
    check('a picture keeps the native menu off', press('pic') === true);
    check('a video keeps the native menu off', press('clip') === true);
    check('plain text keeps the native menu', press('plain') === false);
    check('the page reports nothing: the app asks for the element itself', posted.length === 0, JSON.stringify(posted));
  }

  console.log('Page zoom (Chrome: the layout width changes)');
  {
    const ZOOM_KT = path.join(ROOT, 'app/src/main/java/com/omni/browser/browser/PageZoom.kt');
    const source = fs.readFileSync(ZOOM_KT, 'utf8');
    const build = (pct, screen) => {
      let script = source.slice(source.indexOf('return """') + 10);
      script = script.slice(0, script.indexOf('""".trimIndent()'));
      return script.replace('$level', String(Math.min(500, Math.max(25, pct))))
        .replace('$screen', String(screen));
    };
    const ORIGINAL = 'width=device-width, initial-scale=1, maximum-scale=1, user-scalable=no';
    const dom = new JSDOM('<!doctype html><html><head><meta name="viewport" content="' + ORIGINAL + '"></head>' +
      '<body style="height:4000px">text</body></html>', {
      url: 'https://example.com/', runScripts: 'outside-only', pretendToBeVisual: true
    });
    const w = dom.window;
    const meta = w.document.querySelector('meta[name="viewport"]');
    w.eval(build(150, 411));
    // base = 1024 CSS px (jsdom's innerWidth): layout 1024/1.5 = 683, initial scale 1.5 × 411 / 1024 = 0.6021
    check('zoom 150 lays the page out in fewer CSS pixels (the width changes)',
      meta.getAttribute('content').indexOf('width=683') >= 0, meta.getAttribute('content'));
    check('zoom 150 sets the initial scale so the page still fills the screen',
      meta.getAttribute('content').indexOf('initial-scale=0.6021') >= 0, meta.getAttribute('content'));
    check('the page keeps its own other viewport settings',
      meta.getAttribute('content').indexOf('user-scalable=no') >= 0, meta.getAttribute('content'));
    check('the page\'s original viewport is kept for 100 %',
      meta.getAttribute('data-omni-orig') === ORIGINAL, meta.getAttribute('data-omni-orig'));
    check('zoom remembers its factor', w.__omniZoom === '1.5', w.__omniZoom);

    w.eval(build(100, 411));
    check('zoom 100 gives the page its own viewport back, exactly',
      meta.getAttribute('content') === ORIGINAL && !meta.hasAttribute('data-omni-orig'), meta.getAttribute('content'));
    check('zoom 100 does not scale the body any more', w.document.body.style.zoom === '', w.document.body.style.zoom);

    const bare = new JSDOM('<!doctype html><html><head></head><body>text</body></html>', {
      url: 'https://example.com/', runScripts: 'outside-only', pretendToBeVisual: true
    });
    bare.window.eval(build(80, 411));
    const made = bare.window.document.querySelector('meta[name="viewport"]');
    check('a page with no viewport gets one while zoomed', made && made.getAttribute('data-omni-added') === '1',
      made && made.getAttribute('content'));
    bare.window.eval(build(100, 411));
    check('and that one is taken away again at 100 %',
      bare.window.document.querySelector('meta[name="viewport"]') === null);
  }

  {
    // 7.5: the scroll guard is gone. A page that moves up by itself (an image
    // finishing above the reader, a gallery re-laying itself out) is left alone;
    // the script never calls scrollTo, so it cannot start a down/up loop.
    console.log('7.5: no script scrolls the page (nhentai / hentaiforce loop)');
    const GUARD_KT = path.join(ROOT, 'app/src/main/java/com/omni/browser/browser/PageGuard.kt');
    const dom = new JSDOM('<!doctype html><html><body><p>chapter</p></body></html>', {
      url: 'https://nhentai.example/g/1/',
      runScripts: 'outside-only',
      pretendToBeVisual: true
    });
    const w = dom.window;
    w.eval(rawString(GUARD_KT, 'val SCRIPT: String ='));
    let y = 2400;
    Object.defineProperty(w, 'pageYOffset', { configurable: true, get: () => y });
    Object.defineProperty(w, 'scrollY', { configurable: true, get: () => y });
    const scrolled = [];
    w.scrollTo = (opts) => {
      const top = typeof opts === 'number' ? opts : (opts && opts.top) || 0;
      scrolled.push(top);
      y = top;
    };
    const fire = () => w.dispatchEvent(new w.Event('scroll'));
    fire();
    y = 1400;
    fire();                        // the page moved up by itself
    check('an upward move by the page is not "corrected" by the script',
      scrolled.length === 0 && y === 1400, JSON.stringify(scrolled) + ' y=' + y);
    for (let step = 0; step < 6; step++) {  // down, up, down, up ... the loop
      y += 900; fire();
      y -= 700; fire();
    }
    check('repeated down/up moves never trigger a scroll call',
      scrolled.length === 0, JSON.stringify(scrolled));
    check('the page keeps the position it was moved to', y === 1400 + 6 * 200, y);
  }

  console.log('Pinned tab keep-alive');
  {
    const KEEP_KT = path.join(ROOT, 'app/src/main/java/com/omni/browser/browser/KeepAliveScript.kt');
    const dom = new JSDOM('<!doctype html><html><body><div id="tick">0</div></body></html>', {
      url: 'https://arena.example/', runScripts: 'outside-only', pretendToBeVisual: true
    });
    const w = dom.window;
    let threw = null;
    try { w.eval(rawString(KEEP_KT, 'val SCRIPT: String =')); } catch (e) { threw = e; }
    check('keep-alive runs without throwing', threw === null, threw && threw.message);
    check('keep-alive hides that the page is hidden', w.document.hidden === false, w.document.hidden);
    check('keep-alive reports the page as visible',
      w.document.visibilityState === 'visible', w.document.visibilityState);
    check('keep-alive sets its once-only flag', w.__omniKeepAlive === true);

    check('keep-alive shims requestAnimationFrame onto a timer',
      String(w.requestAnimationFrame).indexOf('setTimeout') >= 0);
    check('keep-alive still hands out animation ids', w.requestAnimationFrame(function () {}) > 0);
    check('keep-alive swallows the visibilitychange event', (() => {
      let seen = false;
      const handler = () => { seen = true; };
      w.document.addEventListener('visibilitychange', handler);
      w.document.dispatchEvent(new w.Event('visibilitychange'));
      w.document.removeEventListener('visibilitychange', handler);
      return seen === false;
    })());
  }

  console.log('7.1: page guard (skip links, stray overlay, scroll jumps)');
  {
    const GUARD_KT = path.join(ROOT, 'app/src/main/java/com/omni/browser/browser/PageGuard.kt');
    const html =
      '<!doctype html><html><body>' +
      '<a class="skip-link screen-reader-text" href="#content">Skip to content</a>' +
      '<div class="page">Reading the novel</div>' +
      '<div id="__omni_editor_root"><div class="handle"></div></div>' +
      '<div data-omni-preview="1" style="outline:3px solid #fcee0a">picked</div>' +
      '<div id="keep" style="color:red">keep me</div>' +
      '</body></html>';
    const dom = new JSDOM(html, {
      url: 'https://wtr-lab.example/en/novel/1/chapter-1',
      runScripts: 'outside-only',
      pretendToBeVisual: true
    });
    const w = dom.window;
    let threw = null;
    try { w.eval(rawString(GUARD_KT, 'val SCRIPT: String =')); } catch (e) { threw = e; }
    check('page guard runs without throwing', threw === null, threw && threw.message);

    const skip = w.document.querySelector('.skip-link');
    check('page guard hides the \"Skip to content\" link',
      skip !== null && skip.style.visibility === 'hidden', skip && skip.style.visibility);
    check('page guard does not take the skip link out of the layout (no display:none)',
      skip !== null && skip.style.display !== 'none', skip && skip.style.display);
    check('page guard takes the skip link out of the tab order',
      skip.getAttribute('tabindex') === '-1' && skip.getAttribute('aria-hidden') === 'true');
    check('page guard removed the old editor overlay',
      w.document.getElementById('__omni_editor_root') === null);
    check('page guard removed the preview mark of a rule',
      w.document.querySelector('[data-omni-preview]') === null);
    check('page guard dropped the accent-coloured outline',
      (w.document.querySelector('[data-omni-preview]') === null));
    check('page guard kept the page itself', w.document.getElementById('keep') !== null);
    check('page guard added its stylesheet',
      w.document.getElementById('__omni_guard_css') !== null);

    // 7.5: a teleport to the top without a finger is no longer undone by the script
    let y = 900;
    Object.defineProperty(w, 'pageYOffset', { configurable: true, get: () => y });
    Object.defineProperty(w, 'scrollY', { configurable: true, get: () => y });
    const scrolled = [];
    w.scrollTo = (opts) => {
      const top = typeof opts === 'number' ? opts : (opts && opts.top) || 0;
      scrolled.push(top);
      y = top;
    };
    const fire = () => w.dispatchEvent(new w.Event('scroll'));
    fire();
    y = 0;
    fire();
    check('page guard never scrolls the page itself', scrolled.length === 0, JSON.stringify(scrolled));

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
    // 8.0: a tapped link into the pop-under chain is stopped on the page itself
    const popLink = w.document.createElement('a');
    popLink.href = 'https://www.hornystudents.com/?track=309513&click_id=pop20261223.6b2c3daf97cf33.27052708';
    popLink.textContent = 'enter';
    w.document.body.appendChild(popLink);
    let popDefault = true;
    popLink.addEventListener('click', (e) => { popDefault = e.defaultPrevented; }, false);
    popLink.dispatchEvent(new w.MouseEvent('click', { bubbles: true, cancelable: true }));
    check('ad guard stops a tap on a pop-under link (click_id=pop)', popDefault === true, String(popDefault));
  }

  console.log('7.4: Chrome zoom ladder');
  {
    const ZOOM_KT = path.join(ROOT, 'app/src/main/java/com/omni/browser/browser/PageZoom.kt');
    const source = fs.readFileSync(ZOOM_KT, 'utf8');
    const ladder = source.slice(source.indexOf('val LEVELS'), source.indexOf(')', source.indexOf('val LEVELS')));
    const levels = (ladder.match(/\d+/g) || []).map(Number);
    check('the ladder is Chrome’s own', levels.join(',') ===
      '25,33,40,50,67,75,80,90,100,110,125,150,175,200,250,300,400,500', levels.join(','));
    check('the ladder always climbs', levels.every((v, i) => i === 0 || v > levels[i - 1]));
    check('zoomIn moves 100 → 110', levels[levels.indexOf(100) + 1] === 110);
    check('zoomOut moves 100 → 90', levels[levels.indexOf(100) - 1] === 90);
  }

  // ------------------------------------------------------------------ 9.0
  const LONGPRESS_KT = path.join(ROOT, 'app/src/main/java/com/omni/browser/browser/LongPressScript.kt');
  const CAPS_KT = path.join(ROOT, 'app/src/main/java/com/omni/browser/browser/CapitalizeScript.kt');
  console.log('9.0: a long press names the element under the finger');
  {
    const body = rawString(LONGPRESS_KT, 'fun build(');
    const script = (x, y) => body.replace('$x', String(x)).replace('$y', String(y));
    const dom = new JSDOM(
      '<!doctype html><html><head><title>Results page</title></head><body>' +
        '<main><article><a id="card" href="/watch?v=abc"><img id="pic" alt="A title" src="https://i.example/thumb.jpg"></a></article>' +
        '<p id="plain">words</p><video id="clip" src="blob:clip" aria-label="Lecture 3"></video></main>' +
        '</body></html>',
      { url: 'https://www.example.com/results?q=1', runScripts: 'outside-only', pretendToBeVisual: true }
    );
    const w = dom.window;
    const el = (id) => w.document.getElementById(id);
    const stacks = {
      '50,60': () => [el('pic'), el('card'), w.document.querySelector('article'), w.document.querySelector('main'), w.document.body, w.document.documentElement],
      '5,5': () => [el('plain'), w.document.querySelector('main'), w.document.body, w.document.documentElement],
      '9,9': () => [el('clip'), w.document.querySelector('main'), w.document.body, w.document.documentElement],
    };
    w.document.elementsFromPoint = (x, y) => (stacks[x + ',' + y] ? stacks[x + ',' + y]() : []);
    const run = (x, y) => JSON.parse(w.eval(script(x, y)));

    const onImageInLink = run(50, 60);
    check('a picture inside a link reports the link address',
      onImageInLink.href === 'https://www.example.com/watch?v=abc', onImageInLink.href);
    check('the link text falls back to the picture alt text',
      onImageInLink.text === 'A title', onImageInLink.text);
    check('the picture address is still reported (for its own rows)',
      onImageInLink.src === 'https://i.example/thumb.jpg' && onImageInLink.isImage === true, onImageInLink.src);

    const onText = run(5, 5);
    check('plain page text reports no link and no picture', onText.href === undefined && onText.src === undefined);
    check('the page address and title are always reported',
      onText.pageUrl === 'https://www.example.com/results?q=1' && onText.pageTitle === 'Results page', onText.pageUrl);

    const onVideo = run(9, 9);
    check('a video reports its source and its title',
      onVideo.video === 'blob:clip' && onVideo.videoTitle === 'Lecture 3', JSON.stringify(onVideo));

    const outside = run(999, 999);
    check('a press outside the page still reports the page', outside.pageUrl === 'https://www.example.com/results?q=1');
  }

  console.log('9.0: every word starts with a capital, and the page text is untouched');
  {
    const enable = rawString(CAPS_KT, 'fun enable()').replace('$STYLE_ID', 'omni-capitalize-style').replace(/\$STYLE_ID/g, 'omni-capitalize-style').replace(/\$CLASS/g, 'omni-capitalize');
    const disable = rawString(CAPS_KT, 'fun disable()').replace(/\$STYLE_ID/g, 'omni-capitalize-style').replace(/\$CLASS/g, 'omni-capitalize');
    const cssSource = fs.readFileSync(CAPS_KT, 'utf8');
    const cssBlock = cssSource.slice(cssSource.indexOf('private const val CSS ='), cssSource.indexOf('\n\n', cssSource.indexOf('private const val CSS =')));
    const cssPieces = [...cssBlock.matchAll(/"([^"]*)"/g)].map((m) => m[1]).join('').replace(/\$CLASS/g, 'omni-capitalize');
    check('the rule capitalises with text-transform and keeps code as written',
      cssPieces.indexOf('text-transform:capitalize !important') > 0 && cssPieces.indexOf(':not(code)') > 0, cssPieces);

    const dom = new JSDOM(
      '<!doctype html><html><head></head><body><p id="text">the quick brown fox</p><code id="code">let x = 1</code></body></html>',
      { url: 'https://example.com/', runScripts: 'outside-only', pretendToBeVisual: true }
    );
    const w = dom.window;
    w.eval(enable.replace('"$CSS"', JSON.stringify(cssPieces)).replace('"' + cssPieces + '"', JSON.stringify(cssPieces)));
    const styles = () => w.document.querySelectorAll('#omni-capitalize-style');
    check('turning it on adds one style sheet', styles().length === 1, styles().length);
    check('turning it on marks the page', w.document.documentElement.classList.contains('omni-capitalize'));
    check('the style sheet holds the capitalise rule', (styles()[0].textContent || '').indexOf('text-transform:capitalize') >= 0);
    check('the page text itself is not changed', w.document.getElementById('text').textContent === 'the quick brown fox');
    w.eval(enable.replace('"$CSS"', JSON.stringify(cssPieces)).replace('"' + cssPieces + '"', JSON.stringify(cssPieces)));
    check('turning it on twice still leaves one style sheet', styles().length === 1, styles().length);
    w.eval(disable);
    check('turning it off empties the rule', (styles()[0].textContent || '') === '');
    check('turning it off unmarks the page', !w.document.documentElement.classList.contains('omni-capitalize'));
  }

  return new Promise((resolve) => {
    console.log('7.2: focus guard (the square on the logo)');
    const GUARD_KT = path.join(ROOT, 'app/src/main/java/com/omni/browser/browser/PageGuard.kt');
    const dom = new JSDOM(
      '<!doctype html><html><body>' +
        '<a id="logo" href="/"><img alt="home"></a>' +
        '<input id="field" type="text">' +
        '<a class="skip-link" href="#main">Skip to content</a>' +
        '</body></html>',
      { url: 'https://example.com/', runScripts: 'outside-only', pretendToBeVisual: true }
    );
    const w = dom.window;
    let threw = null;
    try { w.eval(rawString(GUARD_KT, 'val SCRIPT: String =')); } catch (e) { threw = e; }
    check('focus guard runs without throwing', threw === null, threw && threw.message);

    const logo = w.document.getElementById('logo');
    logo.focus();
    logo.dispatchEvent(new w.Event('click', { bubbles: true }));
    setTimeout(() => {
      check('a tapped logo link does not keep focus',
        w.document.activeElement !== logo, w.document.activeElement && w.document.activeElement.id);

      const field = w.document.getElementById('field');
      field.focus();
      field.dispatchEvent(new w.Event('click', { bubbles: true }));
      setTimeout(() => {
        check('a text field keeps its focus', w.document.activeElement === field,
          w.document.activeElement && w.document.activeElement.id);
        const skip = w.document.querySelector('.skip-link');
        skip.focus();
        setTimeout(() => {
          check('a focused skip link is hidden outright (without moving the layout)',
            skip.style.visibility === 'hidden' && skip.style.display !== 'none' && w.document.activeElement !== skip,
            skip.style.display + ' / ' + (w.document.activeElement && w.document.activeElement.tagName));
          resolve();
        }, 90);
      }, 90);
    }, 90);
  }).then(() => new Promise((resolve) => {
    // 7.6: the recorder reports a jump that no finger caused, names the DOM change
    // made just before it, and stays silent for a jump the reader made with a touch.
    console.log('7.6: scroll jump recorder');
    const JUMP_KT = path.join(ROOT, 'app/src/main/java/com/omni/browser/browser/PageGuard.kt');
    const dom = new JSDOM(
      '<!doctype html><html><body><div id="top"><div class="img" id="a">x</div></div><div id="rest"></div></body></html>',
      { url: 'https://nhentai.example/g/1/', runScripts: 'outside-only', pretendToBeVisual: true }
    );
    const w = dom.window;
    const sent = [];
    w.OmniBridge = { postMessage: (text) => sent.push(text) };
    const scrolled = [];
    w.scrollTo = () => scrolled.push(1);
    let y = 0;
    Object.defineProperty(w, 'pageYOffset', { configurable: true, get: () => y });
    Object.defineProperty(w, 'scrollY', { configurable: true, get: () => y });
    w.eval(rawString(JUMP_KT, 'val SCRIPT: String ='));
    const RELEASE_FOCUS_SRC = rawString(JUMP_KT, 'val RELEASE_FOCUS: String =');
    const fire = () => w.dispatchEvent(new w.Event('scroll'));
    y = 2400; fire();                                   // the reader moves down
    setTimeout(() => {
      w.document.getElementById('a').remove();          // the page changes above the reader
      setTimeout(() => {
        y = 1400; fire();                               // the page moves up with no finger
        setTimeout(() => {
          check('a jump with no finger is reported to the app', sent.length === 1, sent.length);
          const msg = sent.length ? JSON.parse(sent[0]) : {};
          check('the report is a scroll-jump', msg.type === 'scroll-jump', msg.type);
          check('the report names the DOM change just before the jump',
            (msg.notes || []).some((n) => n.k === 'nodes' && n.d.indexOf('div#top') === 0 && n.d.indexOf('-1') >= 0),
            JSON.stringify(msg.notes));
          check('the recorder never scrolls the page', scrolled.length === 0, scrolled.length);
          y = 2000; fire();                               // the reader moves down again
          w.dispatchEvent(new w.Event('touchstart'));     // and a finger is on the screen
          y = 1200; fire();
          setTimeout(() => {
            check('a jump made with a finger on the screen is reported too', sent.length === 2, sent.length);
            const touched = sent.length === 2 ? JSON.parse(sent[1]) : {};
            check('and it is flagged as touch-driven', touched.touched === true, touched.touched);
            // 7.7: releasing the page's focus leaves nothing for a focus restore to scroll to
            const top = w.document.createElement('a');
            top.href = '#top';
            top.textContent = 'logo';
            w.document.body.insertBefore(top, w.document.body.firstChild);
            top.focus();
            check('the logo has focus before the WebView loses it', w.document.activeElement === top);
            w.eval(RELEASE_FOCUS_SRC);
            check('releasing focus leaves no element focused', w.document.activeElement === w.document.body,
              w.document.activeElement && w.document.activeElement.tagName);
            resolve();
          }, 30);
        }, 30);
      }, 30);
    }, 30);
  })).then(() => {
  // 7.8: focus on an element above the reader is taken without the scroll
  return new Promise((resolve) => {
    console.log('7.8: focus does not jump the page');
    const JUMP_KT = path.join(ROOT, 'app/src/main/java/com/omni/browser/browser/PageGuard.kt');
    const dom = new JSDOM(
      '<!doctype html><html><body><a id="brand" href="/">logo</a><a id="thumb" href="/g/1/">read</a></body></html>',
      { url: 'https://nhentai.example/g/1/', runScripts: 'outside-only', pretendToBeVisual: true }
    );
    const w = dom.window;
    // a stand-in for the browser's own focus(): records the options it was given
    const seen = [];
    w.HTMLElement.prototype.focus = function (options) { seen.push(options); };
    const brand = w.document.getElementById('brand');
    const thumb = w.document.getElementById('thumb');
    brand.getBoundingClientRect = () => ({ top: -4040, bottom: -3980, height: 60 });  // the logo, far above the reader
    thumb.getBoundingClientRect = () => ({ top: 300, bottom: 340, height: 40 });       // a link on screen
    w.eval(rawString(JUMP_KT, 'val SCRIPT: String ='));
    brand.focus();
    check('focus on the logo, above the reader, is taken without a scroll',
      seen.length === 1 && seen[0] && seen[0].preventScroll === true, JSON.stringify(seen[0]));
    thumb.focus();
    check('focus on a link on screen keeps the browser\'s own behaviour',
      seen.length === 2 && seen[1] === undefined, JSON.stringify(seen[1]));
    brand.focus({ preventScroll: false });
    check('the logo above the reader is held even when a caller asks for a scroll',
      seen.length === 3 && seen[2].preventScroll === true, JSON.stringify(seen[2]));
    resolve();
  });
}).then(() => {
  // 7.9: a focus that moves the reader up is put back, whoever made it
  return new Promise((resolve) => {
    console.log('7.9: a focus that moves the reader up is put back');
    const JUMP_KT = path.join(ROOT, 'app/src/main/java/com/omni/browser/browser/PageGuard.kt');
    const dom = new JSDOM(
      '<!doctype html><html><body><a id="brand" href="/">logo</a><a id="thumb" href="/g/1/">read</a></body></html>',
      { url: 'https://hentaiforce.example/g/1/', runScripts: 'outside-only', pretendToBeVisual: true }
    );
    const w = dom.window;
    let y = 0;
    const scrolls = [];
    Object.defineProperty(w, 'pageYOffset', { configurable: true, get: () => y });
    Object.defineProperty(w, 'scrollY', { configurable: true, get: () => y });
    w.scrollTo = (x, top) => { scrolls.push(top); y = top; };
    const brand = w.document.getElementById('brand');
    const thumb = w.document.getElementById('thumb');
    // the logo sits at document top (0..60); the link is far down the page
    const rectAt = (docTop, height) => () => ({ top: docTop - y, bottom: docTop - y + height, height });
    brand.getBoundingClientRect = rectAt(0, 60);
    thumb.getBoundingClientRect = rectAt(2000, 40);
    w.eval(rawString(JUMP_KT, 'val SCRIPT: String ='));
    const fire = () => w.dispatchEvent(new w.Event('scroll'));
    const focusin = (el) => el.dispatchEvent(new w.FocusEvent('focusin', { bubbles: true }));

    y = 2100; fire();                                   // the reader is at 2100
    y = 0; focusin(brand);                              // the logo takes focus and the page jumps up
    check('a focus on the logo puts the reader back where it was', y === 2100 && scrolls.length === 1, y);

    y = 2100; fire();
    y = 2000; focusin(brand);                           // a 100 px move is small: not a jump
    check('a move of under 150 px is left alone', y === 2000 && scrolls.length === 1, JSON.stringify(scrolls));
    y = 2100; fire();

    y = 2100; fire();
    thumb.getBoundingClientRect = rectAt(2100 + 300, 40);   // a link on screen takes focus
    focusin(thumb);
    check('a focus on screen leaves the reader alone', y === 2100 && scrolls.length === 1, y);

    y = 2100; fire();
    brand.getBoundingClientRect = rectAt(0, 60);
    brand.dispatchEvent(new w.Event('touchstart', { bubbles: true }));   // the finger is on the logo itself
    y = 0; focusin(brand);
    check('a finger on the focused element is not overruled', y === 0 && scrolls.length === 1, y);
    resolve();
  });
}).then(() => {
  // 7.10: keep the reader's place, and lock it
  return new Promise((resolve) => {
    console.log('7.10: the reader keeps its place, and can be locked');
    const MEM_KT = path.join(ROOT, 'app/src/main/java/com/omni/browser/browser/ScrollMemory.kt');
    const dom = new JSDOM('<!doctype html><html><body><p>reader</p></body></html>', {
      url: 'https://hentaiforce.example/g/1/', runScripts: 'outside-only', pretendToBeVisual: true
    });
    const w = dom.window;
    const sent = [];
    w.OmniBridge = { postMessage: (text) => sent.push(JSON.parse(text)) };
    let y = 0;
    let maxY = 500;                                     // the page is short until its content loads
    Object.defineProperty(w, 'pageYOffset', { configurable: true, get: () => y });
    Object.defineProperty(w, 'scrollY', { configurable: true, get: () => y });
    const scrollCalls = [];
    w.scrollTo = (opts) => {
      const top = typeof opts === 'number' ? opts : opts.top;
      scrollCalls.push(top);
      y = Math.max(0, Math.min(top, maxY));
    };
    w.eval(rawString(MEM_KT, 'val SCRIPT: String ='));
    const fire = () => w.dispatchEvent(new w.Event('scroll'));
    const saved = () => sent.filter((m) => m.type === 'scroll-memory');
    const wait = (ms) => new Promise((r) => setTimeout(r, ms));

    (async () => {
      // 1. the reader's place is reported (throttled)
      y = 1234; fire();
      await wait(700);
      check('the page reports its scroll position over the bridge',
        saved().length === 1 && saved()[0].y === 1234, JSON.stringify(saved()));

      // 2. putting back waits for the content: the short page clamps, and nothing early is saved
      const before = saved().length;
      w.__omniScrollRestore(3000);
      await wait(300);                                  // clamped at 500, still trying
      const early = saved().slice(before).filter((m) => m.y < 3000);
      check('a place is not saved while it is being put back', early.length === 0, JSON.stringify(early));
      maxY = 5000;                                      // the content has loaded
      await wait(400);
      check('the reader is put back to the saved place once the content is there', y === 3000, y);
      check('and the finished place is reported', saved().slice(before).some((m) => m.y === 3000),
        JSON.stringify(saved().slice(before)));

      // 3. the reader touching the page stops the put-back at once
      maxY = 50; y = 100;
      const calls = scrollCalls.length;
      w.__omniScrollRestore(7000);                      // clamped to 50, not there yet
      w.dispatchEvent(new w.Event('touchstart'));
      await wait(600);
      check('a touch stops the put-back: no further attempts', scrollCalls.length === calls + 1, scrollCalls.length - calls);
      maxY = 9000;
      await wait(300);
      check('and the page is left where the reader put it', y === 50, y);

      resolve();
    })();
  });
}).then(() => {
  // 7.11: Screen Lock Focus (30.6) keeps the page still unless the reader moved it
  return (async () => {
    console.log('7.11: Screen Lock Focus keeps the page still unless the reader moved it');
    const LOCK_KT = path.join(ROOT, 'app/src/main/java/com/omni/browser/browser/ScreenLock.kt');
    const wait = (ms) => new Promise((r) => setTimeout(r, ms));
    const make = (url) => {
      const dom = new JSDOM('<!doctype html><html><body><p>reader</p></body></html>', {
        url, runScripts: 'outside-only', pretendToBeVisual: true
      });
      const w = dom.window;
      const st = { y: 2000, calls: [] };
      Object.defineProperty(w, 'pageYOffset', { configurable: true, get: () => st.y });
      Object.defineProperty(w, 'scrollY', { configurable: true, get: () => st.y });
      w.scrollTo = (opts) => {
        const top = typeof opts === 'number' ? opts : opts.top;
        st.calls.push(top);
        st.y = Math.max(0, top);
      };
      w.eval(rawString(LOCK_KT, 'val SCRIPT: String ='));
      w.fire = () => w.dispatchEvent(new w.Event('scroll'));
      w.touch = (type, count) => {
        const ev = new w.Event(type, { bubbles: true });
        Object.defineProperty(ev, 'touches', { value: { length: count, 0: { clientY: 0 } } });
        w.dispatchEvent(ev);
      };
      return { w, st };
    };

    {
      const { w, st } = make('https://site.example/read');
      w.fire();                                          // the first scroll event sets the height
      st.y = 1200; w.fire();                             // an upward jump nobody made
      check('a page moved by nobody is put back where the reader left it', st.y === 2000, st.y);
      st.y = 2100; w.fire();
      check('a move nobody made in the other direction is put back too', st.y === 2000, st.y);
    }
    {
      const { w, st } = make('https://site.example/finger');
      w.fire();
      w.touch('touchstart', 1);
      st.y = 1500; w.fire();
      check('a finger on the page can scroll it', st.y === 1500, st.y);
      w.touch('touchend', 0);
      await wait(400);
      st.y = 1400; w.fire();
      check('after the finger lifts, a move with no input is put back', st.y === 1500, st.y);
    }
    {
      const { w, st } = make('https://site.example/pinch');
      w.fire();
      w.touch('touchstart', 2);
      st.y = 1200; w.fire();
      check('a two-finger pinch does not move the page', st.y === 2000, st.y);
      w.touch('touchend', 0);
    }
    {
      // 33.0: a page zoomed in by a pinch stays put after the fingers lift
      const { w, st } = make('https://site.example/zoomed');
      w.fire();
      w.__omniScreenLockZoom(true);
      w.touch('touchstart', 1);
      st.y = 1500; w.fire();
      check('while zoomed in, a finger can still pan the view', st.y === 1500, st.y);
      w.touch('touchend', 0);
      await wait(400);
      st.y = 1400; w.fire();
      check('after the fingers lift, a zoomed-in page stays put', st.y === 1500, st.y);
      w.__omniScreenLockZoom(false);
      w.touch('touchstart', 1);
      st.y = 1300; w.fire();
      check('a page zoomed back to its opening scale scrolls as before', st.y === 1300, st.y);
      w.touch('touchend', 0);
    }
    {
      // 34.0: a fast drag down keeps going down after the lift; a move back up is put back
      const { w, st } = make('https://site.example/fling');
      const moveFinger = (win, y) => {
        const ev = new win.Event('touchmove', { bubbles: true });
        Object.defineProperty(ev, 'touches', { value: { length: 1, 0: { clientY: y } } });
        win.dispatchEvent(ev);
      };
      w.fire();
      w.touch('touchstart', 1);
      let fy = 900;
      moveFinger(w, fy);
      for (let i = 0; i < 6; i++) {
        await wait(16);
        fy -= 100; moveFinger(w, fy);
        st.y += 100; w.fire();
      }
      const dragged = st.y;
      // the finger rests for a frame before it lifts: the last sample has no speed
      await wait(16);
      moveFinger(w, fy);
      w.touch('touchend', 0);
      for (let i = 0; i < 40; i++) {
        await wait(16);
        st.y += 8; w.fire();
      }
      check('momentum after a fast drag down keeps going down', st.y === dragged + 320, st.y - dragged);
      st.y -= 60; w.fire();
      check('a move back up during momentum is put back', st.y === dragged + 320, st.y - dragged);
    }
    {
      // 34.0: a zoomed-in page gets no momentum after the lift
      const { w, st } = make('https://site.example/zoomed-lift');
      w.fire();
      w.__omniScreenLockZoom(true);
      w.touch('touchstart', 1);
      st.y = 2200; w.fire();
      w.touch('touchend', 0);
      await wait(16);
      st.y = 2300; w.fire();
      check('a zoomed page gets no momentum after the lift', st.y === 2200, st.y);
      w.__omniScreenLockZoom(false);
    }
    {
      const { w, st } = make('https://site.example/key');
      w.fire();
      w.dispatchEvent(new w.Event('keydown'));
      st.y = 1800; w.fire();
      check('a key press may scroll the page', st.y === 1800, st.y);
      await wait(800);
      st.y = 1600; w.fire();
      check('a move long after the key press is put back', st.y === 1800, st.y);
    }
    {
      const { w, st } = make('https://site.example/allowed');
      w.fire();
      w.__omniAllowScroll(500);
      st.y = 700; w.fire();
      check('a page move the app asked for is allowed', st.y === 700, st.y);
      await wait(700);
      st.y = 1500; w.fire();
      check('the allowance ends with its time', st.y === 700, st.y);
    }
    {
      const { w, st } = make('https://site.example/off');
      w.__omniScreenLockOn = false;
      w.fire();
      st.y = 1100; w.fire();
      check('with Screen Lock Focus turned off the page moves as before', st.y === 1100, st.y);
    }
    {
      const { w, st } = make('https://site.example/tapped');
      w.fire();
      w.document.body.addEventListener('click', () => {});
      w.document.body.dispatchEvent(new w.MouseEvent('click', { bubbles: true }));
      st.y = 300; w.fire();
      check('a tap on the page may move it to where the link goes', st.y === 300, st.y);
    }
  })();
}).then(() => {
  // 8.0: a page that rewrites its viewport while zoomed is zoomed again
  return (async () => {
    console.log('8.0: a page that rewrites its viewport is zoomed again');
    const src = fs.readFileSync(path.join(ROOT, 'app/src/main/java/com/omni/browser/browser/PageZoom.kt'), 'utf8');
    let script = src.slice(src.indexOf('return """') + 10);
    script = script.slice(0, script.indexOf('""".trimIndent()'));
    script = script.replace('$level', '150').replace('$screen', '411');
    const dom = new JSDOM('<!doctype html><html><head><meta name="viewport" content="width=device-width, initial-scale=1"></head>' +
      '<body>x</body></html>', { url: 'https://example.com/', runScripts: 'outside-only', pretendToBeVisual: true });
    const w = dom.window;
    w.eval(script);
    const meta = w.document.querySelector('meta[name="viewport"]');
    const first = meta.getAttribute('content');
    check('the first zoom is applied', first.indexOf('initial-scale=0.6021') >= 0, first);
    meta.setAttribute('content', 'width=device-width, initial-scale=1, user-scalable=no');
    await new Promise((resolve) => setTimeout(resolve, 20));
    check('a page that rewrites its viewport while zoomed is zoomed again',
      meta.getAttribute('content').indexOf('initial-scale=0.6021') >= 0, meta.getAttribute('content'));
    check('the page\'s new viewport is the one kept for 100 %',
      meta.getAttribute('data-omni-orig') === 'width=device-width, initial-scale=1, user-scalable=no',
      meta.getAttribute('data-omni-orig'));
  })();
}).then(() => {
  // 11.0: infinite feeds are read in pages of 10, and a new page starts at the top
  return (async () => {
    const FEED_KT = path.join(ROOT, 'app/src/main/java/com/omni/browser/browser/FeedPager.kt');
    const feedScript = rawString(FEED_KT, 'val SCRIPT: String =') + ';window.__omniFeedPager.set(true);';
    const articleHtml = (ids) => ids.map((i) =>
      '<article class="post" id="p' + i + '">Post number ' + i + ' with enough words to read as a real feed item</article>').join('');
    const pageWith = (inner, url) => new JSDOM('<!doctype html><html><body><main><div id="feed">' + inner +
      '</div></main></body></html>', { url: url || 'https://feed.example/', runScripts: 'outside-only', pretendToBeVisual: true });
    const range = (from, to) => Array.from({ length: to - from + 1 }, (_, k) => from + k);
    const visibleIds = (w) => Array.from(w.document.querySelectorAll('#feed > article'))
      .filter((a) => !a.classList.contains('omni-feed-hidden')).map((a) => a.id);
    const bar = (w) => w.document.getElementById('omni-feed-pager');
    const press = (w, action) => {
      const button = bar(w).querySelector('button[data-page="' + action + '"]');
      button.click();
    };

    console.log('11.0: an infinite feed shows 10 items a page (Have A Page), with page numbers');
    {
      const dom = pageWith(articleHtml(range(0, 54)));
      const w = dom.window;
      w.scrollTo = () => {};
      w.eval(feedScript);
      check('the first page shows 10 of 55 items', visibleIds(w).length === 10, visibleIds(w).length);
      check('the first page shows items 0 to 9', visibleIds(w)[0] === 'p0' && visibleIds(w)[9] === 'p9');
      check('the page bar is drawn after the last shown item',
        !!bar(w) && bar(w).previousElementSibling && bar(w).previousElementSibling.id === 'p9');
      check('the bar counts the pages (1, 2, 3)',
        !!bar(w).querySelector('button[data-page="3"]') && !!bar(w).querySelector('button[data-page="2"]'));
      check('the bar says which page and items are shown', bar(w).textContent.indexOf('Page 1 \u00B7 items 1\u201310') >= 0,
        bar(w).textContent);
      press(w, '2');
      check('page 2 shows items 10 to 19', visibleIds(w).length === 10 && visibleIds(w)[0] === 'p10' &&
        visibleIds(w)[9] === 'p19', visibleIds(w).join(','));
      check('page 2 is marked as the current page', bar(w).querySelector('button[aria-current="page"]').textContent === '2');
      press(w, 'next');
      check('next goes to page 3 (items 20 to 29)', visibleIds(w).length === 10 && visibleIds(w)[0] === 'p20',
        visibleIds(w).join(','));
      press(w, 'prev');
      check('previous goes back to page 2', visibleIds(w)[0] === 'p10');
      check('items outside the page are hidden, not removed',
        w.document.querySelectorAll('#feed > article').length === 55);
    }

    console.log('11.0: the number box jumps to a page typed in it');
    {
      const dom = pageWith(articleHtml(range(0, 54)));
      const w = dom.window;
      w.scrollTo = () => {};
      w.eval(feedScript);
      const form = bar(w).querySelector('form.omni-feed-jump');
      const input = form.querySelector('input');
      input.value = '4';
      form.dispatchEvent(new w.Event('submit', { cancelable: true, bubbles: true }));
      check('typing 4 and pressing Go shows page 4 (items 30 to 39)', visibleIds(w)[0] === 'p30' && visibleIds(w).length === 10,
        visibleIds(w).join(','));
      check('the number box is emptied after a jump', input.value === '');
    }

    console.log('11.0: a reload or a back step brings the reader back to the same page');
    {
      const dom = pageWith(articleHtml(range(0, 54)), 'https://feed.example/reload');
      const w = dom.window;
      w.scrollTo = () => {};
      w.eval(feedScript);
      press(w, '3');
      check('page 3 is shown before the reload', visibleIds(w)[0] === 'p20');
      w.performance.getEntriesByType = () => [{ type: 'reload' }];
      w.__omniFeedPager.set(false);
      w.__omniFeedPager.set(true);
      check('after a reload the reader is on page 3 again', visibleIds(w)[0] === 'p20', visibleIds(w).join(','));
      w.performance.getEntriesByType = () => [{ type: 'navigate' }];
      w.__omniFeedPager.set(false);
      w.__omniFeedPager.set(true);
      check('a fresh visit starts at the first page', visibleIds(w)[0] === 'p0', visibleIds(w).join(','));
    }

    console.log('11.0: a feed of 10 or fewer items has no page bar');
    {
      const dom = pageWith(articleHtml(range(0, 9)));
      const w = dom.window;
      w.eval(feedScript);
      check('10 items: no bar, all shown', !bar(w) && visibleIds(w).length === 10);
    }

    console.log('11.0: a Reddit-style feed (known post elements) is paged too');
    {
      const posts = range(0, 24).map((i) => '<shreddit-post id="r' + i + '">' +
        'A reddit post number ' + i + ' with a title and some words in it</shreddit-post>').join('');
      const dom = new JSDOM('<!doctype html><html><body><main><shreddit-feed>' + posts +
        '</shreddit-feed></main></body></html>', { url: 'https://www.reddit.example/r/x/', runScripts: 'outside-only', pretendToBeVisual: true });
      const w = dom.window;
      w.scrollTo = () => {};
      w.eval(feedScript);
      const shown = Array.from(w.document.querySelectorAll('shreddit-post'))
        .filter((p) => !p.classList.contains('omni-feed-hidden'));
      check('a Reddit feed shows 10 of 25 posts', shown.length === 10, shown.length);
      check('the bar is there for the 3 pages', !!bar(w) && !!bar(w).querySelector('button[data-page="3"]'));
    }

    console.log('11.0: a novel or article (paragraphs of prose) is never paged');
    {
      const para = (i) => '<p>Chapter paragraph ' + i + ' is a long line of ordinary prose that goes on without any links in it.</p>';
      const dom = new JSDOM('<!doctype html><html><body><main><div id="reader"><div class="chapter">' +
        range(0, 29).map(para).join('') + '</div></main></body></html>', { url: 'https://novel.example/c/1', runScripts: 'outside-only', pretendToBeVisual: true });
      const w = dom.window;
      w.scrollTo = () => {};
      w.eval(feedScript);
      check('thirty paragraphs of prose: nothing hidden, no bar', w.document.querySelectorAll('.omni-feed-hidden').length === 0 && !bar(w));
    }

    console.log('11.0: a list of link cards is paged');
    {
      const cards = range(0, 24).map((i) => '<div class="card"><a href="/post/' + i + '">Card title ' + i +
        '</a><p>Short summary text for card number ' + i + ' here.</p></div>').join('');
      const dom = new JSDOM('<!doctype html><html><body><main><div id="list">' + cards + '</div></main></body></html>',
        { url: 'https://blog.example/', runScripts: 'outside-only', pretendToBeVisual: true });
      const w = dom.window;
      w.scrollTo = () => {};
      w.eval(feedScript);
      check('25 link cards: 15 hidden, bar shown', w.document.querySelectorAll('.omni-feed-hidden').length === 15 && !!bar(w));
    }

    console.log('11.0: a page of links and short text is not a feed');
    {
      const links = range(0, 11).map((i) => '<a href="/x' + i + '">Home</a>').join('');
      const dom = new JSDOM('<!doctype html><html><body><div id="nav">' + links + '</div></body></html>',
        { url: 'https://site.example/', runScripts: 'outside-only', pretendToBeVisual: true });
      const w = dom.window;
      w.eval(feedScript);
      check('a short link list is left alone', !bar(w) && w.document.querySelectorAll('.omni-feed-hidden').length === 0);
    }

    console.log('11.0: turning the pager off shows every item again');
    {
      const dom = pageWith(articleHtml(range(0, 54)));
      const w = dom.window;
      w.scrollTo = () => {};
      w.eval(feedScript);
      w.__omniFeedPager.set(false);
      check('every item is shown again', w.document.querySelectorAll('.omni-feed-hidden').length === 0);
      check('the bar is gone', !bar(w));
      w.__omniFeedPager.set(true);
      check('turning it back on pages the feed again', visibleIds(w).length === 10);
    }

    console.log('11.0: asking for a page that is not loaded yet loads it through the site');
    {
      const dom = pageWith(articleHtml(range(0, 19)));
      const w = dom.window;
      let scrolls = 0;
      w.scrollTo = () => {
        scrolls++;
        if (scrolls === 1) {
          // the site's own loader answers the scroll with the next batch, after a moment
          setTimeout(() => {
            w.document.getElementById('feed').insertAdjacentHTML('beforeend', articleHtml(range(20, 44)));
          }, 40);
        }
      };
      w.eval(feedScript);
      check('20 items: the bar shows two pages', !!bar(w) && !!bar(w).querySelector('button[data-page="2"]'));
      press(w, '2');
      check('page 2 shows items 10 to 19', visibleIds(w).length === 10 && visibleIds(w)[0] === 'p10',
        visibleIds(w).join(','));
      press(w, 'next');
      await new Promise((resolve) => setTimeout(resolve, 700));
      check('next asks the site for more and then shows page 3 (items 20 to 29)',
        scrolls >= 1 && visibleIds(w).length === 10 && visibleIds(w)[0] === 'p20', visibleIds(w).join(','));
      check('the bar counts the new pages', !!bar(w).querySelector('button[data-page="3"]'));
    }

    console.log('11.0: a new page starts at the top, a reader\u2019s own page change scrolls up');
    {
      const dom = new JSDOM('<!doctype html><html><head></head><body><main>x</main></body></html>',
        { url: 'https://site.example/g/1/', runScripts: 'outside-only', pretendToBeVisual: true });
      const w = dom.window;
      const scrolls = [];
      w.scrollTo = (a) => { scrolls.push(a); };
      Object.defineProperty(w, 'pageYOffset', { value: 900, writable: true, configurable: true });
      const SCROLL_KT = path.join(ROOT, 'app/src/main/java/com/omni/browser/browser/ScrollMemory.kt');
      w.eval(rawString(SCROLL_KT, 'val SCRIPT: String ='));
      const link = w.document.createElement('a'); link.href = '/g/2/'; w.document.body.appendChild(link);
      link.addEventListener('click', (e) => e.preventDefault());
      link.dispatchEvent(new w.MouseEvent('click', { bubbles: true, cancelable: true }));
      w.history.pushState({}, '', '/g/2/');
      check('a link to another page starts at the top', scrolls.length >= 1 &&
        (scrolls[scrolls.length - 1].top === 0 || scrolls[scrolls.length - 1] === 0), JSON.stringify(scrolls));
      const before = scrolls.length;
      w.history.pushState({}, '', '/g/2/?page=2');
      check('a query change straight after the reader\u2019s link tap is a new page (it starts at the top)',
        scrolls.length > before, scrolls.length);
      const quiet = new JSDOM('<!doctype html><html><body>x</body></html>',
        { url: 'https://site.example/feed/', runScripts: 'outside-only', pretendToBeVisual: true }).window;
      const quietCalls = [];
      quiet.scrollTo = (a) => quietCalls.push(a);
      quiet.eval(rawString(SCROLL_KT, 'val SCRIPT: String ='));
      quiet.history.pushState({}, '', '/feed/page/2/');
      check('a page change the reader did not make (no tap) does not move the page', quietCalls.length === 0,
        JSON.stringify(quietCalls));
    }
  })();
}).then(() => {
  // 12.0: a new page starts at its top, for every site, and a restore is not held
  return (async () => {
    const MEM_KT = path.join(ROOT, 'app/src/main/java/com/omni/browser/browser/ScrollMemory.kt');
    const wait = (ms) => new Promise((r) => setTimeout(r, ms));
    const make = (url, maxY) => {
      const dom = new JSDOM('<!doctype html><html><body><p>page</p></body></html>', {
        url, runScripts: 'outside-only', pretendToBeVisual: true
      });
      const w = dom.window;
      w.OmniBridge = { postMessage: () => {} };
      const st = { y: 0, maxY, calls: [] };
      Object.defineProperty(w, 'pageYOffset', { configurable: true, get: () => st.y });
      Object.defineProperty(w, 'scrollY', { configurable: true, get: () => st.y });
      w.scrollTo = (opts) => {
        const top = typeof opts === 'number' ? opts : opts.top;
        st.calls.push(top);
        st.y = Math.max(0, Math.min(top, st.maxY));
      };
      w.eval(rawString(MEM_KT, 'val SCRIPT: String ='));
      w.fire = () => w.dispatchEvent(new w.Event('scroll'));
      return { w, st };
    };

    console.log('12.0: a page that starts at its top is held there while it loads');
    {
      const { w, st } = make('https://site.example/a', 3000);
      w.__omniScrollTop();
      check('the page is at its top when it starts', st.y === 0);
      st.y = 900;                                      // the site scrolls itself to an old place
      w.fire();
      check('the site\u2019s own scroll is put back to the top', st.y === 0, st.y);
      w.dispatchEvent(new w.Event('touchstart'));       // the reader touches the page
      st.y = 900;
      w.fire();
      check('after the reader touches the page the hold ends', st.y === 900, st.y);
    }

    console.log('12.0: a page opened at a #fragment is not held (the jump to a section is kept)');
    {
      const { w, st } = make('https://site.example/a#section-3', 3000);
      w.__omniScrollTop();
      st.y = 900;
      w.fire();
      check('a fragment page keeps its section', st.y === 900, st.y);
    }

    console.log('12.0: a page change after the reader\u2019s tap starts at the top, even a query change');
    {
      const { w, st } = make('https://site.example/list', 3000);
      st.y = 800;
      const link = w.document.createElement('a'); link.href = '/list?page=2'; w.document.body.appendChild(link);
      link.addEventListener('click', (e) => e.preventDefault());
      link.dispatchEvent(new w.MouseEvent('click', { bubbles: true, cancelable: true }));
      w.history.pushState({}, '', '/list?page=2');
      check('?page=2 after a tap starts at the top', st.y === 0, st.y);
    }

    console.log('12.0: an address rewrite without a tap (infinite feed) does not move the page');
    {
      const { w, st } = make('https://site.example/feed', 3000);
      st.y = 800;
      w.dispatchEvent(new w.Event('touchend'));
      w.history.pushState({}, '', '/feed?page=7');
      check('the feed keeps its place', st.y === 800, st.y);
    }

    console.log('12.0: a restored place is not held at the top');
    {
      const { w, st } = make('https://site.example/long', 3000);
      w.__omniScrollRestore(700);
      await wait(400);
      check('the restore reaches the saved place', st.y === 700, st.y);
      st.y = 1200;                                     // the page keeps moving on its own afterwards
      w.fire();
      check('after a restore the page is not pulled back', st.y === 1200, st.y);
    }
  })();
}).then(() => {
  // 35.0: "New window" is wired: a menu row, a listener, a separate task, and its own tab file
  console.log('35.0: New window is wired to its own window with its own tabs');
  {
    const read = (rel) => fs.readFileSync(path.join(ROOT, rel), 'utf8');
    const layout = read('app/src/main/res/layout/drawer_right.xml');
    const main = read('app/src/main/java/com/omni/browser/MainActivity.kt');
    const tabs = read('app/src/main/java/com/omni/browser/data/TabsRepository.kt');
    check('the right menu has a New window row', layout.includes('android:id="@+id/btnNewWindow"'));
    check('the New window row opens a new window', main.includes('openNewWindow()') && main.includes('btnNewWindow'));
    check('the new window is a new task, not a copy of this one',
      main.includes('FLAG_ACTIVITY_NEW_DOCUMENT or Intent.FLAG_ACTIVITY_MULTIPLE_TASK'));
    check('a new window gets a new id, not this window\'s', main.includes('TabsRepository.newWindowId()'));
    check('each window keeps its own tab file', tabs.includes('Window(id, fileFor(id))') && tabs.includes('"tabs-$id.json"'));
    check('the main window keeps tabs.json', tabs.includes('MAIN_WINDOW = "main"') && tabs.includes('FILE = "tabs.json"'));
    check('a closed window drops its tabs, the main window never', tabs.includes('if (id == MAIN_WINDOW) return'));
  }

  // 36.0: five context-menu functions are wired, each with its guard
  console.log('36.0: five new context-menu functions are wired with their guards');
  {
    const main = fs.readFileSync(path.join(ROOT, 'app/src/main/java/com/omni/browser/MainActivity.kt'), 'utf8');
    check('link: Open in new window passes the link to a new window', main.includes('"Open in new window"') && main.includes('openNewWindow(link)'));
    check('a new window opens its start link only for web addresses',
      main.includes('EXTRA_START_URL') && main.includes('takeIf { it.startsWith("http") }'));
    check('link: Bookmark link does not save the same link twice', main.includes('"Bookmark link"') && main.includes('if (BookmarksRepository.isBookmarked(url))'));
    check('image: Google Lens needs a web address', main.includes('"Search image with Google Lens"') && main.includes('lens.google.com/uploadbyurl') && main.includes('Lens needs a web picture address'));
    check('selection: Save to notes keeps the text and the page', main.includes('"Save to notes"') && main.includes('NotesRepository.upsert(') && main.includes('linkUrl = if (pageUrl.startsWith("http"))'));
    check('page: Copy title and link is offered on plain page text', main.includes('"Copy title and link"') && main.includes('sections.isEmpty() && pageUrl.startsWith("http")'));
    check('page: the Markdown title escapes its brackets', main.includes('.replace("[", "\\\\[")'));
  }

  // 37.0: window list, Recents name per window, and cleanup of closed windows
  console.log('37.0: the window list, the Recents name and the cleanup of closed windows are wired');
  {
    const read = (rel) => fs.readFileSync(path.join(ROOT, rel), 'utf8');
    const main = read('app/src/main/java/com/omni/browser/MainActivity.kt');
    const tabs = read('app/src/main/java/com/omni/browser/data/TabsRepository.kt');
    const layout = read('app/src/main/res/layout/drawer_right.xml');
    check('the right menu has a Windows row', layout.includes('android:id="@+id/btnWindows"') && main.includes('R.id.btnWindows'));
    check('the window list shows each window with its tab count', main.includes('"Windows · ${ids.size} open"') && main.includes('windowSummary(id)'));
    check('tapping another window brings its task forward', main.includes('task.moveToFront()') && main.includes('taskWindowId(it.taskInfo?.baseIntent) == id'));
    check('a New window can be closed from its window list', main.includes('"Close this window"') && main.includes('if (windowId != TabsRepository.MAIN_WINDOW)'));
    check('the window list is read only from a complete task list', main.includes('?: return null') && main.includes('Build.VERSION_CODES.Q'));
    check('Recents name shows the active tab, never a private page', main.includes('setTaskDescription(ActivityManager.TaskDescription(label))') && main.includes('"Omni · Incognito"'));
    check('closed windows are pruned only with every live window known', main.includes('liveWindowIds()?.let { TabsRepository.pruneClosedWindows(it + windowId) }'));
    check('the prune never deletes the current window or the main tabs', tabs.includes('if (id == current.id || id in liveIds) continue') && tabs.includes('if (!name.startsWith("tabs-")'));
  }

  // 38.0: Tab Switcher: private tabs stay out of history, a locked folder cannot be emptied from the menu,
  // closed tabs can be undone, and each reload scans the tab list once
  console.log('38.0: Tab Switcher privacy, lock, undo and single-pass reload are wired');
  {
    const read = (rel) => fs.readFileSync(path.join(ROOT, rel), 'utf8');
    const switcher = read('app/src/main/java/com/omni/browser/ui/TabsActivity.kt');
    const main = read('app/src/main/java/com/omni/browser/MainActivity.kt');
    const closed = read('app/src/main/java/com/omni/browser/data/ExtraRepositories.kt');
    const tabs = read('app/src/main/java/com/omni/browser/data/TabsRepository.kt');
    check('private tabs are never recorded in Recently closed (one choke point)',
      closed.includes('if (TabsRepository.group(groupId)?.incognito == true) return'));
    check('the Switcher records a closed tab only when it is web and not private',
      switcher.includes('val recorded = url.startsWith("http") && !incognito'));
    check('a private page never keeps a bookmark picture',
      main.includes('BookmarksRepository.isBookmarked(url) &&') && main.includes('?.incognito != true'));
    check('Move out of every folder goes through the locked-folder check',
      switcher.includes('TabsRepository.moveTabOutOfGroup(tab.id)') && !switcher.includes('tab.groupId = ""'));
    check('Undo returns the tab to its folder after the tab it followed, loose tabs stay loose',
      switcher.includes('TabsRepository.putBack(groupId, afterId, url, title, pinned)') && tabs.includes('if (groupId.isEmpty() || group(groupId) != null) groupId'));
    check('Undo keeps the pin and removes the matching Recently closed entry only when one was written',
      tabs.includes('updatedAt = System.currentTimeMillis(),\n            pinned = pinned') && switcher.includes('if (recorded) {'));
    check('the Undo bar lasts 5 seconds and is a real action',
      switcher.includes('Snackbar.make(list, "Tab closed", 5000)') && switcher.includes('setAction("Undo")'));
    check('reload builds the folder map once and each card reads it',
      switcher.includes('val byGroup = TabsRepository.tabs.groupBy { it.groupId }') &&
      switcher.includes('adapter.membersByGroup = byGroup') &&
      switcher.includes('val members = membersByGroup[group.id].orEmpty()'));
  }
}).then(() => {
  console.log('');
  console.log((failures === 0 ? 'ALL ' + checks + ' CHECKS PASSED' : failures + ' of ' + checks + ' CHECKS FAILED'));
  process.exit(failures === 0 ? 0 : 1);
});
});
