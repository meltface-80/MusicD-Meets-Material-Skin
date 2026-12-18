# Changelog

## 1.1.14 (plugin 100.1.1.14, app 1.1.14) - 14 Dec 2026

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

## 1.1.14 (plugin 100.1.1.14, app 1.1.14) - 14 Dec 2026

### Fixed
- Play pressed just after leaving Wi-Fi, with the phone paused, gave no sound until it was paused and played again.
  Lyrion sent the phone its "resume" down the Wi-Fi connection that had just gone (nothing on Lyrion's side closes it),
  before the phone's new one over Tailscale was open. The plugin now keeps the last pause or resume it sent the phone and
  sends it again as the phone's connection opens, unless the phone has acted on it already; and a paused phone whose
  connection is down for a moment is still resumed where it paused, not by starting the track again.

## 1.1.13 (plugin 100.1.1.13, app 1.1.13) - 14 Dec 2026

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

## 1.1.12 (plugin 100.1.1.12, app 1.1.12) - 14 Dec 2026

### Fixed
- Away from home with Opus chosen, a track could come as the file itself: a 24/96 FLAC of 495 MB over mobile data in
  place of about 17 MB of Opus 96. The plugin kept the form the phone had last asked its tracks ahead in for six hours,
  so a phone that had played at home and then started a track away was told the file, and fetched it by its id. The
  phone now always fetches a track in its own form (the plugin makes the Opus if it hasn't yet), asks its tracks ahead
  again the moment its form changes, and queues the tracks waiting behind the playing one again in the new form; a
  track being fetched ahead in the old form is given up part-way. The plugin forgets a phone's form when it says hello.

### Changed
- Away from home is now decided by Lyrion's subnet: a track is the file itself only while the phone is on the same
  subnet as Lyrion. Anywhere else, Lyrion's home address reached through a VPN included, it comes as chosen in
  Settings → This phone (Opus 256, 128 or 96, or bit-perfect). Settings → About → Save logs says which, with each way.

## 1.1.11 (plugin 100.1.1.11, app 1.1.11) - 10 Dec 2026

### Changed
- The app's start screen (while it finds Lyrion, and the welcome on first run) shows the MusicD logo, the duck's head
  centred over the name and its wave, in place of the plain name.

## 1.1.10 (plugin 100.1.1.10, app 1.1.10) - 10 Dec 2026

### Fixed
- The lock screen and the notification showed Lyrion's radio mast, not the album's cover, for tracks from Qobuz and
  other services. The app asked Lyrion for the track's coverid first, which for a streamed track is its own remote id
  with no picture; it now takes the track's artwork_url first, as Material does, and the coverid only after it.

## 1.1.9 (plugin 100.1.1.9, app 1.1.9) - 10 Dec 2026

### Fixed
- 1.1.8's Listen Later entries didn't reach the app or a browser that had opened Material before: 1.1.8 changed
  Material's scripts but kept the old revision in their addresses, so the copies already kept in the cache went on
  running. Every script and style sheet the page loads now carries the plugin's version, so each release is fetched
  afresh, whatever it changes.

## 1.1.8 (plugin 100.1.1.8, app 1.1.8) - 10 Dec 2026

### Fixed
- Other plugins' entries in Material's menus, missing here: Listen Later's **Add to Listen Later** and **Add to Wish
  List** on a Qobuz album (New Releases on the home screen, or any Qobuz list), on library albums, and on tracks in the
  queue and Now Playing. This Material is built on 6.4.2, and plugins hand Material these entries in a way only newer
  Materials take (6.4.4 to 6.5.0); that part of them is ported here. Listen Later's own list keeps them off, as it asks,
  and its section headings are headings again (6.4.3's `header-basic`). See docs/DETAILS.md.

## 1.1.7 (plugin 100.1.1.7, app 1.1.7) - 10 Dec 2026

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
- CI installs the Perl modules the tests need even on runner images that leave Ubuntu's archive out of apt's
  sources (it adds the archive when the packages can't be found).

## 1.1.6 (plugin 100.1.1.6, app 1.1.6) - 10 Dec 2026

### Fixed
- App 1.1.5 showed "Web page not available … net::ERR_CONNECTION_REFUSED" instead of Material. The app's own address
  for the page listened on Android's loopback, which is IPv6 (::1), while the page is loaded from 127.0.0.1. It now
  listens on 127.0.0.1 itself. Also on phones before Android 13, Material's requests with a body (its commands) would
  have failed: they were read with a Java call those phones don't have. A test now stops such calls in the app's core.

## 1.1.5 (plugin 100.1.1.5, app 1.1.5) - 10 Dec 2026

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

### Changed
- Releases are published by merging a release request: `dist/release.json` names each release's tag, title, notes
  and files (checked against their SHA-256 by `tools/release/release.js`), and the Publish release workflow makes the
  missing ones on the merged commit. The signed APK is kept in `dist/` beside the plugin's zip. First used for app
  1.1.4 (`app-v1.1.4`) and plugin 100.1.1.4 (`v100.1.1.4`, marked latest).

## 1.1.4 (plugin 100.1.1.4, app 1.1.4) - 9 Dec 2026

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

### What's new
- Settings → App update: looks on this repository's GitHub releases for a newer MusicD-Material-x.y.z.apk, downloads
  it with Android's download service, checks its SHA-256 against GitHub's, and opens Android's Downloads with it at
  the top; a tap there installs it over the top. (The app never installs an APK itself, so Play Protect has nothing to
  object to.) It needs the APK attached to a published GitHub release.
- Settings → About → Page errors: the last JavaScript errors from Material's page in the app, for a screenshot when
  something works in a browser and not in the app.

## 1.1.3 (plugin 100.1.1.3; the app stays 1.1.2) - 9 Dec 2026

### Fixed
- After updating the plugin, Lyrion kept serving the first install's page, so 1.1.2's share card never loaded: the old
  card showed, and once the app's cache was cleared the share button did nothing. Lyrion compiles its pages once and
  reuses them while the file's date is unchanged, and every file in the zip carried the same fixed date. `build.py` now
  dates each file from its own contents (unchanged files, same zip; a changed file, a new date), and the share dialog
  loads the card's script itself if a page lacks it. Page changes from earlier releases (the flat cover's and the phone
  layout's) reach Lyrion with this one too.

## 1.1.2 (plugin 100.1.1.2, app 1.1.2) - 9 Dec 2026

### Fixed
- Material's menu → Application gave Lyrion's "404 Not Found: musicd-app://settings": the app sent its links to
  Material percent-encoded, and Material takes them as written, so the link was a path on Lyrion. Sent as written now.
- Leaving Wi-Fi and coming back could leave the app on a way to Lyrion that no longer worked, looking frozen: the way
  is now looked at again whenever the phone's network changes (as Mallard does), a newer look makes a Tailscale join
  begun on the network just left give up, and the phone's player moves to the new way at once.

### Changed
- Settings → Lyrion: the Lyrion found on the network is picked already, and OK keeps it and goes back to Settings
  (as does Use this address once Lyrion answers). Tapping a found Lyrion picks it; nothing is kept just by being shown.
- Settings → Away from home, as Mallard's: Lyrion's built-in Tailscale and this phone's, each with its state, Sign in or
  Sign out, name and address, kept up to date while open. No switch of its own: once the phone is signed in, the app
  goes away by itself whenever Lyrion doesn't answer at home.
- The Now Playing share card, laid out as Mallard's: the cover inset with rounded corners on the cover softened as the
  ground, Qobuz's or TIDAL's mark on the cover's top right, the release, album, artist and genres beside it in MusicD's
  own type and greys, and the MusicD pill (the side menu's logo, drawn tight round it and large) in the bottom-right
  corner. Drawn at 2400 wide so it stays sharp. The card is `html/js/musicd-sharecard.js` with tests of its layout.
- The share dialog has a Copy button (and Close): no download, no theme menu. In the app the picture goes on the
  phone's clipboard, ready to paste; in a browser on the Clipboard API where the page may use it.
- Now Playing: no shadow under the cover; it sits flat (every layout).
- Phone only: the web page always uses Material's phone layout, whatever the screen's size (the desktop layout and
  the "Application layout" setting are gone for now); the app is for phones.

## 1.1.1 (plugin 100.1.1.1, app 1.1.1) - 9 Dec 2026

### What's new
- The lock screen while the phone plays on by itself: the track's title, artist, album and cover (fetched with the
  tracks kept ahead; `/phone/ahead` now names the playing track too), its own position, and the buttons acting on
  the phone's own player; back in touch, Lyrion's view again.
- A USB DAC on the phone (Mallard's driver, ported): Settings → This phone → USB DAC shows what is on the port and what
  it takes; with USB direct on the phone's player plays through the app's own USB Audio Class driver at the track's own
  rate and the DAC's depth. The DAC's own volume control (or fixed at full, or a software gain for a DAC with none), a
  limit, the volume keys and lock screen moving it; Lyrion's ReplayGain still applied; a pulled DAC pauses the player
  (Lyrion told) instead of carrying on through the loudspeaker. Opus decoded to float by the app's own libopus.
  Native code (`android/app/src/main/cpp`), built with the NDK by CI.

### Fixed
- The app's Settings rows did nothing when tapped (the index, a found Lyrion, Tailscale's sign-in and sign-out): the
  tap was passed where a row's end is drawn, so it was never a tap and ran each time the row was drawn instead.
  `Item`'s tap is now its last parameter, and what sits at a row's end is named.

### Changed
- A short README (what it is, what it does, install, the Android app); the rest moved to `docs/DETAILS.md`.

## 1.1.0 (plugin 100.1.1.0, app 1.1.0) - 9 Dec 2026

### What's new
- The app's release signing: the owner's key from the environment (CI's secrets), never in the repository; a
  release build without it is left unsigned. `Android release` (run by hand) builds the signed APK.
- Installs from Lyrion's plugin list: add `repo.xml` as an additional repository (README, Installation).
- Groundwork for the MusicD Material Android app and its away-from-home playback: the quality gates
  (`npm run check`), CI, the helper programs that keep heavy work off Lyrion's one thread
  (`MaterialSkin/Away/Helper.pm`), and the app's `:core` module with the skin's colours.
- Away-from-home playback on the server (Mallard's, ported to `MaterialSkin/Away/`): a phone becomes one of Lyrion's
  players (`02:4d:…`, so it never clashes with Mallard's), playing each track bit-perfect or as Opus made by a helper
  program; Lyrion joins your tailnet by itself (the pinned Tailscale engine, fetched on switch-on and checked and
  unpacked by a helper), and lets in only Material's own paths from your own devices. A player's maximum volume.
  The app's routes are under `/musicd/api/`. Started from Material's `initPlugin`, inside an eval.
- **MusicD Material for Android** (`android/`): Material in the app's own window, its menu gaining the app's
  Settings and Quit; native Settings pages in the skin's look (Lyrion found on the network or typed, Away from home
  for Lyrion and for the phone, This phone as a player with its name, away quality and maximum volume); the phone's
  own player (ExoPlayer, following Lyrion's commands from the plugin, reporting back); the phone's Tailscale engine.
  CI builds the debug APK with the engine.
- Tracks kept ahead (Mallard's cache ahead, library tracks): the plugin keeps the next tracks of a phone's queue ready
  in its form (`PhoneFiles.pm`: the file itself, or Opus made by the helper, kept LRU in 2 GB), one making at a time and
  only for the newest ask; `/musicd/api/phone/ahead`, `/phone/file`, `/phone/at`. The relay plays a track by its id once
  the plugin holds it whole (else the player's bytes, as before). The app fetches them whole into its cache
  (`TrackCache`, `PhoneAhead`; Settings → This phone: how many, how much room), plays from there, plays on from there in
  Lyrion's order while the event channel is down, and on return tells Lyrion where it got to and takes up Lyrion's
  restart of that track without starting it again. Tried against a real Lyrion with a stand-in phone.
- The phone's player on the lock screen and in its notification (`PhoneSession`): title, artist, album and cover
  from Lyrion's `status`, read when the relay hears of a change and every 15 seconds while it plays; previous,
  play/pause, next, seek and headset buttons are Lyrion's commands for the phone's player, pause also silencing the
  phone at once. Lyrion is asked one thing at a time, in order, so a reading never straddles a command.
- Lyrion with a password: Settings → Lyrion keeps its username and password and checks them against Lyrion; every
  call, the phone's tracks and event channel, and Material's own pages (the WebView's password prompt, answered once,
  only for the app's own Lyrion) carry them. A Lyrion asking for them says so instead of being taken for gone (it is
  not tried away from home). Tried against a real Lyrion with its password on: the phone's whole round, both forms of
  track and the buttons.
- Tried in a real Lyrion (9.x, from source): a phone said hello, played two tracks bit-perfect and as Opus, was paused,
  resumed, capped and said goodbye; Lyrion joined a local engine; the tailnet door turned away unmarked callers.
  Log and answer text is plain ASCII now (Lyrion's log doubled the encoding of arrows and dashes); `ascii.t` keeps it so.
- The plugin carries Mallard's `opusenc` and `mallarddsp` builds (`MaterialSkin/Bin/`, held to their sha256
  manifest); `build.py` keeps their execute bit in the zip.
