package app.autospace.car

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.autospace.car.theme.GsButton
import app.autospace.car.theme.GsSheetSurface
import app.autospace.car.theme.GsTone

/**
 * r229: the settings sheet wiring for the Gecko browser. The sheet
 * itself (BrowserSettingsMenu in BrowserChrome.kt) is unchanged
 * chrome; every row here writes the same BrowserStore keys as
 * before and then pushes the change into the live engine — cookie
 * and GPC settings re-apply to the runtime, blocking toggles and
 * per-site exceptions re-push the probe rule set, zoom re-pushes
 * to the tab. The uBlock Origin row is new with the engine:
 * install is a real prompt (never auto-approved), uninstall is
 * one tap, state is read from the extension controller.
 */
@Composable
internal fun BrowserSettingsOverlay(
    tab: GeckoBrowser.GeckoTab,
    host: String,
    barBottom: Boolean,
    onBarBottom: (Boolean) -> Unit,
    onOpenLists: (ListsSection) -> Unit,
    onOpenTabs: () -> Unit,
    onClose: () -> Unit,
    onCloseBrowser: () -> Unit,
    onOpenClearData: () -> Unit,
    onOpenBlocked: () -> Unit,
    onEditSearchEngine: () -> Unit,
    onEditBlockRules: () -> Unit,
    onNotice: (String) -> Unit,
    refreshTick: Int,
    onRefresh: () -> Unit,
) {
    val context = LocalContext.current
    val perTab by FilterLists.blockedPerTabCategories.collectAsState()
    val uBlockState = GeckoBrowser.uBlockState.value
    Box(Modifier.fillMaxSize()) {
        BrowserSettingsMenu(
            barBottom = barBottom,
            onBarPosition = onBarBottom,
            popupStrict = BrowserStore.popupStrict(context),
            onPopupStrict = {
                BrowserStore.setPopupStrict(context, it); onRefresh()
            },
            popupSetting = BrowserStore.popupSetting(context, host),
            onPopupSetting = {
                BrowserStore.setPopupSetting(context, host, it); onRefresh()
            },
            currentHost = host,
            onOpenLists = onOpenLists,
            onOpenTabs = onOpenTabs,
            onCloseMenu = onClose,
            onCloseBrowser = onCloseBrowser,
            textZoom = BrowserStore.textZoom(context),
            onTextZoom = { zoom ->
                BrowserStore.setTextZoom(context, zoom)
                GeckoBrowser.pushZoom(tab)
                onRefresh()
            },
            siteZoom = if (host.isBlank()) 0 else BrowserStore.siteZoom(context, host),
            onSiteZoom = { zoom ->
                if (host.isNotBlank()) BrowserStore.setSiteZoom(context, host, zoom)
                GeckoBrowser.pushZoom(tab)
                onRefresh()
            },
            isPrivateTab = tab.isPrivate,
            siteBlockingOff = host.isNotBlank() &&
                BrowserStore.isSiteBlockingOff(context, host),
            onSiteBlockingOff = { off ->
                if (host.isNotBlank()) {
                    BrowserStore.setSiteBlockingOff(context, host, off)
                    GeckoBrowser.syncBlocking()
                    onRefresh()
                }
            },
            siteCookieExcepted = host.isNotBlank() &&
                BrowserStore.isSiteCookieExcepted(context, host),
            onSiteCookieExcepted = { excepted ->
                if (host.isNotBlank()) {
                    BrowserStore.setSiteCookieException(context, host, excepted)
                    onRefresh()
                }
            },
            onOpenOnPhone = {
                runCatching {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse(tab.url.value))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }.onFailure { onNotice("No app can open that link") }
                onClose()
            },
            canOpenInApp = remember(tab.url.value) {
                runCatching {
                    context.packageManager.queryIntentActivities(
                        Intent(Intent.ACTION_VIEW, Uri.parse(tab.url.value)), 0,
                    ).size > 1
                }.getOrDefault(false)
            },
            onOpenInApp = {
                runCatching {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse(tab.url.value))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }.onFailure { onNotice("No app can open that link") }
                onClose()
            },
            blockAdsOn = BrowserStore.blockAds(context),
            onBlockAds = { on ->
                BrowserStore.setBlockAds(context, on)
                GeckoBrowser.syncBlocking()
                onRefresh()
            },
            blockTrackersOn = BrowserStore.blockTrackers(context),
            onBlockTrackers = { on ->
                BrowserStore.setBlockTrackers(context, on)
                GeckoBrowser.syncBlocking()
                onRefresh()
            },
            blockedForTab = perTab[tab.id] ?: listOf(0L, 0L, 0L),
            onOpenBlocked = onOpenBlocked,
            gpcOn = BrowserStore.gpcEnabled(context),
            onGpc = { on ->
                BrowserStore.setGpcEnabled(context, on)
                GeckoBrowser.applyPrivacySettings(context)
                onRefresh()
            },
            httpsOnlyOn = BrowserStore.httpsOnly(context),
            onHttpsOnly = { on ->
                BrowserStore.setHttpsOnly(context, on); onRefresh()
            },
            deleteOnExitOn = BrowserStore.deleteOnExit(context),
            onDeleteOnExit = { on ->
                BrowserStore.setDeleteOnExit(context, on); onRefresh()
            },
            onOpenClearData = onOpenClearData,
            acceptCookiesOn = BrowserStore.acceptCookies(context),
            onAcceptCookies = { on ->
                BrowserStore.setAcceptCookies(context, on)
                GeckoBrowser.applyPrivacySettings(context)
                onRefresh()
            },
            blockThirdPartyOn = BrowserStore.blockThirdPartyCookies(context),
            onBlockThirdParty = { on ->
                BrowserStore.setBlockThirdPartyCookies(context, on)
                GeckoBrowser.applyPrivacySettings(context)
                onRefresh()
            },
            sessionOnlyCookiesOn = BrowserStore.sessionOnlyCookies(context),
            onSessionOnlyCookies = { on ->
                BrowserStore.setSessionOnlyCookies(context, on); onRefresh()
            },
            domStorageOn = BrowserStore.domStorageEnabled(context),
            onDomStorage = { on ->
                BrowserStore.setDomStorageEnabled(context, on); onRefresh()
            },
            autoplayMode = BrowserStore.autoplayMode(context),
            onAutoplay = { mode ->
                BrowserStore.setAutoplayMode(context, mode); onRefresh()
            },
            openLinksNewTabOn = BrowserStore.openLinksInNewTab(context),
            onOpenLinksNewTab = { on ->
                BrowserStore.setOpenLinksInNewTab(context, on); onRefresh()
            },
            segmentedDownloadsOn = BrowserStore.segmentedDownloadsEnabled(context),
            onSegmentedDownloads = { on ->
                BrowserStore.setSegmentedDownloads(context, on); onRefresh()
            },
            wifiOnlyDownloadsOn = BrowserStore.wifiOnlyDownloadsEnabled(context),
            onWifiOnlyDownloads = { on ->
                BrowserStore.setWifiOnlyDownloads(context, on); onRefresh()
            },
            searchEngineLabel = if (
                SearchTemplate.isValid(BrowserSearch.customTemplate(context))
            ) "Custom" else BrowserSearch.DEFAULT_NAME,
            isCustomEngine = BrowserSearch.customTemplate(context).isNotBlank(),
            onResetSearchEngine = {
                BrowserSearch.clearCustomTemplate(context); onRefresh()
            },
            onEditSearchEngine = onEditSearchEngine,
            onEditBlockRules = onEditBlockRules,
            fullscreenTakeoverOn = BrowserStore.fullscreenTakeover(context),
            onFullscreenTakeover = { on ->
                BrowserStore.setFullscreenTakeover(context, on); onRefresh()
            },
            siteTakeoverOff = host.isNotBlank() &&
                BrowserStore.isFullscreenTakeoverOff(context, host),
            onSiteTakeoverOff = { off ->
                if (host.isNotBlank()) {
                    BrowserStore.setFullscreenTakeoverOff(context, host, off)
                    onRefresh()
                }
            },
        )
        // uBlock Origin row, pinned above the sheet's bottom edge.
        Box(
            Modifier.fillMaxSize().padding(start = 32.dp, end = 32.dp, bottom = 96.dp),
            contentAlignment = Alignment.BottomCenter,
        ) {
            GsSheetSurface(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("uBlock Origin", style = MaterialTheme.typography.titleMedium)
                        Text(
                            uBlockState,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (uBlockState.startsWith("installed")) {
                        GsButton(
                            onClick = { GeckoBrowser.uninstallUBlock(context) },
                            tone = GsTone.Neutral,
                        ) { Text("Remove") }
                    } else {
                        GsButton(
                            onClick = { GeckoBrowser.installUBlock(context) },
                            tone = GsTone.Primary,
                        ) { Text("Install") }
                    }
                }
            }
        }
    }
}
