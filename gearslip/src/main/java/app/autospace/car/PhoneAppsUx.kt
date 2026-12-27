package app.autospace.car

import android.content.Context
import android.view.KeyEvent
import app.autospace.AppSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * r242: phone-apps UX bundle. Pure decisions for chrome
 * summoning, shortcuts, recents, media keys, voice resolution,
 * per-app choices and the first-run card, plus the small
 * persisted store behind them. The stage, launcher, keys and
 * assistant apply these; nothing here touches the shell service.
 *
 * Flagged defaults: chrome fades 4 seconds after a summon;
 * recents keep the last 8 apps; per-app density defaults to
 * Standard (the car frame density, unchanged) and start
 * immersive defaults off; a car app wins voice launch on an
 * exact car match; phone shortcuts share the nav bar pin cap.
 */

/** Component-id prefix a pinned phone-app shortcut is remembered by. */
const val PHONE_APP_PREFIX = "phoneapp:"

/** The edge sliver left when chrome is hidden: faint, narrow, still tappable. */
const val PHONE_APPS_SLIVER_WIDTH_DP = 6f
const val PHONE_APPS_SLIVER_ALPHA = 0.35f

/** Seconds summoned chrome stays before it fades again untouched. */
const val PHONE_APPS_CHROME_FADE_SEC = 4

/** How a chrome summon was asked for. Content touch is not one. */
enum class ChromeSummonSource { EDGE_SWIPE, EDGE_TAB, BACK, KNOB, RAIL_USE, CONTENT_TOUCH }

/** Only a deliberate summon brings chrome back; touching the app never does. */
fun chromeSummonApplies(source: ChromeSummonSource): Boolean =
    source != ChromeSummonSource.CONTENT_TOUCH

/**
 * The Exit fullscreen pill over a running phone app shows only
 * while chrome is summoned; on other surfaces it keeps its
 * always-reachable rule. Hidden chrome means no pill floating
 * over the app's own content (the Twitch chat case).
 */
fun exitPillVisible(immersive: Boolean, summoned: Boolean, phoneAppsRunning: Boolean): Boolean =
    immersive && (!phoneAppsRunning || summoned)

/**
 * A maneuver card blocks auto-immersive everywhere except over
 * a running phone app, where the same card rides over the app
 * instead (navigating only; the card itself decides that).
 * Home stays ineligible either way.
 */
fun maneuverBlocksImmersive(maneuverNeeded: Boolean, phoneAppsRunning: Boolean): Boolean =
    maneuverNeeded && !phoneAppsRunning

/** What a shortcut or voice launch may do in the current provider state. */
enum class ShortcutLaunch { LAUNCH, GUIDANCE }

/** Ready launches straight in; anything else shows the honest guidance card. */
fun shortcutLaunchDecision(state: PhoneAppsVirtualState): ShortcutLaunch =
    if (state == PhoneAppsVirtualState.READY) ShortcutLaunch.LAUNCH else ShortcutLaunch.GUIDANCE

/** Guidance words for a shortcut tap that cannot launch yet; never a silent fail. */
fun shortcutGuidance(label: String, state: PhoneAppsVirtualState, provider: PrivilegeProvider): String =
    when (state) {
        PhoneAppsVirtualState.OFF ->
            "$label needs Phone apps on car screen turned on in Settings, under Screen & sharing."
        PhoneAppsVirtualState.PROVIDER_MISSING ->
            "$label needs Shevery or Shizuku installed and running on the phone. " +
                providerMissingGuidance()
        PhoneAppsVirtualState.PROVIDER_STOPPED ->
            "$label cannot open yet. " + providerStoppedGuidance(provider)
        PhoneAppsVirtualState.NEEDS_GRANT ->
            "$label cannot open yet: grant AutoSpace in ${provider.displayName} first."
        PhoneAppsVirtualState.READY -> ""
    }

/** Recents after launching [packageName]: newest first, no repeats, capped. */
fun phoneAppsRecentsAfter(recents: List<String>, packageName: String, cap: Int = 8): List<String> =
    (listOf(packageName) + recents.filter { it != packageName }).take(cap)

/** Per-app display density choice; Standard is the car frame density unchanged. */
enum class PhoneAppDensity(val factor: Float, val label: String) {
    COMPACT(0.85f, "Compact"),
    STANDARD(1f, "Standard"),
    LARGE(1.15f, "Large");

    fun next(): PhoneAppDensity = entries[(ordinal + 1) % entries.size]

    companion object {
        fun fromStored(stored: String?): PhoneAppDensity =
            entries.firstOrNull { it.name == stored } ?: STANDARD
    }
}

/** One phone app's remembered choices. Defaults: Standard density, not immersive. */
data class PhoneAppPrefs(
    val density: PhoneAppDensity = PhoneAppDensity.STANDARD,
    val startImmersive: Boolean = false,
)

/** Stored per-app choices: `package|DENSITY|immersive` entries joined by `;`. */
fun encodePhoneAppPrefs(prefs: Map<String, PhoneAppPrefs>): String =
    prefs.entries.joinToString(";") { (pkg, p) ->
        "$pkg|${p.density.name}|${if (p.startImmersive) 1 else 0}"
    }

fun decodePhoneAppPrefs(stored: String): Map<String, PhoneAppPrefs> =
    stored.split(";").mapNotNull { entry ->
        val parts = entry.split("|")
        if (parts.size != 3 || parts[0].isBlank()) return@mapNotNull null
        parts[0] to PhoneAppPrefs(
            density = PhoneAppDensity.fromStored(parts[1]),
            startImmersive = parts[2] == "1",
        )
    }.toMap()

/** The density a display is created or resized at for [prefs]. */
fun phoneAppDensityDpi(frameDensityDpi: Int, prefs: PhoneAppPrefs): Int =
    (frameDensityDpi * prefs.density.factor).toInt().coerceAtLeast(72)

/**
 * The media key to forward to the running phone app, or null
 * when no phone app is running (the car media app keeps the
 * key) or the key is not a media key.
 */
fun mediaKeyForPhoneApp(keyCode: Int, phoneAppsRunning: Boolean): Int? {
    if (!phoneAppsRunning) return null
    return when (keyCode) {
        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
        KeyEvent.KEYCODE_MEDIA_PLAY,
        KeyEvent.KEYCODE_MEDIA_PAUSE,
        KeyEvent.KEYCODE_MEDIA_NEXT,
        KeyEvent.KEYCODE_MEDIA_PREVIOUS,
        KeyEvent.KEYCODE_MEDIA_STOP -> keyCode
        else -> null
    }
}

private fun squashLabel(s: String): String = s.lowercase().filter { it.isLetterOrDigit() }

/**
 * Voice launch resolution: the phone-app label to open, or
 * null when a car app should win or nothing matches. A car app
 * wins on an exact car match (flagged default), and also when
 * it fuzzy-matches and the phone match is only fuzzy; an exact
 * phone match with no exact car match opens the phone app, so
 * "open Twitch" works when there is no car version.
 */
fun voicePhoneAppMatch(carLabels: List<String>, phoneLabels: List<String>, wanted: String): String? {
    val n = squashLabel(wanted.removePrefix("the ").removePrefix("my ").removeSuffix(" app"))
    if (n.isEmpty()) return null
    if (carLabels.any { squashLabel(it) == n }) return null
    phoneLabels.firstOrNull { squashLabel(it) == n }?.let { return it }
    if (n.length < 3) return null
    val carFuzzy = carLabels.any { squashLabel(it).startsWith(n) || squashLabel(it).contains(n) }
    if (carFuzzy) return null
    return phoneLabels.firstOrNull { squashLabel(it).startsWith(n) }
        ?: phoneLabels.firstOrNull { squashLabel(it).contains(n) }
}

/** The first-run card, in plain words, shown once when the mode is first enabled. */
fun phoneAppsFirstRunText(): String =
    "Phone apps opens a phone app on the car screen. It needs Shevery " +
        "(with Compatibility Stubs turned on in Shevery Settings) or Shizuku " +
        "running on the phone, and AutoSpace granted in it. Some apps show " +
        "black: DRM and secure-window apps such as banking and some video " +
        "cannot be shown on a second display. The phone keyboard may not " +
        "appear, so typing inside a phone app is limited. The phone screen " +
        "itself does not need to stay on. While the car is moving the " +
        "passenger question applies, exactly as in the browser."

/** True while a phone app is on the car display; read by chrome, keys and the nav card. */
object PhoneAppsRunningState {
    private val runningFlow = MutableStateFlow(false)
    val running: StateFlow<Boolean> = runningFlow.asStateFlow()

    fun setRunning(running: Boolean) { runningFlow.value = running }
}

/** A shortcut or voice launch asking the phone-apps screen to open one app. */
object PhoneAppsLaunchRequest {
    private val pendingFlow = MutableStateFlow<String?>(null)
    val pending: StateFlow<String?> = pendingFlow.asStateFlow()

    fun request(packageName: String) { pendingFlow.value = packageName }

    fun consume(): String? = pendingFlow.value.also { pendingFlow.value = null }
}

/**
 * Persisted phone-apps choices: recents, per-app density and
 * start-immersive, and whether the first-run card was dismissed.
 * Loaded lazily from the same prefs as every other car setting;
 * a missing or damaged stored value reads as the defaults.
 */
object PhoneAppsUxStore {
    private const val KEY_RECENTS = "car_phone_apps_recents"
    private const val KEY_PREFS = "car_phone_apps_prefs"
    private const val KEY_FIRST_RUN_SEEN = "car_phone_apps_firstrun_seen"

    private val recentsFlow = MutableStateFlow<List<String>>(emptyList())
    val phoneAppsRecents: StateFlow<List<String>> = recentsFlow.asStateFlow()

    private val prefsFlow = MutableStateFlow<Map<String, PhoneAppPrefs>>(emptyMap())
    val prefs: StateFlow<Map<String, PhoneAppPrefs>> = prefsFlow.asStateFlow()

    private val firstRunSeenFlow = MutableStateFlow(true)
    val firstRunSeen: StateFlow<Boolean> = firstRunSeenFlow.asStateFlow()

    @Volatile private var loaded = false

    @Synchronized
    fun ensureLoaded(context: Context) {
        if (loaded) return
        loaded = true
        val app = context.applicationContext
        recentsFlow.value = AppSettings.getString(app, KEY_RECENTS, "")
            .split(",").filter { it.isNotBlank() }
        prefsFlow.value = decodePhoneAppPrefs(AppSettings.getString(app, KEY_PREFS, ""))
        firstRunSeenFlow.value =
            AppSettings.getString(app, KEY_FIRST_RUN_SEEN, "false") == "true"
    }

    fun prefsFor(packageName: String): PhoneAppPrefs =
        prefsFlow.value[packageName] ?: PhoneAppPrefs()

    fun recordLaunch(context: Context, packageName: String) {
        ensureLoaded(context)
        val next = phoneAppsRecentsAfter(recentsFlow.value, packageName)
        recentsFlow.value = next
        AppSettings.putString(context.applicationContext, KEY_RECENTS, next.joinToString(","))
    }

    fun setPrefs(context: Context, packageName: String, prefs: PhoneAppPrefs) {
        ensureLoaded(context)
        val next = prefsFlow.value + (packageName to prefs)
        prefsFlow.value = next
        AppSettings.putString(context.applicationContext, KEY_PREFS, encodePhoneAppPrefs(next))
    }

    fun markFirstRunSeen(context: Context) {
        ensureLoaded(context)
        firstRunSeenFlow.value = true
        AppSettings.putString(context.applicationContext, KEY_FIRST_RUN_SEEN, "true")
    }
}
