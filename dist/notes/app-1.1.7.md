MusicD Material for Android **1.1.7**: Android Auto, and home again from mobile data at once. Update from Settings → App update, or install `MusicD-Material-1.1.7.apk` over the app (same signing key, settings kept). Pairs with plugin 100.1.1.7.

### What's new
- Android Auto, as Mallard's but with what Material has: two tabs, kept short for the road. **Random** starts with
  **Random album** (one tap: any album in your library, chosen as you tap it), then 20 of Material's Random Releases
  with their covers, new each time you look; **Recently added** lists the 20 albums Lyrion added last. A tap plays the
  album on this phone from its first track, and the car's controls are the phone's own (Lyrion's queue on the phone).
  "Hey Google, play … on MusicD Material" plays the album it names, or with no name an album at random. It needs this
  phone as a player (Settings → This phone); the car says so otherwise. Only Android Auto, the Google app and Android's
  own media controls may browse it. (An app not from the Play Store shows in Android Auto once "Unknown sources" is on
  in Android Auto's developer settings.)

### Fixed
- Back home from mobile data, the home zones took ages to come back (owner, 10 Dec). The phone joining Wi-Fi asked
  home once; a Wi-Fi only just joined may not carry that first knock, and nothing asked again, so the app stayed away
  (over Tailscale, which works on any network) and kept the home zones hidden. On Wi-Fi and not home, home is now asked
  again after 3, 5, 10, 20 and 30 seconds, then every minute (for a quarter of an hour on a Wi-Fi that isn't home's).
- At home, Lyrion hanging up one of Material's requests (its live updates' long poll, superseded) was taken for the
  network going: the way was looked at again, and a look overtaken by a newer one said "no way" on its way out, so the
  page waited up to 10 seconds. Only a connection that can't be made says the way has gone now (a page request hung up
  on is asked again), and an overtaken look says nothing: the newer one decides.
- The log says when home didn't answer over Wi-Fi.

### Changed
- CI lints the app (Android lint, errors fail the build), and the release routine runs it: 1.1.5's fault was one only
  an Android phone shows. Lint's other errors were fixed with it: the USB DAC's receiver registered through
  ContextCompat, and the phone's player's Media3 opt-in.
