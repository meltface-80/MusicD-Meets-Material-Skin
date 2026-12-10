MusicD Material for Android **1.1.10**, released beside plugin 100.1.1.10: the album's cover on the lock screen and in the notification for tracks from Qobuz and other services. Update from Settings → App update, or install `MusicD-Material-1.1.10.apk` over the app (same signing key, settings kept).

### Fixed
- The lock screen and the notification showed Lyrion's radio mast, not the album's cover, for tracks from Qobuz and
  other services. The app asked Lyrion for the track's coverid first, which for a streamed track is its own remote id
  with no picture; it now takes the track's artwork_url first, as Material does, and the coverid only after it.
