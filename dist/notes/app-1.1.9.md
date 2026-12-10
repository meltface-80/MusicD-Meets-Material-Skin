MusicD Material for Android **1.1.9**, released beside plugin 100.1.1.9. The fix is in the plugin (Material's page, which the app shows): update the plugin and restart Lyrion, then close and reopen the app; it fetches the new page by itself, with no cache to clear. The app itself is unchanged from 1.1.8 apart from its version. Update from Settings → App update, or install `MusicD-Material-1.1.9.apk` over the app (same signing key, settings kept).

### Fixed
- 1.1.8's Listen Later entries didn't reach the app or a browser that had opened Material before: 1.1.8 changed
  Material's scripts but kept the old revision in their addresses, so the copies already kept in the cache went on
  running. Every script and style sheet the page loads now carries the plugin's version, so each release is fetched
  afresh, whatever it changes.
