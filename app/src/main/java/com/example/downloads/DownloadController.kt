package com.example.downloads

import android.app.DownloadManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.webkit.CookieManager
import android.webkit.MimeTypeMap
import android.webkit.URLUtil
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.R
import com.example.browser.AppleHostPolicy
import com.example.browser.BrowserPreferences

/**
 * Integrates WebView downloads with Android's system [DownloadManager],
 * maintaining lightweight history and completion notifications.
 */
class DownloadController(
    private val context: Context,
    private val preferences: BrowserPreferences,
    private val historyStore: DownloadHistoryStore,
    private val listener: Listener
) {

    interface Listener {
        fun onDownloadMessage(message: String)
        fun onDownloadHistoryUpdated(records: List<DownloadRecord>, activeCount: Int)
        fun onRequestNotificationPermission()
        fun onRequestLegacyStoragePermission(pending: PendingDownload)
    }

    data class PendingDownload(
        val url: String,
        val userAgent: String?,
        val contentDisposition: String?,
        val mimeType: String?,
        val referer: String?
    )

    private val downloadManager: DownloadManager =
        context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager

    private var receiverRegistered = false

    private val completionReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent?.action != DownloadManager.ACTION_DOWNLOAD_COMPLETE) return
            val id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L)
            if (id < 0L) return
            refreshAndNotifyCompletion(id)
        }
    }

    init {
        createNotificationChannel()
    }

    fun registerReceiver() {
        if (receiverRegistered) return
        val filter = IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE)
        ContextCompat.registerReceiver(
            context,
            completionReceiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED
        )
        receiverRegistered = true
        syncStatuses()
    }

    fun unregisterReceiver() {
        if (!receiverRegistered) return
        try {
            context.unregisterReceiver(completionReceiver)
        } catch (_: IllegalArgumentException) {
            // Already unregistered
        }
        receiverRegistered = false
    }

    fun enqueueDownload(pending: PendingDownload) {
        val url = pending.url.trim()
        when {
            url.startsWith("blob:", ignoreCase = true) ||
                url.startsWith("data:", ignoreCase = true) -> {
                listener.onDownloadMessage(context.getString(R.string.download_blob_unsupported))
                return
            }
            url.startsWith("http://", ignoreCase = true) -> {
                listener.onDownloadMessage(context.getString(R.string.download_http_blocked))
                return
            }
            !AppleHostPolicy.isValidHttpsUrl(url) -> {
                listener.onDownloadMessage(context.getString(R.string.blocked_unsupported_scheme))
                return
            }
        }

        // On Android 8.0–9.0 (API 26–28), public Downloads destination requires WRITE_EXTERNAL_STORAGE.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                listener.onRequestLegacyStoragePermission(pending)
                return
            }
        }

        // Gently request POST_NOTIFICATIONS on Android 13+ without blocking the download.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val notifGranted = ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!notifGranted) {
                listener.onRequestNotificationPermission()
            }
        }

        val resolvedMime = normalizeMimeType(url, pending.contentDisposition, pending.mimeType)
        val rawFileName = URLUtil.guessFileName(url, pending.contentDisposition, resolvedMime)
        val safeFileName = sanitizeFileName(rawFileName)
        val subPath = if (preferences.useDownloadSubfolder) {
            "$SUBFOLDER_NAME/$safeFileName"
        } else {
            safeFileName
        }
        val displayFolder = if (preferences.useDownloadSubfolder) {
            "Downloads/$SUBFOLDER_NAME"
        } else {
            "Downloads"
        }

        try {
            val request = DownloadManager.Request(Uri.parse(url)).apply {
                setTitle(safeFileName)
                setDescription(context.getString(R.string.app_name))
                setMimeType(resolvedMime)
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setAllowedOverMetered(true)
                setAllowedOverRoaming(false)
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, subPath)

                // Forward session cookie/UA/referer strictly in memory so authenticated
                // iCloud Drive/Mail/Photos downloads succeed without logging or storing secrets.
                val cookies = CookieManager.getInstance().getCookie(url)
                if (!cookies.isNullOrBlank()) {
                    addRequestHeader("Cookie", cookies)
                }
                if (!pending.userAgent.isNullOrBlank()) {
                    addRequestHeader("User-Agent", pending.userAgent)
                }
                if (!pending.referer.isNullOrBlank() && AppleHostPolicy.isValidHttpsUrl(pending.referer)) {
                    addRequestHeader("Referer", pending.referer)
                }
            }

            val downloadId = downloadManager.enqueue(request)
            historyStore.addOrUpdate(
                DownloadRecord(
                    downloadId = downloadId,
                    fileName = safeFileName,
                    mimeType = resolvedMime,
                    relativeFolder = displayFolder,
                    createdAtMillis = System.currentTimeMillis(),
                    status = DownloadRecord.Status.PENDING
                )
            )
            emitHistory()
            listener.onDownloadMessage(context.getString(R.string.download_started, safeFileName))
        } catch (e: Exception) {
            listener.onDownloadMessage(
                context.getString(R.string.download_enqueue_failed, e.localizedMessage ?: "unknown")
            )
        }
    }

    fun getHistory(): List<DownloadRecord> = historyStore.loadAll()

    fun syncStatuses(): List<DownloadRecord> {
        val records = historyStore.loadAll()
        if (records.isEmpty()) {
            listener.onDownloadHistoryUpdated(emptyList(), 0)
            return emptyList()
        }
        val updated = records.map { queryUpdatedRecord(it) }
        updated.forEach { historyStore.addOrUpdate(it) }
        val activeCount = updated.count {
            it.status == DownloadRecord.Status.PENDING ||
                it.status == DownloadRecord.Status.RUNNING ||
                it.status == DownloadRecord.Status.PAUSED
        }
        listener.onDownloadHistoryUpdated(updated, activeCount)
        return updated
    }

    fun removeEntry(downloadId: Long) {
        historyStore.remove(downloadId)
        emitHistory()
    }

    fun clearHistory() {
        historyStore.clear()
        emitHistory()
    }

    fun openDownloadedFile(record: DownloadRecord): Boolean {
        return try {
            val uri = downloadManager.getUriForDownloadedFile(record.downloadId) ?: return false
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, record.mimeType.ifBlank { "*/*" })
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun openSystemDownloads(): Boolean {
        return try {
            val intent = Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun refreshAndNotifyCompletion(downloadId: Long) {
        val existing = historyStore.loadAll().firstOrNull { it.downloadId == downloadId } ?: return
        val updated = queryUpdatedRecord(existing)
        historyStore.addOrUpdate(updated)
        emitHistory()

        when (updated.status) {
            DownloadRecord.Status.COMPLETED -> {
                val msg = context.getString(R.string.download_completed, updated.fileName)
                listener.onDownloadMessage(msg)
                postCompletionNotification(downloadId, msg, isSuccess = true)
            }
            DownloadRecord.Status.FAILED -> {
                val msg = context.getString(R.string.download_failed, updated.fileName)
                listener.onDownloadMessage(msg)
                postCompletionNotification(downloadId, msg, isSuccess = false)
            }
            else -> Unit
        }
    }

    private fun queryUpdatedRecord(record: DownloadRecord): DownloadRecord {
        return try {
            val query = DownloadManager.Query().setFilterById(record.downloadId)
            downloadManager.query(query)?.use { cursor ->
                if (!cursor.moveToFirst()) {
                    return record.copy(
                        status = if (record.status == DownloadRecord.Status.COMPLETED) {
                            DownloadRecord.Status.REMOVED
                        } else {
                            DownloadRecord.Status.FAILED
                        }
                    )
                }
                val statusCol = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
                val totalCol = cursor.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                val titleCol = cursor.getColumnIndex(DownloadManager.COLUMN_TITLE)
                val statusInt = if (statusCol >= 0) cursor.getInt(statusCol) else DownloadManager.STATUS_PENDING
                val size = if (totalCol >= 0) cursor.getLong(totalCol) else record.sizeBytes
                val title = if (titleCol >= 0) cursor.getString(titleCol)?.takeIf { it.isNotBlank() } else null
                val mappedStatus = when (statusInt) {
                    DownloadManager.STATUS_PENDING -> DownloadRecord.Status.PENDING
                    DownloadManager.STATUS_RUNNING -> DownloadRecord.Status.RUNNING
                    DownloadManager.STATUS_PAUSED -> DownloadRecord.Status.PAUSED
                    DownloadManager.STATUS_SUCCESSFUL -> DownloadRecord.Status.COMPLETED
                    else -> DownloadRecord.Status.FAILED
                }
                record.copy(
                    fileName = title ?: record.fileName,
                    sizeBytes = size,
                    status = mappedStatus
                )
            } ?: record
        } catch (_: Exception) {
            record
        }
    }

    private fun emitHistory() {
        val list = historyStore.loadAll()
        val activeCount = list.count {
            it.status == DownloadRecord.Status.PENDING ||
                it.status == DownloadRecord.Status.RUNNING ||
                it.status == DownloadRecord.Status.PAUSED
        }
        listener.onDownloadHistoryUpdated(list, activeCount)
    }

    private fun createNotificationChannel() {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.download_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = context.getString(R.string.download_channel_desc)
        }
        manager.createNotificationChannel(channel)
    }

    private fun postCompletionNotification(downloadId: Long, message: String, isSuccess: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText(message)
            .setPriority(if (isSuccess) NotificationCompat.PRIORITY_LOW else NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify((downloadId % Int.MAX_VALUE).toInt(), notification)
        } catch (_: SecurityException) {
            // Ignored if permission was revoked concurrently
        }
    }

    companion object {
        private const val SUBFOLDER_NAME = "CloudGate"
        private const val CHANNEL_ID = "cloudgate_downloads_channel"

        internal fun sanitizeFileName(raw: String?): String {
            val fallback = "icloud_download"
            if (raw.isNullOrBlank()) return fallback
            val stripped = raw
                .replace('\\', '_')
                .replace('/', '_')
                .replace("..", "_")
                .replace(Regex("[\\r\\n\\t\\x00-\\x1F]"), "")
                .trim()
            return stripped.ifBlank { fallback }.take(120)
        }

        internal fun normalizeMimeType(
            url: String,
            contentDisposition: String?,
            mimeType: String?
        ): String {
            val cleaned = mimeType?.substringBefore(';')?.trim()?.lowercase()
            if (!cleaned.isNullOrBlank() && cleaned != "application/octet-stream") {
                return cleaned
            }
            val guessedName = URLUtil.guessFileName(url, contentDisposition, cleaned)
            val ext = MimeTypeMap.getFileExtensionFromUrl(guessedName)?.lowercase()
            return if (!ext.isNullOrBlank()) {
                MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
            } else {
                cleaned ?: "application/octet-stream"
            }
        }
    }
}
