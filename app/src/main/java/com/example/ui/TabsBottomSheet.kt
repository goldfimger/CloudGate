package com.example.ui

import android.content.Context
import android.view.LayoutInflater
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.R
import com.example.browser.BrowserTab
import com.example.browser.TabStore
import com.example.browser.TabsAdapter
import com.example.databinding.SheetTabsBinding
import com.google.android.material.bottomsheet.BottomSheetDialog

/**
 * Material 3 bottom sheet for switching, creating, and closing browser tabs.
 */
object TabsBottomSheet {

    interface Callbacks {
        fun getTabs(): List<BrowserTab>
        fun onSelectTab(tabId: String)
        fun onNewTab()
        fun onCloseTab(tabId: String)
        fun onCloseOtherTabs()
    }

    fun show(context: Context, callbacks: Callbacks) {
        val dialog = BottomSheetDialog(context)
        val binding = SheetTabsBinding.inflate(LayoutInflater.from(context))
        dialog.setContentView(binding.root)

        lateinit var adapter: TabsAdapter
        fun refresh() {
            val currentTabs = callbacks.getTabs()
            binding.tabsHeaderTitle.text =
                context.getString(R.string.tabs_title, currentTabs.size, TabStore.MAX_TABS)
            binding.btnNewTab.isEnabled = currentTabs.size < TabStore.MAX_TABS
            binding.btnCloseOtherTabs.isEnabled = currentTabs.size > 1
            adapter.submitList(currentTabs)
        }

        adapter = TabsAdapter(
            onSelectTab = { tab ->
                dialog.dismiss()
                callbacks.onSelectTab(tab.id)
            },
            onCloseTab = { tab ->
                callbacks.onCloseTab(tab.id)
                refresh()
            }
        )

        binding.tabsRecyclerView.layoutManager = LinearLayoutManager(context)
        binding.tabsRecyclerView.adapter = adapter
        refresh()

        binding.btnCloseTabsSheet.setOnClickListener { dialog.dismiss() }
        binding.btnNewTab.setOnClickListener {
            dialog.dismiss()
            callbacks.onNewTab()
        }
        binding.btnCloseOtherTabs.setOnClickListener {
            callbacks.onCloseOtherTabs()
            refresh()
        }

        dialog.show()
    }
}
