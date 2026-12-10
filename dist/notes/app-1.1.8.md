MusicD Material for Android **1.1.8**, released beside plugin 100.1.1.8. The fix is in the plugin (Material's page, which the app shows): update the plugin and restart Lyrion, then close and reopen the app once so it loads the new page. The app itself is unchanged from 1.1.7 apart from its version. Update from Settings → App update, or install `MusicD-Material-1.1.8.apk` over the app (same signing key, settings kept).

### Fixed
- Other plugins' entries in Material's menus, missing here: Listen Later's **Add to Listen Later** and **Add to Wish
  List** on a Qobuz album (New Releases on the home screen, or any Qobuz list), on library albums, and on tracks in the
  queue and Now Playing. This Material is built on 6.4.2, and plugins hand Material these entries in a way only newer
  Materials take (6.4.4 to 6.5.0); that part of them is ported here. Listen Later's own list keeps them off, as it asks,
  and its section headings are headings again (6.4.3's `header-basic`).
