package com.example.downloads

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.R
import com.example.databinding.SheetDownloadsBinding
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * Dedicated Material 3 bottom sheet displaying DownloadManager history,
 * storage location, and quick actions to open or clear entries.
 */
object DownloadsBottomSheet {

    fun show(
        context: Context,
        useSubfolder: Boolean,
        downloadController: DownloadController,
        onMessage: (String) -> Unit
    ) {
        val dialog = BottomSheetDialog(context)
        val binding = SheetDownloadsBinding.inflate(LayoutInflater.from(context))
        dialog.setContentView(binding.root)

        val folderLabel = if (useSubfolder) "Downloads/CloudGate" else "Downloads"
        binding.downloadsLocationText.text = context.getString(R.string.downloads_location_label, folderLabel)

        lateinit var adapter: DownloadsAdapter
        fun refreshList() {
            val items = downloadController.syncStatuses()
            adapter.submitList(items)
            val isEmpty = items.isEmpty()
            binding.downloadsEmptyState.visibility = if (isEmpty) View.VISIBLE else View.GONE
            binding.downloadsRecyclerView.visibility = if (isEmpty) View.GONE else View.VISIBLE
            binding.btnClearHistory.isEnabled = !isEmpty
        }

        adapter = DownloadsAdapter(
            onOpenClick = { record ->
                if (!downloadController.openDownloadedFile(record)) {
                    onMessage(context.getString(R.string.download_open_error))
                }
            },
            onRemoveClick = { record ->
                downloadController.removeEntry(record.downloadId)
                refreshList()
            }
        )

        binding.downloadsRecyclerView.layoutManager = LinearLayoutManager(context)
        binding.downloadsRecyclerView.adapter = adapter
        refreshList()

        binding.btnCloseDownloads.setOnClickListener { dialog.dismiss() }
        binding.btnOpenFolder.setOnClickListener {
            if (!downloadController.openSystemDownloads()) {
                onMessage(context.getString(R.string.no_external_app))
            }
        }
        binding.btnClearHistory.setOnClickListener {
            MaterialAlertDialogBuilder(context)
                .setTitle(R.string.downloads_clear_confirm_title)
                .setMessage(R.string.downloads_clear_confirm_body)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.downloads_clear_history) { _, _ ->
                    downloadController.clearHistory()
                    refreshList()
                }
                .show()
        }

        dialog.show()
    }
}
