package com.example.notificationreader.history

import android.content.ContentValues
import com.example.notificationreader.HistorySearch
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class NotificationHistoryRepository private constructor(context: Context) {
    private val database = NotificationHistoryDatabase(context.applicationContext)
    private val executor: ExecutorService = Executors.newSingleThreadExecutor()

    fun saveAsync(record: NotificationHistoryRecord) {
        executor.execute {
            save(record)
        }
    }

    fun save(record: NotificationHistoryRecord): Boolean {
        val db = database.writableDatabase
        if (hasRecentContentDuplicate(db, record)) return false

        val inserted = db.insertWithOnConflict(
            TABLE,
            null,
            record.toContentValues(),
            SQLiteDatabase.CONFLICT_IGNORE
        )
        if (inserted != -1L) {
            trimToLimit(db)
            return true
        }

        val existing = findByStorageKey(db, record.storageKey)
        return when (NotificationHistoryUpsertPolicy.actionFor(existing, record)) {
            NotificationHistoryUpsertAction.SAVED -> {
                true
            }
            NotificationHistoryUpsertAction.UPDATED -> {
                db.update(
                    TABLE,
                    record.toContentValues(),
                    "id = ?",
                    arrayOf(requireNotNull(existing).id.toString())
                )
                trimToLimit(db)
                true
            }
            NotificationHistoryUpsertAction.UNCHANGED -> {
                false
            }
        }
    }

    fun setStarred(id: Long, starred: Boolean) {
        val values = ContentValues().apply { put("starred", if (starred) 1 else 0) }
        database.writableDatabase.update(TABLE, values, "id = ?", arrayOf(id.toString()))
    }

    // Match in Kotlin so Polish upper/lower-case letters work on SQLite builds without ICU.
    fun loadPage(
        packageName: String?,
        starredOnly: Boolean,
        query: String,
        limit: Int,
        onLoaded: (List<NotificationHistoryRecord>) -> Unit
    ) {
        executor.execute {
            val conditions = mutableListOf<String>()
            if (packageName != null) conditions += "package_name = ?"
            if (starredOnly) conditions += "starred = 1"
            val search = HistorySearch(query)
            val records = database.readableDatabase.query(
                TABLE, RECORD_COLUMNS, conditions.joinToString(" AND ").ifBlank { null },
                packageName?.let { arrayOf(it) }, null, null, "posted_at DESC, saved_at DESC, id DESC",
                if (query.isBlank()) limit.toString() else null
            ).use { cursor ->
                val result = mutableListOf<NotificationHistoryRecord>()
                while (result.size < limit && cursor.moveToNext()) {
                    val record = cursor.toRecord()
                    if (query.isBlank() || search.matches(record)) result.add(record)
                }
                result
            }
            onLoaded(records)
        }
    }

    fun byId(id: Long): NotificationHistoryRecord? =
        queryRecords("id = ?", arrayOf(id.toString()), "id", "1").firstOrNull()

    fun applicationSummaries(): List<ApplicationHistorySummary> {
        val db = database.readableDatabase
        val cursor = db.rawQuery(
            """
            SELECT package_name, application_name, COUNT(*) AS notification_count, MAX(posted_at) AS newest_posted_at
            FROM $TABLE
            GROUP BY package_name
            ORDER BY newest_posted_at DESC
            """.trimIndent(),
            null
        )
        return cursor.use { c ->
            val summaries = mutableListOf<ApplicationHistorySummary>()
            while (c.moveToNext()) {
                summaries.add(
                    ApplicationHistorySummary(
                        packageName = c.getString(0),
                        applicationName = c.getString(1),
                        notificationCount = c.getInt(2),
                        newestPostedAt = c.getLong(3)
                    )
                )
            }
            summaries
        }
    }

    fun delete(id: Long) {
        database.writableDatabase.delete(TABLE, "id = ?", arrayOf(id.toString()))
    }

    fun deleteByPackage(packageName: String) {
        database.writableDatabase.delete(TABLE, "package_name = ?", arrayOf(packageName))
    }

    fun clear() {
        database.writableDatabase.delete(TABLE, null, null)
    }

    fun close() {
        executor.shutdown()
        database.close()
    }

    private fun queryRecords(
        selection: String?,
        selectionArgs: Array<String>?,
        orderBy: String,
        limit: String?
    ): List<NotificationHistoryRecord> {
        val db = database.readableDatabase
        val cursor = db.query(
            TABLE,
            RECORD_COLUMNS,
            selection,
            selectionArgs,
            null,
            null,
            orderBy,
            limit
        )
        return cursor.use { c ->
            val records = mutableListOf<NotificationHistoryRecord>()
            while (c.moveToNext()) records.add(c.toRecord())
            records
        }
    }

    private fun findByStorageKey(db: SQLiteDatabase, storageKey: String): NotificationHistoryRecord? {
        val cursor = db.query(
            TABLE,
            RECORD_COLUMNS,
            "storage_key = ?",
            arrayOf(storageKey),
            null,
            null,
            null,
            "1"
        )
        return cursor.use { c ->
            if (c.moveToNext()) c.toRecord() else null
        }
    }

    private fun hasRecentContentDuplicate(
        db: SQLiteDatabase,
        incoming: NotificationHistoryRecord
    ): Boolean {
        val lowerBoundSavedAt = incoming.savedAt -
            NotificationHistoryContentDuplicatePolicy.DEFAULT_DUPLICATE_CONTENT_WINDOW_MILLIS
        val incomingFingerprint = NotificationHistoryContentFingerprint.from(incoming)
        val cursor = db.query(
            TABLE,
            RECORD_COLUMNS,
            "package_name = ? AND saved_at >= ? AND saved_at <= ?",
            arrayOf(incoming.packageName, lowerBoundSavedAt.toString(), incoming.savedAt.toString()),
            null,
            null,
            "saved_at ASC, id ASC",
            null
        )
        return cursor.use { c ->
            while (c.moveToNext()) {
                val existing = c.toRecord()
                if (NotificationHistoryContentFingerprint.from(existing) == incomingFingerprint) {
                    return@use true
                }
            }
            false
        }
    }

    private fun trimToLimit(db: SQLiteDatabase) {
        db.execSQL(
            """
            DELETE FROM $TABLE
            WHERE id NOT IN (
                SELECT id FROM $TABLE
                ORDER BY posted_at DESC, saved_at DESC, id DESC
                LIMIT ${NotificationHistoryLimitPolicy.MAX_RECORDS}
            )
            """.trimIndent()
        )
    }

    private fun NotificationHistoryRecord.toContentValues(): ContentValues {
        return ContentValues().apply {
            put("notification_key", notificationKey)
            put("package_name", packageName)
            put("application_name", applicationName)
            put("title", title)
            put("text", text)
            put("expanded_text", expandedText)
            put("sub_text", subText)
            put("posted_at", postedAt)
            put("saved_at", savedAt)
            put("has_image_or_large_icon", if (hasImageOrLargeIcon) 1 else 0)
            put("storage_key", storageKey)
        }
    }

    private fun Cursor.toRecord(): NotificationHistoryRecord {
        return NotificationHistoryRecord(
            id = getLong(0),
            notificationKey = getString(1),
            packageName = getString(2),
            applicationName = getString(3),
            title = getString(4),
            text = getString(5),
            expandedText = getString(6),
            subText = getString(7),
            postedAt = getLong(8),
            savedAt = getLong(9),
            hasImageOrLargeIcon = getInt(10) == 1,
            storageKey = getString(11),
            starred = getInt(12) != 0
        )
    }

    companion object {
        private const val TABLE = "notifications"
        private val RECORD_COLUMNS = arrayOf(
            "id",
            "notification_key",
            "package_name",
            "application_name",
            "title",
            "text",
            "expanded_text",
            "sub_text",
            "posted_at",
            "saved_at",
            "has_image_or_large_icon",
            "storage_key",
            "starred"
        )

        @Volatile
        private var instance: NotificationHistoryRepository? = null

        fun getInstance(context: Context): NotificationHistoryRepository {
            return instance ?: synchronized(this) {
                instance ?: NotificationHistoryRepository(context).also { instance = it }
            }
        }
    }
}
