package app.autospace.car

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.autospace.car.theme.GsButton
import app.autospace.car.theme.GsTone

/**
 * Clear browsing data sheet, behind the row in Privacy &
 * blocking. Four toggles, all on by default, in the shared
 * BrowserToggleRow language with state pills, plus the clear
 * action and its confirmation line. Bookmarks and downloads are
 * never touched; there is no time range.
 */
@Composable
fun ClearBrowsingDataSheet(
    onClear: (ClearSelection) -> Unit,
    onClose: () -> Unit,
) {
    var historyOn by remember { mutableStateOf(true) }
    var cookiesOn by remember { mutableStateOf(true) }
    var cacheOn by remember { mutableStateOf(true) }
    var siteDataOn by remember { mutableStateOf(true) }
    var clearedNote by remember { mutableStateOf("") }
    BrowserSheet(title = "Clear browsing data", onClose = onClose) {
        BrowserEmptyNote(
            "Cookies, cache, and site data are cleared completely. " +
                "Bookmarks and downloads are kept.",
        )
        BrowserToggleRow(
            title = "History",
            description = "Visited pages",
            checked = historyOn,
        ) { historyOn = it }
        BrowserToggleRow(
            title = "Cookies",
            description = "Sign-ins and site cookies",
            checked = cookiesOn,
        ) { cookiesOn = it }
        BrowserToggleRow(
            title = "Cache",
            description = "Downloaded page files",
            checked = cacheOn,
        ) { cacheOn = it }
        BrowserToggleRow(
            title = "Site data",
            description = "Storage sites saved in the browser",
            checked = siteDataOn,
        ) { siteDataOn = it }
        GsButton(
            onClick = {
                val selection = ClearSelection(
                    history = historyOn,
                    cookies = cookiesOn,
                    cache = cacheOn,
                    siteData = siteDataOn,
                    tabs = false,
                )
                onClear(selection)
                clearedNote = "Cleared: " +
                    clearBrowsingDataLabels(selection).joinToString(", ") + "."
            },
            tone = GsTone.Danger,
            enabled = historyOn || cookiesOn || cacheOn || siteDataOn,
            modifier = Modifier.fillMaxWidth().height(56.dp),
        ) {
            Text("Clear browsing data")
        }
        if (clearedNote.isNotBlank()) {
            BrowserRow(
                title = clearedNote,
                icon = Icons.Filled.Delete,
                checked = true,
                showCheck = true,
                onClick = onClose,
            )
        }
    }
}
