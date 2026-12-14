package app.autospace.car

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tab
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.autospace.car.theme.DismissTargetSize
import app.autospace.car.theme.GsButton
import app.autospace.car.theme.GsIconButton
import app.autospace.car.theme.GsPanelCard
import app.autospace.car.theme.GsSwitch
import app.autospace.car.theme.GsTone
import app.autospace.car.theme.frostBar
import app.autospace.car.theme.gsButtonShape

/**
 * r229: the browser chrome that survives the engine replacement
 * unchanged — start page, settings sheet, tab switcher, address
 * suggestions — lifted out of the old WebView WebApp.kt so the new
 * Gecko shell (WebApp.kt) stays under the method-size ceiling.
 * Pages are never themed; this chrome follows AutoSpace.
 */

@Composable
internal fun LocalSuggestionsCard(
    suggestions: List<LocalSuggestion>,
    onPick: (String) -> Unit,
) {
    Column(
        Modifier.fillMaxWidth()
            .heightIn(max = 216.dp)
            .verticalScroll(rememberScrollState())
            .background(
                MaterialTheme.colorScheme.surfaceContainerHigh,
                gsButtonShape(androidx.compose.foundation.shape.RoundedCornerShape(20.dp)),
            )
            .padding(vertical = 6.dp),
    ) {
        suggestions.forEach { suggestion ->
            Row(
                Modifier.fillMaxWidth()
                    .clickable { onPick(suggestion.url) }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                androidx.compose.material3.Icon(
                    if (suggestion.isBookmark) Icons.Filled.Star else Icons.Filled.History,
                    if (suggestion.isBookmark) "Bookmarked" else "From history",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(
                        suggestion.title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        suggestion.url,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/**
 * The new-tab start page (r21), ported from Notscape's StartPage minus
 * the banner — see the delivery note for exactly what was left out.
 * What survives the port: a search entry (which searches with the
 * engine setting, (12)), pins the user sets himself (added from Saved
 * & history, removed here — no invented defaults), the browser's own
 * bookmarks, and Frequently visited (r186: top hosts from history by
 * distinct pages, removable per row — history dedups re-visits, so
 * the count is distinct pages per host, not raw visits). What does
 * not survive: the banner card, the update note under it, the
 * emulator sections (Shortcuts for sections / consoles / games),
 * Continue watching/listening (playback positions belong to the
 * player, not the browser), and Continue reading (no books here).
 * Pages themselves are never themed — this page is AutoSpace chrome
 * shown instead of a WebView, not a restyled web page.
 */
@Composable
internal fun BrowserStartPage(
    pins: List<SavedPage>,
    bookmarks: List<SavedPage>,
    history: List<SavedPage>,
    frequent: List<FrequentHost>,
    onSearch: (String) -> Unit,
    onOpen: (String) -> Unit,
    onRemovePin: (String) -> Unit,
    onRemoveFrequent: (String) -> Unit,
) {
    var searchText by remember { mutableStateOf("") }
    var searchEditing by remember { mutableStateOf(false) }
    // r82: the keyboard sits OUTSIDE the scrollable column (same shape as
    // the launcher): a glide drag on keys inside a scrollable scrolls the
    // page and carries the keyboard away mid-trace — the scrollable
    // claims the gesture in the Initial pass, before any child-side
    // consume runs. No child-side consume can beat that ordering.
    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Text(
                "New tab",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
            )
            Box(
                Modifier.fillMaxWidth().height(44.dp)
                    .frostBar(gsButtonShape(androidx.compose.foundation.shape.RoundedCornerShape(50)), 6.dp)
                    .clickable { searchEditing = true }
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                KeyboardFieldText(
                    searchText,
                    "Search or type an address…",
                    showCaret = searchEditing,
                )
            }
            Text(
                "Search uses your search engine setting (No-AI DuckDuckGo unless you set a custom one).",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text("Pins", style = MaterialTheme.typography.titleMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
            if (pins.isEmpty()) {
                Text(
                    "No pins yet. Pin a page from Saved & history (the star button) and it shows here.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                pins.forEach { pin ->
                    Row(
                        Modifier.fillMaxWidth()
                            .background(
                                MaterialTheme.colorScheme.surfaceContainerHigh,
                                gsButtonShape(androidx.compose.foundation.shape.RoundedCornerShape(20.dp)),
                            )
                            .clickable { onOpen(pin.url) }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                pin.title.takeIf { it.isNotBlank() }
                                    ?: runCatching { Uri.parse(pin.url).host ?: pin.url }.getOrDefault(pin.url),
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                pin.url,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        GsIconButton(Icons.Filled.Close, "Remove pin", { onRemovePin(pin.url) }, size = DismissTargetSize, iconSize = 22.dp)
                    }
                }
            }
            Text("Bookmarks", style = MaterialTheme.typography.titleMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
            if (bookmarks.isEmpty()) {
                Text(
                    "No bookmarks yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                bookmarks.forEach { entry ->
                    GsButton(onClick = { onOpen(entry.url) }, tone = app.autospace.car.theme.GsTone.Neutral, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.Start) {
                            Text(
                                BrowserStore.displayTitle(entry),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.titleMedium,
                            )
                            if (entry.title.isNotBlank()) {
                                Text(
                                    entry.url,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
            // r130: recent history as shortcut chips — the most recent
            // 8 visits, host labels, one sideways-scrolling row. The
            // lists sheet still holds the full history; these are the
            // quick route back to a just-visited page from a new tab.
            Text("History", style = MaterialTheme.typography.titleMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
            if (history.isEmpty()) {
                Text(
                    "No history yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    history.take(8).forEach { entry ->
                        Box(
                            Modifier
                                .background(
                                    MaterialTheme.colorScheme.surfaceContainerHigh,
                                    gsButtonShape(androidx.compose.foundation.shape.RoundedCornerShape(20.dp)),
                                )
                                .clickable { onOpen(entry.url) }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                runCatching { Uri.parse(entry.url).host ?: entry.url }.getOrDefault(entry.url),
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
            // r186: Frequently visited — top hosts from history by
            // distinct pages, most-visited first. Same car-row shape
            // as Pins. The X hides that host from this list only
            // (history is untouched); there is no un-hide UI in v1.
            Text("Frequently visited", style = MaterialTheme.typography.titleMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
            if (frequent.isEmpty()) {
                Text(
                    "No frequently visited sites yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                frequent.forEach { site ->
                    Row(
                        Modifier.fillMaxWidth()
                            .background(
                                MaterialTheme.colorScheme.surfaceContainerHigh,
                                gsButtonShape(androidx.compose.foundation.shape.RoundedCornerShape(20.dp)),
                            )
                            .clickable { onOpen(site.url) }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                site.host,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                site.url,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        GsIconButton(Icons.Filled.Close, "Remove from Frequently visited", { onRemoveFrequent(site.host) }, size = 44.dp, iconSize = 22.dp)
                    }
                }
            }
        }
        if (searchEditing) {
            // r186: the same local suggestions card as the address
            // pill, over the same bookmarks + history. Tapping a row
            // opens it and closes the keyboard.
            val startSuggestions = localSuggestions(bookmarks, history, searchText)
            if (startSuggestions.isNotEmpty()) {
                LocalSuggestionsCard(startSuggestions) { url ->
                    searchEditing = false
                    onOpen(url)
                }
            }
            CarKeyboard(
                text = searchText,
                onTextChange = { searchText = it },
                onSubmit = {
                    val input = searchText
                    searchEditing = false
                    if (input.isNotBlank()) onSearch(input)
                },
                onDismiss = { searchEditing = false },
            )
        }
    }
}

/**
 * One button inside the browser's Notscape frost capsule: a plain
 * 44dp IconButton with a 24dp onSurface icon (Notscape's bar buttons
 * wear the frost material itself, not a Gs control). A disabled button
 * dims its icon instead of vanishing, so the bar never reshapes while
 * driving.
 */
@Composable
internal fun BarNavButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    enabled: Boolean,
) {
    androidx.compose.material3.IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(44.dp),
    ) {
        androidx.compose.material3.Icon(
            icon, label,
            tint = if (enabled) MaterialTheme.colorScheme.onSurface
            else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
            modifier = Modifier.size(24.dp),
        )
    }
}

/**
 * The browser's settings menu (audit/browser build): a regular-browser
 * menu in content — every setting the browser can change, plus Close.
 * A kit sheet, not a DropdownMenu, because real popup windows crash on
 * this virtual display. Rows are checkable where they hold a choice;
 * the selected row is bold on primary, the Phase 10 selected language.
 */
@Composable
internal fun BrowserSettingsMenu(
    barBottom: Boolean,
    onBarPosition: (Boolean) -> Unit,
    popupStrict: Boolean,
    onPopupStrict: (Boolean) -> Unit,
    popupSetting: BrowserStore.PopupSetting,
    onPopupSetting: (BrowserStore.PopupSetting) -> Unit,
    currentHost: String,
    onOpenLists: (ListsSection) -> Unit,
    onOpenTabs: () -> Unit,
    onCloseMenu: () -> Unit,
    onCloseBrowser: () -> Unit,
    // Audit fix (2026-10-25, A2/A3): text zoom and open-on-phone,
    // all from this same sheet.
    textZoom: Int,
    onTextZoom: (Int) -> Unit,
    // r205: per-site zoom for the current host (Mariner P-m8),
    // 0 = unset, use the global size above.
    siteZoom: Int,
    onSiteZoom: (Int) -> Unit,
    // r208: per-site exceptions for the current host
    // (Mariner's SiteSetting disableBlocking /
    // allowThirdPartyCookies) — plus whether the active
    // tab is private, so the rows can hide there.
    isPrivateTab: Boolean,
    siteBlockingOff: Boolean,
    onSiteBlockingOff: (Boolean) -> Unit,
    siteCookieExcepted: Boolean,
    onSiteCookieExcepted: (Boolean) -> Unit,
    onOpenOnPhone: () -> Unit,
    // r183: current-page "Open in app" — shown only when a handler
    // exists, computed by the caller when the menu opens.
    canOpenInApp: Boolean,
    onOpenInApp: () -> Unit,
    // r197 (adblock A2): the single "Block ads & trackers" toggle
    // splits into separate ads + trackers toggles, Mariner's shape.
    blockAdsOn: Boolean,
    onBlockAds: (Boolean) -> Unit,
    blockTrackersOn: Boolean,
    onBlockTrackers: (Boolean) -> Unit,
    // r197 (adblock A2): this tab's counts by category for the
    // Blocked row, plus the open for the Blocked detail page.
    blockedForTab: List<Long>,
    onOpenBlocked: () -> Unit,
    // r192 (parity G1): Global Privacy Control — one toggle gates
    // both the Sec-GPC: 1 header and the navigator flag, as in Mariner.
    gpcOn: Boolean,
    onGpc: (Boolean) -> Unit,
    // r199 (adblock A4): HTTPS-only mode, OFF by default as in Mariner.
    httpsOnlyOn: Boolean,
    onHttpsOnly: (Boolean) -> Unit,
    // r200 (adblock A5): delete-on-exit toggle + the clear-data sheet opener.
    deleteOnExitOn: Boolean,
    onDeleteOnExit: (Boolean) -> Unit,
    onOpenClearData: () -> Unit,
    // r196 (adblock A1): cookie controls, Mariner's shapes.
    acceptCookiesOn: Boolean,
    onAcceptCookies: (Boolean) -> Unit,
    blockThirdPartyOn: Boolean,
    onBlockThirdParty: (Boolean) -> Unit,
    sessionOnlyCookiesOn: Boolean,
    onSessionOnlyCookies: (Boolean) -> Unit,
    domStorageOn: Boolean,
    onDomStorage: (Boolean) -> Unit,
    // r201 (adblock A6): web autoplay, Mariner's three states.
    autoplayMode: String,
    onAutoplay: (String) -> Unit,
    // r190 (parity Phase 7): "Open links in a new tab".
    openLinksNewTabOn: Boolean,
    onOpenLinksNewTab: (Boolean) -> Unit,
    // r160: the two download settings, beside the ad-block toggle
    // in this same sheet — no new settings page for two rows.
    segmentedDownloadsOn: Boolean,
    onSegmentedDownloads: (Boolean) -> Unit,
    wifiOnlyDownloadsOn: Boolean,
    onWifiOnlyDownloads: (Boolean) -> Unit,
    searchEngineLabel: String,
    isCustomEngine: Boolean,
    onResetSearchEngine: () -> Unit,
    onEditSearchEngine: () -> Unit,
    // r85: opens the driver's own blocking-rule editor.
    onEditBlockRules: () -> Unit,
    // r231: fullscreen takeover, global + per-site opt-out.
    fullscreenTakeoverOn: Boolean = true,
    onFullscreenTakeover: (Boolean) -> Unit = {},
    siteTakeoverOff: Boolean = false,
    onSiteTakeoverOff: (Boolean) -> Unit = {},
) {
    // r85: captured once for the Update-now button below, which
    // runs outside composition and cannot call LocalContext.
    val menuContext = LocalContext.current
    @Composable
    fun MenuRow(label: String, checked: Boolean, onClick: () -> Unit) {
        Row(
            Modifier.fillMaxWidth()
                .background(
                    if (checked) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                    gsButtonShape(androidx.compose.foundation.shape.RoundedCornerShape(20.dp)),
                )
                .clickable { onClick() }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (checked) {
                androidx.compose.material3.Icon(
                    Icons.Filled.Check, null,
                    tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(24.dp),
                )
                Spacer(Modifier.width(12.dp))
            } else {
                Spacer(Modifier.size(24.dp))
                Spacer(Modifier.width(12.dp))
            }
            Text(
                label,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (checked) androidx.compose.ui.text.font.FontWeight.Bold
                else androidx.compose.ui.text.font.FontWeight.Normal,
                color = if (checked) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
    @Composable
    fun MenuValueRow(label: String, value: String, onClick: () -> Unit) {
        Row(
            Modifier.fillMaxWidth()
                .background(
                    MaterialTheme.colorScheme.surfaceContainerHigh,
                    gsButtonShape(androidx.compose.foundation.shape.RoundedCornerShape(20.dp)),
                )
                .clickable { onClick() }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Spacer(Modifier.size(24.dp))
            Spacer(Modifier.width(12.dp))
            Text(
                label,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                value,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(8.dp))
            androidx.compose.material3.Icon(
                Icons.Filled.KeyboardArrowDown, null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(24.dp),
            )
        }
    }
    @Composable
    fun MenuSection(title: String) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Box(
            Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.6f)).clickable(
                indication = null,
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                onClick = onCloseMenu,
            ),
        )
        app.autospace.car.theme.GsSheetSurface(
            // The car nav bar (64dp) overlays the bottom of the
            // browser screen, so a bottom sheet padded only 16dp had
            // its last rows covered by it. 80dp clears it with the
            // usual 16dp margin; when the nav bar is hidden the extra
            // margin is harmless, and the sheet still scrolls within
            // the space left.
            modifier = Modifier.fillMaxWidth().padding(
                start = 16.dp, end = 16.dp, top = 16.dp, bottom = 80.dp,
            ),
        ) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Browser settings", style = MaterialTheme.typography.headlineSmall, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                    GsIconButton(Icons.Filled.Close, "Close settings", onCloseMenu, size = 56.dp, iconSize = 28.dp)
                }
                // r130: the library first — History and Bookmarks are
                // the rows a driver reaches for mid-browse, so they sit
                // at the top and jump straight to their section of the
                // lists sheet instead of living at the bottom.
                MenuSection("Library")
                MenuRow("History", false) { onOpenLists(ListsSection.HISTORY) }
                MenuRow("Bookmarks", false) { onOpenLists(ListsSection.BOOKMARKS) }
                // r157: the Downloads list lives in the same sheet.
                MenuRow("Downloads", false) { onOpenLists(ListsSection.DOWNLOADS) }
                // r158: the Offline library lives in the same sheet.
                MenuRow("Offline library", false) { onOpenLists(ListsSection.LIBRARY) }
                // r162: Newsstand lives in the same sheet.
                MenuRow("Newsstand", false) { onOpenLists(ListsSection.NEWSSTAND) }
                MenuSection("Address bar")
                MenuRow("At the top", !barBottom) { onBarPosition(false) }
                MenuRow("At the bottom", barBottom) { onBarPosition(true) }
                Text(
                    "At the bottom, the bar sits above the keyboard while typing.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                MenuSection("Popups")
                MenuRow(
                    if (popupStrict) "Strict popup blocking: On" else "Strict popup blocking: Off",
                    popupStrict,
                ) { onPopupStrict(!popupStrict) }
                if (currentHost.isNotBlank()) {
                    MenuSection("Popups for $currentHost")
                    MenuRow("Strict default", popupSetting == BrowserStore.PopupSetting.STRICT) {
                        onPopupSetting(BrowserStore.PopupSetting.STRICT)
                    }
                    MenuRow("Allow", popupSetting == BrowserStore.PopupSetting.ALLOW) {
                        onPopupSetting(BrowserStore.PopupSetting.ALLOW)
                    }
                    MenuRow("Block always", popupSetting == BrowserStore.PopupSetting.BLOCK) {
                        onPopupSetting(BrowserStore.PopupSetting.BLOCK)
                    }
                }
                MenuSection("Text size")
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    GsButton(onClick = { onTextZoom(textZoom - 25) }, modifier = Modifier.weight(1f)) { Text("A−") }
                    Text(
                        "$textZoom%",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                        modifier = Modifier.widthIn(min = 56.dp),
                    )
                    GsButton(onClick = { onTextZoom(textZoom + 25) }, modifier = Modifier.weight(1f)) { Text("A+") }
                }
                Text(
                    "Larger or smaller page text, 50% to 200%. Saved, so it applies to every tab.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // r205: per-site zoom (Mariner P-m8) — this site
                // only, remembered per host. Hidden on start pages,
                // which have no host. Applies live, no reload.
                if (currentHost.isNotBlank()) {
                    Text(
                        "Zoom for this site",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                    )
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        GsButton(onClick = { onSiteZoom(BrowserStore.siteZoomStepDown(siteZoom)) }, modifier = Modifier.weight(1f)) { Text("−") }
                        Text(
                            if (siteZoom <= 0) "Default" else "$siteZoom%",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                            modifier = Modifier.widthIn(min = 56.dp),
                        )
                        GsButton(onClick = { onSiteZoom(BrowserStore.siteZoomStepUp(siteZoom)) }, modifier = Modifier.weight(1f)) { Text("+") }
                        if (siteZoom > 0) {
                            GsButton(onClick = { onSiteZoom(0) }) { Text("Reset") }
                        }
                    }
                    Text(
                        "Zoom for $currentHost only, 50% to 200%. Saved per site, so it sticks when you come back; other sites keep the size above.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                // r185: Find in page, Reader mode, and Desktop site
                // moved to the browser menu sheet (parity Phase 2);
                // the Page section keeps Open on phone (+ Open in app).
                MenuSection("Page")
                MenuRow("Open on phone", false) { onOpenOnPhone() }
                Text(
                    "Open on phone shares this page's address to the phone's browser, " +
                        "with tracking parameters removed; the car tab stays open.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (canOpenInApp) {
                    MenuRow("Open in app", false) { onOpenInApp() }
                    Text(
                        "Open in app opens this page in an app on the phone screen, when one handles it; the car tab stays open.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                // r190 (parity Phase 7): "Open links in a new tab"
                // sits in the Page section, with the other rows about
                // where a link or page goes (Mariner puts it in its
                // Browsing page; AutoSpace has no such section).
                MenuRow("Open links in a new tab", openLinksNewTabOn) { onOpenLinksNewTab(!openLinksNewTabOn) }
                Text(
                    "Tapped links open in a new tab instead of leaving the page you are on. Same-page links stay put.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // r208 (compat finding 9): per-site exceptions,
                // Mariner's SiteSetting shape — this host only,
                // hidden on start pages and in private tabs.
                // Mariner shows its blocking row for private tabs
                // too, but a stored exception would outlive the
                // private session, so AutoSpace hides these rows
                // there instead (r191/r206 precedent).
                if (currentHost.isNotBlank() && !isPrivateTab) {
                    MenuRow("Blocking for this site", !siteBlockingOff) { onSiteBlockingOff(!siteBlockingOff) }
                    Text(
                        "Ads and trackers load for $currentHost only. New requests pass at once; parts of the open page that are already blocked need a reload to come back.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    MenuRow("Allow third-party cookies for this site", siteCookieExcepted) { onSiteCookieExcepted(!siteCookieExcepted) }
                    Text(
                        "Lets $currentHost use third-party cookies even while they are blocked everywhere else — the fix for embedded logins that need one.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                MenuSection("Video")
                MenuRow("Fullscreen video in AutoSpace player", fullscreenTakeoverOn) {
                    onFullscreenTakeover(!fullscreenTakeoverOn)
                }
                Text(
                    "A fullscreen page video with a direct playable address opens in the AutoSpace player, " +
                        "at the same position; closing the player returns to the page. Streams that cannot " +
                        "leave the page stay fullscreen in the page, fitted to the picture.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (currentHost.isNotBlank() && !isPrivateTab) {
                    MenuRow("Fullscreen takeover for this site", !siteTakeoverOff) {
                        onSiteTakeoverOff(!siteTakeoverOff)
                    }
                    Text(
                        "Turning this off keeps $currentHost fullscreen video in the page.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                MenuSection("Ads & trackers")
                MenuRow("Block ads", blockAdsOn) { onBlockAds(!blockAdsOn) }
                Text(
                    "Blocks ad requests — EasyList, AdGuard Base and Mobile Ads, uBlock and the " +
                        "StevenBlack hosts, downloaded in the background, with the bundled host list " +
                        "covering offline gaps. The page itself is never blocked.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                MenuRow("Block trackers", blockTrackersOn) { onBlockTrackers(!blockTrackersOn) }
                Text(
                    "Blocks tracker requests — EasyPrivacy and AdGuard Tracking Protection. " +
                        "Turning it off lets trackers load; ads stay blocked.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // r192 (parity G1): Mariner's label and explainer,
                // verbatim — one toggle for the header and the flag.
                MenuRow("Send Global Privacy Control", gpcOn) { onGpc(!gpcOn) }
                Text(
                    "Tells sites not to sell or share your data (Sec-GPC: 1).",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // r196 (adblock A1): cookie controls, Mariner's
                // shapes — accept and third-party default ON,
                // session-only OFF, DOM storage ON.
                MenuRow("Accept cookies", acceptCookiesOn) { onAcceptCookies(!acceptCookiesOn) }
                Text(
                    "Sites can save cookies in the browser. Turning it off signs you out of sites and some pages stop working.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                MenuRow("Block third-party cookies", blockThirdPartyOn) { onBlockThirdParty(!blockThirdPartyOn) }
                Text(
                    "Blocks cookies from sites other than the one you are on. This can break embedded content and logins that rely on a third-party cookie.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                MenuRow("Session-only cookies", sessionOnlyCookiesOn) { onSessionOnlyCookies(!sessionOnlyCookiesOn) }
                Text(
                    "Cookies are deleted when you leave the browser, so you start signed out next time.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                MenuRow("DOM storage", domStorageOn) { onDomStorage(!domStorageOn) }
                Text(
                    "Lets sites save data in the browser (local storage). Turning it off can break sites that need it.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // r201 (adblock A6): web autoplay, Mariner's row —
                // one row cycles Allowed / Blocked / Muted only.
                MenuValueRow("Autoplay", BrowserStore.autoplayModeLabel(autoplayMode)) {
                    onAutoplay(BrowserStore.nextAutoplayMode(autoplayMode))
                }
                Text(
                    "Videos and audio on pages play on their own, only muted, or only after you tap. Muted plays start silent and unmute at your first tap or key press.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // r199 (adblock A4): HTTPS-only mode, Mariner's
                // label — plain-http pages that cannot go secure
                // warn first; the site can be allowed once or for
                // good from the warning itself.
                MenuRow("HTTPS-only mode", httpsOnlyOn) { onHttpsOnly(!httpsOnlyOn) }
                Text(
                    "Plain-http pages are tried over a secure connection first. With HTTPS-only mode on, a page that cannot load securely shows a warning first; you can allow it once or for the site.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // r214: HTTPS exceptions — the stored per-host
                // "Continue for this site" choices, each revocable
                // from here; revoking warns again on the next
                // plain-http visit to that host. The list lives
                // here, in the sheet, and re-reads the store every
                // time the sheet opens (it is composed only while
                // open); a revoke updates the store and this list
                // at once. Nothing about it grows the WebApp body,
                // which is at its method-size ceiling (r209) — a
                // state initializer there tipped it over.
                var httpsExceptions by remember {
                    mutableStateOf(BrowserStore.parseHttpsExceptions(BrowserStore.httpsExceptionsRaw(menuContext)).sorted())
                }
                Text(
                    "Sites allowed over plain http",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (httpsExceptions.isEmpty()) {
                    Text(
                        "No sites allowed yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    httpsExceptions.forEach { host ->
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                host,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            GsButton(onClick = {
                                BrowserStore.setHttpsException(menuContext, host, false)
                                httpsExceptions = BrowserStore.parseHttpsExceptions(BrowserStore.httpsExceptionsRaw(menuContext)).sorted()
                            }) { Text("Remove") }
                        }
                    }
                }
                // r200 (adblock A5): delete-on-exit + clear browsing
                // data, Mariner's beta.63 #25 shapes — the toggle
                // wipes on leave, the row opens the sheet.
                MenuRow("Delete browsing data on exit", deleteOnExitOn) { onDeleteOnExit(!deleteOnExitOn) }
                Text(
                    "History, cookies, cache, site data, and open tabs are cleared when you leave the browser. Bookmarks and downloads are kept.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                MenuRow("Clear browsing data…", false) { onOpenClearData() }
                Text(
                    "Choose what to clear now — history, cookies, cache, or site data. Bookmarks and downloads are kept.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // r85: filter-list status, read straight from
                // FilterLists — the same live state the engine runs
                // on, so the menu can never disagree with it.
                val filterUpdating by FilterLists.updating.collectAsState()
                val filterRuleCount by FilterLists.ruleCount.collectAsState()
                val filterUpdatedAt by FilterLists.updatedAt.collectAsState()
                val filterBlocked by FilterLists.blockedCount.collectAsState()
                Text(
                    when {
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
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "Blocked this session: $filterBlocked",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                MenuRow("Blocked…", false) { onOpenBlocked() }
                Text(
                    "This tab: ${blockedForTab.sum()} blocked — " +
                        "${blockedForTab.getOrElse(0) { 0 }} ads · " +
                        "${blockedForTab.getOrElse(1) { 0 }} trackers · " +
                        "${blockedForTab.getOrElse(2) { 0 }} other. " +
                        "Opens the per-tab, per-session and 30-day counts.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                GsButton(
                    onClick = { FilterLists.refreshAsync(menuContext) },
                    enabled = !filterUpdating,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Update now") }
                MenuRow("My rules…", false) { onEditBlockRules() }
                MenuSection("Downloads")
                MenuRow("Segmented downloads", segmentedDownloadsOn) { onSegmentedDownloads(!segmentedDownloadsOn) }
                Text(
                    "Downloads media in pieces when this is on, so a paused download resumes where it stopped instead of starting over. Playlists and ordinary files are unaffected.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                MenuRow("Wi-Fi only downloads", wifiOnlyDownloadsOn) { onWifiOnlyDownloads(!wifiOnlyDownloadsOn) }
                Text(
                    "New downloads wait for Wi-Fi when this is on. Downloads already running are left alone.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                MenuSection("Search engine")
                MenuRow("No-AI DuckDuckGo", !isCustomEngine) { onResetSearchEngine() }
                MenuRow(
                    if (isCustomEngine) searchEngineLabel else "Custom search engine…",
                    isCustomEngine,
                ) { onEditSearchEngine() }
                Text(
                    "A custom engine must be an https URL with %s where the search " +
                        "terms go. It drives the address bar and the start page search. " +
                        "Voice search always uses No-AI DuckDuckGo.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                MenuSection("Browser")
                MenuRow("Tabs", false) { onOpenTabs() }
                GsButton(onClick = onCloseBrowser, modifier = Modifier.fillMaxWidth()) { Text("Close browser") }
            }
        }
    }
}

/**
 * Phase 3 (r188): a "Normal (3)" / "Private (1)" section header in
 * the tab switcher -- same style as the "Recently closed" header.
 */
@Composable
internal fun TabSectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
    )
}

/**
 * Phase 3 (r188): one tab row in the switcher, extracted so the
 * Normal and Private sections share it. The class is named by the
 * section header now, so the row no longer prefixes "Private" on
 * private tabs.
 */
@Composable
internal fun TabSwitcherRow(
    tab: GeckoBrowser.GeckoTab,
    isActive: Boolean,
    onSwitch: (GeckoBrowser.GeckoTab) -> Unit,
    onCloseTab: (GeckoBrowser.GeckoTab) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .background(
                if (isActive) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceContainerHigh,
                gsButtonShape(androidx.compose.foundation.shape.RoundedCornerShape(20.dp)),
            )
            .clickable { onSwitch(tab) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                tab.title.value.ifBlank { runCatching { Uri.parse(tab.url.value).host ?: "" }.getOrDefault("") }.ifBlank { "New tab" },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (isActive) androidx.compose.ui.text.font.FontWeight.Bold else androidx.compose.ui.text.font.FontWeight.Normal,
                color = if (isActive) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                if (tab.isStartPage.value) "Start page" else tab.url.value,
                style = MaterialTheme.typography.bodySmall,
                color = if (isActive) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        GsIconButton(Icons.Filled.Close, "Close tab", { onCloseTab(tab) }, size = DismissTargetSize, iconSize = 22.dp)
    }
}

/**
 * Tab switcher (Phase 10): a bottom kit sheet listing every tab by
 * title (or host, or "New tab") + URL, with the active tab bold in
 * primary, a close X per tab, and a New tab row on top. Back closes
 * the sheet (see the back interceptor); closing the last tab resets
 * it to a fresh start page instead of leaving zero tabs.
 */
@Composable
internal fun TabSwitcherSheet(
    tabs: List<GeckoBrowser.GeckoTab>,
    activeTabId: Int,
    onSwitch: (GeckoBrowser.GeckoTab) -> Unit,
    onCloseTab: (GeckoBrowser.GeckoTab) -> Unit,
    onNewTab: () -> Unit,
    onNewPrivateTab: () -> Unit,
    recentlyClosed: List<SavedPage>,
    onReopenClosed: (SavedPage) -> Unit,
    onClearClosed: () -> Unit,
    onClose: () -> Unit,
) {
    // Phase 3 (r188): the title shows the active tab's class count.
    val classCount = tabClassCount(tabs.map { it.isPrivate }, tabs.indexOfFirst { it.id == activeTabId })
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Box(
            Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.6f)).clickable(
                indication = null,
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                onClick = onClose,
            ),
        )
        app.autospace.car.theme.GsSheetSurface(
            // Same nav-bar clearance as the settings sheet (see
            // there): 80dp bottom padding, harmless when hidden.
            modifier = Modifier.fillMaxWidth().padding(
                start = 16.dp, end = 16.dp, top = 16.dp, bottom = 80.dp,
            ),
        ) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Tabs ($classCount)", style = MaterialTheme.typography.headlineSmall, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                    GsIconButton(Icons.Filled.Close, "Close tabs", onClose, size = 56.dp, iconSize = 28.dp)
                }
                GsButton(onClick = onNewTab, modifier = Modifier.fillMaxWidth()) {
                    androidx.compose.material3.Icon(Icons.Filled.Add, null, Modifier.size(22.dp))
                    Text("New tab")
                }
                GsButton(onClick = onNewPrivateTab, modifier = Modifier.fillMaxWidth()) {
                    Text("New private tab")
                }
                // Phase 3 (r188): tabs split into Normal / Private
                // sections, each headed with its own count; the title
                // above shows the active tab's class count (Mariner's
                // rule). An empty class shows no section. No stills
                // (deferred), no search, no duplicate, no close-all.
                val normalTabs = tabs.filter { !it.isPrivate }
                val privateTabs = tabs.filter { it.isPrivate }
                if (normalTabs.isNotEmpty()) {
                    TabSectionHeader("Normal (${normalTabs.size})")
                    normalTabs.forEach { tab ->
                        TabSwitcherRow(tab, tab.id == activeTabId, onSwitch, onCloseTab)
                    }
                }
                if (privateTabs.isNotEmpty()) {
                    TabSectionHeader("Private (${privateTabs.size})")
                    Text(
                        "Private tabs run in their own profile, leave no history, and " +
                            "are never restored. The profile is deleted when the last " +
                            "private tab closes.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    privateTabs.forEach { tab ->
                        TabSwitcherRow(tab, tab.id == activeTabId, onSwitch, onCloseTab)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Recently closed",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    GsButton(onClick = onClearClosed, tone = app.autospace.car.theme.GsTone.Neutral) { Text("Clear list") }
                }
                if (recentlyClosed.isEmpty()) {
                    Text(
                        "No recently closed tabs.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    recentlyClosed.forEach { page ->
                        GsButton(onClick = { onReopenClosed(page) }, tone = app.autospace.car.theme.GsTone.Neutral, modifier = Modifier.fillMaxWidth()) {
                            Text(
                                page.title.takeIf { it.isNotBlank() } ?: page.url,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

