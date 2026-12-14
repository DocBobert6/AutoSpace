package app.autospace.car

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat
import app.autospace.GearslipLog
import org.json.JSONArray
import org.json.JSONObject
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.StorageController
import org.mozilla.geckoview.WebExtension
import org.mozilla.geckoview.WebExtensionController
import java.io.File

/**
 * r229: the browser engine, replaced outright. AutoSpace's browser
 * was system WebView (WebApp.kt's BrowserTab over android.webkit);
 * Robert ordered the Pioneer/Gecko replacement with no fallback
 * (2026-12-13), so this object owns the one [GeckoRuntime], every
 * tab's [GeckoSession], the built-in probe extension (media +
 * blocking + zoom + form focus, adapted from Notscape Pioneer's
 * pioneer-probe), uBlock Origin install/management, and every
 * delegate Gecko needs. The shell (WebApp.kt) keeps AutoSpace's
 * chrome, themes, car keyboard, sheets and gates; it renders this
 * state and answers the pending prompts held here as Compose state,
 * so every prompt is in-Presentation UI, never a phone dialog.
 *
 * Standing rules carried over: no CAMERA permission is declared and
 * camera requests are denied here; there is no certificate proceed
 * path anywhere; pages are never themed (preferred color scheme is
 * the system scheme only, so a page's own prefers-color-scheme
 * works and nothing is force-darkened).
 */
object GeckoBrowser {

    private const val PROBE_LOCATION = "resource://android/assets/extensions/autospace-probe/"
    private const val PROBE_ID = "autospace-probe@autospace"
    private const val PROBE_APP = "autospace"
    private const val PRIVATE_CONTEXT_ID = "autospace-private"
    const val UBLOCK_ID = "uBlock0@raymondhill.net"
    private const val UBLOCK_AMO_URL =
        "https://addons.mozilla.org/firefox/downloads/latest/ublock-origin/latest.xpi"
    // r232: second approved extension, same prompt path as uBlock,
    // never auto-approved (Pioneer's approved list, by name only).
    const val SEARCH_FIXER_ID = "{abea9bb3-7bd0-48bc-88b1-39f0560744d6}"
    private const val SEARCH_FIXER_AMO_URL =
        "https://addons.mozilla.org/firefox/downloads/latest/google-search-fixer-refreshed/latest.xpi"

    private val mainHandler = Handler(Looper.getMainLooper())
    private var runtime: GeckoRuntime? = null
    private var appContext: Context? = null
    private var probeExtension: WebExtension? = null
    private var backgroundPort: WebExtension.Port? = null
    private var nextTabId = 1

    /** Every live tab, in switcher order. */
    val tabs = mutableStateListOf<GeckoTab>()

    /** uBlock Origin state line for settings ("not installed", "installed 1.x", …). */
    val uBlockState = mutableStateOf("not installed")

    /** Google Search Fixer Refreshed state, same vocabulary. */
    val searchFixerState = mutableStateOf("not installed")

    /** True once the probe background script has connected. */
    val probeAlive = mutableStateOf(false)

    // ---- Shell callbacks (set by WebApp on entry, cleared on leave) ----
    var onNavigate: ((GeckoTab, String, String) -> Unit)? = null
    var onDownload: ((GeckoTab, String, String?, String?) -> Unit)? = null
    var onLongPress: ((GeckoTab, String?, String?) -> Unit)? = null
    /** r232: media found under a transparent overlay at long press. */
    var onLongPressMedia: ((GeckoTab, String, String) -> Unit)? = null
    var onPopupBlocked: ((String) -> Unit)? = null
    var onExternalScheme: ((String) -> Unit)? = null
    var onHttpsWarn: ((GeckoTab, String) -> Unit)? = null
    var onVideoPopupTap: ((GeckoTab, String, Boolean, Long, Float?, Float?) -> Unit)? = null
    var onTabCreatedByEngine: ((GeckoTab) -> Unit)? = null
    var onTabClosedByEngine: ((GeckoTab) -> Unit)? = null
    var onFieldFocus: ((GeckoTab, BrowserFieldState) -> Unit)? = null
    var onFieldBlur: ((GeckoTab, String) -> Unit)? = null
    var onFieldValue: ((GeckoTab, String, String) -> Unit)? = null
    var onFullscreenVideo: ((GeckoTab, FullscreenVideoReport) -> Unit)? = null

    /** r231: a playing fullscreen page video, as the probe reports it. */
    data class FullscreenVideoReport(
        val token: String,
        val url: String,
        val drm: Boolean,
        val positionMs: Long,
        val rate: Float?,
        val volume: Float?,
        val host: String,
        val title: String,
    )

    /** r231: the tab the shell is showing. Field and fullscreen
     *  reports from any other tab never open the keyboard or take
     *  over the player. Set by [selectTab]. */
    var activeTabId: Int = -1
        private set
    var onReaderResult: ((GeckoTab, Article?) -> Unit)? = null
    var onPageHtml: ((GeckoTab, String) -> Unit)? = null

    // ---- Pending prompts, rendered by the shell as overlays ----
    class PermissionAsk(
        val tab: GeckoTab,
        val host: String,
        val label: String,
        val answer: (Boolean) -> Unit,
    )
    val permissionAsk = mutableStateOf<PermissionAsk?>(null)

    class JsAsk(
        val title: String,
        val message: String,
        val kind: String, // alert | confirm | prompt | auth
        val defaultValue: String,
        val answer: (Boolean, String) -> Unit,
    )
    val jsAsk = mutableStateOf<JsAsk?>(null)

    class FileAsk(
        val mimeTypes: List<String>,
        val multiple: Boolean,
        val answer: (List<Uri>?) -> Unit,
    )
    val fileAsk = mutableStateOf<FileAsk?>(null)

    class ExtensionAsk(
        val name: String,
        val permissions: List<String>,
        val answer: (Boolean) -> Unit,
    )
    val extensionAsk = mutableStateOf<ExtensionAsk?>(null)

    /** One tab: its session plus the Compose state the shell renders. */
    class GeckoTab(
        val id: Int,
        val isPrivate: Boolean,
        val session: GeckoSession,
        val isPopup: Boolean = false,
    ) {
        val url = mutableStateOf("")
        val title = mutableStateOf("")
        val canGoBack = mutableStateOf(false)
        val canGoForward = mutableStateOf(false)
        val progress = mutableIntStateOf(0)
        val loading = mutableStateOf(false)
        val fullscreen = mutableStateOf(false)
        val desktopMode = mutableStateOf(false)
        val isStartPage = mutableStateOf(false)
        val loadError = mutableStateOf<String?>(null)
        val scrollY = mutableIntStateOf(0)
        val findOrdinal = mutableIntStateOf(0)
        val findCount = mutableIntStateOf(0)
        val foundMedia = mutableStateListOf<FoundMedia>()
        var sessionStateJson: String? = null
        var lastNavigatedUrl: String? = null
        var loadStarted = false
        // r231: one port per frame (all_frames probe); port
        // messages broadcast to every frame and each frame acts
        // only on its own field/takeover token.
        val probePorts = mutableListOf<WebExtension.Port>()
        val httpOnlyHosts = mutableSetOf<String>()
        val httpsSeenHosts = mutableSetOf<String>()
    }

    private fun log(line: String) = GearslipLog.i("gecko: $line")

    /** Creates the runtime on first use. Safe to call on every entry. */
    fun ensureRuntime(context: Context): GeckoRuntime {
        appContext = context.applicationContext
        runtime?.let { return it }
        val ctx = context.applicationContext
        val settings = GeckoRuntimeSettings.Builder()
            .contentBlocking(
                ContentBlocking.Settings.Builder()
                    .enhancedTrackingProtectionLevel(etpLevelFor(BrowserStore.etpLevel(ctx)))
                    .cookieBehavior(cookieBehavior(ctx))
                    .build()
            )
            // Pages render as authored: system scheme only, never
            // force-darkened to match the car theme.
            .preferredColorScheme(GeckoRuntimeSettings.COLOR_SCHEME_SYSTEM)
            .globalPrivacyControlEnabled(BrowserStore.gpcEnabled(ctx))
            // r232: force zoom overrides a site zoom lock at the
            // runtime level; the probe CSS half rewrites the
            // viewport meta for pages already open.
            .forceUserScalableEnabled(BrowserStore.forceZoomEnabled(ctx))
            .build()
        val rt = GeckoRuntime.create(ctx, settings)
        runtime = rt
        installProbe(rt)
        refreshExtensionStates(rt)
        log("runtime created (GeckoView 160 pin)")
        return rt
    }

    private fun cookieBehavior(context: Context): Int {
        if (!BrowserStore.acceptCookies(context)) {
            return ContentBlocking.CookieBehavior.ACCEPT_NONE
        }
        return if (BrowserStore.blockThirdPartyCookies(context)) {
            ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS
        } else {
            ContentBlocking.CookieBehavior.ACCEPT_NON_TRACKERS
        }
    }

    /** Re-applies cookie + GPC settings live after a settings change. */
    fun applyPrivacySettings(context: Context) {
        val rt = runtime ?: return
        runCatching {
            rt.settings.contentBlocking.setCookieBehavior(cookieBehavior(context))
            rt.settings.globalPrivacyControl = BrowserStore.gpcEnabled(context)
        }
    }

    private fun etpLevelFor(level: String): Int = when (etpLevelFromStored(level)) {
        "basic" -> ContentBlocking.EtpLevel.DEFAULT
        "off" -> ContentBlocking.EtpLevel.NONE
        else -> ContentBlocking.EtpLevel.STRICT
    }

    /**
     * r232: ETP level, applied live to the runtime. Cookie behavior
     * is re-applied first so a cookies-off choice survives the
     * change; the active tab reloads so the new level governs the
     * page on screen, not just the next navigation.
     */
    fun applyEtpLevel(context: Context) {
        val rt = runtime ?: return
        runCatching {
            applyPrivacySettings(context)
            rt.settings.contentBlocking.setEnhancedTrackingProtectionLevel(
                etpLevelFor(BrowserStore.etpLevel(context)),
            )
        }
        tabs.firstOrNull { it.id == activeTabId }
            ?.takeIf { it.url.value.startsWith("http") }
            ?.let { reload(it) }
    }

    /** r232: force zoom live — runtime pref plus probe CSS push. */
    fun applyForceZoom(context: Context) {
        val on = BrowserStore.forceZoomEnabled(context)
        runCatching { runtime?.settings?.forceUserScalableEnabled = on }
        tabs.forEach { tab ->
            postToTab(tab, JSONObject().apply {
                put("type", "force-zoom")
                put("on", on)
            })
        }
    }

    /** r232: reduced motion live — pushed to every open tab; the
     *  probe also asks on load (privacy-query), so a missed push
     *  is not fatal. */
    /** r232: re-ask the video pop-up state in every open tab, so
     *  the global switch and per-site opt-out apply live. */
    fun pushVideoPopup() {
        tabs.forEach { tab ->
            postToTab(tab, JSONObject().apply {
                put("type", "video-popup-refresh")
            })
        }
    }

    fun applyReducedMotion(context: Context) {
        val on = BrowserStore.reducedMotionEnabled(context)
        tabs.forEach { tab ->
            postToTab(tab, JSONObject().apply {
                put("type", "reduced-motion")
                put("on", on)
            })
        }
    }

    // ------------------------------------------------------------------
    // Tabs
    // ------------------------------------------------------------------

    fun createTab(
        context: Context,
        isPrivate: Boolean,
        isPopup: Boolean = false,
        openSession: Boolean = true,
    ): GeckoTab {
        val rt = ensureRuntime(context)
        val session = if (isPrivate) {
            GeckoSession(
                GeckoSessionSettings.Builder()
                    .usePrivateMode(true)
                    .contextId(PRIVATE_CONTEXT_ID)
                    .build()
            )
        } else {
            GeckoSession()
        }
        val tab = GeckoTab(nextTabId++, isPrivate, session, isPopup)
        attachDelegates(tab)
        tabs += tab
        if (openSession) {
            session.open(rt)
        }
        registerProbeSession(session)
        return tab
    }

    fun selectTab(tab: GeckoTab) {
        activeTabId = tab.id
        tabs.forEach { other ->
            // r233: an allowlisted background-playback tab stays
            // active when another tab is shown, so its audio is
            // not suspended by the switch.
            if (other !== tab && other.session.isOpen &&
                !backgroundPlaybackTab(other)
            ) {
                runCatching { other.session.setActive(false) }
            }
        }
        if (tab.session.isOpen) {
            runCatching {
                tab.session.setActive(true)
                tab.session.setFocused(true)
            }
        }
    }

    fun closeTab(tab: GeckoTab) {
        tabs.remove(tab)
        tab.probePorts.forEach { runCatching { it.disconnect() } }
        tab.probePorts.clear()
        runCatching { tab.session.close() }
        if (tab.isPrivate && tabs.none { it.isPrivate }) wipePrivateData()
    }

    /** Leaving the browser: every tab closes (the old WebView
     *  behaviour), private data wipes, the runtime stays warm. */
    fun closeAllTabs() {
        val hadPrivate = tabs.any { it.isPrivate }
        tabs.toList().forEach { tab ->
            tab.probePorts.forEach { runCatching { it.disconnect() } }
            tab.probePorts.clear()
            runCatching { tab.session.close() }
        }
        tabs.clear()
        if (hadPrivate) wipePrivateData()
    }

    /** r233: set by the explicit Close browser row so leaving
     *  really closes tabs (and stops background playback)
     *  instead of keeping an allowlisted tab alive. */
    var forceCloseOnLeave: Boolean = false

    /** r233: whether [tab] may keep playing in the background. */
    fun backgroundPlaybackTab(tab: GeckoTab): Boolean {
        val ctx = appContext ?: return false
        return backgroundPlaybackApplies(
            hostOf(tab.url.value),
            BrowserStore.backgroundPlaybackHosts(ctx),
            tab.isPrivate,
            BrowserStore.deleteOnExit(ctx),
        ) && !tab.isStartPage.value
    }

    /** r233: any tab that should survive leaving the browser. */
    fun hasBackgroundPlaybackTab(): Boolean =
        !forceCloseOnLeave && tabs.any { backgroundPlaybackTab(it) }

    /** r233: push the background-playback state to every tab. */
    fun pushBackgroundPlayback() {
        tabs.forEach { tab ->
            postToTab(tab, JSONObject().apply {
                put("type", "background-playback")
                put("on", backgroundPlaybackTab(tab))
            })
        }
    }

    fun wipePrivateData() {
        val rt = runtime ?: return
        runCatching {
            rt.storageController.clearDataForSessionContext(PRIVATE_CONTEXT_ID)
        }
        appContext?.let { BrowserDownloads.deletePrivateDownloads(it) }
    }

    /** Startup cleanup for a dead process's private context. The
     *  runtime may not exist yet; creating it here would slow every
     *  cold start for a wipe, so this only runs when it already does
     *  (the first browser entry wipes before any private tab opens
     *  via [closeAllTabs] state — private sessions are memory-only
     *  in Gecko, so nothing persists across process death anyway). */
    fun startupPrivateCleanup(context: Context) {
        BrowserDownloads.deletePrivateDownloads(context.applicationContext)
        if (runtime != null) wipePrivateData()
    }

    fun load(tab: GeckoTab, url: String) {
        val ctx = appContext ?: return
        val rt = ensureRuntime(ctx)
        tab.isStartPage.value = false
        tab.loadError.value = null
        if (!tab.session.isOpen) tab.session.open(rt)
        runCatching {
            tab.session.setActive(true)
            tab.session.setFocused(true)
        }
        // r232: De-AMP at navigation time, every app-driven load.
        val target = appContext?.let {
            deAmpIfEnabled(url, BrowserStore.deAmpEnabled(it))
        } ?: url
        tab.session.loadUri(target)
    }

    fun reload(tab: GeckoTab) = runCatching { tab.session.reload() }.let { }
    fun stop(tab: GeckoTab) = runCatching { tab.session.stop() }.let { }
    fun goBack(tab: GeckoTab) = runCatching { tab.session.goBack() }.let { }
    fun goForward(tab: GeckoTab) = runCatching { tab.session.goForward() }.let { }

    fun setDesktopMode(tab: GeckoTab, desktop: Boolean) {
        tab.desktopMode.value = desktop
        runCatching {
            tab.session.settings.userAgentMode =
                if (desktop) GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
                else GeckoSessionSettings.USER_AGENT_MODE_MOBILE
            tab.session.settings.viewportMode =
                if (desktop) GeckoSessionSettings.VIEWPORT_MODE_DESKTOP
                else GeckoSessionSettings.VIEWPORT_MODE_MOBILE
        }
        if (tab.url.value.isNotBlank()) reload(tab)
    }

    fun find(tab: GeckoTab, query: String) {
        runCatching {
            tab.session.finder.setDisplayFlags(GeckoSession.FINDER_DISPLAY_HIGHLIGHT_ALL)
            tab.session.finder.find(query, GeckoSession.FINDER_FIND_FORWARD)
                .accept({ result ->
                    if (result != null) {
                        tab.findOrdinal.value = result.current
                        tab.findCount.value = result.total
                    }
                }, { })
        }
    }

    fun findNext(tab: GeckoTab, forward: Boolean) {
        runCatching {
            val flags = if (forward) GeckoSession.FINDER_FIND_FORWARD
            else GeckoSession.FINDER_FIND_BACKWARDS
            tab.session.finder.find(null, flags).accept({ result ->
                if (result != null) {
                    tab.findOrdinal.value = result.current
                    tab.findCount.value = result.total
                }
            }, { })
        }
    }

    fun clearFind(tab: GeckoTab) {
        runCatching { tab.session.finder.clear() }
        tab.findOrdinal.value = 0
        tab.findCount.value = 0
    }

    /** Pushes the tab's effective text zoom to its probe port. The
     *  probe also asks on load (zoom-query), so a missed push is
     *  not fatal. */
    fun pushZoom(tab: GeckoTab) {
        val ctx = appContext ?: return
        val host = hostOf(tab.url.value)
        val percent = BrowserStore.effectiveTextZoom(
            if (host.isBlank()) 0 else BrowserStore.siteZoom(ctx, host),
            BrowserStore.textZoom(ctx),
        )
        postToTab(tab, JSONObject().apply {
            put("type", "zoom")
            put("factor", percent / 100.0)
        })
    }

    fun runMediaScan(tab: GeckoTab) =
        postToTab(tab, JSONObject().put("type", "media-scan"))

    fun requestReader(tab: GeckoTab) =
        postToTab(tab, JSONObject().put("type", "reader-request"))

    fun requestPageHtml(tab: GeckoTab) =
        postToTab(tab, JSONObject().put("type", "page-html-request"))

    fun setFieldValue(tab: GeckoTab, value: String, token: String) =
        postToTab(tab, JSONObject().apply {
            put("type", "set-field")
            put("value", value)
            put("token", token)
        })

    fun submitField(tab: GeckoTab, token: String) =
        postToTab(tab, JSONObject().apply {
            put("type", "submit-field")
            put("token", token)
        })

    fun blurField(tab: GeckoTab, token: String) =
        postToTab(tab, JSONObject().apply {
            put("type", "blur-field")
            put("token", token)
        })

    private val pendingVideoPauses =
        mutableMapOf<String, (Long, Float?, Float?) -> Unit>()

    /** r231: pause the page video playing [url] and report its
     *  position/rate/volume for a handoff. Answers once, with a
     *  zero position when no frame replies promptly, so a handoff
     *  never waits on a dead page. */
    fun pausePageVideo(
        tab: GeckoTab,
        url: String,
        onResult: (Long, Float?, Float?) -> Unit,
    ) {
        pendingVideoPauses[url] = onResult
        postToTab(tab, JSONObject().apply {
            put("type", "pause-video")
            put("url", url)
        })
        mainHandler.postDelayed({
            pendingVideoPauses.remove(url)?.invoke(0L, null, null)
        }, 700)
    }

    /** r231: the page video pauses and hides; the player takes over. */
    fun takeoverStart(tab: GeckoTab, token: String) =
        postToTab(tab, JSONObject().apply {
            put("type", "takeover-start")
            put("token", token)
        })

    /** r231: player exit — restore the page video at [positionMs],
     *  unhide, resume, and exit page fullscreen. No-op when no
     *  takeover is in flight for [url]. */
    fun restoreTakeover(url: String, positionMs: Long, rate: Float?, volume: Float?) {
        val pending = BrowserTakeoverState.consumeFor(url) ?: return
        val tab = tabs.firstOrNull { it.id == pending.first } ?: return
        postToTab(tab, JSONObject().apply {
            put("type", "takeover-restore")
            put("positionMs", positionMs)
            if (rate != null) put("rate", rate.toDouble())
            if (volume != null) put("volume", volume.toDouble())
        })
        runCatching { tab.session.exitFullScreen() }
        tab.fullscreen.value = false
    }

    private fun postToTab(tab: GeckoTab, message: JSONObject) {
        tab.probePorts.toList().forEach { port ->
            runCatching { port.postMessage(message) }
        }
    }

    fun hostOf(url: String): String =
        runCatching { Uri.parse(url).host ?: "" }.getOrDefault("").lowercase()

    // ------------------------------------------------------------------
    // Delegates
    // ------------------------------------------------------------------

    private fun attachDelegates(tab: GeckoTab) {
        val session = tab.session
        val ctx = appContext

        session.setContentBlockingDelegate(object : ContentBlocking.Delegate {
            override fun onContentBlocked(
                session: GeckoSession,
                event: ContentBlocking.BlockEvent,
            ) {
                if (!event.isBlocking()) return
                val at = event.antiTrackingCategory
                val category = when {
                    at and (ContentBlocking.AntiTracking.AD or
                        ContentBlocking.AntiTracking.ANALYTIC) != 0 ->
                        FilterEngine.CAT_ADS
                    at == 0 -> FilterEngine.CAT_OTHER
                    else -> FilterEngine.CAT_TRACKER
                }
                FilterLists.noteBlockedFor(tab.id, category, "", tab.isPrivate)
            }
        })

        session.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onLocationChange(
                session: GeckoSession,
                url: String?,
                perms: List<GeckoSession.PermissionDelegate.ContentPermission>,
                hasUserGesture: Boolean,
            ) {
                tab.url.value = if (url == "about:blank") "" else (url ?: "")
                val u = url ?: return
                if (u == tab.lastNavigatedUrl) return
                if (u == "about:blank") return
                if (!u.startsWith("http://") && !u.startsWith("https://")) return
                tab.lastNavigatedUrl = u
                tab.foundMedia.clear()
                FilterLists.resetTabCount(tab.id)
                if (u.startsWith("https://")) {
                    val h = hostOf(u)
                    if (h.isNotBlank()) tab.httpsSeenHosts += h
                }
                if (!tab.isPrivate) onNavigate?.invoke(tab, u, tab.title.value)
            }

            override fun onLoadRequest(
                session: GeckoSession,
                request: GeckoSession.NavigationDelegate.LoadRequest,
            ): GeckoResult<AllowOrDeny>? {
                val u = request.uri
                val scheme = u.substringBefore(':', "").lowercase()
                // External schemes never load in the browser: the
                // shell asks first (r207 behaviour), tel: included.
                if (scheme.isNotBlank() && scheme !in setOf(
                        "http", "https", "about", "data", "blob", "file",
                        "view-source", "moz-extension", "resource",
                    )
                ) {
                    mainHandler.post { onExternalScheme?.invoke(u) }
                    return GeckoResult.fromValue(AllowOrDeny.DENY)
                }
                if (request.target ==
                    GeckoSession.NavigationDelegate.TARGET_WINDOW_CURRENT &&
                    (u.startsWith("http://") || u.startsWith("https://"))
                ) {
                    val context = ctx ?: return null
                    // r232: De-AMP — an AMP link loads its canonical
                    // page instead; the AMP page is never fetched.
                    if (BrowserStore.deAmpEnabled(context)) {
                        val canonical = deAmpUrl(u)
                        if (canonical != null && canonical != u) {
                            mainHandler.post { load(tab, canonical) }
                            return GeckoResult.fromValue(AllowOrDeny.DENY)
                        }
                    }
                    // HTTPS-only: in-page http loads upgrade or warn.
                    if (BrowserStore.httpsOnly(context) &&
                        !request.isDirectNavigation && u.startsWith("http://")
                    ) {
                        val host = hostOf(u)
                        if (!BrowserStore.isHttpsException(context, host)) {
                            val upgraded = httpsUpgradeFor(tab.httpOnlyHosts, u)
                            if (upgraded != null) {
                                mainHandler.post { load(tab, upgraded) }
                            } else {
                                mainHandler.post { onHttpsWarn?.invoke(tab, u) }
                            }
                            return GeckoResult.fromValue(AllowOrDeny.DENY)
                        }
                    }
                    // Open links in a new tab (same privacy class).
                    if (BrowserStore.openLinksInNewTab(context) &&
                        request.hasUserGesture &&
                        !isAnchorLink(tab.url.value, u)
                    ) {
                        val newTab = createTab(context, tab.isPrivate)
                        mainHandler.post {
                            onTabCreatedByEngine?.invoke(newTab)
                            load(newTab, u)
                        }
                        return GeckoResult.fromValue(AllowOrDeny.DENY)
                    }
                    // Strict popup blocker, popunder half: a
                    // gesture-less main-frame hop to a document-
                    // blocked host is captured, never loaded.
                    if (!request.hasUserGesture && !request.isDirectNavigation &&
                        BrowserStore.popupStrict(context)
                    ) {
                        val targetHost = hostOf(u)
                        val hereHost = hostOf(tab.url.value)
                        val setting = BrowserStore.popupSetting(context, hereHost)
                        if (setting != BrowserStore.PopupSetting.ALLOW &&
                            targetHost.isNotBlank() && hereHost.isNotBlank() &&
                            targetHost != hereHost &&
                            FilterEngine.isDocumentBlocked(targetHost, pathOf(u), hereHost)
                        ) {
                            if (setting != BrowserStore.PopupSetting.BLOCK) {
                                mainHandler.post { onPopupBlocked?.invoke(u) }
                            }
                            return GeckoResult.fromValue(AllowOrDeny.DENY)
                        }
                    }
                }
                return null
            }

            override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) {
                tab.canGoBack.value = canGoBack
            }

            override fun onCanGoForward(session: GeckoSession, canGoForward: Boolean) {
                tab.canGoForward.value = canGoForward
            }

            override fun onNewSession(
                session: GeckoSession,
                uri: String,
            ): GeckoResult<GeckoSession>? {
                val context = ctx ?: return null
                val sourceHost = hostOf(tab.url.value)
                val setting = BrowserStore.popupSetting(context, sourceHost)
                val strict = BrowserStore.popupStrict(context)
                if (setting == BrowserStore.PopupSetting.BLOCK) return null
                if (strict && setting != BrowserStore.PopupSetting.ALLOW) {
                    // Captured, not opened: the shell shows the
                    // blocked-popup notice with an open-anyway path.
                    mainHandler.post { onPopupBlocked?.invoke(uri) }
                    return null
                }
                val newTab = createTab(
                    context, tab.isPrivate, isPopup = true, openSession = false,
                )
                mainHandler.post {
                    onTabCreatedByEngine?.invoke(newTab)
                    // Gecko opens the returned session itself and
                    // may or may not load the URI; load it only
                    // while still blank (Pioneer's alpha.13 rule).
                    mainHandler.postDelayed({
                        if (newTab.session.isOpen && !newTab.loadStarted &&
                            newTab.url.value.isBlank() && uri.isNotBlank()
                        ) {
                            load(newTab, uri)
                        }
                    }, 500)
                }
                return GeckoResult.fromValue(newTab.session)
            }
        }

        session.scrollDelegate = object : GeckoSession.ScrollDelegate {
            override fun onScrollChanged(session: GeckoSession, scrollX: Int, scrollY: Int) {
                tab.scrollY.intValue = scrollY
            }
        }

        session.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onPageStart(session: GeckoSession, url: String) {
                if (url != "about:blank") {
                    tab.loadStarted = true
                    tab.loading.value = true
                    tab.loadError.value = null
                }
            }

            override fun onPageStop(session: GeckoSession, success: Boolean) {
                tab.loading.value = false
                tab.progress.intValue = 100
                if (!success && tab.url.value.startsWith("https://")) {
                    // HTTPS-first fallback: a failed upgrade falls
                    // back to plain http once per host, unless the
                    // host has loaded over https before.
                    val host = hostOf(tab.url.value)
                    if (host.isNotBlank() && host !in tab.httpsSeenHosts &&
                        host !in tab.httpOnlyHosts
                    ) {
                        tab.httpOnlyHosts += host
                        val http = "http://" + tab.url.value.removePrefix("https://")
                        mainHandler.post { load(tab, http) }
                        return
                    }
                }
                if (!success) tab.loadError.value = "This page could not be loaded."
                pushZoom(tab)
            }

            override fun onProgressChange(session: GeckoSession, progress: Int) {
                tab.progress.intValue = progress
            }

            override fun onSessionStateChange(
                session: GeckoSession,
                state: GeckoSession.SessionState,
            ) {
                tab.sessionStateJson = state.toString()
            }
        }

        session.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onTitleChange(session: GeckoSession, title: String?) {
                if (!title.isNullOrBlank()) {
                    tab.title.value = title
                    if (!tab.isPrivate && tab.url.value.startsWith("http")) {
                        appContext?.let {
                            BrowserStore.updateHistoryTitle(it, tab.url.value, title)
                        }
                    }
                }
            }

            override fun onFullScreen(session: GeckoSession, fullScreen: Boolean) {
                tab.fullscreen.value = fullScreen
            }

            override fun onExternalResponse(
                session: GeckoSession,
                response: org.mozilla.geckoview.WebResponse,
            ) {
                val uri = response.uri
                val disposition = response.headers["Content-Disposition"]
                val mime = response.headers["Content-Type"]
                runCatching { response.body?.close() }
                mainHandler.post { onDownload?.invoke(tab, uri, disposition, mime) }
            }

            override fun onCloseRequest(session: GeckoSession) {
                if (tab.isPopup) {
                    closeTab(tab)
                    mainHandler.post { onTabClosedByEngine?.invoke(tab) }
                }
            }

            override fun onCrash(session: GeckoSession) {
                tab.loading.value = false
                tab.loadError.value = "This page crashed. Reload to try again."
                log("tab ${tab.id} session crashed")
            }

            override fun onContextMenu(
                session: GeckoSession,
                screenX: Int,
                screenY: Int,
                element: GeckoSession.ContentDelegate.ContextElement,
            ) {
                val imageUrl = if (
                    element.type == GeckoSession.ContentDelegate.ContextElement.TYPE_IMAGE
                ) element.srcUri else null
                if (element.linkUri != null || imageUrl != null) {
                    mainHandler.post {
                        onLongPress?.invoke(tab, element.linkUri, imageUrl)
                    }
                }
            }
        }

        session.permissionDelegate = permissionDelegate(tab)
        session.promptDelegate = promptDelegate(tab)
    }

    private fun pathOf(url: String): String =
        runCatching { Uri.parse(url).path ?: "/" }.getOrDefault("/")

    // ------------------------------------------------------------------
    // Permissions: camera always denied (no permission declared),
    // geolocation/mic prompt in-Presentation, DRM/storage granted,
    // autoplay follows the stored mode, notifications denied.
    // ------------------------------------------------------------------

    private fun permissionDelegate(tab: GeckoTab) =
        object : GeckoSession.PermissionDelegate {
            override fun onContentPermissionRequest(
                session: GeckoSession,
                request: GeckoSession.PermissionDelegate.ContentPermission,
            ): GeckoResult<Int>? {
                val context = appContext
                return when (request.permission) {
                    GeckoSession.PermissionDelegate.PERMISSION_DESKTOP_NOTIFICATION ->
                        GeckoResult.fromValue(
                            GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY
                        )
                    GeckoSession.PermissionDelegate.PERMISSION_MEDIA_KEY_SYSTEM_ACCESS,
                    GeckoSession.PermissionDelegate.PERMISSION_PERSISTENT_STORAGE ->
                        GeckoResult.fromValue(
                            GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW
                        )
                    GeckoSession.PermissionDelegate.PERMISSION_AUTOPLAY_AUDIBLE,
                    GeckoSession.PermissionDelegate.PERMISSION_AUTOPLAY_INAUDIBLE -> {
                        val mode = context?.let { BrowserStore.autoplayMode(it) } ?: "allow"
                        GeckoResult.fromValue(
                            if (BrowserStore.autoplayRequiresGesture(mode)) {
                                GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY
                            } else {
                                GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW
                            }
                        )
                    }
                    GeckoSession.PermissionDelegate.PERMISSION_GEOLOCATION -> {
                        val host = hostOf(request.uri ?: tab.url.value)
                        val result = GeckoResult<Int>()
                        askPermission(tab, host, "use your location") { allow ->
                            val osOk = context != null && (
                                ContextCompat.checkSelfPermission(
                                    context, android.Manifest.permission.ACCESS_FINE_LOCATION,
                                ) == PackageManager.PERMISSION_GRANTED ||
                                    ContextCompat.checkSelfPermission(
                                        context,
                                        android.Manifest.permission.ACCESS_COARSE_LOCATION,
                                    ) == PackageManager.PERMISSION_GRANTED
                                )
                            result.complete(
                                if (allow && osOk) {
                                    GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW
                                } else {
                                    GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY
                                }
                            )
                        }
                        result
                    }
                    else -> GeckoResult.fromValue(
                        GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY
                    )
                }
            }

            override fun onAndroidPermissionsRequest(
                session: GeckoSession,
                permissions: Array<out String>?,
                callback: GeckoSession.PermissionDelegate.Callback,
            ) {
                // No OS permission is ever granted from a page. The
                // app's own grants (location for the car, mic for
                // voice) are the user's, made in system settings.
                callback.reject()
            }

            override fun onMediaPermissionRequest(
                session: GeckoSession,
                uri: String,
                video: Array<out GeckoSession.PermissionDelegate.MediaSource>?,
                audio: Array<out GeckoSession.PermissionDelegate.MediaSource>?,
                callback: GeckoSession.PermissionDelegate.MediaCallback,
            ) {
                // Camera: always denied — the permission is not
                // declared, by Robert's standing decision. Mic-only
                // requests prompt; the OS grant must already exist.
                val wantsVideo = !video.isNullOrEmpty()
                val wantsAudio = !audio.isNullOrEmpty()
                if (wantsVideo || !wantsAudio) {
                    callback.reject()
                    return
                }
                val host = hostOf(uri)
                askPermission(tab, host, "use your microphone") { allow ->
                    val context = appContext
                    val osOk = context != null && ContextCompat.checkSelfPermission(
                        context, android.Manifest.permission.RECORD_AUDIO,
                    ) == PackageManager.PERMISSION_GRANTED
                    if (allow && osOk) {
                        callback.grant(null, audio?.firstOrNull())
                    } else {
                        callback.reject()
                    }
                }
            }
        }

    private fun askPermission(
        tab: GeckoTab,
        host: String,
        label: String,
        answer: (Boolean) -> Unit,
    ) {
        // A second ask replaces the first, answered as denied so
        // no page promise hangs.
        permissionAsk.value?.answer?.invoke(false)
        permissionAsk.value = PermissionAsk(tab, host, label) { allow ->
            permissionAsk.value = null
            answer(allow)
        }
    }

    // ------------------------------------------------------------------
    // Prompts: JS dialogs, file chooser, popups — all answered from
    // in-Presentation UI held in Compose state above.
    // ------------------------------------------------------------------

    private fun promptDelegate(tab: GeckoTab) =
        object : GeckoSession.PromptDelegate {
            override fun onAlertPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.AlertPrompt,
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse>? {
                val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                jsAsk.value = JsAsk(prompt.title ?: "", prompt.message ?: "", "alert", "") { _, _ ->
                    jsAsk.value = null
                    result.complete(prompt.dismiss())
                }
                return result
            }

            override fun onButtonPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.ButtonPrompt,
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse>? {
                val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                jsAsk.value = JsAsk(prompt.title ?: "", prompt.message ?: "", "confirm", "") { ok, _ ->
                    jsAsk.value = null
                    result.complete(
                        if (ok) prompt.confirm(
                            GeckoSession.PromptDelegate.ButtonPrompt.Type.POSITIVE,
                        ) else prompt.dismiss()
                    )
                }
                return result
            }

            override fun onTextPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.TextPrompt,
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse>? {
                val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                jsAsk.value = JsAsk(
                    prompt.title ?: "", prompt.message ?: "", "prompt",
                    prompt.defaultValue ?: "",
                ) { ok, value ->
                    jsAsk.value = null
                    result.complete(if (ok) prompt.confirm(value) else prompt.dismiss())
                }
                return result
            }

            override fun onAuthPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.AuthPrompt,
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse>? {
                val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                jsAsk.value = JsAsk(
                    "Sign in", prompt.message ?: hostOf(tab.url.value), "auth", "",
                ) { ok, value ->
                    jsAsk.value = null
                    if (ok) {
                        val parts = value.split("\n", limit = 2)
                        result.complete(
                            prompt.confirm(parts.getOrElse(0) { "" }, parts.getOrElse(1) { "" })
                        )
                    } else {
                        result.complete(prompt.dismiss())
                    }
                }
                return result
            }

            override fun onFilePrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.FilePrompt,
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse>? {
                fileAsk.value?.answer?.invoke(null)
                val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                val multiple =
                    prompt.type == GeckoSession.PromptDelegate.FilePrompt.Type.MULTIPLE
                fileAsk.value = FileAsk(
                    prompt.mimeTypes?.toList() ?: emptyList(), multiple,
                ) { uris ->
                    fileAsk.value = null
                    val converted = uris?.mapNotNull { uri ->
                        runCatching { toFileUri(uri) }.getOrNull()
                    }
                    runCatching {
                        result.complete(
                            when {
                                converted.isNullOrEmpty() -> prompt.dismiss()
                                converted.size == 1 -> prompt.confirm(appContext!!, converted[0])
                                else -> prompt.confirm(appContext!!, converted.toTypedArray())
                            }
                        )
                    }.onFailure { runCatching { result.complete(prompt.dismiss()) } }
                }
                return result
            }

            override fun onPopupPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.PopupPrompt,
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse>? {
                val context = appContext
                val sourceHost = hostOf(tab.url.value)
                val setting = context?.let { BrowserStore.popupSetting(it, sourceHost) }
                val strict = context?.let { BrowserStore.popupStrict(it) } ?: true
                return if (setting == BrowserStore.PopupSetting.ALLOW || !strict) {
                    GeckoResult.fromValue(prompt.confirm(AllowOrDeny.ALLOW))
                } else {
                    if (setting != BrowserStore.PopupSetting.BLOCK) {
                        mainHandler.post { onPopupBlocked?.invoke(prompt.targetUri ?: "") }
                    }
                    GeckoResult.fromValue(prompt.confirm(AllowOrDeny.DENY))
                }
            }
        }

    /** content:// picks are copied to a temp file:// Gecko can read
     *  (Pioneer's Fenix-shaped fix); tree URIs pass through. */
    private fun toFileUri(uri: Uri): Uri {
        val context = appContext ?: return uri
        if (uri.scheme == "file") return uri
        if (uri.scheme == "content" &&
            android.provider.DocumentsContract.isTreeUri(uri)
        ) return uri
        if (uri.scheme != "content") return uri
        val name = runCatching {
            context.contentResolver.query(
                uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null,
            )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: "upload"
        val safe = name.replace(Regex("[^A-Za-z0-9._-]"), "_").takeIf { it.isNotBlank() }
            ?: "upload"
        val dir = File(context.cacheDir, "autospace-filechooser").apply { mkdirs() }
        val tmp = File(dir, "${System.currentTimeMillis()}-$safe")
        context.contentResolver.openInputStream(uri)?.use { input ->
            tmp.outputStream().use { out -> input.copyTo(out) }
        } ?: error("no stream for $uri")
        return Uri.fromFile(tmp)
    }

    // ------------------------------------------------------------------
    // Probe extension + blocking bridge
    // ------------------------------------------------------------------

    private fun installProbe(rt: GeckoRuntime) {
        runCatching {
            rt.webExtensionController.ensureBuiltIn(PROBE_LOCATION, PROBE_ID).accept(
                { ext ->
                    if (ext != null) {
                        probeExtension = ext
                        runCatching { ext.setMessageDelegate(probeMessageDelegate, PROBE_APP) }
                        tabs.forEach { registerProbeSession(it.session) }
                        log("probe extension installed")
                    }
                },
                { e -> log("probe extension FAILED: ${e?.message}") },
            )
        }.onFailure { log("probe install threw: ${it.message}") }
    }

    private fun registerProbeSession(session: GeckoSession) {
        val ext = probeExtension ?: return
        runCatching {
            session.webExtensionController.setMessageDelegate(ext, probeMessageDelegate, PROBE_APP)
        }
    }

    private val probePortDelegate = object : WebExtension.PortDelegate {
        override fun onPortMessage(message: Any, port: WebExtension.Port) = Unit
        override fun onDisconnect(port: WebExtension.Port) {
            tabs.forEach { it.probePorts.remove(port) }
        }
    }

    private val backgroundPortDelegate = object : WebExtension.PortDelegate {
        override fun onPortMessage(message: Any, port: WebExtension.Port) {
            if (message !is JSONObject) return
            when (message.optString("type")) {
                "rules-request" -> pushRulesUpdate()
                "background-alive" -> probeAlive.value = true
                "blocked" -> noteBlockedReport(message)
                "media-net" -> noteNetMedia(message)
                "cookies-response" -> CookieBridge.onResponse(message)
                else -> Unit
            }
        }

        override fun onDisconnect(port: WebExtension.Port) {
            if (backgroundPort === port) {
                backgroundPort = null
                probeAlive.value = false
            }
        }
    }

    private val probeMessageDelegate = object : WebExtension.MessageDelegate {
        override fun onMessage(
            nativeApp: String,
            message: Any,
            sender: WebExtension.MessageSender,
        ): GeckoResult<Any>? {
            if (message !is JSONObject) return null
            val tab = tabs.firstOrNull { it.session === sender.session }
            return when (message.optString("type")) {
                "zoom-query" -> {
                    val ctx = appContext
                    val host = tab?.let { hostOf(it.url.value) } ?: ""
                    val percent = if (ctx == null) 100 else BrowserStore.effectiveTextZoom(
                        if (host.isBlank()) 0 else BrowserStore.siteZoom(ctx, host),
                        BrowserStore.textZoom(ctx),
                    )
                    GeckoResult.fromValue(
                        JSONObject().put("factor", percent / 100.0) as Any
                    )
                }
                "privacy-query" -> {
                    val ctx = appContext
                    GeckoResult.fromValue(
                        JSONObject().apply {
                            put(
                                "reducedMotion",
                                ctx?.let { BrowserStore.reducedMotionEnabled(it) } ?: false,
                            )
                            put(
                                "forceZoom",
                                ctx?.let { BrowserStore.forceZoomEnabled(it) } ?: false,
                            )
                        } as Any
                    )
                }
                "autoplay-query" -> {
                    val ctx = appContext
                    val mode = ctx?.let { BrowserStore.autoplayMode(it) } ?: "allow"
                    GeckoResult.fromValue(
                        JSONObject().put("muted", BrowserStore.autoplayMuted(mode)) as Any
                    )
                }
                "background-playback-query" -> {
                    val ctx = appContext
                    val queryHost = message.optString("host").lowercase()
                        .ifBlank { tab?.let { hostOf(it.url.value) } ?: "" }
                    val on = ctx != null && tab != null &&
                        backgroundPlaybackApplies(
                            queryHost,
                            BrowserStore.backgroundPlaybackHosts(ctx),
                            tab.isPrivate,
                            BrowserStore.deleteOnExit(ctx),
                        )
                    GeckoResult.fromValue(
                        JSONObject().put("on", on) as Any
                    )
                }
                "video-popup-query" -> {
                    val ctx = appContext
                    val popupHost = message.optString("host").lowercase()
                    // r232: the global toggle gates the button
                    // everywhere; the per-host opt-out still wins
                    // for its site while the global is on.
                    val off = ctx == null ||
                        !BrowserStore.videoPopupGlobalEnabled(ctx) ||
                        (popupHost.isNotBlank() &&
                            BrowserStore.isVideoPopupOff(ctx, popupHost))
                    GeckoResult.fromValue(
                        JSONObject().apply {
                            put("type", "video-popup-off")
                            put("off", off)
                            put("showButton", !off)
                        } as Any
                    )
                }
                "video-popup-tap", "video-popup-longpress" -> {
                    tab?.let {
                        val longPress = message.optString("type") == "video-popup-longpress"
                        val url = message.optString("url")
                        val positionMs = message.optLong("positionMs", 0L)
                        val rate = message.optDouble("rate", 1.0).toFloat()
                        val volume = message.optDouble("volume", 1.0).toFloat()
                        mainHandler.post {
                            onVideoPopupTap?.invoke(
                                it, url, longPress, positionMs, rate, volume,
                            )
                        }
                    }
                    null
                }
                "video-paused" -> {
                    val url = message.optString("url")
                    val positionMs = message.optLong("positionMs", 0L)
                    val rate = message.optDouble("rate", 1.0).toFloat()
                    val volume = message.optDouble("volume", 1.0).toFloat()
                    // Only the frame holding the video answers;
                    // other frames report not-found and the
                    // timeout covers a video no frame holds.
                    if (message.optBoolean("found", false)) {
                        mainHandler.post {
                            pendingVideoPauses.remove(url)?.invoke(positionMs, rate, volume)
                        }
                    }
                    null
                }
                "fullscreen-video" -> {
                    // Background tabs never take over the player.
                    if (tab != null && fieldFocusApplies(activeTabId, tab.id)) {
                        val report = FullscreenVideoReport(
                            token = message.optString("token"),
                            url = message.optString("url"),
                            drm = message.optBoolean("drm", false),
                            positionMs = message.optLong("positionMs", 0L),
                            rate = message.optDouble("rate", 1.0).toFloat(),
                            volume = message.optDouble("volume", 1.0).toFloat(),
                            host = message.optString("host").lowercase(),
                            title = message.optString("title"),
                        )
                        mainHandler.post { onFullscreenVideo?.invoke(tab, report) }
                    }
                    null
                }
                "longpress-media" -> {
                    // r232: media under a transparent overlay at
                    // the long-press point (probe hit-test).
                    val url = message.optString("url")
                    if (tab != null && url.isNotBlank()) {
                        val kind = message.optString("kind", "video")
                        mainHandler.post { onLongPressMedia?.invoke(tab, url, kind) }
                    }
                    null
                }
                "media-probe" -> {
                    val items = message.optJSONArray("items")
                    if (tab != null && items != null) {
                        for (i in 0 until items.length()) {
                            val obj = items.optJSONObject(i) ?: continue
                            noteMedia(
                                tab, obj.optString("url"),
                                kind = obj.optString("kind").takeIf { it.isNotBlank() },
                            )
                        }
                    }
                    null
                }
                "field-focus" -> {
                    // Background-tab focus never opens the keyboard.
                    if (tab != null && fieldFocusApplies(activeTabId, tab.id)) {
                        val kind = message.optString("kind", "text")
                        val state = BrowserFieldState(
                            tabId = tab.id,
                            token = message.optString("token"),
                            kind = kind,
                            // A password value is never reported; the
                            // local masked entry starts empty whatever
                            // a page claims to send.
                            value = if (kind == "password") "" else message.optString("value"),
                        )
                        mainHandler.post { onFieldFocus?.invoke(tab, state) }
                    }
                    null
                }
                "field-value" -> {
                    if (tab != null && fieldFocusApplies(activeTabId, tab.id)) {
                        val token = message.optString("token")
                        val value = message.optString("value")
                        mainHandler.post { onFieldValue?.invoke(tab, token, value) }
                    }
                    null
                }
                "field-blur" -> {
                    if (tab != null) {
                        val token = message.optString("token")
                        mainHandler.post { onFieldBlur?.invoke(tab, token) }
                    }
                    null
                }
                "reader-result" -> {
                    tab?.let { t ->
                        val article = Article(
                            title = message.optString("title"),
                            siteName = message.optString("siteName"),
                            byline = message.optString("byline"),
                            url = t.url.value,
                            contentHtml = message.optString("contentHtml"),
                        ).takeIf { it.contentHtml.isNotBlank() }
                        mainHandler.post { onReaderResult?.invoke(t, article) }
                    }
                    null
                }
                "page-html" -> {
                    tab?.let { t ->
                        mainHandler.post { onPageHtml?.invoke(t, message.optString("html")) }
                    }
                    null
                }
                "cosmetic-query" -> GeckoResult.fromValue(
                    cosmeticReply(message.optString("host")) as Any
                )
                "rules-request" -> GeckoResult.fromValue(rulesUpdateJson() as Any)
                "blocked" -> {
                    noteBlockedReport(message)
                    null
                }
                "media-net" -> {
                    noteNetMedia(message)
                    null
                }
                "background-alive" -> {
                    probeAlive.value = true
                    null
                }
                "cookies-response" -> {
                    CookieBridge.onResponse(message)
                    null
                }
                else -> null
            }
        }

        override fun onConnect(port: WebExtension.Port) {
            val session = port.sender?.session
            if (session == null) {
                port.setDelegate(backgroundPortDelegate)
                backgroundPort = port
                probeAlive.value = true
                pushRulesUpdate()
                return
            }
            port.setDelegate(probePortDelegate)
            val tab = tabs.firstOrNull { it.session === session }
            if (tab != null) {
                if (port !in tab.probePorts) tab.probePorts += port
                pushZoom(tab)
            }
        }
    }

    /**
     * r233: the media-net registry. Range parameters are
     * stripped on entry, so slice fetches of one rendition
     * collapse to one whole-file row. Extension-less media the
     * network observer classified (kind/MIME/size) is kept —
     * that is the save-what's-playing source — while segment
     * noise and embed pages never enter. A repeat sighting
     * enriches the row instead of duplicating it.
     */
    private fun noteMedia(
        tab: GeckoTab,
        rawUrl: String,
        kind: String? = null,
        mime: String? = null,
        contentLength: Long? = null,
    ) {
        val url = stripRangeParams(rawUrl)
        val candidate = SaveCandidate(url, kind, mime, contentLength)
        if (isSegmentNoiseUrl(url) || saveCandidateKind(candidate) == null) return
        val existing = tab.foundMedia.indexOfFirst { it.url == url }
        if (existing >= 0) {
            val old = tab.foundMedia[existing]
            tab.foundMedia[existing] = old.copy(
                kind = old.kind ?: kind,
                mime = old.mime ?: mime,
                contentLength = old.contentLength ?: contentLength,
            )
            return
        }
        if (tab.foundMedia.size >= 50) return
        tab.foundMedia.add(
            0,
            FoundMedia(
                url,
                tab.title.value.takeIf { it.isNotBlank() },
                kind, mime, contentLength,
            ),
        )
    }

    private fun noteNetMedia(message: JSONObject) {
        val url = message.optString("url")
        val pageHost = message.optString("pageHost").lowercase()
        if (url.isBlank() || pageHost.isBlank()) return
        val matches = tabs.filter { hostOf(it.url.value) == pageHost }
        if (matches.size != 1) return
        noteMedia(
            matches[0], url,
            kind = message.optString("kind").takeIf { it.isNotBlank() },
            mime = message.optString("mime").takeIf { it.isNotBlank() },
            contentLength = message.optString("contentLength")
                .toLongOrNull()?.takeIf { it > 0 },
        )
    }

    private fun noteBlockedReport(message: JSONObject) {
        val pageHost = message.optString("pageHost").lowercase()
        val category = message.optInt("category", FilterEngine.CAT_ADS)
        val matches = tabs.filter { hostOf(it.url.value) == pageHost }
        val tab = matches.singleOrNull() ?: return
        FilterLists.noteBlockedFor(
            tab.id, category, hostOf(message.optString("url")), tab.isPrivate,
        )
    }

    private fun cosmeticReply(host: String): JSONObject {
        val ctx = appContext
        val off = ctx != null && BrowserStore.isSiteBlockingOff(ctx, host)
        return JSONObject().apply {
            put("type", "cosmetic")
            put("css", if (off) "" else FilterEngine.cosmeticCss(host))
        }
    }

    /** The rules-update payload the probe background script mirrors:
     *  AutoSpace's compiled FilterEngine state, exported whole. */
    fun rulesUpdateJson(): JSONObject {
        val ctx = appContext
        val config = ctx?.let { FilterLists.blockingConfig(it) }
        val rules = JSONObject().apply {
            put("hosts", JSONArray(FilterEngine.listHosts.toList()))
            put("trackerHosts", JSONArray(FilterEngine.trackerHosts.toList()))
            put("docHosts", JSONArray(FilterEngine.docHosts.toList()))
            put("exceptions", JSONArray(FilterEngine.exceptionHosts.toList()))
            put("neverBlock", JSONArray(FilterEngine.neverBlockHostsSnapshot()))
            put("builtinHosts", JSONArray(FilterEngine.builtinHosts.toList()))
            put(
                "disabledHosts",
                JSONArray(config?.siteBlockingOff?.toList() ?: emptyList<String>()),
            )
            put("blockImagesHosts", JSONArray())
            put("pathKeywords", JSONArray(FilterEngine.pathKeywordsSnapshot()))
            put("scoped", JSONArray().apply {
                for ((host, scoped) in FilterEngine.scopedRules) {
                    for (r in scoped) {
                        put(JSONObject().apply {
                            put("host", host)
                            if (r.pathPrefix != null) put("pathPrefix", r.pathPrefix)
                            if (r.domains != null) put("domains", JSONArray(r.domains.toList()))
                            if (r.notDomains != null) {
                                put("notDomains", JSONArray(r.notDomains.toList()))
                            }
                            put("exception", r.exception)
                            if (r.thirdParty != null) put("thirdParty", r.thirdParty)
                            put("important", r.important)
                            put("category", r.category)
                            put("document", r.document)
                        })
                    }
                }
            })
            put("userNet", JSONArray().apply {
                for (r in FilterEngine.userNetRules) {
                    put(JSONObject().apply {
                        when (r) {
                            is UserBlockRules.NetRule.Host -> {
                                put("kind", "host"); put("value", r.host)
                            }
                            is UserBlockRules.NetRule.Url -> {
                                put("kind", "url"); put("value", r.urlKey)
                            }
                            is UserBlockRules.NetRule.Allow -> {
                                put("kind", "allow"); put("value", r.host)
                            }
                        }
                    })
                }
            })
        }
        return JSONObject().apply {
            put("type", "rules-update")
            put("blockAds", config?.blockAds ?: true)
            put("blockTrackers", config?.blockTrackers ?: true)
            put("refererPolicy", "")
            put("rules", rules)
        }
    }

    /** Posts a cookies-request to the probe background script;
     *  false when no background port is open. */
    fun sendCookieRequest(id: String, url: String): Boolean {
        val port = backgroundPort ?: return false
        return runCatching {
            port.postMessage(JSONObject().apply {
                put("type", "cookies-request")
                put("id", id)
                put("url", url)
            })
            true
        }.getOrDefault(false)
    }

    fun pushRulesUpdate(): Boolean {
        val port = backgroundPort ?: return false
        return runCatching {
            port.postMessage(rulesUpdateJson())
            true
        }.getOrDefault(false)
    }

    /** Re-push rules after lists land or a blocking toggle flips. */
    fun syncBlocking() {
        pushRulesUpdate()
    }

    // ------------------------------------------------------------------
    // Approved extensions (uBlock Origin, Google Search Fixer
    // Refreshed): install from AMO behind a real prompt, list,
    // uninstall. Never auto-approved, never a general store.
    // ------------------------------------------------------------------

    fun refreshExtensionStates(rt: GeckoRuntime? = runtime) {
        val controller = rt?.webExtensionController ?: return
        runCatching {
            controller.list().accept(
                { installed ->
                    fun stateFor(id: String): String {
                        val existing = installed?.firstOrNull { it.id == id }
                        return if (existing != null) {
                            "installed ${existing.metaData?.version ?: ""}".trim()
                        } else {
                            "not installed"
                        }
                    }
                    uBlockState.value = stateFor(UBLOCK_ID)
                    searchFixerState.value = stateFor(SEARCH_FIXER_ID)
                },
                { },
            )
        }
    }

    fun refreshUBlockState(rt: GeckoRuntime? = runtime) = refreshExtensionStates(rt)

    private fun installApproved(
        context: Context,
        displayName: String,
        amoUrl: String,
        state: androidx.compose.runtime.MutableState<String>,
    ) {
        val rt = ensureRuntime(context)
        val controller = rt.webExtensionController
        var declined = false
        controller.promptDelegate = object : WebExtensionController.PromptDelegate {
            override fun onInstallPromptRequest(
                extension: WebExtension,
                permissions: Array<String>,
                origins: Array<String>,
                dataCollectionPermissions: Array<String>,
            ): GeckoResult<WebExtension.PermissionPromptResponse> {
                val result = GeckoResult<WebExtension.PermissionPromptResponse>()
                extensionAsk.value = ExtensionAsk(
                    displayName, permissions.toList(),
                ) { allow ->
                    extensionAsk.value = null
                    if (!allow) declined = true
                    result.complete(
                        WebExtension.PermissionPromptResponse(allow, allow, allow)
                    )
                }
                return result
            }

            override fun onUpdatePrompt(
                extension: WebExtension,
                newPermissions: Array<String>,
                newOrigins: Array<String>,
                newDataCollectionPermissions: Array<String>,
            ): GeckoResult<AllowOrDeny> = GeckoResult.fromValue(AllowOrDeny.ALLOW)

            override fun onOptionalPrompt(
                extension: WebExtension,
                permissions: Array<String>,
                origins: Array<String>,
                dataCollectionPermissions: Array<String>,
            ): GeckoResult<AllowOrDeny> = GeckoResult.fromValue(AllowOrDeny.ALLOW)
        }
        state.value = "installing…"
        runCatching {
            controller.install(
                amoUrl,
                WebExtensionController.INSTALLATION_METHOD_MANAGER,
            ).accept(
                { ext ->
                    state.value =
                        "installed ${ext?.metaData?.version ?: ""}".trim()
                    log("$displayName installed")
                },
                { e ->
                    state.value = if (declined) "declined" else "failed: ${e?.message}"
                    log("$displayName install failed: ${e?.message}")
                },
            )
        }.onFailure {
            state.value = "failed: ${it.message}"
        }
    }

    private fun uninstallApproved(
        context: Context,
        displayName: String,
        id: String,
        state: androidx.compose.runtime.MutableState<String>,
    ) {
        val rt = ensureRuntime(context)
        val controller = rt.webExtensionController
        runCatching {
            controller.list().accept(
                { installed ->
                    val existing = installed?.firstOrNull { it.id == id }
                    if (existing == null) {
                        state.value = "not installed"
                    } else {
                        controller.uninstall(existing).accept(
                            {
                                state.value = "not installed"
                                log("$displayName uninstalled")
                            },
                            { e -> log("$displayName uninstall failed: ${e?.message}") },
                        )
                    }
                },
                { },
            )
        }
    }

    fun installUBlock(context: Context) =
        installApproved(context, "uBlock Origin", UBLOCK_AMO_URL, uBlockState)

    fun uninstallUBlock(context: Context) =
        uninstallApproved(context, "uBlock Origin", UBLOCK_ID, uBlockState)

    fun installSearchFixer(context: Context) = installApproved(
        context, "Google Search Fixer Refreshed", SEARCH_FIXER_AMO_URL, searchFixerState,
    )

    fun uninstallSearchFixer(context: Context) = uninstallApproved(
        context, "Google Search Fixer Refreshed", SEARCH_FIXER_ID, searchFixerState,
    )

    // ------------------------------------------------------------------
    // Data clearing (Gecko storage, replacing the WebView sweep)
    // ------------------------------------------------------------------

    fun clearData(selection: ClearSelection) {
        val rt = runtime
        val ctx = appContext
        if (selection.history && ctx != null) BrowserStore.clearHistory(ctx)
        if (rt != null) {
            var flags = 0L
            if (selection.cookies) flags = flags or StorageController.ClearFlags.COOKIES
            if (selection.cache) flags = flags or StorageController.ClearFlags.ALL_CACHES
            if (selection.siteData) {
                flags = flags or StorageController.ClearFlags.DOM_STORAGES or
                    StorageController.ClearFlags.SITE_DATA
            }
            if (flags != 0L) runCatching { rt.storageController.clearData(flags) }
        }
        if (selection.tabs) closeAllTabs()
    }

    fun clearDataForHost(host: String) {
        val rt = runtime ?: return
        runCatching {
            rt.storageController.clearDataFromHost(
                host,
                StorageController.ClearFlags.ALL,
            )
        }
    }
}

/** Cookie bridge for downloads: the probe background script answers
 *  cookies-request with name/value pairs for a URL. Values flow
 *  straight into the download identity and are never logged. */
object CookieBridge {
    private val pending = mutableMapOf<String, (String?) -> Unit>()
    private var counter = 0

    fun request(url: String, onResult: (String?) -> Unit) {
        // The background port lives in GeckoBrowser; route through
        // its rules port by posting the request there. When no port
        // is open the download proceeds without cookies.
        val id = "c${++counter}"
        pending[id] = onResult
        val sent = GeckoBrowser.sendCookieRequest(id, url)
        if (!sent) {
            pending.remove(id)
            onResult(null)
        } else {
            Handler(Looper.getMainLooper()).postDelayed({
                pending.remove(id)?.invoke(null)
            }, 3000)
        }
    }

    fun onResponse(message: JSONObject) {
        val id = message.optString("id")
        val callback = pending.remove(id) ?: return
        val cookies = message.optJSONArray("cookies")
        if (cookies == null || cookies.length() == 0) {
            callback(null)
            return
        }
        val header = (0 until cookies.length()).mapNotNull { i ->
            val obj = cookies.optJSONObject(i) ?: return@mapNotNull null
            val name = obj.optString("name")
            if (name.isBlank()) null else "$name=${obj.optString("value")}"
        }.joinToString("; ")
        callback(header.takeIf { it.isNotBlank() })
    }
}
