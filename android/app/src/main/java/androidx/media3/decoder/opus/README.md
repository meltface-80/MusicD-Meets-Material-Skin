# Media3's Opus decoder module, in the app

These four files are `libraries/decoder_opus` from
[androidx/media](https://github.com/androidx/media) at 1.8.0 (the Media3
version the app uses), under their Apache 2.0 headers, as Mallard
(meltface-80/MusicD-LMS-Remote) and Mandarin carry them. The one change is
Mallard's: `OpusDecoder.lastHeaderGain`, the Ogg header gain the last decoder
was given. Media3 does not publish this module as a library (it must be built
with libopus), so the app's own native build (`src/main/cpp/CMakeLists.txt`)
builds libopus 1.5.2, its SHA-256 pinned.

Why: Android's own Opus decoder gives 16-bit PCM. This one decodes to float,
so the plugin's Opus (made from 64-bit float by mallarddsp) reaches the phone,
and a USB DAC, at 24/48. The package name is Media3's because the JNI symbols
in `opus_jni.cc` are named after it, and `DefaultRenderersFactory` finds
`LibopusAudioRenderer` by this name.
