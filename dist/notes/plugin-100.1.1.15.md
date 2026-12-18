MusicD meets Material plugin **100.1.1.15** for Lyrion, released beside app 1.1.15. Away from home, playback now works as Mallard's does: every library track plays by its id, from the phone's cache or sent by the plugin as its Opus is made, so a track not on the phone starts in a second or two instead of waiting for Lyrion's whole stream. Install or update through Lyrion's plugin manager (this repository's `repo.xml`), then restart Lyrion, and update the app from its Settings → App update.

### Changed
- Away from home, playback now works as Mallard's does (owner, 18 Dec: "This version and that version should have no
  differences, just the UI"). Every library track plays by its id: from the phone's cache when it holds it, else from
  the plugin, which sends a track's Opus as it is made, so a track starts in a second or two instead of after Lyrion
  has streamed it all and its Opus has been made whole (up to a minute or three for a long or 24/96 track, past which
  it failed to play). A start part-way into a track not made whole still plays Lyrion's own stream.
- The phone's player is Mallard's: it fetches the playing track whole as fast as the network allows (so leaving home is
  heard from what is on the phone), retries a lost connection quickly and for a good while, from where it stopped, and
  keeps a track it plays by its id in its cache once read whole (no second download), so it plays from the phone next
  time. The tracks kept ahead wait while the playing track is short, so a weak signal goes to what is heard.
- Leaving home, the queue is taken only once the phone has been away 20 seconds: a Wi-Fi drop of a few seconds no
  longer takes the home zone's queue and gives it straight back.

### Fixed
- A track whose connection was lost while paused (the Wi-Fi left behind) is kept where it was for Play to load again,
  instead of being skipped and reported to Lyrion as failed.
- A track in the phone's cache that can't be played is let go and fetched from Lyrion instead of being skipped.
- An older app on this plugin, and this app on an older plugin, play as they did: each says at hello whether it plays a
  track as it is made.
