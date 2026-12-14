MusicD Material for Android **1.1.14**, released beside plugin 100.1.1.14. Play pressed on the paused phone just after it left Wi-Fi now plays as soon as the phone's connection to Lyrion is back over Tailscale, with no second Play needed. The fix is the plugin's: update it too. Update the app from Settings → App update, or install `MusicD-Material-1.1.14.apk` over the app (same signing key, settings kept).

### Fixed
- Play pressed just after leaving Wi-Fi, with the phone paused, gave no sound until it was paused and played again.
  Lyrion sent the phone its "resume" down the Wi-Fi connection that had just gone (nothing on Lyrion's side closes it),
  before the phone's new one over Tailscale was open. The plugin now keeps the last pause or resume it sent the phone and
  sends it again as the phone's connection opens, unless the phone has acted on it already; and a paused phone whose
  connection is down for a moment is still resumed where it paused, not by starting the track again.
