MusicD meets Material plugin **100.1.1.9** for Lyrion, released beside app 1.1.9: 1.1.8's menu entries from other plugins, such as Listen Later's, now reach phones and browsers that had Material open before. Install or update through Lyrion's plugin manager (this repository's `repo.xml`), then restart Lyrion.

### Fixed
- 1.1.8's Listen Later entries didn't reach the app or a browser that had opened Material before: 1.1.8 changed
  Material's scripts but kept the old revision in their addresses, so the copies already kept in the cache went on
  running. Every script and style sheet the page loads now carries the plugin's version, so each release is fetched
  afresh, whatever it changes.
