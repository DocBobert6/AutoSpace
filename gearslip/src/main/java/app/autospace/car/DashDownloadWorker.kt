package app.autospace.car

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.util.Clock
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultAssetLoaderFactory
import androidx.media3.transformer.DefaultDecoderFactory
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import app.autospace.GearslipLog
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/**
 * The DASH download worker (r160, downloads slice 4). Given a record
 * for an .mpd URL, it hands the presentation to Media3 Transformer,
 * which remuxes it to a single .mp4, and publishes that file
 * through MediaStore into the phone's public Downloads folder —
 * the same IS_PENDING 1, copy, 0 pattern the HLS worker uses.
 *
 * Resume restarts the export: Transformer writes one output file
 * and cannot resume a partial one, so a paused run's partial
 * export is discarded and the next run exports from scratch.
 * That is the honest shape of pause for this engine — the record
 * keeps its place in the library and its pause/resume buttons,
 * but resume re-does the export rather than continuing it.
 * Pause itself is WorkManager cancellation plus a PAUSED record
 * state, so the worker's terminal writes are conditional on the
 * record still being in progress — a pause that lands mid-run
 * wins over a late completion, and a failure never overwrites
 * a pause.
 *
 * Refusals, all honest: a failed export (unreachable manifest,
 * unsupported codec, DRM-protected presentation) marks the
 * record FAILED and never produces a file, because a partial or
 * undecryptable export wearing a finished name would be a
 * broken file. r233: a picked quality rides on the record as
 * a bitrate; the manifest is narrowed to that video rendition
 * (audio kept, BaseURL preserved) and exported from a local
 * file. Auto (no cap) exports the presentation as offered,
 * largest first, exactly as before.
 *
 * No JVM seam exists for the remux itself (Transformer needs the
 * Android framework and device codecs), so it rests on CI
 * compilation plus the device checks in the round report: a
 * DASH video must download into the Offline library and play
 * end-to-end on the car screen, including mini/PiP.
 */
class DashDownloadWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val recordId = inputData.getString(KEY_RECORD_ID) ?: return@withContext Result.failure()
        val manifestUrl = inputData.getString(KEY_URL) ?: return@withContext Result.failure()
        val record = BrowserStore.downloadById(applicationContext, recordId)
            ?: return@withContext Result.failure()
        if (record.state == BrowserStore.DownloadState.COMPLETE) return@withContext Result.success()
        if (record.kind != BrowserStore.DownloadKind.DASH) return@withContext Result.failure()
        // r203: the tap-time identity rides the export's fetches
        // (see exportDash); the snapshot is host-scoped to the
        // manifest's own host.
        val identity = BrowserDownloads.identityOf(record)
        val snapshot = identity.cookie?.takeIf { it.isNotBlank() }?.let { cookie ->
            BrowserDownloads.hostOfUrl(manifestUrl)?.let { BrowserDownloads.CookieSnapshot(it, cookie) }
        }
        try {
            updateWorkerProgress(applicationContext, recordId, 0)
            val tempDir = downloadTempDir(applicationContext, BrowserStore.DownloadKind.DASH, recordId)
            if (!tempDir.exists()) tempDir.mkdirs()
            val exportFile = File(tempDir, "export.mp4")
            if (exportFile.exists()) {
                // A paused run's partial export is unusable — the
                // export cannot resume — so it is discarded and
                // this run exports from scratch.
                exportFile.delete()
            }
            val exported = exportDash(applicationContext, manifestUrl, exportFile, identity, snapshot, record.isPrivate, record.qualityMaxBitrate)
            if (!exported) {
                markWorkerFailed(applicationContext, recordId)
                return@withContext Result.failure()
            }
            val displayName = workerFinalFileName(record.fileName, ".mpd", ".mp4")
            val published = publishWorkerFile(
                applicationContext,
                exportFile,
                displayName,
                "video/mp4",
            )
            if (published == null) {
                markWorkerFailed(applicationContext, recordId)
                return@withContext Result.failure()
            }
            val current = BrowserStore.downloadById(applicationContext, recordId)
            if (current == null || current.state != BrowserStore.DownloadState.IN_PROGRESS) {
                // A pause landed during publish: the published file
                // is not referenced by any record yet, so it is
                // deleted rather than orphaned in Downloads, and
                // the record keeps its paused state. The next
                // resume re-exports and publishes again.
                runCatching {
                    applicationContext.contentResolver.delete(android.net.Uri.parse(published), null, null)
                }
                return@withContext Result.success()
            }
            BrowserStore.updateDownload(
                applicationContext,
                current.copy(
                    state = BrowserStore.DownloadState.COMPLETE,
                    localSource = published,
                    progress = 100,
                    fileName = displayName,
                ),
            )
            tempDir.deleteRecursively()
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            GearslipLog.e("car browser DASH download FAILED: ${GearslipLog.loggableUrl(manifestUrl)} - ${e.message}")
            markWorkerFailed(applicationContext, recordId)
            Result.failure()
        }
    }

    /**
     * Exports one DASH presentation to [outputFile] via Transformer
     * and suspends until it completes or fails. Cancellation
     * cancels the export, so a paused run never keeps encoding
     * after its record has moved on.
     *
     * Identity (r203): Transformer has no per-request header hook
     * of its own, so the export runs through an asset loader
     * built on a resolving data source — the PlayerNet shape —
     * which attaches the tab's user agent (on the HTTP factory),
     * the page Referer, and the session cookie (HTTPS only, the
     * tap-time snapshot for its own host, else the live jar for a
     * non-private download) to the manifest and segment fetches.
     * The factory otherwise replicates Transformer's default
     * (same decoder factory, same bitmap loader shape), so an
     * ungated export behaves exactly as before.
     */
    private suspend fun exportDash(
        context: Context,
        manifestUrl: String,
        outputFile: File,
        identity: BrowserDownloads.DownloadIdentity,
        snapshot: BrowserDownloads.CookieSnapshot?,
        isPrivate: Boolean,
        qualityMaxBitrate: Long = 0L,
    ): Boolean =
        suspendCancellableCoroutine { continuation ->
            val http = DefaultHttpDataSource.Factory()
                .setUserAgent(BrowserDownloads.downloadUserAgent(identity.userAgent))
                .setAllowCrossProtocolRedirects(true)
            val resolving = ResolvingDataSource.Factory(
                DefaultDataSource.Factory(context, http),
            ) { spec ->
                val uri = spec.uri.toString()
                val cookie = BrowserDownloads.cookieForDownloadRequest(uri, snapshot, isPrivate) { liveDashCookie(it) }
                val extra = BrowserDownloads.downloadHeaders(
                    BrowserDownloads.DownloadIdentity(identity.referer, cookie, identity.userAgent),
                    includeCredentials = BrowserDownloads.isHttpsUrl(uri),
                    includeUserAgent = false,
                )
                if (extra.isEmpty()) {
                    spec
                } else {
                    spec.buildUpon()
                        .setHttpRequestHeaders(HashMap(spec.httpRequestHeaders).apply { putAll(extra) })
                        .build()
                }
            }
            val transformer = Transformer.Builder(context)
                .setAssetLoaderFactory(
                    DefaultAssetLoaderFactory(
                        context,
                        DefaultDecoderFactory.Builder(context).build(),
                        Clock.DEFAULT,
                        DefaultMediaSourceFactory(resolving),
                        DataSourceBitmapLoader.Builder(context).build(),
                    ),
                )
                .build()
            transformer.addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    if (continuation.isActive) continuation.resume(true)
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException,
                ) {
                    GearslipLog.e("car browser DASH export FAILED: ${GearslipLog.loggableUrl(manifestUrl)} - ${exportException.message}")
                    if (continuation.isActive) continuation.resume(false)
                }
            })
            continuation.invokeOnCancellation { transformer.cancel() }
            runCatching {
                val item = MediaItem.fromUri(
                    narrowedManifestUri(
                        manifestUrl, outputFile, identity, snapshot,
                        isPrivate, qualityMaxBitrate,
                    ),
                )
                transformer.start(item, outputFile.absolutePath)
            }.getOrElse { e ->
                GearslipLog.e("car browser DASH export FAILED to start: ${GearslipLog.loggableUrl(manifestUrl)} - ${e.message}")
                if (continuation.isActive) continuation.resume(false)
            }
        }

    /**
     * r233: the URI to export — the manifest itself for Auto,
     * or a local copy narrowed to the picked rendition. The
     * manifest fetch carries the same identity as the export;
     * any failure falls back to the original manifest rather
     * than failing a download Auto would have completed.
     */
    private fun narrowedManifestUri(
        manifestUrl: String,
        outputFile: File,
        identity: BrowserDownloads.DownloadIdentity,
        snapshot: BrowserDownloads.CookieSnapshot?,
        isPrivate: Boolean,
        qualityMaxBitrate: Long,
    ): String {
        if (qualityMaxBitrate <= 0) return manifestUrl
        return runCatching {
            val conn = java.net.URL(manifestUrl).openConnection()
                as java.net.HttpURLConnection
            conn.connectTimeout = 10_000
            conn.readTimeout = 15_000
            val cookie = BrowserDownloads.cookieForDownloadRequest(
                manifestUrl, snapshot, isPrivate,
            ) { liveDashCookie(it) }
            BrowserDownloads.downloadHeaders(
                BrowserDownloads.DownloadIdentity(
                    identity.referer, cookie, identity.userAgent,
                ),
                includeCredentials = BrowserDownloads.isHttpsUrl(manifestUrl),
            ).forEach { (name, value) -> conn.setRequestProperty(name, value) }
            val text = conn.inputStream.use {
                String(it.readBytes(), Charsets.UTF_8)
            }
            val narrowed = filterDashManifest(text, qualityMaxBitrate, manifestUrl)
            if (narrowed == text) {
                manifestUrl
            } else {
                val file = File(outputFile.parentFile, "narrowed.mpd")
                file.writeText(narrowed)
                android.net.Uri.fromFile(file).toString()
            }
        }.getOrDefault(manifestUrl)
    }

    /** Live cookie lookup for one URL from the default jar (non-private DASH exports only). */
    private fun liveDashCookie(url: String): String? =
        // r229: no live jar anymore; the record's tap-time identity
        // cookie is the cookie source for worker downloads.
        null

    companion object {
        const val KEY_RECORD_ID = "record_id"
        const val KEY_URL = "url"
        const val KEY_REFERER = "referer"
        const val KEY_COOKIE = "cookie"
        const val KEY_USER_AGENT = "user_agent"

        /** The unique-work name for one record's DASH download. */
        fun workName(recordId: String): String = "dash-download-$recordId"

        /**
         * Enqueues (or re-enqueues) the worker for [record] under
         * its unique name. When [wifiOnly] is true the work carries
         * an UNMETERED constraint, so WorkManager itself holds it
         * until Wi-Fi — the record stays in progress, not failed,
         * while it waits.
         */
        fun enqueue(
            context: Context,
            record: BrowserStore.DownloadRecord,
            replace: Boolean,
            wifiOnly: Boolean = false,
        ) {
            val request = androidx.work.OneTimeWorkRequestBuilder<DashDownloadWorker>()
                .setInputData(
                    workDataOf(
                        KEY_RECORD_ID to record.id,
                        KEY_URL to record.url,
                        KEY_REFERER to (record.referer ?: ""),
                        KEY_COOKIE to (record.cookie ?: ""),
                        KEY_USER_AGENT to (record.userAgent ?: ""),
                    ),
                )
                .setConstraints(workerNetworkConstraints(wifiOnly))
                .build()
            val policy = if (replace) {
                androidx.work.ExistingWorkPolicy.REPLACE
            } else {
                androidx.work.ExistingWorkPolicy.KEEP
            }
            androidx.work.WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(workName(record.id), policy, request)
        }

        /** Cancels the worker for [recordId], if any is queued or running. */
        fun cancel(context: Context, recordId: String) {
            androidx.work.WorkManager.getInstance(context.applicationContext)
                .cancelUniqueWork(workName(recordId))
        }
    }
}
