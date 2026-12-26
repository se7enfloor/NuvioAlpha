package com.nuvio.tv.livetv.data

import com.nuvio.tv.data.iptv.XtreamAccount
import com.nuvio.tv.livetv.model.PlaylistSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Settings > IPTV shows a login and its Live TV playlist as one source: they must find each other, and only each other. */
class XtreamAccountPlaylistTest {

    private fun account(server: String, user: String) =
        XtreamAccount(id = "a", name = "A", server = server, username = user, password = "p")

    private fun xtream(id: String, server: String, user: String) =
        PlaylistSource(id = id, name = id, url = "", xtreamServer = server, xtreamUsername = user, xtreamPassword = "other")

    @Test
    fun `the same login is found whatever its password, letter case or trailing slash`() {
        val playlists = listOf(
            xtream("one", "http://other.example:8080", "user"),
            xtream("two", "http://LINE.example:8080/", " user ")
        )
        assertEquals("two", playlists.playlistOf(account("http://line.example:8080", "user"))?.id)
    }

    @Test
    fun `another username, server or an M3U link is not the login's playlist`() {
        val playlists = listOf(
            xtream("user2", "http://line.example:8080", "user2"),
            xtream("port", "http://line.example:9090", "user"),
            PlaylistSource(id = "m3u", name = "m3u", url = "http://line.example:8080/get.php?username=user&password=p")
        )
        assertNull(playlists.playlistOf(account("http://line.example:8080", "user")))
    }
}
