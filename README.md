<div align="center">

<img width="800" alt="MusicD" src="IMG_8974.jpeg" />

**MusicD meets Material** · version 1.1.14 · [latest release](https://github.com/meltface-80/MusicD-Meets-Material-Skin/releases/latest)

</div>

## What it is

A new look for [Lyrion Music Server](https://lyrion.org)'s Material skin, in the style of Apple Music: a dark glass
finish, the red accent, big editorial headers and rounded album art. It is stock
[LMS-Material](https://github.com/CDrummond/lms-material) underneath, so everything Material does (and the plugins that
add to its home screen or its menus, such as Listen Later) keeps working. Only the look changes.

## What it does

- Restyles all of Material: browsing, Now Playing, the queue, menus and settings.
- Adds a richer share card: cover, album, artist and a review where there is one.
- With the Android app, makes your phone one of Lyrion's players, at home and away from home over your own Tailscale
  network, with tracks kept ahead for when the signal drops, the lock screen controls, and bit-perfect playback to a
  USB DAC.

## Install

1. In Lyrion, open **Settings → Manage Plugins**.
2. Under **Additional Repositories** at the bottom, add this and click **Apply**:

   ```
   https://raw.githubusercontent.com/meltface-80/MusicD-Meets-Material-Skin/main/repo.xml
   ```

3. Tick **MusicD meets Material** in the list, click **Apply**, and restart Lyrion when asked.
4. Clear your browser's (or the home-screen app's) website data once, so the new look loads.

It installs **as Material**, replacing the stock skin, so don't install stock Material alongside it. Updates come
through Lyrion's plugin manager.

## Android app

Download **MusicD-Material-1.1.14.apk** from the
[latest release](https://github.com/meltface-80/MusicD-Meets-Material-Skin/blob/main/dist/MusicD-Material-1.1.14.apk) and open it on your
phone (Android 8 or later; away from home needs a 64-bit phone). In the app, choose your Lyrion, then see
**Settings → This phone** and **Settings → Away from home**. Later versions come through **Settings → App update**,
which downloads the newest APK attached to a release here.

## More

- [The details](docs/DETAILS.md): everything the app does, installing by hand, how releases are made, versioning.
- [What changed](CHANGELOG.md).

Built on [LMS-Material](https://github.com/CDrummond/lms-material) by Craig Drummond, under its MIT License, which
this skin keeps.
