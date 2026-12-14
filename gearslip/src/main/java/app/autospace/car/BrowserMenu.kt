package app.autospace.car

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tab
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import app.autospace.car.theme.GsButton
import app.autospace.car.theme.GsSwitch

/**
 * The browser's menu sheet: Tabs / Page / Library / Settings
 * grouping plus Customize, kept from before, now in the shared
 * BrowserRow language — icons on every row, visible checked
 * state on latched rows, the same row component as settings.
 * Every row dismisses the menu first and then acts, so no row
 * ever acts from behind the sheet. Rows honour the user's menu
 * customization and the private-tab rule (bookmark and pin never
 * render for a private tab). A section renders only when at
 * least one of its rows shows.
 */
@Composable
fun BrowserMenuSheet(
    isPrivate: Boolean,
    isStartPage: Boolean,
    desktopMode: Boolean,
    isBookmarked: Boolean,
    isPinned: Boolean,
    hiddenIds: Set<String>,
    onClose: () -> Unit,
    onNewTab: () -> Unit,
    onNewPrivateTab: () -> Unit,
    onReload: () -> Unit,
    onSharePage: () -> Unit,
    onCopyPageUrl: () -> Unit,
    onBookmarkToggle: () -> Unit,
    onPinToggle: () -> Unit,
    onReadArticle: () -> Unit,
    onMediaScan: () -> Unit,
    onFindInPage: () -> Unit,
    onToggleDesktop: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenSettings: () -> Unit,
    onCustomize: () -> Unit,
) {
    fun shows(id: String, extra: Boolean = true): Boolean =
        extra && BrowserMenuRows.isVisible(id, hiddenIds) &&
            BrowserMenuRows.visibleForTab(id, isPrivate)
    val hasPage = !isStartPage
    data class MenuItem(
        val id: String,
        val label: String,
        val icon: ImageVector,
        val checked: Boolean,
        val onClick: () -> Unit,
    )
    val sections: List<Pair<String, List<MenuItem>>> = listOf(
        "Tabs" to listOf(
            MenuItem(BrowserMenuRows.NEW_TAB, "New tab", Icons.Filled.Add, false, onNewTab),
            MenuItem(
                BrowserMenuRows.NEW_PRIVATE_TAB, "New private tab",
                Icons.Filled.Visibility, false, onNewPrivateTab,
            ),
        ).filter { shows(it.id) },
        "Page" to listOf(
            MenuItem(BrowserMenuRows.RELOAD, "Reload", Icons.Filled.Refresh, false, onReload),
            MenuItem(BrowserMenuRows.SHARE_PAGE, "Share page", Icons.Filled.Share, false, onSharePage),
            MenuItem(
                BrowserMenuRows.COPY_URL, "Copy page URL",
                Icons.Filled.ContentCopy, false, onCopyPageUrl,
            ),
            MenuItem(
                BrowserMenuRows.BOOKMARK,
                if (isBookmarked) "Remove bookmark" else "Bookmark this page",
                Icons.Filled.Bookmark, isBookmarked, onBookmarkToggle,
            ),
            MenuItem(
                BrowserMenuRows.PIN,
                if (isPinned) "Remove pin from start page" else "Pin to start page",
                Icons.Filled.Star, isPinned, onPinToggle,
            ),
            MenuItem(
                BrowserMenuRows.READ_ARTICLE, "Read this article",
                Icons.Filled.MenuBook, false, onReadArticle,
            ),
            MenuItem(
                BrowserMenuRows.MEDIA, "Media on this page",
                Icons.Filled.PlayArrow, false, onMediaScan,
            ),
            MenuItem(
                BrowserMenuRows.FIND_IN_PAGE, "Find in page",
                Icons.Filled.Search, false, onFindInPage,
            ),
            MenuItem(
                BrowserMenuRows.DESKTOP_SITE,
                if (desktopMode) "Mobile site" else "Desktop site",
                Icons.Filled.DesktopWindows, desktopMode, onToggleDesktop,
            ),
        ).filter { shows(it.id, hasPage) },
        "Library" to listOf(
            MenuItem(
                BrowserMenuRows.BOOKMARKS, "Bookmarks",
                Icons.Filled.Bookmark, false, onOpenBookmarks,
            ),
            MenuItem(
                BrowserMenuRows.HISTORY, "History",
                Icons.Filled.History, false, onOpenHistory,
            ),
        ).filter { shows(it.id) },
        "Settings" to listOf(
            MenuItem(
                BrowserMenuRows.SETTINGS, "Settings",
                Icons.Filled.Settings, false, onOpenSettings,
            ),
        ).filter { shows(it.id) },
    )
    BrowserSheet(title = "Browser menu", onClose = onClose) {
        for ((title, rows) in sections) {
            if (rows.isEmpty()) continue
            BrowserSectionHeader(title)
            for (item in rows) {
                BrowserRow(
                    title = item.label,
                    icon = item.icon,
                    checked = item.checked,
                    showCheck = item.checked,
                    onClick = item.onClick,
                )
            }
        }
        // The Customize row is never hideable, so the menu always
        // has a way back to the editor.
        BrowserSectionHeader("Menu")
        BrowserRow(
            title = "Customize menu",
            description = "Choose which rows this menu shows",
            icon = Icons.Filled.Tune,
            chevron = true,
            onClick = onCustomize,
        )
    }
}

/**
 * The "Customize menu" editor: every menu row, in menu order,
 * each with a show/hide switch in the kit language. Closing the
 * editor returns to the menu, not the browser. Reset restores
 * the default visibility (everything shows).
 */
@Composable
fun BrowserMenuCustomizeSheet(
    hiddenIds: Set<String>,
    onToggleVisible: (String, Boolean) -> Unit,
    onReset: () -> Unit,
    onClose: () -> Unit,
) {
    BrowserSheet(title = "Customize menu", onClose = onClose) {
        BrowserEmptyNote(
            "Choose which rows the browser menu shows. " +
                "The Customize menu row itself always stays.",
        )
        for ((id, label) in BrowserMenuRows.ALL) {
            val visible = BrowserMenuRows.isVisible(id, hiddenIds)
            BrowserRow(
                title = label,
                icon = Icons.Filled.Tab,
                onClick = { onToggleVisible(id, !visible) },
                trailing = {
                    GsSwitch(visible, { checked ->
                        onToggleVisible(id, checked)
                    })
                },
            )
        }
        GsButton(
            onClick = onReset,
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) {
            Text("Reset to defaults")
        }
    }
}
