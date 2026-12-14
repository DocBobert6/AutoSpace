package app.autospace.car

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.autospace.car.theme.GsButton
import app.autospace.car.theme.GsSwitch
import app.autospace.car.theme.GsTone

/**
 * One playable URL the finder saw on the current page. r233:
 * the registry also keeps what the probe reported about it —
 * kind, MIME, and size — so Save what's playing can pick the
 * largest rendition and pair its audio. Extension-less media
 * (googlevideo-style) is listed by its reported kind.
 */
data class FoundMedia(
    val url: String,
    val title: String? = null,
    val kind: String? = null,
    val mime: String? = null,
    val contentLength: Long? = null,
) {
    val kindLabel: String
        get() = when (saveCandidateKind(toSaveCandidate())) {
            "manifest" -> VideoUrl.labelFor(url).takeIf { it != "Media" } ?: "Stream"
            "audio" -> "Audio"
            "video" -> "Video"
            else -> VideoUrl.labelFor(url)
        }

    fun toSaveCandidate(): SaveCandidate =
        SaveCandidate(url, kind, mime, contentLength, title)
}

/**
 * The media-finder sheet: "Media on this page", in the shared
 * BrowserRow language. Tapping a row opens the full player;
 * Pop out sends exactly that item to the mini card; Download
 * lands it in the Offline library. The footer carries the
 * per-site video pop-up opt-out when the caller passes both
 * halves (a normal tab on a named host).
 */
@Composable
fun MediaFinderSheet(
    items: List<FoundMedia>,
    onOpen: (FoundMedia) -> Unit,
    onClose: () -> Unit,
    onPopOut: ((FoundMedia) -> Unit)? = null,
    onDownload: ((FoundMedia) -> Unit)? = null,
    onSaveWhatsPlaying: ((SavePlan) -> Unit)? = null,
    popupOff: Boolean? = null,
    onPopupOffChange: ((Boolean) -> Unit)? = null,
) {
    BrowserSheet(title = "Media on this page", onClose = onClose) {
        val plan = saveWhatsPlayingPlan(items.map { it.toSaveCandidate() })
        if (plan != null && onSaveWhatsPlaying != null) {
            BrowserRow(
                title = "Save what's playing",
                description = plan.summary +
                    ". DRM-locked and segmented streams with no direct " +
                    "file or manifest cannot be saved.",
                icon = Icons.Filled.PlayArrow,
                value = "Save",
                onClick = { onSaveWhatsPlaying(plan) },
            )
        }
        if (items.isEmpty()) {
            BrowserEmptyNote(
                "No playable media found on this page yet. Playable means a " +
                    "direct video/audio file or an HLS/DASH stream the page " +
                    "exposes as a URL. DRM-locked streams and streams the " +
                    "page only plays in pieces, with no manifest, are " +
                    "never listed.",
            )
        } else {
            items.forEach { item ->
                BrowserRow(
                    title = item.title?.takeIf { it.isNotBlank() }
                        ?: item.kindLabel,
                    description = listOfNotNull(
                        formatMediaBytes(
                            saveCandidateSize(item.toSaveCandidate())
                                .takeIf { it > 0 },
                        ),
                        item.url,
                    ).joinToString(" · "),
                    icon = Icons.Filled.PlayArrow,
                    value = item.kindLabel,
                    onClick = { onOpen(item) },
                )
                if (onPopOut != null || onDownload != null) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (onPopOut != null) {
                            GsButton(
                                onClick = { onPopOut(item) },
                                tone = GsTone.Tonal,
                                modifier = Modifier.height(48.dp),
                            ) { Text("Pop out") }
                        }
                        if (onDownload != null) {
                            GsButton(
                                onClick = { onDownload(item) },
                                tone = GsTone.Tonal,
                                modifier = Modifier.height(48.dp),
                            ) { Text("Download") }
                        }
                    }
                }
            }
        }
        if (popupOff != null && onPopupOffChange != null) {
            BrowserRow(
                title = "Don't show the video pop-up on this site",
                description = "The in-page button stays hidden here",
                onClick = { onPopupOffChange(!popupOff) },
                trailing = {
                    GsSwitch(popupOff, onPopupOffChange)
                },
            )
        }
    }
}
