# Omni Browser 2.0

A small, private Android browser built around three ideas:

1. **You decide what a page looks like.** Hide, restyle, move, resize or rewrite
   any element and keep the change as a rule for that site.
2. **Tabs are organised, not scattered.** Tab groups, saved groups and a tab
   strip that stays visible above the toolbar.
3. **Nothing leaves the device.** Tabs, groups, bookmarks, history, notes,
   downloads and rules are plain JSON files in the app's private storage.

Package `com.omni.browser` · minSdk 26 · targetSdk 35 · Kotlin + WebView.

---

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
| `ElementEditor` | Native panel + page overlay for editing one element |
| `PreviewSheet` | Bottom-sheet page preview |
| `Panels` | Bookmarks, history, downloads, notes, translate, share/QR, video, zoom, install-app and homepage theme sheets |
| `BookmarksActivity` | Full-tab bookmark manager with folders and search |
| `TabsActivity` | Grid of tabs and groups |
| `RulesActivity` / `RuleEditorActivity` | Review and hand-edit the rules the editor produces |
| `ExtensionsActivity`, `FiltersActivity`, `SettingsActivity` | Extensions, filter lists, app settings |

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
4. Release upload: the `v2.0.1` release gets `OmniBrowser-2.0.1-release.apk` and
   `OmniBrowser-2.0.1-debug.apk` (installs over 2.0 with the same signing key).

`keystore/omni-release.jks` is committed on purpose so that every build of the
same version line can upgrade the previous install.

## 5. Tests

The page-facing JavaScript lives in Kotlin raw strings
(`browser/RuleScript.kt`, `ContextScript.kt`, `EditorScript.kt`,
`PickerScript.kt`). `tools/rules-test` reads those strings from the source and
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
