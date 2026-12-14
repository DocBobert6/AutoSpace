package app.autospace.car

/**
 * r232: pure decisions for the chrome/settings rebuild — De-AMP URL
 * rewriting (ported from Notscape Pioneer's DeAmp.kt, reworked to
 * plain string parsing so the JVM suite can pin it without
 * android.net.Uri stubs), the ETP level vocabulary, bookmarks HTML
 * import/export, the stay-here external-link memory rule, the
 * custom filter-list URL rule, the force-zoom viewport rewrite the
 * probe mirrors, and the settings inventory (every setting on
 * exactly one category page). No Android, no Compose.
 */

// ---- Settings inventory (r232) ----

/** The seven browser-settings category pages, in menu order. */
enum class BrowserSettingsCategory(val title: String, val description: String) {
    THIS_SITE("This site", "Blocking, popups, zoom, and opening this page elsewhere"),
    PRIVACY("Privacy & blocking", "Ads, trackers, cookies, extensions, and clearing data"),
    PAGE("Page & display", "Bar position, text, video, and reader display"),
    DOWNLOADS("Downloads", "How downloads run, and the downloads list"),
    SEARCH("Search", "The search engine the address bar uses"),
    LIBRARY("Library", "History, bookmarks, offline media, and newsstand"),
    BROWSER("Browser", "Tabs, closing the browser, and engine information"),
}

/**
 * Every browser setting and the one category page that owns it.
 * The unit suite pins that no id appears twice and that the
 * fullscreen-takeover pair (global default on + per-site opt-out)
 * lives on exactly one page. Contextual duplicates that are not
 * settings pages (the browser menu's Desktop site and Library
 * rows, the reader overlay's Display sheet) write the same stored
 * keys and are not listed here.
 */
val BROWSER_SETTINGS_INVENTORY: List<Pair<String, BrowserSettingsCategory>> = listOf(
    // This site
    "siteBlocking" to BrowserSettingsCategory.THIS_SITE,
    "siteCookieException" to BrowserSettingsCategory.THIS_SITE,
    "sitePopups" to BrowserSettingsCategory.THIS_SITE,
    "siteZoom" to BrowserSettingsCategory.THIS_SITE,
    "desktopSite" to BrowserSettingsCategory.THIS_SITE,
    "openOnPhone" to BrowserSettingsCategory.THIS_SITE,
    "openInApp" to BrowserSettingsCategory.THIS_SITE,
    "stayHereMemory" to BrowserSettingsCategory.THIS_SITE,
    "backgroundPlaybackSite" to BrowserSettingsCategory.THIS_SITE,
    // Privacy & blocking
    "etpLevel" to BrowserSettingsCategory.PRIVACY,
    "blockAds" to BrowserSettingsCategory.PRIVACY,
    "blockTrackers" to BrowserSettingsCategory.PRIVACY,
    "uBlockOrigin" to BrowserSettingsCategory.PRIVACY,
    "googleSearchFixer" to BrowserSettingsCategory.PRIVACY,
    "filterLists" to BrowserSettingsCategory.PRIVACY,
    "customFilterList" to BrowserSettingsCategory.PRIVACY,
    "blockedCounts" to BrowserSettingsCategory.PRIVACY,
    "myRules" to BrowserSettingsCategory.PRIVACY,
    "popupStrict" to BrowserSettingsCategory.PRIVACY,
    "deAmp" to BrowserSettingsCategory.PRIVACY,
    "gpc" to BrowserSettingsCategory.PRIVACY,
    "acceptCookies" to BrowserSettingsCategory.PRIVACY,
    "blockThirdPartyCookies" to BrowserSettingsCategory.PRIVACY,
    "sessionOnlyCookies" to BrowserSettingsCategory.PRIVACY,
    "domStorage" to BrowserSettingsCategory.PRIVACY,
    "httpsOnly" to BrowserSettingsCategory.PRIVACY,
    "httpsExceptions" to BrowserSettingsCategory.PRIVACY,
    "deleteOnExit" to BrowserSettingsCategory.PRIVACY,
    "clearBrowsingData" to BrowserSettingsCategory.PRIVACY,
    "siteStorageManager" to BrowserSettingsCategory.PRIVACY,
    // Page & display
    "barPosition" to BrowserSettingsCategory.PAGE,
    "textSize" to BrowserSettingsCategory.PAGE,
    "forceZoom" to BrowserSettingsCategory.PAGE,
    "reducedMotion" to BrowserSettingsCategory.PAGE,
    "autoplay" to BrowserSettingsCategory.PAGE,
    "openLinksNewTab" to BrowserSettingsCategory.PAGE,
    "videoPopupGlobal" to BrowserSettingsCategory.PAGE,
    "videoPopupSite" to BrowserSettingsCategory.PAGE,
    "fullscreenTakeoverGlobal" to BrowserSettingsCategory.PAGE,
    "fullscreenTakeoverSite" to BrowserSettingsCategory.PAGE,
    "readerTheme" to BrowserSettingsCategory.PAGE,
    "readerFont" to BrowserSettingsCategory.PAGE,
    "readerFontSize" to BrowserSettingsCategory.PAGE,
    "readerLineSpacing" to BrowserSettingsCategory.PAGE,
    "backgroundPlaybackSites" to BrowserSettingsCategory.PAGE,
    // Downloads
    "segmentedDownloads" to BrowserSettingsCategory.DOWNLOADS,
    "wifiOnlyDownloads" to BrowserSettingsCategory.DOWNLOADS,
    "downloadsList" to BrowserSettingsCategory.DOWNLOADS,
    // Search
    "searchEngine" to BrowserSettingsCategory.SEARCH,
    "customSearchTemplate" to BrowserSettingsCategory.SEARCH,
    // Library
    "historyList" to BrowserSettingsCategory.LIBRARY,
    "bookmarksList" to BrowserSettingsCategory.LIBRARY,
    "offlineLibrary" to BrowserSettingsCategory.LIBRARY,
    "newsstandList" to BrowserSettingsCategory.LIBRARY,
    "bookmarksImportExport" to BrowserSettingsCategory.LIBRARY,
    // Browser
    "tabsList" to BrowserSettingsCategory.BROWSER,
    "closeBrowser" to BrowserSettingsCategory.BROWSER,
    "engineAbout" to BrowserSettingsCategory.BROWSER,
)

// ---- ETP level (r232) ----

/** Stored ETP level keys; Strict is the default, as hardcoded before. */
fun etpLevelFromStored(raw: String?): String = when (raw) {
    "basic", "off" -> raw
    else -> "strict"
}

fun etpLevelLabel(level: String): String = when (etpLevelFromStored(level)) {
    "basic" -> "Basic"
    "off" -> "Off"
    else -> "Strict"
}

// ---- De-AMP (r232, ported from Pioneer DeAmp.kt) ----

private val AMP_TRACKING_PARAMS = setOf("amp_js_v", "amp_gsa")

private val GOOGLE_SEARCH_HOST =
    Regex("""^([a-z0-9-]+\.)*google\.[a-z]{2,}(\.[a-z]{2})?$""")

private data class ParsedUrl(
    val scheme: String,
    val authority: String,
    val host: String,
    val path: String,
    val query: String?,
    val fragment: String?,
)

private fun parseHttpUrl(raw: String): ParsedUrl? {
    val trimmed = raw.trim()
    val schemeEnd = trimmed.indexOf("://")
    if (schemeEnd <= 0) return null
    val scheme = trimmed.substring(0, schemeEnd).lowercase()
    if (scheme != "http" && scheme != "https") return null
    if (trimmed.any { it == ' ' || it == '\n' || it == '\t' }) return null
    var rest = trimmed.substring(schemeEnd + 3)
    var fragment: String? = null
    val hash = rest.indexOf('#')
    if (hash >= 0) {
        fragment = rest.substring(hash + 1)
        rest = rest.substring(0, hash)
    }
    var query: String? = null
    val q = rest.indexOf('?')
    if (q >= 0) {
        query = rest.substring(q + 1)
        rest = rest.substring(0, q)
    }
    val slash = rest.indexOf('/')
    val authority = if (slash >= 0) rest.substring(0, slash) else rest
    val path = if (slash >= 0) rest.substring(slash) else ""
    if (authority.isBlank()) return null
    val hostPort = authority.substringAfter('@')
    val host = if (hostPort.startsWith("[")) {
        hostPort.substringAfter('[').substringBefore(']').lowercase()
    } else {
        hostPort.substringBefore(':').lowercase()
    }
    if (host.isBlank()) return null
    return ParsedUrl(scheme, authority, host, path, query, fragment)
}

private fun stripAmpParams(encodedQuery: String?): String? {
    if (encodedQuery.isNullOrEmpty()) return encodedQuery
    val kept = encodedQuery.split("&").filter { pair ->
        val eq = pair.indexOf('=')
        val name = if (eq < 0) pair else pair.substring(0, eq)
        val value = if (eq < 0) "" else pair.substring(eq + 1)
        when (name) {
            "amp" -> value !in setOf("", "1", "true", "yes")
            "output" -> value != "amp"
            in AMP_TRACKING_PARAMS -> false
            else -> true
        }
    }
    return if (kept.isEmpty()) null else kept.joinToString("&")
}

private fun buildAmpUrl(
    scheme: String,
    authority: String,
    path: String,
    query: String?,
    fragment: String?,
): String {
    val sb = StringBuilder()
    sb.append(scheme).append("://").append(authority)
    sb.append(if (path.isEmpty()) "/" else path)
    if (!query.isNullOrEmpty()) sb.append('?').append(query)
    if (!fragment.isNullOrEmpty()) sb.append('#').append(fragment)
    return sb.toString()
}

/**
 * The canonical URL for an AMP URL, or null when [raw] is not an
 * AMP URL. Pioneer logic, unchanged: Google AMP cache forms, the
 * Google AMP viewer, and publisher trailing /amp plus amp query
 * parameters. A bare /amp section page and a middle /amp segment
 * are left alone. Never throws.
 */
fun deAmpUrl(raw: String): String? {
    if (raw.isBlank()) return null
    val uri = parseHttpUrl(raw) ?: return null
    val host = uri.host
    val encodedPath = uri.path

    // 1. Google AMP cache.
    if (host == "cdn.ampproject.org" || host.endsWith(".cdn.ampproject.org")) {
        val parts = encodedPath.split("/").filter { it.isNotEmpty() }
        if (parts.size >= 3 && (parts[0] == "c" || parts[0] == "v")) {
            var idx = 1
            var secure = false
            if (parts[1] == "s") {
                secure = true
                idx = 2
            }
            if (parts.size > idx) {
                val realHost = parts[idx]
                val rest = parts.drop(idx + 1)
                val path = if (rest.isEmpty()) "/" else "/" + rest.joinToString("/")
                return buildAmpUrl(
                    if (secure) "https" else "http",
                    realHost, path, stripAmpParams(uri.query), uri.fragment,
                )
            }
        }
        return null
    }

    // 2. Google AMP viewer: /amp/s/<host>/<path>.
    if (GOOGLE_SEARCH_HOST.matches(host)) {
        val parts = encodedPath.split("/").filter { it.isNotEmpty() }
        if (parts.size >= 3 && parts[0] == "amp" && parts[1] == "s") {
            val realHost = parts[2]
            val rest = parts.drop(3)
            val path = if (rest.isEmpty()) "/" else "/" + rest.joinToString("/")
            return buildAmpUrl(
                "https", realHost, path, stripAmpParams(uri.query), uri.fragment,
            )
        }
    }

    // 3. Publisher AMP: trailing /amp, ?amp=1, ?output=amp.
    var path = encodedPath
    var changed = false
    if ((path.endsWith("/amp") || path.endsWith("/amp/")) &&
        path != "/amp" && path != "/amp/"
    ) {
        path = path.removeSuffix("/").removeSuffix("/amp")
        if (path.isEmpty()) path = "/"
        changed = true
    }
    val query = stripAmpParams(uri.query)
    if (query != uri.query) changed = true
    if (!changed) return null
    return buildAmpUrl(uri.scheme, uri.authority, path, query, uri.fragment)
}

/** De-AMP applied only while its setting is on; otherwise identity. */
fun deAmpIfEnabled(raw: String, enabled: Boolean): String =
    if (!enabled) raw else deAmpUrl(raw) ?: raw

// ---- Stay-here external-link memory (r232) ----

/**
 * Whether an external-scheme link from [pageHost] should ask first.
 * A remembered host never asks again; a blank host (start page)
 * always asks, because there is no site to remember.
 */
fun externalSchemeAskNeeded(pageHost: String, rememberedHosts: Set<String>): Boolean =
    pageHost.isBlank() || pageHost.lowercase() !in rememberedHosts

// ---- Custom filter-list URL (r232) ----

/** A custom filter list must be a plain https URL with a host. */
fun customFilterListUrlValid(raw: String): Boolean {
    val parsed = parseHttpUrl(raw.trim()) ?: return false
    return parsed.scheme == "https" && parsed.host.contains('.')
}

// ---- Force zoom viewport rewrite (r232; probe mirrors this) ----

/**
 * The viewport meta content with the site's zoom lock removed:
 * maximum-scale and minimum-scale dropped, user-scalable forced
 * to yes. Everything else rides along verbatim, in order.
 */
fun forceZoomViewportContent(content: String): String {
    val kept = content.split(",").map { it.trim() }.filter { part ->
        val name = part.substringBefore('=').trim().lowercase()
        part.isNotEmpty() && name != "maximum-scale" &&
            name != "minimum-scale" && name != "user-scalable"
    }
    return (kept + "user-scalable=yes").joinToString(", ")
}

// ---- Copy page URL (r232) ----

/** Copy page URL is offered only for a real loaded page. */
fun copyPageUrlApplies(url: String, isStartPage: Boolean): Boolean =
    !isStartPage && (url.startsWith("http://") || url.startsWith("https://"))

// ---- Bookmarks HTML import/export (r232) ----

private fun htmlEscape(raw: String): String = raw
    .replace("&", "&amp;")
    .replace("<", "&lt;")
    .replace(">", "&gt;")
    .replace("\"", "&quot;")

private fun htmlUnescape(raw: String): String = raw
    .replace("&lt;", "<")
    .replace("&gt;", ">")
    .replace("&quot;", "\"")
    .replace("&#39;", "'")
    .replace("&apos;", "'")
    .replace("&amp;", "&")

/** Netscape bookmark-file HTML, the format every browser imports. */
fun bookmarksToHtml(bookmarks: List<SavedPage>): String = buildString {
    append("<!DOCTYPE NETSCAPE-Bookmark-file-1>\n")
    append("<!-- AutoSpace bookmarks -->\n")
    append("<META HTTP-EQUIV=\"Content-Type\" CONTENT=\"text/html; charset=UTF-8\">\n")
    append("<TITLE>Bookmarks</TITLE>\n<H1>Bookmarks</H1>\n<DL><p>\n")
    for (page in bookmarks) {
        append("    <DT><A HREF=\"")
        append(htmlEscape(page.url))
        append("\">")
        append(htmlEscape(page.title.ifBlank { page.url }))
        append("</A>\n")
    }
    append("</DL><p>\n")
}

private val BOOKMARK_LINK_RE =
    Regex("""(?is)<a\s+[^>]*href\s*=\s*(?:"([^"]*)"|'([^']*)')[^>]*>(.*?)</a>""")

/**
 * Bookmarks from Netscape HTML (any browser's export). Only
 * http(s) links count; folder structure is flattened, tags inside
 * a title are stripped, entities decoded. Duplicates inside the
 * file collapse to the first occurrence.
 */
fun bookmarksFromHtml(html: String): List<SavedPage> {
    val out = mutableListOf<SavedPage>()
    val seen = mutableSetOf<String>()
    for (match in BOOKMARK_LINK_RE.findAll(html)) {
        val url = htmlUnescape(match.groupValues[1].ifBlank { match.groupValues[2] }).trim()
        if (!url.startsWith("http://") && !url.startsWith("https://")) continue
        if (!seen.add(url)) continue
        val title = htmlUnescape(
            match.groupValues[3].replace(Regex("(?is)<[^>]+>"), ""),
        ).trim()
        out += SavedPage(url, title)
    }
    return out
}

/**
 * Import merge: existing bookmarks keep their place and title;
 * imported pages append only when their URL is new. Capped like
 * every other bookmark write.
 */
fun mergeImportedBookmarks(
    existing: List<SavedPage>,
    imported: List<SavedPage>,
    cap: Int,
): List<SavedPage> {
    val seen = existing.map { it.url }.toMutableSet()
    val merged = existing.toMutableList()
    for (page in imported) {
        if (merged.size >= cap) break
        if (seen.add(page.url)) merged += page
    }
    return merged
}

// ---- Overlay-penetrating long-press media (r232; probe mirrors) ----

/** One element in a hit-test stack, top first, as the probe reports it. */
data class HitStackEntry(
    val tag: String,
    val transparent: Boolean,
    val mediaUrl: String?,
)

/**
 * The media URL under a long press: the first video/audio in the
 * stack, but only when everything above it is transparent (a
 * see-through overlay). An opaque element above the media means
 * the press landed on that element, not the media behind it.
 */
fun mediaUnderTransparentOverlay(stack: List<HitStackEntry>): String? {
    for (entry in stack) {
        val tag = entry.tag.uppercase()
        if (tag == "VIDEO" || tag == "AUDIO") {
            val url = entry.mediaUrl?.trim().orEmpty()
            return url.takeIf {
                it.startsWith("http://") || it.startsWith("https://")
            }
        }
        if (!entry.transparent) return null
    }
    return null
}
