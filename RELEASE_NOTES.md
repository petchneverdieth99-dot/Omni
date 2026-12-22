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
