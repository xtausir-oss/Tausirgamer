package com.example.ui.browser

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.io.ByteArrayInputStream
import java.util.UUID

data class TabInfo(
    val id: String,
    val title: String,
    val url: String,
    val isPrivate: Boolean,
    val isDesktopMode: Boolean = false,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val progress: Int = 100,
    val isLoading: Boolean = false,
    val favicon: Bitmap? = null
)

enum class BrowserScreen {
    BROWSER,
    TABS_MANAGER,
    HISTORY_LIST,
    BOOKMARKS_LIST,
    DOWNLOADS_LIST,
    QR_SCANNER
}

class BrowserViewModel(application: Application) : AndroidViewModel(application) {

    private val repository: BrowserRepository
    val webViewCache = HashMap<String, WebView>()

    // State definitions
    private val _tabs = MutableStateFlow<List<TabInfo>>(emptyList())
    val tabs: StateFlow<List<TabInfo>> = _tabs.asStateFlow()

    private val _activeTabId = MutableStateFlow<String?>(null)
    val activeTabId: StateFlow<String?> = _activeTabId.asStateFlow()

    private val _currentScreen = MutableStateFlow(BrowserScreen.BROWSER)
    val currentScreen: StateFlow<BrowserScreen> = _currentScreen.asStateFlow()

    private val _isGlobalPrivateMode = MutableStateFlow(false)
    val isGlobalPrivateMode: StateFlow<Boolean> = _isGlobalPrivateMode.asStateFlow()

    private val _isAdBlockerEnabled = MutableStateFlow(true)
    val isAdBlockerEnabled: StateFlow<Boolean> = _isAdBlockerEnabled.asStateFlow()

    private val _isFullscreenMode = MutableStateFlow(false)
    val isFullscreenMode: StateFlow<Boolean> = _isFullscreenMode.asStateFlow()

    // Db states reactive flow
    val bookmarks: StateFlow<List<Bookmark>>
    val history: StateFlow<List<HistoryItem>>
    val downloads: StateFlow<List<DownloadItem>>

    // Simple Host file based AdBlock list
    private val adHosts = setOf(
        "googleads", "doubleclick", "adservice", "adnxs", "adcolony",
        "applovin", "pubmatic", "rubiconproject", "scorecardresearch",
        "googlesyndication", "analytics-google", "hotjar", "optimizely",
        "outbrain", "taboola", "adsystem", "adzerk", "smartadserver",
        "openx", "adroll", "criteo", "amazon-adsystem", "adnxs"
    )

    init {
        val database = BrowserDatabase.getDatabase(application)
        repository = BrowserRepository(database.browserDao())

        bookmarks = repository.allBookmarks.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

        history = repository.allHistory.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

        downloads = repository.allDownloads.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

        // Initialize with default home tab
        createNewTab("about:blank", isPrivate = false)
    }

    fun navigateToScreen(screen: BrowserScreen) {
        _currentScreen.value = screen
    }

    fun toggleFullscreen(enabled: Boolean) {
        _isFullscreenMode.value = enabled
    }

    fun toggleAdBlocker() {
        _isAdBlockerEnabled.value = !_isAdBlockerEnabled.value
    }

    fun toggleGlobalPrivateMode() {
        _isGlobalPrivateMode.value = !_isGlobalPrivateMode.value
    }

    // --- TAB LIFE CYCLES ---

    fun createNewTab(url: String = "about:blank", isPrivate: Boolean = _isGlobalPrivateMode.value) {
        val tabId = UUID.randomUUID().toString()
        val title = if (url == "about:blank") "New Tab" else url

        val newTab = TabInfo(
            id = tabId,
            title = title,
            url = url,
            isPrivate = isPrivate
        )

        val updatedList = _tabs.value + newTab
        _tabs.value = updatedList
        _activeTabId.value = tabId
        _currentScreen.value = BrowserScreen.BROWSER
    }

    fun closeTab(tabId: String) {
        val currentList = _tabs.value
        val indexToClose = currentList.indexOfFirst { it.id == tabId }
        
        if (indexToClose != -1) {
            val updatedList = currentList.filter { it.id != tabId }
            _tabs.value = updatedList

            // Destroy the actual WebView reference
            webViewCache[tabId]?.destroy()
            webViewCache.remove(tabId)

            if (_activeTabId.value == tabId) {
                if (updatedList.isNotEmpty()) {
                    // Fallback to neighbor tab
                    val nextActiveIndex = if (indexToClose < updatedList.size) indexToClose else updatedList.size - 1
                    _activeTabId.value = updatedList[nextActiveIndex].id
                } else {
                    // Create an empty home tab if all tabs are closed
                    createNewTab("about:blank")
                }
            }
        }
    }

    fun selectTab(tabId: String) {
        _activeTabId.value = tabId
        _currentScreen.value = BrowserScreen.BROWSER
    }

    fun closeAllTabs() {
        // Destroy all WebViews
        for (webView in webViewCache.values) {
            webView.destroy()
        }
        webViewCache.clear()
        _tabs.value = emptyList()
        createNewTab("about:blank")
    }

    // URL Loading and Formatting Helper
    fun formatInputToUrl(input: String): String {
        val trimmed = input.trim()
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            return trimmed
        }
        // Check for common top level domains (e.g. .com, .org, .net, .edu, etc or standard double slash)
        val isDomainPattern = trimmed.contains(".") && !trimmed.contains(" ")
        if (isDomainPattern) {
            return "https://$trimmed"
        }
        // Return Google search
        return "https://www.google.com/search?q=" + java.net.URLEncoder.encode(trimmed, "UTF-8")
    }

    fun loadUrlInActiveTab(input: String) {
        val targetUrl = formatInputToUrl(input)
        val activeId = _activeTabId.value ?: return
        
        // Update URL state
        updateTabUrl(activeId, targetUrl)
        
        // Command WebView to load
        val webView = webViewCache[activeId]
        if (webView != null) {
            webView.loadUrl(targetUrl)
        }
    }

    fun updateTabUrl(tabId: String, url: String) {
        _tabs.value = _tabs.value.map {
            if (it.id == tabId) it.copy(url = url) else it
        }
    }

    // Get current tab state helper
    fun getActiveTab(): TabInfo? {
        val activeId = _activeTabId.value ?: return null
        return _tabs.value.find { it.id == activeId }
    }

    // Toggle Desktop Mode for individual Tab
    fun toggleDesktopMode(tabId: String) {
        _tabs.value = _tabs.value.map { tab ->
            if (tab.id == tabId) {
                val nextMode = !tab.isDesktopMode
                applyDesktopModeToWebView(tabId, nextMode)
                tab.copy(isDesktopMode = nextMode)
            } else tab
        }
    }

    private fun applyDesktopModeToWebView(tabId: String, enable: Boolean) {
        val webView = webViewCache[tabId] ?: return
        val settings = webView.settings
        if (enable) {
            val desktopUA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
            settings.userAgentString = desktopUA
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
        } else {
            settings.userAgentString = null // returns to default mobile format
            settings.useWideViewPort = false
            settings.loadWithOverviewMode = false
        }
        webView.reload()
    }

    // --- LAZY INITIALIZATION OF WEBVIEW IN UI CONTEXT ---
    fun getOrCreateWebView(tabId: String, context: Context): WebView {
        return webViewCache.getOrPut(tabId) {
            WebView(context.applicationContext).apply {
                // Setup layout params
                layoutParams = android.view.ViewGroup.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT
                )

                // Configure standard professional parameters
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    builtInZoomControls = true
                    displayZoomControls = false
                    allowFileAccess = true
                    mediaPlaybackRequiresUserGesture = false
                    javaScriptCanOpenWindowsAutomatically = true
                }

                // Attach custom clients
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                        val requestUrl = request?.url?.toString() ?: ""
                        if (requestUrl.startsWith("http://") || requestUrl.startsWith("https://")) {
                            updateTabUrl(tabId, requestUrl)
                            return false
                        }
                        return true // block custom protocols inside standard browser view
                    }

                    // Intercept network queries to filter ads
                    override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                        if (!_isAdBlockerEnabled.value) return null
                        val urlStr = request?.url?.toString() ?: return null

                        val isAd = adHosts.any { host -> urlStr.contains(host) }
                        if (isAd) {
                            // Block ad request by serving empty stream
                            return WebResourceResponse(
                                "text/plain",
                                "UTF-8",
                                ByteArrayInputStream("".toByteArray())
                            )
                        }
                        return null
                    }

                    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                        super.onPageStarted(view, url, favicon)
                        url?.let {
                            updateTabUrl(tabId, it)
                            _tabs.value = _tabs.value.map { tab ->
                                if (tab.id == tabId) {
                                    tab.copy(isLoading = true, progress = 0, favicon = favicon)
                                } else tab
                            }
                        }
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        super.onPageFinished(view, url)
                        url?.let {
                            updateTabUrl(tabId, it)

                            // Save browsing history if NOT in private/incognito mode
                            val activeTab = _tabs.value.find { tab -> tab.id == tabId }
                            if (activeTab != null && !activeTab.isPrivate && it != "about:blank") {
                                saveHistory(view?.title ?: it, it)
                            }

                            _tabs.value = _tabs.value.map { tab ->
                                if (tab.id == tabId) {
                                    tab.copy(
                                        title = view?.title ?: it,
                                        isLoading = false,
                                        progress = 100,
                                        canGoBack = view?.canGoBack() ?: false,
                                        canGoForward = view?.canGoForward() ?: false
                                    )
                                } else tab
                            }
                        }
                    }
                }

                webChromeClient = object : WebChromeClient() {
                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                        super.onProgressChanged(view, newProgress)
                        _tabs.value = _tabs.value.map { tab ->
                            if (tab.id == tabId) {
                                tab.copy(progress = newProgress)
                            } else tab
                        }
                    }

                    override fun onReceivedTitle(view: WebView?, title: String?) {
                        super.onReceivedTitle(view, title)
                        title?.let {
                            _tabs.value = _tabs.value.map { tab ->
                                if (tab.id == tabId) {
                                    tab.copy(title = it)
                                } else tab
                            }
                        }
                    }

                    override fun onReceivedIcon(view: WebView?, icon: Bitmap?) {
                        super.onReceivedIcon(view, icon)
                        icon?.let {
                            _tabs.value = _tabs.value.map { tab ->
                                if (tab.id == tabId) {
                                    tab.copy(favicon = it)
                                } else tab
                            }
                        }
                    }
                }

                // Handle file downloads
                setDownloadListener { downloadUrl, userAgent, contentDisposition, mimetype, contentLength ->
                    val fileName = android.webkit.URLUtil.guessFileName(downloadUrl, contentDisposition, mimetype)
                    val localPath = "Downloads/$fileName"
                    triggerDownload(fileName, downloadUrl, localPath, contentLength)
                }

                val currentTab = _tabs.value.find { it.id == tabId }
                if (currentTab?.url != "about:blank") {
                    loadUrl(currentTab?.url ?: "about:blank")
                }
            }
        }
    }

    // --- DATABASE ACTIONS ---

    fun saveHistory(title: String, url: String) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.addHistory(title, url)
        }
    }

    fun removeHistoryItem(item: HistoryItem) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.removeHistory(item)
        }
    }

    fun clearAllHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            repository.clearHistory()
        }
    }

    fun toggleBookmark(title: String, url: String) {
        viewModelScope.launch(Dispatchers.IO) {
            if (repository.isBookmarked(url)) {
                // Find and delete
                bookmarks.value.find { it.url == url }?.let {
                    repository.removeBookmark(it)
                }
            } else {
                repository.addBookmark(title, url)
            }
        }
    }

    fun deleteBookmark(bookmark: Bookmark) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.removeBookmark(bookmark)
        }
    }

    fun triggerDownload(fileName: String, url: String, path: String, size: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.addDownload(fileName, url, path, size)
        }
    }

    fun removeDownload(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.removeDownload(id)
        }
    }

    override fun onCleared() {
        super.onCleared()
        // Correctly clean up WebViews on completion
        for (webView in webViewCache.values) {
            webView.destroy()
        }
        webViewCache.clear()
    }
}
