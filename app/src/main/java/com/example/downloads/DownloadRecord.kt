package com.example.downloads

/**
 * Lightweight record representing a file downloaded via Android DownloadManager.
 * Stores only display metadata and the DownloadManager ID — never auth cookies or query tokens.
 */
data class DownloadRecord(
    val downloadId: Long,
    val fileName: String,
    val mimeType: String,
    val relativeFolder: String,
    val createdAtMillis: Long,
    val sizeBytes: Long = -1L,
    val status: Status = Status.PENDING
) {
    enum class Status {
        PENDING,
        RUNNING,
        PAUSED,
        COMPLETED,
        FAILED,
        REMOVED;

        companion object {
            fun fromName(name: String?): Status =
                entries.firstOrNull { it.name == name } ?: PENDING
        }
    }
}
