package com.example.japaneseimmersion

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.util.Log
import java.net.HttpURLConnection
import java.net.URI
import java.time.LocalDate

internal class EditionStore(context: Context) : SQLiteOpenHelper(context, "editions.db", null, 1) {
    private val assets = context.assets

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE editions (date TEXT PRIMARY KEY, document TEXT NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun today(): Edition {
        val today = LocalDate.now()
        val cached = find("date <= ?", today.toString())
        val bundled = bundledDocument(today)
        val local = cached?.takeIf { bundled == null || it.compareVersionTo(bundled.first) >= 0 }
        val remote = fetch(today)
        val newestLocal = local ?: bundled?.first
        if (remote != null && (newestLocal == null || remote.first.compareVersionTo(newestLocal) >= 0)) {
            save(remote.first, remote.second)
            return remote.first
        }
        return local ?: checkNotNull(bundled) { "No edition available through $today" }.let { (edition, document) ->
            save(edition, document)
            edition
        }
    }

    private fun find(selection: String, date: String): Edition? =
        readableDatabase.query("editions", arrayOf("document"), selection, arrayOf(date),
            null, null, "date DESC", "1").use { cursor ->
            if (cursor.moveToFirst()) Edition.read(cursor.getString(0)) else null
        }

    private fun bundledDocument(through: LocalDate): Pair<Edition, String>? {
        val throughFile = "$through.json"
        val file = assets.list("").orEmpty()
            .filter { it <= throughFile && editionFilename.matches(it) }
            .maxOrNull() ?: return null
        val document = assets.open(file).bufferedReader().use { it.readText() }
        val edition = Edition.read(document)
        check("${edition.date}.json" == file) { "Edition date does not match $file" }
        return edition to document
    }

    private fun save(edition: Edition, document: String) {
        val values = ContentValues().apply {
            put("date", edition.date.toString())
            put("document", document)
        }
        writableDatabase.insertWithOnConflict("editions", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    private fun fetch(through: LocalDate): Pair<Edition, String>? {
        val origin = BuildConfig.EDITION_API_URL
        if (origin.isEmpty()) return null

        return try {
            val url = URI("$origin/v1/editions/latest?through=$through").toURL()
            val connection = url.openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = 2500
                connection.readTimeout = 2500
                if (connection.responseCode != HttpURLConnection.HTTP_OK) return null
                val document = connection.inputStream.bufferedReader().use { it.readText() }
                val edition = Edition.read(document)
                require(edition.date <= through)
                edition to document
            } finally {
                connection.disconnect()
            }
        } catch (error: Exception) {
            Log.w("EditionStore", "Could not fetch daily edition", error)
            null
        }
    }
}

private val editionFilename = Regex("""\d{4}-\d{2}-\d{2}\.json""")

private fun Edition.compareVersionTo(other: Edition): Int =
    compareValuesBy(this, other, Edition::date, Edition::revision)
