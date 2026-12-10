MusicD meets Material plugin **100.1.1.10** for Lyrion, released beside app 1.1.10. The fix is in the app; the plugin is unchanged from 100.1.1.9 apart from its version. Install or update through Lyrion's plugin manager (this repository's `repo.xml`), then restart Lyrion.

### Fixed
- The lock screen and the notification showed Lyrion's radio mast, not the album's cover, for tracks from Qobuz and
  other services. The app asked Lyrion for the track's coverid first, which for a streamed track is its own remote id
  with no picture; it now takes the track's artwork_url first, as Material does, and the coverid only after it.
