package app.autospace.car

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tab
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.autospace.GearslipLog
import app.autospace.ProjectedContent
import app.autospace.car.theme.GsButton
import app.autospace.car.theme.GsProgressBar
import app.autospace.car.theme.GsSheetSurface
import app.autospace.car.theme.GsTone
import kotlinx.coroutines.flow.MutableStateFlow
import org.mozilla.geckoview.GeckoView

/**
 * r229: the browser, engine replaced. Robert ordered the Pioneer
 * (GeckoView) replacement with no fallback (2026-12-13): the system
 * WebView browser is gone, and this shell drives [GeckoBrowser]
 * sessions under AutoSpace's own chrome — themes on the chrome only
 * (pages render as authored, never themed or force-darkened), the
 * car keyboard for address and page fields, the same sheets,
 * downloads and media handoff as before. The driving gate was
 * NOT carried over by this rewrite, despite this comment once
 * claiming it was; r234 restored it (see BrowserPassengerGate,
 * emitted last below).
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
            // r232: the field display above the keyboard is a kit
            // sheet strip, same row language as the rest of chrome.
            GsSheetSurface(Modifier.fillMaxWidth()) {
                Text(
                    hint,
                    modifier = Modifier.fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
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
    var longPressMedia by remember { mutableStateOf<Pair<String, String>?>(null) }
    var downloadAsk by remember {
        mutableStateOf<Triple<GeckoBrowser.GeckoTab, String, Pair<String?, String?>>?>(null)
    }
    var notice by remember { mutableStateOf("") }
    // r234: passenger-gate open state, reported by
    // BrowserPassengerGate so BACK can answer "Yes" while it is up.
    var browserGateOpen by remember { mutableStateOf(false) }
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
        isMedia: Boolean? = null,
        qualityLabel: String? = null,
        qualityMaxBitrate: Long = 0L,
        cookie: String? = null,
        cookieReady: Boolean = false,
    ) {
        fun enqueue(cookieHeader: String?) {
            val record = BrowserDownloads.enqueueDownload(
                context, url, disposition, mime, tab.isPrivate,
                isMedia = isMedia,
                referer = tab.url.value.takeIf { it.isNotBlank() },
                cookieHeader = cookieHeader,
                qualityLabel = qualityLabel,
                qualityMaxBitrate = qualityMaxBitrate,
            )
            notice = if (record != null) "Download started" else "Download could not start"
        }
        if (cookieReady) enqueue(cookie)
        else CookieBridge.request(url) { enqueue(it) }
    }

    // r233: an HLS/DASH media download asks its quality first;
    // a direct file downloads at once. Save what's playing
    // downloads the plan (manifest through the picker, or the
    // largest direct video plus its paired audio file).
    var qualityAsk by remember { mutableStateOf<QualityAsk?>(null) }
    // r235: any open browser sheet, menu, prompt or dialog blocks
    // auto-immersive (and exits it) until it closes.
    androidx.compose.runtime.SideEffect {
        AutoImmersiveState.setBrowserSheetOpen(
            menuOpen || customizeOpen || settingsOpen || tabsOpen ||
                listsSection != null || mediaOpen || findOpen || clearDataOpen ||
                blockedOpen || searchEngineEditOpen || blockRulesEditOpen ||
                popupBlockedUrl != null || externalSchemeUrl != null ||
                httpsWarnUrl != null || longPressTarget != null ||
                longPressMedia != null || downloadAsk != null ||
                qualityAsk != null || addressEditing || fieldState != null,
        )
    }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { AutoImmersiveState.setBrowserSheetOpen(false) }
    }
    fun startMediaDownload(tab: GeckoBrowser.GeckoTab, url: String) {
        if (BrowserDownloads.isHlsUrl(url) || BrowserDownloads.isDashUrl(url)) {
            CookieBridge.request(url) { cookie ->
                qualityAsk = QualityAsk(tab, url, cookie)
            }
        } else {
            startDownload(tab, url, null, null, isMedia = true)
        }
    }
    fun saveWhatsPlaying(tab: GeckoBrowser.GeckoTab, plan: SavePlan) {
        startMediaDownload(tab, plan.primary.url)
        plan.pairedAudio?.let { audio ->
            startDownload(tab, audio.url, null, audio.mime, isMedia = true)
        }
    }

    // Back walks page history first, then leaves the browser
    // (the navigator contract the WebView shell claimed).
    DisposableEffect(activeTabId) {
        navigator.backInterceptor = {
            val current = GeckoBrowser.tabs.firstOrNull { it.id == activeTabId }
            when {
                // r234: BACK while the passenger gate is up answers
                // "Yes" — the browser closes, exactly as the Yes
                // button does. First claim, ahead of settings,
                // fullscreen and page history.
                browserGateOpen -> {
                    GeckoBrowser.forceCloseOnLeave = true
                    navigator.home()
                    true
                }
                // r232: settings Back walks page -> menu -> exit.
                BrowserSettingsBack.action?.invoke() == true -> true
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
        GeckoBrowser.onExternalScheme = { url ->
            // r232: a remembered stay-here host never asks again.
            val pageHost = GeckoBrowser.tabs
                .firstOrNull { it.id == activeTabId }
                ?.let { GeckoBrowser.hostOf(it.url.value) } ?: ""
            if (externalSchemeAskNeeded(
                    pageHost, BrowserStore.stayHereHosts(context),
                )
            ) {
                externalSchemeUrl = url
            }
        }
        GeckoBrowser.onLongPressMedia = { _, url, kind ->
            longPressMedia = url to kind
            if (longPressTarget == null) longPressTarget = null to null
        }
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
            // r233: an allowlisted background-playback tab stays
            // alive on leave, like a takeover tab; the exit
            // clearing below is deferred to the leave that
            // really closes tabs. Close browser forces it.
            val backgroundKeepAlive = GeckoBrowser.hasBackgroundPlaybackTab()
            if (!takeoverInFlight && !backgroundKeepAlive) {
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
            GeckoBrowser.forceCloseOnLeave = false
            GeckoBrowser.onNavigate = null
            GeckoBrowser.onDownload = null
            GeckoBrowser.onLongPress = null
            GeckoBrowser.onPopupBlocked = null
            GeckoBrowser.onExternalScheme = null
            GeckoBrowser.onLongPressMedia = null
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
                horizontalArrangement = Arrangement.spacedBy(6.dp),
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
                AddressPill(
                    text = when {
                        tab.isPrivate && tab.isStartPage.value -> "Private tab"
                        tab.isStartPage.value -> "Search or enter address"
                        else -> tab.url.value
                    },
                    secure = tab.url.value.startsWith("https://"),
                    privateTab = tab.isPrivate,
                    onClick = {
                        addressText = tab.url.value
                        addressEditing = true
                    },
                    modifier = Modifier.weight(1f),
                )
                BarNavButton(Icons.Filled.Tab, "Tabs (${tabs.size})", { tabsOpen = true }, true)
                BarNavButton(Icons.Filled.MoreVert, "Menu", { menuOpen = true }, true)
            }
            if (tab.loading.value) {
                GsProgressBar(
                    fraction = tab.progress.intValue / 100f,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                    height = 8.dp,
                )
            }
            if (notice.isNotBlank()) {
                Box(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                    BrowserRow(
                        title = notice,
                        value = "Dismiss",
                        onClick = { notice = "" },
                    )
                }
            }
            if (popupBlockedUrl != null) {
                Box(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                    BrowserRow(
                        title = "Popup blocked",
                        description = popupBlockedUrl,
                        onClick = {
                            val url = popupBlockedUrl
                            popupBlockedUrl = null
                            if (url != null) newTab(tab.isPrivate, url)
                        },
                        trailing = {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                GsButton(
                                    onClick = {
                                        val url = popupBlockedUrl
                                        popupBlockedUrl = null
                                        if (url != null) newTab(tab.isPrivate, url)
                                    },
                                    tone = GsTone.Primary,
                                ) { Text("Open") }
                                GsButton(
                                    onClick = { popupBlockedUrl = null },
                                    tone = GsTone.Neutral,
                                ) { Text("Dismiss") }
                            }
                        },
                    )
                }
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        if (!barBottom && !fullscreen && !immersive) AddressBar()
        // r232: no white flash — the page area and the GeckoView
        // itself wear the chrome surface color while a page loads,
        // matched to the current style and scheme. The page, once
        // painted, renders exactly as authored.
        val chromeSurface = MaterialTheme.colorScheme.surface
        Box(
            Modifier.weight(1f).fillMaxWidth()
                .background(chromeSurface),
        ) {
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
                            setBackgroundColor(chromeSurface.toArgb())
                            runCatching { setSession(tab.session) }
                        }
                    },
                    update = { view ->
                        view.setBackgroundColor(chromeSurface.toArgb())
                        runCatching {
                            if (view.session !== tab.session) view.setSession(tab.session)
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
                if (tab.loadError.value != null && !tab.loading.value) {
                    Box(
                        Modifier.fillMaxSize()
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        GsSheetSurface(Modifier.fillMaxWidth()) {
                            Column(
                                Modifier.padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                BrowserSectionHeader("Page did not load")
                                Text(
                                    tab.loadError.value ?: "",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                if (tab.url.value.isNotBlank()) {
                                    Text(
                                        tab.url.value,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                GsButton(
                                    onClick = { GeckoBrowser.reload(tab) },
                                    modifier = Modifier.fillMaxWidth().height(56.dp),
                                ) { Text("Reload") }
                            }
                        }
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
                    GsButton(
                        onClick = { mediaOpen = true },
                        tone = GsTone.Primary,
                        modifier = Modifier.height(52.dp),
                    ) {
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
            GsSheetSurface(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        if (findText.isBlank()) {
                            "Find in page"
                        } else if (tab.findCount.intValue > 0) {
                            "${tab.findOrdinal.intValue} of ${tab.findCount.intValue}"
                        } else {
                            "No matches"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    GsButton(
                        onClick = { GeckoBrowser.findNext(tab, false) },
                        tone = GsTone.Neutral,
                        modifier = Modifier.height(48.dp),
                    ) { Text("Previous") }
                    GsButton(
                        onClick = { GeckoBrowser.findNext(tab, true) },
                        tone = GsTone.Neutral,
                        modifier = Modifier.height(48.dp),
                    ) { Text("Next") }
                    GsButton(
                        onClick = {
                            findOpen = false
                            GeckoBrowser.clearFind(tab)
                        },
                        tone = GsTone.Primary,
                        modifier = Modifier.height(48.dp),
                    ) { Text("Done") }
                }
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

    BookmarkFileHost(
        onNotice = { notice = it },
        onRefresh = { refreshTick++ },
    )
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
            onCopyPageUrl = {
                menuOpen = false
                if (copyPageUrlApplies(tab.url.value, tab.isStartPage.value)) {
                    val clipboard = context.getSystemService(
                        android.content.ClipboardManager::class.java,
                    )
                    clipboard?.setPrimaryClip(
                        android.content.ClipData.newPlainText(
                            "page url", tab.url.value,
                        )
                    )
                    notice = "Page URL copied"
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
                startMediaDownload(tab, item.url)
            },
            onSaveWhatsPlaying = { plan ->
                mediaOpen = false
                saveWhatsPlaying(tab, plan)
            },
            // r232: the per-site pop-up opt-out footer is wired
            // (it was stored and probed but never passed in).
            popupOff = if (!tab.isPrivate && host.isNotBlank()) {
                BrowserStore.videoPopupOffHosts(context).contains(host)
            } else null,
            onPopupOffChange = if (!tab.isPrivate && host.isNotBlank()) {
                { off: Boolean ->
                    BrowserStore.setVideoPopupOff(context, host, off)
                    GeckoBrowser.pushVideoPopup()
                    refreshTick++
                }
            } else null,
        )
    }
    if (settingsOpen) {
        BrowserSettingsOverlay(
            tab = tab,
            host = host,
            isStartPage = tab.isStartPage.value,
            onToggleDesktop = {
                val desktop = !tab.desktopMode.value
                if (host.isNotBlank() && !tab.isPrivate) {
                    BrowserStore.setDesktopForHost(context, host, desktop)
                }
                GeckoBrowser.setDesktopMode(tab, desktop)
                refreshTick++
            },
            onImportBookmarks = {
                settingsOpen = false
                BookmarkFileActions.import?.invoke()
            },
            onExportBookmarks = {
                settingsOpen = false
                BookmarkFileActions.export?.invoke()
            },
            barBottom = barBottom,
            onBarBottom = { bottom ->
                barBottom = bottom
                BrowserStore.setBarAtBottom(context, bottom)
            },
            onOpenLists = { section -> settingsOpen = false; listsSection = section },
            onOpenTabs = { settingsOpen = false; tabsOpen = true },
            onClose = { settingsOpen = false },
            onCloseBrowser = {
                settingsOpen = false
                GeckoBrowser.forceCloseOnLeave = true
                navigator.home()
            },
            onOpenClearData = { settingsOpen = false; clearDataOpen = true },
            onOpenBlocked = { settingsOpen = false; blockedOpen = true },
            onEditSearchEngine = { settingsOpen = false; searchEngineEditOpen = true },
            onEditBlockRules = { settingsOpen = false; blockRulesEditOpen = true },
            onNotice = { notice = it },
            refreshTick = refreshTick,
            onRefresh = { refreshTick++ },
        )
    }
    qualityAsk?.let { ask ->
        DownloadQualitySheet(
            ask = ask,
            onPick = { option ->
                qualityAsk = null
                startDownload(
                    ask.tab, option.downloadUrl ?: ask.url, null, null,
                    isMedia = true,
                    qualityLabel = option.label,
                    qualityMaxBitrate = option.maxBitrate,
                    cookie = ask.cookie,
                    cookieReady = true,
                )
            },
            onClose = { qualityAsk = null },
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
                if (ok) {
                    if (BrowserDownloads.isHlsUrl(url) ||
                        BrowserDownloads.isDashUrl(url)
                    ) {
                        startMediaDownload(askTab, url)
                    } else {
                        startDownload(askTab, url, meta.first, meta.second)
                    }
                }
            },
        )
    }
    externalSchemeUrl?.let { url ->
        PromptOverlay(
            title = "Open outside the browser?",
            message = url,
            positive = "Open",
            negative = "Stay",
            tertiary = if (!tab.isPrivate && host.isNotBlank()) {
                "Always stay here"
            } else null,
            onTertiary = {
                externalSchemeUrl = null
                BrowserStore.setStayHereHost(context, host, true)
                notice = "Links on $host will stay in the browser"
            },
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
            media = longPressMedia,
            onPlayMedia = { url ->
                longPressTarget = null
                longPressMedia = null
                handOffMedia(tab, FoundMedia(url, tab.title.value), popOut = false)
            },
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
            onClose = {
                longPressTarget = null
                longPressMedia = null
            },
        )
    }
    // r234: the passenger gate, emitted last so it draws above
    // the page, chrome, fullscreen and every sheet. Entry while
    // moving and parked-to-moving both ask; "Yes" closes the
    // browser the same way Close browser does; the page keeps
    // playing behind the dialog until it is answered.
    BrowserPassengerGate(
        typingActive = { addressEditing || fieldState != null },
        onDriving = {
            GeckoBrowser.forceCloseOnLeave = true
            navigator.home()
        },
        onGateOpenChanged = { browserGateOpen = it },
    )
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
    tertiary: String? = null,
    onTertiary: (() -> Unit)? = null,
) {
    // r232: every prompt (permission, extension install, download
    // ask, external scheme, HTTPS warning) wears the kit sheet on
    // a scheme scrim, with 48dp+ buttons and a visible title.
    Box(
        Modifier.fillMaxSize().background(browserScrim()),
        contentAlignment = Alignment.Center,
    ) {
        GsSheetSurface(Modifier.fillMaxWidth().padding(horizontal = 32.dp)) {
            Column(
                Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                BrowserSectionHeader(title)
                Text(message, style = MaterialTheme.typography.bodyLarge)
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    GsButton(
                        onClick = { onAnswer(false) },
                        tone = GsTone.Neutral,
                        modifier = Modifier.weight(1f).height(56.dp),
                    ) { Text(negative) }
                    GsButton(
                        onClick = { onAnswer(true) },
                        tone = GsTone.Primary,
                        modifier = Modifier.weight(1f).height(56.dp),
                    ) { Text(positive) }
                }
                if (tertiary != null && onTertiary != null) {
                    GsButton(
                        onClick = onTertiary,
                        tone = GsTone.Tonal,
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                    ) { Text(tertiary) }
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
        Modifier.fillMaxSize().background(browserScrim()),
        contentAlignment = Alignment.Center,
    ) {
        Column(Modifier.fillMaxWidth()) {
            GsSheetSurface(Modifier.fillMaxWidth().padding(horizontal = 32.dp)) {
                Column(
                    Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    BrowserSectionHeader(ask.title.ifBlank { "Page message" })
                    if (ask.message.isNotBlank()) {
                        Text(ask.message, style = MaterialTheme.typography.bodyMedium)
                    }
                    if (ask.kind == "prompt") {
                        BrowserRow(
                            title = value.ifBlank { "Tap to type" },
                            description = "Your answer",
                            checked = editing == "value",
                            onClick = { editing = "value" },
                        )
                    }
                    if (ask.kind == "auth") {
                        BrowserRow(
                            title = username.ifBlank { "Username" },
                            description = "Username",
                            checked = editing == "user",
                            onClick = { editing = "user" },
                        )
                        BrowserRow(
                            title = if (password.isEmpty()) {
                                "Password"
                            } else "••••••••",
                            description = "Password",
                            checked = editing == "pass",
                            onClick = { editing = "pass" },
                        )
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (ask.kind != "alert") {
                            GsButton(
                                onClick = { ask.answer(false, "") },
                                tone = GsTone.Neutral,
                                modifier = Modifier.weight(1f).height(56.dp),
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
                            modifier = Modifier.weight(1f).height(56.dp),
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
    media: Pair<String, String>? = null,
    onPlayMedia: (String) -> Unit = {},
    onOpenNewTab: (String) -> Unit,
    onDownload: (String) -> Unit,
    onCopy: (String) -> Unit,
    onClose: () -> Unit,
) {
    // r232: shared BrowserRow language, plus media found through
    // transparent overlays (the probe hit-test). Media rows only
    // ever carry http(s) URLs; blob streams get no rows.
    BrowserSheet(title = "Link", onClose = onClose) {
        val target = link ?: image
        if (target != null) {
            BrowserEmptyNote(target)
        }
        if (link != null) {
            BrowserRow(
                title = "Open in new tab",
                icon = Icons.Filled.Add,
                onClick = { onOpenNewTab(link) },
            )
            BrowserRow(
                title = "Copy link",
                icon = Icons.Filled.ContentCopy,
                onClick = { onCopy(link) },
            )
        }
        if (image != null) {
            BrowserRow(
                title = "Download image",
                icon = Icons.Filled.Download,
                onClick = { onDownload(image) },
            )
            BrowserRow(
                title = "Copy image address",
                icon = Icons.Filled.ContentCopy,
                onClick = { onCopy(image) },
            )
        }
        if (media != null) {
            BrowserSectionHeader(
                if (media.second == "audio") "Audio here" else "Video here",
            )
            BrowserEmptyNote(media.first)
            BrowserRow(
                title = if (media.second == "audio") {
                    "Play audio"
                } else "Play video",
                icon = Icons.Filled.PlayArrow,
                onClick = { onPlayMedia(media.first) },
            )
            BrowserRow(
                title = "Download media",
                icon = Icons.Filled.Download,
                onClick = { onDownload(media.first) },
            )
            BrowserRow(
                title = "Copy media address",
                icon = Icons.Filled.ContentCopy,
                onClick = { onCopy(media.first) },
            )
        }
        if (target == null && media == null) {
            BrowserEmptyNote("Nothing to do here.")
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
    var displayOpen by remember { mutableStateOf(false) }
    var readerTick by remember { mutableIntStateOf(0) }
    val theme = remember(readerTick) { BrowserStore.readerTheme(context) }
    val fontSize = remember(readerTick) { BrowserStore.readerFontSizePx(context) }
    val font = remember(readerTick) { BrowserStore.readerFont(context) }
    val lineMult = remember(readerTick) { BrowserStore.readerLineMult(context) }
    // r232: the stored reader palette, size, spacing, and font
    // actually apply (the display sheet was unreachable and the
    // overlay ignored every setting but a dark check). Font keys
    // map to the closest system family; the document palettes
    // stay the reader's own.
    val palette = readerPalette(theme)
    val bg = Color(android.graphics.Color.parseColor(palette.bg))
    val fg = Color(android.graphics.Color.parseColor(palette.fg))
    val family = when (readerFontKey(font)) {
        "roboto" -> androidx.compose.ui.text.font.FontFamily.SansSerif
        "inter" -> androidx.compose.ui.text.font.FontFamily.Default
        else -> androidx.compose.ui.text.font.FontFamily.SansSerif
    }
    Box(Modifier.fillMaxSize().background(bg)) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GsButton(
                    onClick = { displayOpen = true },
                    tone = GsTone.Tonal,
                    modifier = Modifier.height(48.dp),
                ) { Text("Display") }
                Box(Modifier.weight(1f))
                GsButton(
                    onClick = onSave,
                    tone = GsTone.Tonal,
                    modifier = Modifier.height(48.dp),
                ) { Text(if (isPrivate) "Save (private)" else "Save") }
                GsButton(
                    onClick = onClose,
                    tone = GsTone.Primary,
                    modifier = Modifier.height(48.dp),
                ) { Text("Close") }
            }
            Column(
                Modifier.fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (note.isNotBlank()) {
                    Text(note, style = MaterialTheme.typography.titleMedium, color = fg)
                }
                Text(
                    article?.title ?: "Reader",
                    style = MaterialTheme.typography.headlineMedium,
                    color = fg,
                    fontFamily = family,
                )
                if (!article?.byline.isNullOrBlank()) {
                    Text(
                        article!!.byline,
                        style = MaterialTheme.typography.bodyMedium,
                        color = fg.copy(alpha = 0.7f),
                        fontFamily = family,
                    )
                }
                readerParagraphs(article?.contentHtml ?: "").forEach { paragraph ->
                    Text(
                        paragraph,
                        fontSize = fontSize.sp,
                        lineHeight = (fontSize * lineMult).sp,
                        color = fg,
                        fontFamily = family,
                    )
                }
                Spacer(Modifier.height(40.dp))
            }
        }
    }
    if (displayOpen) {
        ReaderDisplaySheet(
            currentTheme = theme,
            fontSizePx = fontSize,
            font = font,
            lineMult = lineMult,
            onTheme = {
                BrowserStore.setReaderTheme(context, it); readerTick++
            },
            onFontSize = {
                BrowserStore.setReaderFontSizePx(context, it); readerTick++
            },
            onFont = {
                BrowserStore.setReaderFont(context, it); readerTick++
            },
            onLineMult = {
                BrowserStore.setReaderLineMult(context, it); readerTick++
            },
            onClose = { displayOpen = false },
        )
    }
}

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

/**
 * r232: bookmarks HTML file import/export actions, registered by
 * [BookmarkFileHost] so the WebApp body stays one line (method
 * ceiling). Import merges and dedupes by URL; export writes the
 * Netscape bookmark format every browser reads.
 */
internal object BookmarkFileActions {
    var import: (() -> Unit)? = null
    var export: (() -> Unit)? = null
}

@Composable
private fun BookmarkFileHost(
    onNotice: (String) -> Unit,
    onRefresh: () -> Unit,
) {
    val context = LocalContext.current
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            val html = context.contentResolver.openInputStream(uri)
                ?.bufferedReader()?.use { it.readText() } ?: ""
            val parsed = bookmarksFromHtml(html)
            val added = BrowserStore.importBookmarks(context, parsed)
            onNotice(
                if (added == 1) "Imported 1 bookmark"
                else "Imported $added bookmarks",
            )
            onRefresh()
        }.onFailure { onNotice("Could not read that bookmarks file") }
    }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/html"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            val html = bookmarksToHtml(BrowserStore.bookmarks(context))
            context.contentResolver.openOutputStream(uri)
                ?.bufferedWriter()?.use { it.write(html) }
            onNotice("Bookmarks exported")
        }.onFailure { onNotice("Could not write that file") }
    }
    DisposableEffect(importLauncher, exportLauncher) {
        BookmarkFileActions.import = {
            importLauncher.launch(arrayOf("text/html", "text/plain", "*/*"))
        }
        BookmarkFileActions.export = {
            exportLauncher.launch("autospace-bookmarks.html")
        }
        onDispose {
            BookmarkFileActions.import = null
            BookmarkFileActions.export = null
        }
    }
}

@Composable
private fun SearchEngineEditSheet(onClose: () -> Unit, onSaved: () -> Unit) {
    val context = LocalContext.current
    var template by remember { mutableStateOf(BrowserSearch.customTemplate(context)) }
    Box(
        Modifier.fillMaxSize().background(browserScrim()),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(Modifier.fillMaxWidth()) {
            GsSheetSurface(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Column(
                    Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    BrowserSectionHeader("Search engine")
                    Text(
                        "Custom template with %s for the query. Empty uses " +
                            "No-AI DuckDuckGo.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    BrowserRow(
                        title = template.ifBlank {
                            "https://example.com/search?q=%s"
                        },
                        description = "Template",
                        checked = true,
                        onClick = {},
                    )
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        GsButton(
                            onClick = onClose,
                            tone = GsTone.Neutral,
                            modifier = Modifier.weight(1f).height(52.dp),
                        ) { Text("Cancel") }
                        GsButton(
                            onClick = {
                                BrowserSearch.setCustomTemplate(context, template)
                                onSaved()
                                onClose()
                            },
                            tone = GsTone.Primary,
                            modifier = Modifier.weight(1f).height(52.dp),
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
    Box(
        Modifier.fillMaxSize().background(browserScrim()),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(Modifier.fillMaxWidth()) {
            GsSheetSurface(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Column(
                    Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    BrowserSectionHeader("Your blocking rules")
                    Text(
                        "One host per line. Prefix @@ to always allow a host.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    BrowserRow(
                        title = netText.ifBlank { "ads.example.com" },
                        description = "Rules",
                        checked = true,
                        onClick = {},
                    )
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        GsButton(
                            onClick = onClose,
                            tone = GsTone.Neutral,
                            modifier = Modifier.weight(1f).height(52.dp),
                        ) { Text("Cancel") }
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
                            modifier = Modifier.weight(1f).height(52.dp),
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
