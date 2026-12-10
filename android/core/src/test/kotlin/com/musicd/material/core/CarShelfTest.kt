package com.musicd.material.core

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CarShelfTest {
    @Test fun twoTabsAndTheirQueries() {
        assertEquals(listOf("random", "new"), CarShelf.TABS.map { it.first })
        assertEquals(listOf("albums", 0, 20, "sort:random", "tags:laj"), CarShelf.query(CarShelf.RANDOM))
        assertEquals("sort:new", CarShelf.query(CarShelf.NEW)!![3])
        assertNull(CarShelf.query(CarShelf.ANY))
        assertEquals(listOf("albums", 0, 1, "sort:random", "tags:l"), CarShelf.ONE_AT_RANDOM)
    }

    @Test fun lyrionsAlbumsAsTheCarsOwn() {
        val r = JSONObject("""{"albums_loop":[
            {"id":42,"album":"Blue","artist":"Joni Mitchell","artwork_track_id":"7f3a9c1e"},
            {"id":"43","album":"","artist":"","artwork_track_id":0},
            {"album":"no id"},
            {"id":"1;drop","album":"bad id"}]}""")
        val a = CarShelf.albums(r)
        assertEquals(2, a.size)
        assertEquals(CarShelf.Album("42", "Blue", "Joni Mitchell", "7f3a9c1e"), a[0])
        assertEquals("album:42", a[0].mediaId)
        assertEquals("/music/7f3a9c1e/cover_240x240_o", CarShelf.coverPath(a[0]))
        assertEquals("Unknown album", a[1].title)
        assertNull(CarShelf.coverPath(a[1]))
        assertEquals(emptyList<CarShelf.Album>(), CarShelf.albums(null))
    }

    @Test fun aTapPlaysTheAlbumItNames() {
        assertEquals("42", CarShelf.albumOf("album:42"))
        assertNull(CarShelf.albumOf("any"))
        assertNull(CarShelf.albumOf("album:"))
        assertNull(CarShelf.albumOf("album:1 album_id:2"))
        assertEquals(listOf("playlistcontrol", "cmd:load", "album_id:42"), CarShelf.play("42"))
    }

    @Test fun voiceAsksLyrionForTheAlbumNamed() {
        assertEquals(listOf("albums", 0, 1, "search:blue", "tags:l"), CarShelf.search("  blue "))
        assertNull(CarShelf.search(""))
        assertNull(CarShelf.search(null))
        assertEquals(100, (CarShelf.search("x".repeat(300))!![3] as String).removePrefix("search:").length)
    }

    @Test fun onlyTheCarAndItsKindMayBrowse() {
        assertEquals(true, CarShelf.mayBrowse("com.google.android.projection.gearhead", "com.musicd.material"))
        assertEquals(true, CarShelf.mayBrowse("com.musicd.material", "com.musicd.material"))
        assertEquals(false, CarShelf.mayBrowse("com.example.snoop", "com.musicd.material"))
    }
}
