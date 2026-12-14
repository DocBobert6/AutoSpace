package app.autospace.car

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tab
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.autospace.GearslipLog
import app.autospace.ProjectedContent
import app.autospace.car.theme.GsButton
import app.autospace.car.theme.GsSheetSurface
import app.autospace.car.theme.GsTone
import app.autospace.car.theme.frostBar
import app.autospace.car.theme.gsButtonShape
import kotlinx.coroutines.flow.MutableStateFlow
import org.mozilla.geckoview.GeckoView

/**
 * r229: the browser, engine replaced. Robert ordered the Pioneer
 * (GeckoView) replacement with no fallback (2026-12-13): the system
 * WebView browser is gone, and this shell drives [GeckoBrowser]
 * sessions under AutoSpace's own chrome — themes on the chrome only
 * (pages render as authored, never themed or force-darkened), the
 * car keyboard for address and page fields, the same sheets, the
 * same driving gates, downloads and media handoff as before.
 * Bookmarks/history/session import from the existing BrowserStore;
 * WebView cookies could not migrate and start fresh in Gecko.
 */

/** Voice "search for X" hands its URL here, consumed once on entry. */
object BrowserLaunch {
    @Volatile var pendingUrl: String? = null
}

/** Page-immersive fullscreen: CarUi hides the nav bar while true. */
object BrowserImmersiveState {
    val immersive = MutableStateFlow(false)
    fun enter() { immersive.value = true }
    fun exit() { immersive.value = false }
}

@Composable
private fun FullscreenExitPill(onExit: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        GsButton(
            onClick = onExit,
            tone = GsTone.Neutral,
            modifier = Modifier.padding(bottom = 24.dp),
        ) {
            Icon(Icons.Filled.FullscreenExit, null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("Exit fullscreen")
        }
    }
}

/** r231: the car keyboard for a page field. Password fields edit a
 *  masked local entry (the page value is never reported to the
 *  app); date/time family fields show their format hint. Extracted
 *  file-level for the WebApp method ceiling. */
@Composable
private fun PageFieldKeyboard(
    field: BrowserFieldState,
    onTextChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit,
) {
    Column {
        val hint = when {
            field.masked -> "Password: " + "\u2022".repeat(field.value.length)
            else -> fieldFormatHint(field.kind)
        }
        if (hint != null) {
            Text(
                hint,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        CarKeyboard(
            text = field.value,
            onTextChange = onTextChange,
            onSubmit = onSubmit,
            onDismiss = onDismiss,
            masked = field.masked,
            urlMode = field.masked || fieldFormatHint(field.kind) != null,
        )
    }
}

@Composable
fun WebApp(content: String) {
    val navigator = LocalCarNavigator.current
    val context = LocalContext.current
    val voiceUrl = remember { BrowserLaunch.pendingUrl?.also { BrowserLaunch.pendingUrl = null } }
    val startUrl = voiceUrl ?: if (content.startsWith("http")) content else ProjectedContent.DEFAULT_URL
    val immersive by BrowserImmersiveState.immersive.collectAsState()
    LaunchedEffect(Unit) { BrowserImmersiveState.exit() }
    LaunchedEffect(Unit) {
        FilterLists.initAsync(context)
        FilterLists.syncUserRules(context)
        FilterLists.loadBlockedHistory(context)
        GeckoBrowser.ensureRuntime(context)
        GeckoBrowser.syncBlocking()
    }

    // Session restore (4-hour rule) and delete-on-exit cold-start wipe,
    // exactly as the WebView shell ran them; private tabs never save.
    val launchSession = remember {
        if (voiceUrl == null) {
            if (BrowserStore.deleteOnExit(context)) {
                GeckoBrowser.clearData(deleteOnExitSelection())
            }
            val saved = BrowserStore.loadSession(context)
            when {
                saved.first.isEmpty() -> Triple(emptyList<SavedPage>(), 0, false)
                BrowserStore.sessionIsFresh(
                    BrowserStore.sessionSavedAt(context), System.currentTimeMillis(),
                ) -> Triple(saved.first, saved.second, false)
                else -> {
                    BrowserStore.clearSession(context)
                    Triple(emptyList<SavedPage>(), 0, true)
                }
            }
        } else Triple(emptyList<SavedPage>(), 0, false)
    }
    // r231: returning from a fullscreen takeover keeps the tabs
    // (see the dispose guard), so reopen on the tab that was active.
    var activeTabId by remember { mutableStateOf(GeckoBrowser.activeTabId) }
    LaunchedEffect(Unit) {
        if (GeckoBrowser.tabs.isEmpty()) {
            val restored = launchSession.first
            if (restored.isNotEmpty()) {
                restored.forEach { page ->
                    val tab = GeckoBrowser.createTab(context, isPrivate = false)
                    tab.title.value = page.title
                    tab.url.value = page.url
                    GeckoBrowser.load(tab, page.url)
                }
                val index = launchSession.second.coerceIn(0, GeckoBrowser.tabs.size - 1)
                activeTabId = GeckoBrowser.tabs[index].id
            } else if (launchSession.third) {
                val tab = GeckoBrowser.createTab(context, isPrivate = false)
                tab.isStartPage.value = true
                activeTabId = tab.id
            } else {
                val tab = GeckoBrowser.createTab(context, isPrivate = false)
                activeTabId = tab.id
                GeckoBrowser.load(tab, startUrl)
            }
        } else if (GeckoBrowser.tabs.none { it.id == activeTabId }) {
            activeTabId = GeckoBrowser.tabs.first().id
        }
        GeckoBrowser.tabs.firstOrNull { it.id == activeTabId }
            ?.let { GeckoBrowser.selectTab(it) }
    }
    val tabs = GeckoBrowser.tabs
    val activeTab = tabs.firstOrNull { it.id == activeTabId } ?: tabs.firstOrNull()

    fun saveSessionNow() {
        val pages = tabs.filter {
            !it.isPrivate && !it.isStartPage.value && it.url.value.startsWith("http")
        }.map { SavedPage(it.url.value, it.title.value) }
        if (pages.isEmpty()) BrowserStore.clearSession(context)
        else {
            val active = tabs.indexOfFirst { it.id == activeTabId }.coerceAtLeast(0)
            val activeNonPrivate =
                tabs.take(active + 1).count { !it.isPrivate && !it.isStartPage.value } - 1
            BrowserStore.saveSession(context, pages, activeNonPrivate.coerceAtLeast(0))
        }
    }

    var addressEditing by remember { mutableStateOf(false) }
    var addressText by remember { mutableStateOf("") }
    var fieldState by remember { mutableStateOf<BrowserFieldState?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    var customizeOpen by remember { mutableStateOf(false) }
    var settingsOpen by remember { mutableStateOf(false) }
    var tabsOpen by remember { mutableStateOf(false) }
    var listsSection by remember { mutableStateOf<ListsSection?>(null) }
    var mediaOpen by remember { mutableStateOf(false) }
    var findOpen by remember { mutableStateOf(false) }
    var findText by remember { mutableStateOf("") }
    var clearDataOpen by remember { mutableStateOf(false) }
    var blockedOpen by remember { mutableStateOf(false) }
    var searchEngineEditOpen by remember { mutableStateOf(false) }
    var blockRulesEditOpen by remember { mutableStateOf(false) }
    var readerArticle by remember { mutableStateOf<Article?>(null) }
    var readerNote by remember { mutableStateOf("") }
    var popupBlockedUrl by remember { mutableStateOf<String?>(null) }
    var externalSchemeUrl by remember { mutableStateOf<String?>(null) }
    var httpsWarnUrl by remember { mutableStateOf<String?>(null) }
    var longPressTarget by remember { mutableStateOf<Pair<String?, String?>?>(null) }
    var downloadAsk by remember {
        mutableStateOf<Triple<GeckoBrowser.GeckoTab, String, Pair<String?, String?>>?>(null)
    }
    var notice by remember { mutableStateOf("") }
    var barBottom by remember { mutableStateOf(BrowserStore.barAtBottom(context)) }
    var refreshTick by remember { mutableStateOf(0) }

    fun switchTo(tab: GeckoBrowser.GeckoTab) {
        // r231: the keyboard belongs to the tab being left.
        fieldState = null
        activeTabId = tab.id
        GeckoBrowser.selectTab(tab)
        saveSessionNow()
    }

    fun newTab(isPrivate: Boolean, url: String? = null) {
        val tab = GeckoBrowser.createTab(context, isPrivate)
        if (url == null) tab.isStartPage.value = true
        switchTo(tab)
        if (url != null) GeckoBrowser.load(tab, url)
    }

    fun closeTab(tab: GeckoBrowser.GeckoTab) {
        if (!tab.isPrivate && tab.url.value.startsWith("http")) {
            BrowserStore.addRecentlyClosed(
                context, SavedPage(tab.url.value, tab.title.value),
            )
        }
        val index = tabs.indexOf(tab)
        GeckoBrowser.closeTab(tab)
        if (tabs.isEmpty()) {
            val fresh = GeckoBrowser.createTab(context, isPrivate = false)
            fresh.isStartPage.value = true
            activeTabId = fresh.id
            GeckoBrowser.selectTab(fresh)
        } else if (activeTabId == tab.id) {
            val next = tabs[index.coerceAtMost(tabs.size - 1)]
            activeTabId = next.id
            GeckoBrowser.selectTab(next)
        }
        saveSessionNow()
    }

    fun loadInActive(url: String) {
        val tab = activeTab ?: return
        tab.isStartPage.value = false
        GeckoBrowser.load(tab, BrowserSearch.navigateUrl(context, url))
    }

    fun handOffMedia(tab: GeckoBrowser.GeckoTab, item: FoundMedia, popOut: Boolean) {
        PlayerNet.referer = tab.url.value
        // r231: pause the page video and carry its position, so the
        // player starts where the page left off, no double audio.
        GeckoBrowser.pausePageVideo(tab, item.url) { positionMs, rate, volume ->
            VideoPositionSync.setSwitch(item.url, positionMs, rate, volume)
            CookieBridge.request(item.url) { cookie ->
            PlayerNet.cookieOverride =
                if (cookie != null) mapOf(item.url to cookie) else emptyMap()
            val urls = tab.foundMedia.map { it.url }
            val titles = tab.foundMedia.map { it.title }
            val index = tab.foundMedia.indexOf(item).coerceAtLeast(0)
            if (popOut) {
                MiniVideoState.popOut(urls, titles, index, tab.isPrivate)
                navigator.home()
            } else {
                navigator.videoPlayer(urls, titles, index, tab.isPrivate)
            }
            }
        }
    }

    fun startDownload(
        tab: GeckoBrowser.GeckoTab,
        url: String,
        disposition: String?,
        mime: String?,
    ) {
        CookieBridge.request(url) { cookie ->
            val record = BrowserDownloads.enqueueDownload(
                context, url, disposition, mime, tab.isPrivate,
                referer = tab.url.value.takeIf { it.isNotBlank() },
                cookieHeader = cookie,
            )
            notice = if (record != null) "Download started" else "Download could not start"
        }
    }

    // Back walks page history first, then leaves the browser
    // (the navigator contract the WebView shell claimed).
    DisposableEffect(activeTabId) {
        navigator.backInterceptor = {
            val current = GeckoBrowser.tabs.firstOrNull { it.id == activeTabId }
            when {
                current == null -> false
                current.fullscreen.value -> {
                    runCatching { current.session.exitFullScreen() }
                    current.fullscreen.value = false
                    true
                }
                current.canGoBack.value -> {
                    GeckoBrowser.goBack(current)
                    true
                }
                else -> false
            }
        }
        onDispose { navigator.backInterceptor = null }
    }
    DisposableEffect(Unit) {
        GeckoBrowser.onNavigate = { tab, url, title ->
            BrowserStore.recordHistory(context, url, title)
            val host = GeckoBrowser.hostOf(url)
            if (host.isNotBlank()) {
                val desktop = BrowserStore.desktopForHost(context, host)
                if (desktop != tab.desktopMode.value) {
                    tab.desktopMode.value = desktop
                    runCatching {
                        tab.session.settings.userAgentMode =
                            if (desktop) {
                                org.mozilla.geckoview.GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
                            } else {
                                org.mozilla.geckoview.GeckoSessionSettings.USER_AGENT_MODE_MOBILE
                            }
                    }
                }
            }
            saveSessionNow()
            refreshTick++
        }
        GeckoBrowser.onDownload = { tab, url, disposition, mime ->
            downloadAsk = Triple(tab, url, disposition to mime)
        }
        GeckoBrowser.onLongPress = { _, link, image -> longPressTarget = link to image }
        GeckoBrowser.onPopupBlocked = { url -> popupBlockedUrl = url }
        GeckoBrowser.onExternalScheme = { url -> externalSchemeUrl = url }
        GeckoBrowser.onHttpsWarn = { _, url -> httpsWarnUrl = url }
        GeckoBrowser.onTabCreatedByEngine = { tab -> switchTo(tab) }
        GeckoBrowser.onTabClosedByEngine = { tab ->
            if (activeTabId == tab.id && tabs.isNotEmpty()) switchTo(tabs.first())
        }
        GeckoBrowser.onFieldFocus = { tab, state ->
            if (fieldFocusApplies(activeTabId, tab.id)) {
                val current = fieldState
                // A re-tap on the field already being edited reopens
                // with the local text kept (a password entry is
                // local-only; a text field keeps what was typed if
                // the page has not moved on).
                fieldState = if (current != null && current.tabId == state.tabId &&
                    current.token == state.token
                ) {
                    current
                } else {
                    state
                }
            }
        }
        GeckoBrowser.onFieldValue = { tab, token, value ->
            val current = fieldState
            if (fieldValueApplies(current, tab.id, token) && current != null) {
                fieldState = current.copy(value = value)
            }
        }
        GeckoBrowser.onFieldBlur = { tab, token ->
            if (fieldBlurCloses(fieldState, tab.id, token)) fieldState = null
        }
        GeckoBrowser.onFullscreenVideo = { tab, report ->
            val host = report.host.ifBlank { GeckoBrowser.hostOf(tab.url.value) }
            val registered = tab.foundMedia.map { it.url }
            // The media-net registry may hold the playable manifest
            // for a blob/MSE element; take over on that URL then.
            val url = when {
                VideoUrl.isPlayableUrl(report.url) -> report.url
                registered.size == 1 -> registered.first()
                else -> report.url
            }
            val siteOff = !tab.isPrivate && host.isNotBlank() &&
                BrowserStore.isFullscreenTakeoverOff(context, host)
            if (fullscreenTakeoverApplies(
                    BrowserStore.fullscreenTakeover(context), siteOff,
                    url, report.drm, registered,
                ) && !BrowserTakeoverState.active
            ) {
                PlayerNet.referer = tab.url.value
                BrowserTakeoverState.begin(tab.id, url, report.rate, report.volume)
                VideoPositionSync.setSwitch(
                    url, report.positionMs, report.rate, report.volume,
                )
                GeckoBrowser.takeoverStart(tab, report.token)
                CookieBridge.request(url) { cookie ->
                    PlayerNet.cookieOverride =
                        if (cookie != null) mapOf(url to cookie) else emptyMap()
                    navigator.videoPlayer(
                        listOf(url),
                        listOf(report.title.ifBlank { tab.title.value }),
                        0,
                        tab.isPrivate,
                    )
                }
            }
            // Otherwise the page keeps fullscreen with picture-fit,
            // silently: MSE/blob-no-manifest, DRM, or setting off.
        }
        GeckoBrowser.onReaderResult = { _, article ->
            if (article == null) readerNote = "Reader could not extract this page"
            else readerArticle = article
        }
        GeckoBrowser.onPageHtml = { tab, html ->
            val article = Article(
                url = tab.url.value, title = tab.title.value, byline = "",
                siteName = GeckoBrowser.hostOf(tab.url.value), contentHtml = html,
            )
            val result = BrowserStore.saveArticle(context, article, tab.isPrivate)
            notice = when (result) {
                BrowserStore.SaveArticleResult.SAVED -> "Saved to Newsstand"
                BrowserStore.SaveArticleResult.ALREADY_SAVED -> "Already in Newsstand"
                BrowserStore.SaveArticleResult.PRIVATE_REFUSED ->
                    "Private pages are not saved"
                BrowserStore.SaveArticleResult.FAILED -> "Save failed"
            }
        }
        GeckoBrowser.onVideoPopupTap = { tab, url, longPress, positionMs, rate, volume ->
            if (url.isNotBlank()) {
                PlayerNet.referer = tab.url.value
                // r231: the probe already paused the page video;
                // carry its position into the player or mini card.
                VideoPositionSync.setSwitch(url, positionMs, rate, volume)
                if (longPress) {
                    MiniVideoState.popOut(
                        listOf(url), listOf(tab.title.value), 0, tab.isPrivate,
                    )
                    navigator.home()
                } else {
                    navigator.videoPlayer(
                        listOf(url), listOf(tab.title.value), 0, tab.isPrivate,
                    )
                }
            }
        }
        onDispose {
            saveSessionNow()
            FilterLists.flushBlockedHistory(context)
            // r231: a fullscreen takeover opens the player over this
            // browser; the tab must stay alive so player exit can
            // restore the page video. Leaving for real runs this
            // dispose again with no takeover in flight.
            val takeoverInFlight = BrowserTakeoverState.active
            if (!takeoverInFlight) {
                if (BrowserStore.deleteOnExit(context)) {
                    GeckoBrowser.clearData(deleteOnExitSelection())
                } else {
                    // r230: session-only cookies and DOM-storage-off
                    // apply at the session boundary (GeckoView
                    // exposes no live toggle for either).
                    GeckoBrowser.clearData(
                        ClearSelection(
                            history = false,
                            cookies = BrowserStore.sessionOnlyCookies(context),
                            cache = false,
                            siteData = !BrowserStore.domStorageEnabled(context),
                            tabs = false,
                        )
                    )
                }
                GeckoBrowser.closeAllTabs()
                BrowserImmersiveState.exit()
            }
            GeckoBrowser.onNavigate = null
            GeckoBrowser.onDownload = null
            GeckoBrowser.onLongPress = null
            GeckoBrowser.onPopupBlocked = null
            GeckoBrowser.onExternalScheme = null
            GeckoBrowser.onHttpsWarn = null
            GeckoBrowser.onTabCreatedByEngine = null
            GeckoBrowser.onTabClosedByEngine = null
            GeckoBrowser.onFieldFocus = null
            GeckoBrowser.onFieldBlur = null
            GeckoBrowser.onFieldValue = null
            GeckoBrowser.onFullscreenVideo = null
            GeckoBrowser.onReaderResult = null
            GeckoBrowser.onPageHtml = null
            GeckoBrowser.onVideoPopupTap = null
        }
    }

    val fileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        GeckoBrowser.fileAsk.value?.answer?.invoke(uris.takeIf { it.isNotEmpty() })
    }
    var pendingSaveCopy by remember {
        mutableStateOf<BrowserStore.DownloadRecord?>(null)
    }
    val saveCopyLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("*/*"),
    ) { uri ->
        val record = pendingSaveCopy
        pendingSaveCopy = null
        if (uri != null && record != null) {
            val (decision, source) = BrowserDownloads.librarySource(context, record)
            notice = if (decision == BrowserDownloads.LibraryResult.READY && source != null) {
                runCatching {
                    context.contentResolver.openInputStream(Uri.parse(source))?.use { input ->
                        context.contentResolver.openOutputStream(uri)?.use { output ->
                            input.copyTo(output)
                        } ?: error("no output stream")
                    } ?: error("no input stream")
                    "Copy saved"
                }.getOrElse { "Copy failed" }
            } else {
                "That download is not ready to copy"
            }
        }
    }
    val importVideoLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val uri = result.data?.data
        if (uri != null) {
            notice = when (val outcome = VideoImport.importFromUri(context, uri)) {
                is VideoImportResult.Added -> "Added to the offline library"
                is VideoImportResult.Refused -> outcome.reason
                is VideoImportResult.Failed -> outcome.reason
            }
            refreshTick++
        }
    }
    val fileAsk = GeckoBrowser.fileAsk.value
    LaunchedEffect(fileAsk) {
        if (fileAsk != null) {
            val types = fileAsk.mimeTypes.ifEmpty { listOf("*/*") }.toTypedArray()
            runCatching { fileLauncher.launch(types) }.onFailure {
                fileAsk.answer(null)
            }
        }
    }

    if (activeTab == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Starting browser…")
        }
        return
    }
    val tab = activeTab
    val host = GeckoBrowser.hostOf(tab.url.value)
    val fullscreen = tab.fullscreen.value

    @Composable
    fun AddressBar() {
        Column {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                BarNavButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", {
                    if (tab.canGoBack.value) GeckoBrowser.goBack(tab)
                }, tab.canGoBack.value)
                BarNavButton(Icons.AutoMirrored.Filled.ArrowForward, "Forward", {
                    GeckoBrowser.goForward(tab)
                }, tab.canGoForward.value)
                BarNavButton(Icons.Filled.Refresh, if (tab.loading.value) "Stop" else "Reload", {
                    if (tab.loading.value) GeckoBrowser.stop(tab) else GeckoBrowser.reload(tab)
                }, true)
                Box(
                    Modifier.weight(1f).height(44.dp)
                        .frostBar(gsButtonShape(RoundedCornerShape(50)), 6.dp)
                        .clickable {
                            addressText = tab.url.value
                            addressEditing = true
                        }
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (tab.url.value.startsWith("https://")) {
                            Icon(
                                Icons.Filled.Lock, "Secure",
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(
                            when {
                                tab.isPrivate && tab.isStartPage.value -> "Private tab"
                                tab.isStartPage.value -> "Search or enter address"
                                else -> tab.url.value
                            },
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                BarNavButton(Icons.Filled.Tab, "Tabs (${tabs.size})", { tabsOpen = true }, true)
                BarNavButton(Icons.Filled.MoreVert, "Menu", { menuOpen = true }, true)
            }
            if (tab.loading.value) {
                LinearProgressIndicator(
                    progress = { tab.progress.intValue / 100f },
                    modifier = Modifier.fillMaxWidth().height(3.dp),
                )
            }
            if (notice.isNotBlank()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(notice, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    Text(
                        "Dismiss",
                        Modifier.clickable { notice = "" }.padding(8.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            if (popupBlockedUrl != null) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Popup blocked", Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        "Open",
                        Modifier.clickable {
                            val url = popupBlockedUrl
                            popupBlockedUrl = null
                            if (url != null) newTab(tab.isPrivate, url)
                        }.padding(8.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        "Dismiss",
                        Modifier.clickable { popupBlockedUrl = null }.padding(8.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        if (!barBottom && !fullscreen && !immersive) AddressBar()
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (tab.isStartPage.value) {
                BrowserStartPage(
                    pins = remember(refreshTick) { BrowserStore.pins(context) },
                    bookmarks = remember(refreshTick) { BrowserStore.bookmarks(context) },
                    history = remember(refreshTick) { BrowserStore.history(context) },
                    frequent = remember(refreshTick) {
                        frequentlyVisited(
                            BrowserStore.history(context),
                            BrowserStore.frequentHiddenHosts(context),
                        )
                    },
                    onSearch = { query ->
                        tab.isStartPage.value = false
                        GeckoBrowser.load(tab, BrowserSearch.searchUrl(context, query))
                    },
                    onOpen = { url -> loadInActive(url) },
                    onRemovePin = { url ->
                        BrowserStore.removePin(context, url); refreshTick++
                    },
                    onRemoveFrequent = { h ->
                        BrowserStore.hideFrequentHost(context, h); refreshTick++
                    },
                )
            } else {
                AndroidView(
                    factory = { ctx ->
                        GeckoView(ctx).apply {
                            runCatching { setSession(tab.session) }
                        }
                    },
                    update = { view ->
                        runCatching {
                            if (view.session !== tab.session) view.setSession(tab.session)
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
                if (tab.loadError.value != null && !tab.loading.value) {
                    Column(
                        Modifier.fillMaxSize()
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            tab.loadError.value ?: "",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Spacer(Modifier.height(16.dp))
                        GsButton(onClick = { GeckoBrowser.reload(tab) }) { Text("Reload") }
                    }
                }
            }
            if (fullscreen) {
                FullscreenExitPill {
                    runCatching { tab.session.exitFullScreen() }
                    tab.fullscreen.value = false
                }
                // r231: navigation stays visible over fullscreen
                // video; tap opens maps (Home carries the map).
                NavVideoCard(onOpenMaps = { navigator.home() })
            }
            if (immersive && !fullscreen) {
                FullscreenExitPill { BrowserImmersiveState.exit() }
            }
            if (tab.foundMedia.isNotEmpty() && !fullscreen) {
                Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.BottomEnd) {
                    GsButton(onClick = { mediaOpen = true }, tone = GsTone.Primary) {
                        Icon(
                            Icons.Filled.PictureInPictureAlt, null,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Media (${tab.foundMedia.size})")
                    }
                }
            }
        }
        if (barBottom && !fullscreen && !immersive) AddressBar()
        if (addressEditing) {
            Column {
                val suggestions = remember(addressText, refreshTick) {
                    localSuggestions(
                        BrowserStore.bookmarks(context),
                        BrowserStore.history(context),
                        addressText,
                    )
                }
                if (suggestions.isNotEmpty()) {
                    LocalSuggestionsCard(suggestions) { url ->
                        addressEditing = false
                        loadInActive(url)
                    }
                }
                CarKeyboard(
                    text = addressText,
                    onTextChange = { addressText = it },
                    onSubmit = {
                        addressEditing = false
                        loadInActive(addressText)
                    },
                    onDismiss = { addressEditing = false },
                    urlMode = true,
                )
            }
        }
        val pageField = fieldState
        if (pageField != null && !addressEditing) {
            PageFieldKeyboard(
                field = pageField,
                onTextChange = { value ->
                    fieldState = pageField.copy(value = value)
                    GeckoBrowser.setFieldValue(tab, value, pageField.token)
                },
                onSubmit = {
                    GeckoBrowser.submitField(tab, pageField.token)
                    fieldState = null
                },
                onDismiss = {
                    GeckoBrowser.blurField(tab, pageField.token)
                    fieldState = null
                },
            )
        }
        if (findOpen) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (tab.findCount.intValue > 0) {
                        "${tab.findOrdinal.intValue} of ${tab.findCount.intValue}"
                    } else "Find in page",
                    Modifier.weight(1f),
                )
                GsButton(onClick = { GeckoBrowser.findNext(tab, false) }, tone = GsTone.Neutral) {
                    Text("Previous")
                }
                Spacer(Modifier.width(8.dp))
                GsButton(onClick = { GeckoBrowser.findNext(tab, true) }, tone = GsTone.Neutral) {
                    Text("Next")
                }
                Spacer(Modifier.width(8.dp))
                GsButton(
                    onClick = {
                        findOpen = false
                        GeckoBrowser.clearFind(tab)
                    },
                    tone = GsTone.Neutral,
                ) { Text("Done") }
            }
            CarKeyboard(
                text = findText,
                onTextChange = { value ->
                    findText = value
                    if (value.isNotBlank()) GeckoBrowser.find(tab, value)
                },
                onSubmit = { GeckoBrowser.findNext(tab, true) },
                onDismiss = {
                    findOpen = false
                    GeckoBrowser.clearFind(tab)
                },
            )
        }
    }

    if (menuOpen) {
        BrowserMenuSheet(
            isPrivate = tab.isPrivate,
            isStartPage = tab.isStartPage.value,
            desktopMode = tab.desktopMode.value,
            isBookmarked = BrowserStore.isBookmarked(context, tab.url.value),
            isPinned = BrowserStore.pins(context).any { it.url == tab.url.value },
            hiddenIds = BrowserStore.menuHiddenRows(context),
            onClose = { menuOpen = false },
            onNewTab = { menuOpen = false; newTab(false) },
            onNewPrivateTab = { menuOpen = false; newTab(true) },
            onReload = { menuOpen = false; GeckoBrowser.reload(tab) },
            onSharePage = {
                menuOpen = false
                runCatching {
                    context.startActivity(
                        Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, tab.url.value)
                        }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            },
            onBookmarkToggle = {
                menuOpen = false
                if (BrowserStore.isBookmarked(context, tab.url.value)) {
                    BrowserStore.removeBookmark(context, tab.url.value)
                } else {
                    BrowserStore.addBookmark(context, tab.url.value, tab.title.value)
                }
                refreshTick++
            },
            onPinToggle = {
                menuOpen = false
                if (BrowserStore.pins(context).any { it.url == tab.url.value }) {
                    BrowserStore.removePin(context, tab.url.value)
                } else {
                    BrowserStore.addPin(context, SavedPage(tab.url.value, tab.title.value))
                }
                refreshTick++
            },
            onReadArticle = {
                menuOpen = false
                readerNote = ""
                GeckoBrowser.requestReader(tab)
            },
            onMediaScan = {
                menuOpen = false
                GeckoBrowser.runMediaScan(tab)
                mediaOpen = true
            },
            onFindInPage = { menuOpen = false; findOpen = true },
            onToggleDesktop = {
                menuOpen = false
                val desktop = !tab.desktopMode.value
                if (host.isNotBlank()) BrowserStore.setDesktopForHost(context, host, desktop)
                GeckoBrowser.setDesktopMode(tab, desktop)
            },
            onOpenBookmarks = { menuOpen = false; listsSection = ListsSection.BOOKMARKS },
            onOpenHistory = { menuOpen = false; listsSection = ListsSection.HISTORY },
            onOpenSettings = { menuOpen = false; settingsOpen = true },
            onCustomize = { menuOpen = false; customizeOpen = true },
        )
    }
    if (customizeOpen) {
        BrowserMenuCustomizeSheet(
            hiddenIds = BrowserStore.menuHiddenRows(context),
            onToggleVisible = { id, visible ->
                BrowserStore.setMenuRowVisible(context, id, visible)
                refreshTick++
            },
            onReset = {
                BrowserStore.resetMenuRows(context)
                refreshTick++
            },
            onClose = { customizeOpen = false },
        )
    }
    if (tabsOpen) {
        TabSwitcherSheet(
            tabs = tabs.toList(),
            activeTabId = tab.id,
            onSwitch = { picked -> tabsOpen = false; switchTo(picked) },
            onCloseTab = { picked -> closeTab(picked) },
            onNewTab = { tabsOpen = false; newTab(false) },
            onNewPrivateTab = { tabsOpen = false; newTab(true) },
            recentlyClosed = BrowserStore.recentlyClosed(context),
            onReopenClosed = { page ->
                tabsOpen = false
                BrowserStore.removeRecentlyClosed(context, page.url)
                newTab(false, page.url)
            },
            onClearClosed = {
                BrowserStore.clearRecentlyClosed(context); refreshTick++
            },
            onClose = { tabsOpen = false },
        )
    }
    if (listsSection != null) {
        val downloads = remember(refreshTick) { BrowserStore.downloads(context) }
        BrowserListsSheet(
            bookmarks = BrowserStore.bookmarks(context),
            history = BrowserStore.history(context),
            downloads = downloads.filter { !it.isPrivate && !it.isMedia },
            library = downloads.filter { !it.isPrivate && it.isMedia },
            initialSection = listsSection ?: ListsSection.TOP,
            currentUrl = tab.url.value,
            currentHost = host,
            popupStrict = BrowserStore.popupStrict(context),
            popupSetting = BrowserStore.popupSetting(context, host),
            onPopupStrictChange = {
                BrowserStore.setPopupStrict(context, it); refreshTick++
            },
            onPopupSettingChange = {
                BrowserStore.setPopupSetting(context, host, it); refreshTick++
            },
            isBookmarked = BrowserStore.isBookmarked(context, tab.url.value),
            isPinned = BrowserStore.pins(context).any { it.url == tab.url.value },
            onPinToggle = {
                if (BrowserStore.pins(context).any { it.url == tab.url.value }) {
                    BrowserStore.removePin(context, tab.url.value)
                } else {
                    BrowserStore.addPin(context, SavedPage(tab.url.value, tab.title.value))
                }
                refreshTick++
            },
            onLoad = { url -> listsSection = null; loadInActive(url) },
            onBookmarkToggle = {
                if (BrowserStore.isBookmarked(context, tab.url.value)) {
                    BrowserStore.removeBookmark(context, tab.url.value)
                } else {
                    BrowserStore.addBookmark(context, tab.url.value, tab.title.value)
                }
                refreshTick++
            },
            onRemoveBookmark = { url ->
                BrowserStore.removeBookmark(context, url); refreshTick++
            },
            onClearHistory = { BrowserStore.clearHistory(context); refreshTick++ },
            onOpenDownload = { record ->
                BrowserDownloads.openDownload(context, record)
            },
            onDeleteDownload = { record ->
                BrowserDownloads.deleteDownload(context, record); refreshTick++
            },
            onRetryDownload = { record ->
                BrowserDownloads.retryDownload(context, record); refreshTick++
            },
            onPlayLibrary = { record ->
                val (decision, source) = BrowserDownloads.librarySource(context, record)
                if (decision == BrowserDownloads.LibraryResult.READY && source != null) {
                    listsSection = null
                    navigator.videoPlayer(
                        listOf(source), listOf(record.fileName), 0, record.isPrivate,
                    )
                } else {
                    notice = "That download is not ready to play"
                }
            },
            onShareLibrary = { record ->
                BrowserDownloads.shareDownload(context, record)
            },
            onSaveLibraryCopy = { record ->
                pendingSaveCopy = record
                runCatching { saveCopyLauncher.launch(record.fileName) }
                    .onFailure { notice = "No file picker available" }
            },
            onDeleteLibrary = { record ->
                BrowserDownloads.deleteDownload(context, record); refreshTick++
            },
            onRetryLibrary = { record ->
                BrowserDownloads.retryDownload(context, record); refreshTick++
            },
            onPauseLibrary = { record ->
                BrowserDownloads.pauseDownload(context, record); refreshTick++
            },
            onResumeLibrary = { record ->
                BrowserDownloads.retryDownload(context, record); refreshTick++
            },
            onCancelLibrary = { record ->
                BrowserDownloads.deleteDownload(context, record); refreshTick++
            },
            onImportLibrary = {
                runCatching { importVideoLauncher.launch(VideoImport.pickIntent()) }
                    .onFailure { notice = "No file picker available" }
            },
            newsstand = BrowserStore.newsstand(context),
            onOpenNewsstand = { record ->
                listsSection = null
                readerArticle = Article(
                    url = record.url, title = record.title, byline = record.byline,
                    siteName = record.siteName, contentHtml = record.contentHtml,
                )
            },
            onDeleteNewsstand = { record ->
                BrowserStore.removeNewsstandArticle(context, record.id); refreshTick++
            },
            onClose = { listsSection = null },
        )
    }
    if (mediaOpen) {
        MediaFinderSheet(
            items = tab.foundMedia.toList(),
            onOpen = { item ->
                mediaOpen = false
                handOffMedia(tab, item, popOut = false)
            },
            onClose = { mediaOpen = false },
            onPopOut = { item ->
                mediaOpen = false
                handOffMedia(tab, item, popOut = true)
            },
            onDownload = { item ->
                mediaOpen = false
                startDownload(tab, item.url, null, null)
            },
        )
    }
    if (settingsOpen) {
        BrowserSettingsOverlay(
            tab = tab,
            host = host,
            barBottom = barBottom,
            onBarBottom = { bottom ->
                barBottom = bottom
                BrowserStore.setBarAtBottom(context, bottom)
            },
            onOpenLists = { section -> settingsOpen = false; listsSection = section },
            onOpenTabs = { settingsOpen = false; tabsOpen = true },
            onClose = { settingsOpen = false },
            onCloseBrowser = { settingsOpen = false; navigator.home() },
            onOpenClearData = { settingsOpen = false; clearDataOpen = true },
            onOpenBlocked = { settingsOpen = false; blockedOpen = true },
            onEditSearchEngine = { settingsOpen = false; searchEngineEditOpen = true },
            onEditBlockRules = { settingsOpen = false; blockRulesEditOpen = true },
            onNotice = { notice = it },
            refreshTick = refreshTick,
            onRefresh = { refreshTick++ },
        )
    }
    if (clearDataOpen) {
        ClearBrowsingDataSheet(
            onClear = { selection ->
                GeckoBrowser.clearData(selection)
                clearDataOpen = false
                notice = "Cleared: " + clearBrowsingDataLabels(selection).joinToString(", ")
                refreshTick++
            },
            onClose = { clearDataOpen = false },
        )
    }
    if (blockedOpen) {
        BlockedDetailSheet(tabId = tab.id, onClose = { blockedOpen = false })
    }
    if (searchEngineEditOpen) {
        SearchEngineEditSheet(
            onClose = { searchEngineEditOpen = false },
            onSaved = { refreshTick++ },
        )
    }
    if (blockRulesEditOpen) {
        BlockRulesEditSheet(
            onClose = { blockRulesEditOpen = false },
            onSaved = {
                FilterLists.syncUserRules(context)
                GeckoBrowser.syncBlocking()
                refreshTick++
            },
        )
    }
    if (readerArticle != null || readerNote.isNotBlank()) {
        ReaderOverlay(
            article = readerArticle,
            note = readerNote,
            isPrivate = tab.isPrivate,
            onSave = {
                readerArticle?.let { article ->
                    val result = BrowserStore.saveArticle(context, article, tab.isPrivate)
                    notice = when (result) {
                        BrowserStore.SaveArticleResult.SAVED -> "Saved to Newsstand"
                        BrowserStore.SaveArticleResult.ALREADY_SAVED ->
                            "Already in Newsstand"
                        BrowserStore.SaveArticleResult.PRIVATE_REFUSED ->
                            "Private pages are not saved"
                        BrowserStore.SaveArticleResult.FAILED -> "Save failed"
                    }
                }
            },
            onClose = { readerArticle = null; readerNote = "" },
        )
    }
    GeckoBrowser.permissionAsk.value?.let { ask ->
        PromptOverlay(
            title = "Site permission",
            message = "${ask.host} wants to ${ask.label}.",
            positive = "Allow",
            negative = "Deny",
            onAnswer = { ask.answer(it) },
        )
    }
    GeckoBrowser.jsAsk.value?.let { ask ->
        JsPromptOverlay(ask)
    }
    GeckoBrowser.extensionAsk.value?.let { ask ->
        PromptOverlay(
            title = "Install ${ask.name}?",
            message = if (ask.permissions.isEmpty()) {
                "It will run in the browser like it does in Firefox."
            } else {
                "Permissions: " + ask.permissions.joinToString(", ")
            },
            positive = "Install",
            negative = "Later",
            onAnswer = { ask.answer(it) },
        )
    }
    downloadAsk?.let { (askTab, url, meta) ->
        PromptOverlay(
            title = "Download file?",
            message = url,
            positive = "Download",
            negative = "Cancel",
            onAnswer = { ok ->
                downloadAsk = null
                if (ok) startDownload(askTab, url, meta.first, meta.second)
            },
        )
    }
    externalSchemeUrl?.let { url ->
        PromptOverlay(
            title = "Open outside the browser?",
            message = url,
            positive = "Open",
            negative = "Stay",
            onAnswer = { ok ->
                externalSchemeUrl = null
                if (ok) {
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse(url))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }.onFailure { notice = "No app can open that link" }
                }
            },
        )
    }
    httpsWarnUrl?.let { url ->
        PromptOverlay(
            title = "Not secure",
            message = "This site only offers plain HTTP:\n$url",
            positive = "Continue",
            negative = "Go back",
            onAnswer = { ok ->
                httpsWarnUrl = null
                if (ok) {
                    BrowserStore.setHttpsException(context, GeckoBrowser.hostOf(url), true)
                    GeckoBrowser.load(tab, url)
                }
            },
        )
    }
    longPressTarget?.let { (link, image) ->
        LongPressSheet(
            link = link,
            image = image,
            onOpenNewTab = { url -> longPressTarget = null; newTab(tab.isPrivate, url) },
            onDownload = { url ->
                longPressTarget = null
                startDownload(tab, url, null, null)
            },
            onCopy = { url ->
                longPressTarget = null
                val clipboard = context.getSystemService(
                    android.content.ClipboardManager::class.java,
                )
                clipboard?.setPrimaryClip(
                    android.content.ClipData.newPlainText("link", url)
                )
                notice = "Link copied"
            },
            onClose = { longPressTarget = null },
        )
    }
}

// ---------------------------------------------------------------------
// Overlays and secondary sheets
// ---------------------------------------------------------------------

@Composable
internal fun PromptOverlay(
    title: String,
    message: String,
    positive: String,
    negative: String,
    onAnswer: (Boolean) -> Unit,
) {
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)),
        contentAlignment = Alignment.Center,
    ) {
        GsSheetSurface(Modifier.fillMaxWidth().padding(horizontal = 32.dp)) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                Text(
                    message, style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    GsButton(onClick = { onAnswer(false) }, tone = GsTone.Neutral) {
                        Text(negative)
                    }
                    GsButton(onClick = { onAnswer(true) }, tone = GsTone.Primary) {
                        Text(positive)
                    }
                }
            }
        }
    }
}

@Composable
private fun JsPromptOverlay(ask: GeckoBrowser.JsAsk) {
    var value by remember(ask) { mutableStateOf(ask.defaultValue) }
    var username by remember(ask) { mutableStateOf("") }
    var password by remember(ask) { mutableStateOf("") }
    var editing by remember(ask) { mutableStateOf<String?>(null) }
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)),
        contentAlignment = Alignment.Center,
    ) {
        Column(Modifier.fillMaxWidth()) {
            GsSheetSurface(Modifier.fillMaxWidth().padding(horizontal = 32.dp)) {
                Column(
                    Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        ask.title.ifBlank { "Page message" },
                        style = MaterialTheme.typography.titleLarge,
                    )
                    if (ask.message.isNotBlank()) {
                        Text(ask.message, style = MaterialTheme.typography.bodyMedium)
                    }
                    if (ask.kind == "prompt") {
                        Text(
                            value.ifBlank { "Tap to type" },
                            Modifier.fillMaxWidth()
                                .frostBar(gsButtonShape(RoundedCornerShape(16.dp)), 6.dp)
                                .clickable { editing = "value" }
                                .padding(14.dp),
                        )
                    }
                    if (ask.kind == "auth") {
                        Text(
                            username.ifBlank { "Username" },
                            Modifier.fillMaxWidth()
                                .frostBar(gsButtonShape(RoundedCornerShape(16.dp)), 6.dp)
                                .clickable { editing = "user" }
                                .padding(14.dp),
                        )
                        Text(
                            if (password.isEmpty()) "Password" else "••••••••",
                            Modifier.fillMaxWidth()
                                .frostBar(gsButtonShape(RoundedCornerShape(16.dp)), 6.dp)
                                .clickable { editing = "pass" }
                                .padding(14.dp),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (ask.kind != "alert") {
                            GsButton(
                                onClick = { ask.answer(false, "") },
                                tone = GsTone.Neutral,
                            ) { Text("Cancel") }
                        }
                        GsButton(
                            onClick = {
                                when (ask.kind) {
                                    "prompt" -> ask.answer(true, value)
                                    "auth" -> ask.answer(true, "$username\n$password")
                                    else -> ask.answer(true, "")
                                }
                            },
                            tone = GsTone.Primary,
                        ) { Text(if (ask.kind == "alert") "OK" else "Confirm") }
                    }
                }
            }
            if (editing != null) {
                CarKeyboard(
                    text = when (editing) {
                        "user" -> username
                        "pass" -> password
                        else -> value
                    },
                    onTextChange = { next ->
                        when (editing) {
                            "user" -> username = next
                            "pass" -> password = next
                            else -> value = next
                        }
                    },
                    onSubmit = { editing = null },
                    onDismiss = { editing = null },
                )
            }
        }
    }
}

@Composable
private fun LongPressSheet(
    link: String?,
    image: String?,
    onOpenNewTab: (String) -> Unit,
    onDownload: (String) -> Unit,
    onCopy: (String) -> Unit,
    onClose: () -> Unit,
) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f))
                .clickable { onClose() },
        )
        GsSheetSurface(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 80.dp),
        ) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    link ?: image ?: "",
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                if (link != null) {
                    GsButton(
                        onClick = { onOpenNewTab(link) },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Open in new tab") }
                    GsButton(
                        onClick = { onCopy(link) }, tone = GsTone.Neutral,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Copy link") }
                }
                if (image != null) {
                    GsButton(
                        onClick = { onOpenNewTab(image) },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("View image") }
                    GsButton(
                        onClick = { onDownload(image) }, tone = GsTone.Neutral,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Download image") }
                }
                GsButton(
                    onClick = onClose, tone = GsTone.Neutral,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Close") }
            }
        }
    }
}

@Composable
private fun ReaderOverlay(
    article: Article?,
    note: String,
    isPrivate: Boolean,
    onSave: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val theme = BrowserStore.readerTheme(context)
    val dark = theme == "dark"
    val bg = if (dark) Color(0xFF121212) else Color(0xFFFAF7F0)
    val fg = if (dark) Color(0xFFE8E4DA) else Color(0xFF1C1A16)
    Box(Modifier.fillMaxSize().background(bg)) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Reader", Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium, color = fg,
                )
                if (article != null && !isPrivate) {
                    GsButton(onClick = onSave, tone = GsTone.Neutral) {
                        Text("Save to Newsstand")
                    }
                    Spacer(Modifier.width(8.dp))
                }
                GsButton(onClick = onClose, tone = GsTone.Neutral) {
                    Icon(Icons.Filled.Close, "Close reader", modifier = Modifier.size(18.dp))
                }
            }
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState())
                    .padding(horizontal = 28.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (article == null) {
                    Text(note.ifBlank { "Reader could not extract this page" }, color = fg)
                } else {
                    if (article.title.isNotBlank()) {
                        Text(
                            article.title,
                            style = MaterialTheme.typography.headlineSmall, color = fg,
                        )
                    }
                    val meta = listOf(article.siteName, article.byline)
                        .filter { it.isNotBlank() }.joinToString(" · ")
                    if (meta.isNotBlank()) {
                        Text(meta, style = MaterialTheme.typography.bodySmall, color = fg)
                    }
                    readerParagraphs(article.contentHtml).forEach { paragraph ->
                        Text(
                            paragraph,
                            style = MaterialTheme.typography.bodyLarge, color = fg,
                        )
                    }
                }
                Spacer(Modifier.height(32.dp))
            }
        }
    }
}

/** Reader HTML (probe-sanitized) to plain paragraphs for Compose. */
internal fun readerParagraphs(html: String): List<String> {
    val withBreaks = html
        .replace(Regex("(?i)</(p|h[1-4]|li|blockquote|pre)>"), "\n\n")
        .replace(Regex("(?i)<br[^>]*>"), "\n")
    val text = withBreaks.replace(Regex("<[^>]+>"), "")
        .replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
        .replace("&quot;", "\"").replace("&#39;", "'").replace("&nbsp;", " ")
    return text.split(Regex("\n\\s*\n"))
        .map { it.replace(Regex("[ \t]+"), " ").trim() }
        .filter { it.isNotBlank() }
}

@Composable
private fun SearchEngineEditSheet(onClose: () -> Unit, onSaved: () -> Unit) {
    val context = LocalContext.current
    var template by remember { mutableStateOf(BrowserSearch.customTemplate(context)) }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Column(Modifier.fillMaxWidth()) {
            GsSheetSurface(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Column(
                    Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("Search engine", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Custom template with %s for the query. Empty uses " +
                            "No-AI DuckDuckGo.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        template.ifBlank { "https://example.com/search?q=%s" },
                        Modifier.fillMaxWidth()
                            .frostBar(gsButtonShape(RoundedCornerShape(16.dp)), 6.dp)
                            .padding(14.dp),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        GsButton(onClick = onClose, tone = GsTone.Neutral) { Text("Cancel") }
                        GsButton(
                            onClick = {
                                BrowserSearch.setCustomTemplate(context, template)
                                onSaved()
                                onClose()
                            },
                            tone = GsTone.Primary,
                        ) { Text("Save") }
                    }
                }
            }
            CarKeyboard(
                text = template,
                onTextChange = { template = it },
                onSubmit = {
                    BrowserSearch.setCustomTemplate(context, template)
                    onSaved()
                    onClose()
                },
                onDismiss = onClose,
                urlMode = true,
            )
        }
    }
}

@Composable
private fun BlockRulesEditSheet(onClose: () -> Unit, onSaved: () -> Unit) {
    val context = LocalContext.current
    var netText by remember {
        mutableStateOf(
            UserBlockRules.parseNet(BrowserStore.userNetRaw(context))
                .joinToString("\n") { rule ->
                    when (rule) {
                        is UserBlockRules.NetRule.Host -> rule.host
                        is UserBlockRules.NetRule.Url -> rule.urlKey
                        is UserBlockRules.NetRule.Allow -> "@@" + rule.host
                    }
                }
        )
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Column(Modifier.fillMaxWidth()) {
            GsSheetSurface(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Column(
                    Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("Your blocking rules", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "One host per line. Prefix @@ to always allow a host.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        netText.ifBlank { "ads.example.com" },
                        Modifier.fillMaxWidth()
                            .frostBar(gsButtonShape(RoundedCornerShape(16.dp)), 6.dp)
                            .padding(14.dp),
                        maxLines = 6, overflow = TextOverflow.Ellipsis,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        GsButton(onClick = onClose, tone = GsTone.Neutral) { Text("Cancel") }
                        GsButton(
                            onClick = {
                                val rules = netText.lines().mapNotNull { line ->
                                    val t = line.trim().lowercase()
                                    when {
                                        t.isBlank() -> null
                                        t.startsWith("@@") ->
                                            UserBlockRules.NetRule.Allow(t.removePrefix("@@"))
                                        t.contains("://") -> UserBlockRules.NetRule.Url(t)
                                        else -> UserBlockRules.NetRule.Host(t)
                                    }
                                }
                                BrowserStore.setUserNetRaw(
                                    context, UserBlockRules.serializeNet(rules),
                                )
                                onSaved()
                                onClose()
                            },
                            tone = GsTone.Primary,
                        ) { Text("Save") }
                    }
                }
            }
            CarKeyboard(
                text = netText,
                onTextChange = { netText = it },
                onSubmit = { },
                onDismiss = onClose,
                urlMode = true,
            )
        }
    }
}
