MusicD meets Material plugin **100.1.1.4** for Lyrion. Install or update through Lyrion's plugin manager (this repository's `repo.xml`), then restart Lyrion. The Android app is its own release, app-v1.1.4.

### Fixed
- Away from home never connected: signed in on both sides, the app still said "Lyrion can't be reached over Tailscale
  right now". It asked the phone's Tailscale engine to probe Lyrion, and the engine (Mallard's) asks for Mallard's own
  `/api/ping`, which Lyrion's gate rightly refuses, so every probe failed with the tunnel working. The app now knocks on
  Lyrion through the tunnel itself (`/musicd/api/ping`, as at home): Lyrion answering, or asking for its password, is
  reached.
- Settings → Away from home: "Now" says "Not connected to Lyrion" when it isn't (it said "At home" on mobile data), and
  Lyrion's part says plainly when Lyrion can't be reached instead of a connection error naming its home address.
- The share dialog's Copy in a browser copied the card as HTML (a `file.html`, or an "OBJ" clip on Android). A page
  served over plain http, as Lyrion is, may not put a picture on the clipboard, and the fallback copied the picture's
  HTML. It is gone: over http, Copy says to long-press the card and tap Copy image (Chrome's own menu, which copies the
  picture). In the app, Copy still puts the picture itself on the clipboard.
- The share card says why when it can't be drawn, instead of doing nothing.

### Changed
- The mini player bar is docked to the bottom, full width, above the toolbar; its play/pause button is a little
  bigger, and the title and artist stop before it instead of running under it.
- The app is portrait only.

