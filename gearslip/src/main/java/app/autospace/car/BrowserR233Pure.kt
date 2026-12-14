package app.autospace.car

/**
 * r233: pure decisions for the engine/data build — background
 * media playback allowlist rule, save-what's-playing pick from
 * the media-net registry (largest rendition plus paired audio,
 * range parameters stripped), per-site storage host list, and
 * HLS/DASH download quality options. No Android, no Compose, so
 * the JVM suite pins every rule.
 */

// ---- Background media playback (r233) ----

/**
 * Whether [host] may keep playing in the background: the host is
 * on the user's allowlist, the tab is not private (private tabs
 * keep their existing rules — nothing persists past leaving),
 * and delete-on-exit is off (that setting promises a wipe on
 * leave, so it wins over keeping a tab alive).
 */
fun backgroundPlaybackApplies(
    host: String,
    allowlistedHosts: Set<String>,
    isPrivate: Boolean,
    deleteOnExit: Boolean,
): Boolean =
    !isPrivate && !deleteOnExit && host.isNotBlank() &&
        host.lowercase() in allowlistedHosts

// ---- Save what's playing (r233) ----

/** One media candidate from the registry, as the probe reported it. */
data class SaveCandidate(
    val url: String,
    val kind: String? = null,
    val mime: String? = null,
    val contentLength: Long? = null,
    val title: String? = null,
)

/** What Save what's playing will download: one manifest, or a
 *  direct video with its paired audio file when one was seen. */
data class SavePlan(
    val primary: SaveCandidate,
    val pairedAudio: SaveCandidate?,
    val summary: String,
)

private val RANGE_PARAMS = setOf("bytestart", "byteend")

/**
 * The same URL with byte-range parameters removed. Players fetch
 * googlevideo-style renditions in slices (bytestart/byteend);
 * downloading that URL verbatim saves one slice. Stripping the
 * pair asks the server for the whole file. Every other
 * parameter, and the fragment, ride along in order.
 */
fun stripRangeParams(url: String): String {
    val hash = url.indexOf('#')
    val fragment = if (hash >= 0) url.substring(hash) else ""
    val noFragment = if (hash >= 0) url.substring(0, hash) else url
    val q = noFragment.indexOf('?')
    if (q < 0) return url
    val base = noFragment.substring(0, q)
    val kept = noFragment.substring(q + 1).split("&").filter { pair ->
        val name = pair.substringBefore('=').lowercase()
        pair.isNotEmpty() && name !in RANGE_PARAMS
    }
    return if (kept.isEmpty()) base + fragment
    else base + "?" + kept.joinToString("&") + fragment
}

private val SEGMENT_NOISE_TOKENS =
    listOf(".m4s", "segment-", "fragment", "bytes=", "_init.", "-init.", "/init.")

/** Segment/init noise is a fragment of a stream, never a save. */
fun isSegmentNoiseUrl(url: String): Boolean {
    val lower = url.lowercase()
    if (lower.contains(".m3u8") || lower.contains(".mpd")) return false
    return SEGMENT_NOISE_TOKENS.any { lower.contains(it) }
}

/** Query parameter value, plain string parse (no Uri stub). */
fun queryParam(url: String, name: String): String? {
    val query = url.substringAfter('?', "").substringBefore('#')
    if (query.isEmpty()) return null
    for (pair in query.split("&")) {
        if (pair.substringBefore('=').equals(name, ignoreCase = true)) {
            return pair.substringAfter('=', "")
        }
    }
    return null
}

/** Effective size: reported length, else the clen parameter
 *  googlevideo URLs carry, else unknown (0). */
fun saveCandidateSize(candidate: SaveCandidate): Long =
    candidate.contentLength?.takeIf { it > 0 }
        ?: queryParam(candidate.url, "clen")?.toLongOrNull()?.takeIf { it > 0 }
        ?: 0L

/** "video", "audio", "manifest", or null, from kind, MIME, the
 *  mime query parameter, then the URL extension. */
fun saveCandidateKind(candidate: SaveCandidate): String? {
    val url = candidate.url
    if (!url.startsWith("http://") && !url.startsWith("https://")) return null
    val path = url.substringBefore('?').substringBefore('#').lowercase()
    if (path.endsWith(".m3u8") || path.endsWith(".mpd")) return "manifest"
    val mime = (candidate.mime ?: queryParam(url, "mime") ?: "")
        .replace("%2F", "/").replace("%2f", "/").lowercase()
    if (mime.contains("mpegurl") || mime.contains("dash+xml")) return "manifest"
    if (mime.startsWith("audio/")) return "audio"
    if (mime.startsWith("video/")) return "video"
    when (candidate.kind?.lowercase()) {
        "audio" -> return "audio"
        "video" -> return "video"
    }
    return when (VideoUrl.kindOf(url)) {
        VideoUrl.Kind.HLS, VideoUrl.Kind.DASH -> "manifest"
        VideoUrl.Kind.VIDEO -> "video"
        VideoUrl.Kind.AUDIO -> "audio"
        null -> null
    }
}

/** True when the candidate's own codecs already carry audio, so
 *  no separate audio file needs pairing. */
fun saveCandidateHasAudio(candidate: SaveCandidate): Boolean {
    val mime = (candidate.mime ?: queryParam(candidate.url, "mime") ?: "").lowercase()
    val codecs = queryParam(candidate.url, "codecs")?.lowercase() ?: mime
    return codecs.contains("mp4a") || codecs.contains("opus") ||
        codecs.contains("vorbis") || codecs.contains("aac")
}

/**
 * The save pick. A manifest wins first (the HLS/DASH workers
 * join it with its audio into one file, and the quality picker
 * applies). Otherwise the largest direct video, paired with the
 * largest separate audio when the video carries no audio of its
 * own — the two land as two files, stated in the summary, never
 * silently muxed. Audio-only pages save the largest audio.
 * DRM and segmented streams with no manifest or direct file in
 * the registry produce no plan; the sheet says so plainly.
 */
fun saveWhatsPlayingPlan(candidates: List<SaveCandidate>): SavePlan? {
    val usable = candidates
        .map { it.copy(url = stripRangeParams(it.url)) }
        .filter { !isSegmentNoiseUrl(it.url) && saveCandidateKind(it) != null }
        .distinctBy { it.url }
    if (usable.isEmpty()) return null
    val manifests = usable.filter { saveCandidateKind(it) == "manifest" }
    if (manifests.isNotEmpty()) {
        val pick = manifests.maxByOrNull { saveCandidateSize(it) } ?: return null
        return SavePlan(pick, null, "Stream download, joined into one file")
    }
    val videos = usable.filter { saveCandidateKind(it) == "video" }
    val audios = usable.filter { saveCandidateKind(it) == "audio" }
    if (videos.isEmpty()) {
        val pick = audios.maxByOrNull { saveCandidateSize(it) } ?: return null
        return SavePlan(pick, null, "Audio file, largest seen")
    }
    val video = videos.maxByOrNull { saveCandidateSize(it) } ?: return null
    val paired = if (saveCandidateHasAudio(video)) {
        null
    } else {
        audios.maxByOrNull { saveCandidateSize(it) }
    }
    val summary = if (paired != null) {
        "Largest video plus its separate audio file (two files)"
    } else {
        "Largest video file seen"
    }
    return SavePlan(video, paired, summary)
}

// ---- Per-site storage manager (r233) ----

/**
 * Sites the storage manager can clear: the current site first,
 * then open-tab, history, and bookmark hosts in the order seen,
 * deduplicated, capped. GeckoView's storage controller can
 * clear one host but cannot list hosts or report sizes, so the
 * list is built from sites the browser already knows and no
 * size is shown — the ceiling is stated in the UI copy.
 */
fun storageManagerHosts(
    currentHost: String,
    openHosts: List<String>,
    historyUrls: List<String>,
    bookmarkUrls: List<String>,
    cap: Int = 40,
): List<String> {
    val out = mutableListOf<String>()
    fun add(host: String) {
        val h = host.lowercase().trim()
        if (h.isNotBlank() && h !in out && out.size < cap) out += h
    }
    add(currentHost)
    openHosts.forEach { add(it) }
    historyUrls.forEach { add(BrowserDownloads.hostOfUrl(it) ?: "") }
    bookmarkUrls.forEach { add(BrowserDownloads.hostOfUrl(it) ?: "") }
    return out
}

/** Human size for a known byte count; unknown stays unsaid. */
fun formatMediaBytes(bytes: Long?): String? {
    if (bytes == null || bytes <= 0) return null
    return when {
        bytes >= 1_000_000_000L -> "%.1f GB".format(java.util.Locale.US, bytes / 1e9)
        bytes >= 1_000_000L -> "%.1f MB".format(java.util.Locale.US, bytes / 1e6)
        bytes >= 1_000L -> "%.0f KB".format(java.util.Locale.US, bytes / 1e3)
        else -> "$bytes B"
    }
}

// ---- Download quality picker (r233) ----

/** One downloadable rendition choice. Auto is the default and
 *  keeps today's behavior (largest/best the worker picks). */
data class QualityOption(
    val label: String,
    val detail: String,
    val downloadUrl: String?,
    val maxBitrate: Long,
    val isAuto: Boolean = false,
)

fun qualityLabel(width: Int?, height: Int?, bandwidth: Long): String {
    val res = when {
        height != null && height > 0 -> "${height}p"
        width != null && width > 0 -> "${width} wide"
        else -> "Stream"
    }
    val rate = if (bandwidth > 0) {
        " · " + if (bandwidth >= 1_000_000L) {
            "%.1f Mbps".format(java.util.Locale.US, bandwidth / 1e6)
        } else {
            "${bandwidth / 1000} kbps"
        }
    } else {
        ""
    }
    return res + rate
}

/** Auto plus one option per HLS variant, largest first. A
 *  variant choice downloads that variant playlist directly. */
fun hlsQualityOptions(masterUrl: String, masterText: String): List<QualityOption> {
    val variants = HlsPlaylist.variants(masterText)
    val auto = QualityOption(
        label = "Auto (largest)",
        detail = "Best quality the stream offers",
        downloadUrl = masterUrl,
        maxBitrate = 0L,
        isAuto = true,
    )
    if (variants.size < 2) return listOf(auto)
    return listOf(auto) + variants.map { variant ->
        QualityOption(
            label = qualityLabel(variant.width, variant.height, variant.bandwidth),
            detail = variant.codecs?.takeIf { it.isNotBlank() } ?: "HLS rendition",
            downloadUrl = HlsPlaylist.resolveUrl(masterUrl, variant.uri),
            maxBitrate = variant.bandwidth,
        )
    }
}

private val DASH_REPRESENTATION_RE = Regex(
    """<Representation\b([^>]*)>""", RegexOption.IGNORE_CASE,
)
private val DASH_ADAPTATION_RE = Regex(
    """<AdaptationSet\b([^>]*)>(.*?)</AdaptationSet>""",
    setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
)

private fun xmlAttr(attrs: String, name: String): String? =
    Regex("""\b$name\s*=\s*"([^"]*)"""", RegexOption.IGNORE_CASE)
        .find(attrs)?.groupValues?.get(1)

/** One DASH video representation, as the manifest declares it. */
data class DashRepresentation(
    val bandwidth: Long,
    val width: Int?,
    val height: Int?,
    val codecs: String?,
)

/** Video representations from an MPD, largest bandwidth first.
 *  Audio-only adaptation sets are skipped; a manifest with no
 *  adaptation sets falls back to every representation. */
fun dashVideoRepresentations(mpdText: String): List<DashRepresentation> {
    fun repsIn(text: String): List<DashRepresentation> =
        DASH_REPRESENTATION_RE.findAll(text).map { match ->
            val attrs = match.groupValues[1]
            DashRepresentation(
                bandwidth = xmlAttr(attrs, "bandwidth")?.toLongOrNull() ?: 0L,
                width = xmlAttr(attrs, "width")?.toIntOrNull(),
                height = xmlAttr(attrs, "height")?.toIntOrNull(),
                codecs = xmlAttr(attrs, "codecs"),
            )
        }.toList()
    val videoSets = DASH_ADAPTATION_RE.findAll(mpdText).filter { match ->
        val attrs = match.groupValues[1].lowercase()
        attrs.contains("video") || (!attrs.contains("audio") && !attrs.contains("text"))
    }.map { it.groupValues[2] }.toList()
    val reps = if (videoSets.isEmpty()) repsIn(mpdText)
    else videoSets.flatMap { repsIn(it) }
    return reps.distinctBy { Triple(it.bandwidth, it.width, it.height) }
        .sortedByDescending { it.bandwidth }
}

/** Auto plus one option per DASH video representation. A
 *  rendition choice caps the export at that bitrate; the
 *  exporter picks the best representation at or under the cap. */
fun dashQualityOptions(manifestUrl: String, mpdText: String): List<QualityOption> {
    val auto = QualityOption(
        label = "Auto (largest)",
        detail = "Best quality the stream offers",
        downloadUrl = manifestUrl,
        maxBitrate = 0L,
        isAuto = true,
    )
    val reps = dashVideoRepresentations(mpdText)
    if (reps.size < 2) return listOf(auto)
    return listOf(auto) + reps.map { rep ->
        QualityOption(
            label = qualityLabel(rep.width, rep.height, rep.bandwidth),
            detail = rep.codecs?.takeIf { it.isNotBlank() } ?: "DASH rendition",
            downloadUrl = manifestUrl,
            maxBitrate = rep.bandwidth,
        )
    }
}

/**
 * An MPD narrowed to one video rendition (r233): video
 * representations whose bandwidth is not [bandwidth] are
 * removed, audio and text sets ride along, and a BaseURL
 * pointing at the manifest's directory is inserted so
 * relative segment addresses still resolve when the narrowed
 * manifest is exported from a local file. Returns the
 * original text when no video representation matches, so a
 * manifest shape this does not understand exports as offered
 * rather than broken.
 */
fun filterDashManifest(mpdText: String, bandwidth: Long, manifestUrl: String): String {
    if (bandwidth <= 0) return mpdText
    var matched = false
    val narrowed = DASH_ADAPTATION_RE.replace(mpdText) { match ->
        val attrs = match.groupValues[1]
        val lower = attrs.lowercase()
        val isVideo = lower.contains("video") ||
            (!lower.contains("audio") && !lower.contains("text"))
        if (!isVideo) {
            match.value
        } else {
            val body = Regex(
                """<Representation\b[^>]*(?:/>|>.*?</Representation>)""",
                setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
            ).replace(match.groupValues[2]) { rep ->
                val repBandwidth = xmlAttr(rep.value, "bandwidth")?.toLongOrNull()
                if (repBandwidth == bandwidth) {
                    matched = true
                    rep.value
                } else {
                    ""
                }
            }
            "<AdaptationSet$attrs>$body</AdaptationSet>"
        }
    }
    if (!matched) return mpdText
    val base = manifestUrl.substringBefore('?').substringBefore('#')
        .substringBeforeLast('/', "")
    // Only an MPD-level BaseURL counts; representations carry
    // their own, and those resolve against the inserted one.
    if (base.isBlank() || Regex(
            """<MPD\b[^>]*>\s*<BaseURL""", RegexOption.IGNORE_CASE,
        ).containsMatchIn(narrowed)
    ) {
        return narrowed
    }
    val mpdTag = Regex("""<MPD\b[^>]*>""", RegexOption.IGNORE_CASE).find(narrowed)
        ?: return narrowed
    return narrowed.substring(0, mpdTag.range.last + 1) +
        "<BaseURL>$base/</BaseURL>" +
        narrowed.substring(mpdTag.range.last + 1)
}
