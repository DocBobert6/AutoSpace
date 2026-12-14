package app.autospace.car

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tab
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.autospace.car.theme.GsButton
import app.autospace.car.theme.GsSheetSurface
import app.autospace.car.theme.GsTone
import java.util.Locale

/**
 * r232: browser settings as category pages — a category menu
 * (name, one-line description, current-value summary), each
 * category its own page, Back walks page to menu to exit. Order:
 * This site, Privacy & blocking, Page & display, Downloads,
 * Search, Library, Browser. No setting is lost and none appears
 * on two pages (BROWSER_SETTINGS_INVENTORY pins the assignment);
 * stored keys, defaults, and behavior are unchanged for every
 * setting that existed before. The uBlock Origin row lives in
 * Privacy & blocking now — the pinned overlay hack is deleted.
 * The fullscreen-takeover pair (global default on, per-site
 * opt-out) and the video pop-up pair live together on Page &
 * display, exactly one page. No settings search, no favorites.
 */

/** Back claim for the open settings sheet, read by WebApp's interceptor. */
internal object BrowserSettingsBack {
    var action: (() -> Boolean)? = null
}

internal class BrowserSettingsActions(
    val onBarBottom: (Boolean) -> Unit,
    val onOpenLists: (ListsSection) -> Unit,
    val onOpenTabs: () -> Unit,
    val onClose: () -> Unit,
    val onCloseBrowser: () -> Unit,
    val onOpenClearData: () -> Unit,
    val onOpenBlocked: () -> Unit,
    val onEditSearchEngine: () -> Unit,
    val onEditBlockRules: () -> Unit,
    val onToggleDesktop: () -> Unit,
    val onImportBookmarks: () -> Unit,
    val onExportBookmarks: () -> Unit,
    val onNotice: (String) -> Unit,
    val onRefresh: () -> Unit,
)

private class SettingsEnv(
    val context: Context,
    val tab: GeckoBrowser.GeckoTab,
    val host: String,
    val isStartPage: Boolean,
    val barBottom: Boolean,
    val actions: BrowserSettingsActions,
) {
    val hasSite: Boolean get() = host.isNotBlank() && !isStartPage
    fun refresh() = actions.onRefresh()
}

@Composable
internal fun BrowserSettingsPages(
    tab: GeckoBrowser.GeckoTab,
    host: String,
    isStartPage: Boolean,
    barBottom: Boolean,
    actions: BrowserSettingsActions,
    refreshTick: Int,
) {
    // Reading the tick subscribes this sheet to store writes the
    // shell already tracks; every row below reads the store fresh.
    @Suppress("UNUSED_EXPRESSION") refreshTick
    val context = LocalContext.current
    var page by remember { mutableStateOf<BrowserSettingsCategory?>(null) }
    var customFilterEdit by remember { mutableStateOf(false) }
    DisposableEffect(page) {
        BrowserSettingsBack.action = {
            if (page != null) {
                page = null
            } else {
                actions.onClose()
            }
            true
        }
        onDispose { BrowserSettingsBack.action = null }
    }
    val env = SettingsEnv(context, tab, host, isStartPage, barBottom, actions)
    BrowserSheet(
        title = page?.title ?: "Browser settings",
        onClose = actions.onClose,
        onBack = if (page != null) ({ page = null }) else null,
    ) {
        when (page) {
            null -> SettingsCategoryMenu(env) { page = it }
            BrowserSettingsCategory.THIS_SITE -> ThisSitePage(env)
            BrowserSettingsCategory.PRIVACY -> PrivacyPage(env) { customFilterEdit = true }
            BrowserSettingsCategory.PAGE -> PageDisplayPage(env)
            BrowserSettingsCategory.DOWNLOADS -> DownloadsPage(env)
            BrowserSettingsCategory.SEARCH -> SearchPage(env)
            BrowserSettingsCategory.LIBRARY -> LibraryPage(env)
            BrowserSettingsCategory.BROWSER -> BrowserPage(env)
        }
    }
    if (customFilterEdit) {
        CustomFilterListEditSheet(
            onClose = { customFilterEdit = false },
            onSaved = { actions.onRefresh() },
        )
    }
}

@Composable
private fun SettingsCategoryMenu(
    env: SettingsEnv,
    onOpen: (BrowserSettingsCategory) -> Unit,
) {
    val context = env.context
    val summaries = mapOf(
        BrowserSettingsCategory.THIS_SITE to
            if (env.hasSite) env.host else "No site open",
        BrowserSettingsCategory.PRIVACY to
            "ETP ${etpLevelLabel(BrowserStore.etpLevel(context))} · " +
            "ads ${if (BrowserStore.blockAds(context)) "blocked" else "allowed"} · " +
            "trackers ${if (BrowserStore.blockTrackers(context)) "blocked" else "allowed"}",
        BrowserSettingsCategory.PAGE to
            "Bar ${if (env.barBottom) "bottom" else "top"} · text ${BrowserStore.textZoom(context)}%",
        BrowserSettingsCategory.DOWNLOADS to
            listOf(
                if (BrowserStore.segmentedDownloadsEnabled(context)) "Segmented" else "Single stream",
                if (BrowserStore.wifiOnlyDownloadsEnabled(context)) "Wi-Fi only" else "Any network",
            ).joinToString(" · "),
        BrowserSettingsCategory.SEARCH to
            if (SearchTemplate.isValid(BrowserSearch.customTemplate(context))) {
                "Custom engine"
            } else {
                BrowserSearch.DEFAULT_NAME
            },
        BrowserSettingsCategory.LIBRARY to
            "${BrowserStore.bookmarks(context).size} bookmarks · " +
            "${BrowserStore.history(context).size} in history",
        BrowserSettingsCategory.BROWSER to
            "${GeckoBrowser.tabs.size} tab${if (GeckoBrowser.tabs.size == 1) "" else "s"} open",
    )
    val icons = mapOf(
        BrowserSettingsCategory.THIS_SITE to Icons.Filled.Public,
        BrowserSettingsCategory.PRIVACY to Icons.Filled.Shield,
        BrowserSettingsCategory.PAGE to Icons.Filled.Visibility,
        BrowserSettingsCategory.DOWNLOADS to Icons.Filled.Download,
        BrowserSettingsCategory.SEARCH to Icons.Filled.Search,
        BrowserSettingsCategory.LIBRARY to Icons.Filled.LibraryBooks,
        BrowserSettingsCategory.BROWSER to Icons.Filled.Settings,
    )
    BrowserSettingsCategory.entries.forEach { category ->
        BrowserRow(
            title = category.title,
            description = category.description,
            icon = icons[category],
            value = summaries[category],
            chevron = true,
            onClick = { onOpen(category) },
        )
    }
}

@Composable
private fun ThisSitePage(env: SettingsEnv) {
    val context = env.context
    val host = env.host
    if (!env.hasSite) {
        BrowserEmptyNote(
            "No site is open. Open a page and this page holds its " +
                "blocking, cookie, popup, zoom, and desktop settings.",
        )
        return
    }
    val isPrivate = env.tab.isPrivate
    BrowserSectionHeader(host, detail = if (isPrivate) "PRIVATE" else null)
    if (isPrivate) {
        BrowserEmptyNote(
            "Private tab: per-site exceptions are not stored here, " +
                "so nothing outlives the private session.",
        )
    } else {
        BrowserToggleRow(
            title = "Blocking for this site",
            description = "Ads and trackers are blocked on $host",
            icon = Icons.Filled.Block,
            checked = !BrowserStore.isSiteBlockingOff(context, host),
        ) { on ->
            BrowserStore.setSiteBlockingOff(context, host, !on)
            GeckoBrowser.syncBlocking()
            env.refresh()
        }
        BrowserToggleRow(
            title = "Allow third-party cookies for this site",
            description = "Fixes embedded logins that need one",
            icon = Icons.Filled.Lock,
            checked = BrowserStore.isSiteCookieExcepted(context, host),
        ) { on ->
            BrowserStore.setSiteCookieException(context, host, on)
            env.refresh()
        }
    }
    BrowserChipRow(
        title = "Popups for this site",
        options = listOf(
            "strict" to "Strict default",
            "allow" to "Allow",
            "block" to "Block always",
        ),
        selected = when (BrowserStore.popupSetting(context, host)) {
            BrowserStore.PopupSetting.ALLOW -> "allow"
            BrowserStore.PopupSetting.BLOCK -> "block"
            BrowserStore.PopupSetting.STRICT -> "strict"
        },
    ) { value ->
        BrowserStore.setPopupSetting(
            context, host,
            when (value) {
                "allow" -> BrowserStore.PopupSetting.ALLOW
                "block" -> BrowserStore.PopupSetting.BLOCK
                else -> BrowserStore.PopupSetting.STRICT
            },
        )
        env.refresh()
    }
    val siteZoom = BrowserStore.siteZoom(context, host)
    BrowserStepperRow(
        title = "Zoom for this site",
        description = "Text size for $host only, 50% to 200%",
        valueLabel = if (siteZoom <= 0) "Default" else "$siteZoom%",
        onMinus = {
            BrowserStore.setSiteZoom(
                context, host, BrowserStore.siteZoomStepDown(siteZoom),
            )
            GeckoBrowser.pushZoom(env.tab)
            env.refresh()
        },
        onPlus = {
            BrowserStore.setSiteZoom(
                context, host, BrowserStore.siteZoomStepUp(siteZoom),
            )
            GeckoBrowser.pushZoom(env.tab)
            env.refresh()
        },
    )
    if (siteZoom > 0) {
        BrowserRow(
            title = "Reset site zoom",
            description = "Back to the global text size",
            onClick = {
                BrowserStore.setSiteZoom(context, host, 0)
                GeckoBrowser.pushZoom(env.tab)
                env.refresh()
            },
        )
    }
    BrowserToggleRow(
        title = "Desktop site",
        description = "Ask $host for its desktop page",
        icon = Icons.Filled.DesktopWindows,
        checked = env.tab.desktopMode.value,
    ) { env.actions.onToggleDesktop() }
    if (!isPrivate && BrowserStore.isStayHereHost(context, host)) {
        BrowserToggleRow(
            title = "Stay here for external links",
            description = "Links to other apps no longer ask from $host",
            icon = Icons.Filled.OpenInNew,
            checked = true,
        ) { on ->
            BrowserStore.setStayHereHost(context, host, on)
            env.refresh()
        }
    }
    if (!isPrivate) {
        BrowserToggleRow(
            title = "Keep playing in the background",
            description = "Audio from $host continues when you leave " +
                "the browser or switch tabs",
            icon = Icons.Filled.PlayArrow,
            checked = BrowserStore.isBackgroundPlaybackHost(context, host),
        ) { on ->
            BrowserStore.setBackgroundPlaybackHost(context, host, on)
            GeckoBrowser.pushBackgroundPlayback()
            env.refresh()
        }
    }
    BrowserRow(
        title = "Open on phone",
        description = "Share this address to the phone browser",
        icon = Icons.Filled.PhoneAndroid,
        chevron = true,
        onClick = {
            runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse(env.tab.url.value))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }.onFailure { env.actions.onNotice("No app can open that link") }
            env.actions.onClose()
        },
    )
    val canOpenInApp = remember(env.tab.url.value) {
        runCatching {
            context.packageManager.queryIntentActivities(
                Intent(Intent.ACTION_VIEW, Uri.parse(env.tab.url.value)), 0,
            ).size > 1
        }.getOrDefault(false)
    }
    if (canOpenInApp) {
        BrowserRow(
            title = "Open in app",
            description = "Open this page in an app on the phone",
            icon = Icons.Filled.OpenInNew,
            chevron = true,
            onClick = {
                runCatching {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse(env.tab.url.value))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }.onFailure { env.actions.onNotice("No app can open that link") }
                env.actions.onClose()
            },
        )
    }
}

@Composable
private fun ExtensionRow(
    name: String,
    description: String,
    state: String,
    onInstall: () -> Unit,
    onRemove: () -> Unit,
) {
    BrowserRow(
        title = name,
        description = description,
        icon = Icons.Filled.Extension,
        value = state,
        onClick = {},
        trailing = {
            if (state.startsWith("installed")) {
                GsButton(onClick = onRemove, tone = GsTone.Neutral) {
                    Text("Remove")
                }
            } else {
                GsButton(onClick = onInstall, tone = GsTone.Primary) {
                    Text("Install")
                }
            }
        },
    )
}

@Composable
private fun PrivacyPage(env: SettingsEnv, onEditCustomFilter: () -> Unit) {
    val context = env.context
    BrowserChipRow(
        title = "Enhanced Tracking Protection",
        options = listOf(
            "strict" to "Strict",
            "basic" to "Basic",
            "off" to "Off",
        ),
        selected = BrowserStore.etpLevel(context),
    ) { value ->
        BrowserStore.setEtpLevel(context, value)
        GeckoBrowser.applyEtpLevel(context)
        env.refresh()
    }
    BrowserEmptyNote("Strict is the default. A change applies at once and reloads the page.")
    BrowserToggleRow(
        title = "Block ads",
        description = "EasyList, AdGuard, uBlock, and hosts lists",
        icon = Icons.Filled.Block,
        checked = BrowserStore.blockAds(context),
    ) { on ->
        BrowserStore.setBlockAds(context, on)
        GeckoBrowser.syncBlocking()
        env.refresh()
    }
    BrowserToggleRow(
        title = "Block trackers",
        description = "EasyPrivacy and AdGuard Tracking Protection",
        icon = Icons.Filled.Shield,
        checked = BrowserStore.blockTrackers(context),
    ) { on ->
        BrowserStore.setBlockTrackers(context, on)
        GeckoBrowser.syncBlocking()
        env.refresh()
    }
    BrowserSectionHeader("Extensions")
    ExtensionRow(
        name = "uBlock Origin",
        description = "Blocks ads and trackers, on-device",
        state = GeckoBrowser.uBlockState.value,
        onInstall = { GeckoBrowser.installUBlock(context) },
        onRemove = { GeckoBrowser.uninstallUBlock(context) },
    )
    ExtensionRow(
        name = "Google Search Fixer Refreshed",
        description = "Shows Google Search the Chrome experience",
        state = GeckoBrowser.searchFixerState.value,
        onInstall = { GeckoBrowser.installSearchFixer(context) },
        onRemove = { GeckoBrowser.uninstallSearchFixer(context) },
    )
    BrowserEmptyNote("Install always asks first, with the permissions shown. Nothing installs itself.")

    val filterUpdating by FilterLists.updating.collectAsState()
    val filterRuleCount by FilterLists.ruleCount.collectAsState()
    val filterUpdatedAt by FilterLists.updatedAt.collectAsState()
    val filterBlocked by FilterLists.blockedCount.collectAsState()
    val perTab by FilterLists.blockedPerTabCategories.collectAsState()
    val blockedForTab = perTab[env.tab.id] ?: listOf(0L, 0L, 0L)
    BrowserSectionHeader(
        "Filter lists",
        detail = if (filterRuleCount > 0) "$filterRuleCount RULES" else null,
    )
    BrowserRow(
        title = "Filter lists",
        description = when {
            filterUpdating -> "Updating filter lists…"
            filterRuleCount > 0 -> {
                val whenText = if (filterUpdatedAt > 0) {
                    java.text.DateFormat.getDateInstance()
                        .format(java.util.Date(filterUpdatedAt))
                } else {
                    "—"
                }
                "$filterRuleCount rules · updated $whenText"
            }
            else -> "Lists not downloaded yet (built-in rules active)"
        },
        value = if (filterUpdating) "Updating" else "Update now",
        chevron = true,
        enabled = !filterUpdating,
        onClick = { FilterLists.refreshAsync(context) },
    )
    val customUrl = BrowserStore.customFilterListUrl(context)
    BrowserRow(
        title = "Custom filter list",
        description = if (customUrl.isBlank()) {
            "Add your own list by https address"
        } else {
            customUrl
        },
        value = if (customUrl.isBlank()) "Add" else "Edit",
        chevron = true,
        onClick = onEditCustomFilter,
    )
    BrowserRow(
        title = "Blocked",
        description = "This tab: ${blockedForTab.sum()} · session: $filterBlocked",
        value = "${blockedForTab.getOrElse(0) { 0 }} ads · " +
            "${blockedForTab.getOrElse(1) { 0 }} trackers · " +
            "${blockedForTab.getOrElse(2) { 0 }} other",
        chevron = true,
        onClick = env.actions.onOpenBlocked,
    )
    BrowserRow(
        title = "My rules",
        description = "Your own blocking rules, one host per line",
        value = "Edit",
        chevron = true,
        onClick = env.actions.onEditBlockRules,
    )
    BrowserToggleRow(
        title = "Strict popup blocking",
        description = "Popups are captured and offered, never opened silently",
        checked = BrowserStore.popupStrict(context),
    ) { on ->
        BrowserStore.setPopupStrict(context, on)
        env.refresh()
    }
    BrowserToggleRow(
        title = "De-AMP links",
        description = "AMP links open the normal page instead",
        checked = BrowserStore.deAmpEnabled(context),
    ) { on ->
        BrowserStore.setDeAmpEnabled(context, on)
        env.refresh()
    }
    BrowserToggleRow(
        title = "Send Global Privacy Control",
        description = "Tells sites not to sell or share your data (Sec-GPC: 1)",
        checked = BrowserStore.gpcEnabled(context),
    ) { on ->
        BrowserStore.setGpcEnabled(context, on)
        GeckoBrowser.applyPrivacySettings(context)
        env.refresh()
    }
    BrowserSectionHeader("Cookies & site data")
    BrowserToggleRow(
        title = "Accept cookies",
        description = "Off signs you out and breaks some pages",
        checked = BrowserStore.acceptCookies(context),
    ) { on ->
        BrowserStore.setAcceptCookies(context, on)
        GeckoBrowser.applyPrivacySettings(context)
        env.refresh()
    }
    BrowserToggleRow(
        title = "Block third-party cookies",
        description = "Cookies only from the site you are on",
        checked = BrowserStore.blockThirdPartyCookies(context),
    ) { on ->
        BrowserStore.setBlockThirdPartyCookies(context, on)
        GeckoBrowser.applyPrivacySettings(context)
        env.refresh()
    }
    BrowserToggleRow(
        title = "Session-only cookies",
        description = "Cookies are deleted when you leave the browser",
        checked = BrowserStore.sessionOnlyCookies(context),
    ) { on ->
        BrowserStore.setSessionOnlyCookies(context, on)
        env.refresh()
    }
    BrowserToggleRow(
        title = "DOM storage",
        description = "Sites can save data in the browser",
        checked = BrowserStore.domStorageEnabled(context),
    ) { on ->
        BrowserStore.setDomStorageEnabled(context, on)
        env.refresh()
    }
    BrowserToggleRow(
        title = "HTTPS-only mode",
        description = "Plain-http pages warn before they load",
        icon = Icons.Filled.Lock,
        checked = BrowserStore.httpsOnly(context),
    ) { on ->
        BrowserStore.setHttpsOnly(context, on)
        env.refresh()
    }
    var httpsExceptions by remember {
        mutableStateOf(
            BrowserStore.parseHttpsExceptions(
                BrowserStore.httpsExceptionsRaw(context),
            ).sorted(),
        )
    }
    BrowserSectionHeader("Sites allowed over plain http")
    if (httpsExceptions.isEmpty()) {
        BrowserEmptyNote("No sites allowed yet.")
    } else {
        httpsExceptions.forEach { exceptionHost ->
            BrowserRow(
                title = exceptionHost,
                description = "Allowed over plain http",
                onClick = {},
                trailing = {
                    GsButton(
                        onClick = {
                            BrowserStore.setHttpsException(context, exceptionHost, false)
                            httpsExceptions = BrowserStore.parseHttpsExceptions(
                                BrowserStore.httpsExceptionsRaw(context),
                            ).sorted()
                        },
                        tone = GsTone.Neutral,
                    ) { Text("Remove") }
                },
            )
        }
    }
    BrowserToggleRow(
        title = "Delete browsing data on exit",
        description = "History, cookies, cache, site data, and tabs",
        icon = Icons.Filled.Delete,
        checked = BrowserStore.deleteOnExit(context),
    ) { on ->
        BrowserStore.setDeleteOnExit(context, on)
        env.refresh()
    }
    BrowserRow(
        title = "Clear browsing data",
        description = "Choose what to clear now; bookmarks are kept",
        icon = Icons.Filled.Delete,
        chevron = true,
        onClick = env.actions.onOpenClearData,
    )
    SiteStorageManagerSection(
        currentHost = if (env.hasSite) env.host else "",
        onNotice = env.actions.onNotice,
        onRefresh = { env.refresh() },
    )
}

@Composable
private fun PageDisplayPage(env: SettingsEnv) {
    val context = env.context
    BrowserChipRow(
        title = "Address bar",
        options = listOf("top" to "At the top", "bottom" to "At the bottom"),
        selected = if (env.barBottom) "bottom" else "top",
    ) { value -> env.actions.onBarBottom(value == "bottom") }
    BrowserEmptyNote("At the bottom, the bar sits above the keyboard while typing.")
    val textZoom = BrowserStore.textZoom(context)
    BrowserStepperRow(
        title = "Text size",
        description = "Page text on every tab, 50% to 200%",
        valueLabel = "$textZoom%",
        minusLabel = "A−",
        plusLabel = "A+",
        onMinus = {
            BrowserStore.setTextZoom(context, textZoom - 25)
            GeckoBrowser.pushZoom(env.tab)
            env.refresh()
        },
        onPlus = {
            BrowserStore.setTextZoom(context, textZoom + 25)
            GeckoBrowser.pushZoom(env.tab)
            env.refresh()
        },
    )
    BrowserToggleRow(
        title = "Force zoom",
        description = "Pinch-zoom works even when a site locks it",
        checked = BrowserStore.forceZoomEnabled(context),
    ) { on ->
        BrowserStore.setForceZoomEnabled(context, on)
        GeckoBrowser.applyForceZoom(context)
        env.refresh()
    }
    BrowserToggleRow(
        title = "Reduced motion",
        description = "Pages still their animations and transitions",
        checked = BrowserStore.reducedMotionEnabled(context),
    ) { on ->
        BrowserStore.setReducedMotionEnabled(context, on)
        GeckoBrowser.applyReducedMotion(context)
        env.refresh()
    }
    BrowserChipRow(
        title = "Autoplay",
        options = listOf(
            "allow" to "Allowed",
            "muted" to "Muted only",
            "block" to "Blocked",
        ),
        selected = BrowserStore.autoplayMode(context),
    ) { value ->
        BrowserStore.setAutoplayMode(context, value)
        env.refresh()
    }
    BrowserToggleRow(
        title = "Open links in a new tab",
        description = "Tapped links leave the page you are on open",
        checked = BrowserStore.openLinksInNewTab(context),
    ) { on ->
        BrowserStore.setOpenLinksInNewTab(context, on)
        env.refresh()
    }
    BrowserSectionHeader("Video")
    BrowserToggleRow(
        title = "Video pop-up button",
        description = "A button on playing page video opens the player",
        icon = Icons.Filled.PlayArrow,
        checked = BrowserStore.videoPopupGlobalEnabled(context),
    ) { on ->
        BrowserStore.setVideoPopupGlobalEnabled(context, on)
        env.refresh()
    }
    if (env.hasSite && !env.tab.isPrivate) {
        BrowserToggleRow(
            title = "Video pop-up on this site",
            description = "Show the button on ${env.host}",
            checked = !BrowserStore.isVideoPopupOff(context, env.host),
        ) { on ->
            BrowserStore.setVideoPopupOff(context, env.host, !on)
            env.refresh()
        }
    }
    BrowserToggleRow(
        title = "Fullscreen video in AutoSpace player",
        description = "Direct-address fullscreen video opens in the player",
        icon = Icons.Filled.PlayArrow,
        checked = BrowserStore.fullscreenTakeover(context),
    ) { on ->
        BrowserStore.setFullscreenTakeover(context, on)
        env.refresh()
    }
    if (env.hasSite && !env.tab.isPrivate) {
        BrowserToggleRow(
            title = "Fullscreen takeover for this site",
            description = "Off keeps ${env.host} fullscreen video in the page",
            checked = !BrowserStore.isFullscreenTakeoverOff(context, env.host),
        ) { on ->
            BrowserStore.setFullscreenTakeoverOff(context, env.host, !on)
            env.refresh()
        }
    }
    BackgroundPlaybackSection(onRefresh = { env.refresh() })
    BrowserSectionHeader("Reader display")
    BrowserChipRow(
        title = null,
        options = listOf(
            "white" to "White",
            "sepia" to "Sepia",
            "gray" to "Gray",
            "night" to "Night",
        ),
        selected = readerThemeKey(BrowserStore.readerTheme(context)),
    ) { value ->
        BrowserStore.setReaderTheme(context, value)
        env.refresh()
    }
    BrowserChipRow(
        title = null,
        options = listOf(
            "opensans" to "Open Sans",
            "roboto" to "Roboto",
            "inter" to "Inter",
        ),
        selected = BrowserStore.readerFont(context),
    ) { value ->
        BrowserStore.setReaderFont(context, value)
        env.refresh()
    }
    val readerSize = BrowserStore.readerFontSizePx(context)
    BrowserStepperRow(
        title = "Reader text size",
        valueLabel = "$readerSize",
        minusLabel = "A−",
        plusLabel = "A+",
        onMinus = {
            BrowserStore.setReaderFontSizePx(context, readerSize - 1)
            env.refresh()
        },
        onPlus = {
            BrowserStore.setReaderFontSizePx(context, readerSize + 1)
            env.refresh()
        },
    )
    val lineMult = BrowserStore.readerLineMult(context)
    BrowserStepperRow(
        title = "Reader line spacing",
        valueLabel = "%.1f".format(Locale.US, lineMult),
        onMinus = {
            BrowserStore.setReaderLineMult(context, lineMult - 0.1f)
            env.refresh()
        },
        onPlus = {
            BrowserStore.setReaderLineMult(context, lineMult + 0.1f)
            env.refresh()
        },
    )
}

@Composable
private fun DownloadsPage(env: SettingsEnv) {
    val context = env.context
    BrowserToggleRow(
        title = "Segmented downloads",
        description = "Media downloads in pieces and resumes cleanly",
        icon = Icons.Filled.Download,
        checked = BrowserStore.segmentedDownloadsEnabled(context),
    ) { on ->
        BrowserStore.setSegmentedDownloads(context, on)
        env.refresh()
    }
    BrowserToggleRow(
        title = "Wi-Fi only downloads",
        description = "New downloads wait for Wi-Fi",
        icon = Icons.Filled.Wifi,
        checked = BrowserStore.wifiOnlyDownloadsEnabled(context),
    ) { on ->
        BrowserStore.setWifiOnlyDownloads(context, on)
        env.refresh()
    }
    BrowserRow(
        title = "Downloads list",
        description = "Finished, running, and failed downloads",
        icon = Icons.Filled.Download,
        chevron = true,
        onClick = { env.actions.onOpenLists(ListsSection.DOWNLOADS) },
    )
}

@Composable
private fun SearchPage(env: SettingsEnv) {
    val context = env.context
    val custom = BrowserSearch.customTemplate(context)
    val isCustom = SearchTemplate.isValid(custom)
    BrowserRow(
        title = BrowserSearch.DEFAULT_NAME,
        description = "The default search engine",
        icon = Icons.Filled.Search,
        checked = !isCustom,
        showCheck = true,
        onClick = {
            BrowserSearch.clearCustomTemplate(context)
            env.refresh()
        },
    )
    BrowserRow(
        title = if (isCustom) "Custom" else "Custom search engine",
        description = if (custom.isBlank()) {
            "An https address with %s for the search terms"
        } else {
            custom
        },
        icon = Icons.Filled.Tune,
        checked = isCustom,
        showCheck = true,
        value = "Edit",
        chevron = true,
        onClick = env.actions.onEditSearchEngine,
    )
    BrowserEmptyNote(
        "The engine drives the address bar and start page search. " +
            "Voice search always uses No-AI DuckDuckGo.",
    )
}

@Composable
private fun LibraryPage(env: SettingsEnv) {
    val context = env.context
    BrowserRow(
        title = "History",
        description = "Pages you have visited",
        icon = Icons.Filled.History,
        value = "${BrowserStore.history(context).size}",
        chevron = true,
        onClick = { env.actions.onOpenLists(ListsSection.HISTORY) },
    )
    BrowserRow(
        title = "Bookmarks",
        description = "Pages you saved",
        icon = Icons.Filled.Bookmark,
        value = "${BrowserStore.bookmarks(context).size}",
        chevron = true,
        onClick = { env.actions.onOpenLists(ListsSection.BOOKMARKS) },
    )
    BrowserRow(
        title = "Offline library",
        description = "Downloaded video and audio",
        icon = Icons.Filled.PlayArrow,
        chevron = true,
        onClick = { env.actions.onOpenLists(ListsSection.LIBRARY) },
    )
    BrowserRow(
        title = "Newsstand",
        description = "Articles saved from the reader",
        icon = Icons.Filled.Newspaper,
        value = "${BrowserStore.newsstand(context).size}",
        chevron = true,
        onClick = { env.actions.onOpenLists(ListsSection.NEWSSTAND) },
    )
    BrowserSectionHeader("Bookmarks file")
    BrowserRow(
        title = "Import bookmarks",
        description = "Merge a bookmarks HTML file; duplicates are skipped",
        icon = Icons.Filled.Download,
        chevron = true,
        onClick = env.actions.onImportBookmarks,
    )
    BrowserRow(
        title = "Export bookmarks",
        description = "Save bookmarks as an HTML file any browser reads",
        icon = Icons.Filled.ContentCopy,
        chevron = true,
        onClick = env.actions.onExportBookmarks,
    )
}

@Composable
private fun BrowserPage(env: SettingsEnv) {
    BrowserRow(
        title = "Tabs",
        description = "Switch, close, or open a tab",
        icon = Icons.Filled.Tab,
        value = "${GeckoBrowser.tabs.size} open",
        chevron = true,
        onClick = env.actions.onOpenTabs,
    )
    BrowserRow(
        title = "Close browser",
        description = "Leave the browser, close its tabs, and stop background playback",
        icon = Icons.Filled.Close,
        chevron = true,
        onClick = env.actions.onCloseBrowser,
    )
    BrowserSectionHeader("About")
    BrowserRow(
        title = "Engine",
        description = "Firefox Gecko engine; pages render as authored",
        icon = Icons.Filled.Public,
        value = "GeckoView 160",
        onClick = {},
    )
    BrowserRow(
        title = "Reader",
        description = "Read this article lives in the browser menu",
        icon = Icons.Filled.MenuBook,
        onClick = {},
    )
}

@Composable
private fun CustomFilterListEditSheet(onClose: () -> Unit, onSaved: () -> Unit) {
    val context = LocalContext.current
    var url by remember { mutableStateOf(BrowserStore.customFilterListUrl(context)) }
    var error by remember { mutableStateOf("") }
    fun save() {
        val trimmed = url.trim()
        if (trimmed.isNotEmpty() && !customFilterListUrlValid(trimmed)) {
            error = "Enter an https address for the list, or clear it to remove the list."
            return
        }
        val hadCustom = BrowserStore.customFilterListUrl(context).isNotBlank()
        BrowserStore.setCustomFilterListUrl(context, trimmed)
        if (trimmed.isEmpty()) {
            if (hadCustom) FilterLists.reloadFromDiskAsync(context)
        } else {
            FilterLists.refreshAsync(context)
        }
        onSaved()
        onClose()
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Column(Modifier.fillMaxWidth()) {
            GsSheetSurface(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Column(
                    Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        "Custom filter list",
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        "An https address for an ABP-format list. It downloads " +
                            "with the built-in lists and its rules block as ads. " +
                            "Clear the address to remove it.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    BrowserRow(
                        title = url.ifBlank { "https://example.com/filters.txt" },
                        description = "Tap keys below to edit",
                        onClick = {},
                    )
                    if (error.isNotBlank()) {
                        Text(
                            error,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        GsButton(onClick = onClose, tone = GsTone.Neutral) {
                            Text("Cancel")
                        }
                        GsButton(onClick = { save() }, tone = GsTone.Primary) {
                            Text("Save")
                        }
                    }
                }
            }
            CarKeyboard(
                text = url,
                onTextChange = { url = it; error = "" },
                onSubmit = { save() },
                onDismiss = onClose,
                urlMode = true,
            )
        }
    }
}
