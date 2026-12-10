MusicD Material for Android **1.1.4**. Install `MusicD-Material-1.1.4.apk` over the earlier app (same signing key, settings kept). From 1.1.4 on, Settings → App update finds newer versions here. Pairs with plugin 100.1.1.4.

### Fixed
- Away from home never connected: signed in on both sides, the app still said "Lyrion can't be reached over Tailscale
  right now". It asked the phone's Tailscale engine to probe Lyrion, and the engine (Mallard's) asks for Mallard's own
  `/api/ping`, which Lyrion's gate rightly refuses, so every probe failed with the tunnel working. The app now knocks on
  Lyrion through the tunnel itself (`/musicd/api/ping`, as at home): Lyrion answering, or asking for its password, is
  reached.
- Settings → Away from home: "Now" says "Not connected to Lyrion" when it isn't (it said "At home" on mobile data), and
  Lyrion's part says plainly when Lyrion can't be reached instead of a connection error naming its home address.

### Changed
- The app is portrait only.

### What's new
- Settings → App update: looks on this repository's GitHub releases for a newer MusicD-Material-x.y.z.apk, downloads
  it with Android's download service, checks its SHA-256 against GitHub's, and opens Android's Downloads with it at
  the top; a tap there installs it over the top. (The app never installs an APK itself, so Play Protect has nothing to
  object to.) It needs the APK attached to a published GitHub release.
- Settings → About → Page errors: the last JavaScript errors from Material's page in the app, for a screenshot when
  something works in a browser and not in the app.

