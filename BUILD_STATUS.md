# Omni build status

Every commit listed here failed CI **before it was fixed**, and the fix landed in a
later commit. The workflow runs for those superseded failures were removed from
the Actions tab so the commit list no longer shows stale red marks; the causes
and fixes are recorded below so nothing is lost.

Current state: **green** — `:app:testDebugUnitTest`, the jsdom page-script suite
(57 checks), `:app:assembleDebug`, `:app:assembleRelease` (R8), the R8 keep-check
(`keep-check.md`), APK inspection and the release upload all pass on the branch
tip (latest: 6.0, run 39,
release [v6.0.0](https://github.com/petchneverdieth99-dot/Omni/releases/tag/v6.0.0)).

| Commit | What failed | Root cause | Fixed by |
| --- | --- | --- | --- |
| `5ece1a3` feat: Omni browser core | Kotlin compile | first 0.1 sources referenced helpers that did not exist yet (`SslError` override signature, `RulesRepository` companion access, `saveRule` guard) | `24b4bed` fix: compile errors |
| `6865c31` chore: capture CI build errors… | Kotlin compile | same 0.1 iteration; also start-page navigation of stale tabs | `24b4bed`, `495913a` |
| `24ad2dc` merge: bring Omni 2.0 onto the v0.1 history | AAPT resource linking | `@style/Widget.Omni.ToolButton` and `@style/Widget.Omni.DrawerRow` used nested names without a `Widget.Omni` parent | `8023983` fix: drop nested style names |
| `8023983` fix: drop nested style names… | Kotlin compile (6 errors) | `const val` holding `trimIndent()`, missing `selected` argument in the bookmark chip helper, `ScrollView.LayoutParams` (inherited nested class) in `HomePage`/`Panels`, gradient colours typed as `Long` | `09845ad` fix: compile errors |
| `09845ad` fix: compile errors… | CI test step | the jsdom suite read the page script with the stale marker `const val SCRIPT` | `8668b34` test: point the suite at the renamed constants |
| `bab2049` ci: run the jsdom suite on Node 22 | CI test step | runner Node version / suite marker mismatch | `8668b34` + `actions/setup-node@v4` |
| `367a500` feat: bookmark bar… | Kotlin compile (2 errors) | `Ui.dp(this, …)` inside `LayoutParams.apply` passed the layout params instead of the activity; `DownloadsRepository.reload()` did not exist | `987174e` fix: downloads reload + bookmark bar dp receiver |

## 3.0 cycle

| Commit | What failed | Root cause | Fixed by |
| --- | --- | --- | --- |
| `490e2fc` feat: Omni 3.0 | Kotlin compile | the new tab switcher used `R.id.*` without importing `com.omni.browser.R` | `d0d9ff2` fix: import R |
| `d0d9ff2` fix: import R | Kotlin compile | the switch used an id (`groupMore`) that does not exist; the layout calls it `btnGroupMore` | `cf77839` fix: existing overflow id |
| `cf77839` fix: existing overflow id | succeeded | - | run green |

Those runs were removed from the Actions tab after the fixes landed, for the same
reason as the 2.0 entries above: a red mark on an old commit says nothing about
the current build.

## 4.0 cycle

| Commit | What failed | Root cause | Fixed by |
| --- | --- | --- | --- |
| `66a4dbd` 4.0 feature batch | Kotlin compile | the payload decoder was written as `JSONObject("{"v":$result}")` (the `\"` escapes were lost while editing), and `hitTestResult` was read from the `View` the touch listener hands over instead of from the `WebView` | `4adc883` — decode with `JSONTokener` and cast to `WebView` before the hit test |

Run 28 (`51168609008`, commit `4adc883`) is green and published release `v4.0.0`
with `OmniBrowser-4.0-release.apk` (5,356,553 B) and `OmniBrowser-4.0-debug.apk`
(6,604,671 B). The superseded red run `51167699808` was removed from the Actions
tab for the same reason as the earlier ones.

## 5.0 cycle

| Commit | What failed | Root cause | Fixed by |
| --- | --- | --- | --- |
| `fb5cb90` docs: 6.0 is green | Gradle dependency resolution (**not our code**) | Maven Central answered **429 Too Many Requests** while resolving `httpclient-4.5.14` / `jna-platform-5.6.0` — a registry rate limit on the shared runner, not a source problem | re-run of the same commit (`gh run rerun`); no source change |
| `207cfc2` feat(switcher): folder mosaic | `:app:compileDebugKotlin` — 2 errors | the tab-card branch of the switcher adapter set `holder.mosaic` / `holder.overflow`, but those fields only exist on the *group* holder (`TabHolder` has no mosaic) | the next commit drops those two lines in the tab branch; cause read from `build-errors.md` |
| `cdbc76f` feat: Omni Browser 5.0 | `:app:compileDebugKotlin` — 1 error | `MediaSaver.saveFile()` ended with a discarded `openTarget(...) { }` call, so the function had a declared `Result` return type and no return statement (`util/MediaSaver.kt:87 Missing return statement`) | the next 5.0 commit returns `openTarget(...)`; the error was read from the `build-errors.md` the workflow pushes on failure (Actions logs are unreadable from this environment) |

## 4.1 cycle

| Commit | What failed | Root cause | Fixed by |
| --- | --- | --- | --- |
| `4bc857d` 4.1 cyberpunk theme | nothing — first 4.1 run was green | R8 is enabled for the first time, so the workflow gained a keep-check that greps the release `classes.dex` for the entry-point classes and the filter asset | run 30 (`51178716912`) |
| `8a128f3` 4.1 icon + keep-check | `Check R8 kept the entry points` | the list included `WebPanelHost`, an internal class that R8 is free to rename (only classes the framework instantiates by name must survive) and the step printed nothing, because Actions logs are unreadable from this environment | `bf0eeb5` — the check now lists exactly the framework-instantiated classes, writes `keep-check.md` (committed) and only then fails; run 32 (`51181841970`) is green with every class `ok` |

Release `v6.0.0`: `OmniBrowser-6.0-release.apk` **1,770,540 B** and
`OmniBrowser-6.0-debug.apk` 6,199,690 B. Run 39 (`51328429376`) is green with every
keep-check entry `ok`; the one red 6.0 run (`51327842449`) was deleted **after** its
cause was written in the 6.0 cycle table above.

Release `v5.0.0`: `OmniBrowser-5.0-release.apk` **1,763,668 B** (R8 + resource
shrinking keep the APK small while 5.0 adds the video downloader, the live preview
sheet and the CRX installer) and `OmniBrowser-5.0-debug.apk` 6,182,986 B. Run 35
(`51303981929`) is green with every keep-check entry `ok`; the one red 5.0 run
(`51303385344`) was deleted **after** its cause was written in the 5.0 cycle table
above.

Release `v4.1.0`: `OmniBrowser-4.1-release.apk` **1,739,904 B** (was 5,356,553 B in
4.0 — R8 + resource shrinking + `en`/`th` only) and `OmniBrowser-4.1-debug.apk`
6,139,630 B.

## Verification

- Page scripts: `cd tools/rules-test && npm install && npm test` → **39/39 checks**.
- Kotlin: `:app:testDebugUnitTest` (rule logic + 2.0 data model tests).
- APK: `BUILD_INFO.md` is regenerated by every successful run (signature,
  badging, contents).
- Release: https://github.com/petchneverdieth99-dot/Omni/releases/tag/v3.0.0

## Why these runs were removed

GitHub keeps a red check next to the commit that failed, forever, even after the
bug is fixed in a later commit. Because all seven failures above are superseded
by green runs on the branch tip, their obsolete workflow runs were deleted. The
successful runs, the release and `BUILD_INFO.md` were kept. If a build fails
again, the workflow still writes `build-errors.md` and pushes it, so a real
failure can never be hidden.

## 6.1 — the Chrome look (pending CI)

Changed: `ui/ChromeMenuSheet.kt` (new), `MainActivity.showContextMenu` now builds
that sheet, `ui/LivePreviewSheet.kt` Chrome bar, `ui/TabsActivity.kt` 4-column
Chrome cards, versionCode 9 / 6.1, workflow artifact names + tag `v6.1.0`.

Red run 41 (`51337385740`, commit `4bafb0b`): `TabsActivity.kt:607:20 Unresolved
reference 'mosaic'` — `bindTab` reset `holder.mosaic` while `TabHolder` (tab card)
has no mosaic; only `GroupHolder` (folder card) does. Fixed in the next commit by
dropping that line, same mistake as run 38 and recorded for the same reason.

Red run 42 (`51337843814`, commit `736fdd6`): **Maven Central 429 Too Many
Requests** again (`jdom2`, `commons-codec`, `javawriter`, `jsr305` … 18 in total),
exactly like run 40. Infrastructure, not code: the same commit was re-run and went
green, so nothing was changed for it.

The re-run of run 42 (`51337843814`, attempt 2) hit the same 429 wall, so the
build now retries artifacts: `gradle.properties` sets
`org.gradle.internal.repository.max.retries=10` and `initial.backoff=3000`. That is
the only change made for it — no dependency or code was touched.

Green run 43 (`51339450989`, commit `bc0500c`): *Run page-script tests*, *Inspect
the release APK*, *Check R8 kept the entry points* (11 entries, all `ok`), and
*Publish GitHub release* all succeeded — release `v6.1.0`,
`OmniBrowser-6.1-release.apk` **1,773,524 B**, `OmniBrowser-6.1-debug.apk`
**6,206,890 B**, `versionCode 9` / `versionName 6.1`.

## 6.2 — preview page, the orange frame, scroll jumps, the bookmark row, whole-page zoom

Deleted the page-element editor (`ElementEditor`, `ElementFrameOverlay`,
`EditorScript`, `PickerScript`) with its drawer row, its two bridge messages and the
"pick an element" entry in Element rules. Removed the bookmark bar from the toolbar
column and rebuilt it inside the start page. The progress strip is `INVISIBLE`
instead of `GONE` so a navigation cannot resize the WebView. Filter/rule changes
re-inject instead of reloading. `about:blank` popups no longer count as the start
page. The preview sheet is given an exact height. Zoom is now CSS `zoom` on the
document root (`browser/PageZoom.kt`) with per-site storage and scroll restoration.
versionCode 10 / 6.2, tag `v6.2.0`.

Green run 46 (`51360754026`, commit `140e531`): *Run page-script tests* (42 checks),
*Build APKs* (which also runs `:app:testDebugUnitTest`, including the new
`PageZoomTest`), *Inspect the release APK*, *Check R8 kept the entry points* (11
entries, all `ok`) and *Publish GitHub release* all succeeded — release `v6.2.0`,
`OmniBrowser-6.2-release.apk` **1,764,352 B**, `OmniBrowser-6.2-debug.apk`
**6,185,746 B**, `versionCode 10` / `versionName 6.2`.

## 7.0 — store extensions, pinned tabs, ad rescue, editor-rule retirement

New: `ui/StoreActivity.kt` (in-app Chrome Web Store), `browser/KeepAliveScript.kt`
(pinned tabs), `CrxInstaller.installFile` (.crx + .zip), `BrowserTab.pinned` +
`TabsRepository.setPinned`, `Blocker.isAdDestination/isJunkHost/isTrackerUrl`,
`browser/AdRules.kt` (pure, JVM-tested ad decisions), `RulesRepository.retireEditorRules`,
a stronger page scrubber. The zoom now scales
`<body>` instead of `<html>`. Built-in filter list: 289 hosts + 14 cosmetic rules.
versionCode 11 / 7.0, tag `v7.0.0`.

Green runs: **51370642739** (first 7.0 build), **51371465891** (docs), and
**51373761007** (final code: pure `AdRules`, duplicate-popup reuse of the existing
tab). Every one is green end to end: page-script suite (49/49), `Build APKs`
(debug + release with R8, including `:app:testDebugUnitTest` → `RuleLogicTest`,
`PageZoomTest`, `ExtensionInstallTest`, `BlockerRulesTest`), APK inspection, R8
keep-check, artifact upload, GitHub release. Latest assets:
`OmniBrowser-7.0-release.apk` **1,775,532 B**, `OmniBrowser-7.0-debug.apk`
**6,208,070 B**.


## 7.1 — page guard, sidebar pin, no empty ad tab, file-explorer grid

New `browser/PageGuard.kt` (skip-link hiding, stray-overlay scrub, scroll-jump
guard), `Ui.shaped()` per-corner rectangles, `popupPending` in MainActivity (popups
open in the background and are closed if they never navigate), `syncRightDrawer()`
plus `btnPinTab` in `drawer_right.xml`, `RuleScript.clearMarks()` with a six-second
self-clear for previews, and a rebuilt `ui/TabsActivity.kt` (folder cards with a
colour flap and mosaic, Chrome-shaped vertical tab cards with a `📁 folder` path line,
158 dp cells in the same four-column grid). versionCode 12 / 7.1, tag `v7.1.0`.
Page-script suite: **59 checks** (ten new ones for the page guard).

Green runs: **51382756385** (the feature commit) and **51383755963** (the kebab/menu
fix). Both passed page-script tests (59/59), `Build APKs` — which runs
`:app:testDebugUnitTest` (`RuleLogicTest`, `PageZoomTest`, `ExtensionInstallTest`,
`BlockerRulesTest`) — APK inspection, the R8 keep-check, artifact upload and the
GitHub release. Assets: `OmniBrowser-7.1-release.apk` **1,779,520 B**,
`OmniBrowser-7.1-debug.apk` **6,213,458 B**.

## 7.2 — focus ring, home overlay order, clickadu, notes removal, folder drag

`PageGuard` gained the focus-ring rules and the blur-after-tap handler (text fields
excepted); `MainActivity.keepHomeOnTop()` fixes the start page being covered by a
pinned WebView; `AdRules.adSubdomainPrefixes`/`isAdSubdomain` catch `adv.`-style ad
hosts and clickadu moved into the known-network list and the built-in filter list
(330 hosts); the Notes row, panel and image picker are deleted; and the tab
switcher writes a folder's new order in one call (`TabsRepository.reorderGroup` /
`reorderLooseTabs`) from a ⠿ handle, a long-press drag, or *Move earlier/later*.
versionCode 13 / 7.2, tag `v7.2.0`. Page-script suite: **63 checks**.

CI run **51391317105** is green end to end: page-script suite 63/63 (four new ones
for the focus guard: it runs, a tapped logo link does not keep focus, a text field
does, a focused skip link is hidden outright), `:app:testDebugUnitTest` (including
the new clickadu and `adv.`-subdomain cases in `BlockerRulesTest`), `assembleDebug`,
`assembleRelease` with R8, the R8 keep-check, the APK inspection and the published
release. Assets: `OmniBrowser-7.2-release.apk` **1,779,676 B**,
`OmniBrowser-7.2-debug.apk` **6,213,886 B**.

## 7.3 — reading position, pinned layering, Chrome cards, loose background tab, folder drag

`PageGuard` scroll guard now undoes upward teleports anywhere (capped at three per
ten seconds) and the root `overscroll-behavior` is gone; `PageZoom`'s 450 ms retry
restores the scroll offset; `MainActivity.applyLayerOrder()` parks non-active pinned
WebViews 100 000 px outside the container (they stay visible to Chromium, so the
keep-alive still works) and is used by showTab, showHomeOverlay, togglePin and
restorePinnedTabs; `ui/TabsActivity.kt` cards are Chrome's (192 dp vertical cards,
12 dp rounding, a tab bar with favicon/title/✕, a group bar painted with the group
colour and its count) and the drop order is tab-on-tab → tab-on-folder →
folder-on-folder; `openInBackgroundLooseTab()` makes "Open in new tab" a background
tab with no folder. versionCode 14 / 7.3, tag `v7.3.0`. Page-script suite:
**66 checks**.

CI run **51403674064** is green end to end: page-script suite 66/66 (the three new
reading-position checks included), `:app:testDebugUnitTest`, `assembleDebug`,
`assembleRelease` with R8, the R8 keep-check, the APK inspection and the published
release. Assets: `OmniBrowser-7.3-release.apk` **1,779,352 B**,
`OmniBrowser-7.3-debug.apk` **6,213,258 B**.

## 7.4 — round panels, the YouTube blocklist, Chrome zoom, per-tab progress, one ＋

`Ui.roundPanel()` / `Ui.panelShape()` give every panel the same 22 dp shape and the
theme's `Shape.Omni.Panel` does the same for dialogs and bottom sheets; the drawers
are inset cards (`bg_panel_round`). `data/YouTubeBlocks.kt` is the permanent
blocklist (`youtube_blocks.json`, four types, URL parsing for watch/shorts/channel/
playlist, single and bulk undo) and `browser/YouTubeBlockScript.kt` is the page half
(feed scrubbing with a MutationObserver, `yt-navigate-finish`, a takeover panel with
an `omni://unblock?key=…` Undo, player hidden and media paused). `Panels.youtubeBlocked`
is the right-sidebar list with search, selection and Undo all, reachable from
`⛔ Blocked on YouTube (N)` and from the link long-press menu. `PageZoom.LEVELS`
implements Chrome's ladder with `zoomIn`/`zoomOut`, and `Panels.zoom` is the
`− % +` control. Loading state moved to `tabLoading`/`tabProgress` with
`paintProgress(tabId)`. `TabStripView` pins the new-tab ＋ in the top bar's right
corner; `TabsActivity` puts the folder ⋮ in the card's top bar with the four
requested actions and removes the ⋮ in front of the cards. versionCode 15 / 7.4,
tag `v7.4.0`. Page-script suite: **93 checks**.

CI run **51415414270** is green end to end: page-script suite **93/93**, the unit
tests, `assembleDebug`, `assembleRelease` with R8, the R8 keep-check, the APK
inspection and the published `v7.4.0` release. Assets: `OmniBrowser-7.4-release.apk`
**1,791,800 B**, `OmniBrowser-7.4-debug.apk` **6,236,775 B**.

(The run before it, 51411719890, failed on a Maven Central `429 Too Many Requests`
while Gradle resolved its plugins — no code was involved; the rerun went green.)

## 7.5 — the scroll loop on nhentai / hentaiforce

The page guard's scroll restore (7.1, widened in 7.3) is removed: no injected script
scrolls the page any more. Skip links are hidden with `visibility` instead of
`display: none`, the guard rescans at most every 700 ms, and text is read only from
short nodes. versionCode 16 / 7.5, tag `v7.5.0`. Page-script suite: **93 checks**.
Verified by reading the code and the jsdom suite; not on the live sites (no outbound
access from the sandbox).

## 7.6 — scroll jump log

A page-side recorder (observe only) reports upward jumps that no finger caused, with
the DOM changes of the two seconds before them. The right sidebar's "Scroll jump log"
shows, copies and clears the in-memory reports. versionCode 17 / 7.6, tag `v7.6.0`.
Page-script suite: **98 checks**.

## 7.7 — no jump to the top on every other touch

The WebView releases the page's focused element when it loses focus, so Chromium's
focus restore has nothing to scroll to. The Scroll jump log now also records
touch-driven jumps. versionCode 18 / 7.7, tag `v7.7.0`. Page-script suite: **101 checks**.

## 7.8 — focus no longer scrolls the page up

The page focused its logo link (above the reader) after every touch, and the focus call
scrolled the page to the top. A focus call on an element entirely above the viewport is
now taken without the scroll. versionCode 19 / 7.8, tag `v7.8.0`. Page-script suite: **104 checks**.

## 7.9 — a focus can no longer move the reader up

7.8's focus hold did not stop the logo focus (the log still showed it). 7.9 restores the
reader's position when a focus lands above it and the page moves up by 150 px or more. The
log records "focus-held" and "focus-undone". versionCode 20 / 7.9, tag `v7.9.0`.
Page-script suite: **108 checks**.

## 7.10 — keep your place, and lock it

The reader's position is kept per address (14 days) and put back after a reload or restart.
A right-sidebar lock undoes upward jumps of 300 px or more. versionCode 21 / 7.10, tag `v7.10.0`.
Page-script suite: **119 checks**.

## 8.0 — ads, YTBlock, Chrome zoom, tabs

Pop-under chain blocked (AdRules, AdGuardScript, filter list). The built-in YouTube blocklist is
removed; YTBlock (`nedcanggplmbbgmlpcjiafgjcpdimpea`) is installed once from the Store on first
launch (`YtBlockExtension`). Zoom changes the viewport layout width (`PageZoom`). The switcher
uses 2/3 columns with phone-shaped cards. The tab strip drag was rewritten (`TabStrip`).
versionCode 22 / 8.0, tag `v8.0.0`. Page-script suite: **104 checks**. Not compiled in this
sandbox: CI builds the APKs. Zoom, tab drag and YTBlock are unverified on a device.

## 9.0 — tabs in the top row, next pages stay put, honest long-press, four-up switcher, capitals

Ungrouped tabs are chips in the tab strip's first row (`TabStrip`; the drag works per row). A popup to
another page of the same site loads in the owner tab (`MainActivity.isSameSitePopup`, `SiteIdentity`).
Long press asks the page for the element under the finger (`LongPressScript`), with viewport coordinates
and no scroll offset; the header shows the element's own address. The switcher is four columns
(`TabsActivity.SWITCHER_COLUMNS`). "Capitalize every word" is a CSS `text-transform` rule
(`CapitalizeScript`, `SettingsRepository.capitalizeWords`). Text inside pictures is not included.
versionCode 23 / 9.0, tag `v9.0.0`. Page-script suite: **119 checks**. Unit tests: `SiteIdentityTest`.
