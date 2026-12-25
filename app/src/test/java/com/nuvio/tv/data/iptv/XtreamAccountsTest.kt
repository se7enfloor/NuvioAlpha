package com.nuvio.tv.data.iptv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class XtreamAccountsTest {
    private fun account(
        id: String,
        server: String = "http://line.example.com:8080",
        user: String = "ali",
        name: String = "line.example.com",
        password: String = "p"
    ) = XtreamAccount(id = id, name = name, server = server, username = user, password = password)

    @Test
    fun `the same login takes the incoming choices and keeps its id`() {
        val merged = mergeAccounts(
            listOf(account("here"), account("other", user = "veli")),
            listOf(account("there", name = "Salon", password = "new").copy(streamFormat = "m3u8", enabled = false))
        )

        assertEquals(listOf("here", "other"), merged.map { it.id })
        assertEquals("Salon", merged[0].name)
        assertEquals("new", merged[0].password)
        assertEquals("m3u8", merged[0].streamFormat)
        assertEquals(false, merged[0].enabled)
    }

    @Test
    fun `a server written another way is still the same login`() {
        val merged = mergeAccounts(
            listOf(account("here")),
            listOf(account("there", server = "line.example.com:8080/get.php?username=ali&password=p"))
        )
        assertEquals(listOf("here"), merged.map { it.id })
    }

    @Test
    fun `another user or port is another account`() {
        val merged = mergeAccounts(
            listOf(account("a")),
            listOf(account("b", user = "veli"), account("c", server = "http://line.example.com:9090"))
        )
        assertEquals(listOf("a", "b", "c"), merged.map { it.id })
    }

    @Test
    fun `a login twice in the backup is added once`() {
        assertEquals(1, mergeAccounts(emptyList(), listOf(account("a"), account("b"))).size)
    }

    @Test
    fun `a backup gives the same accounts back without their last state`() {
        val kept = account("a", name = "Türkçe ad", password = "ş&+ \"q").copy(
            enabled = false, streamFormat = "ts", userAgent = "VLC/3"
        )
        val saved = kept.copy(lastUpdatedMs = 5L, lastError = "x", channelCount = 9)

        assertEquals(listOf(kept), decodeAccountBackup(encodeAccountBackup(listOf(saved))))
        assertTrue(decodeAccountBackup(encodeAccountBackup(emptyList())).isEmpty())
    }

    @Test
    fun `a backup from a newer version still reads`() {
        val raw = """{"accounts":[{"id":"a","name":"n","server":"http://x.example","username":"u","password":"p","later":1}],"v":2}"""
        assertEquals("a", decodeAccountBackup(raw).single().id)
    }

    @Test
    fun `an account shows its shortened host until it is given a name`() {
        assertEquals("Example", account("a").displayLabel())
        assertEquals("Salon TV", account("a", name = "Salon TV").displayLabel())
        // A typed name stays as typed, even one that looks like a host.
        assertEquals("tv.salon.net", account("a", name = "tv.salon.net").displayLabel())
    }

    @Test
    fun `short labels leave addresses alone and look past shared domains`() {
        assertEquals("192.168.1.5", shortAccountLabel("192.168.1.5"))
        assertEquals("Example", shortAccountLabel("tv.example.co.uk"))
        assertEquals("Salon", shortAccountLabel("salon.duckdns.org"))
        assertEquals("Example-tv", shortAccountLabel("line.example-tv.com"))
    }
}
