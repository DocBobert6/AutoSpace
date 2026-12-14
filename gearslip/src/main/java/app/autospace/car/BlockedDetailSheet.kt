package app.autospace.car

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue

/**
 * True when the Blocked history has nothing to show: no days at
 * all, or every day all-zero — snapshot() always carries today's
 * row, so an empty check alone can never show the empty state on
 * a fresh install. Pure, so the unit tests pin it.
 */
internal fun blockedHistoryIsEmpty(history: Map<String, List<Long>>): Boolean =
    history.isEmpty() || history.all { (_, counts) -> counts.all { it == 0L } }

/**
 * Blocked detail page, behind the Blocked row in Privacy &
 * blocking: this tab's counts and recent hosts, session totals,
 * and the 30-day history. Private-tab blocks count here and in
 * the session totals, never in the persisted history. Rows are
 * the shared BrowserRow language; section heads carry totals.
 */
@Composable
fun BlockedDetailSheet(
    tabId: Int,
    onClose: () -> Unit,
) {
    val tabCounts by FilterLists.blockedPerTabCategories.collectAsState()
    val sessionCounts by FilterLists.blockedByCategory.collectAsState()
    val recentByTab by FilterLists.blockedRecent.collectAsState()
    val history by FilterLists.blockedHistory.collectAsState()
    LaunchedEffect(Unit) { FilterLists.refreshBlockedNow() }
    val tab = tabCounts[tabId] ?: listOf(0L, 0L, 0L)
    val recent = recentByTab[tabId] ?: emptyList()
    BrowserSheet(title = "Blocked", onClose = onClose) {
        BrowserSectionHeader(
            "This tab",
            detail = "${tab[0] + tab[1] + tab[2]}",
        )
        BlockedCountRow("Ads", tab[0])
        BlockedCountRow("Trackers", tab[1])
        BlockedCountRow("Other", tab[2])
        BlockedCountRow("Total", tab[0] + tab[1] + tab[2])
        if (recent.isNotEmpty()) {
            BrowserSectionHeader("Recently blocked", detail = "${recent.size}")
            for ((host, category) in recent) {
                BrowserRow(
                    title = host,
                    description = FilterEngine.blockedCategoryLabel(category),
                    icon = Icons.Filled.Block,
                    onClick = {},
                )
            }
        }
        BrowserSectionHeader(
            "Blocked this session",
            detail = "${sessionCounts[0] + sessionCounts[1] + sessionCounts[2]}",
        )
        BlockedCountRow("Ads", sessionCounts[0])
        BlockedCountRow("Trackers", sessionCounts[1])
        BlockedCountRow("Other", sessionCounts[2])
        BlockedCountRow(
            "Total",
            sessionCounts[0] + sessionCounts[1] + sessionCounts[2],
        )
        BrowserSectionHeader("History", detail = "30 DAYS")
        if (blockedHistoryIsEmpty(history)) {
            BrowserEmptyNote("No previous days yet")
        } else {
            for ((day, counts) in history) {
                BrowserRow(
                    title = day,
                    description = "${counts[0]} ads · ${counts[1]} trackers · " +
                        "${counts[2]} other",
                    value = "${counts.sum()}",
                    onClick = {},
                )
            }
        }
    }
}

/** One label/value row in the Blocked sheet. */
@Composable
private fun BlockedCountRow(label: String, count: Long) {
    BrowserRow(title = label, value = count.toString(), onClick = {})
}
