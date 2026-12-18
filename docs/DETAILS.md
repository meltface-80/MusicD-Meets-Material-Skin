# MusicD meets Material: the details

The [README](../README.md) is the short version. This is the rest.

## The Android app and away from home

**MusicD Material** for Android (`android/`) opens Material in its own window, with native Settings in the skin's
look (its dark glass, red accent and bold headers), and brings Mallard's away-from-home playback:

- **This phone as a player.** Settings → This phone makes the phone one of Lyrion's players; choose it in Material
  like any other, or move a queue to it. On Lyrion's own subnet every track is bit-perfect; anywhere else (Lyrion
  reached through a VPN included), each comes as the file itself or as Opus (256, 128 or 96 kbps) made in Lyrion by a
  helper program, never on Lyrion's own thread, as chosen in Settings → This phone.
- **Away from home over Tailscale.** Settings → Away from home switches Lyrion onto your tailnet (the plugin fetches
  and checks the Tailscale engine, then runs it; no Tailscale on the server) and signs the phone in (the same engine,
  inside the app; no VPN, no Tailscale app). When Lyrion doesn't answer at home, the app reaches it through the
  tailnet. Only your own devices get in, and only to Material and the app's routes: never Lyrion's settings pages.
  Changing networks is quick (on mobile data alone the phone is away at once; at home Tailscale is kept ready while
  the app is open or the phone plays) and Material stays on screen: the page is loaded once from an address of the
  app's own, which passes each request on by whichever way there is. Away, Material lists only the phone's player.
- **The queue goes with the phone** (Mallard's auto transfer). Settings → Queue: leaving home (Lyrion's own subnet: a
  phone that reaches Lyrion through a VPN is away), the queue of the zone that played last comes to the phone, ready
  to play from the same place (that zone optionally stopped); home again, the phone's queue goes to a zone of your
  choice, ready to play, unless it is playing. The phone's own music is never stopped. The phone is one zone, home and
  away: when it was the zone that played last at home, leaving home takes nothing and its own queue goes on with it.
  The queue is taken once the phone has been away 20 seconds, so a Wi-Fi drop of a few seconds takes nothing.
- **Tracks kept ahead, and playing on without a signal.** Settings → This phone → Tracks kept ahead (none, 3, 5, 10 or
  20; 5 unless chosen): Lyrion keeps the next tracks of its queue ready (the file, or its Opus made by a helper) and
  the phone fetches each whole into its own cache (1 to 8 GB, the least recently played going first), so they start at
  once. Every library track plays by its id (as in Mallard): from the phone's cache when it holds it, else from the
  plugin, which sends the Opus as its helper makes it, so a track not made yet starts in a second or two; the phone
  keeps one it played whole in its cache, and fetches the playing track first, the tracks ahead once it has enough
  of it. A track whose connection is lost while paused waits for Play. Leaving home with tracks fetched as files, the
  phone plays those on from its cache and fetches the Opus only
  of tracks it doesn't hold, so Lyrion makes the Opus only as the files from home run out. When the signal goes the
  phone plays on from them in Lyrion's order, the lock screen showing each with its cover; back in touch, Lyrion picks
  up where the phone got to. Library tracks only: a streaming service's track comes as it plays.
- **On the lock screen.** While the phone is a player, what it plays shows on the lock screen and in the
  notification, with its cover; previous, play/pause, next, seeking and a headset's buttons work Lyrion's own
  controls for the phone's player (pause silences the phone at once).
- **A USB DAC, bit-perfect.** Settings → This phone → USB DAC (Mallard's driver): plug a DAC into the phone, allow it
  once, switch USB direct on, and the phone's player feeds it through the app's own USB audio driver, at each track's
  own rate and the DAC's own depth, Android's mixer out of the way (USB Audio Class 1 and 2). The DAC's level is its own
  volume control where it has one (bit-perfect), or fixed at full for an amplifier, with a limit; the phone's volume
  buttons and the lock screen move it. A rate the DAC doesn't take goes through Android as before; pulling the DAC out
  pauses rather than carry on through the loudspeaker. Opus is decoded to float by the app's own libopus, so it reaches
  the DAC at 24/48.
- **A player's maximum volume**, held by Lyrion and by the phone.
- **Lyrion with a password** (Lyrion → Settings → Advanced → Security): type it in the app's Settings → Lyrion and
  every request carries it, Material's pages, the phone's player and its tracks, at home and away. It is kept on the
  phone only (never backed up) and given only to your own Lyrion.
- **Android Auto.** Two tabs: Random (Random album, one tap for any album in the library, then 20 random releases)
  and Recently added; a tap plays the album on this phone, the car's controls are the phone's. Voice plays the album
  named, or one at random. An app installed from outside the Play Store needs Android Auto's "Unknown sources"
  (Android Auto's settings: tap Version ten times for developer settings).
- **Logs.** Settings → About → Save logs writes the app's events (each way to Lyrion, the network changing, a queue
  handed over, a request refused) and the page's errors to a text file in Downloads.

The server half lives in `MaterialSkin/Away/` and serves the app at `/musicd/api/`; it sits beside Mallard's plugin
without clashing (its phones are `02:4d:…`, its node `musicd-lyrion`). CI builds a debug APK on every push, with the
phone's Tailscale engine built from the Mallard commit `android/musicdnet.txt` pins; the engine runs on 64-bit ARM
phones (elsewhere the app works at home only). On Windows' packaged Lyrion helper programs can't run, so there is no
Opus and no away from home there.

To build it yourself: `cd android && ./gradlew :core:test :app:assembleDebug`, with the Android NDK 27.2.12479018 and
CMake 3.22.1 installed (the native code: the USB DAC driver, and libopus, fetched and checked by its SHA-256).

## Releasing (maintainers)

1. Bump `<version>` in `MaterialSkin/install.xml` (keep the `100.` prefix, e.g. `100.1.0.22`).
1. Run `python3 build.py`. It writes `dist/MusicD-meets-Material-v<version>.zip` and regenerates `repo.xml` with that zip's URL and SHA1.
1. Commit `MaterialSkin/`, `dist/` and `repo.xml` together and push to `main`. Lyrion checks the SHA1, so `repo.xml` must always match the zip it points at.

The Android app keeps the same version (`android/app/build.gradle.kts`: `versionName` is the skin's version,
`versionCode` major·10000 + minor·100 + patch). Its release build is signed with the owner's key, which is never in
the repository. Set four repository secrets once (Settings → Secrets and variables → Actions):
`MUSICD_KEYSTORE_BASE64` (the `.jks` file, base64), `MUSICD_KEYSTORE_PASSWORD`, `MUSICD_KEY_ALIAS` and
`MUSICD_KEY_PASSWORD`. Then Actions → **Android release** → Run workflow builds `MusicD-Material-<version>.apk` as the
run's artifact (no tag, no GitHub release); run on a release branch (`claude/release-<version>`), it also commits the
APK there as `dist/MusicD-Material-<version>.apk`, for the release request. To build it yourself, set `MUSICD_KEYSTORE` to the `.jks` file's path and
the other three, then `cd android && ./gradlew :app:assembleRelease`; without them the build is left unsigned.
Every update must be signed with the same key: Android won't install one signed with another over it.

Only when the owner asks, the version goes on GitHub's Releases page too. A pull request of its own writes
`dist/release.json`: each release's tag (the plugin's `v100.x.y.z`, the app's `app-vx.y.z`), title, notes (in
`dist/notes/`) and files with their SHA-256 (the plugin's zip; the signed `MusicD-Material-<version>.apk`, kept in
`dist/`), and which one is marked latest (the plugin). `node tools/release/release.js check` checks it. Merging it to
`main` runs **Publish release**, which waits for CI to pass on the merged commit and then makes each missing release on
it, in order. Nothing else makes one. The whole routine is in CLAUDE.md, section 2.
The app's Settings → App update reads these releases (any published, non-pre-release one) for the newest APK named
exactly `MusicD-Material-x.y.z.apk`, and checks the download against the SHA-256 GitHub gives for it.

## Versioning

Semantic versioning, where this skin’s version is independent of the underlying Material base:

|Change          |Bump |Example          |
|----------------|-----|-----------------|
|Touch-up / patch|patch|`1.0.0` → `1.0.1`|
|New feature     |minor|`1.0.x` → `1.1.0`|
|Major overhaul  |major|`1.x.x` → `2.0.0`|

## Why the version is `100.x`

Lyrion keeps only the highest version when two repositories list a plugin with the same name, and this skin must keep the name `MaterialSkin`. The `100.` prefix makes it outrank stock Material (6.x), so stock Material won't install or update over it. The real skin version is what follows the prefix (`100.1.1.1` = `1.1.1`).

## Other plugins' menu entries (ported from newer Material)

This skin is built on Material 6.4.2, but a plugin that asks for Material's version reads `100.x` as newer than any
stock Material, and uses what newer Materials offer plugins. So what plugins rely on from them is ported here, from
upstream's own changes (the scripts are the minified `material.min.js` and `material-deferred.min.js`; the server half is
`MaterialSkin/Actions.pm`, as `Plugin.pm` only shrinks):

- **Plugins register their own menu entries** (6.4.6, 6.4.8): `Plugins::MaterialSkin::Plugin::registerCustomAction`,
  served to the page as `material-skin plugin-actions`, merged after your own `actions.json` (a repeated title is shown
  once; pinned actions stay yours alone); a section registered empty hides the generic entries on that plugin's own list.
- **Entries on streaming albums, artists and tracks** (6.4.4): `online-album` and the like, e.g. Qobuz New Releases on
  the home screen, with `$SERVICE` and `$SUBTITLE` for the command, and a home screen row taking its list's entries.
- **`header-basic` rows** (6.4.3): a heading with no actions, as Listen Later's own lists use.

With them, Listen Later (CrystalGipsy) adds **Add to Listen Later** and **Add to Wish List** to albums from Qobuz and
your library, tracks in the queue and Now Playing, and leaves them off its own list.

## Each release is fetched afresh

Lyrion lets browsers and the app keep Material's scripts and style sheets for a long time, so the page names each with a
revision (`material.min.js?r=…`) and a new revision is fetched anew. Every file `index.html` loads carries the plugin's
version as that revision (`$version`, or `LMS_MATERIAL_REVISION` for the two loaded later), so a release reaches phones
and browsers without clearing anything; a test (`test/js/pageassets.test.js`) fails on a revision kept by hand, as the
one that kept 1.1.8's scripts from the app was.

## Installing by hand

1. Download the latest `MusicD-meets-Material-vX.Y.Z.zip`.
1. Extract it. Inside is a folder named **`MaterialSkin`** — this name must not change (the Perl namespace maps to the folder).
1. Copy that `MaterialSkin` folder into your LMS **Plugins** directory, replacing the existing one.
1. Restart Lyrion Music Server.
1. Clear your browser / app website data once (iOS PWAs aggressively cache the bootstrap page).

> **Note:** because it installs as Material, don’t also install stock Material from the plugin repo — they collide. The build uses a custom plugin ID so the repo won’t silently auto-update over it.
