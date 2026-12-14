package app.autospace.car

import android.net.Uri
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tab
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.autospace.car.theme.GsButton
import app.autospace.car.theme.GsColors
import app.autospace.car.theme.GsIconBox
import app.autospace.car.theme.GsIconButton
import app.autospace.car.theme.GsSheetSurface
import app.autospace.car.theme.GsTone
import app.autospace.car.theme.clusterOnAccent
import app.autospace.car.theme.clusterOnContent
import app.autospace.car.theme.gsButtonShape

/**
 * r232: browser chrome on the Gs design system — start page, tab
 * switcher, address suggestions, bar buttons. Every surface is a
 * Gs control (GsButton / GsIconBox / GsSheetSurface /
 * GsSectionHeader through the shared BrowserRow language), so
 * each style's ControlLook decorations apply exactly as on the
 * rest of the car UI. Pages themselves stay unthemed; this chrome
 * follows AutoSpace. The old single-list settings menu that lived
 * here is gone: settings are category pages now
 * (BrowserSettingsPages.kt).
 */

@Composable
internal fun LocalSuggestionsCard(
    suggestions: List<LocalSuggestion>,
    onPick: (String) -> Unit,
) {
    GsSheetSurface(Modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth()
                .heightIn(max = 264.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            suggestions.forEach { suggestion ->
                BrowserRow(
                    title = suggestion.title,
                    description = suggestion.url,
                    icon = if (suggestion.isBookmark) Icons.Filled.Star
                    else Icons.Filled.History,
                    onClick = { onPick(suggestion.url) },
                )
            }
        }
    }
}

/**
 * The new-tab start page: a search entry (the engine setting),
 * pins the user sets himself, the browser's bookmarks, recent
 * history chips, and Frequently visited. This page is AutoSpace
 * chrome shown instead of a web page, not a restyled page.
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
    // The keyboard sits OUTSIDE the scrollable column: a glide drag
    // on keys inside a scrollable scrolls the page and carries the
    // keyboard away mid-trace.
    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                "New tab",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            BrowserRow(
                title = searchText.ifBlank { "Search or type an address…" },
                description = "Search uses your search engine setting",
                icon = Icons.Filled.Tab,
                chevron = true,
                onClick = { searchEditing = true },
            )
            BrowserSectionHeader("Pins", detail = "${pins.size}")
            if (pins.isEmpty()) {
                BrowserEmptyNote(
                    "No pins yet. Pin a page from Saved & history and it shows here.",
                )
            } else {
                pins.forEach { pin ->
                    BrowserRow(
                        title = pin.title.takeIf { it.isNotBlank() }
                            ?: runCatching {
                                Uri.parse(pin.url).host ?: pin.url
                            }.getOrDefault(pin.url),
                        description = pin.url,
                        icon = Icons.Filled.Star,
                        onClick = { onOpen(pin.url) },
                        trailing = {
                            GsIconButton(
                                Icons.Filled.Close,
                                "Remove pin",
                                { onRemovePin(pin.url) },
                                size = 48.dp,
                                iconSize = 22.dp,
                            )
                        },
                    )
                }
            }
            BrowserSectionHeader("Bookmarks", detail = "${bookmarks.size}")
            if (bookmarks.isEmpty()) {
                BrowserEmptyNote("No bookmarks yet.")
            } else {
                bookmarks.forEach { entry ->
                    BrowserRow(
                        title = BrowserStore.displayTitle(entry),
                        description = entry.url.takeIf { entry.title.isNotBlank() },
                        icon = Icons.Filled.Star,
                        onClick = { onOpen(entry.url) },
                    )
                }
            }
            BrowserSectionHeader("History", detail = "${history.size}")
            if (history.isEmpty()) {
                BrowserEmptyNote("No history yet.")
            } else {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val scheme = MaterialTheme.colorScheme
                    history.take(8).forEach { entry ->
                        GsIconBox(
                            onClick = { onOpen(entry.url) },
                            modifier = Modifier.height(52.dp),
                            colors = GsColors(
                                scheme.surfaceContainerHigh, scheme.onSurface,
                            ),
                        ) {
                            Text(
                                runCatching {
                                    Uri.parse(entry.url).host ?: entry.url
                                }.getOrDefault(entry.url),
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                        }
                    }
                }
            }
            BrowserSectionHeader(
                "Frequently visited",
                detail = "${frequent.size}",
            )
            if (frequent.isEmpty()) {
                BrowserEmptyNote("No frequently visited sites yet.")
            } else {
                frequent.forEach { site ->
                    BrowserRow(
                        title = site.host,
                        description = site.url,
                        icon = Icons.Filled.History,
                        onClick = { onOpen(site.url) },
                        trailing = {
                            GsIconButton(
                                Icons.Filled.Close,
                                "Remove from Frequently visited",
                                { onRemoveFrequent(site.host) },
                                size = 48.dp,
                                iconSize = 22.dp,
                            )
                        },
                    )
                }
            }
        }
        if (searchEditing) {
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
 * One address-bar button: a GsIconButton at the 48dp floor, so the
 * bar wears the same ControlLook as every other car control. A
 * disabled button dims instead of vanishing, so the bar never
 * reshapes while driving. [latched] marks a held state (the menu
 * button while its sheet is open, tabs with a count).
 */
@Composable
internal fun BarNavButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    enabled: Boolean,
) {
    GsIconButton(
        icon = icon,
        contentDescription = label,
        onClick = onClick,
        enabled = enabled,
        size = 48.dp,
        iconSize = 24.dp,
    )
}

/** The address pill: frost material in the kit shape, 52dp tall. */
@Composable
internal fun AddressPill(
    text: String,
    secure: Boolean,
    privateTab: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    GsIconBox(
        onClick = onClick,
        modifier = modifier.height(52.dp),
        colors = GsColors(scheme.surfaceContainerHigh, scheme.onSurface),
        shape = gsButtonShape(RoundedCornerShape(50)),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (secure) {
                Icon(Icons.Filled.Lock, "Secure", Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            if (privateTab) {
                Spacer(Modifier.width(8.dp))
                Text(
                    "PRIVATE",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = clusterOnAccent(),
                )
            }
        }
    }
}

/** A tab row in the switcher; the active tab latches on-accent. */
@Composable
internal fun TabSwitcherRow(
    tab: GeckoBrowser.GeckoTab,
    isActive: Boolean,
    onSwitch: (GeckoBrowser.GeckoTab) -> Unit,
    onCloseTab: (GeckoBrowser.GeckoTab) -> Unit,
) {
    BrowserRow(
        title = tab.title.value.ifBlank {
            runCatching { Uri.parse(tab.url.value).host ?: "" }.getOrDefault("")
        }.ifBlank { "New tab" },
        description = if (tab.isStartPage.value) "Start page" else tab.url.value,
        icon = Icons.Filled.Tab,
        checked = isActive,
        showCheck = true,
        onClick = { onSwitch(tab) },
        trailing = {
            GsIconButton(
                Icons.Filled.Close,
                "Close tab",
                { onCloseTab(tab) },
                size = 48.dp,
                iconSize = 22.dp,
            )
        },
    )
}

/**
 * Tab switcher: a kit sheet listing every tab, Normal and Private
 * sections with counts, the active tab latched, a close target
 * per tab, New tab rows on top, and Recently closed below.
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
    val classCount = tabClassCount(
        tabs.map { it.isPrivate },
        tabs.indexOfFirst { it.id == activeTabId },
    )
    BrowserSheet(title = "Tabs ($classCount)", onClose = onClose) {
        GsButton(
            onClick = onNewTab,
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) {
            Icon(Icons.Filled.Add, null, Modifier.size(22.dp))
            Spacer(Modifier.width(8.dp))
            Text("New tab")
        }
        GsButton(
            onClick = onNewPrivateTab,
            tone = GsTone.Neutral,
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) {
            Text("New private tab")
        }
        val normalTabs = tabs.filter { !it.isPrivate }
        val privateTabs = tabs.filter { it.isPrivate }
        if (normalTabs.isNotEmpty()) {
            BrowserSectionHeader(
                "Normal (${normalTabs.size})",
                detail = "${normalTabs.size}",
            )
            normalTabs.forEach { tab ->
                TabSwitcherRow(tab, tab.id == activeTabId, onSwitch, onCloseTab)
            }
        }
        if (privateTabs.isNotEmpty()) {
            BrowserSectionHeader(
                "Private (${privateTabs.size})",
                detail = "${privateTabs.size}",
            )
            BrowserEmptyNote(
                "Private tabs leave no history and are never restored. " +
                    "The profile is deleted when the last private tab closes.",
            )
            privateTabs.forEach { tab ->
                TabSwitcherRow(tab, tab.id == activeTabId, onSwitch, onCloseTab)
            }
        }
        BrowserSectionHeader(
            "Recently closed",
            detail = "${recentlyClosed.size}",
        )
        if (recentlyClosed.isEmpty()) {
            BrowserEmptyNote("No recently closed tabs.")
        } else {
            recentlyClosed.forEach { page ->
                BrowserRow(
                    title = page.title.takeIf { it.isNotBlank() } ?: page.url,
                    description = page.url.takeIf { page.title.isNotBlank() },
                    icon = Icons.Filled.History,
                    onClick = { onReopenClosed(page) },
                )
            }
            BrowserRow(
                title = "Clear list",
                description = "Forget the recently closed tabs",
                onClick = onClearClosed,
            )
        }
    }
}
