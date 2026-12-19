package com.example.downloads

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/**
 * Minimal JSON-backed download history store using SharedPreferences.
 * Avoids pulling in Room/SQLite dependencies for a lightweight browser utility.
 * Excluded from Android cloud backups via backup_rules.xml / data_extraction_rules.xml.
 */
class DownloadHistoryStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadAll(): List<DownloadRecord> {
        val raw = prefs.getString(KEY_ITEMS, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList(array.length()) {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    add(
                        DownloadRecord(
                            downloadId = obj.optLong("id", -1L),
                            fileName = obj.optString("name", "download"),
                            mimeType = obj.optString("mime", "*/*"),
                            relativeFolder = obj.optString("folder", "Downloads"),
                            createdAtMillis = obj.optLong("ts", 0L),
                            sizeBytes = obj.optLong("size", -1L),
                            status = DownloadRecord.Status.fromName(obj.optString("status"))
                        )
                    )
                }
            }.filter { it.downloadId >= 0L }
                .sortedByDescending { it.createdAtMillis }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun addOrUpdate(record: DownloadRecord) {
        val current = loadAll().toMutableList()
        val index = current.indexOfFirst { it.downloadId == record.downloadId }
        if (index >= 0) {
            current[index] = record
        } else {
            current.add(0, record)
        }
        save(current.take(MAX_HISTORY_ITEMS))
    }

    fun remove(downloadId: Long) {
        val updated = loadAll().filterNot { it.downloadId == downloadId }
        save(updated)
    }

    fun clear() {
        prefs.edit().remove(KEY_ITEMS).apply()
    }

    private fun save(records: List<DownloadRecord>) {
        val array = JSONArray()
        for (item in records) {
            array.put(
                JSONObject()
                    .put("id", item.downloadId)
                    .put("name", item.fileName)
                    .put("mime", item.mimeType)
                    .put("folder", item.relativeFolder)
                    .put("ts", item.createdAtMillis)
                    .put("size", item.sizeBytes)
                    .put("status", item.status.name)
            )
        }
        prefs.edit().putString(KEY_ITEMS, array.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "cloudgate_downloads"
        private const val KEY_ITEMS = "items_json"
        private const val MAX_HISTORY_ITEMS = 100
    }
}
