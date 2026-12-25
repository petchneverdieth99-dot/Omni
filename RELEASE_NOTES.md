# Omni Browser 14.1 — square tabs, folder groups, tab menu, group naming, pinch freeze, blank-page fix

versionCode **29**, versionName **14.1**, same key, installs over 13.0 and 14.0.

## What is new

- **Square tabs.** Switcher cards are squares (height equals width, four across as before). Tabs in
  the strip have square corners.
- **Tab groups are folders.** A group in the strip is drawn as a file-explorer folder: a small tab on
  its top-left and a body under it. An unnamed group shows its tab count as its name.
- **Tab menu.** Holding a tab opens its menu: Reload, Add tab to new group, Add tab to group…, Pin or
  Unpin, Duplicate, Copy link and Close. Dragging a tab out of the strip opens the same menu.
  "Add tab to group…" moves the tab in the background: you stay on the page you are reading, and
  the switcher does not open. Locked groups are not offered.
- **Reordering in the strip.** Any tab can be lifted and moved along the strip, not only the current one.
- **New tab group panel.** Creating a group (from the strip, the switcher, a tab dropped on a tab,
  or the tab menu) opens a panel with a name field and a colour row. A blank name is allowed; the
  group then shows its tab count, and the count updates as tabs are added and removed.
- **Blank pages.** A page that loads and paints nothing is loaded again once from a clean start.
  If it is still blank, the tab says so. Reload with an empty tab now loads the page instead of doing nothing.
- **Keyboard in dialogs.** The name panel and the input dialogs no longer open the keyboard when they
  appear. It opens only when you tap the field.
- **Pinch freeze.** Pinch-zoom a page to inspect it and the page holds still: a finger can no longer scroll
  it, and a scroll the page makes on its own is put back. You can still pan the zoomed view. Zoom back to
  the page's normal size and it scrolls again. Toolbar zoom and text size do not trigger it.
- **About line** shows the real version.

Also in this version, from 13.0: word lookup (long-press a word for a draggable search sheet), the
file-manager bookmark manager, one zoom control with whole-page and text-only modes, Extensions removed,
and the "Element rules" sidebar row removed.

## Not yet verified on a device

- Tab drag: lifting and reordering any tab, dragging out to open the menu, and horizontal scrolling of the strip.
- The folder shape of groups on different themes and text sizes.
- The blank-page retry: whether it catches the real cases, and whether it ever reloads a page that was fine.
- The group name panel and the empty-name tab count across all creation paths.
- The pinch freeze: that a pinch sets and clears it at the right scale, that the zoomed view still pans,
  and that the page holds still on sites that scroll themselves.

# Omni Browser 13.0 — word lookup, file-manager bookmarks, zoom in one control, Extensions removed

versionCode **27**, versionName **13.0**, same key, installs over 12.0.

## What is new

- **Long-press a word to look it up.** A long press on plain text selects the word under your finger
  (the highlight), copies it to the clipboard, and opens a draggable sheet with search results for it,
  like Chrome's "Search" from a text selection. Drag the sheet up for the full results, ⤢ opens them in
  a tab, ✕ closes it. Links, pictures and videos keep their own long-press menu.
- **The bookmark manager is a file manager.** It shows a list or a grid (the choice is remembered), with
  folders first. A path bar (⌂ Bookmarks › Work › Design) goes back to any folder above you. Long-press
  selects; the action bar has Select all, Copy, Cut, Rename, Move to… and Delete. Copy and Cut fill a
  clipboard that stays while you browse; open the folder you want and tap **Paste**. Pasting a folder
  that already exists there asks: Replace, Keep both, or Skip. Find searches the current folder and
  everything inside it. Sort and New folder are in the bottom bar. Built-in folders keep their names.
- **One zoom control.** The toolbar zoom has two modes, chosen on the zoom panel: **Whole page** zooms
  everything on the page, and **Text only** changes just the text size and keeps the layout. Each site
  remembers its level in each mode. The toolbar shows the level of the mode you are in (text-only is
  marked "Aa"). The separate "Text Size" row is gone.
- **Extensions are removed.** The sidebar row, the Extensions and Store screens, the extension engine,
  the YouTube blocker and the Settings entry are gone. A one-time cleanup removes their stored files.
  Old backups that contain extension data still restore; that part is ignored.
- **"Element rules" row removed from the sidebar.** The rules themselves stay in Settings → Element rules.

## Not yet verified on a device

- The word lookup: the highlight and copy on real pages, and how it sits next to the page's own text
  selection and its menu. Report any site where the wrong word is picked.
- The bookmark manager: list and grid, multi-select, Copy/Cut/Paste between folders, the conflict prompt,
  rename, path bar and sort, on a real phone.
- The merged zoom: whole-page and text-only levels on a page with a fixed layout, and that switching
  mode does not scale the text twice.

## Tests

- Build and unit tests run in CI (`:app:testDebugUnitTest :app:assembleDebug :app:assembleRelease`).
- Page-script suite (`tools/rules-test`): see the run noted in the pull request.

---

# Omni Browser 12.0 — keyboard, video downloader, Cyberpunk panels, top of page

versionCode **26**, versionName **12.0**, same key, installs over 11.0.

## What is new

- **The keyboard opens only when you tap a text box.** Closing a tab or switching tabs no longer
  brings the keyboard up in the address bar. Focus alone does not open it. While you type, the
  keyboard stays open; it closes when you press Done/Go or tap the screen outside the box.
- **Video downloader rewritten.** It finds videos the page plays and also the video streams the page
  asks for while it loads, so a stream that is not in the page source can still be found. Saves go
  to Movies/Omni and are listed under Downloads. They are `.mp4` whenever the video can be converted
  (see below).
  - HLS streams: the chosen quality is downloaded (the best one by default, not the first listed),
    segments are fetched four at a time and written in order, and AES-128 encrypted segments are
    decrypted.
  - Other containers (WebM, MKV, MOV, FLV, MPEG-TS) are copied into MP4 **without re-encoding**. This
    only works when the codecs fit MP4 (H.264/H.265/MPEG-4 video, AAC sound). When it does not, the
    original file is kept under its own extension and the message says so. Nothing is renamed to
    `.mp4` while it is still another format.
  - Progressive MP4 files resume after a dropped connection when the server allows it.
  - Not supported: DRM-protected streams (Widevine, FairPlay, SAMPLE-AES) and DASH (`.mpd`). They are
    listed with a reason and are not saved as broken files.
- **Cyberpunk 2077 look.** Panels, cards and tab chips have 45-degree cut corners, and the sheet
  headers have a short neon rule. The tab switcher keeps its 4 columns.
- **Every new page starts at the top**, on every site, like a new tab. Back and forward return to
  the place you left that page. Reload keeps the place. A page that changes its address by itself
  (an infinite feed) does not jump to the top while you read it.
- **Release workflow.** Each release is named for its own version from `app/build.gradle.kts`
  (`v12.0.0`, `OmniBrowser-12.0-*.apk`). A new version no longer overwrites an older release.
- **Cleanup.** The unused second video panel and its scan script were removed.

## Limits to know about

- The downloader does not work like 1DM for every site. Sites that hide their video behind DRM or
  a custom player with no stream the browser can see cannot be saved.
- The chamfered corners apply to panels, cards, chips and the new-tab buttons. Tab shapes with
  different top and bottom corners stay rounded.

## Not yet verified on a device

- The keyboard behaviour when closing tabs, and the address-bar focus after a tab change.
- The downloader: real HLS streams, encrypted streams, the MP4 conversion, and the Downloads entries.
- The Cyberpunk look on a real screen.
- The top-of-page behaviour on sites that restore their own scroll position, and back/forward
  returning to the saved place.

## Tests

- `tools/rules-test` (jsdom page scripts): all 152 checks pass.
- `app/src/test`: unit tests for the HLS playlist parser and the video request sniffer, run by CI.

# Omni Browser 11.0 — search suggestions and feed pages

versionCode **25**, versionName **11.0**, same key, installs over 10.0.

## What is new

- **Address-bar suggestions.** Typing in the address bar shows four sections: recent searches, online
  suggestions, history and bookmarks. The matching part of each entry is bold. Long-press a recent
  search to remove it. Searches made in a private (incognito) group are never kept.
- **Online suggestions are off by default.** Switch on "Search suggestions online" in the right sidebar
  to get them from the search engine. Only then is what you type sent to the engine.
- **Infinite feeds in pages of 20.** Switch on "Pages of 20 for infinite feeds" in the right sidebar.
  A feed shows 20 items and a numbered page bar after them. Items are never removed, and a novel or an
  article (paragraphs of text) is never paged. The switch is off by default.
- **Clear history and Reset all data** also clear the saved searches.

## Not yet verified on a device

- The address-bar suggestions and the feed pages are new code: the build and the page-script tests must
  pass in CI first, and they have not been tried on a phone.
- A same-site "next page" link (for example WTR-LAB "My Library") stays in the current tab only if the site
  opens it as a new window. The device log of that tap is still needed to confirm it.
- The reading place is put back in a tab after a reload or an app restart. The reader's scroll-loop on
  nhentai and hentaiforce is still judged from device logs.
- Text in images is not capitalized: that needs text recognition (OCR), which the app does not include.

## Tests

Page-script suite: **144 checks**, all passing. New: feed pages of 20, the page bar, a feed that grows,
turning the pager off, prose is never paged, link cards are paged, and a new page starts at the top.

---

# Omni Browser 10.0 — one long-press menu, a preview that names its page, a quieter context menu

versionCode **24**, versionName **10.0**, same key, installs over 9.0.

## What is fixed

- **One long-press menu per press.** The touch timer and the WebView's own long-click both asked for the
  menu, so a press could open two. Now the first request for a touch wins and the second is ignored.
- **The page's own context menu no longer reports the element.** It only stops the native menu over links,
  pictures and videos. The app asks the page what is under the finger, so the header and rows always agree.
- **A video with no plain address gets the video menu.** Before, a video whose source is a `blob:` address
  showed the page menu.
- **The link preview names its page.** The header shows the page title and the page's own address, not only
  the host name. Before, it showed the host until the page had loaded and gave no address line.
- **A next-page link checks the live address.** The same-site test uses the address the tab shows now, not
  the one saved when the tab last finished loading.
- Removed an unused variable from the long-press header.

## Carried over from 9.0 (unchanged)

Tabs outside a group sit in the top row; next pages on the same site stay in the tab; the long-press header
names the pressed element; the switcher has four columns, each card half the 8.0 size; "Capitalize every word"
in the right sidebar.

## Not included

- **Text inside pictures.** Capitalising words in an image needs text recognition (OCR) and a way to draw the
  result over the picture. That is not in 10.0.

## Not yet verified on a device

- The top-row tab layout and its drag, the four-column switcher, and the long-press header and preview.
- That WTR-LAB's "My Library" is a new-window request, which is the path the same-site rule covers.

## Tests

Page-script suite: **118 checks**, all passing. The long-press test now checks that the page's menu is
suppressed over links, pictures and videos and that the page reports nothing.

---

# Omni Browser 9.0 — tabs in the top row, next pages stay in the tab, honest long-press, four-up switcher

versionCode **23**, versionName **9.0**, same key, installs over 8.0.

## What is new

- **Tabs outside a group are in the top row.** They sit after the group chips, as tabs of their
  own. The second row shows the tabs of the open group, or says where the ungrouped tabs are.
  Dragging a tab reorders the ungrouped tabs in the top row, as it does inside a group.
- **A "next page" link stays in the tab.** A new window that goes to another page of the same site
  (for example WTR-LAB's "My Library") loads in the tab you are on, and the extra tab is closed.
  A link to another site still opens a new tab.
- **The long-press menu names what you pressed.** The header shows the link (YouTube video, post,
  any link), the picture, the video, or the page, with its own address on the second line. The header
  used to show only the site's host name (`youtube.com`), and the press was aimed at the wrong
  element once the page was scrolled. A press on a link also gives its preview, which uses the link.
- **The tab switcher has four columns.** Each tab and each group card is half the size of the 8.0
  card in both directions, and keeps the phone shape.
- **Every word starts with a capital.** A switch in the right sidebar, "Capitalize every word",
  capitalises the first letter of every word on every open page, including text a page loads later.
  It changes only how the text is shown: copying still gives the words as the page wrote them.

## Not included

- **Text inside pictures.** Capitalising words in an image needs text recognition (OCR) and a way to
  draw the result over the picture. That is not in 9.0.

## Not yet verified on a device

- The top-row tab layout and its drag, the four-column switcher, the long-press header, and the
  capitalised text on a real page. Please report any page or screen that looks wrong.

## Tests

Page-script suite: **119 checks**, all passing. New: the long-press script (a picture in a link, plain
text, a video, a press outside the page) and the capitalise script (on, off, twice, code kept as written).
The unit tests add the address header and the same-site rule.

---

# Omni Browser 8.0 — stronger ad blocking, YTBlock, Chrome zoom, tabs

versionCode **22**, versionName **8.0**, same key, installs over 7.10.

## What is new

- **Stronger ad blocking, no trash tabs.** The adult pop-under chain is blocked:
  `wantboobs.com`, `hornystudents.com`, `plugrush.com` and `adultadworld.com`, the
  `click_id=pop` + digit tag that these networks put on every click, and the `/sexpops`
  landing path. A pop-under tab is refused on the main frame, and a tapped link into the
  chain is stopped on the page.
- **YTBlock replaces the built-in YouTube blocklist.** The built-in blocklist is removed
  (its drawer row, the link long-press section, the page script, and the backup entries).
  On the first launch of 8.0 the app installs **YTBlock** (Chrome Web Store id
  `nedcanggplmbbgmlpcjiafgjcpdimpea`) once. If the install fails, the app says why and tries
  again on the next launch; you can also install it from the Store. Your old blocklist file
  (`youtube_blocks.json`) stays on the device, unused.
- **Chrome-style zoom.** Zoom changes the page's layout width, as Chrome does, so columns
  re-flow: 50 % shows more columns, 150 % fewer. The page's own viewport is kept for 100 %.
  The steps are Chrome's ladder (25 … 500 %).
- **Bigger switcher tiles.** Tabs and tab groups are tall, phone-shaped cards: 2 columns on a
  phone, 3 at 600 dp and wider.
- **Chrome-style tab drag.** A tab follows the finger, its neighbours slide out of the way, and
  the tab settles into its slot before the new order is saved. A cancelled drag glides back.

## Not yet verified on a device

- The zoom re-flow and the tab drag have been written and reasoned through, but not yet
  compared with Chrome on a phone. Please report any page that does not re-flow like Chrome.
- YTBlock is installed through the app's extension engine. That engine runs content scripts;
  YTBlock's background worker may not run. Please report whether YouTube blocking works.

## Limit

Restoring a reading place works on the posts a page has loaded. On a feed that loads more as
you scroll, a place far down (for example the 14,677th post) is reached only once the page has
loaded those posts again.

## Tests

Page-script suite: **104 checks**, all passing. The YouTube checks were removed with the
built-in blocklist. The zoom checks and the new pop-under checks were added.

---

# Omni Browser 7.10 — keep your place, and lock it

versionCode **21**, versionName **7.10**, same key, installs over 7.9.

## What is new

- **The place is kept.** The page reports its scroll position; the app keeps it per address for
  14 days and puts the reader back after a reload or an app restart. It keeps trying while the
  content loads (up to 30 s) and stops as soon as the reader touches the page. A place is never
  saved while it is being put back, so a short page cannot overwrite it.
- **Lock scroll position** in the right sidebar. While locked, an upward jump of 300 px or more
  that no finger made is undone. Normal scrolling and flings are unaffected. A new address ends
  the lock.

## Limit (7.10)

On feeds that load more as you scroll, the restore only reaches the posts the page loads by
itself. Reaching a place far down such a feed (for example the 14,677th post) needs the page to
load those posts again first.

## Tests

Page-script suite: **119 checks**, all passing. New: the place is reported; it is not saved
while being put back; the put-back waits for content; a touch stops it; the lock undoes a
300 px upward jump but keeps small moves and the reader's own scrolling; a new address ends the lock.
# Omni Browser 7.9 — a focus can no longer move the reader up

versionCode **20**, versionName **7.9**, same key, installs over 7.8.

## 1. What happened

7.8 did not fix it. The scroll-jump log from the 7.8 build still showed
`a.navbar-brand` (the site logo) focused before every jump. The focus hold in 7.8 applies only
to a `focus()` call that goes through the page's `HTMLElement.prototype.focus`; the log shows
the focus still happens, so it comes from somewhere 7.8 does not cover.

## 2. The fix

- When a focus lands on an element above the reader and the page then moves up by 150 px or
  more, the reader is put back to its last known position. This does not depend on what made
  the focus. A finger on the element is left alone.
- The Scroll jump log now shows "focus-held" (a page `focus()` call on an element above the
  reader, with the calling script) and "focus-undone" (a jump that was put back).

## Tests

Page-script suite: **108 checks**, all passing. New: a focus on the logo puts the reader back;
a move under 150 px is left alone; a focus on screen is left alone; a finger on the element is
not overruled.

## Honest limits

Verified in jsdom, which cannot scroll, and from the log. The sandbox cannot run Android or
reach the sites. If it still jumps, send the Scroll jump log text: the "focus-undone" and
"focus-held" entries will show whether the restore ran and which script focused the logo.
# Omni Browser 7.8 — focus no longer scrolls the page up

versionCode **19**, versionName **7.8**, same key, installs over 7.7.

## 1. What the scroll-jump log showed (7.7 build, hentaiforce.net)

Every jump was recorded while `a.navbar-brand` (the site logo, at the top of the document)
was the focused element. The page went to position 0 a few milliseconds after a touch,
on alternate touches. The page's own script was focusing the logo; a focus call scrolls
the element into view. Blurring the page on WebView focus loss (7.7) did not stop the
page from focusing the logo again.

## 2. The fix

- A focus call on an element that is entirely above the viewport is taken without the
  scroll (`preventScroll`). Focus still moves; only the scroll is held.
- Focus on an element that is on screen behaves as before.
- No script scrolls the page. Gallery scrolling is untouched.

## Tests

Page-script suite: **104 checks**, all passing. New: a focus call on the logo above the
reader is taken without a scroll; a link on screen keeps the browser's own behaviour.

## Honest limits

This was verified from the log and in jsdom, which cannot scroll. The sandbox cannot run
Android or reach the sites. If it still jumps, open the Scroll jump log, tap Copy, and send
the text: the entries will show whether the jump still follows a focus.
# Omni Browser 7.7 — no more jump to the top on every other touch

versionCode **18**, versionName **7.7**, same key, installs over 7.6.

## 1. What was happening

The page jumped to the top on every other touch, including a plain tap. The WebView
asks for focus on each touch-down. When it had lost focus, Chromium restores focus to
the element that had it and scrolls that element into view. If that element is near
the top of the page, the page jumps to the top. Alternating touches cause it because
focus is only lost and regained every other time.

## 2. The fix

- When the WebView loses focus, the page's focused element is blurred. The next focus
  restore then has nothing to scroll to.
- The Scroll jump log records upward jumps made with a finger on the screen as well,
  flagged "a finger was on the screen". Version 7.6 skipped them, which hid this bug.

## Tests

Page-script suite: **101 checks**, all passing. New checks: a touch-driven jump is
reported and flagged, and releasing focus leaves no element focused.

## Honest limits

The cause was worked out from how the WebView behaves, not reproduced on a phone (the
sandbox cannot run Android or reach the sites). Please check on the device: scroll and
tap several times on the reader. If it still jumps, open the Scroll jump log, tap
Copy, and send the text.
# Omni Browser 7.6 — a scroll jump log, to find the upward jump on the device

versionCode **17**, versionName **7.6**, same key, installs over 7.5.

## 1. Why this release exists

7.5 removed the scroll guard, but the page still moves up on its own on nhentai
and hentaiforce: an instant jump, with no reload and no navigation, on the reader
and on the listing pages, in a normal tab. The code paths that scroll, reload or
navigate were checked one by one and none of them makes that move, so the cause
sits in what changes the page's layout just before the jump. Guessing a fourth
time would not be honest. This release records it instead.

## 2. The Scroll jump log

- A recorder in every page **only observes**. When the page moves up by at least
  150 px with no finger on it, right after it was moving down, it sends a report
  to the app: how far it moved, how long ago the last touch was, what has focus,
  the page height and viewport, and the DOM changes of the 1.5 seconds before
  (nodes added or removed, and style, class or hidden attributes changed).
- The reports are kept **in memory only**: the last 60, never written to disk and
  never sent anywhere. They are cleared when the app is closed.
- Open it from the **right sidebar → 🧭 Scroll jump log**. **Copy** puts the whole
  log on the clipboard; **Clear** empties it.

## 3. What to do

Open the nhentai or hentaiforce page, scroll until it jumps, open the log, tap
**Copy**, and send the text. The entry shows which element changed right before the
jump, and that is the piece that will be fixed.

## Tests

Page-script suite: **98 checks**, all passing. Three new checks cover the recorder:
a jump with no finger is reported and names the DOM change, the recorder never
scrolls, and a jump made with a finger on the screen is not reported.

## Honest limits

The recorder runs on the page, so it adds passive listeners and a mutation observer
to every page. Its cost is small, but it is still work. It is removed again once the
cause is fixed.
# Omni Browser 7.5 — the scroll loop on nhentai and hentaiforce is gone

versionCode **16**, versionName **7.5**, same key, installs over 7.4.

## 1. Nothing scrolls the page any more

Since 7.1, a "page guard" watched the scroll position and put it back whenever the page
moved up without a finger on it (7.3 widened it to the whole page). On nhentai and
hentaiforce a gallery moves by itself while its images load and re-lays out, so the
guard "corrected" a move the reader never made. The site reacted to the correction,
and the page went down, up, down, up on every scroll. That is the loop you saw.

The guard's scroll code is removed. No injected script calls `scrollTo` now (zoom still
keeps the reading position when you change it, and nothing else touches it). The page
scrolls exactly as it does in Chrome.

## 2. Hiding a node does not move the page

Skip links were hidden with `display: none` after load. That takes a box out of the
flow, and when the box sits above the reader the text under it jumps. They are hidden
with `visibility: hidden` and `pointer-events: none` now, so the layout stays put. The
stylesheet still removes skip links that were there before the first paint, which
cannot move anything.

## 3. A calmer page guard

- The guard rescans at most once per 700 ms while a page is busy (it was 250 ms).
- Text is read only from short, shallow nodes, not from the whole body of a gallery.
- Preview badges are checked as leaves only.

## Tests

Page-script suite: **93 checks**, all passing. The three scroll checks now assert the
opposite of 7.1 and 7.3: a page that moves up on its own is left alone, and repeated
down/up moves never call `scrollTo`.

## Note

The sandbox cannot reach nhentai or hentaiforce, so this was verified by reading the
scripts and by the jsdom suite, not by scrolling those sites. Please confirm on the
phone; if a site still jumps, tell me the page and what it did.

# Omni Browser 7.4 — every panel round, YouTube that forgets, Chrome zoom, per-tab progress, one ＋ on the right

versionCode **15**, versionName **7.4**, same key, installs over 7.3.

## 1. Every panel has round corners

There is one radius in Omni now — 22 dp — and every panel wears it:

- the **left and right sidebars** are cards inset 6 dp from the edge, round on all
  four sides, instead of full-height rectangles;
- the **find-on-page bar** floats as a rounded strip;
- every **sheet** built by the panel system (bookmarks, history, downloads, videos,
  translate, extensions, store, zoom, the link long-press menu, the page preview,
  the live preview, the YouTube blocklist) paints its own rounded background and
  clips its content to the corners (`Ui.roundPanel`);
- **dialogs and bottom sheets** get the same shape from the theme
  (`Shape.Omni.Panel`), so Material's 28 dp default cannot leak a different corner
  into one screen;
- the tab and folder cards keep Chrome's 12 dp, the tab-bar strip its own 9 dp.

## 2. YouTube can forget anything — permanently (the YTBlock job)

A blocklist of its own, in the right sidebar:

- **Block** a video, a Short, a channel or a playlist — from a long-press on any
  YouTube link (the long-press menu grew a **YouTube** section), from the page you
  are on, or by pasting a link into the panel.
- **Nothing comes back.** On a blocked `/watch?v=`, `/shorts/`, channel page or
  playlist the player is hidden before it can paint, every `<video>` is paused and
  muted, and an Omni panel explains what was blocked and offers **Undo**.
- **The feed is scrubbed**: every card that links to a blocked id is hidden — home
  shelves, search results, the recommendation sidebar, Shorts reels, channel rows
  and the guide's channel entries. A MutationObserver keeps it clean while YouTube
  streams more content in, and `yt-navigate-finish` re-runs it on every in-place
  navigation.
- **The list, on the right**: `⛔ Blocked on YouTube (N)` opens the panel with a
  search field, a line per blocked item, **↺** to undo one (or long-press), a
  **checkbox** per line for **bulk undo of the ones you picked**, and **Undo all**.
  Blocks never expire on their own.
- The list is JSON in the app's private files (`youtube_blocks.json`), so it
  survives restarts, and it is rebuilt into the page script on every YouTube load.

## 3. Zoom, the way Chrome does it

`−  100%  +` in a Chrome-shaped control on the toolbar:

- **−** and **+** walk Chrome's own ladder — 25 · 33 · 40 · 50 · 67 · 75 · 80 · 90 ·
  **100** · 110 · 125 · 150 · 175 · 200 · 250 · 300 · 400 · 500 — never an
  arbitrary number;
- tapping the percentage resets **this site** to 100 %, as does long-pressing the
  toolbar button;
- the level is **remembered per website**, applies to the whole page (text, images,
  players) and takes effect without a reload — and the toolbar button always shows
  the level of the site you are on.

## 4. Progress belongs to a tab, not to the window

Loading is now tracked **per tab** (`tabLoading` / `tabProgress`):

- a page that is half way through loading in another tab can no longer paint its
  progress bar (or leave the ✕ on the reload button) in the tab you switched to;
- coming back to a tab that is still loading shows **its** progress, and coming back
  to a finished one shows a clean bar and ⟳;
- closing a tab forgets its progress, so nothing stale can be repainted later.

## 5. One ＋ on the right, and a folder menu where it belongs

- The **new-tab button moved to the right end of the top bar**, opposite the groups,
  pinned outside the scrolling row: it never scrolls away. A long press on it makes
  a new folder (the old ＋ inside the group row is gone, so there is exactly one ＋).
- In **Tabs & Groups**, the folder's ⋮ moved **into the card's own top bar, top-right**
  and is now the four folder actions: **1 Add new tab · 2 Change folder color ·
  3 Change folder name · 4 Lock folder** (or Unlock). "More…" still reaches the
  long-press menu (open the folder, close everything inside).
- The ⋮ that floated **in front of** a tab card is gone: the ⠿ in its tab bar is the
  tab's menu and a long-press anywhere on the card still starts the drag, so nothing
  covers the preview.

## Verification

CI run **51415414270** is green end to end: page-script suite **93/93**, the unit
tests, `assembleDebug`, `assembleRelease` with R8, the R8 keep-check, the APK
inspection and the published `v7.4.0` release. `OmniBrowser-7.4-release.apk` is
**1,791,800 B**, the debug build **6,236,775 B**.

Page-script suite: **93 checks** (the new ones hide a blocked video, its sidebar
copy, a blocked Short and a blocked channel card while leaving the clean ones
visible; take over a blocked watch page, Short page and channel page; prove an
unblocked page is untouched; hide a card that arrives later through the
MutationObserver; and check that the zoom ladder is exactly Chrome's).

# Omni Browser 7.3 — no scroll snap-back, pinned pages stay out of sight, Chrome cards, a real drop inside a folder

versionCode **14**, versionName **7.3**, same key, installs over 7.2.

## Verification

CI run **51403674064** is green end to end: page-script suite **66/66** (the new
checks undo an upward jump mid-chapter, leave a downward read alone, and keep the
"teleport to the top" case), `:app:testDebugUnitTest`, `assembleDebug`,
`assembleRelease` with R8, the R8 keep-check, the APK inspection and the published
`v7.3.0` release. `OmniBrowser-7.3-release.apk` is **1,779,352 B**, debug
**6,213,258 B**.

## 1. The page bouncing back up while you read (nhentai, hentaiforce)

Three things could move a gallery under your thumb, and all three are handled:

- **The guard fired only near the very top.** It now undoes an *upward teleport*
  anywhere in the page: a jump of more than 150 px that happens in one event, with
  no touch for 700 ms, is put back to where you were. Downward reading is never
  touched, a fling moves in small steps so it never trips, a swipe cancels a pending
  restore, and the guard stands down after three restores in ten seconds. Two new
  jsdom checks prove it: the mid-chapter jump is undone, the downward read is left
  alone.
- **No more `overscroll-behavior-y: contain` on the root.** On Android WebView that
  property can make a gallery's own scrolling snap back; it was only there to stop
  pull-to-refresh chaining, which the guard above now covers.
- **The zoom re-assertion keeps the offset.** The 450 ms retry that re-applies a
  page's zoom now captures the scroll position first and restores it, so it can
  never look like a jump either.

## 2. A pinned tab's page showing in another tab

Pinned WebViews stay attached and visible so their pages keep running — which also
put them in the same paint stack as the tab you were reading, so a page with a
transparent background showed the pinned page *through* it. `applyLayerOrder()` is
now the single place that decides what is on screen:

- the active tab: visible, at its normal position, brought to the front;
- a pinned tab that is not active: still attached and still visible to Chromium, but
  **parked 100 000 px outside** the container — it keeps running and cannot paint
  over anything;
- every other tab: hidden, as before;
- the start page: always the top-most child while it is showing.

## 3. Tabs & groups: Chrome's cards

- Cards are **vertical rectangles** (192 dp in the four-column grid) with Chrome's
  uniform 12 dp rounding, a tab bar carrying the favicon, the title and the ✕, and
  the page thumbnail filling the rest — no path line, no footer.
- A **group card is Chrome's group card**: its whole bar is painted in the group
  colour, the name sits in white and the number of tabs on the right of that bar; the
  body is the two-by-two mosaic of what is inside.
- The ⠿ drag handle and the ⋮ menu live in that same bar, so the shape stays Chrome's.

## 4. "Open in new tab" opens one background tab, outside every folder

The context menu's **Open in new tab** now creates the tab

- **in the background** — you stay exactly on the page you are reading;
- **outside the current group and outside every other one**: a single tab with no
  folder at all, which the *Tabs & groups* grid shows as a loose tab.

## 5. Dragging a tab inside a folder, in any direction

The "Tab is already in that group" notification was a branch-order bug: inside a
folder every card carries the folder, so a tab dropped on another tab fell through to
"join that folder" instead of "re-order". The drop now decides in this order:

1. **tab on tab in the same folder** → the whole new order is written in one go
   (`reorderGroup` / `reorderLooseTabs`), with a "Moved to position N" toast;
2. **tab on tab in another folder** (or on a loose tab) → a new folder with both;
3. **tab on a folder card** → joins that folder (silent when it is already inside);
4. **folder on folder** → merge.

The card travels in all eight directions of the grid, live, just like dragging a tab
in the tab strip.

# Omni Browser 7.2 — no square on the logo, no pinned page on the start screen, clickadu closed, drag inside a folder

7.2 answers five things you could see (and one you could not drag). versionCode
**13**, versionName **7.2**, same key, installs over 7.1.

## Verification

CI run **51391317105** is green end to end: page-script suite **63/63** (four new
checks for the focus guard — it runs, a tapped logo link does not keep focus, a text
field keeps its own, a focused skip link is hidden outright), `:app:testDebugUnitTest`
(the new clickadu + `adv.` subdomain cases, and `advocate.com` / `adidas.com` /
`example.com/ads/` asserted as allowed), `assembleDebug`, `assembleRelease` with R8,
the R8 keep-check, the APK inspection and the published `v7.2.0` release.
`OmniBrowser-7.2-release.apk` is **1,779,676 B**, debug **6,213,886 B**.

## 1. The square that appeared on the site's logo after a tap

It was a **focus ring**, not an overlay: the WebView keeps the link it just
activated focused (very often the site's logo, which is the link home), and paints
its default focus rectangle around it. `PageGuard` now:

- removes the focus ring from links, buttons, `[tabindex]` targets, labels and
  `[role=link]`/`[role=button]` elements in CSS, for both `:focus` and
  `:focus-visible` (text fields keep theirs — there you need to see where you type);
- blurs an activated link/button a moment after the tap (never a text field);
- hides a skip/reader-only node the instant it takes focus, instead of letting it
  paint itself as a blue box in the corner.

## 2. The start page showing a pinned tab's page

The start page is the first child of the WebView container. A pinned tab's WebView
is created later and kept visible so its page keeps running, so it is drawn *on
top of* the start page — that is why the home screen showed the pinned page.
Every path that shows the start page (Home button, a start-page tab, session
restore) and every path that pushes a tab view forward now calls `keepHomeOnTop()`,
so the start page is always the top-most child while it is showing. The pinned
WebView stays attached and visible behind it, so the keep-alive is unaffected.

## 3. Ads: `adv.clickadu.net` and its family

- **Subdomain rule.** Any host that starts with `adv.`, `ads.`, `adx.`, `adserv`,
  `adserver.`, `trk.`, `click.`, `clicks.`, `popunder.`, `popads.`, `adclick.` or
  `ad-delivery.` is an ad destination — `adv.clickadu.net` (the tab that was still
  trashing the session) is caught by the rule, not by one hard-coded name.
- **clickadu itself** is in the known-network list (`.com`, `.net`, `.org`, the
  `sklnk.` host) and in the built-in filter list, together with `/sklnk/`,
  adsterra's real ad domains, `zeropark`, `voluum` and the gambling networks that
  buy those popunders.
- **Nothing is left on screen.** A popup that goes to an ad is closed where it
  stands; the page you are reading is never emptied; a refused ad never leaves an
  empty tab behind (this is the 7.1 behaviour, still covered by the tests).
- **Tests** pin the exact URL you reported as blocked, and pin `advocate.com`,
  `adidas.com` and `example.com/ads/` as *allowed*, so the rule cannot grow into a
  site blocker.

## 4. Notes removed from the sidebar

The **Notes** row is gone from the left sidebar, with its panel and its image
picker. The repository stays so notes already saved are still carried by a backup
and restored; there is simply no UI for them any more. The sidebar's subtitle now
reads *Bookmarks · history · downloads*.

## 5. Dragging a tab inside a folder, for real

Inside a folder the card now travels with your finger and the **whole new order is
written in one go** (`TabsRepository.reorderGroup` / `reorderLooseTabs`), so a drop
can no longer be half-applied:

- a **⠿ drag handle** on every card starts the drag with one touch (long-press on
  the card works too);
- the same live reorder works for the tabs that live outside every folder;
- the tab's ⋮ menu gained **Move earlier** and **Move later** as a certain, one-tap
  alternative that writes the same order;
- the toast tells you the new position, and the tab strip follows immediately.

# Omni Browser 7.1 — the page stops moving, and the tab grid looks like a file explorer

7.1 is a "what is still on my screen" release: the blue "Skip to content" square in
the corner, the frames an old element edit used to leave behind, and the page
jumping back to the top are all gone; the sidebar can pin the tab you are on; an ad
can no longer leave you on an empty page; and *Tabs & groups* now reads like a file
explorer — folders and files in a four-column grid of vertical Chrome-shaped tabs.
versionCode **12**, versionName **7.1**, same key, installs over 7.0.

## Verification

CI runs **51382756385** and **51383755963** are green end to end: the page-script
suite (**59/59**, ten new checks for the page guard — skip link hidden and taken out
of the tab order, old editor overlay removed, rule preview mark removed, accent
outline dropped, the page kept, the stylesheet installed, and the scroll guard
restoring a teleported offset), `:app:testDebugUnitTest`, `assembleDebug`,
`assembleRelease` with R8, the R8 keep-check, the APK inspection and the published
`v7.1.0` release. `OmniBrowser-7.1-release.apk` is **1,779,520 B**, debug
**6,213,458 B**.

## 1. Nothing that should not be on the page stays on the page

The blue square with **"Skip to content"** is not Omni's — it is the *site's*
skip-navigation link. It is meant to be invisible until a keyboard focuses it, but
inside a WebView it often ends up painted in the top-left corner with the browser's
blue focus ring around it, and its entire job is to move the page. `PageGuard` now:

- hides every skip link (`a[href^="#"]` whose class, id, text or `aria-label` says
  skip / screen-reader / sr-only / visually-hidden), takes it out of the tab order
  and blurs it if it somehow has focus;
- removes the blue focus ring (`*:focus:not(:focus-visible)` keeps the ring for real
  keyboard focus, which is what it is for);
- deletes any overlay the deleted element editor or a rule preview left behind —
  `__omni_editor_root`, the `omni-picker-*` nodes, `data-omni-*` markers, the
  "Omni match" chip — and strips inline outlines, borders and box-shadows painted in
  the old accent colours (`#fcee0a`, `#00e5a0`) on load, on every mutation, and four
  more times over the first nine seconds;
- **undoes a teleport to the top.** A scroll that jumps more than 150 px upwards in
  one event, lands near the top with no finger on the screen for 700 ms, is treated
  as the page moving itself and the previous offset is restored. A fling, a swipe, a
  wheel or a key press always counts as "the reader meant it" — so scrolling up to
  the start of a chapter still works.

## 2. Pin the current tab from the right sidebar

The right sidebar now opens with **📌 Pin this tab**. It toggles the tab you are
reading, then changes itself to **📌 Unpin this tab**; the row also reflects the
state whenever the sidebar is opened or the chrome refreshes. Same mechanism as the
tab long-press: the tab moves to the front of its folder, keeps its WebView alive,
is skipped by sleep and by "close all", and survives a restart.

## 3. An ad can no longer leave you on an empty tab

7.0 blocked the ad *page*; 7.1 fixes what was left on screen afterwards:

- **A popup is not a tab any more.** `window.open` now creates its tab in the
  background: you keep the page you were reading. The tab comes to the front only
  when it actually loads a real page.
- **An ad popup is closed where it stands** — no empty "New tab" is left behind, and
  you are never switched to it.
- **A popup that never navigates is closed** after six seconds, so a blocked ad
  cannot leave a dangling tab at all. A popup that wrote its own document (a payment
  window, an OAuth box) counts as content and is kept.
- **The tab you are on is never emptied.** When an ad navigation is refused while
  your page is still loaded, nothing happens except a one-line toast. Only if the ad
  had already wiped the tab is the last good page restored — and if there is none,
  history goes back one step instead of showing a blank page.

## 4. A finished edit leaves nothing behind

The element editor itself was deleted in 6.2; what could still survive an edit was
*page-side*: a rule preview outline and its "Omni match" chip stayed until the next
reload, and an old editor overlay could be re-created by the page. Now the preview
clears itself after six seconds, `window.__omniClearMarks()` clears it on demand,
`PageGuard` sweeps the same nodes and markers on every load and every mutation, and
the eight resize handles an older build drew can no longer come back — their host
node and their accent colour are both removed.

## 5. Tabs & groups, as a file explorer with Chrome-shaped tabs

The switcher keeps its four-column grid and now speaks the same language as a file
manager:

- **A group is a folder**: a colour flap at the top-left, the folder name, "N tabs",
  and a two-by-two mosaic of what is inside, in a **vertical rectangle** cell.
- **A tab is a file**: the Chrome tab shape — rounded at the top, nearly square at
  the bottom — with the favicon and title in the tab bar, the page preview in the
  body, and a path line at the bottom: `📁 Group name`, `📄 no folder`, or
  `📌 pinned`.
- The toolbar says *N folders · M tabs outside folders*, and inside a folder
  *N tabs in this folder*. Menus follow: *Open folder*, *Move to folder…*,
  *Pin this tab*, and a long-press on any card opens the same menu the ⋮ does.
- Cards are taller (158 dp) so a tab really is a vertical rectangle; the "＋ New tab"
  tile is drawn in the same tab shape.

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

- CI runs **51370642739**, **51371465891** and **51373761007** are green: page-script suite 49/49, `:app:testDebugUnitTest`
  (data model, rule logic, `PageZoomTest`, the new
  `ExtensionInstallTest`), `assembleDebug`, `assembleRelease` with R8, the R8
  keep-check, the APK inspection and the published release. Release APK
  `OmniBrowser-7.0-release.apk` is **1,775,532 B**, debug **6,208,070 B**.
- The jsdom suite is now **49 checks**: the pinned-tab keep-alive adds seven of
  them (runs without throwing, hides itself from `document.hidden`,
  `visibilityState` reports visible, the once-only flag, the `requestAnimationFrame`
  fallback, animation ids, and the swallowed `visibilitychange`), and the zoom
  checks moved to the body.
- `BlockerRulesTest` runs the ad decisions on the three URLs that were opening
  tabs (tsyndicate's `/api/v1/direct/`, `routhskabaka.cyou`, `pm8club.com`'s
  `?inviteCode=`) and on the pages that must keep loading (nhentai, wtr-lab,
  Google, a forum's own `register?inviteCode=` link).
- `ExtensionInstallTest` covers the store-link parser: modern
  `chromewebstore.google.com/detail/...`, legacy `chrome.google.com/webstore/...`,
  a `clients2.google.com` CRX link, a bare id, and the junk cases that must be
  rejected.

## Honest limits

- **No Android device here.** The compiler, the JVM unit tests, the jsdom suite
  and code review are what prove this build, not a thumb on a phone. Worth checking
  on your device: a pinned Arena tab still streaming while you read a novel, an
  extension installed from the store, and nhentai scrolling with the old rules
  retired.
- **Extensions are not Chromium extensions.** Content scripts (js/css) and
  `chrome.storage` work; background service workers, `webRequest`,
  `declarativeNetRequest` and the rest of `chrome.*` do not exist inside a WebView.
  Every installed extension lists exactly what it cannot use.
- **A hidden WebView is never painted by Chromium.** The keep-alive keeps a pinned
  page's timers, sockets and animation loops running; it cannot make an offscreen
  page draw. That is an Android WebView limit, not a setting.
- **Ad blocking is a filter, not a wall.** Networks that rotate a fresh domain per
  visitor can still slip one hop; the rescue puts the tab back. Add a uBlock or
  Adblock list under *Ad & tracker filters* for the widest coverage.
- **DRM video still cannot be downloaded** — the downloader lists what the page
  exposes and refuses the rest rather than saving a broken file.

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

### Verification (at that release)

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

### Honest limits (at that release)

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

### Verification (at that release)

- Page scripts: `cd tools/rules-test && npm test` → **53/53 checks**.
- Unit tests: `:app:testDebugUnitTest`.
- Release APK: `:app:assembleRelease` with R8, inspected (signature + badging) by
  the workflow; details land in `BUILD_INFO.md`.

### Honest limits (at that release)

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

### Verification (at that release)

- Page scripts: `cd tools/rules-test && npm test` → **53/53 checks** (14 new for
  the stealth shim and the ad guard).
- Unit tests: `:app:testDebugUnitTest`.
- APK and signature details are in `BUILD_INFO.md`, written by the successful run.

### Honest limits (at that release)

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
