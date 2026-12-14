package app.autospace.car

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import app.autospace.car.theme.GsButton
import app.autospace.car.theme.GsTone
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * r233 file-level composables for the engine/data build: the
 * download quality picker, the per-site storage manager
 * section (Privacy & blocking), and the background-playback
 * allowlist section (Page & display). All in the r232 Gs row
 * language; new UI stays out of the WebApp method.
 */

/** A media download waiting on its quality choice. */
internal class QualityAsk(
    val tab: GeckoBrowser.GeckoTab,
    val url: String,
    val cookie: String?,
)

/**
 * Quality picker for an HLS/DASH download. The manifest is
 * fetched with the tap-time cookies and page referer, its
 * renditions listed largest first under Auto. Auto is the
 * default and keeps the old behavior (largest). A manifest
 * that cannot be fetched, or carries one rendition, offers
 * Auto only and says why. MSE/blob media with no manifest
 * never reaches here — it has no URL to download.
 */
@Composable
internal fun DownloadQualitySheet(
    ask: QualityAsk,
    onPick: (QualityOption) -> Unit,
    onClose: () -> Unit,
) {
    var options by remember(ask.url) { mutableStateOf<List<QualityOption>?>(null) }
    var fetchFailed by remember(ask.url) { mutableStateOf(false) }
    LaunchedEffect(ask.url) {
        val text = withContext(Dispatchers.IO) {
            runCatching {
                val conn = URL(ask.url).openConnection() as HttpURLConnection
                conn.connectTimeout = 10_000
                conn.readTimeout = 15_000
                conn.setRequestProperty("User-Agent", PlayerNet.USER_AGENT)
                ask.tab.url.value.takeIf { it.isNotBlank() }?.let {
                    conn.setRequestProperty("Referer", it)
                }
                if (ask.url.startsWith("https://")) {
                    ask.cookie?.takeIf { it.isNotBlank() }?.let {
                        conn.setRequestProperty("Cookie", it)
                    }
                }
                conn.inputStream.use { input ->
                    val buffer = ByteArray(2_000_000)
                    var total = 0
                    while (total < buffer.size) {
                        val read = input.read(buffer, total, buffer.size - total)
                        if (read < 0) break
                        total += read
                    }
                    String(buffer, 0, total, Charsets.UTF_8)
                }
            }.getOrNull()
        }
        if (text == null) {
            fetchFailed = true
            options = listOf(
                QualityOption(
                    "Auto (largest)", "Best quality the stream offers",
                    ask.url, 0L, isAuto = true,
                ),
            )
        } else {
            options = if (BrowserDownloads.isDashUrl(ask.url)) {
                dashQualityOptions(ask.url, text)
            } else {
                hlsQualityOptions(ask.url, text)
            }
        }
    }
    BrowserSheet(title = "Download quality", onClose = onClose) {
        val current = options
        if (current == null) {
            BrowserEmptyNote("Reading the stream's quality list…")
        } else {
            if (fetchFailed) {
                BrowserEmptyNote(
                    "The quality list could not be read, so only Auto " +
                        "is offered. The download itself may still work.",
                )
            } else if (current.size == 1) {
                BrowserEmptyNote("This stream offers one quality.")
            }
            current.forEach { option ->
                BrowserRow(
                    title = option.label,
                    description = option.detail,
                    icon = Icons.Filled.PlayArrow,
                    value = if (option.isAuto) "Default" else "Download",
                    checked = option.isAuto,
                    showCheck = option.isAuto,
                    onClick = { onPick(option) },
                )
            }
            BrowserEmptyNote(
                "The choice is remembered on this download. " +
                    "DRM-locked streams cannot be downloaded.",
            )
        }
    }
}

/**
 * Per-site storage manager (Privacy & blocking). GeckoView's
 * storage controller clears one host but cannot list hosts or
 * report sizes, so the list is the sites the browser knows
 * (current, open, history, bookmarks) and no size is shown —
 * stated plainly below. Clearing one site signs that site out
 * and resets it; every other site keeps its login.
 */
@Composable
internal fun SiteStorageManagerSection(
    currentHost: String,
    onNotice: (String) -> Unit,
    onRefresh: () -> Unit,
) {
    val context = LocalContext.current
    var cleared by remember { mutableStateOf<Set<String>>(emptySet()) }
    val hosts = remember(currentHost, cleared) {
        storageManagerHosts(
            currentHost,
            GeckoBrowser.tabs.filter { !it.isPrivate }
                .map { GeckoBrowser.hostOf(it.url.value) },
            BrowserStore.history(context).map { it.url },
            BrowserStore.bookmarks(context).map { it.url },
        )
    }
    BrowserSectionHeader("Site storage")
    BrowserEmptyNote(
        "Clear one broken site without signing out everywhere. " +
            "The engine does not report how much each site stored, " +
            "so sizes are not shown.",
    )
    if (hosts.isEmpty()) {
        BrowserEmptyNote("No sites yet. Visit a page and it appears here.")
    }
    hosts.forEach { host ->
        BrowserRow(
            title = host,
            description = if (host in cleared) {
                "Data cleared"
            } else {
                "Cookies and site data for this site only"
            },
            icon = Icons.Filled.Delete,
            onClick = {},
            trailing = {
                GsButton(
                    onClick = {
                        GeckoBrowser.clearDataForHost(host)
                        cleared = cleared + host
                        onNotice("Cleared data for $host")
                        onRefresh()
                    },
                    tone = GsTone.Neutral,
                ) { Text("Clear") }
            },
        )
    }
}

/**
 * Background-playback allowlist (Page & display). Sites on the
 * list keep page audio playing when the browser is left or
 * another tab is shown; the per-site opt-in also lives on
 * This site. Honest ceiling in the copy: a site that checks
 * deeper than page visibility may still pause.
 */
@Composable
internal fun BackgroundPlaybackSection(onRefresh: () -> Unit) {
    val context = LocalContext.current
    val allowed = BrowserStore.backgroundPlaybackHosts(context).sorted()
    BrowserSectionHeader("Background playback")
    BrowserEmptyNote(
        "Sites on this list keep their audio playing when you " +
            "leave the browser or switch tabs. A site that checks " +
            "more than page visibility may still pause. Private " +
            "tabs never keep playing, and Close browser stops it.",
    )
    if (allowed.isEmpty()) {
        BrowserEmptyNote(
            "No sites allowed yet. Opt a site in from This site " +
                "while it is open.",
        )
    }
    allowed.forEach { host ->
        BrowserRow(
            title = host,
            description = "Keeps playing in the background",
            icon = Icons.Filled.PlayArrow,
            onClick = {},
            trailing = {
                GsButton(
                    onClick = {
                        BrowserStore.setBackgroundPlaybackHost(context, host, false)
                        GeckoBrowser.pushBackgroundPlayback()
                        onRefresh()
                    },
                    tone = GsTone.Neutral,
                ) { Text("Remove") }
            },
        )
    }
}
