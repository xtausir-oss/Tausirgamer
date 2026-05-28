package com.example.ui.browser

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import android.webkit.WebView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.with
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.Bookmark
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalAnimationApi::class)
@Composable
fun BrowserMainScreen(
    viewModel: BrowserViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val coroutineScope = rememberCoroutineScope()

    // State bindings
    val tabs by viewModel.tabs.collectAsState()
    val activeTabId by viewModel.activeTabId.collectAsState()
    val currentScreen by viewModel.currentScreen.collectAsState()
    val isGlobalPrivate by viewModel.isGlobalPrivateMode.collectAsState()
    val isAdBlockerEnabled by viewModel.isAdBlockerEnabled.collectAsState()
    val isFullscreen by viewModel.isFullscreenMode.collectAsState()

    val activeTab = viewModel.getActiveTab()

    // Bottom sheets references
    val menuBottomSheetState = rememberModalBottomSheetState()
    var isMenuBottomSheetOpen by remember { mutableStateOf(false) }

    val urlInputSheetState = rememberModalBottomSheetState()
    var isUrlInputSheetOpen by remember { mutableStateOf(false) }
    var typedUrlInput by remember { mutableStateOf("") }

    // Voice search activity launcher
    val voiceSearchLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
        onResult = { result ->
            if (result.resultCode == Activity.RESULT_OK) {
                val spokenTexts = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                if (!spokenTexts.isNullOrEmpty()) {
                    viewModel.loadUrlInActiveTab(spokenTexts[0])
                }
            }
        }
    )

    fun startVoiceSearch() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Search with voice...")
        }
        try {
            voiceSearchLauncher.launch(intent)
        } catch (e: Exception) {
            // Speech synthesis fallback if speech is not supported in simulation/emulator
            e.printStackTrace()
        }
    }

    // Material theme synchronization based on incognito vs regular profiles
    val systemSurface = if (isGlobalPrivate) Color(0xFF1E1E1E) else MaterialTheme.colorScheme.surface
    val mainBrandGrad = if (isGlobalPrivate) Color(0xFF805AD5) else MaterialTheme.colorScheme.primary

    Scaffold(
        bottomBar = {
            if (currentScreen == BrowserScreen.BROWSER && !isFullscreen) {
                Surface(
                    tonalElevation = 8.dp,
                    color = systemSurface,
                    modifier = Modifier.navigationBarsPadding()
                ) {
                    Column {
                        // Small browser page loading indicator on top of bottom bar
                        if (activeTab != null && activeTab.isLoading) {
                            LinearProgressIndicator(
                                progress = { activeTab.progress.toFloat() / 100f },
                                color = mainBrandGrad,
                                trackColor = Color.Transparent,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(3.dp)
                            )
                        } else {
                            Spacer(modifier = Modifier.height(3.dp))
                        }

                        // Bottom Control Navigation Bar
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                                .padding(horizontal = 8.dp)
                        ) {
                            // Back
                            IconButton(
                                onClick = {
                                    activeTabId?.let { tabId ->
                                        viewModel.webViewCache[tabId]?.let { webView ->
                                            if (webView.canGoBack()) webView.goBack()
                                        }
                                    }
                                },
                                enabled = activeTab?.canGoBack == true
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ArrowBack,
                                    contentDescription = "Go Back",
                                    tint = if (activeTab?.canGoBack == true)
                                        (if (isGlobalPrivate) Color.White else MaterialTheme.colorScheme.onSurface)
                                        else Color.Gray
                                )
                            }

                            // Forward
                            IconButton(
                                onClick = {
                                    activeTabId?.let { tabId ->
                                        viewModel.webViewCache[tabId]?.let { webView ->
                                            if (webView.canGoForward()) webView.goForward()
                                        }
                                    }
                                },
                                enabled = activeTab?.canGoForward == true
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ArrowForward,
                                    contentDescription = "Go Forward",
                                    tint = if (activeTab?.canGoForward == true)
                                        (if (isGlobalPrivate) Color.White else MaterialTheme.colorScheme.onSurface)
                                        else Color.Gray
                                )
                            }

                            // Address Pill center
                            val displayUrl = if (activeTab == null || activeTab.url == "about:blank") "Search / Type Address"
                            else activeTab.url.removePrefix("https://").removePrefix("http://").removePrefix("www.")

                            Card(
                                shape = RoundedCornerShape(20.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isGlobalPrivate) Color(0xFF2C2C2C) else MaterialTheme.colorScheme.surfaceVariant
                                ),
                                onClick = {
                                    typedUrlInput = if (activeTab == null || activeTab.url == "about:blank") "" else activeTab.url
                                    isUrlInputSheetOpen = true
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(40.dp)
                                    .padding(horizontal = 4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 12.dp)
                                ) {
                                    Icon(
                                        imageVector = if (activeTab != null && activeTab.url.startsWith("https://")) Icons.Default.Lock
                                        else Icons.Default.Language,
                                        contentDescription = "Security Info",
                                        tint = if (activeTab != null && activeTab.url.startsWith("https://")) Color(0xFF4CAF50)
                                        else (if (isGlobalPrivate) Color.LightGray else MaterialTheme.colorScheme.onSurfaceVariant),
                                        modifier = Modifier.size(16.dp)
                                    )

                                    Spacer(modifier = Modifier.width(6.dp))

                                    Text(
                                        text = displayUrl,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        color = if (isGlobalPrivate) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }

                            // Active Tabs Count Badge
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { viewModel.navigateToScreen(BrowserScreen.TABS_MANAGER) }
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .border(
                                            width = 2.dp,
                                            color = if (isGlobalPrivate) Color.White else MaterialTheme.colorScheme.onSurface,
                                            shape = RoundedCornerShape(6.dp)
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = tabs.size.toString(),
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = if (isGlobalPrivate) Color.White else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }

                            // Actions Drawer Trigger
                            IconButton(onClick = { isMenuBottomSheetOpen = true }) {
                                Icon(
                                    imageVector = Icons.Default.Menu,
                                    contentDescription = "Actions menu",
                                    tint = if (isGlobalPrivate) Color.White else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        },
        modifier = modifier
    ) { innerPadding ->
        // Main Screen dispatcher
        AnimatedContent(
            targetState = currentScreen,
            transitionSpec = {
                fadeIn() with fadeOut()
            },
            label = "ScreenSwitching"
        ) { screen ->
            when (screen) {
                BrowserScreen.BROWSER -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(if (isFullscreen) PaddingValues(0.dp) else innerPadding)
                    ) {
                        if (activeTab != null) {
                            if (activeTab.url == "about:blank") {
                                // Home Portal
                                BrowserHomeScreen(
                                    viewModel = viewModel,
                                    isIncognito = activeTab.isPrivate,
                                    onVoiceSearchClick = { startVoiceSearch() },
                                    onQrScanClick = { viewModel.navigateToScreen(BrowserScreen.QR_SCANNER) }
                                )
                            } else {
                                // Render active web page utilizing programmatic Pull to refresh SwipeRefresh
                                AndroidView(
                                    factory = { ctx ->
                                        val swipeRefreshLayout = androidx.swiperefreshlayout.widget.SwipeRefreshLayout(ctx).apply {
                                            layoutParams = android.view.ViewGroup.LayoutParams(
                                                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                                                android.view.ViewGroup.LayoutParams.MATCH_PARENT
                                            )
                                            setOnRefreshListener {
                                                viewModel.webViewCache[activeTab.id]?.reload()
                                                isRefreshing = false // auto-reset preview completion
                                            }
                                        }
                                        val webView = viewModel.getOrCreateWebView(activeTab.id, ctx)
                                        // Take webview parent down safely before reattaching
                                        (webView.parent as? android.view.ViewGroup)?.removeView(webView)
                                        swipeRefreshLayout.addView(webView)
                                        swipeRefreshLayout
                                    },
                                    update = { swipeRefreshLayout ->
                                        val webView = swipeRefreshLayout.getChildAt(0) as? WebView
                                        if (webView != null) {
                                            val currentUrl = webView.url ?: ""
                                            val targetUrl = activeTab.url
                                            fun normalize(u: String): String {
                                                return u.trim()
                                                    .removeSuffix("/")
                                                    .removePrefix("https://")
                                                    .removePrefix("http://")
                                                    .removePrefix("www.")
                                                    .trim()
                                            }
                                            if (normalize(currentUrl) != normalize(targetUrl) && targetUrl.isNotBlank() && targetUrl != "about:blank") {
                                                webView.loadUrl(targetUrl)
                                            }
                                        }
                                    },
                                    modifier = Modifier.fillMaxSize()
                                )

                                // Floating restore button if Fullscreen Mode is engaged
                                if (isFullscreen) {
                                    FloatingActionButton(
                                        onClick = { viewModel.toggleFullscreen(false) },
                                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(16.dp)
                                            .size(44.dp)
                                    ) {
                                        Icon(imageVector = Icons.Default.FullscreenExit, contentDescription = "Exit Fullscreen")
                                    }
                                }
                            }
                        }
                    }
                }

                BrowserScreen.TABS_MANAGER -> {
                    TabsManagerScreen(
                        viewModel = viewModel,
                        onBack = { viewModel.navigateToScreen(BrowserScreen.BROWSER) }
                    )
                }

                BrowserScreen.BOOKMARKS_LIST -> {
                    BookmarksScreen(
                        viewModel = viewModel,
                        onBack = { viewModel.navigateToScreen(BrowserScreen.BROWSER) },
                        onOpenUrl = { url ->
                            viewModel.loadUrlInActiveTab(url)
                        }
                    )
                }

                BrowserScreen.HISTORY_LIST -> {
                    HistoryScreen(
                        viewModel = viewModel,
                        onBack = { viewModel.navigateToScreen(BrowserScreen.BROWSER) },
                        onOpenUrl = { url ->
                            viewModel.loadUrlInActiveTab(url)
                        }
                    )
                }

                BrowserScreen.DOWNLOADS_LIST -> {
                    DownloadsScreen(
                        viewModel = viewModel,
                        onBack = { viewModel.navigateToScreen(BrowserScreen.BROWSER) }
                    )
                }

                BrowserScreen.QR_SCANNER -> {
                    QrScannerScreen(
                        onUrlFound = { url ->
                            viewModel.loadUrlInActiveTab(url)
                        },
                        onBack = { viewModel.navigateToScreen(BrowserScreen.BROWSER) }
                    )
                }
            }
        }
    }

    // --- SECONDARY ACTION BOTTOM SHEET menu drawer ---
    if (isMenuBottomSheetOpen) {
        ModalBottomSheet(
            onDismissRequest = { isMenuBottomSheetOpen = false },
            sheetState = menuBottomSheetState,
            containerColor = systemSurface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
            ) {
                Text(
                    text = "T-Browser Menu",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = if (isGlobalPrivate) Color.White else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(bottom = 16.dp)
                )

                // Row of Fast Action Toggles
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Incognito Toggle card
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isGlobalPrivate) Color(0xFF6B46C1) else MaterialTheme.colorScheme.surfaceVariant
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .clickable {
                                viewModel.toggleGlobalPrivateMode()
                                if (activeTab != null) {
                                    viewModel.closeTab(activeTab.id)
                                    viewModel.createNewTab("about:blank", isPrivate = !isGlobalPrivate)
                                }
                                isMenuBottomSheetOpen = false
                            }
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ShieldMoon,
                                contentDescription = null,
                                tint = if (isGlobalPrivate) Color.White else MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                "Incognito",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = if (isGlobalPrivate) Color.White else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    // Desktop Layout Toggle card
                    val isDesktopOn = activeTab?.isDesktopMode == true
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isDesktopOn) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .clickable {
                                if (activeTab != null) {
                                    viewModel.toggleDesktopMode(activeTab.id)
                                }
                                isMenuBottomSheetOpen = false
                            }
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.DesktopMac,
                                contentDescription = null,
                                tint = if (isDesktopOn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                "Desktop Mode",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = if (isDesktopOn) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    // Adblock Toggle card
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isAdBlockerEnabled) Color(0xEEC5E1A5) else MaterialTheme.colorScheme.surfaceVariant
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .clickable {
                                viewModel.toggleAdBlocker()
                                isMenuBottomSheetOpen = false
                            }
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp)
                        ) {
                            Icon(
                                imageVector = if (isAdBlockerEnabled) Icons.Default.EnhancedEncryption else Icons.Default.NoEncryption,
                                contentDescription = null,
                                tint = if (isAdBlockerEnabled) Color(0xFF33691E) else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                "Ad Blocker",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = if (isAdBlockerEnabled) Color(0xFF33691E) else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                // Navigation List Rows
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    // Bookmark trigger for CURRENT PAGE
                    if (activeTab != null && activeTab.url != "about:blank") {
                        val isPageBookmarked = remember(activeTab.url) { true } // check local helper
                        MenuNavigationRow(
                            icon = Icons.Default.BookmarkBorder,
                            label = "Add Bookmark for Active Page",
                            isPrivate = isGlobalPrivate,
                            textColor = if (isGlobalPrivate) Color.White else MaterialTheme.colorScheme.onSurface
                        ) {
                            viewModel.toggleBookmark(activeTab.title, activeTab.url)
                            isMenuBottomSheetOpen = false
                        }
                    }

                    MenuNavigationRow(
                        icon = Icons.Outlined.Bookmark,
                        label = "Bookmark Manager",
                        isPrivate = isGlobalPrivate,
                        textColor = if (isGlobalPrivate) Color.White else MaterialTheme.colorScheme.onSurface
                    ) {
                        viewModel.navigateToScreen(BrowserScreen.BOOKMARKS_LIST)
                        isMenuBottomSheetOpen = false
                    }

                    MenuNavigationRow(
                        icon = Icons.Outlined.History,
                        label = "History log",
                        isPrivate = isGlobalPrivate,
                        textColor = if (isGlobalPrivate) Color.White else MaterialTheme.colorScheme.onSurface
                    ) {
                        viewModel.navigateToScreen(BrowserScreen.HISTORY_LIST)
                        isMenuBottomSheetOpen = false
                    }

                    MenuNavigationRow(
                        icon = Icons.Outlined.Download,
                        label = "Downloads manager",
                        isPrivate = isGlobalPrivate,
                        textColor = if (isGlobalPrivate) Color.White else MaterialTheme.colorScheme.onSurface
                    ) {
                        viewModel.navigateToScreen(BrowserScreen.DOWNLOADS_LIST)
                        isMenuBottomSheetOpen = false
                    }

                    MenuNavigationRow(
                        icon = Icons.Outlined.QrCodeScanner,
                        label = "Scan QR Code",
                        isPrivate = isGlobalPrivate,
                        textColor = if (isGlobalPrivate) Color.White else MaterialTheme.colorScheme.onSurface
                    ) {
                        viewModel.navigateToScreen(BrowserScreen.QR_SCANNER)
                        isMenuBottomSheetOpen = false
                    }

                    MenuNavigationRow(
                        icon = if (isFullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                        label = if (isFullscreen) "Exit Fullscreen Mode" else "Toggle Fullscreen layout",
                        isPrivate = isGlobalPrivate,
                        textColor = if (isGlobalPrivate) Color.White else MaterialTheme.colorScheme.onSurface
                    ) {
                        viewModel.toggleFullscreen(!isFullscreen)
                        isMenuBottomSheetOpen = false
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    // --- EXPANDED TYPING / SEARCH SHEET ---
    if (isUrlInputSheetOpen) {
        ModalBottomSheet(
            onDismissRequest = { isUrlInputSheetOpen = false },
            sheetState = urlInputSheetState,
            containerColor = systemSurface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
            ) {
                Text(
                    text = "Go to URL / Google Search",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (isGlobalPrivate) Color.White else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(bottom = 12.dp)
                )

                // Input card textfield
                OutlinedTextField(
                    value = typedUrlInput,
                    onValueChange = { typedUrlInput = it },
                    placeholder = { Text("type web URL or google query...") },
                    leadingIcon = {
                        Icon(imageVector = Icons.Default.Language, contentDescription = null, tint = mainBrandGrad)
                    },
                    trailingIcon = {
                        if (typedUrlInput.isNotBlank()) {
                            IconButton(onClick = { typedUrlInput = "" }) {
                                Icon(imageVector = Icons.Default.Clear, contentDescription = "Clear Input")
                            }
                        }
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = if (isGlobalPrivate) Color.White else MaterialTheme.colorScheme.onSurface,
                        unfocusedTextColor = if (isGlobalPrivate) Color.White else MaterialTheme.colorScheme.onSurface,
                        focusedBorderColor = mainBrandGrad,
                        unfocusedBorderColor = Color.Gray
                    ),
                    shape = RoundedCornerShape(12.dp),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = { isUrlInputSheetOpen = false }) {
                        Text("Cancel", color = Color.Gray)
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    Button(
                        onClick = {
                            if (typedUrlInput.isNotBlank()) {
                                viewModel.loadUrlInActiveTab(typedUrlInput)
                            }
                            isUrlInputSheetOpen = false
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = mainBrandGrad)
                    ) {
                        Text("Load", color = Color.White)
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}

@Composable
fun MenuNavigationRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    isPrivate: Boolean,
    textColor: Color,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (isPrivate) Color(0xFFD6BCFA) else MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
