# Omni Browser 10.0

A small, private Android browser built around three ideas:

1. **You decide what a page looks like.** Hide, restyle, move, resize or rewrite
   any element and keep the change as a rule for that site.
2. **Tabs are organised, not scattered.** Tab groups, saved groups and a tab
   strip that stays visible above the toolbar.
3. **Nothing leaves the device.** Tabs, groups, bookmarks, history, notes,
   downloads and rules are plain JSON files in the app's private storage.

Package `com.omni.browser` · minSdk 26 · targetSdk 35 · Kotlin + WebView.

---

## 0. What is new in 9.0 — tabs in the top row, next pages stay put

- **Top row:** tabs outside every group sit in the first row, after the group chips.
- **Same-site links:** a "next page" link that stays on the site loads in your tab, not a new one.
- **Long press:** the menu header names the link, picture, video or page you pressed, with its address.
- **Switcher:** four columns; tabs and groups are half the size of 8.0.
- **Capitalize every word:** a switch in the right sidebar. Text in pictures is not included.
- Not yet verified on a device: see RELEASE_NOTES.md.

## 0. What is new in 8.0 — stronger ad blocking, YTBlock, Chrome zoom, tabs

- **Ads:** the adult pop-under chain (`wantboobs.com`, `hornystudents.com`, and the
  `click_id=pop…` tag) is refused on navigation and stopped on taps. No trash tabs.
- **YouTube:** no built-in blocker. The Extensions system (including the YTBlock extension) was removed in 13.0.
- **Zoom:** one toolbar control with two modes: whole page (scales the page layout) and text only
  (scales just the text size). Each site keeps its level for each mode.
- **Switcher:** tabs and tab groups are bigger, phone-shaped cards (2 columns on a phone,
  3 at 600 dp and wider).
- **Tab strip:** Chrome-style drag. Neighbours slide, and the tab settles before the order is saved.
- Not yet verified on a device: the zoom re-flow, the tab drag, and YTBlock's background worker.
  See RELEASE_NOTES.md.

## 0. What is new in 7.10 — keep your place, and lock it

- **Your place survives a reload or an app restart.** The page reports how far you have
  scrolled, and the app keeps the last place for each address (14 days). When the page loads
  again, the reader is put back there. It keeps trying while the content loads, for up to 30
  seconds, and stops at once if you touch the page.
- **Lock scroll position** (right sidebar, 🔒). While locked, a jump of 300 px or more upward
  that nobody's finger made is undone. Your own scrolling, with a finger or a fling, is not
  affected. The lock ends when the page changes address or when you unlock it.
- Limit: on feeds that load more posts as you scroll (such as Reddit's), the restore can only go
  as far as the posts the page loads by itself.

## 0. What is new in 7.9 — a focus can no longer move the reader up

- **A focus that moves the reader up is put back.** On hentaiforce.net and nhentai.net the
  page kept focusing the site's logo at the top, and the reader jumped to the top with it.
  Now, when a focus lands on an element above the reader and the page moved up by 150 px
  or more, the reader goes back to where it was. A finger on the element is left alone.
- The Scroll jump log records a "focus-held" entry with the calling script when a page script
  focuses an element above the reader, and a "focus-undone" entry when a jump is put back.
- No script scrolls the page on a timer or on a scroll. Gallery scrolling is untouched.

## 0. What is new in 7.8 — focus no longer scrolls the page up

- **The jump to the top is fixed at its source.** The scroll-jump log showed the page
  focusing the site's logo link (`a.navbar-brand`, at the top of the document) a few
  milliseconds after every touch, and the page jumping to the top with it. A focus
  call on an element above the reader is now taken without the scroll. Focus itself
  still moves; nothing else changes.
- Nothing scrolls the page itself. Gallery scrolling is untouched.

## 0. What is new in 7.7 — the focus that made the page jump

- **The page no longer jumps to the top on every other touch.** The WebView asks for
  focus on each touch. When it had lost focus, Chromium gave focus back to the element
  that had it and scrolled that element into view; near the top of the page that is
  a jump to the top. The page's focused element is now released whenever the WebView
  loses focus, so the regain has nothing to scroll to.
- **The Scroll jump log records touch-driven jumps too**, marked "a finger was on the
  screen". Last release it skipped them, which hid this bug.

## 0. What is new in 7.6 — a scroll jump log

- **Scroll jump log** (right sidebar, 🧭): every upward jump that no finger caused is
  recorded with the DOM changes, focus moves and viewport resizes of the two seconds
  before it. Reproduce the jump, open the log, tap **Copy**. Kept in memory only.
- The recorder only observes; it never scrolls or changes the page.

## 0.1 What is new in 7.5 — the scroll loop is gone

- **The page keeps its own scroll position.** Since 7.1 a "scroll guard" pulled the
  page back whenever it moved up without a finger on it. On nhentai and hentaiforce
  a gallery moves by itself while its images load, so the guard fought the site:
  down, up, down, up, on every scroll. The guard is removed; no script scrolls the
  page any more.
- **Hiding no longer moves the page.** Skip links and other hidden nodes use
  `visibility` instead of `display:none`, so a box above the reader can't pull the
  text under it upwards.
- **Lighter page guard.** Its rescans run at most once per 700 ms while a page is
  busy, and never read the full text of big containers.

## 0.2 What is new in 7.4 — round panels, YouTube that forgets, Chrome zoom

- **Round corners everywhere**: both sidebars are inset cards, the find bar floats,
  and every sheet, dialog and bottom sheet uses the same 22 dp radius.
- **YouTube blocklist (the YTBlock job)**: block a video, Short, channel or playlist
  permanently; the feed is scrubbed live and a blocked page is taken over. The list
  lives in the right sidebar with single undo (↺), bulk undo of what you select, and
  Undo all.
- **Chrome's zoom**: `− 100% +` walking Chrome's own ladder, remembered per site,
  reset by tapping the percentage.
- **Progress is per tab**: a half-loaded page in another tab can no longer paint its
  bar or the ✕ in the tab you switched to.
- **One ＋ on the right of the top bar**, and the folder ⋮ moved into the folder
  card's top bar with exactly four actions (add tab, colour, name, lock); the ⋮ in
  front of a card is gone.

## 0.3 What is new in 7.3 — a page that stays where you put it

- **No more bounce while reading** (nhentai, hentaiforce): the reading-position
  guard now undoes an upward teleport anywhere in the page, the root no longer
  carries `overscroll-behavior`, and the zoom re-assertion keeps the offset.
- **A pinned page can no longer appear in another tab** — it keeps running 100 000 px
  outside the container instead of sharing the paint stack.
- **Tabs & groups look like Chrome**: vertical cards with a tab bar (favicon, title,
  ✕), a group card whose bar is the group colour with its name and count.
- **Open in new tab** puts the page in a background tab that belongs to no folder.
- **Dragging inside a folder** re-orders in all eight directions and never says
  "already in that group" again.

## 0.4 What is new in 7.2 — no square on the logo, home stays home, clickadu closed

- **The square on the site logo is gone.** It was the WebView's focus ring on the
  link you just activated; links and buttons no longer draw one, and a tapped link
  is blurred instead of staying focused.
- **The start page can no longer be covered by a pinned tab's page** — the home
  overlay is pushed back to the front whenever it shows.
- **Ads:** `adv.` / `ads.` / `adserv` / `trk.` / `clickadu` and friends are ad
  destinations by rule, so `adv.clickadu.net/sklnk/…` cannot open or keep a tab.
- **Notes is gone** from the left sidebar (and its panel); saved notes stay in
  backups.
- **Dragging inside a folder works:** ⠿ handle, whole-order write on drop, and
  *Move earlier* / *Move later* in the tab menu.

## 0.1 What is new in 7.1 — a quiet page, a pin in the sidebar, a file-explorer grid

- **The blue "Skip to content" square, the coloured frames and the jump to the top
  are gone.** `browser/PageGuard.kt` hides every site skip link, keeps the blue focus
  ring off, deletes old editor overlays and accent-coloured outlines on load and on
  every mutation, and undoes a scroll that teleports to the top with no finger on the
  screen.
- **📌 Pin this tab** is the first row of the right sidebar, and flips to *Unpin*.
- **Ads cannot leave an empty tab:** popups open in the background, ad popups are
  closed where they stand, a popup that never navigates is closed after six seconds,
  and a refused ad never empties the page you are reading.
- **Tabs & groups is a file explorer:** folders (colour flap, name, N tabs, mosaic)
  and files (Chrome-shaped vertical tabs with a `📁 Group` / `📄 no folder` path line)
  in a four-column grid.

## 0.1 What is new in 7.0 — store extensions, pinned tabs, no ad tabs

- **Chrome Web Store inside Omni** (Extensions → *Chrome Web Store*, or *Install
  from link*): browse the store with a desktop user agent, and install the
  extension page you are on with one tap. `.crx` files install from the file
  picker too.
- **Pinned tabs** (long-press a tab → *Pin tab*): pinned at the front of the group,
  never slept, never hidden, and kept alive with `browser/KeepAliveScript.kt` so a
  code assistant or a game keeps working while you are in another tab.
- **No duplicate tab**: a popup that repeats the page it came from is closed again
  before it loads (the wtr-lab "another identical tab" bug).
- **No ad tab**: ad destinations, redirect chains and burn-domain TLDs are refused,
  and a tab that lands on one anyway is put back on its last good page.
- **The orange frame is gone for good**: rules written by the deleted element editor
  are retired on first start, and the page scrubber removes any of its nodes and
  inline accent-coloured outlines.
- **Zoom scales the body, not `<html>`** — a page keeps its own scroll container.

## 0.1 What is new in 6.2 — bug fixes and a real zoom

- **The orange box in the corner is deleted.** The page-element editor
  (`ElementEditor`, `ElementFrameOverlay`, `EditorScript`, `PickerScript`) is gone
  from the app; nothing is drawn over a page any more. Use **Element rules** to
  hide or restyle parts of a site.
- **No more jumps to the top**: the bookmark bar left the toolbar column (it lives
  on the start page now), the progress strip keeps its 2 dp instead of resizing the
  WebView, filter/rule changes re-inject CSS instead of reloading the page, and the
  zoom no longer relayouts it.
- **The speed dial can no longer be painted over a video**: only a tab that really
  is the start page draws it (`about:blank` popups no longer count).
- **Zoom zooms the whole site**, not just the text: CSS `zoom` on the document root,
  per-site, 25–500 %, keeps the reading position, applies to the preview sheet too.
- **"Preview page" shows the whole page**: the sheet has an exact height, so the
  WebView below the header is no longer given zero pixels.

## 0.1 What is new in 6.1 — the Chrome look

- **The long-press menu is Chrome's bottom sheet**: drag handle, site icon, the
  pressed text + address in the header, ✕ in the corner, and grouped icon rows
  (*Open* / *Copy & share* / *Image* / *Video* / *Selected text*) instead of a
  plain list dialog. "Open in incognito tab" is new.
- **Tabs and groups are four columns** (was five) with Chrome's card anatomy: a
  screenshot with a 22 dp footer (site dot, favicon, bold title, count) and a
  floating ✕/⋮; groups are folders with a 2×2 mosaic and a `+N` badge; the active
  tab wears an accent hairline.
- **Preview Page** is Chrome's preview bar: bold title, host, hairline, `⤢` and ✕.
- **No more stray box in the page corner, no more forced scroll to the top**: the
  element editor's frame and handles are native views now, and the bookmark strip
  only exists on the start page.
- **Home keeps history** (Back/Forward work after pressing Home) and the **clock
  shows seconds**.
- **Zoom is text** (tap 25 %…300 %) with A−/A+ and a 25 % floor.
- **Tabs & groups**: a tab really travels when you drag it to another cell inside
  its group; the switcher reads like a file explorer (folders + previews).
- **Harder ad blocking** (stale-gesture popups, main-frame ad hosts, click hijacks),
  **native 8-handle element editing**, and a **video downloader** with measured
  sizes, a right-side Download button and a 144p…1080p ladder that saves `.mp4`.
- **Preview Page** opens as a tall, scrollable sheet with favicon/title/domain,
  expand-into-the-originating-group and ✕.

## 0.1 What is new in 5.0

- **Fixes that matter on a phone**: long pages no longer jump back to the top, the
  stray blue square in the page corner is gone, and the start page no longer pops
  its keyboard/overlay over a video.
- **Left sidebar**: one bookmark entry, and both *Bookmark manager* and *Web
  panels* open as draggable bottom sheets; *Extensions* can install from the
  Chrome Web Store; Translate lives only in the toolbar.
- **Home button and speed dials** load in the current tab.
- **Tab strip dragging** works again (and group chips get the same fix), while the
  tab switcher can reorder a tab inside its own group.
- **Right sidebar**: desktop site is remembered **per host**, the element editor has
  eight real handles plus a full-area move surface, and the video downloader lists
  detected videos with thumbnail, title, resolution, size and a quality ladder.
- **Backups**: hourly automatic backup, 24 kept, and an optional folder picked with
  the system picker (e.g. `Download/Secret`) that receives a copy every hour.
- **Context menu**: background tabs that stay out of / inside the current group,
  no more "open and switch", and a live **Preview Page** sheet that can be
  promoted into the group it came from.

## 0.2 What is new in 4.1

- **Cyberpunk 2077 theme**: Night City blacks, neon yellow / cyan / magenta, a
  monospaced brand type and 1 dp neon hairlines on every card, chip and row. The
  theme is always dark while it is on, and it can be switched off in Settings.
- **Neon accents**: yellow, cyan, magenta, purple, lime — accents saved by older
  versions are mapped automatically.
- **Smaller, faster download**: R8 code shrinking + resource shrinking + only the
  `en`/`th` resources ship, so the release APK drops from ~5.4 MB to ~1.7 MB.
- **Crash hardening**: the web panel WebView is destroyed with the activity,
  translation never touches a dead WebView, tab reordering can no longer hit an
  empty range, and forced-redirect blocking has a trusted sign-in allow list.

## 0.1 What is new in 4.0

- **Bot checks pass.** A document-start shim gives the WebView the Chrome
  properties Cloudflare Turnstile, reCAPTCHA and hCaptcha look for.
- **Long-press always opens a menu** — image, video, link or selected text, in one
  place, with download / preview / copy / translate actions.
- **Two-row tab strip**: groups on top, the tabs of the open group below. A group
  remembers the tab you were last on, chips and tabs are both draggable, a
  dragged tab auto-scrolls at the edges, and background tabs sleep to free RAM.
- **Translation stays in the tab** and no longer goes through `translate.goog`,
  so the translated page never asks for a reCAPTCHA.
- **Right sidebar**: per-site text size 50 % – 500 %, a much larger built-in ad
  list, forced-redirect blocking and popup blocking.
- **Tabs & groups**: five-column grid where a group is one tile and a loose tab
  is one tile; open a group to rearrange it, drag a tab onto a group to file it,
  fuse two loose tabs into a new group, and add a tab outside every group.
- **Web panels**: pin mobile-sized sites (ChatGPT, WhatsApp, X, Keep, anything)
  next to the main tab from the left sidebar.

## 1. What is new in 2.0

- Chrome-like new tab page with an editable theme, accent colour and
  gradient / colour / photo background (with a dim slider), a clock, a search box
  with a **Lens** button on its left, and speed-dial groups built from bookmark
  folders.
- Speed-dial tiles with a generated thumbnail and title, an **add tile** form
  (address, title, nickname, description, folder) and per-tile edit / remove.
- Tab strip on top of the toolbar: tabs + group chips + `+`, tap to switch, `×`
  to close, closing the active tab moves to the tab on its right, tapping a
  group chip collapses or expands it.
- Toolbar, left to right: left sidebar · home · rewind · fast-forward
  (long-press jumps five pages) · reload/stop · address bar with search-history
  suggestions and a bookmark button that reopens the editor · translate · zoom
  (50 % – 500 %, per site) · tab count · right sidebar.
- Left sidebar panels: bookmarks (search by title, URL, nickname, description),
  bookmark manager, history + recently closed tabs, downloads, notes (text, link,
  image), translate, extensions, element rules, filter lists, settings.
- Right sidebar: ad-blocker switch, video downloader, share/copy/QR, element
  editor, incognito tab, find on page, install site as app, desktop mode, new
  group, reload, close all tabs.
- **New element editor** — photo-editor style: tap an element, drag one of eight
  resize handles or the dashed centre box to move it; set text, colour and fill,
  hide, remove, reorder, reset. Every change is stored as an ordinary site rule.
- **Long-press menu** — open in a new tab (outside the current group), open in a
  new tab in this group, preview the page in a sheet (expand to a tab or swipe
  away), copy link address, copy link text, download image, translate text in an
  image, copy or search the selection.
- Everything from 1.0 remains: element rules (CSS selectors and stable ids for
  YouTube / Danbooru / Reddit / WTR-Lab), tab groups, backup and restore, filter
  lists, sandboxed extensions.

## 2. The screens

| Screen | What it does |
| --- | --- |
| `MainActivity` | Tab strip, toolbar, native homepage, page WebViews, both sidebars, find bar, editor, context menu |
| `HomePageView` | Chrome-like new tab page: background, clock, search, speed dial |
| `TabStripView` | Horizontal tabs and group chips |
| `PreviewSheet` | Bottom-sheet page preview |
| `Panels` | Bookmarks, history, downloads, notes, translate, share/QR, video, zoom, install-app and homepage theme sheets |
| `BookmarksActivity` | File-manager style bookmark screen: list or grid, path bar, copy/cut/paste, multi-select, find, sort |
| `TabsActivity` | Grid of tabs and groups |
| `TabsRepository` | Tabs, groups, pinning, ordering |
| `WordLookupSheet` | Draggable sheet with search results for a long-pressed word |
| `KeepAliveScript` | Keeps a pinned tab's page running |
| `PageGuard` | Skip-link hiding, overlay scrub, scroll-jump guard |
| `RulesActivity` / `RuleEditorActivity` | Review and hand-edit the rules the editor produces |
| `FiltersActivity`, `SettingsActivity` | Filter lists, app settings |

## 3. How a rule is stored

`data/SiteRule` is the single source of truth:

```
site, label, matchType, targetId, selector, sourceUrl,
hide, remove, text, cssText, dx, dy, width, height
```

`matchType` is `css` (any selector) or one of the stable-id types
(`youtubeVideo`, `danbooruPost`, `redditPost`, `wtrlabItem`). The element editor
always writes a `css` rule with a short structural selector, so the same rule
appears in "Element rules" and can be edited by hand.

## 4. Building

```bash
./gradlew :app:assembleDebug        # debug APK
./gradlew :app:assembleRelease      # release APK (signed with keystore/)
```

CI (`.github/workflows/build.yml`) runs on every branch push:

1. `tools/rules-test` — the jsdom suite for the page scripts.
2. `:app:testDebugUnitTest`, `:app:assembleDebug`, `:app:assembleRelease`.
3. APK inspection (signature, badging, contents) written to `BUILD_INFO.md`.
4. Release upload: the `v4.1.0` release gets `OmniBrowser-4.1-release.apk` (~1.7 MB,
   R8 + resource shrinking) and `OmniBrowser-4.1-debug.apk` (installs over 2.x, 3.0
   and 4.0 with the same signing key).

`keystore/omni-release.jks` is committed on purpose so that every build of the
same version line can upgrade the previous install.

## 5. Tests

The page-facing JavaScript lives in Kotlin raw strings
(`browser/RuleScript.kt`, `ContextScript.kt`, `browser/PageZoom.kt`). `tools/rules-test` reads those strings from the source and
runs them in jsdom:

```bash
cd tools/rules-test
npm install
npm test
```

39 checks cover:

- YouTube video cards, Danbooru posts, Reddit posts and WTR-Lab items.
- CSS hide / text / colour / move / resize, highlight mode, MutationObserver.
- The legacy element picker.
- The long-press context script (link, link text, image).
- The element editor (overlay, selection, selector validity, text, style, width,
  hide, cleanup).

## 6. Privacy and sandboxing

- All app data is JSON in the app's private files directory (`data/Store.kt`).
  No account, no sync, no analytics.
- Page scripts only receive page data (element selectors, text, rects). Rules are
  validated in Kotlin (`RuleScript.parseDeclarations`, `Blocker.isSafeSelector`)
  before they are injected, so a rule cannot smuggle `url()`, `expression()`,
  `@import` or script into a page.
- The JS bridge only accepts messages from the same origin as the page, and
  extension storage is namespaced per extension.
- Extensions run only on the sites listed in their manifest, with a 1 MB storage
  cap and no access to app data.

## 7. Manifest summary

```xml
<uses-permission android:name="android.permission.INTERNET" />
<uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />
<uses-permission android:name="android.permission.WRITE_EXTERNAL_STORAGE"
    android:maxSdkVersion="28" />
```

Downloads use `DownloadManager` on Android 10+ (no storage permission needed).
