package com.example.browser

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.R
import com.example.databinding.ItemTabBinding

/**
 * Lightweight [ListAdapter] rendering open/hibernated tabs in [com.example.ui.TabsBottomSheet].
 */
class TabsAdapter(
    private val onSelectTab: (BrowserTab) -> Unit,
    private val onCloseTab: (BrowserTab) -> Unit
) : ListAdapter<BrowserTab, TabsAdapter.ViewHolder>(DiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemTabBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding, onSelectTab, onCloseTab)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    class ViewHolder(
        private val binding: ItemTabBinding,
        private val onSelectTab: (BrowserTab) -> Unit,
        private val onCloseTab: (BrowserTab) -> Unit
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(tab: BrowserTab) {
            val ctx = binding.root.context
            binding.tabTitleText.text = tab.title.ifBlank { ctx.getString(R.string.tabs_default_title) }
            binding.tabHostText.text = if (tab.isActive) {
                "${tab.displayHost} • ${ctx.getString(R.string.tabs_active_label)}"
            } else {
                tab.displayHost
            }

            binding.tabActiveDot.visibility = if (tab.isActive) View.VISIBLE else View.GONE
            binding.tabCardRoot.setBackgroundResource(
                if (tab.isActive) R.drawable.bg_tab_card_active else R.drawable.bg_tab_card
            )

            binding.tabCardRoot.setOnClickListener { onSelectTab(tab) }
            binding.btnCloseTab.setOnClickListener { onCloseTab(tab) }
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<BrowserTab>() {
        override fun areItemsTheSame(oldItem: BrowserTab, newItem: BrowserTab): Boolean =
            oldItem.id == newItem.id

        override fun areContentsTheSame(oldItem: BrowserTab, newItem: BrowserTab): Boolean =
            oldItem.title == newItem.title &&
                oldItem.displayHost == newItem.displayHost &&
                oldItem.url == newItem.url &&
                oldItem.isActive == newItem.isActive
    }
}
