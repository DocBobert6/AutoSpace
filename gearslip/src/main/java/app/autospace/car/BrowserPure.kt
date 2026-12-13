package app.autospace.car

import android.net.http.SslError

/**
 * r229: the browser's pure decision helpers, carried over verbatim
 * from the WebView shell — popup policy, permission naming, file
 * chooser results, certificate wording, HTTPS upgrade/warn rules.
 * Unit tests pin these; the Gecko delegates in GeckoBrowser.kt
 * apply the same rules at the engine boundary. There is still no
 * certificate proceed path anywhere.
 */

internal fun sameClassSwipeTarget(
    isPrivateFlags: List<Boolean>,
    activeIndex: Int,
    moveNext: Boolean,
): Int? {
    if (activeIndex !in isPrivateFlags.indices) return null
    val wanted = isPrivateFlags[activeIndex]
    val step = if (moveNext) 1 else -1
    var i = activeIndex + step
    while (i in isPrivateFlags.indices) {
        if (isPrivateFlags[i] == wanted) return i
        i += step
    }
    return null
}

// Phase 3 (r188): how many tabs sit in the active tab's class
// (normal or private) -- Mariner's rule (TabList.classCount). The bar
// tab button and the switcher title show this, not the total. An
// out-of-range active index falls back to the total, the old display.
internal fun tabClassCount(
    isPrivateFlags: List<Boolean>,
    activeIndex: Int,
): Int {
    if (activeIndex !in isPrivateFlags.indices) return isPrivateFlags.size
    val wanted = isPrivateFlags[activeIndex]
    return isPrivateFlags.count { it == wanted }
}

// r202 (compat findings 1+6): the popup-allow decision, Mariner's
// rule — strict off lets every popup through as a real tab; strict
// on lets through only a per-site Allow. A per-site Block is decided
// before this is ever consulted (silenced entirely, no notice).
internal fun popupAllowed(popupStrict: Boolean, setting: BrowserStore.PopupSetting): Boolean =
    !popupStrict || setting == BrowserStore.PopupSetting.ALLOW

// r206 (compat finding 7): the site-permission decision, Mariner's
// rule — the pure seams, pinned by BrowserPermissionsTest.

/** The WebView resources a page asked for, as the names Mariner uses. */
internal fun permissionResourceNames(resources: Array<String>): List<String> =
    resources.mapNotNull { res ->
        when (res) {
            android.webkit.PermissionRequest.RESOURCE_VIDEO_CAPTURE -> "camera"
            android.webkit.PermissionRequest.RESOURCE_AUDIO_CAPTURE -> "microphone"
            else -> null
        }
    }

/** Only resources the app can actually grant: camera drops out
 *  while android.permission.CAMERA is not declared in the
 *  manifest (r206 blocker — one word flips it once declared). */
internal fun grantablePermissionResources(wanted: List<String>, cameraDeclared: Boolean): List<String> =
    if (cameraDeclared) wanted else wanted.filter { it != "camera" }

/** Split the wanted resources by their stored per-site decision. */
internal data class PermissionDecisionSplit(
    val allowed: List<String>,
    val asked: List<String>,
    val denied: List<String>,
)

internal fun splitPermissionDecisions(
    wanted: List<String>,
    decisions: List<String>,
): PermissionDecisionSplit {
    val allowed = mutableListOf<String>()
    val asked = mutableListOf<String>()
    val denied = mutableListOf<String>()
    wanted.forEachIndexed { i, resource ->
        when (decisions.getOrNull(i)) {
            "allow" -> allowed.add(resource)
            "deny" -> denied.add(resource)
            else -> asked.add(resource)
        }
    }
    return PermissionDecisionSplit(allowed, asked, denied)
}

/** The prompt's resource names, as the driver reads them. */
internal fun permissionPromptLabel(resource: String): String =
    when (resource) {
        "camera" -> "your camera"
        "microphone" -> "your microphone"
        else -> "your location"
    }

/** The file picker's answer: the clip URIs when the page asked for
 *  several, else the single picked URI; null when the pick was
 *  cancelled or picked nothing. */
internal fun fileChooserResultUris(
    resultCode: Int,
    singleUri: String?,
    clipUris: List<String>,
): List<String>? {
    if (resultCode != android.app.Activity.RESULT_OK) return null
    return when {
        clipUris.isNotEmpty() -> clipUris
        singleUri != null -> listOf(singleUri)
        else -> null
    }
}

// Phase 6 (r186): the local suggestions card — matches from this
// device's own bookmarks and history only; nothing is sent anywhere.
// Shared by the address pill and the start-page search. Bookmark
// matches wear a star; history matches wear a history glyph. The card
// caps its height and scrolls, so six rows never crowd the keyboard
// off a short frame. Tapping a row opens the page; the card never
// navigates on its own.

internal fun certErrorMessage(primaryError: Int, host: String): String = when (primaryError) {
    SslError.SSL_EXPIRED -> "The certificate for $host has expired."
    SslError.SSL_NOTYETVALID -> "The certificate for $host isn't valid yet."
    SslError.SSL_IDMISMATCH -> "The certificate doesn't match the site name $host."
    SslError.SSL_UNTRUSTED -> "The certificate for $host isn't trusted by this device."
    SslError.SSL_DATE_INVALID -> "The certificate's dates are invalid — the device clock may be wrong."
    else -> "The certificate for $host couldn't be verified."
}

/**
 * r204 (compat finding 4): the plain-http version of an https URL,
 * for the cert page's ask-first fallback. Null for anything that
 * is not an https URL.
 */
internal fun httpFallbackFor(url: String): String? =
    if (url.startsWith("https://")) "http://" + url.substringAfter("https://") else null

/**
 * r204 (compat finding 4): whether the cert page may offer the
 * plain-http fallback for [host] — Mariner S-m2: a host this tab
 * has already loaded over HTTPS never falls back. An empty host
 * never offers it either.
 */
internal fun certHttpFallbackAllowed(host: String, httpsSeenHosts: Set<String>): Boolean =
    host.isNotEmpty() && host !in httpsSeenHosts

/**
 * The user agent the page in [tab] actually wears (r203): the
 * WebView's own string — the desktop constant on a desktop tab,
 * the WebView default on a mobile tab. Null while the tab has no
 * WebView yet (a start page); the download then falls back to the
 * default mobile agent.
 */
internal fun isAnchorLink(currentUrl: String, targetUrl: String): Boolean {
    if (currentUrl.isBlank() || targetUrl.isBlank()) return false
    if (currentUrl.substringBefore('#') != targetUrl.substringBefore('#')) return false
    return '#' in currentUrl || '#' in targetUrl
}

/**
 * r199 (adblock A4): HTTPS-first upgrade, Mariner's httpsUpgradeFor
 * shape as pure string logic so unit tests can pin it down
 * (android.net.Uri is a stub on the JVM test classpath). Returns the
 * https:// version of an http:// URL, or null when no upgrade should
 * be attempted: local addresses (localhost, *.local, bare IPv4 —
 * home-network devices are usually http-only) and hosts that already
 * failed an upgrade in this tab are left alone. The path, query and
 * fragment ride along untouched.
 */
internal fun httpsUpgradeFor(httpOnlyHosts: Set<String>, raw: String): String? {
    if (!raw.startsWith("http://")) return null
    val host = httpsHostOf(raw)
    if (host.isEmpty()) return null
    if (host == "localhost" || host.endsWith(".local")) return null
    if (host in httpOnlyHosts) return null
    if (host.matches(Regex("""\d{1,3}(\.\d{1,3}){3}"""))) return null
    return "https://" + raw.substringAfter("http://")
}

/**
 * Pure host extraction for an http(s) URL, string-based so tests can
 * use it: the authority up to /, ? or #, with userinfo and port
 * stripped, lowercased. Bracketed IPv6 literals unwrap to the bare
 * address.
 */
internal fun httpsHostOf(raw: String): String {
    val afterScheme = raw.substringAfter("://", "")
    if (afterScheme.isEmpty()) return ""
    val authority = afterScheme.substringBefore('/').substringBefore('?').substringBefore('#')
    val hostPort = authority.substringAfter('@')
    if (hostPort.startsWith("[")) return hostPort.substringAfter('[').substringBefore(']').lowercase()
    return hostPort.substringBefore(':').lowercase()
}

/**
 * Pure HTTPS-only interstitial decision: a still-plain-http target
 * warns when the mode is on, the host has no one-time allowance
 * this session and no stored exception. An excepted host's normal
 * http load never warns.
 */
internal fun httpsWarnNeeded(
    httpsOnly: Boolean,
    onceHosts: Set<String>,
    exceptionsRaw: String,
    target: String,
): Boolean {
    if (!httpsOnly || !target.startsWith("http://")) return false
    val host = httpsHostOf(target)
    if (host.isEmpty() || host in onceHosts) return false
    return !BrowserStore.isHttpsException(exceptionsRaw, host)
}

/**
 * r192 (parity G1): app-controlled navigations load with the Sec-GPC: 1
 * header when Global Privacy Control is on, exactly as Mariner attaches
 * it on navigations the app controls. The header rides only the initial
 * request of the load — in-page navigations and subresources rely on the
 * navigator.globalPrivacyControl flag from the document-start script
 * instead, because header injection for subresources is not feasible
 * without refetching. The toggle is read fresh on every navigation, so
 * flipping it applies to the next load (the DOM flag, registered once
 * per WebView, applies to new tabs). File-level, not a composable local,
 * so BrowserClient can use it too — the open-in-app fallback loads from
 * shouldOverrideUrlLoading.
 */
