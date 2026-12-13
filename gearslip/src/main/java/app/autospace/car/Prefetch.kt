package app.autospace.car

import android.content.Context
import app.autospace.CertProvider
import app.autospace.GearslipLog
import app.autospace.mirror.PhoneApps
import java.util.concurrent.Executors

/**
 * Loads what the car screens show before anyone opens them: the car and media apps with their
 * icons, the phone's launcher apps, the weather and the calendar. Also unlocks the certificate,
 * so a head unit's first message is answered at once. Each screen paints from these
 * results at once and refreshes behind them, so nothing waits on the package manager, the
 * network or the calendar provider.
 *
 * Safe to call as often as you like: calls closer together than [MIN_GAP_MS] are dropped.
 */
object Prefetch {

    private const val MIN_GAP_MS = 60_000L

    private val worker = Executors.newSingleThreadExecutor { Thread(it, "gearslip-prefetch").apply { isDaemon = true } }
    @Volatile private var lastRun = 0L

    /** [force] skips the throttle; use it when something changed, such as a permission grant. */
    fun warm(context: Context, force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastRun < MIN_GAP_MS) return
        lastRun = now
        val app = context.applicationContext
        worker.execute {
            val start = System.currentTimeMillis()
            step("certificate") { CertProvider.warm(app) }
            step("launcher apps") { warmLauncherApps(app) }
            step("phone apps") { PhoneApps.warm(app) }
            step("weather and calendar") { warmDashboard(app) }
            GearslipLog.i("prefetch done in ${System.currentTimeMillis() - start}ms")
        }
    }

    /**
     * r221 (audit P-04): the startup wipe of a dead process's private
     * profile and downloads, on the prefetch worker instead of the main
     * thread. Call this BEFORE [warm], so the cleanup is queued ahead of
     * the prefetch loads. It bypasses the MIN_GAP throttle on purpose and
     * must NOT become a step in [warm]: a force warm mid-session would
     * wipe a live private profile.
     */
    fun startupCleanup(context: Context) {
        val app = context.applicationContext
        worker.execute {
            step("private startup cleanup") {
                // r229: Gecko private sessions are memory-only, so a
                // dead process leaves nothing to wipe but downloads.
                GeckoBrowser.startupPrivateCleanup(app)
            }
        }
    }

    // One failing loader must not stop the others.
    private fun step(name: String, block: () -> Unit) {
        runCatching(block).onFailure { GearslipLog.w("prefetch: $name failed: ${it.message}") }
    }
}
