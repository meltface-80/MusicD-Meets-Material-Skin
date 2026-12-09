# Changelog

## Unreleased

### What's new
- Installs from Lyrion's plugin list: add `repo.xml` as an additional repository (README, Installation).
- Groundwork for the MusicD Material Android app and its away-from-home playback: the quality gates
  (`npm run check`), CI, the helper programs that keep heavy work off Lyrion's one thread
  (`MaterialSkin/Away/Helper.pm`), and the app's `:core` module with the skin's colours.
- Away-from-home playback on the server (Mallard's, ported to `MaterialSkin/Away/`): a phone becomes one of Lyrion's
  players (`02:4d:…`, so it never clashes with Mallard's), playing each track bit-perfect or as Opus made by a helper
  program; Lyrion joins your tailnet by itself (the pinned Tailscale engine, fetched on switch-on and checked and
  unpacked by a helper), and lets in only Material's own paths from your own devices. A player's maximum volume.
  The app's routes are under `/musicd/api/`. Started from Material's `initPlugin`, inside an eval.
- The plugin carries Mallard's `opusenc` and `mallarddsp` builds (`MaterialSkin/Bin/`, held to their sha256
  manifest); `build.py` keeps their execute bit in the zip.
