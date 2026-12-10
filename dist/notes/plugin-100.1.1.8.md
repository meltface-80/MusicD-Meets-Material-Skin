MusicD meets Material plugin **100.1.1.8** for Lyrion, released beside app 1.1.8: other plugins' menu entries, such as Listen Later's, on Qobuz albums and the rest. Install or update through Lyrion's plugin manager (this repository's `repo.xml`), then restart Lyrion.

### Fixed
- Other plugins' entries in Material's menus, missing here: Listen Later's **Add to Listen Later** and **Add to Wish
  List** on a Qobuz album (New Releases on the home screen, or any Qobuz list), on library albums, and on tracks in the
  queue and Now Playing. This Material is built on 6.4.2, and plugins hand Material these entries in a way only newer
  Materials take (6.4.4 to 6.5.0); that part of them is ported here. Listen Later's own list keeps them off, as it asks,
  and its section headings are headings again (6.4.3's `header-basic`).
