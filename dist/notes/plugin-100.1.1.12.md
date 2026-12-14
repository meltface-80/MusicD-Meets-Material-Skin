MusicD meets Material plugin **100.1.1.12** for Lyrion, released beside app 1.1.12: away from home with Opus chosen, the file itself never comes over mobile data any more. Install or update through Lyrion's plugin manager (this repository's `repo.xml`), then restart Lyrion, and update the app from its Settings → App update.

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
