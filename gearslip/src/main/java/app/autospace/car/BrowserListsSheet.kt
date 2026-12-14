package app.autospace.car

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.unit.dp
import app.autospace.car.theme.GsButton
import app.autospace.car.theme.GsTone

/**
 * r232: the lists sheet — bookmarks, history, downloads, offline
 * library, newsstand — in the shared BrowserRow language, with
 * GsSectionHeader section heads carrying real counts. The whole
 * sheet scrolls and the lists are plain columns inside it
 * (history caps at 50, bookmarks at 200), so every row stays
 * reachable on any screen height. Popup settings that used to
 * sit here moved to browser settings (This site / Privacy &
 * blocking), so each setting lives on exactly one page.
 */
enum class ListsSection { TOP, BOOKMARKS, HISTORY, DOWNLOADS, LIBRARY, NEWSSTAND }

private fun newsstandCaption(article: BrowserStore.SavedArticle): String {
    val date = if (article.savedAtMs > 0L) {
        java.text.SimpleDateFormat("MMM d, yyyy", java.util.Locale.US)
            .format(java.util.Date(article.savedAtMs))
    } else ""
    return listOf(article.siteName, date).filter { it.isNotBlank() }.joinToString(" · ")
}

private fun downloadRowLabel(record: BrowserStore.DownloadRecord): String =
    when (record.state) {
        BrowserStore.DownloadState.IN_PROGRESS ->
            if (record.progress in 0..100) "${record.fileName} - Downloading ${record.progress}%"
            else "${record.fileName} - Downloading"
        BrowserStore.DownloadState.FAILED -> "${record.fileName} - Failed"
        BrowserStore.DownloadState.COMPLETE -> record.fileName
        BrowserStore.DownloadState.PAUSED -> "${record.fileName} - Paused"
        BrowserStore.DownloadState.WAITING -> "${record.fileName} - Waiting for Wi-Fi"
    }

@Composable
fun BrowserListsSheet(
    bookmarks: List<SavedPage>,
    history: List<SavedPage>,
    downloads: List<BrowserStore.DownloadRecord>,
    library: List<BrowserStore.DownloadRecord>,
    initialSection: ListsSection = ListsSection.TOP,
    currentUrl: String,
    currentHost: String,
    isBookmarked: Boolean,
    isPinned: Boolean,
    onPinToggle: () -> Unit,
    onLoad: (String) -> Unit,
    onBookmarkToggle: () -> Unit,
    onRemoveBookmark: (String) -> Unit,
    onClearHistory: () -> Unit,
    onOpenDownload: (BrowserStore.DownloadRecord) -> Unit,
    onDeleteDownload: (BrowserStore.DownloadRecord) -> Unit,
    onRetryDownload: (BrowserStore.DownloadRecord) -> Unit,
    onPlayLibrary: (BrowserStore.DownloadRecord) -> Unit,
    onShareLibrary: (BrowserStore.DownloadRecord) -> Unit,
    onSaveLibraryCopy: (BrowserStore.DownloadRecord) -> Unit,
    onDeleteLibrary: (BrowserStore.DownloadRecord) -> Unit,
    onRetryLibrary: (BrowserStore.DownloadRecord) -> Unit,
    onPauseLibrary: (BrowserStore.DownloadRecord) -> Unit,
    onResumeLibrary: (BrowserStore.DownloadRecord) -> Unit,
    onCancelLibrary: (BrowserStore.DownloadRecord) -> Unit,
    onImportLibrary: () -> Unit,
    newsstand: List<BrowserStore.SavedArticle>,
    onOpenNewsstand: (BrowserStore.SavedArticle) -> Unit,
    onDeleteNewsstand: (BrowserStore.SavedArticle) -> Unit,
    onClose: () -> Unit,
) {
    // Section jumps: offsets captured in the column's own
    // coordinates, which is what the scroll state scrolls by.
    var bookmarksY by remember { mutableStateOf(-1) }
    var historyY by remember { mutableStateOf(-1) }
    var downloadsY by remember { mutableStateOf(-1) }
    var libraryY by remember { mutableStateOf(-1) }
    var newsstandY by remember { mutableStateOf(-1) }
    var listQuery by remember { mutableStateOf("") }
    var listSearching by remember { mutableStateOf(false) }
    val shownBookmarks = if (listQuery.isBlank()) bookmarks
        else bookmarks.filter {
            it.title.contains(listQuery, ignoreCase = true) ||
                it.url.contains(listQuery, ignoreCase = true)
        }
    val shownHistory = if (listQuery.isBlank()) history
        else history.filter {
            it.title.contains(listQuery, ignoreCase = true) ||
                it.url.contains(listQuery, ignoreCase = true)
        }
    val shownDownloads = if (listQuery.isBlank()) downloads
        else downloads.filter {
            it.fileName.contains(listQuery, ignoreCase = true) ||
                it.url.contains(listQuery, ignoreCase = true)
        }
    val shownLibrary = if (listQuery.isBlank()) library
        else library.filter {
            it.fileName.contains(listQuery, ignoreCase = true) ||
                it.url.contains(listQuery, ignoreCase = true)
        }
    val shownNewsstand = if (listQuery.isBlank()) newsstand
        else newsstand.filter {
            it.title.contains(listQuery, ignoreCase = true) ||
                it.siteName.contains(listQuery, ignoreCase = true) ||
                it.url.contains(listQuery, ignoreCase = true)
        }
    val scrollState = rememberScrollState()
    LaunchedEffect(
        initialSection, bookmarksY, historyY, downloadsY, libraryY, newsstandY,
    ) {
        val target = when (initialSection) {
            ListsSection.BOOKMARKS -> bookmarksY
            ListsSection.HISTORY -> historyY
            ListsSection.DOWNLOADS -> downloadsY
            ListsSection.LIBRARY -> libraryY
            ListsSection.NEWSSTAND -> newsstandY
            ListsSection.TOP -> -1
        }
        if (target >= 0) scrollState.scrollTo(target)
    }
    BrowserSheet(
        title = "Saved & history",
        onClose = onClose,
        scrollState = scrollState,
    ) {
        BrowserRow(
            title = if (listSearching) "Done searching" else "Search lists",
            description = "Bookmarks, history, downloads, library, newsstand",
            icon = Icons.Filled.Search,
            checked = listSearching,
            showCheck = listSearching,
            onClick = { listSearching = !listSearching },
        )
        if (listSearching) {
            CarKeyboard(
                listQuery,
                onTextChange = { listQuery = it },
                onSubmit = { listSearching = false },
                onDismiss = { listSearching = false },
            )
        }
        if (currentUrl.startsWith("http")) {
            BrowserRow(
                title = if (isBookmarked) {
                    "Remove this page from bookmarks"
                } else {
                    "Bookmark this page"
                },
                icon = Icons.Filled.Bookmark,
                checked = isBookmarked,
                showCheck = isBookmarked,
                onClick = onBookmarkToggle,
            )
            BrowserRow(
                title = if (isPinned) {
                    "Remove this page from start page pins"
                } else {
                    "Pin this page to the start page"
                },
                icon = Icons.Filled.Star,
                checked = isPinned,
                showCheck = isPinned,
                onClick = onPinToggle,
            )
        }
        Column(
            Modifier.onGloballyPositioned {
                bookmarksY = it.positionInParent().y.toInt()
            },
        ) {
            BrowserSectionHeader(
                "Bookmarks",
                detail = "${shownBookmarks.size}",
            )
        }
        if (shownBookmarks.isEmpty()) {
            BrowserEmptyNote(
                if (listQuery.isBlank()) "No bookmarks yet."
                else "No bookmarks match \"$listQuery\".",
            )
        } else {
            shownBookmarks.forEach { entry ->
                BrowserRow(
                    title = BrowserStore.displayTitle(entry),
                    description = entry.url.takeIf { entry.title.isNotBlank() },
                    icon = Icons.Filled.Bookmark,
                    onClick = { onLoad(entry.url) },
                    trailing = {
                        GsButton(
                            onClick = { onRemoveBookmark(entry.url) },
                            tone = GsTone.Danger,
                        ) { Text("Remove") }
                    },
                )
            }
        }
        Column(
            Modifier.onGloballyPositioned {
                historyY = it.positionInParent().y.toInt()
            },
        ) {
            BrowserSectionHeader("History", detail = "${shownHistory.size}")
        }
        if (shownHistory.isEmpty()) {
            BrowserEmptyNote(
                if (listQuery.isBlank()) "No history yet."
                else "No history matches \"$listQuery\".",
            )
        } else {
            shownHistory.forEach { entry ->
                BrowserRow(
                    title = BrowserStore.displayTitle(entry),
                    description = entry.url.takeIf { entry.title.isNotBlank() },
                    icon = Icons.Filled.History,
                    onClick = { onLoad(entry.url) },
                )
            }
            BrowserRow(
                title = "Clear history",
                description = "Forget every visited page",
                icon = Icons.Filled.Delete,
                danger = true,
                onClick = onClearHistory,
            )
        }
        Column(
            Modifier.onGloballyPositioned {
                downloadsY = it.positionInParent().y.toInt()
            },
        ) {
            BrowserSectionHeader(
                "Downloads",
                detail = "${shownDownloads.size}",
            )
        }
        if (shownDownloads.isEmpty()) {
            BrowserEmptyNote(
                if (listQuery.isBlank()) "No downloads yet."
                else "No downloads match \"$listQuery\".",
            )
        } else {
            shownDownloads.forEach { record ->
                BrowserRow(
                    title = downloadRowLabel(record),
                    description = record.url,
                    icon = Icons.Filled.Download,
                    onClick = { onOpenDownload(record) },
                    trailing = {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (record.state == BrowserStore.DownloadState.FAILED) {
                                GsButton(
                                    onClick = { onRetryDownload(record) },
                                    tone = GsTone.Neutral,
                                ) { Text("Retry") }
                            }
                            GsButton(
                                onClick = { onDeleteDownload(record) },
                                tone = GsTone.Danger,
                            ) { Text("Delete") }
                        }
                    },
                )
            }
        }
        Column(
            Modifier.onGloballyPositioned {
                libraryY = it.positionInParent().y.toInt()
            },
        ) {
            BrowserSectionHeader(
                "Offline library",
                detail = "${shownLibrary.size}",
            )
        }
        BrowserRow(
            title = "Import a video",
            description = "Add a video file from the phone",
            icon = Icons.Filled.Download,
            chevron = true,
            onClick = onImportLibrary,
        )
        if (shownLibrary.isEmpty()) {
            BrowserEmptyNote(
                if (listQuery.isBlank()) "No offline media yet."
                else "No offline media matches \"$listQuery\".",
            )
        } else {
            shownLibrary.forEach { record ->
                BrowserRow(
                    title = downloadRowLabel(record),
                    description = record.url,
                    icon = Icons.Filled.PlayArrow,
                    onClick = { onPlayLibrary(record) },
                )
                Row(
                    Modifier.fillMaxWidth().padding(start = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GsButton(
                        onClick = { onShareLibrary(record) },
                        tone = GsTone.Neutral,
                        modifier = Modifier.height(48.dp),
                    ) { Text("Share") }
                    GsButton(
                        onClick = { onSaveLibraryCopy(record) },
                        tone = GsTone.Neutral,
                        modifier = Modifier.height(48.dp),
                    ) { Text("Save a copy") }
                    if (BrowserDownloads.showLibraryRetry(record)) {
                        GsButton(
                            onClick = { onRetryLibrary(record) },
                            tone = GsTone.Neutral,
                            modifier = Modifier.height(48.dp),
                        ) { Text("Retry") }
                    }
                    if (BrowserDownloads.showLibraryPause(record)) {
                        GsButton(
                            onClick = { onPauseLibrary(record) },
                            tone = GsTone.Neutral,
                            modifier = Modifier.height(48.dp),
                        ) { Text("Pause") }
                    }
                    if (BrowserDownloads.showLibraryResume(record)) {
                        GsButton(
                            onClick = { onResumeLibrary(record) },
                            tone = GsTone.Neutral,
                            modifier = Modifier.height(48.dp),
                        ) { Text("Resume") }
                    }
                    if (BrowserDownloads.showLibraryCancel(record)) {
                        GsButton(
                            onClick = { onCancelLibrary(record) },
                            tone = GsTone.Danger,
                            modifier = Modifier.height(48.dp),
                        ) { Text("Cancel") }
                    }
                    GsButton(
                        onClick = { onDeleteLibrary(record) },
                        tone = GsTone.Danger,
                        modifier = Modifier.height(48.dp),
                    ) { Text("Delete") }
                }
            }
        }
        Column(
            Modifier.onGloballyPositioned {
                newsstandY = it.positionInParent().y.toInt()
            },
        ) {
            BrowserSectionHeader(
                "Newsstand",
                detail = "${shownNewsstand.size}",
            )
        }
        if (shownNewsstand.isEmpty()) {
            BrowserEmptyNote(
                if (listQuery.isBlank()) "No saved articles yet."
                else "No saved articles match \"$listQuery\".",
            )
        } else {
            shownNewsstand.forEach { article ->
                BrowserRow(
                    title = article.title.ifBlank { article.url },
                    description = newsstandCaption(article)
                        .ifBlank { article.url },
                    icon = Icons.Filled.Newspaper,
                    onClick = { onOpenNewsstand(article) },
                    trailing = {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            GsButton(
                                onClick = { onLoad(article.url) },
                                tone = GsTone.Neutral,
                            ) { Text("Live page") }
                            GsButton(
                                onClick = { onDeleteNewsstand(article) },
                                tone = GsTone.Danger,
                            ) { Text("Delete") }
                        }
                    },
                )
            }
        }
    }
}
