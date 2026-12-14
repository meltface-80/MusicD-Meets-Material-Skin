MusicD meets Material plugin **100.1.1.13** for Lyrion, released beside app 1.1.13: the phone is one zone at home and away, so leaving home keeps the phone's own queue when it played last; tracks kept ahead as files play on from the cache away from home. Install or update through Lyrion's plugin manager (this repository's `repo.xml`), then restart Lyrion, and update the app from its Settings → App update.

### Changed
- The phone is one zone, at home and away. Leaving home, the queue transfer (Settings → Queue) took the last room's
  queue even when the phone itself was what played last at home, putting that room's queue over the phone's own. The
  phone's own player now counts as the last zone that played while it is at home (never while away, as in Mallard):
  when it played last, leaving home takes nothing, and its own queue stays on it for Play to go on with. When a room
  played last, its queue comes to the phone as before. A queue coming home still goes to a room, never to a phone.
- Leaving home with tracks kept ahead as files, the phone plays those on from its cache, at full quality and with no
  data, and the Opus comes only of tracks it doesn't hold: Lyrion no longer makes, and the phone no longer fetches, an
  Opus of a track the phone already has, so the Opus is made as the files from home run out. Off Lyrion's subnet a
  track the phone holds in any form plays from its cache, the file first; on it, only the file itself (bit-perfect).
- The queue's handover (Settings → Queue) follows Lyrion's subnet, as the form does: leaving the subnet takes the last
  zone's queue to the phone, even when Lyrion's home address still answers through a VPN, and coming back to it gives
  the queue back.

### Fixed
- Play on the phone after its network changed while paused: a track whose connection was lost is loaded again the new
  way before it plays, instead of the Play doing nothing. A track the phone can't play is now written in the app's own
  log too (Settings → About → Save logs), with the reason.
