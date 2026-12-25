package app.autospace.car

import android.content.Context
import app.autospace.AppSettings
import app.autospace.GearslipLog
import app.autospace.audio.CarAudio
import app.autospace.car.theme.GsTheme
import app.autospace.car.theme.GsThemes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

enum class NightMode { AUTO, DAY, NIGHT }

/** Distances and temperatures. [AUTO] goes by the phone's region. */
enum class Units { AUTO, IMPERIAL, METRIC }

/** Where a new message shows: [NAV_BAR] turns the clock button into it, [CARD] floats a card top right. */

/**
 * The car UI's own colours. Separate from [NightMode], which is about the light outside (the map).
 * r35 (Robert 2026-10-26): the old single AppTheme value mixed palettes with modes (Follow
 * system / Light / Dark / Material You Light / Dark). It is split into two axes, which live in
 * SchemeMode.kt: [ColorScheme] (palettes only: Neutral, Material You, Night, Pitlane, Circuit,
 * Heritage) and [AppearanceMode] (Light / Dark / System). The old stored value migrates once
 * in init() below; the old key then retires unread.
 */

/**
 * What a dark theme's backgrounds are made of. REGULAR = dark-gray surfaces
 * (#1C1C1E/#2C2C2E family, no pure-black background); OLED = pure-black #000000
 * backgrounds AND surfaces since Phase 10 (the dark look AutoSpace shipped
 * before Phase 7, kept as the default so existing installs do not change look).
 * Display name is "Pitch" (the stored value stays OLED, so existing
 * installs keep their setting with no migration). Applies to plain Dark,
 * Material You Dark, and the dark variant of both Follow options, across all
 * styles. For dynamic dark + OLED, the dynamic accent and content colors are
 * kept and only backgrounds/surfaces are forced to black (see CarUi's
 * oledDynamicDark); dynamic dark + Regular is left untouched, since the
 * dynamic dark scheme's surfaces are already dark gray, not black. NIGHT
 * (the night color scheme) always uses a pure-black background no matter
 * which dark type is picked.
 */
enum class DarkModeType { REGULAR, OLED }

/** How screen sharing fits the phone into the car frame: Fill crops, Fit letterboxes. */
enum class MirrorFit { FILL, FIT }

/**
 * Settings changed from the car screen itself. Held as flows so the car UI reacts the moment a
 * button is tapped, and persisted through [AppSettings] so they survive the next connection.
 */
object CarSettings {

    internal const val KEY_SCALE = "car_scale"
    internal const val KEY_ICON_SIZE = "car_icon_size"
    internal const val KEY_OPEN = "car_open_on_connect"
    internal const val KEY_NIGHT = "car_night_mode"
    internal const val KEY_PIPE_AUDIO = "car_pipe_audio"
internal const val KEY_SPEAK_DIRECTIONS = "car_speak_directions"
internal const val KEY_BLUETOOTH_WARNING = "car_bluetooth_warning"
internal const val KEY_LOCATION_WARNING = "car_location_warning"
    internal const val KEY_AUDIO_CHOICE_ASKED = "car_audio_choice_asked"
    internal const val KEY_LAST_NAV = "car_last_nav"
    internal const val KEY_LAST_MEDIA = "car_last_media"
    internal const val KEY_AUTOPLAY = "car_autoplay"
    internal const val KEY_LAST_MEDIA_USED_MS = "car_last_media_used_ms"
    internal const val KEY_AUTOPLAY_STOPS = "car_autoplay_stops"
    // KEY_PLAYER_TITLE retired with playerTitle (see above); the stored
    // value is simply never read again.
    // KEY_APP_THEME retired in r35 with the scheme/mode split (see
    // SchemeMode.kt): the stored value migrates once to KEY_SCHEME +
    // KEY_APPEARANCE_MODE and is then never read again.
    internal const val KEY_THEME = "car_app_theme"
    internal const val KEY_SCHEME = "car_scheme"
    internal const val KEY_APPEARANCE_MODE = "car_appearance_mode"
    internal const val KEY_BRIGHTNESS = "car_brightness"
    internal const val KEY_MIRROR_FIT = "car_mirror_fit"
    internal const val KEY_UI_THEME = "car_ui_theme"
    internal const val KEY_PINNED = "car_pinned_apps"
    internal const val KEY_APP_ORDER = "car_app_order"
    internal const val KEY_SYSTEM_SPEECH = "car_system_speech"
    internal const val KEY_PHONE_MIC = "car_phone_mic_voice"
    internal const val KEY_HOTWORD = "car_hotword"
    internal const val KEY_HOTWORD_PHONE_MIC = "car_hotword_phone_mic"
    internal const val KEY_BARGE_IN = "car_barge_in"
    internal const val KEY_CALL_SPEAKER = "car_call_speaker"
    internal const val KEY_DARK_TYPE = "car_dark_type"
    internal const val KEY_AUTO_NIGHT_MODE = "car_auto_night_mode"
    internal const val KEY_AUTO_NIGHT_START = "car_auto_night_start"
    internal const val KEY_AUTO_NIGHT_END = "car_auto_night_end"
    internal const val KEY_TILE_SIZE = "car_tile_size"
    internal const val KEY_PLAYER_SPEED = "car_player_speed"
    internal const val KEY_PLAYER_SKIP_SEC = "car_player_skip_sec"
    internal const val KEY_PLAYER_SCALE = "car_player_scale"
    internal const val KEY_PLAYER_BRIGHTNESS = "car_player_brightness"
    internal const val KEY_SUB_FONT = "car_sub_font"
    internal const val KEY_SUB_SIZE = "car_sub_size"
    internal const val KEY_SUB_COLOR = "car_sub_color"
    internal const val KEY_SUB_BG = "car_sub_bg"
    internal const val KEY_SUB_EDGE = "car_sub_edge"
    internal const val KEY_MEDIA_CARD_DOCK = "car_media_card_dock"
    internal const val KEY_MEDIA_CARD_DOCK_ENABLED = "car_media_card_dock_enabled"
    internal const val KEY_MAP_THEME = "car_map_theme"
    internal const val KEY_ICON_PACK = "car_icon_pack"
    internal const val KEY_ICON_OVERRIDES = "car_icon_overrides"
    internal const val KEY_ICON_MANUAL_PACKS = "car_icon_manual_packs"
    internal const val KEY_WIDGETS_DISMISSED = "car_widgets_dismissed"
    internal const val KEY_WIDGETS_HIDDEN = "car_widgets_hidden"
    internal const val KEY_APPS_HIDDEN = "car_apps_hidden"
    internal const val KEY_SEEN_SAFETY_WARNING = "car_seen_safety_warning"
    internal const val KEY_UNITS = "car_units"
    internal const val KEY_WHATS_NEW = "car_whats_new_after_updates"
    internal const val KEY_WHATS_NEW_SEEN = "car_whats_new_seen_code"
    internal const val KEY_AUTO_IMMERSIVE = "car_auto_immersive_delay"
    internal const val KEY_PHONE_APPS_VIRTUAL = "car_phone_apps_virtual"

    /** How many shortcuts the nav bar makes room for; a driver reaching for one needs it to
     * still be on the bar, not off the edge of a long list. */
    const val MAX_PINNED = 3

    /** Id of the app to open on connect; [HOME] opens the launcher. */
    const val HOME = "home"

    private lateinit var app: Context

    private val scaleFlow = MutableStateFlow(1f)
    private val iconSizeFlow = MutableStateFlow(1f)
    private val tileSizeFlow = MutableStateFlow(1f)
    private val darkTypeFlow = MutableStateFlow(DarkModeType.OLED)
    private val openFlow = MutableStateFlow(HOME)
    private val nightFlow = MutableStateFlow(NightMode.AUTO)
    private val pipeAudioFlow = MutableStateFlow(true)
    private val speakDirectionsFlow = MutableStateFlow(true)
    private val bluetoothWarningFlow = MutableStateFlow(true)
    private val locationWarningFlow = MutableStateFlow(true)
    private val lastNavFlow = MutableStateFlow<String?>(null)
    private val lastMediaFlow = MutableStateFlow<String?>(null)
    private val autoplayFlow = MutableStateFlow(false)
    private val lastMediaUsedMsFlow = MutableStateFlow(0L)
    private val autoplayStopsFlow = MutableStateFlow(0)
    // (playerTitle removed: the nav pill shows title AND skip buttons
    // together now, so the old Skip-buttons-vs-Song-title choice is dead.)
    private val schemeFlow = MutableStateFlow(ColorScheme.NEUTRAL)
    /** The user's chosen palette; Auto night may override what renders (see [effectiveColorScheme]). */
    val colorScheme: StateFlow<ColorScheme> = schemeFlow
    private val modeFlow = MutableStateFlow(AppearanceMode.SYSTEM)
    /** Light / Dark / System; Night and Pitlane force dark while active, stored mode untouched. */
    val appearanceMode: StateFlow<AppearanceMode> = modeFlow
    private val autoNightModeFlow = MutableStateFlow(AutoNightMode.OFF)
    val autoNightMode: StateFlow<AutoNightMode> = autoNightModeFlow
    private val autoNightStartFlow = MutableStateFlow(21 * 60)
    val autoNightStart: StateFlow<Int> = autoNightStartFlow
    private val autoNightEndFlow = MutableStateFlow(7 * 60)
    val autoNightEnd: StateFlow<Int> = autoNightEndFlow
    private val autoNightActiveFlow = MutableStateFlow(false)
    val autoNightActive: StateFlow<Boolean> = autoNightActiveFlow
    private val settingsScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    /**
     * The scheme the car UI actually renders: the user's chosen scheme,
     * except that an active Auto night switches it to NIGHT (see NightAuto
     * for the precedence rule). The stored scheme never changes.
     */
    val effectiveColorScheme: StateFlow<ColorScheme> =
        combine(schemeFlow, autoNightActiveFlow) { scheme, active ->
            effectiveScheme(scheme, active)
        }.stateIn(settingsScope, SharingStarted.Eagerly, ColorScheme.NEUTRAL)
    /** Dark-mode surface type; see [DarkModeType]. Default OLED preserves the pre-Phase-7 dark look. */
    val darkModeType: StateFlow<DarkModeType> = darkTypeFlow
    private val brightnessFlow = MutableStateFlow(1f)

    /**
     * The car screen's brightness, 0..1, as a fraction of the head unit's backlight.
     * 1f is the head unit's own maximum — this slider cannot brighten past it, it can
     * only dim. A value the driver sets always wins: nothing auto-dims over it, and it
     * persists across drives. The phone's brightness does not affect the projected
     * virtual display, which is why this control exists at all.
     */
    val brightness: StateFlow<Float> = brightnessFlow
    private val uiThemeFlow = MutableStateFlow(GsThemes.default.id)

    /** Id of the [GsTheme] controls are drawn in; an unknown id falls back to the default. */
    val uiTheme: StateFlow<String> = uiThemeFlow
    private val pinnedFlow = MutableStateFlow<Set<String>>(emptySet())
    private val iconPackFlow = MutableStateFlow<String?>(null)
    private val iconOverridesFlow = MutableStateFlow<Map<String, String>>(emptyMap())
    private val manualPacksFlow = MutableStateFlow<List<String>>(emptyList())
    private val appOrderFlow = MutableStateFlow<List<String>>(emptyList())
    private val systemSpeechFlow = MutableStateFlow(false)
    private val phoneMicFlow = MutableStateFlow(false)
    private val hotwordFlow = MutableStateFlow(false)
    private val hotwordPhoneMicFlow = MutableStateFlow(false)
    private val bargeInFlow = MutableStateFlow(true)
    private val callSpeakerFlow = MutableStateFlow(false)
    private val playerSpeedFlow = MutableStateFlow(1f)
    private val playerSkipSecFlow = MutableStateFlow(10)
    private val mediaCardDockFlow = MutableStateFlow(MediaCardDock.END)
    private val mediaCardDockEnabledFlow = MutableStateFlow(false)
    private val mapThemeFlow = MutableStateFlow(MapChrome.THEMED)
    private val widgetsDismissedFlow = MutableStateFlow(false)
    private val hiddenWidgetsFlow = MutableStateFlow<Set<WidgetKind>>(emptySet())
    private val hiddenAppsFlow = MutableStateFlow<Set<String>>(emptySet())
    private val seenSafetyWarningFlow = MutableStateFlow(false)
    private val unitsFlow = MutableStateFlow(Units.AUTO)

    val units: StateFlow<Units> = unitsFlow


    private val autoImmersiveFlow = MutableStateFlow(AutoImmersiveDelay.SEC8)

    /** r235: idle stretch before an open surface goes immersive; default 8 seconds. */
    val autoImmersiveDelay: StateFlow<AutoImmersiveDelay> = autoImmersiveFlow

    fun setAutoImmersiveDelay(delay: AutoImmersiveDelay) {
        autoImmersiveFlow.value = delay
        AppSettings.putString(app, KEY_AUTO_IMMERSIVE, delay.name)
    }

    private val phoneAppsVirtualFlow = MutableStateFlow(false)

    /** r236/r237: phone apps on a Shevery/Shizuku virtual display; experimental, default off. */
    val phoneAppsVirtual: StateFlow<Boolean> = phoneAppsVirtualFlow

    fun setPhoneAppsVirtual(on: Boolean) {
        phoneAppsVirtualFlow.value = on
        AppSettings.putString(app, KEY_PHONE_APPS_VIRTUAL, on.toString())
    }

    private val whatsNewFlow = MutableStateFlow(true)
    private val whatsNewSeenFlow = MutableStateFlow(0)
    private val whatsNewOpenFlow = MutableStateFlow(false)

    /** Whether the car screen shows what's new once after each update. */
    val whatsNewAfterUpdates: StateFlow<Boolean> = whatsNewFlow

    /** Version code whose notes the car screen last showed. */
    val whatsNewSeen: StateFlow<Int> = whatsNewSeenFlow

    /** Opened by hand from Settings, whatever the two above say. Not saved. */
    val whatsNewOpen: StateFlow<Boolean> = whatsNewOpenFlow

    fun setWhatsNewAfterUpdates(on: Boolean) {
        whatsNewFlow.value = on
        AppSettings.putString(app, KEY_WHATS_NEW, on.toString())
    }

    fun openWhatsNew() { whatsNewOpenFlow.value = true }

    /** Closes the notes and marks [versionCode]'s as read. */
    fun closeWhatsNew(versionCode: Int) {
        whatsNewOpenFlow.value = false
        whatsNewSeenFlow.value = versionCode
        AppSettings.putString(app, KEY_WHATS_NEW_SEEN, versionCode.toString())
    }



    /** Whether to show miles, feet and °F; [Units.AUTO] follows the countries that still use them. */
    fun imperial(): Boolean = when (unitsFlow.value) {
        Units.IMPERIAL -> true
        Units.METRIC -> false
        Units.AUTO -> java.util.Locale.getDefault().country in setOf("US", "LR", "MM")
    }

    fun setUnits(units: Units) {
        unitsFlow.value = units
        AppSettings.putString(app, KEY_UNITS, units.name)
        Weather.refresh(app, force = true)
    }

    /** Flattened component names of the apps long-pressed onto the nav bar as shortcuts. */
    val pinnedApps: StateFlow<Set<String>> = pinnedFlow

    /** Package of the selected icon pack, or null for the apps' own icons. */
    val iconPack: StateFlow<String?> = iconPackFlow

    /** Per-app icon overrides: component id -> pack drawable name. */
    val iconOverrides: StateFlow<Map<String, String>> = iconOverridesFlow

    /** Pack packages entered by hand in the picker (r104), in entry order. */
    val manualPacks: StateFlow<List<String>> = manualPacksFlow

    /** The launcher's order once the driver has moved a tile; empty keeps the grouped default. */
    val appOrder: StateFlow<List<String>> = appOrderFlow

    /** Flattened component names of the map and media apps used last, brought back on connect. */
    val lastNav: StateFlow<String?> = lastNavFlow
    val lastMedia: StateFlow<String?> = lastMediaFlow

    /** Whether the media app starts playing by itself when the car connects. */
    val autoplay: StateFlow<Boolean> = autoplayFlow

    /** Wall-clock ms the open media app was last opened or played by the driver (r62 A49); 0 when unknown. */
    val lastMediaUsedMs: StateFlow<Long> = lastMediaUsedMsFlow

    /** Prompt autoplay stops since the last offer or reset (r62 A50). */
    val autoplayStops: StateFlow<Int> = autoplayStopsFlow

    val scale: StateFlow<Float> = scaleFlow
    /** App-icon size fraction, 0..1: 1.0 is the Phase 6 large size, 0 hides the icon. Tiles do not shrink with it. */
    val iconSize: StateFlow<Float> = iconSizeFlow
    /**
     * Tile size fraction, 0.5..1.5 (Phase 7): 1.0 is the Phase 6 large tile size.
     * The tile graphic shrinks with it, but never below a car-usable tap area —
     * launcher tiles floor at 88dp high, pinned tiles at 72dp, and the grid
     * reflows with size. Labels stay readable; the tap area is the tile itself.
     */
    val tileSize: StateFlow<Float> = tileSizeFlow
    val openOnConnect: StateFlow<String> = openFlow
    val nightMode: StateFlow<NightMode> = nightFlow

    /**
     * Whether a media app's sound is captured and sent over the car link. On by default, since
     * sound in the car is the point of the exercise; the platform allows the capture only behind a
     * consent dialog, which [app.autospace.audio.CarAudio] raises once the car has
     * somewhere to play it. Turned off ("Bluetooth" in the settings), the app plays through the
     * phone's normal output instead, and Android never asks.
     */
    val pipeAudio: StateFlow<Boolean> = pipeAudioFlow

    /** Gearslip reads the map app's turns aloud on the car's directions channel; see DirectionsVoice. */
    val speakDirections: StateFlow<Boolean> = speakDirectionsFlow

    /** With Bluetooth audio, warn when the phone isn't connected to the car; see BluetoothAudioCheck. */
    val bluetoothWarning: StateFlow<Boolean> = bluetoothWarningFlow

    /** Warn on the car when the phone's location is off; see LocationCheck. */
    val locationWarning: StateFlow<Boolean> = locationWarningFlow

    /**
     * Whether the driver has already been offered Bluetooth after turning down the capture
     * dialog. Offered once only: someone who chose to keep the USB route shouldn't be nagged.
     */
    /** False until the driver picks USB or Bluetooth, in setup or in settings. */
    val pipeAudioChosen: Boolean
        get() = AppSettings.getString(app, KEY_PIPE_AUDIO, "") != ""

    val audioChoiceAsked: Boolean
        get() = AppSettings.getString(app, KEY_AUDIO_CHOICE_ASKED, "false") == "true"

    fun markAudioChoiceAsked() = AppSettings.putString(app, KEY_AUDIO_CHOICE_ASKED, "true")


    /** Listen with the phone's own speech service instead of Gearslip's on-device model. */
    val systemSpeech: StateFlow<Boolean> = systemSpeechFlow
    /** Voice commands/replies use the phone mic even when the car has one. Default off; calls unaffected. */
    val phoneMicForVoice: StateFlow<Boolean> = phoneMicFlow
    /** Hotword listening ("Hey AutoSpace" / "Hey Gearslip") while connected. Default off. */
    val hotword: StateFlow<Boolean> = hotwordFlow
    /**
     * Hotword listening uses the phone microphone, always, regardless of
     * the voice-microphone setting. Default off (meaning: follow the
     * voice-microphone setting). Hotword-only: button-press commands,
     * calls, and everything else are untouched by this switch.
     */
    val hotwordPhoneMic: StateFlow<Boolean> = hotwordPhoneMicFlow
    /**
     * Barge-in (r156): saying "Hey AutoSpace" / "Hey Gearslip" while a reply
     * plays interrupts it (r72) — when this is off, the wake phrase is
     * ignored while speaking and works again once the reply finishes.
     * Default on. Idle wake, button commands, the follow-up window,
     * proposal confirmations, and overlay dismiss are untouched.
     */
    val bargeIn: StateFlow<Boolean> = bargeInFlow
    /**
     * Calls go to the phone's speaker (and so the phone's microphone) instead of the car's
     * Bluetooth route, applied when a call starts and restored when it ends. Default off;
     * calls only — voice commands, assistant speech, and media are untouched. The car's
     * Bluetooth may still reassert its route, which this cannot override.
     */
    val callSpeaker: StateFlow<Boolean> = callSpeakerFlow
    /** Video player speed, persisted (Notscape playerSpeed). */
    val playerSpeed: StateFlow<Float> = playerSpeedFlow
    /** Video player skip interval in seconds, persisted (Notscape playerSkipSec). */
    val playerSkipSec: StateFlow<Int> = playerSkipSecFlow








    /**
     * r69: mini-player docking (A44/A45). The floating media card's
     * bottom dock: END is today's placement, CENTER centers it,
     * START moves it to the opposite corner — the passenger side in
     * a right-hand-drive car. Off by default (END). r97 graduation:
     * the card docks only when the regular dock toggle is on (see
     * [mediaCardDockEnabled] and [effectiveMediaCardDock]), and the
     * stored choice is preserved, never rewritten, while off.
     */
    val mediaCardDock: StateFlow<MediaCardDock> = mediaCardDockFlow

    /**
     * r97 graduation: media-card docking is a regular on/off toggle
     * now. ON docks the card to the stored [mediaCardDock] choice;
     * OFF leaves the card free at today's placement. The stored
     * choice is preserved while off. Migrated once from the old
     * experimental opt-in (see init), so no install changes
     * placement on update.
     */
    val mediaCardDockEnabled: StateFlow<Boolean> = mediaCardDockEnabledFlow

    /**
     * r97 graduation: the map-theme choice. THEMED follows the
     * style and scheme and is the default; MERIDIAN wears its fixed
     * colors. Meridian never replaces themed chrome — it is one
     * choice beside it. Migrated once from the old Meridian toggle
     * and legacy choice (see init).
     */
    val mapTheme: StateFlow<MapChrome> = mapThemeFlow







    /**
     * Column-level widget dismissal, REMEMBERED across drives (persisted
     * pref, §7(5)) — unlike the floating card's per-session dismissal.
     * Re-enabled only from the widget settings row in Appearance.
     * Graduation preserves a stored dismissal: it is a user preference,
     * not an experimental gate.
     */
    val widgetsDismissed: StateFlow<Boolean> = widgetsDismissedFlow

    /**
     * r58 B10: per-widget hide toggles — the set of widget kinds the
     * driver hid from the column. Empty by default (everything shows).
     * Persisted as comma-joined kind names. Graduation never touches
     * it: hiding one widget is a column preference, not a suite flag.
     */
    val hiddenWidgets: StateFlow<Set<WidgetKind>> = hiddenWidgetsFlow
    val hiddenApps: StateFlow<Set<String>> = hiddenAppsFlow

    /**
     * Whether the car screen's own "drive safely" warning has already been shown and dismissed
     * once, from this same install. Separate from the phone side's own compat/safety dialogs -
     * a driver who only ever plugs in and never opens the phone app should still see this once,
     * on the screen they are actually about to use while driving.
     */
    val hasSeenSafetyWarning: StateFlow<Boolean> = seenSafetyWarningFlow

    fun markSafetyWarningSeen() {
        seenSafetyWarningFlow.value = true
        AppSettings.putString(app, KEY_SEEN_SAFETY_WARNING, "true")
    }

    /**
     * Lenient stored-value parse (r173 audit §5 5-28): returns [fallback]
     * when [stored] does not parse, logging the key + rejected value
     * first so a corrupted stored value is visible instead of silently
     * falling back. A blank stored value is not rejected — it means
     * "never set" — and falls back silently. Fallback behavior is
     * unchanged; only the log line is new. Internal (not private) so
     * the settings-hygiene test can pin its parse semantics; the log
     * line itself is code-review verified, not unit-pinned.
     */
    internal fun <T> lenientParse(key: String, stored: String, fallback: T, tag: String = "CarSettings", parse: (String) -> T?): T {
        val parsed = parse(stored)
        if (parsed != null) return parsed
        if (stored.isNotBlank()) {
            GearslipLog.w("Ignoring invalid stored value for $key: $stored", tag)
        }
        return fallback
    }

    fun init(context: Context) {
        app = context.applicationContext
        scaleFlow.value = lenientParse(KEY_SCALE, AppSettings.getString(app, KEY_SCALE, "1.0"), 1f) { it.toFloatOrNull()?.coerceIn(0.5f, 1.5f) }
        iconSizeFlow.value = lenientParse(KEY_ICON_SIZE, AppSettings.getString(app, KEY_ICON_SIZE, "1.0"), 1f) { it.toFloatOrNull()?.coerceIn(0f, 1f) }
        openFlow.value = AppSettings.getString(app, KEY_OPEN, HOME)
        lastNavFlow.value = AppSettings.getString(app, KEY_LAST_NAV, "").ifEmpty { null }
        lastMediaFlow.value = AppSettings.getString(app, KEY_LAST_MEDIA, "").ifEmpty { null }
        lastMediaUsedMsFlow.value = lenientParse(KEY_LAST_MEDIA_USED_MS, AppSettings.getString(app, KEY_LAST_MEDIA_USED_MS, "0"), 0L) { it.toLongOrNull() }
        // r35 migration, same one-time pattern as PHONE -> MATERIAL_YOU
        // above: the old car_app_theme value mixed a palette with a mode,
        // so it splits into car_scheme + car_appearance_mode via
        // migrateLegacyTheme (see SchemeMode.kt) and the old key is
        // cleared, so the migration can never re-run and overwrite a
        // later choice. Both new keys are always written together here,
        // so a later init that finds either one present trusts the new
        // keys and never looks at the old key again. A fresh install
        // (no keys at all) lands on NEUTRAL + SYSTEM, which is exactly
        // the old FOLLOW_SYSTEM default look.
        val storedScheme = AppSettings.getString(app, KEY_SCHEME, "")
        val storedMode = AppSettings.getString(app, KEY_APPEARANCE_MODE, "")
        if (storedScheme.isEmpty() && storedMode.isEmpty()) {
            val legacy = AppSettings.getString(app, KEY_THEME, "")
            val (scheme, mode) = if (legacy.isEmpty()) {
                ColorScheme.NEUTRAL to AppearanceMode.SYSTEM
            } else {
                migrateLegacyTheme(legacy)
            }
            schemeFlow.value = scheme
            modeFlow.value = mode
            AppSettings.putString(app, KEY_SCHEME, scheme.name)
            AppSettings.putString(app, KEY_APPEARANCE_MODE, mode.name)
            if (legacy.isNotEmpty()) AppSettings.putString(app, KEY_THEME, "")
        } else {
            schemeFlow.value = lenientParse(KEY_SCHEME, storedScheme, ColorScheme.NEUTRAL) {
                runCatching { ColorScheme.valueOf(it) }.getOrNull()
            }
            modeFlow.value = lenientParse(KEY_APPEARANCE_MODE, storedMode, AppearanceMode.SYSTEM) {
                runCatching { AppearanceMode.valueOf(it) }.getOrNull()
            }
        }
        darkTypeFlow.value = lenientParse(KEY_DARK_TYPE, AppSettings.getString(app, KEY_DARK_TYPE, DarkModeType.OLED.name), DarkModeType.OLED) {
            runCatching { DarkModeType.valueOf(it) }.getOrNull()
        }
        autoNightModeFlow.value = lenientParse(KEY_AUTO_NIGHT_MODE, AppSettings.getString(app, KEY_AUTO_NIGHT_MODE, AutoNightMode.OFF.name), AutoNightMode.OFF) {
            runCatching { AutoNightMode.valueOf(it) }.getOrNull()
        }
        autoNightStartFlow.value = lenientParse(KEY_AUTO_NIGHT_START, AppSettings.getString(app, KEY_AUTO_NIGHT_START, "${21 * 60}"), 21 * 60) { it.toIntOrNull()?.coerceIn(0, 1439) }
        autoNightEndFlow.value = lenientParse(KEY_AUTO_NIGHT_END, AppSettings.getString(app, KEY_AUTO_NIGHT_END, "${7 * 60}"), 7 * 60) { it.toIntOrNull()?.coerceIn(0, 1439) }
        tileSizeFlow.value = lenientParse(KEY_TILE_SIZE, AppSettings.getString(app, KEY_TILE_SIZE, "1.0"), 1f) { it.toFloatOrNull()?.coerceIn(0.5f, 1.5f) }
        // r20 migration, same pattern as PHONE -> MATERIAL_YOU above: Keycap was
        // replaced by Edge, so a stored "keycap" becomes "edge" (and the migrated
        // value is persisted) instead of falling through byId to Frost.
        val storedUiTheme = AppSettings.getString(app, KEY_UI_THEME, GsThemes.default.id)
        uiThemeFlow.value = if (storedUiTheme == "keycap") {
            GsThemes.Edge.id.also { AppSettings.putString(app, KEY_UI_THEME, GsThemes.Edge.id) }
        } else {
            storedUiTheme
        }
        brightnessFlow.value = lenientParse(KEY_BRIGHTNESS, AppSettings.getString(app, KEY_BRIGHTNESS, "1.0"), 1f) { it.toFloatOrNull()?.coerceIn(0.05f, 1f) }
        // 2026-10-25: the default is FIT, reversing the earlier
        // Fill default — Fill on a portrait phone crops the top and
        // bottom off, which is the "way too zoomed in" complaint. A
        // stored FILL is migrated to FIT once as well (Fill stays one
        // tap away in the mirror chrome and in Settings below), so an
        // existing install that never chose Fill explicitly gets the
        // fixed default instead of keeping the broken one silently.
        val storedFit = AppSettings.getString(app, KEY_MIRROR_FIT, "")
        mirrorFitFlow.value = when (storedFit) {
            "FILL" -> MirrorFit.FIT.also { AppSettings.putString(app, KEY_MIRROR_FIT, MirrorFit.FIT.name) }
            "FIT" -> MirrorFit.FIT
            else -> MirrorFit.FIT
        }
        autoplayFlow.value = AppSettings.getString(app, KEY_AUTOPLAY, "false") == "true"
        autoplayStopsFlow.value = lenientParse(KEY_AUTOPLAY_STOPS, AppSettings.getString(app, KEY_AUTOPLAY_STOPS, "0"), 0) { it.toIntOrNull() }
        pipeAudioFlow.value = AppSettings.getString(app, KEY_PIPE_AUDIO, "true") == "true"
        // Until the driver sets it, on for USB audio and off for Bluetooth, where the map app's
        // own voice already reaches the car.
        speakDirectionsFlow.value = AppSettings.getString(app, KEY_SPEAK_DIRECTIONS, pipeAudioFlow.value.toString()) == "true"
        bluetoothWarningFlow.value = AppSettings.getString(app, KEY_BLUETOOTH_WARNING, "true") == "true"
        locationWarningFlow.value = AppSettings.getString(app, KEY_LOCATION_WARNING, "true") == "true"
        nightFlow.value = lenientParse(KEY_NIGHT, AppSettings.getString(app, KEY_NIGHT, NightMode.AUTO.name), NightMode.AUTO) {
            runCatching { NightMode.valueOf(it) }.getOrNull()
        }
        pinnedFlow.value = AppSettings.getString(app, KEY_PINNED, "")
            .split(",").filter { it.isNotEmpty() }.toSet()
        appOrderFlow.value = AppSettings.getString(app, KEY_APP_ORDER, "")
            .split(",").filter { it.isNotEmpty() }
        iconPackFlow.value = AppSettings.getString(app, KEY_ICON_PACK, "").ifEmpty { null }
        iconOverridesFlow.value = decodeOverrides(AppSettings.getString(app, KEY_ICON_OVERRIDES, ""))
        manualPacksFlow.value = decodeManualPacks(AppSettings.getString(app, KEY_ICON_MANUAL_PACKS, ""))
        systemSpeechFlow.value = AppSettings.getString(app, KEY_SYSTEM_SPEECH, "false") == "true"
        phoneMicFlow.value = AppSettings.getString(app, KEY_PHONE_MIC, "false") == "true"
        hotwordFlow.value = AppSettings.getString(app, KEY_HOTWORD, "false") == "true"
        hotwordPhoneMicFlow.value = AppSettings.getString(app, KEY_HOTWORD_PHONE_MIC, "false") == "true"
        bargeInFlow.value = AppSettings.getString(app, KEY_BARGE_IN, "true") == "true"
        callSpeakerFlow.value = AppSettings.getString(app, KEY_CALL_SPEAKER, "false") == "true"
        playerSpeedFlow.value = lenientParse(KEY_PLAYER_SPEED, AppSettings.getString(app, KEY_PLAYER_SPEED, "1.0"), 1f) { it.toFloatOrNull() }
        playerSkipSecFlow.value = lenientParse(KEY_PLAYER_SKIP_SEC, AppSettings.getString(app, KEY_PLAYER_SKIP_SEC, "10"), 10) { it.toIntOrNull() }
        mediaCardDockFlow.value = mediaCardDockFromStored(AppSettings.getString(app, KEY_MEDIA_CARD_DOCK, ""))
        // r97 graduation migrations, same one-time pattern as the
        // retired r65/r83 blocks: a missing new key means first run
        // on r97, so the old experimental state seeds it once and
        // the new key is persisted at once; a present key is trusted.
        // The retired key names below are literals on purpose: their
        // constants are deleted, and these reads must never run again
        // after the new keys exist. Dock: on exactly when the old
        // experimental opt-in was on, so visible placement is
        // preserved (ON + stored choice reproduces the old gated
        // behavior; OFF reproduces the free END placement). Map
        // theme: MERIDIAN only when experiments were on AND (the
        // Meridian toggle was on OR the legacy choice parses to
        // Meridian, covering a pre-r65 jumper); otherwise THEMED,
        // which is the default for fresh installs. The legacy choice
        // key is cleared so it can never re-run.
        val storedDockEnabled = AppSettings.getString(app, KEY_MEDIA_CARD_DOCK_ENABLED, "")
        mediaCardDockEnabledFlow.value = if (storedDockEnabled.isEmpty()) {
            (AppSettings.getString(app, "car_experimental_features", "false") == "true").also {
                AppSettings.putString(app, KEY_MEDIA_CARD_DOCK_ENABLED, it.toString())
            }
        } else {
            storedDockEnabled == "true"
        }
        val storedMapTheme = AppSettings.getString(app, KEY_MAP_THEME, "")
        mapThemeFlow.value = if (storedMapTheme.isEmpty()) {
            val experimentsOn = AppSettings.getString(app, "car_experimental_features", "false") == "true"
            val meridianOn = AppSettings.getString(app, "car_meridian_chrome", "false") == "true"
            val legacyChrome = AppSettings.getString(app, "car_map_chrome", "")
            val theme = if (experimentsOn && (meridianOn || mapChromeFromStored(legacyChrome) == MapChrome.MERIDIAN)) {
                MapChrome.MERIDIAN
            } else {
                MapChrome.THEMED
            }
            AppSettings.putString(app, KEY_MAP_THEME, theme.name)
            AppSettings.putString(app, "car_map_chrome", "")
            theme
        } else {
            mapChromeFromStored(storedMapTheme)
        }
        // r173 (audit §5 5-27): the retired seed keys are cleared once
        // the new keys exist, so they can never re-run a migration.
        // This sits after BOTH branches, not inside the map-theme
        // branch alone: a user already migrated on r97–r172 has both
        // new keys present, so neither branch runs, and an in-branch
        // clear would never fire for them. The clear is behavior-free:
        // the seeds are only read inside the two branches above, which
        // have already run by this point on a first-run load, and a
        // later load never reads them at all.
        AppSettings.putString(app, "car_experimental_features", "")
        AppSettings.putString(app, "car_meridian_chrome", "")
        widgetsDismissedFlow.value = AppSettings.getString(app, KEY_WIDGETS_DISMISSED, "false") == "true"
        hiddenWidgetsFlow.value = AppSettings.getString(app, KEY_WIDGETS_HIDDEN, "")
            .split(",").mapNotNull { runCatching { WidgetKind.valueOf(it) }.getOrNull() }.toSet()
        hiddenAppsFlow.value = AppSettings.getString(app, KEY_APPS_HIDDEN, "")
            .split(",").filter { it.isNotEmpty() }.toSet()
        seenSafetyWarningFlow.value = AppSettings.getString(app, KEY_SEEN_SAFETY_WARNING, "false") == "true"
        unitsFlow.value = lenientParse(KEY_UNITS, AppSettings.getString(app, KEY_UNITS, Units.AUTO.name), Units.AUTO) {
            runCatching { Units.valueOf(it) }.getOrNull()
        }
        autoImmersiveFlow.value = AutoImmersiveDelay.fromStored(AppSettings.getString(app, KEY_AUTO_IMMERSIVE, ""))
        phoneAppsVirtualFlow.value = AppSettings.getString(app, KEY_PHONE_APPS_VIRTUAL, "false") == "true"
        whatsNewFlow.value = AppSettings.getString(app, KEY_WHATS_NEW, "true") == "true"
        whatsNewSeenFlow.value = lenientParse(KEY_WHATS_NEW_SEEN, AppSettings.getString(app, KEY_WHATS_NEW_SEEN, "0"), 0) { it.toIntOrNull() }
        // Voice shortcuts (r19) live in the same prefs; loading them here means the car
        // assistant sees phone-side edits on the next connection.
        VoiceShortcuts.ensureLoaded(app)
        refreshAutoNight()
    }

    /**
     * Recomputes whether Auto night is active right now. Cheap (last-known
     * location only, no fresh fix): call it on a timer from the car UI and
     * the phone Settings screen, plus on every setter below. Sunrise &
     * sunset with no location stays inactive, never silently wrong.
     */
    fun refreshAutoNight() {
        if (!::app.isInitialized) {
            autoNightActiveFlow.value = false
            return
        }
        autoNightActiveFlow.value = NightAuto.isAutoNightNow(
            app, autoNightModeFlow.value, autoNightStartFlow.value, autoNightEndFlow.value,
        )
    }

    fun setAutoNightMode(mode: AutoNightMode) {
        autoNightModeFlow.value = mode
        AppSettings.putString(app, KEY_AUTO_NIGHT_MODE, mode.name)
        refreshAutoNight()
    }

    fun setAutoNightStart(minutes: Int) {
        val v = minutes.coerceIn(0, 1439)
        autoNightStartFlow.value = v
        AppSettings.putString(app, KEY_AUTO_NIGHT_START, v.toString())
        refreshAutoNight()
    }

    fun setAutoNightEnd(minutes: Int) {
        val v = minutes.coerceIn(0, 1439)
        autoNightEndFlow.value = v
        AppSettings.putString(app, KEY_AUTO_NIGHT_END, v.toString())
        refreshAutoNight()
    }

    fun setScale(value: Float) {
        // Phase 9: UI size is a 50%-150% slider (Phase 8's 100%-150% put
        // the default 100% at the slider's zero end, so the user could
        // never go smaller). Coerce both the setter and the loaded value
        // to that range; the old presets (100/125/150) still survive in it.
        val v = value.coerceIn(0.5f, 1.5f)
        scaleFlow.value = v
        AppSettings.putString(app, KEY_SCALE, v.toString())
    }

    fun setIconSize(value: Float) {
        val v = value.coerceIn(0f, 1f)
        iconSizeFlow.value = v
        AppSettings.putString(app, KEY_ICON_SIZE, v.toString())
    }

    fun setTileSize(value: Float) {
        val v = value.coerceIn(0.5f, 1.5f)
        tileSizeFlow.value = v
        AppSettings.putString(app, KEY_TILE_SIZE, v.toString())
    }

    fun setDarkModeType(type: DarkModeType) {
        darkTypeFlow.value = type
        AppSettings.putString(app, KEY_DARK_TYPE, type.name)
    }

    fun setOpenOnConnect(id: String) {
        openFlow.value = id
        AppSettings.putString(app, KEY_OPEN, id)
    }

    fun setLastNav(component: String) {
        lastNavFlow.value = component
        AppSettings.putString(app, KEY_LAST_NAV, component)
    }

    fun setLastMedia(component: String) {
        lastMediaFlow.value = component
        AppSettings.putString(app, KEY_LAST_MEDIA, component)
    }

    fun setColorScheme(scheme: ColorScheme) {
        schemeFlow.value = scheme
        AppSettings.putString(app, KEY_SCHEME, scheme.name)
    }



    fun setMediaCardDock(dock: MediaCardDock) {
        mediaCardDockFlow.value = dock
        AppSettings.putString(app, KEY_MEDIA_CARD_DOCK, dock.name)
    }

    fun setMediaCardDockEnabled(on: Boolean) {
        mediaCardDockEnabledFlow.value = on
        AppSettings.putString(app, KEY_MEDIA_CARD_DOCK_ENABLED, on.toString())
    }

    fun setMapTheme(theme: MapChrome) {
        mapThemeFlow.value = theme
        AppSettings.putString(app, KEY_MAP_THEME, theme.name)
    }







    fun setAppearanceMode(mode: AppearanceMode) {
        modeFlow.value = mode
        AppSettings.putString(app, KEY_APPEARANCE_MODE, mode.name)
    }

    /** Persists a driver-set brightness; clamped so the screen can never go fully black. */
    fun setBrightness(value: Float) {
        brightnessFlow.value = value.coerceIn(0.05f, 1f)
        AppSettings.putString(app, KEY_BRIGHTNESS, brightnessFlow.value.toString())
    }

    // Audit fix (2026-10-25, M1): the flow used to initialise to
    // FILL while init() migrates any stored value to FIT, so any
    // reader before init() saw the reversed default. FIT from birth.
    private val mirrorFitFlow = MutableStateFlow(MirrorFit.FIT)

    /** Screen-sharing fit; Fit is the default. Applies the next time mirroring starts. */
    val mirrorFit: StateFlow<MirrorFit> = mirrorFitFlow

    fun setMirrorFit(fit: MirrorFit) {
        mirrorFitFlow.value = fit
        AppSettings.putString(app, KEY_MIRROR_FIT, fit.name)
    }

    fun setUiTheme(id: String) {
        uiThemeFlow.value = id
        AppSettings.putString(app, KEY_UI_THEME, id)
    }

    fun setAutoplay(on: Boolean) {
        autoplayFlow.value = on
        AppSettings.putString(app, KEY_AUTOPLAY, on.toString())
    }

    fun setLastMediaUsedMs(ms: Long) {
        lastMediaUsedMsFlow.value = ms
        AppSettings.putString(app, KEY_LAST_MEDIA_USED_MS, ms.toString())
    }

    fun setAutoplayStops(n: Int) {
        autoplayStopsFlow.value = n
        AppSettings.putString(app, KEY_AUTOPLAY_STOPS, n.toString())
    }

    /**
     * Takes effect at once: switching to Bluetooth mid-drive stops the capture, and switching
     * back asks for it again (or waits for the car, if none is connected).
     */
    fun setPipeAudio(on: Boolean) {
        // Saved even when unchanged, so picking the default still counts as a choice.
        AppSettings.putString(app, KEY_PIPE_AUDIO, on.toString())
        if (pipeAudioFlow.value == on) return
        pipeAudioFlow.value = on
        // Audit note (2026-10-25, B10): this coupling runs ONCE —
        // only while speak-directions was never set — so toggling
        // pipe audio later never silently changes it again.
        if (AppSettings.getString(app, KEY_SPEAK_DIRECTIONS, "") == "") speakDirectionsFlow.value = on
        if (on) CarAudio.request() else CarAudio.release()
    }

    fun setSpeakDirections(on: Boolean) {
        speakDirectionsFlow.value = on
        AppSettings.putString(app, KEY_SPEAK_DIRECTIONS, on.toString())
    }

    fun setBluetoothWarning(on: Boolean) {
        bluetoothWarningFlow.value = on
        AppSettings.putString(app, KEY_BLUETOOTH_WARNING, on.toString())
    }

    fun setLocationWarning(on: Boolean) {
        locationWarningFlow.value = on
        AppSettings.putString(app, KEY_LOCATION_WARNING, on.toString())
    }


    fun setSystemSpeech(on: Boolean) {
        systemSpeechFlow.value = on
        AppSettings.putString(app, KEY_SYSTEM_SPEECH, on.toString())
    }

    fun setPhoneMicForVoice(on: Boolean) {
        phoneMicFlow.value = on
        AppSettings.putString(app, KEY_PHONE_MIC, on.toString())
    }

    fun setHotword(on: Boolean) {
        hotwordFlow.value = on
        AppSettings.putString(app, KEY_HOTWORD, on.toString())
    }

    fun setHotwordPhoneMic(on: Boolean) {
        hotwordPhoneMicFlow.value = on
        AppSettings.putString(app, KEY_HOTWORD_PHONE_MIC, on.toString())
    }

    fun setBargeIn(on: Boolean) {
        bargeInFlow.value = on
        AppSettings.putString(app, KEY_BARGE_IN, on.toString())
    }

    fun setCallSpeaker(on: Boolean) {
        callSpeakerFlow.value = on
        AppSettings.putString(app, KEY_CALL_SPEAKER, on.toString())
    }

    fun setPlayerSpeed(speed: Float) {
        playerSpeedFlow.value = speed
        AppSettings.putString(app, KEY_PLAYER_SPEED, speed.toString())
    }

    fun setPlayerSkipSec(sec: Int) {
        playerSkipSecFlow.value = sec
        AppSettings.putString(app, KEY_PLAYER_SKIP_SEC, sec.toString())
    }

    /**
     * Video player scale mode + brightness, persisted (Notscape
     * playerScale / playerBrightness, r195). The scale label is one
     * of Fit/Stretch/Fill/Crop; the brightness is "system" (follow
     * the car's brightness) or a float 0.05..1. The player's own
     * brightness is separate from the car's global brightness: it
     * is restored when the player opens and never changes the car
     * setting. Stored under the car_ prefix like every other
     * CarSettings key (the r173 hygiene test requires it); the
     * accessor names carry Mariner's playerScale/playerBrightness.
     */
    fun playerScaleLabel(): String = subtitleSetting(KEY_PLAYER_SCALE, "Fit")
    fun setPlayerScaleLabel(label: String) = AppSettings.putString(app, KEY_PLAYER_SCALE, label)
    fun playerBrightnessValue(): Float? = playerBrightnessFromStored(subtitleSetting(KEY_PLAYER_BRIGHTNESS, "system"))
    fun setPlayerBrightnessValue(value: Float?) = AppSettings.putString(app, KEY_PLAYER_BRIGHTNESS, playerBrightnessToStored(value))

    /**
     * Subtitle styling values (Notscape subFont/subSize/subColor/subBg/
     * subEdge), written by the Subtitles section in car Settings
     * (audit fix, 2026-10-25). Until any is set, every read returns
     * its default and the player's subtitle view keeps the system
     * caption style untouched, exactly as Notscape does when nothing
     * is set. Guarded: the player screen can compose before init in
     * principle, and must never crash.
     */
    fun subtitleSetting(key: String, default: String): String = runCatching {
        AppSettings.getString(app, key, default)
    }.getOrDefault(default)
    fun subtitleFont(): String = subtitleSetting(KEY_SUB_FONT, "")
    fun subtitleSize(): String = subtitleSetting(KEY_SUB_SIZE, "")
    fun subtitleColor(): String = subtitleSetting(KEY_SUB_COLOR, "")
    fun subtitleBg(): String = subtitleSetting(KEY_SUB_BG, "")
    fun subtitleEdge(): String = subtitleSetting(KEY_SUB_EDGE, "")
    // Audit fix (2026-10-25, B3/F5): the Settings page below
    // finally writes these; until it existed every read returned
    // its default and the player kept the system caption style.
    fun setSubtitleFont(value: String) = AppSettings.putString(app, KEY_SUB_FONT, value)
    fun setSubtitleSize(value: String) = AppSettings.putString(app, KEY_SUB_SIZE, value)
    fun setSubtitleColor(value: String) = AppSettings.putString(app, KEY_SUB_COLOR, value)
    fun setSubtitleBg(value: String) = AppSettings.putString(app, KEY_SUB_BG, value)
    fun setSubtitleEdge(value: String) = AppSettings.putString(app, KEY_SUB_EDGE, value)






    fun setWidgetsDismissed(dismissed: Boolean) {
        widgetsDismissedFlow.value = dismissed
        AppSettings.putString(app, KEY_WIDGETS_DISMISSED, dismissed.toString())
    }

    fun setWidgetHidden(kind: WidgetKind, hidden: Boolean) {
        val updated = if (hidden) hiddenWidgetsFlow.value + kind else hiddenWidgetsFlow.value - kind
        hiddenWidgetsFlow.value = updated
        AppSettings.putString(app, KEY_WIDGETS_HIDDEN, updated.joinToString(",") { it.name })
    }

    /**
     * r153 (audit §4 A4): the launcher's hidden-apps set, mirroring [setWidgetHidden] — a
     * persisted comma-joined set of component ids, filtered in [launcherOrder]. Built-ins the
     * car needs (Settings, Exit) are never hidden: hiding them is refused here, and the
     * filter itself keeps them even if an older stored set names them.
     */
    fun setAppHidden(componentId: String, hidden: Boolean) {
        if (componentId == BUILT_IN_PREFIX + "settings" || componentId == BUILT_IN_PREFIX + "exit") return
        val updated = if (hidden) hiddenAppsFlow.value + componentId else hiddenAppsFlow.value - componentId
        hiddenAppsFlow.value = updated
        AppSettings.putString(app, KEY_APPS_HIDDEN, updated.joinToString(","))
    }

    fun setNightMode(mode: NightMode) {
        nightFlow.value = mode
        AppSettings.putString(app, KEY_NIGHT, mode.name)
        CarEnvironment.refresh()
    }

    /** Long-pressed onto or off the nav bar. Silently does nothing past [MAX_PINNED] rather than
     * bumping the oldest pin - a driver who filled the bar on purpose shouldn't lose one by accident. */
    fun togglePin(component: String) {
        val current = pinnedFlow.value
        val next = when {
            component in current -> current - component
            current.size >= MAX_PINNED -> return
            else -> current + component
        }
        pinnedFlow.value = next
        AppSettings.putString(app, KEY_PINNED, next.joinToString(","))
    }

    fun setAppOrder(ids: List<String>) {
        appOrderFlow.value = ids
        AppSettings.putString(app, KEY_APP_ORDER, ids.joinToString(","))
    }

    /** The icon pack's package, or null for the apps' own icons. */
    fun setIconPack(pkg: String?) {
        iconPackFlow.value = pkg
        AppSettings.putString(app, KEY_ICON_PACK, pkg ?: "")
    }

    /** Records a manually entered pack package, once, in entry order. */
    fun addManualPack(pkg: String) {
        if (pkg in manualPacksFlow.value) return
        val next = manualPacksFlow.value + pkg
        manualPacksFlow.value = next
        AppSettings.putString(app, KEY_ICON_MANUAL_PACKS, encodeManualPacks(next))
    }

    /** Sets (or, with null, clears) one app's per-pack icon override. */
    fun setIconOverride(componentId: String, drawable: String?) {
        val next = if (drawable == null) iconOverridesFlow.value - componentId
            else iconOverridesFlow.value + (componentId to drawable)
        iconOverridesFlow.value = next
        AppSettings.putString(app, KEY_ICON_OVERRIDES, encodeOverrides(next))
    }
}

/** Stored player brightness (Mariner playerBrightness): "system" means follow the car's brightness; anything else is a float clamped to 0.05..1. */
internal fun playerBrightnessFromStored(stored: String): Float? =
    if (stored == "system") null else stored.toFloatOrNull()?.coerceIn(0.05f, 1f)

/** Stored player brightness, written back: null is "system", anything else its float. */
internal fun playerBrightnessToStored(value: Float?): String =
    if (value == null) "system" else value.coerceIn(0.05f, 1f).toString()
