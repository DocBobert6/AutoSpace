package app.autospace.car

import androidx.compose.runtime.Composable

/**
 * r232: the settings sheet wiring for the Gecko browser. The
 * category pages themselves live in BrowserSettingsPages.kt;
 * this wrapper only hands the shell's callbacks through. Every
 * row writes the same BrowserStore keys as before and pushes the
 * change into the live engine from the page that owns it. The
 * pinned uBlock overlay row is gone: uBlock Origin and Google
 * Search Fixer Refreshed live in Privacy & blocking, install
 * behind the same real prompt, never auto-approved.
 */
@Composable
internal fun BrowserSettingsOverlay(
    tab: GeckoBrowser.GeckoTab,
    host: String,
    isStartPage: Boolean,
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
    onToggleDesktop: () -> Unit,
    onImportBookmarks: () -> Unit,
    onExportBookmarks: () -> Unit,
    onNotice: (String) -> Unit,
    refreshTick: Int,
    onRefresh: () -> Unit,
) {
    BrowserSettingsPages(
        tab = tab,
        host = host,
        isStartPage = isStartPage,
        barBottom = barBottom,
        actions = BrowserSettingsActions(
            onBarBottom = onBarBottom,
            onOpenLists = onOpenLists,
            onOpenTabs = onOpenTabs,
            onClose = onClose,
            onCloseBrowser = onCloseBrowser,
            onOpenClearData = onOpenClearData,
            onOpenBlocked = onOpenBlocked,
            onEditSearchEngine = onEditSearchEngine,
            onEditBlockRules = onEditBlockRules,
            onToggleDesktop = onToggleDesktop,
            onImportBookmarks = onImportBookmarks,
            onExportBookmarks = onExportBookmarks,
            onNotice = onNotice,
            onRefresh = onRefresh,
        ),
        refreshTick = refreshTick,
    )
}
