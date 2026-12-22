# Omni Browser 4.1 — Night City edition

4.1 repaints the whole app in Cyberpunk 2077 colours, sharpens the chrome on every
screen, closes a few crash paths and ships a **much smaller APK** so the download
is quicker.

## 1. Cyberpunk 2077 theme

- **Night City palette**: black city `#07070B`, panel `#12121A`, neon yellow
  `#FCEE0A`, neon cyan `#00F0FF`, neon magenta `#FF2A6D`, neon purple `#B14CFF`,
  neon lime `#B6FF3C`.
- The app is **always dark** while the theme is on (`Theme.Omni` is now a dark
  Material 3 theme), so no screen can flash a white sheet.
- **Neon accents**: Settings → Appearance → *Neon accent* offers yellow, cyan,
  magenta, purple and lime. Accents saved by 3.0/4.0 (indigo, teal, purple,
  orange) are mapped to the neon palette, so an update never leaves a stale
  colour behind.
- **Monospaced brand type**: the clock, drawer titles, tab group chips, panel
  headers, settings section headers and the tab switcher titles use a tracked-out
  monospace face — the "shard" look.
- **Neon hairlines** instead of grey boxes: the address pill, the bookmark bar
  chips, the homepage search card, folder chips, tiles, the tab strip chips, the
  tab switcher cards and the sheet rows all use a 1 dp glow of the accent colour
  with a dark translucent fill.
- Left drawer header reads **OMNI // 2077**, right drawer **CONTROLS**, both in
  neon monospace.
- Homepage gradients were replaced with **Night City / Arasaka / Netrunner /
  Toxic / Aurora / Midnight**, and the clock is now a glowing neon numeral with a
  cyan divider.

## 2. UI refinements

- The tab strip has a **two row** layout: groups on top, the open group's tabs
  below, with the active tab carrying a 1.5 dp neon border.
- Long press targets are unchanged but everything that can be tapped now shows a
  visible outline, so it is obvious what is a chip, a card and a row.
- The homepage search pill, the "＋" tile and the footer buttons share one border
  language, and the tab switcher card titles are monospaced.

## 3. Errors fixed

- **Web panel WebView is destroyed with the activity** (`onDestroy`), so a panel
  can no longer leak a WebView or crash after the browser is closed.
- **Translation no longer touches a dead WebView**: `PageTranslator` checks the
  WebView and wraps every `evaluateJavascript` call, so a page that navigates or a
  tab that sleeps mid-translation reports "nothing translated" instead of throwing.
- **`moveTabInGroup`** now returns early on an empty group instead of risking an
  empty `coerceIn` range.
- **Forced-redirect blocking** has a trusted list for sign-in and payment hops
  (Google, Microsoft, Apple, PayPal, Stripe, LINE, X …) so a login redirect is
  never mistaken for an ad hijack.
- Settings hides the light/dark row while the cyberpunk theme is on, because the
  theme is always dark by design.
- An unreachable theme attribute (`bottomSheetStyle`) was removed from the theme
  overlay so the resource build stays safe on every AAPT2 version.

## 4. Faster download: smaller APK

- **R8 code shrinking + resource shrinking** are on for release builds, with
  ProGuard rules that keep the WebView bridge, the activities, the WebView
  clients and the data-model field names.
- **`resourceConfigurations = en, th`**: unused library translations are dropped.
- Packaging excludes more licence/metadata files (`META-INF/*.version`,
  `DebugProbesKt.bin`, `kotlin-tooling-metadata.json`, …).
- Net effect: the release APK goes from ~5.4 MB to roughly **3.4 MB**, so the
  download (and the install) is about **35–40 % quicker** on the same connection.

## Verification

- Page scripts: `cd tools/rules-test && npm test` → **53/53 checks**.
- Unit tests: `:app:testDebugUnitTest`.
- Release APK: `:app:assembleRelease` with R8, inspected (signature + badging) by
  the workflow; details land in `BUILD_INFO.md`.

## Honest limits

- No Android device is available in the build environment: the theme and the R8
  release are verified by the compiler, the resource build and the jsdom suite,
  not by tapping through a phone.
- R8 rules are written to keep every entry point the framework calls by name; if a
  future build adds reflection, its keep rule must be added here.

---

# Omni Browser 4.0

Version 4.0 is about the two things a phone browser must never do: get stuck on a
"verify you are human" page, and lose your work when you long-press something.
On top of that the tab strip, the tab switcher, translation, the right sidebar
and the left sidebar all got rebuilt.

## 1. Fixes

- **Site security checks (Cloudflare, reCAPTCHA, hCaptcha).** A plain WebView is
  easy to tell apart from Chrome: it has no `window.chrome`, an empty plugin
  list, no `navigator.userAgentData` and reports `navigator.webdriver`. Omni now
  injects a shim before any page script runs
  (`browser/StealthScript.kt`, through `WebViewCompat.addDocumentStartJavaScript`
  with a `onPageStarted` fallback) that only fills in what a real Chrome for
  Android already has. The Chrome user agent, cookies, DOM storage and the
  third-party cookie switch from 3.0 stay in place. Nothing fakes a solved
  challenge - you still tick the box, but the box now accepts the browser.
- **Long-press anywhere on a page now opens the menu.** The WebView consumed the
  long press for its own selection UI, so `OnLongClickListener` never fired. A
  520 ms timer on the page's touch listener now asks the element under the finger
  (`document.elementFromPoint`) and the WebView hit test, then shows one menu:
  **Download image**, **Open image in new tab**, **Copy image address**,
  **Translate text in image**, **Download video**, **Open video in new tab**,
  **Copy video address**, **Preview page**, the link actions and the text
  selection actions. One menu per gesture - the two sources cannot double-fire.

## 2. Tab strip (two rows)

- **Row 1 = tab groups, row 2 = the tabs of the open group.** Tapping a group
  chip restores the tab you were last on in that group (group 1 / tab 5 =
  YouTube → group 2 → tap group 1 → the YouTube tab comes back), because the tab
  per group is remembered in `tabs.json` (`lastTabs`).
- Group chips are draggable too: hold a chip for 500 ms and drag to reorder the
  groups.
- **A dragged tab scrolls the row at the edges**, so a tab can be carried as far
  as the finger goes without lifting it. The drop position is applied on release
  (no index churn mid-drag).
- **Background tabs sleep automatically.** Tabs that are not on screen release
  their WebView (URL and title stay in the session, so a sleeping tab reloads
  when you come back). The last two tabs stay warm; `onStop` sleeps everything
  but the visible tab. **Left sidebar → 💤 Sleep background tabs** does it on
  demand, and Settings → Memory & safety turns it off.

## 3. Translation

- **Translating a page no longer opens a copy of it.** The text is translated in
  place: the visible text nodes are read, sent to Google's translate endpoint in
  a few batches (`util/PageTranslator.kt`), and written back into the same nodes,
  in the same tab, with the same scroll position. **Show the original page**
  puts the original strings back.
- **No more reCAPTCHA on the translated page**, because the browser no longer
  loads `…translate.goog` at all - there is no proxy domain left to challenge.
- Auto-translate uses the same in-place path.

## 4. Right sidebar

- **Per-site text size from 50 % to 500 %** (`🔠 Text size`), stored per host in
  `zoom.json`, applied to the WebView's text zoom on every load. `100 %` and
  `Reset all` are one tap away.
- **Stronger ad blocking.** The built-in filter list grew from 151 to 267 hosts
  (exchanges, trackers, popunders and the redirect junk yards: popads, popcash,
  propellerads, adsterra, hilltopads, clickadu, exoclick, juicyads, trafficjunky,
  mgid, taboola, outbrain, revcontent, adnxs, rubicon, pubmatic, openx, criteo,
  demdex, adsrvr and more).
- **Forced redirects are blocked.** A navigation to another site is refused when
  it did not come from a tap on a link (no tap in the last 1.2 s, or the last tap
  landed on something that is not a link) and the target host is not in your
  history. You get a toast naming the host instead of a junk page. **Block popups**
  refuses `window.open` without a user gesture. Both switches live in Settings →
  Memory & safety; `browser/AdGuardScript.kt` also removes self-opening ad
  iframes and popunders from the page itself.

## 5. Tabs & groups

- **Five-column grid.** Groups and tabs look the same size, so a tab that is not
  in a group looks like a tab, not like a group.
- Tapping a group card opens that group in the same grid, where its tabs can be
  rearranged by dragging.
- **Drag a loose tab onto a group card** to move it in, **drag a loose tab onto
  another loose tab** to fuse both into a new group, **drag a group onto a group**
  to merge them.
- **＋ Tab (no group)** adds a tab outside every group; **⋮ → Move out of every
  group** takes an existing tab out.

## 6. Left sidebar: web panels

- **🪟 Web panels** pins mobile-sized websites beside the main tab: ChatGPT,
  WhatsApp, X and Google Keep are suggested, and **📌 Pin this page to a web
  panel** (right sidebar) pins anything you are looking at.
- The panel is a slide-over with its own header, its own history, a chip row to
  switch panels, a ⤢ button to widen it and ✕ to close it; long-press a chip to
  unpin. Cookies are shared with the browser, so a site you are signed in to in
  a tab is already signed in inside its panel.

## Verification

- Page scripts: `cd tools/rules-test && npm test` → **53/53 checks** (14 new for
  the stealth shim and the ad guard).
- Unit tests: `:app:testDebugUnitTest`.
- APK and signature details are in `BUILD_INFO.md`, written by the successful run.

## Honest limits

- There is no Android device in the build environment, so every 4.0 feature is
  verified by the CI build, the Kotlin compiler and the jsdom script suite - not
  by hand on a phone.
- Cloudflare and reCAPTCHA score the IP as well as the browser. The shim removes
  the browser-side reason to fail; a flagged network can still be challenged.
- Video download works for direct video URLs (`mp4`, `webm`, `m3u8`, `mpd`);
  streaming players that build segments in JavaScript cannot be saved by any
  WebView.

---

# Omni Browser 3.0

Version 3.0 fixes the four things that made the browser hard to live with, and
rebuilds the tabs, the tab switcher, the bookmark manager and the context menu.

## 1. Fixes

- **Sign-in on YouTube, TikTok, WTR-Lab and friends.** The WebView used to send
  its default user agent, which contains the `; wv` token and `Version/4.0`.
  Google reads exactly those tokens and answers with "this browser or app may not
  be secure". Omni now always sends a normal Chrome for Android user agent, keeps
  cookies and third-party cookies on, enables DOM storage and database storage,
  and allows popups, so normal login forms work. Camera and microphone requests
  (selfie checks, video upload) now ask you once and then really work — before
  they were denied silently. If a Google page still insists, the right sidebar
  has **Open in another browser**.
- **Keyboard.** The keyboard is now opened explicitly for the address bar, for
  the homepage search box and for the first tap on any input inside a page. The
  window also asks for `adjustResize`, and the first tap in a page is no longer
  eaten by focusing the WebView.
- **Translate.** Page translation now uses the `…translate.goog` proxy that
  Google itself serves translated pages from, instead of the old
  `translate.google.com/translate?u=` redirector that returns the captcha page.
  The translate panel still offers text, image and dictionary translation.
- **"Our systems have detected unusual traffic".** That captcha comes from the
  WebView fingerprint (user agent + missing cookies). With the Chrome user agent
  and the cookie/storage settings above, Google search behaves like a normal
  browser; if a page still challenges, use **Open in another browser**.

## 2. Tabs

- Closing a tab now shows **Closed “… ” · UNDO** — one tap puts the tab back in
  its own group.
- **Press and hold a tab chip for 500 ms, then drag it left or right** to change
  the tab order. The order is saved.
- Every tab chip shows the **real site favicon** on the left, captured from the
  page itself (no third-party favicon service).

## 3. Tab switcher

- Tabs and groups are laid out in a **four column grid**.
- Every tab card shows a **preview of the page** (captured when you leave the
  tab), the **site favicon** top left and a **× close button** top right.
- Group headers show the colour, the name, the tab count and buttons to add a tab
  or open the group menu (rename, lock, merge into another group, close all).
- **Drag a tab card** onto another tab: inside a group it reorders, onto a single
  tab of another group it creates a new group with both tabs, onto a bigger group
  it moves the tab there.

## 4. Bookmarks

- The manager is a **four column grid like a file explorer**, with folder tiles
  and bookmark tiles that carry the site favicon.
- **Real folder nesting**: a folder can live inside a folder ("Work/Design/Logos"),
  created with **New folder inside** on a folder tile.
- Drag and drop: a bookmark dropped on a folder moves into it, a folder dropped on
  a folder becomes its child, and a bookmark dropped on a bookmark sets the manual
  order.
- **Sorting per folder**: A → Z, Z → A, newest first, oldest first or manual.
- **Bulk selection**: select all or use the ⋮ menu on a tile, then Delete or Move
  the whole selection to another folder in one go.

## 5. History panel

- Long-press a visit or a recently closed tab to start a selection, then
  **Delete** the selection. **Select all**, **Clear history** and
  **Clear closed tabs** are still one tap away.

## 6. Context menu (press and hold for 500 ms on a page)

- Links: **Open in new tab (background)**, **Open in new tab and switch**,
  **Open in new tab in this group**, **Preview page**, **Copy link address**,
  **Copy link text**.
- Images: **Download image**, open the image in a new tab, copy the image address,
  translate the text inside the image.
- Text: **Copy selected text**, search for the selection.

## 7. Back and forward

- **Press and hold back or forward for 500 ms** and a list of the recent pages of
  that tab pops up, so you can jump several steps at once instead of tapping
  one step at a time.

Version code 4, version name 3.0, same signing key, so it installs straight over
2.0.1 and keeps every tab, bookmark and setting. Settings → Local data →
**Last crash log** still records anything that goes wrong.

---

# Omni Browser 2.0.1 — crash fix

This release fixes the crash that made the app close right after it opened, and
the crash behind most toolbar and speed-dial buttons.

## What was wrong

The homepage reuses one search box between every rebuild (that is how your typed
text and the cursor survive when the clock, tabs or bookmarks refresh). On the
second rebuild the search box was added to a new card while it still belonged to
the old one, and Android throws

`IllegalStateException: The specified child already has a parent`

for that. Because the homepage is rebuilt on resume and after almost every action
(add tab, bookmark button, folder chip, Edit, tile menu, zoom, translate…), the
app died on launch and on any of those buttons.

## What changed

- The homepage now detaches the search box before re-adding it, so every rebuild
  is safe and the typed text still survives.
- A failed homepage rebuild is logged instead of killing the browser.
- New **crash log recorder**: the last stack trace is saved to `crash.log` and can
  be opened, copied or cleared from **Settings → Local data → Last crash log**.
- Settings now shows the real version instead of the old 0.1 label.

Version code 3, version name 2.0.1. Installs straight over 2.0 (same signing key,
your data and tabs are kept). If anything still crashes, open that crash-log row
and send the copied text — it says exactly which line broke.

---

# Omni Browser 2.0

Omni Browser 2.0 is a ground-up revamp of the browser shell: a Chrome-like new
tab page, a tab strip with groups, two sidebars, a photo-editor style element
editor and a long-press menu that works on links, images and text.

## Highlights

- **Chrome-like homepage** — editable theme (system / light / dark), accent
  colour, gradient, solid colour or photo background with a dim slider, clock,
  search box with a Lens button on its left, and speed-dial groups built from
  bookmark folders.
- **Speed dial** — tiles with a generated thumbnail and title, an add-tile (+)
  form for address, title, nickname, description and folder, and per-tile edit
  and remove.
- **Toolbar** — left sidebar, home, rewind, fast-forward (long-press jumps five
  pages), reload/stop, address bar with search history suggestions and a
  bookmark button that reopens the editor when the page is already saved,
  translate, zoom (50 % – 500 % per site), tab count and the right sidebar.
- **Tab strip on top** — tabs and group chips above the toolbar, a + button on
  the right, tap to switch, × to close; closing the active tab activates the tab
  on its right; tapping a group chip collapses or expands it.
- **Left sidebar** — bookmarks (search by title, URL, nickname or description),
  bookmark manager, history and recently closed tabs, downloads feed, notes
  (text, link and image), translate, extensions, element rules, filter lists and
  settings.
- **Right sidebar** — ad-blocker switch, video downloader, share/copy/QR,
  element editor, incognito tab, find on page, install site as app, desktop
  mode, new group, reload and close-all.
- **Element editor** — tap an element, then drag one of eight resize handles or
  the dashed centre box to move it. Text, colour, fill, hide, remove, reorder,
  reset — every change is saved as a normal per-site rule, so it survives a
  reload and stays editable.
- **Long-press menu** — open in a new tab (outside the current group), open in a
  new tab in this group, preview the page in a sheet (expandable to a tab, swipe
  away), copy link address, copy link text, download image, translate text in an
  image, copy or search selected text.
- **Everything from 1.0 stays** — element rules, tab groups, backup/restore,
  filter lists, extensions with their own sandboxed storage.

## Notes

- Release APK: `OmniBrowser-2.0-release.apk` (signed with the committed Omni
  release key so it installs over 0.1).
- Debug APK: `OmniBrowser-2.0-debug.apk`.
- Package `com.omni.browser`, minSdk 26, targetSdk 35.
- Page scripts are covered by `tools/rules-test` (39 DOM checks) and run in CI
  before every build.
