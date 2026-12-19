package com.example.browser

import android.os.Bundle
import java.util.UUID

/**
 * Lightweight metadata and saved WebView state for a single CloudGate tab.
 *
 * Only the currently active tab holds a live WebView instance; inactive tabs
 * hibernate to a [Bundle] (from `WebView.saveState`) so memory usage stays
 * minimal on 3 GB RAM devices.
 */
data class BrowserTab(
    val id: String = UUID.randomUUID().toString(),
    val url: String = AppleHostPolicy.HOME_URL,
    val title: String = "",
    val displayHost: String = AppleHostPolicy.safeHostForDisplay(url),
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val isActive: Boolean = false,
    val savedState: Bundle? = null,
    val createdAtMillis: Long = System.currentTimeMillis()
)

/**
 * Pure Kotlin state container for multi-tab operations (easy to unit test).
 * Enforces [MAX_TABS] so memory pressure stays predictable.
 */
data class TabStore(
    val tabs: List<BrowserTab> = listOf(BrowserTab(isActive = true)),
    val activeTabId: String = tabs.first().id
) {
    val activeTab: BrowserTab
        get() = tabs.firstOrNull { it.id == activeTabId } ?: tabs.first()

    val count: Int
        get() = tabs.size

    val canAddTab: Boolean
        get() = tabs.size < MAX_TABS

    fun addTab(initialUrl: String = AppleHostPolicy.HOME_URL): Pair<TabStore, BrowserTab?> {
        if (!canAddTab) return this to null
        val safeUrl = if (AppleHostPolicy.isAllowedHttpsUrl(initialUrl)) {
            initialUrl
        } else {
            AppleHostPolicy.HOME_URL
        }
        val newTab = BrowserTab(
            url = safeUrl,
            displayHost = AppleHostPolicy.safeHostForDisplay(safeUrl),
            isActive = true
        )
        val updated = tabs.map { it.copy(isActive = false) } + newTab
        return TabStore(tabs = updated, activeTabId = newTab.id) to newTab
    }

    fun selectTab(tabId: String): TabStore {
        if (tabs.none { it.id == tabId }) return this
        val updated = tabs.map { it.copy(isActive = it.id == tabId) }
        return TabStore(tabs = updated, activeTabId = tabId)
    }

    fun updateActiveTab(transform: (BrowserTab) -> BrowserTab): TabStore {
        val updated = tabs.map { tab ->
            if (tab.id == activeTabId) transform(tab).copy(id = tab.id, isActive = true) else tab
        }
        return copy(tabs = updated)
    }

    fun closeTab(tabId: String): TabStore {
        val index = tabs.indexOfFirst { it.id == tabId }
        if (index < 0) return this
        if (tabs.size == 1) {
            val fresh = BrowserTab(isActive = true)
            return TabStore(tabs = listOf(fresh), activeTabId = fresh.id)
        }
        val remaining = tabs.filterNot { it.id == tabId }
        val nextActiveId = if (tabId == activeTabId) {
            val fallbackIndex = (index - 1).coerceIn(0, remaining.lastIndex)
            remaining[fallbackIndex].id
        } else {
            activeTabId
        }
        return TabStore(
            tabs = remaining.map { it.copy(isActive = it.id == nextActiveId) },
            activeTabId = nextActiveId
        )
    }

    fun closeOtherTabs(): TabStore {
        val current = activeTab.copy(isActive = true)
        return TabStore(tabs = listOf(current), activeTabId = current.id)
    }

    fun clearAllSavedStates(): TabStore {
        return copy(tabs = tabs.map { it.copy(savedState = null) })
    }

    companion object {
        const val MAX_TABS = 8
    }
}
