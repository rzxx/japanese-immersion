package com.example.japaneseimmersion

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.util.Log
import androidx.core.database.sqlite.transaction
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import java.time.LocalDate

internal data class ReadingLibrary(val edition: Edition?, val dates: List<LocalDate>?) {
    val latestDate: LocalDate? get() = dates?.firstOrNull()
}

internal class EditionStore(context: Context) : SQLiteOpenHelper(context, "editions.db", null, 2) {
    private val language = HelpLanguage.read(context)

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE editions (date TEXT PRIMARY KEY, document TEXT NOT NULL)")
        createArchiveCache(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) createArchiveCache(db)
    }

    private fun createArchiveCache(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE archive_cache (origin TEXT PRIMARY KEY, document TEXT NOT NULL, etag TEXT)")
    }

    fun latest(fallbackDate: LocalDate): ReadingLibrary {
        val archive = refreshArchive()
        val dates = archive?.editions?.keys?.sortedDescending()
        val date = dates?.firstOrNull() ?: fallbackDate
        return ReadingLibrary(open(date, archive?.editions?.get(date)), dates)
    }

    fun onDate(date: LocalDate): Edition {
        val link = checkNotNull(cachedArchive()?.archive?.editions?.get(date)) { "Edition is absent from the archive: $date" }
        return checkNotNull(open(date, link)) { "Edition is unavailable for $date" }
    }

    private fun open(date: LocalDate, link: EditionLink?): Edition? {
        val local = cachedDocument(readableDatabase, date)
        if (link != null && (local == null || local.edition.revision < link.revision)) {
            request(link.path) { connection ->
                if (connection.responseCode != HttpURLConnection.HTTP_OK) return@request null
                val document = connection.inputStream.bufferedReader().use { it.readText() }
                val edition = Edition.read(document, language)
                check(edition.date == date && edition.revision == link.revision)
                EditionDocument(edition, document)
            }?.let {
                save(it)
                return it.edition
            }
        }
        return local?.edition
    }

    private fun save(value: EditionDocument) {
        // An older download finishing later must not replace a correction.
        writableDatabase.transaction {
            val date = value.edition.date
            val current = cachedDocument(this, date)
            if (current == null || current.edition.revision < value.edition.revision) {
                val values = ContentValues().apply {
                    put("date", date.toString())
                    put("document", value.document)
                }
                insertWithOnConflict("editions", null, values, SQLiteDatabase.CONFLICT_REPLACE)
            }
        }
    }

    private fun cachedDocument(db: SQLiteDatabase, date: LocalDate): EditionDocument? = db.query(
        "editions", arrayOf("document"), "date = ?", arrayOf(date.toString()), null, null, null,
    ).use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0).let { EditionDocument(Edition.read(it, language), it) } else null
    }

    private fun refreshArchive(): PublishedArchive? {
        val cached = cachedArchive()
        return request("/archive.json") { connection ->
            cached?.etag?.let { connection.setRequestProperty("If-None-Match", it) }
            when (connection.responseCode) {
                HttpURLConnection.HTTP_NOT_MODIFIED -> cached?.archive
                HttpURLConnection.HTTP_OK -> {
                    val document = connection.inputStream.bufferedReader().use { it.readText() }
                    val archive = PublishedArchive.read(document)
                    val values = ContentValues().apply {
                        put("origin", BuildConfig.EDITION_API_URL)
                        put("document", document)
                        put("etag", connection.getHeaderField("ETag"))
                    }
                    writableDatabase.insertWithOnConflict("archive_cache", null, values, SQLiteDatabase.CONFLICT_REPLACE)
                    archive
                }
                else -> null
            }
        } ?: cached?.archive
    }

    private fun cachedArchive(): CachedArchive? = readableDatabase.query(
        "archive_cache", arrayOf("document", "etag"), "origin = ?", arrayOf(BuildConfig.EDITION_API_URL),
        null, null, null,
    ).use { cursor ->
        if (cursor.moveToFirst()) CachedArchive(PublishedArchive.read(cursor.getString(0)), cursor.getString(1)) else null
    }

    private fun <T> request(path: String, read: (HttpURLConnection) -> T?): T? {
        val origin = BuildConfig.EDITION_API_URL
        if (origin.isEmpty()) return null
        return try {
            val connection = URI(origin + path).toURL().openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = 2500
                connection.readTimeout = 2500
                connection.instanceFollowRedirects = false
                read(connection)
            } finally {
                connection.disconnect()
            }
        } catch (error: Exception) {
            Log.w("EditionStore", "Could not fetch $path", error)
            null
        }
    }

    private data class EditionDocument(val edition: Edition, val document: String)
    private data class CachedArchive(val archive: PublishedArchive, val etag: String?)
}

private val revisionFile = Regex("""/editions/(\d{4}-\d{2}-\d{2})\.r([1-9]\d*)\.json""")
private data class EditionLink(val path: String, val revision: Int)

private data class PublishedArchive(val editions: Map<LocalDate, EditionLink>) {
    companion object {
        fun read(document: String): PublishedArchive {
            val json = JSONObject(document)
            val entries = json.getJSONObject("editions")
            val editions = entries.keys().asSequence().associate { key ->
                val path = entries.getString(key)
                val match = checkNotNull(revisionFile.matchEntire(path))
                check(match.groupValues[1] == key)
                LocalDate.parse(key) to EditionLink(path, match.groupValues[2].toInt())
            }
            val latest = if (json.isNull("latest")) null else LocalDate.parse(json.getString("latest"))
            check(latest == editions.keys.maxOrNull())
            return PublishedArchive(editions)
        }
    }
}
