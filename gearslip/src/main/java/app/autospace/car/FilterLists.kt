package app.autospace.car

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * r85 — the Android half of the filter engine: downloading the
 * filter lists, caching them under filesDir/filters, parsing them
 * on a background thread, and exposing the observable state the
 * browser settings menu reads (updating / rule count / updated
 * date / blocked-this-session count). The pure parse + match
 * rules live in FilterEngine; this object only does I/O.
 *
 * List set — Mariner's, unchanged (same URLs, same order):
 * EasyList, EasyPrivacy, StevenBlack hosts, AdGuard Tracking
 * Protection (3.txt), AdGuard Mobile Ads (11.txt), uBlockOrigin
 * uAssets filters.txt, AdGuard Base (2.txt) last.
 *
 * Refresh trigger, exactly as Mariner's: [initAsync] loads the
 * disk cache, then refreshes in the background when any list file
 * is missing or the newest file is older than 24 hours; the
 * settings menu's "Update now" button refreshes on demand. List
 * updates NEVER block a page load — every download and parse runs
 * on a worker thread, and the live rule set only swaps when a
 * full parse succeeds.
 *
 * Deliberate deltas from Mariner, each with its reason:
 * - No binary compiled.bin cache in v1: Mariner's fingerprint +
 *   binary cache exists to dodge a cold-start parse cost. The
 *   parse runs on a background thread at browser entry, never on
 *   the navigation path, so the cache buys nothing the driver
 *   can feel and costs a whole second persistence format. Text
 *   parse only; revisit only if a cold-start trace shows a cost.
 * - The hosts-format list is selected by an explicit isHosts flag
 *   on its entry, not by its position (Mariner keys it on index
 *   2) — a future list reorder can never silently mis-parse it.
 * - One init per process: Mariner spawns a thread per initAsync
 *   call; AutoSpace guards with [started] so repeated browser
 *   entries cannot stack refresh threads.
 * - The download User-Agent identifies AutoSpace, not Mariner.
 * - State is StateFlow (the menu collects it) rather than
 *   Mariner's Compose mutableState; [updating] is an
 *   AtomicBoolean so a background refresh and a manual "Update
 *   now" tap cannot interleave.
 */
object FilterLists {

    private data class FilterListSource(
        val url: String,
        val fileName: String,
        val isHostsFormat: Boolean,
        // r197 (adblock A2): which category this list's rules
        // count as — Mariner's categoryForList by list index.
        val category: Int = FilterEngine.CAT_ADS,
        // r232: the driver's own list may be small; the built-in
        // lists keep their large-file sanity floor. Last, so the
        // built-in positional category arguments never shift.
        val isCustom: Boolean = false,
    )

    private val sources = listOf(
        FilterListSource(
            "https://easylist.to/easylist/easylist.txt",
            "easylist.txt", false,
        ),
        FilterListSource(
            "https://easylist.to/easylist/easyprivacy.txt",
            "easyprivacy.txt", false,
            // r197 (adblock A2): tracker list — its rules count as trackers.
            FilterEngine.CAT_TRACKER,
        ),
        // Hosts-format blocklist (adware/malware domains). Fills
        // the long-tail ad-network gaps the ABP lists only cover
        // with path rules.
        FilterListSource(
            "https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts",
            "hosts.txt", true,
        ),
        // AdGuard Tracking Protection — the trackers EasyPrivacy misses.
        FilterListSource(
            "https://filters.adtidy.org/extension/ublock/filters/3.txt",
            "adguard-tracking.txt", false,
            // r197 (adblock A2): tracker list — its rules count as trackers.
            FilterEngine.CAT_TRACKER,
        ),
        // AdGuard Mobile Ads — in-app/mobile-web ad networks.
        FilterListSource(
            "https://filters.adtidy.org/extension/ublock/filters/11.txt",
            "adguard-mobile.txt", false,
        ),
        // uBlock Origin's own filters — extra annoyance/ad coverage
        // in the same ABP syntax this engine compiles.
        FilterListSource(
            "https://raw.githubusercontent.com/uBlockOrigin/uAssets/master/filters/filters.txt",
            "ublock-filters.txt", false,
        ),
        // AdGuard Base — AdGuard's flagship list. Last, so the
        // set never shifts under a cached install.
        FilterListSource(
            "https://filters.adtidy.org/extension/ublock/filters/2.txt",
            "adguard-base.txt", false,
        ),
    )

    /**
     * r232: the built-in set plus the driver's custom filter-list
     * URL when one is stored and valid. The custom list caches as
     * custom.txt, parses as ABP syntax in the ads category, and
     * rides the same download, rollback, and refresh path.
     */
    private fun sourcesFor(context: Context): List<FilterListSource> {
        val custom = BrowserStore.customFilterListUrl(context)
        if (!customFilterListUrlValid(custom)) return sources
        return sources + FilterListSource(
            custom, "custom.txt", false,
            isCustom = true,
            category = FilterEngine.CAT_ADS,
        )
    }

    private const val STALE_MS = 24L * 3600 * 1000

    /** True while a refresh is downloading or parsing. */
    private val updatingFlag = AtomicBoolean(false)
    private val updatingFlow = MutableStateFlow(false)
    val updating: StateFlow<Boolean> = updatingFlow

    /** Compiled rule count (flat hosts + scoped rules), for the
     *  settings status line. 0 until the first lists load. */
    private val ruleCountFlow = MutableStateFlow(0)
    val ruleCount: StateFlow<Int> = ruleCountFlow

    /** Newest list-file mtime, for the settings status line. 0
     *  until the first lists load. */
    private val updatedAtFlow = MutableStateFlow(0L)
    val updatedAt: StateFlow<Long> = updatedAtFlow

    /** Subresources blocked since this process started. Session
     *  only, never persisted — a count across drives would need
     *  its own storage story and would overstate what the driver
     *  asked for. */
    private val blockedAtomic = AtomicLong(0L)
    private val blockedFlow = MutableStateFlow(0L)
    val blockedCount: StateFlow<Long> = blockedFlow

    /** r197 (adblock A2): session totals by category
     *  [ads, trackers, other], for the Blocked detail page. */
    private val blockedByCategoryFlow = MutableStateFlow(listOf(0L, 0L, 0L))
    val blockedByCategory: StateFlow<List<Long>> = blockedByCategoryFlow

    /** r197 (adblock A2): per-tab counts by category
     *  [ads, trackers, other], keyed by tab id. */
    private val blockedPerTabFlow = MutableStateFlow(emptyMap<Int, List<Long>>())
    val blockedPerTabCategories: StateFlow<Map<Int, List<Long>>> = blockedPerTabFlow

    /** r197 (adblock A2): recent blocked hosts per tab,
     *  most recent first with their category. */
    private val blockedRecentFlow = MutableStateFlow(emptyMap<Int, List<Pair<String, Int>>>())
    val blockedRecent: StateFlow<Map<Int, List<Pair<String, Int>>>> = blockedRecentFlow

    /** r197 (adblock A2): per-day history, newest first —
     *  persisted days plus today's counts, Mariner's shape. */
    private val blockedHistoryFlow = MutableStateFlow(emptyMap<String, List<Long>>())
    val blockedHistory: StateFlow<Map<String, List<Long>>> = blockedHistoryFlow

    /** Mariner's P-m10 throttle, for the history flow only:
     *  publishing a map copy on every blocked request would
     *  recompose the detail page per request. */
    private val lastHistoryPublish = AtomicLong(0)

    /**
     * r221 (audit P-03): the same shape for the three derived blocked
     * flows (by category, per tab, recent hosts): publishing their map
     * copies on every blocked request recomposes the detail sheet per
     * request. The session total (blockedFlow) is a single Long and
     * stays immediate. The throttle is 250 ms; the sheet forces one
     * refresh when it opens, so it never shows stale counts.
     */
    private const val DERIVED_PUBLISH_MS = 250L
    private val lastDerivedPublish = AtomicLong(0)

    @Volatile private var started = false

    private fun dir(context: Context) =
        File(context.filesDir, "filters").apply { mkdirs() }

    /** Loads the disk cache, then refreshes in the background when
     *  any list file is missing or the newest file is older than
     *  24 hours. Safe to call on every browser entry; only the
     *  first call per process does anything. */
    fun initAsync(context: Context) {
        if (started) return
        started = true
        // The bundled host list is the offline fallback and must be
        // live before any subresource is checked — set synchronously
        // here, not on the worker thread, so the first page load
        // already has it even while lists are still parsing.
        FilterEngine.builtinHosts = BrowserFilter.builtinHosts
        val appCtx = context.applicationContext
        Thread {
            loadFromDisk(appCtx)
            val d = dir(appCtx)
            val missing = sourcesFor(appCtx).any { !File(d, it.fileName).exists() }
            val stale = updatedAtFlow.value == 0L ||
                System.currentTimeMillis() - updatedAtFlow.value > STALE_MS
            if (stale || missing) refresh(appCtx)
        }.start()
    }

    /** Manual refresh from the settings menu's "Update now" button. */
    fun refreshAsync(context: Context) {
        val appCtx = context.applicationContext
        Thread { refresh(appCtx) }.start()
    }

    /**
     * r232: re-parse the disk cache without downloading — used when
     * the custom filter-list URL is cleared, so its rules leave the
     * live set at once instead of lingering until the next refresh.
     */
    fun reloadFromDiskAsync(context: Context) {
        val appCtx = context.applicationContext
        Thread { loadFromDisk(appCtx) }.start()
    }

    /** Re-reads the driver's own rules from BrowserStore into the
     *  engine. Called at browser entry and after every rule edit,
     *  so an edit takes effect without restarting the browser. */
    fun syncUserRules(context: Context) {
        FilterEngine.userNetRules =
            UserBlockRules.parseNet(BrowserStore.userNetRaw(context))
        FilterEngine.userCosmeticRules =
            UserBlockRules.parseCosmetic(BrowserStore.userCosmeticRaw(context))
        // The userCosmeticRules setter clears the engine's
        // per-host CSS cache, so a cosmetic edit never serves a
        // stale sheet.
    }

    /**
     * r221 (audit P-02): the blocking config, parsed once and cached in
     * memory — the per-site exception host set plus the two toggles. The
     * request path (shouldInterceptRequest) used to decode the host set
     * and read both toggles from prefs on every subresource; now it reads
     * this snapshot. Invalidated on every write of the three keys, so a
     * flipped toggle is never silently ignored.
     */
    data class BlockingConfig(
        val siteBlockingOff: Set<String>,
        val blockAds: Boolean,
        val blockTrackers: Boolean,
    )

    @Volatile private var cachedBlockingConfig: BlockingConfig? = null

    /** The cached blocking config, parsed from prefs on the first call. */
    fun blockingConfig(context: Context): BlockingConfig =
        cachedBlockingConfig ?: blockingConfigFor(
            BrowserStore.siteBlockingOffHosts(context),
            BrowserStore.blockAds(context),
            BrowserStore.blockTrackers(context),
        ).also { cachedBlockingConfig = it }

    /** Pure construction of a [BlockingConfig], so the unit tests can pin
     *  the snapshot without a Context. */
    internal fun blockingConfigFor(
        siteBlockingOff: Set<String>,
        blockAds: Boolean,
        blockTrackers: Boolean,
    ): BlockingConfig = BlockingConfig(siteBlockingOff, blockAds, blockTrackers)

    /** Drops the cached blocking config; called from every writer of the
     *  three blocking keys (BrowserStore.setBlockAds, setBlockTrackers,
     *  setSiteBlockingOff). */
    fun invalidateBlockingConfig() {
        cachedBlockingConfig = null
    }

    /** Test seam: the cached config, so the unit tests can pin the cache
     *  and the invalidation without a Context. */
    internal fun cachedBlockingConfigForTest(): BlockingConfig? = cachedBlockingConfig

    /** Test seam: install a config directly, mirroring the production path. */
    internal fun setCachedBlockingConfigForTest(config: BlockingConfig?) {
        cachedBlockingConfig = config
    }

    /** Records one blocked subresource against its tab and
     *  category (r197, adblock A2): Mariner's noteBlockedFor
     *  shape — session total, per-tab and per-category counts,
     *  recent hosts, and the per-day history (non-private tabs
     *  only; a private block counts in the session totals but
     *  never reaches the persisted history). */
    fun noteBlockedFor(tabId: Int, category: Int, host: String, isPrivate: Boolean) {
        blockedFlow.value = blockedAtomic.incrementAndGet()
        FilterEngine.noteBlockedFor(tabId, category, host, isPrivate)
        publishDerivedThrottled()
        publishHistoryThrottled()
    }

    /** A navigation resets the tab's count, Mariner's shape. */
    fun resetTabCount(tabId: Int) {
        FilterEngine.resetTabCount(tabId)
        // A navigation is infrequent: publish at once, unthrottled.
        publishDerived()
    }

    /** Total blocked on this tab since its last navigation. */
    fun blockedCountFor(tabId: Int): Long = FilterEngine.blockedCountFor(tabId)

    /** Loads the persisted per-day history at browser entry. */
    fun loadBlockedHistory(context: Context) {
        FilterEngine.blockedHistory.load(BrowserStore.blockedHistoryRaw(context))
        blockedHistoryFlow.value = FilterEngine.blockedHistory.snapshot()
    }

    /** Persists today's blocked-count history when leaving the
     *  browser — Mariner flushes on app pause; AutoSpace's
     *  browser session ends here. No-op when nothing changed. */
    fun flushBlockedHistory(context: Context) {
        FilterEngine.blockedHistory.flush()?.let { snap ->
            BrowserStore.setBlockedHistory(context, snap)
            blockedHistoryFlow.value = FilterEngine.blockedHistory.snapshot()
        }
    }

    private fun recentSnapshot(): Map<Int, List<Pair<String, Int>>> =
        FilterEngine.perTabBlocked().keys.associateWith { FilterEngine.recentBlockedHosts(it) }

    /** Pure throttle decision for the derived blocked flows, so the unit
     *  tests can pin the 250 ms boundary without a clock. */
    internal fun shouldPublishDerived(now: Long, last: Long): Boolean =
        now - last >= DERIVED_PUBLISH_MS

    /** Publishes the three derived blocked flows, at most once per
     *  [DERIVED_PUBLISH_MS]. The session total is published immediately
     *  in [noteBlockedFor] and is not throttled. */
    private fun publishDerivedThrottled() {
        val now = System.currentTimeMillis()
        val last = lastDerivedPublish.get()
        if (shouldPublishDerived(now, last) && lastDerivedPublish.compareAndSet(last, now)) {
            publishDerived()
        }
    }

    /** Publishes the three derived blocked flows at once, unthrottled. */
    private fun publishDerived() {
        blockedByCategoryFlow.value = FilterEngine.blockedByCategory()
        blockedPerTabFlow.value = FilterEngine.perTabBlocked()
        blockedRecentFlow.value = recentSnapshot()
    }

    /**
     * Forces one refresh of the derived blocked flows and resets the
     * throttle clock — called when the detail sheet opens, so it never
     * shows counts older than the throttle window.
     */
    fun refreshBlockedNow() {
        lastDerivedPublish.set(System.currentTimeMillis())
        publishDerived()
    }

    private fun publishHistoryThrottled() {
        val now = System.currentTimeMillis()
        val last = lastHistoryPublish.get()
        if (now - last >= 1000 && lastHistoryPublish.compareAndSet(last, now)) {
            blockedHistoryFlow.value = FilterEngine.blockedHistory.snapshot()
        }
    }

    private fun applyData(data: FilterData, newest: Long) {
        FilterEngine.applyData(data)
        // The parsed $document/$popup set replaces the built-in
        // popunder set the moment lists exist (see PopunderHosts).
        PopunderHosts.parsedDocHosts = data.docHosts
        ruleCountFlow.value = data.hosts.size +
            data.scoped.values.sumOf { it.size }
        if (newest > 0) updatedAtFlow.value = newest
        // r230: lists landing re-push the compiled set to the Gecko
        // probe background script (no-op before the runtime exists).
        GeckoBrowser.syncBlocking()
    }

    private fun loadFromDisk(context: Context) {
        val d = dir(context)
        val total = FilterData()
        var newest = 0L
        for (src in sourcesFor(context)) {
            val f = File(d, src.fileName)
            val bak = File(d, src.fileName + ".bak")
            val srcFile = when {
                f.exists() -> f
                bak.exists() -> bak
                else -> null
            } ?: continue
            newest = maxOf(newest, srcFile.lastModified())
            val one = FilterData()
            runCatching {
                FilterEngine.parseInto(src.isHostsFormat, srcFile.readText(), one, src.category)
            }
            // Rollback: a list file that parses to nothing
            // (truncated or corrupt) falls back to the previous
            // good copy kept beside it.
            if (one.isEmpty() && srcFile == f && bak.exists()) {
                val fromBak = FilterData()
                runCatching {
                    FilterEngine.parseInto(src.isHostsFormat, bak.readText(), fromBak, src.category)
                }
                if (!fromBak.isEmpty()) {
                    total.merge(fromBak)
                    continue
                }
            }
            total.merge(one)
        }
        // Sanity guard: a bad/truncated download must never wipe a
        // good rule set — if the freshly parsed hosts collapse
        // versus what's already loaded, keep the loaded rules.
        if (total.hosts.isNotEmpty() && FilterEngine.listHosts.isNotEmpty() &&
            total.hosts.size < FilterEngine.listHosts.size / 4
        ) {
            return
        }
        if (total.hosts.isNotEmpty()) {
            applyData(total, newest)
        }
    }

    private fun refresh(context: Context) {
        if (!updatingFlag.compareAndSet(false, true)) return
        updatingFlow.value = true
        try {
            val d = dir(context)
            var ok = false
            for (src in sourcesFor(context)) {
                runCatching {
                    val conn = URL(src.url).openConnection() as HttpURLConnection
                    conn.connectTimeout = 20_000
                    conn.readTimeout = 30_000
                    conn.setRequestProperty(
                        "User-Agent", "Mozilla/5.0 (Android) AutoSpace",
                    )
                    val text = conn.inputStream.bufferedReader().readText()
                    conn.disconnect()
                    // Per-format sanity: a captive-portal HTML page
                    // or an error body must not replace a good list
                    // on disk.
                    val sane = if (src.isCustom) {
                        // A personal list can be a handful of rules;
                        // it must still not be an HTML error page,
                        // and the parse below must find real rules.
                        text.isNotBlank() && !text.trimStart().startsWith("<")
                    } else {
                        text.length > 50_000 && when {
                            src.isHostsFormat -> text.contains("0.0.0.0")
                            else -> text.contains("||") &&
                                !text.trimStart().startsWith("<")
                        }
                    }
                    if (!sane) return@runCatching
                    // Validate-and-rollback: parse the candidate
                    // BEFORE it touches disk. Commit only if it
                    // parses to a real rule set and — when a copy
                    // is already on disk — not to a collapse versus
                    // that copy. The previous good file is kept as
                    // .bak; the commit goes through a staging file
                    // + rename so a crash mid-write can't leave a
                    // torn list.
                    val candidate = FilterData()
                    FilterEngine.parseInto(src.isHostsFormat, text, candidate, src.category)
                    if (candidate.isEmpty()) return@runCatching
                    val target = File(d, src.fileName)
                    if (target.exists()) {
                        val current = FilterData()
                        runCatching {
                            FilterEngine.parseInto(
                                src.isHostsFormat, target.readText(), current, src.category,
                            )
                        }
                        if (!current.isEmpty() &&
                            candidate.total() < current.total() / 2
                        ) {
                            return@runCatching
                        }
                        runCatching {
                            target.copyTo(
                                File(d, src.fileName + ".bak"),
                                overwrite = true,
                            )
                        }
                    }
                    val tmp = File(d, src.fileName + ".tmp")
                    tmp.writeText(text)
                    if (!tmp.renameTo(target)) {
                        tmp.copyTo(target, overwrite = true)
                        tmp.delete()
                    }
                    ok = true
                }
            }
            if (ok) loadFromDisk(context)
        } finally {
            updatingFlag.set(false)
            updatingFlow.value = false
        }
    }
}
