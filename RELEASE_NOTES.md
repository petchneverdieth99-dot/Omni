# Omni Browser 6.2 — the four bugs that were still there

6.2 is a fix release: the orange box in the corner, the jump back to the top, the
bookmark row over a video, "Preview page" showing only its top bar — and a zoom
that finally zooms the whole site. versionCode **10**, versionName **6.2**,
package `com.omni.browser`, minSdk 26, target/compile 35, same committed key, so it
installs over 6.1 without uninstalling.

Assets: `OmniBrowser-6.2-release.apk` (**1,764,352 B**) and
`OmniBrowser-6.2-debug.apk` (6,185,746 B) on the `v6.2.0` release.

## 1. The orange box is gone — deleted, not hidden

The coloured frame with handles in the top-left corner came from the page-element
editor: a native frame drawn over the WebView, plus a page script that marked the
element it had picked. 6.0 removed the drawing inside the page but the machinery
stayed, and on a page like nhentai the frame could be left hovering over the logo
with a touch surface of its own — tapping or dragging it scrolled the page.

6.2 **deletes the whole subsystem**:

- `ui/ElementEditor.kt`, `ui/ElementFrameOverlay.kt`, `browser/EditorScript.kt`
  and `browser/PickerScript.kt` are removed from the APK;
- the "Edit page elements" row is gone from the right drawer, the bridge no longer
  answers `editor-select` / `editor-geometry`, and the "pick an element" entry in
  Element rules is gone too (rules are added from the rule editor);
- the page-hygiene pass still strips any node those old builds left behind
  (`__omni_editor_root`, `omni-picker-*`), so a page loaded by an older version is
  cleaned on the next load.

If you still want to edit an element, use **Element rules** — same effect, and
without anything drawn on top of the page.

## 2. No more forced jump to the top

Three separate things could push a page back to the top, and all three are fixed:

1. the **bookmark bar sat in the toolbar column**: showing or hiding it resized
   the WebView, and a WebView that changes height throws its scroll offset away;
2. the **2 dp progress strip** was `GONE` most of the time, so every page start and
   finish resized the WebView by 2 dp — same effect, on every single navigation.
   It now keeps its space and only fades (`INVISIBLE`);
3. saving a filter or a rule and coming back **reloaded the page**. 6.2 re-injects
   the CSS and the rule script into the live page instead, which leaves the scroll
   offset exactly where the reader left it.

The zoom no longer relayouts the page either (see §4), and the old
`scrollTo`-after-the-fact hack is gone.

## 3. The bookmark row lives on the start page now

The row of bookmark chips used to be part of the browser chrome, under the toolbar
— so it could appear over a website, and on YouTube it popped in and out while the
toolbar updated. It is now drawn **inside the start page**, under the search box,
next to the speed-dial folders: it scrolls with the page, it can never appear over
a website, and it cannot resize anything.

The same fix covers a second bug: a popup tab (`target=_blank`, "open in new tab")
is born at `about:blank`, and `about:blank` counted as the home page — so the speed
dial could be painted **on top of a playing video**. Only a tab that really is the
start page draws it now.

## 4. Zoom is a whole-page zoom, like Chrome

The toolbar zoom only set `WebSettings.textZoom`, which re-scales text and leaves
images, buttons, the video player and fixed headers exactly where they were — on
YouTube it looked like nothing happened. 6.2 applies the zoom to the document root
with CSS `zoom`, which Chromium honours for layout:

- text, images, buttons, cards and players all scale together;
- the page reflows to `1 / zoom` CSS pixels, so zooming in gives a horizontally
  scrollable page — the same behaviour as Chrome's desktop zoom;
- it is stored per site (25 % … 500 %), it applies to the preview sheet as well,
  and it keeps the reading position: the scroll offset is scaled with the factor
  instead of snapping back to the top;
- `A−` / `A+` and the percentage chips still work, and the toolbar shows the value.

## 5. "Preview page" shows the whole page

The preview sheet was measured with `wrap_content` by the bottom sheet, so the
WebView below the header was handed a height of **zero** — that is why only the top
bar was visible. The sheet now has an exact height (94 % of the screen), the page
takes every pixel the header does not, and it scrolls inside the sheet with its own
history, `⤢` to promote it to a tab and ✕ to close.

## 6. Everything from 6.1 and 6.0 is still here

The Chrome long-press sheet, the 4-column Chrome tab cards, the folder cards with a
2×2 mosaic, home history + the clock with seconds, the video downloader, the ad
blocker and the text-first zoom panel are unchanged.

## Appendix — what 6.1 and 6.0 added

Everything below still works in 6.2 unless the text says otherwise. It is kept
here so the release history stays in one place.

### 1. The long-press menu is Chrome's bottom sheet

The old `setTitle` + `setItems` dialog is gone. Long-pressing a link, image, video
or selection now opens `ui/ChromeMenuSheet.kt`, built to match Chrome for Android:

- a **drag handle**, a rounded top, and a `62 %` peek height so it opens the way
  Chrome's does and can be swiped further up;
- a **header** with the site icon (20 dp), the thing you pressed in bold (the
  anchor text, or the image/video/selection summary) and the address underneath,
  middle-ellipsized — exactly the "site + target" pair Chrome shows;
- a ✕ in the top-right corner for people who would rather tap than swipe;
- **sections with icon rows**: *Open* (new tab, new tab in this group, incognito,
  **Preview page**), *Copy & share* (copy link address, copy link text, share
  link), *Image* (download, open in new tab, copy address, translate text),
  *Video* (download, open, copy) and *Selected text* (copy, search). Every row is
  a 34 dp accent-tinted glyph tile, a 13.5 sp label and an optional 10.5 sp hint,
  with a ripple that fires the action and dismisses the sheet.
- the same 450 ms guard as before, so a double long-press cannot open two sheets.

Nothing was dropped from the old menu; the actions are the 5.0/6.0 ones, only
grouped and drawn like Chrome. A new **Open in incognito tab** row creates or
reuses the incognito group.

### 2. Preview Page

"Preview page" opens `LivePreviewSheet` with a Chrome-shaped bar: 18 dp favicon,
**14 sp bold** title that fills in from the page once it loads, **11 sp** host,
a hairline under the bar, `⤢` to push it into a full tab and ✕ to close it.

### 3. Tabs and groups: four columns, Chrome cards

- The switcher grid is **4 columns** (was 5).
- A **tab card** is Chrome's: a screenshot-dominant preview with a 22 dp footer —
  7 dp site dot, 10 dp favicon, 9 sp bold title and the tab count — plus a floating
  18 dp ✕ (tab) or ⋮ (group) in the top-right, drawn on `0xB3000000`.
- The **active tab** gets an accent hairline (1.5 dp) and a 6 % accent wash.
- A **group card** is a folder: a 2×2 mosaic of its first four tabs (or a 📁 when
  the group is empty) with a `+N` badge, and ⋮ instead of ✕.
- The last slot is the **＋ New tab** tile.

### 4. Everything from 6.0 is still here

6.0 is driven by six things that still went wrong on a real phone after 5.0, plus
two features that were asked for twice. versionCode **8**, versionName **6.0**,
package `com.omni.browser`, minSdk 26, target/compile 35, signed with the same
committed key so it installs over 5.0.

### 1. Scroll jumps and the box in the corner

- **The element editor no longer draws anything inside the page.** That is the
  whole story of the coloured frame in the top-left corner: 5.0 put a bordered
  box, eight handles and a hint pill into the page as fixed-position nodes. On a
  page that never finished loading, that box could stay behind and sit over the
  logo — and because it had a touch surface, taps there went to the box instead of
  the site. 6.0 keeps only a click listener and a geometry reporter in the page;
  the frame, handles and size badge were **real Android views** on top of the
  WebView, removed the moment the editor closes or the tab changes. **6.2 deletes
  that whole subsystem** — see §1 above.
- **Pages are not thrown back to the top any more.** The remaining causes were the
  bookmark bar appearing/disappearing under the toolbar (which resized the WebView
  mid-scroll) and the 5.0 "scroll anchor" rescue firing after the fact. The bar is
  now a start-page-only decoration, and the rescue script is gone.
- **No speed dial or bookmark strip over a website.** The bookmark bar only exists
  on the start page; while a site is open nothing is drawn between the toolbar and
  the page.

### 2. Homepage

- **Home keeps your history.** The Home button (and the speed-dial "home") used to
  destroy the WebView, so Back had nothing to go to. Now it loads a blank page into
  the same WebView and paints the start page on top, so **Back returns to the page
  you left and Forward brings you back**. The tab keeps its place in the strip, and
  the start page closes its keyboard when a real page takes over.
- **The clock shows seconds**: `17:39:16`, ticking once a second on a monospaced
  face so the digits do not dance.

### 3. Zoom

- The zoom panel is **text, not a slider**: a grid of percentages (25, 33, 40, 50,
  67, 75, 80, 90, 100, 110, 125, 150, 175, 200, 250, 300) plus `A−` / `A+`. Tap
  `80%` and the page is at 80 % — the toolbar button always shows the current
  value.
- The smallest step is now **25 %** (was 50 %), so a desktop-sized page can be
  shrunk far enough to fit.

### 4. Tabs & groups

- **Dragging a tab inside its group really moves it.** The card now travels with
  the finger in the five-column grid (`notifyItemMoved`), and the drop persists
  exactly the order you see — so "cell 10 → cell 1" lands on cell 1 instead of
  being re-numbered behind the scenes.

### 5. Tab switcher, file-explorer style

- The first cell of the grid is a **"＋ Add new tab"** tile: one tap opens a fresh
  tab in the folder you are looking at (or in the current group when you are at the
  root).
- Groups read as **folders**: a **2 × 2 mosaic of the previews of the tabs inside**
  the group, a **＋N** badge when the group holds more than four, the group colour
  dot, its name and the ⋮ menu.
- Tabs read as **files**: the page preview, the favicon and the title, five to a
  row. Opening a group shows a `📁 NAME` breadcrumb with
  "N tabs · drag a tab to another cell".
- The visible tab's preview is captured the moment you tap the tab counter, so the
  card you are about to leave is not a grey placeholder.

### 6. Right sidebar

- **Ad blocking, harder.** Three new layers on top of the filter lists:
  1. `window.open` is refused when it is not tied to a fresh tap, and refused when
     the gesture is stale (>1.5 s old);
  2. a `shouldOverrideUrlLoading` guard refuses **main-frame** navigations to known
     ad networks (`Blocker.isKnownAdHost`) unless you actually tapped a link;
  3. the page-side list grew to ~45 networks and a capture-phase click handler now
     swallows taps that point straight at one of them.
  Cosmetic and network list blocking is unchanged, and the whole thing still
  respects the ad-block switch.
- **Edit page elements, for real.** The eight handles are native 34 dp targets (the
  old ones were 14 px dots inside a zero-sized page box, which is why a finger
  could not catch them), the whole selection is a move surface, resize keeps the
  element's own `transform`, flex/grid children get the extra properties they need
  to hold a size, and the panel gained `◀ ▲ ▼ ▶` + `Narrower/Wider/Shorter/Taller`
  for pages that fight the drag. A live `width × height · dx,dy` badge follows the
  frame. The rule format is unchanged.
- **Video downloader, rebuilt around what people asked for.** The list now shows
  thumbnail, title, resolution, duration and a **measured file size** (KB / MB /
  GB / TB) per video, with the **Download button on the right edge** of each card.
  Tapping it lists the qualities the page exposes (144p … 1080p) each with its own
  estimated size, and every download is saved as a **.mp4** in `Movies/Omni`.
  HLS is followed through its master playlist, fMP4 playlists (`#EXT-X-MAP`) are
  stitched into a real MP4, and the scanner also lists media requests a player made
  visible to the page (MSE players).

### 7. Preview Page

- Long-press a link → **Preview Page** opens a **tall bottom sheet (90 % of the
  screen)** with a live, interactive WebView: it scrolls and reads normally, with
  its own history and cookies. The top bar carries the favicon, the page title and
  the domain, **⤢** promotes the preview into a full tab **inside the group of the
  tab you came from**, and **✕** (or Back) closes it. The sheet no longer drags
  while you scroll — that fight was why it felt stuck.

## Verification

- CI run 46 (`51360754026`) is **green**: `:app:testDebugUnitTest` (which now
  includes `PageZoomTest`), `assembleDebug`, `assembleRelease` with R8, the R8
  keep-check (`11/11 ok`), the APK inspection and the jsdom page-script suite.
- The jsdom suite is now **42 checks**: the picker/editor tests are gone with the
  code they tested, and four new checks cover the whole-page zoom (factor applied
  to the document root, 100 % removes it, it clamps at 25 % and re-applies
  without throwing).
- Six new behaviours were also checked by review against the code paths that
  caused the reported bugs: the preview sheet's height, the progress strip, the
  bookmark row, popup tabs at `about:blank`, the filter re-injection and the zoom
  script's scroll restoration.

## Honest limits

- **No Android device here.** Everything is verified by the compiler, the unit
  tests, the jsdom DOM suite and code review — not by a thumb on a phone. The three
  things most worth a check on your device: dragging a tab inside a group, a handle
  drag on a YouTube player, and Back after pressing Home.
- **DRM video still cannot be downloaded**, and a page that hides its quality list
  behind an authenticated API will show a single entry. The 144p…1080p ladder is
  real only when the page exposes a master playlist; sizes are estimates from the
  bitrate unless a `Content-Length` is available.
- **YouTube itself serves DRM/segmented streams through signed URLs**; the
  downloader will list what it can see and refuse the rest rather than save a
  broken file. That is a limitation of a WebView, not a setting.
- Classic MPEG-TS HLS is saved as `.mp4` because that is what was asked for; some
  players only accept it as `.ts` (VLC/MX Player read both).
- Ad networks that rotate domains daily can still slip a first hop through; the
  lists and the three guards catch the known ones.

---

# Omni Browser 5.0 — the "it just works" pass

5.0 is a fix-and-polish release: nothing was rewritten for the sake of it, every
item comes straight from the list of things that annoyed you on a real phone.
versionCode **7**, versionName **5.0**, package `com.omni.browser`, minSdk 26,
target/compile 35. The APK is signed with the same committed key, so it installs
straight over 4.1.

### 1. Scrolling, stray squares and pop-up chrome

- **Pages no longer jump back to the top.** Setting the text zoom always forces a
  full relayout, and that relayout was what threw long gallery pages (nhentai and
  friends) back to the top while you scrolled up. The zoom is now written only
  when the value actually changes, the scroll offset is restored around the
  change, and a small anchor guard puts the offset back if a rule, the blocker
  CSS or an extension re-touches the DOM right after the page loads.
- **The blue square in the corner is gone.** Every page now gets a hygiene pass:
  it removes overlay nodes a previous editor or picker session could leave behind
  and switches off the WebView's blue tap highlight, which was being painted over
  that leftover node. The element editor itself now draws only inside one fixed,
  zero-sized, fully transparent host, so it cannot leak a tinted box either.
- **The homepage no longer overlays a video.** Tapping a speed dial or the Home
  button hides the start page *and* closes its search field; the delayed "show
  keyboard" call is now skipped when the homepage is no longer on screen. That
  keyboard/overlay was the thing popping up over YouTube.

### 2. Left sidebar

- **"Bookmarks" is gone**; only **Bookmark manager** remains, and it now opens as
  a **draggable bottom sheet**: folder chips, search across title / URL / nickname
  / description, long-press a row to rename, re-address, move it to another folder
  or delete it, plus add a bookmark or a folder without leaving the page.
- **Web panels** is a bottom sheet too: pin the page you are on, add one by
  address, rename or unpin, and open one with a tap.
- **Extensions can now install from the Chrome Web Store.** Paste a store link or
  a 32-character id: Omni downloads the CRX from the store's update endpoint,
  strips the CRX2/CRX3 header, and runs the result through the same zip installer
  as a local file. Extensions that need a background page, `webRequest` or a
  service worker are reported as partly unsupported instead of pretending to work
  — only content scripts can run in Omni's sandbox.
- **Translate moved out of the sidebar.** The toolbar button is the only way in.

### 3. Homepage in the current tab

- The **Home button** loads the start page in the tab you are on (long-press still
  opens a new one), and tapping a **speed dial** navigates the current tab instead
  of cloning it. No more tab pile-up while browsing.

### 4. Tab strip dragging

- Dragging was broken by two things: the chip returned `false` from `ACTION_DOWN`,
  so the long-press timer was orphaned, and `updateChrome()` rebuilds the strip on
  almost every page event, which killed a drag mid-gesture. The touch handler now
  owns the gesture (tap still selects, long press starts the drag, cancel snaps
  the chip back) and `refresh()` refuses to rebuild while a drag is live. Group
  chips got the same treatment.

### 5. Translate

- One entry point only: the toolbar Translate button. (See §2.)

### 6. Tabs & groups grid

- Dragging a tab onto another cell **inside its group** now reorders the group by
  the group's real tab order, not by the adapter position — so "grid 10 → grid 1"
  lands where you dropped it, with a confirmation toast. Dropping on a group card
  still moves the tab into that group, and dropping on a tab of another group
  still creates a merged group.

### 7. Right sidebar

- **Desktop site is per site.** The choice is stored per host in
  `desktop_sites.json` (`DesktopSitesRepository`) and applied as the user agent of
  every tab of that host: YouTube can be desktop while danbooru stays mobile. The
  global "desktop everywhere" switch still exists and wins.
- **Edit page elements** was rebuilt: eight real handles with a 26 dp touch area, a
  move surface that covers the whole selection (the old one was inset by 22 dp, so
  a 40 dp pause button could not be dragged at all), the element's own
  `transform` is preserved and the offset appended, flex/grid children get the
  properties needed for a resize to stick, and a live `width × height` badge shows
  what the drag is doing. The persisted rule format is unchanged, so rules written
  by 4.x still apply and new rules still replay through `RuleScript`.
- **Video downloader** lists what the page really plays — thumbnail, title,
  resolution, duration, HLS or file — and then a quality ladder built from the
  stream itself (144p … 1080p, each with its own estimated size from the master
  playlist bitrate). A tap saves to **Movies/Omni** through MediaStore, with a
  progress toast. HLS is stitched into a single `.ts`; encrypted (DRM) streams are
  refused instead of producing a broken file.

### 8. Backups

- Automatic local backup is now **hourly** (`AUTO_BACKUP_INTERVAL` 1 h) and the
  newest **24** are kept.
- **Backup folder**: Settings → Backup & restore → *Backup folder* opens the real
  system folder picker (SAF), remembers the tree permission, and from then on
  every hourly backup is also copied there — e.g. `Download/Secret`, visible in
  any file explorer. *Copy the newest backup there now* does it on demand, and the
  choice can be cleared again.

### 9. Context menu

- **Open in new tab** → a **background** tab that does *not* join the current group
  (Home when it is not the current group, otherwise the first other normal group).
- **Open in new tab and switch** is gone.
- **Open in new tab in this group** → a background tab inside the current group.
- **Preview Page** → the link opens in a live, interactive WebView in a slide-up
  sheet (`ui/LivePreviewSheet.kt`): favicon, title and domain in the header, ⤢ to
  promote it into a real tab **inside the group the preview came from**, ✕ or back
  to close it. The preview keeps its own history and its own cookies.

## Verification

- CI run 35 (`51303981929`) is **green**: release APK
  `OmniBrowser-5.0-release.apk` **1,763,668 B**, debug 6,182,986 B, `keep-check.md`
  every entry `ok`. One earlier 5.0 run went red on a single Kotlin error
  (`MediaSaver.saveFile` missing its `return`) — the cause is recorded in
  `BUILD_STATUS.md` and the run was removed after the fix.
- `:app:testDebugUnitTest`, the jsdom page-script suite (**53/53 checks**),
  `:app:assembleRelease` with R8, the R8 keep-check and the APK inspection all run
  in CI on every commit; `keep-check.md` carries the result.
- A Kotlin 2.x front-end pass over all 52 source files reports **no syntax
  errors**.

## Honest limits

- There is **no Android device in this environment**. Everything above is verified
  by the compiler, the unit tests, the jsdom DOM suite and code review — not by a
  human finger on a phone. The three UI-feel items (scroll anchoring on a specific
  page, the eight handles on a specific element, the drag start delay) are the ones
  most worth a quick check on your device.
- **DRM / streaming video cannot be downloaded.** The ladder only lists what the
  page exposes; sites that keep the quality list behind authenticated APIs or
  blob-only playback will show fewer entries, and encrypted HLS is refused.
- **Chrome Web Store installs are partial.** Content scripts work; anything that
  needs `chrome.*` background APIs, a service worker, declarativeNetRequest or a
  native host does not, and the install toast says so.
- The hourly backup writes inside app storage every hour; the copy into your picked
  folder needs that folder permission to still be valid (Android can revoke it
  after a reboot on some OEM builds — re-pick the folder if the toast says it
  failed).

---

# Omni Browser 4.1 — Night City edition

4.1 repaints the whole app in Cyberpunk 2077 colours, sharpens the chrome on every
screen, closes a few crash paths and ships a **much smaller APK** so the download
is quicker.

### 1. Cyberpunk 2077 theme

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

### 2. UI refinements

- The tab strip has a **two row** layout: groups on top, the open group's tabs
  below, with the active tab carrying a 1.5 dp neon border.
- Long press targets are unchanged but everything that can be tapped now shows a
  visible outline, so it is obvious what is a chip, a card and a row.
- The homepage search pill, the "＋" tile and the footer buttons share one border
  language, and the tab switcher card titles are monospaced.

### 3. Errors fixed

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

### 4. Faster download: smaller APK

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

### 1. Fixes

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

### 2. Tab strip (two rows)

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

### 3. Translation

- **Translating a page no longer opens a copy of it.** The text is translated in
  place: the visible text nodes are read, sent to Google's translate endpoint in
  a few batches (`util/PageTranslator.kt`), and written back into the same nodes,
  in the same tab, with the same scroll position. **Show the original page**
  puts the original strings back.
- **No more reCAPTCHA on the translated page**, because the browser no longer
  loads `…translate.goog` at all - there is no proxy domain left to challenge.
- Auto-translate uses the same in-place path.

### 4. Right sidebar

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

### 5. Tabs & groups

- **Five-column grid.** Groups and tabs look the same size, so a tab that is not
  in a group looks like a tab, not like a group.
- Tapping a group card opens that group in the same grid, where its tabs can be
  rearranged by dragging.
- **Drag a loose tab onto a group card** to move it in, **drag a loose tab onto
  another loose tab** to fuse both into a new group, **drag a group onto a group**
  to merge them.
- **＋ Tab (no group)** adds a tab outside every group; **⋮ → Move out of every
  group** takes an existing tab out.

### 6. Left sidebar: web panels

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

### 1. Fixes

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

### 2. Tabs

- Closing a tab now shows **Closed “… ” · UNDO** — one tap puts the tab back in
  its own group.
- **Press and hold a tab chip for 500 ms, then drag it left or right** to change
  the tab order. The order is saved.
- Every tab chip shows the **real site favicon** on the left, captured from the
  page itself (no third-party favicon service).

### 3. Tab switcher

- Tabs and groups are laid out in a **four column grid**.
- Every tab card shows a **preview of the page** (captured when you leave the
  tab), the **site favicon** top left and a **× close button** top right.
- Group headers show the colour, the name, the tab count and buttons to add a tab
  or open the group menu (rename, lock, merge into another group, close all).
- **Drag a tab card** onto another tab: inside a group it reorders, onto a single
  tab of another group it creates a new group with both tabs, onto a bigger group
  it moves the tab there.

### 4. Bookmarks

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

### 5. History panel

- Long-press a visit or a recently closed tab to start a selection, then
  **Delete** the selection. **Select all**, **Clear history** and
  **Clear closed tabs** are still one tap away.

### 6. Context menu (press and hold for 500 ms on a page)

- Links: **Open in new tab (background)**, **Open in new tab and switch**,
  **Open in new tab in this group**, **Preview page**, **Copy link address**,
  **Copy link text**.
- Images: **Download image**, open the image in a new tab, copy the image address,
  translate the text inside the image.
- Text: **Copy selected text**, search for the selection.

### 7. Back and forward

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
