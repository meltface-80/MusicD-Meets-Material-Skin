MusicD meets Material plugin **100.1.1.6** for Lyrion, released beside app 1.1.6. The plugin itself is unchanged since 100.1.1.5: updating it is optional. Install or update through Lyrion's plugin manager (this repository's `repo.xml`), then restart Lyrion.

### Fixed
- App 1.1.5 showed "Web page not available … net::ERR_CONNECTION_REFUSED" instead of Material. The app's own address
  for the page listened on Android's loopback, which is IPv6 (::1), while the page is loaded from 127.0.0.1. It now
  listens on 127.0.0.1 itself. Also on phones before Android 13, Material's requests with a body (its commands) would
  have failed: they were read with a Java call those phones don't have. A test now stops such calls in the app's core.
