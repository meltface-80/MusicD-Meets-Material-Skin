MusicD Material for Android **1.1.5**. Update from Settings → App update, or install `MusicD-Material-1.1.5.apk` over the earlier app (same signing key, settings kept; Material's own settings start afresh once). Pairs with plugin 100.1.1.5: the queue handover and the zones list need it.

### Fixed
- Going from Wi-Fi to mobile data took a long while to notice, and Material was reloaded (or covered with "Finding
  Lyrion") each time the way changed. As Mallard: on mobile data alone home isn't asked (it can't answer), so the phone
  is away at once; over Wi-Fi home is asked over Wi-Fi itself, and at home three misses in a row are needed to count as
  leaving; at home, while the app is on screen or the phone plays, Tailscale is joined ahead, so leaving is a switch.
  Material is now loaded once, from an address of the app's own on the phone that passes each request on by whichever
  way there is (home or Tailscale): a new way changes nothing on screen, and a request made while there is none waits
  for it rather than failing. (Material's own settings start afresh once, as the page's address is new.)
- Tapping Material's menus before its deferred script had loaded threw "storeClickOrTouchPos is not defined".

### What's new
- Away from home, Material lists only the phone's own player, as Mallard does: the zones at home can't be heard from
  away, so they leave the list (and the phone's player is chosen); home again, they come back. In the app only
  (`NativeReceiver.awayOnly`, `html/js/musicd-away.js`); a browser lists every player as before.
- The queue goes with the phone, as Mallard's auto transfer (app Settings → Queue). Leaving home (within ten minutes
  of being there), the queue of the last zone that played is put on the phone's player, ready to play from the same
  track and place; optionally that zone is then stopped and cleared. Home again after a trip on which the queue was
  taken or the phone played, the phone's queue goes to the zone chosen in Settings (else the last zone that played),
  ready to play, unless that zone is playing (it is left alone, and the app says so). The phone's own music is never
  stopped. Up to 100 tracks before the current one and 400 after; repeat kept. The plugin's
  `/musicd/api/phone/take`, `/phone/give` and `/phone/zones` (`Away/Handover.pm`); the app's `Handover`, core `Trip`.
- Settings → About → Save logs: the app's events (each way to Lyrion decided, a request Lyrion refused or couldn't
  answer, the network changing) and the page's errors, as a text file in Downloads.
