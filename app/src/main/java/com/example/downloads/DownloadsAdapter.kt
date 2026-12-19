package com.example.downloads

import android.content.Context
import android.text.format.Formatter
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.R
import com.example.databinding.ItemDownloadBinding

/**
 * Lightweight [ListAdapter] rendering download history entries with DiffUtil updates.
 */
class DownloadsAdapter(
    private val onOpenClick: (DownloadRecord) -> Unit,
    private val onRemoveClick: (DownloadRecord) -> Unit
) : ListAdapter<DownloadRecord, DownloadsAdapter.ViewHolder>(DiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemDownloadBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding, onOpenClick, onRemoveClick)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    class ViewHolder(
        private val binding: ItemDownloadBinding,
        private val onOpenClick: (DownloadRecord) -> Unit,
        private val onRemoveClick: (DownloadRecord) -> Unit
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(record: DownloadRecord) {
            val ctx = binding.root.context
            binding.downloadFileName.text = record.fileName

            val statusLabel = statusLabel(ctx, record.status)
            val sizeLabel = if (record.sizeBytes > 0L) {
                Formatter.formatShortFileSize(ctx, record.sizeBytes)
            } else {
                null
            }
            binding.downloadMeta.text = listOfNotNull(statusLabel, sizeLabel, record.relativeFolder)
                .joinToString(" • ")

            val canOpen = record.status == DownloadRecord.Status.COMPLETED
            binding.btnOpenDownloadItem.visibility = if (canOpen) View.VISIBLE else View.GONE
            binding.btnOpenDownloadItem.setOnClickListener { onOpenClick(record) }
            binding.btnRemoveDownloadItem.setOnClickListener { onRemoveClick(record) }
            binding.root.setOnClickListener {
                if (canOpen) onOpenClick(record)
            }

            val iconTint = when (record.status) {
                DownloadRecord.Status.COMPLETED -> R.color.cg_success
                DownloadRecord.Status.FAILED, DownloadRecord.Status.REMOVED -> R.color.cg_danger
                else -> R.color.cg_primary
            }
            binding.downloadItemIcon.setColorFilter(ContextCompat.getColor(ctx, iconTint))
        }

        private fun statusLabel(ctx: Context, status: DownloadRecord.Status): String = when (status) {
            DownloadRecord.Status.PENDING -> ctx.getString(R.string.download_status_pending)
            DownloadRecord.Status.RUNNING -> ctx.getString(R.string.download_status_running)
            DownloadRecord.Status.PAUSED -> ctx.getString(R.string.download_status_paused)
            DownloadRecord.Status.COMPLETED -> ctx.getString(R.string.download_status_completed)
            DownloadRecord.Status.FAILED -> ctx.getString(R.string.download_status_failed)
            DownloadRecord.Status.REMOVED -> ctx.getString(R.string.download_status_removed)
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<DownloadRecord>() {
        override fun areItemsTheSame(oldItem: DownloadRecord, newItem: DownloadRecord): Boolean =
            oldItem.downloadId == newItem.downloadId

        override fun areContentsTheSame(oldItem: DownloadRecord, newItem: DownloadRecord): Boolean =
            oldItem == newItem
    }
}
