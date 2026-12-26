package com.nuvio.tv.data.iptv

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The Xtream logins' movie and series lists, for finding a provider copy of the title being
 * opened. Each title is kept with its cleaned "core" name (a row for each of [VodTitles.coreKeys]) and, when the
 * provider sends it, its TMDB id.
 *
 * The version goes up with every change to [VodTitles.coreKeys]: the lists are then fetched again.
 */
@Singleton
class IptvVodDatabase @Inject constructor(@ApplicationContext context: Context) :
    SQLiteOpenHelper(context.applicationContext, "iptv_vod.db", null, 3) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE vod (acc TEXT NOT NULL, kind INTEGER NOT NULL, id TEXT NOT NULL, name TEXT NOT NULL, " +
                "core TEXT NOT NULL, year INTEGER, tmdb TEXT, ext TEXT)"
        )
        db.execSQL("CREATE INDEX vod_tmdb ON vod (kind, tmdb)")
        db.execSQL("CREATE INDEX vod_core ON vod (kind, core)")
        db.execSQL("CREATE INDEX vod_acc ON vod (acc, kind)")
        db.execSQL("CREATE TABLE src (acc TEXT NOT NULL, kind INTEGER NOT NULL, updated INTEGER NOT NULL, count INTEGER NOT NULL, PRIMARY KEY (acc, kind))")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS vod")
        db.execSQL("DROP TABLE IF EXISTS src")
        onCreate(db)
    }

    /** When a login's list of [kind] was last stored, or null. */
    fun updated(acc: String, kind: VodKind): Long? =
        readableDatabase.rawQuery(
            "SELECT updated FROM src WHERE acc = ? AND kind = ?",
            arrayOf(acc, kind.ordinal.toString())
        ).use { c -> if (c.moveToFirst()) c.getLong(0) else null }

    /** How many movies and series are stored for [accounts]. */
    fun counts(accounts: Collection<String>): Pair<Int, Int> {
        if (accounts.isEmpty()) return 0 to 0
        val marks = accounts.joinToString(",") { "?" }
        var movies = 0
        var series = 0
        readableDatabase.rawQuery(
            "SELECT kind, SUM(count) FROM src WHERE acc IN ($marks) GROUP BY kind",
            accounts.toTypedArray()
        ).use { c ->
            while (c.moveToNext()) {
                if (c.getInt(0) == VodKind.MOVIE.ordinal) movies = c.getInt(1) else series = c.getInt(1)
            }
        }
        return movies to series
    }

    /**
     * Replaces one login's list of [kind]. [fill] hands over each title as it is read; nothing
     * changes if it throws.
     */
    fun replace(acc: String, kind: VodKind, fill: ((VodEntry) -> Unit) -> Int) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("vod", "acc = ? AND kind = ?", arrayOf(acc, kind.ordinal.toString()))
            val insert = db.compileStatement(
                "INSERT INTO vod (acc, kind, id, name, core, year, tmdb, ext) VALUES (?, ?, ?, ?, ?, ?, ?, ?)"
            )
            val count = fill { e ->
                for (core in VodTitles.coreKeys(e.name)) {
                    insert.clearBindings()
                    insert.bindString(1, acc)
                    insert.bindLong(2, kind.ordinal.toLong())
                    insert.bindString(3, e.id)
                    insert.bindString(4, e.name)
                    insert.bindString(5, core)
                    e.year?.let { insert.bindLong(6, it.toLong()) }
                    e.tmdbId?.let { insert.bindString(7, it) }
                    e.ext?.let { insert.bindString(8, it) }
                    insert.executeInsert()
                }
            }
            db.insertWithOnConflict(
                "src",
                null,
                ContentValues().apply {
                    put("acc", acc)
                    put("kind", kind.ordinal)
                    put("updated", System.currentTimeMillis())
                    put("count", count)
                },
                SQLiteDatabase.CONFLICT_REPLACE
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun forget(acc: String) {
        writableDatabase.run {
            beginTransaction()
            try {
                delete("vod", "acc = ?", arrayOf(acc))
                delete("src", "acc = ?", arrayOf(acc))
                setTransactionSuccessful()
            } finally {
                endTransaction()
            }
        }
    }

    /** Titles of [kind] in [accounts] with this TMDB id. */
    fun byTmdb(kind: VodKind, tmdbId: String, accounts: Collection<String>): List<VodEntry> =
        query("tmdb = ?", tmdbId, kind, accounts)

    /** Titles of [kind] in [accounts] whose cleaned name is [core]. */
    fun byCore(kind: VodKind, core: String, accounts: Collection<String>): List<VodEntry> =
        query("core = ?", core, kind, accounts)

    private fun query(where: String, value: String, kind: VodKind, accounts: Collection<String>): List<VodEntry> {
        if (accounts.isEmpty()) return emptyList()
        val marks = accounts.joinToString(",") { "?" }
        return readableDatabase.rawQuery(
            "SELECT acc, id, name, year, tmdb, ext FROM vod WHERE kind = ? AND $where AND acc IN ($marks) LIMIT 40",
            arrayOf(kind.ordinal.toString(), value) + accounts.toTypedArray()
        ).use { c -> buildList { while (c.moveToNext()) add(c.toEntry(kind)) } }
    }

    private fun Cursor.toEntry(kind: VodKind) = VodEntry(
        accountId = getString(0),
        kind = kind,
        id = getString(1),
        name = getString(2),
        year = if (isNull(3)) null else getInt(3),
        tmdbId = if (isNull(4)) null else getString(4),
        ext = if (isNull(5)) null else getString(5)
    )
}
