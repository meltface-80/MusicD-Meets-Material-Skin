<div align="center">

<img width="800" alt="MusicD" src="IMG_8974.jpeg" />

</div>

<p align="center">
  A dark, editorial reskin of <a href="https://github.com/CDrummond/lms-material">LMS&nbsp;Material</a> for the Lyrion Music Server &mdash; brass on near-black, built for late-night listening.
</p>

<p align="center"><b>Version 1.0.11</b></p>
https://github.com/meltface-80/MusicD-Meets-Material-Skin/releases/latest

-----

## What it is

**MusicD meets Material** is a visual fork of the Material skin for [Lyrion Music Server](https://lyrion.org) (formerly Logitech Media Server). It keeps everything that makes Material great and dresses it in a calmer, more editorial look: a warm brass accent, near-black surfaces, and a serif/sans type pairing (Fraunces + Manrope).

Crucially, it is a **re-base onto stock Material**, keeping the original `Plugins::MaterialSkin` Perl namespace intact. That means third-party home-screen integrations — Qobuz scrollable lists, BBC, Bandcamp and the like — keep working exactly as they do on stock Material. Only the look changes.

## Highlights

- **Brass-on-black theme** — a single warm accent (`#c9a36a`) across the whole UI: buttons, sliders, the now-playing seek bar, and progress indicators.
- **Editorial typography** — Fraunces for titles, Manrope for everything else.
- **3-column album grid** on phones for a denser, gallery-like browse.
- **Reworked Now Playing** — quieter transport, brass play control, a calmer seek bar.
- **Richer share card** — cover art alongside the album title, artist, and (when available) an album review. No-review placeholders are suppressed so cards stay clean.
- **Themed classic settings pages** to match, where reachable.
- **Drop-in** — no extra dependencies; it replaces the Material skin.

## The Android app and away from home

**MusicD Material** for Android (`android/`) opens Material in its own window, with native Settings in the skin's
look (its dark glass, red accent and bold headers), and brings Mallard's away-from-home playback:

- **This phone as a player.** Settings → This phone makes the phone one of Lyrion's players; choose it in Material
  like any other, or move a queue to it. At home every track is bit-perfect; away, each comes as the file itself or as
  Opus (256, 128 or 96 kbps) made in Lyrion by a helper program, never on Lyrion's own thread.
- **Away from home over Tailscale.** Settings → Away from home switches Lyrion onto your tailnet (the plugin fetches
  and checks the Tailscale engine, then runs it; no Tailscale on the server) and signs the phone in (the same engine,
  inside the app; no VPN, no Tailscale app). When Lyrion doesn't answer at home, the app reaches it through the
  tailnet. Only your own devices get in, and only to Material and the app's routes: never Lyrion's settings pages.
- **Tracks kept ahead, and playing on without a signal.** Settings → This phone → Tracks kept ahead (none, 3, 5, 10 or
  20; 5 unless chosen): Lyrion keeps the next tracks of its queue ready (the file, or its Opus made by a helper) and
  the phone fetches each whole into its own cache (1 to 8 GB, the least recently played going first), so they start at
  once. When the signal goes the phone plays on from them in Lyrion's order, the lock screen showing each with its
  cover; back in touch, Lyrion picks up where the phone got to. Library tracks only: a streaming service's track comes as it plays.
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

The server half lives in `MaterialSkin/Away/` and serves the app at `/musicd/api/`; it sits beside Mallard's plugin
without clashing (its phones are `02:4d:…`, its node `musicd-lyrion`). CI builds a debug APK on every push, with the
phone's Tailscale engine built from the Mallard commit `android/musicdnet.txt` pins; the engine runs on 64-bit ARM
phones (elsewhere the app works at home only). On Windows' packaged Lyrion helper programs can't run, so there is no
Opus and no away from home there.

To build it yourself: `cd android && ./gradlew :core:test :app:assembleDebug`, with the Android NDK 27.2.12479018 and
CMake 3.22.1 installed (the native code: the USB DAC driver, and libopus, fetched and checked by its SHA-256).

## Requirements

- Lyrion Music Server (Material-compatible release).
- Re-based on Material **6.4.2**.

## Installation

This skin installs **as Material** — it replaces the stock Material skin rather than living alongside it.

### As a plugin (recommended)

1. In Lyrion, open **Settings → Manage Plugins**.
1. At the bottom, under **Additional Repositories**, add this URL and click **Apply**:

   ```
   https://raw.githubusercontent.com/meltface-80/MusicD-Meets-Material-Skin/main/repo.xml
   ```

1. Find **MusicD meets Material** in the plugin list, tick it, and click **Apply**. Restart Lyrion when prompted.
1. Clear your browser / app website data once (iOS PWAs aggressively cache the bootstrap page).

Updates then arrive through Lyrion's plugin manager like any other plugin.

> **Why the version is `100.x`:** Lyrion keeps only the highest version when two repositories list a plugin with the same name, and this skin must keep the name `MaterialSkin`. The `100.` prefix makes it outrank stock Material (6.x), so stock Material won't install or update over it. The real skin version is what follows the prefix (`100.1.1.0` = `1.1.0`).

### Manually

1. Download the latest `MusicD-meets-Material-vX.Y.Z.zip`.
1. Extract it. Inside is a folder named **`MaterialSkin`** — this name must not change (the Perl namespace maps to the folder).
1. Copy that `MaterialSkin` folder into your LMS **Plugins** directory, replacing the existing one.
1. Restart Lyrion Music Server.
1. Clear your browser / app website data once (iOS PWAs aggressively cache the bootstrap page).

> **Note:** because it installs as Material, don’t also install stock Material from the plugin repo — they collide. The build uses a custom plugin ID so the repo won’t silently auto-update over it.

## Updating

If you installed from the plugin repository, Lyrion picks up new versions itself. For a manual install, repeat the steps with the newer zip. Either way, clear website data afterwards so the new assets load.

## Releasing (maintainers)

1. Bump `<version>` in `MaterialSkin/install.xml` (keep the `100.` prefix, e.g. `100.1.0.22`).
1. Run `python3 build.py`. It writes `dist/MusicD-meets-Material-v<version>.zip` and regenerates `repo.xml` with that zip's URL and SHA1.
1. Commit `MaterialSkin/`, `dist/` and `repo.xml` together and push to `main`. Lyrion checks the SHA1, so `repo.xml` must always match the zip it points at.

The Android app keeps the same version (`android/app/build.gradle.kts`: `versionName` is the skin's version,
`versionCode` major·10000 + minor·100 + patch). Its release build is signed with the owner's key, which is never in
the repository. Set four repository secrets once (Settings → Secrets and variables → Actions):
`MUSICD_KEYSTORE_BASE64` (the `.jks` file, base64), `MUSICD_KEYSTORE_PASSWORD`, `MUSICD_KEY_ALIAS` and
`MUSICD_KEY_PASSWORD`. Then Actions → **Android release** → Run workflow builds `MusicD-Material-<version>.apk` as the
run's artifact (no tag, no GitHub release). To build it yourself, set `MUSICD_KEYSTORE` to the `.jks` file's path and
the other three, then `cd android && ./gradlew :app:assembleRelease`; without them the build is left unsigned.
Every update must be signed with the same key: Android won't install one signed with another over it.

## Versioning

Semantic versioning, where this skin’s version is independent of the underlying Material base:

|Change          |Bump |Example          |
|----------------|-----|-----------------|
|Touch-up / patch|patch|`1.0.0` → `1.0.1`|
|New feature     |minor|`1.0.x` → `1.1.0`|
|Major overhaul  |major|`1.x.x` → `2.0.0`|

## Built on

Based on the excellent [**LMS-Material**](https://github.com/CDrummond/lms-material) by Craig Drummond (MIT License). All credit for the underlying skin and its functionality goes to that project; MusicD meets Material is purely a visual layer on top.

## License

Inherits the MIT License of LMS-Material. The MusicD visual layer (theme, logo, type, share-card styling) is provided under the same terms.

-----

<p align="center"><i>MusicD meets Material &mdash; made for the music.</i></p>
