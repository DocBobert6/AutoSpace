package app.autospace.car

import android.graphics.Typeface
import android.view.LayoutInflater
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.BrightnessMedium
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Forward30
import androidx.compose.material.icons.filled.Forward5
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Redo
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Replay30
import androidx.compose.material.icons.filled.Replay5
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import app.autospace.R
import app.autospace.car.theme.GsIconButton
import app.autospace.car.theme.GsThemes
import app.autospace.car.theme.LocalGsTheme
import app.autospace.car.theme.clusterOnAccent
import app.autospace.car.theme.frostBar
import app.autospace.notify.CarMotion
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * AutoSpace's video player, opened from the browser's media finder — since
 * Phase 6's exact-player build, Notscape Mariner's browser video player
 * (PlayerActivity, 0.0.83 + Phase D completion) ported into the car, in
 * the Phase 6 AVKit layout language where the two already matched (top
 * capsule, centre circles, bottom title + options capsule, slim scrubber,
 * 3.5s tap-to-show auto-hide).
 *
 * One player per screen, created in composition and released in onDispose —
 * Close, Back, and Home all stop audio fully, because the player dies with
 * the screen (no background audio after leaving it; that would need a
 * hoisted player + session, a separate phase).
 *
 * Passenger-gated video (Robert 2026-10-25 05:40, explicitly
 * REVERSING the old locked parked-only decision for the passenger
 * case only): while [CarMotion] says the car is moving, entering
 * the player shows the "Are you driving?" gate (see PassengerGate);
 * "Yes" falls back to the audio-only branch below, "I'm a
 * passenger" shows the video picture while moving. The gate is
 * per-entry and never persisted, and it re-appears on a
 * parked→moving transition while video is showing. When the car
 * stops, video returns to the normal layout without re-asking.
 * Honest limits, unchanged: with no location permission or no
 * recent GPS fix CarMotion answers "not moving", so the gate does
 * not appear (fail-open, by design), and the app cannot verify
 * the tapper is actually a passenger on a driver-visible screen.
 *
 * Car adaptations to Notscape's player (only these; everything else ports
 * as-is): touch targets stay car-large (centre circles 72/96/60dp, not
 * Notscape's phone 56/76/48dp); NO downloader anywhere in the player
 * (explicitly excluded); NO phone PiP (a car Presentation has no PiP
 * window — Close player is the car equivalent); NO phone brightness/volume
 * drag gestures (the car already has its own brightness slider and volume
 * controls); the overflow menu is gone (Close + Stop in the top capsule
 * cover it; scrubber + skip buttons cover Restart); the driving branch
 * shows transport only, not the options capsule; the error screen's Close
 * is the car's Back (both return to the browser).
 *
 * r118: the mini video card and this player share one live position
 * (see VideoPositionSync). Expanding from the mini card and
 * minimizing from here (the top capsule's mini-card button) both
 * seek automatically to the shared position — no Resume prompt on a
 * switch. The prompt now appears only for a fresh open after the
 * app was closed, when no live position exists. The minimize button
 * lives in the parked top capsule only; the driving branch keeps
 * transport only, and the mini card has its own passenger gate on
 * Home for anything minimized while driving.
 */

/**
 * Phase 9 immersive fullscreen: the player publishes its controls
 * visibility here so CarUi can hide the nav bar with it. CarUi reads
 * this flow; the player writes it on every controls change and resets
 * it to true when it leaves, so a hidden bar can never outlive the
 * player. Defaults true, so the bar shows until the player says
 * otherwise (and while paused/driving/error/listen mode, when the
 * player never hides its controls at all).
 */
object PlayerImmersiveState {
    val controlsVisible = MutableStateFlow(true)
}

/**
 * Player-local brightness override, r22. While the player is open and this
 * is non-null, CarUi's brightness dim uses this value INSTEAD of the
 * persisted global CarSettings.brightness — it never writes that setting,
 * and it is cleared when the player leaves, so the car brightness returns
 * exactly as it was. Both mechanisms are the same black-overlay alpha in
 * CarUi (the car has no window-brightness control on a projected display),
 * so the override REPLACES the global dim, it never stacks on top of it:
 * with an override of 1f and a global of 0.5f there is no dim at all, and
 * with an override of 0.3f and a global of 1f the dim is 0.7, not 0.7 on
 * top of anything else. While the override is active, the nav-bar
 * brightness sheet still writes the global setting (it persists for after
 * the player closes) but does not visibly change the player until then —
 * the player slider is the visible authority while the player is open.
 */
object PlayerBrightnessOverride {
    val override = MutableStateFlow<Float?>(null)
}

@Composable
fun VideoPlayerScreen(urls: List<String>, titles: List<String?>, startIndex: Int, onClose: () -> Unit, isPrivate: Boolean = false) {
    val context = LocalContext.current
    val navigator = LocalCarNavigator.current
    var retryKey by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var isPlaying by remember { mutableStateOf(false) }
    var isBuffering by remember { mutableStateOf(false) }
    var stallRecoveries by remember { mutableIntStateOf(0) }
    var currentIndex by remember { mutableIntStateOf(startIndex.coerceIn(0, (urls.size - 1).coerceAtLeast(0))) }
    // Index the position poll last saw, so the media-item transition
    // listener can tell which item just ended (for resume clearing) even
    // though the player has already moved on by the time it fires.
    var lastSeenIndex by remember { mutableIntStateOf(startIndex.coerceIn(0, (urls.size - 1).coerceAtLeast(0))) }
    // Player-local brightness (r22): null = no override, follow the car's
    // brightness. Set only by the player brightness slider below; published
    // to PlayerBrightnessOverride, cleared when the player leaves. r195 G7:
    // the slider value persists (Mariner playerBrightness) and is restored
    // when the player opens — the car's own brightness is never written.
    var showBrightnessRow by remember { mutableStateOf(false) }
    var playerBrightness by remember { mutableStateOf<Float?>(CarSettings.playerBrightnessValue()) }
    val carBrightness by CarSettings.brightness.collectAsState()
    // Resume candidate (r22): the stored position for the opening item
    // only, when it falls in the meaningful window (10s in to 95% of
    // duration). Non-null means the player starts PAUSED behind the
    // Resume/Restart prompt below instead of playing from the start.
    // r118: the shared-position open runs first. A pending switch
    // (an explicit mini expand or full-player minimize) is consumed
    // exactly once and wins; else the last live position for the
    // opening URL in this process; either one seeks silently, with
    // no Resume prompt. Only when neither exists does the r22 prompt
    // appear — i.e. only for a fresh open after the app was closed,
    // when the in-memory holder is empty.
    val switchMs = remember(urls, startIndex) {
        urls.getOrNull(startIndex.coerceIn(0, (urls.size - 1).coerceAtLeast(0)))?.let { VideoPositionSync.consumeSwitch(it) }
    }
    // r231: a browser handoff/takeover also carries rate + volume.
    val switchRateVolume = remember(urls, startIndex) {
        urls.getOrNull(startIndex.coerceIn(0, (urls.size - 1).coerceAtLeast(0)))
            ?.let { VideoPositionSync.consumeSwitchRateVolume(it) }
            ?: (null to null)
    }
    var suppressTakeoverRestore by remember { mutableStateOf(false) }
    val liveMs = remember(urls, startIndex) {
        if (switchMs != null) null
        else urls.getOrNull(startIndex.coerceIn(0, (urls.size - 1).coerceAtLeast(0)))?.let { VideoPositionSync.livePositionFor(it) }
    }
    val initialSeekMs = switchMs ?: liveMs ?: 0L
    var resumePromptMs by remember(urls, startIndex) {
        mutableStateOf(
            if (switchMs != null || liveMs != null) null
            else urls.getOrNull(startIndex.coerceIn(0, (urls.size - 1).coerceAtLeast(0)))?.let { url ->
                PlayerResume.loadPosition(context, url)
                    ?.takeIf { PlayerResume.isMeaningful(it.positionMs, it.durationMs) }
                    ?.positionMs
            },
        )
    }
    var listenMode by remember { mutableStateOf(false) }
    // Controls overlay: shown on tap/interaction, auto-hide ~3.5s after the
    // last touch while playing. They NEVER hide while paused (otherwise
    // there would be nothing to resume with), while driving (audio controls
    // must stay reachable), in listen mode (Notscape: chrome stays up there),
    // or on an error screen. Any control tap resets the timer; tapping the
    // video itself toggles.
    var controlsVisible by remember { mutableStateOf(true) }
    var interactionKey by remember { mutableIntStateOf(0) }
    fun touchControls() { controlsVisible = true; interactionKey++ }
    // Controls lock (r195 G5, Mariner P-m20): when locked, the top
    // capsule, centre transport and bottom chrome all hide, and a
    // cover swallows every gesture except the unlock button. The
    // passenger gate and the error screen are drawn outside the
    // video branch, so the lock can never cover them.
    var controlsLocked by remember { mutableStateOf(false) }

    // Scaling (Notscape Phase C item 6): resize mode + pinch zoom/pan. The
    // PlayerView rides a TextureView (res/layout/autospace_player_view.xml)
    // so the graphicsLayer transform below really moves the picture. The
    // mode persists across player opens (r195 G7, Mariner playerScale);
    // zoom/pan reset on track change, mode change, and entering listen mode.
    var scaleMode by remember { mutableStateOf(scaleModeFromLabel(CarSettings.playerScaleLabel())) }
    var pinchScale by remember { mutableFloatStateOf(1f) }
    var panX by remember { mutableFloatStateOf(0f) }
    var panY by remember { mutableFloatStateOf(0f) }
    var showScaleRow by remember { mutableStateOf(false) }
    var transformActive by remember { mutableStateOf(false) }
    fun baseScale() = if (scaleMode == ScaleMode.CROP) 1.25f else 1f
    fun effScale() = baseScale() * pinchScale
    fun resetZoom() { pinchScale = 1f; panX = 0f; panY = 0f }
    var playerViewRef by remember { mutableStateOf<PlayerView?>(null) }
    fun applyScaleMode(m: ScaleMode) {
        scaleMode = m
        CarSettings.setPlayerScaleLabel(m.label)
        resetZoom()
        playerViewRef?.resizeMode = when (m) {
            ScaleMode.STRETCH -> AspectRatioFrameLayout.RESIZE_MODE_FILL
            ScaleMode.FILL, ScaleMode.CROP -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            ScaleMode.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
        }
    }

    // Speed (persisted) and skip interval (persisted; default 10, Notscape's).
    val persistedSpeed by CarSettings.playerSpeed.collectAsState()
    val persistedSkipSec by CarSettings.playerSkipSec.collectAsState()
    var speed by remember {
        mutableFloatStateOf(switchRateVolume.first ?: persistedSpeed)
    }
    var skipSec by remember { mutableIntStateOf(persistedSkipSec) }
    var sleepMinutes by remember { mutableIntStateOf(0) }
    var gestureLabel by remember { mutableStateOf("") }

    // Audio / subtitle / quality track selection (Notscape Phase D).
    var audioTracks by remember { mutableStateOf<List<TrackChoice>>(emptyList()) }
    var textTracks by remember { mutableStateOf<List<TrackChoice>>(emptyList()) }
    var selectedAudioId by remember { mutableStateOf<String?>(null) }
    var selectedTextId by remember { mutableStateOf<String?>(null) }
    var subtitlesOff by remember { mutableStateOf(false) }
    var showAudioRow by remember { mutableStateOf(false) }
    // Sidecar subtitles (r195 G6c, Mariner Beta.58(6)): a .vtt/.srt/.ttml
    // file sitting beside a local video is picked up automatically and
    // offered in the Subtitles row like any embedded track. sidecarAuto
    // marks an auto-discovered set, so a new item's discovery starts
    // clean instead of carrying the old item's file.
    var sidecarSubs by remember { mutableStateOf<List<MediaItem.SubtitleConfiguration>>(emptyList()) }
    var sidecarAuto by remember { mutableStateOf(false) }
    // r153 (audit §4 A6): the playlist sheet's toggle, alongside the other option rows.
    var showPlaylistRow by remember { mutableStateOf(false) }
    var showTextRow by remember { mutableStateOf(false) }
    var videoTracks by remember { mutableStateOf<List<TrackChoice>>(emptyList()) }
    var selectedVideoId by remember { mutableStateOf<String?>(null) }
    var showQualityRow by remember { mutableStateOf(false) }
    var parsedQualities by remember { mutableStateOf<List<ParsedQuality>>(emptyList()) }
    var selectedParsedBw by remember { mutableStateOf<Long?>(null) }

    fun closeAllRows() { showScaleRow = false; showAudioRow = false; showTextRow = false; showQualityRow = false; showBrightnessRow = false; showPlaylistRow = false }

    fun buildItems(): List<MediaItem> = urls.mapIndexed { i, u ->
        val builder = MediaItem.Builder().setUri(u).setMediaId(u)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(titles.getOrNull(i) ?: "").build())
            .setSubtitleConfigurations(if (i == currentIndex) sidecarSubs else emptyList())
        when (VideoUrl.kindOf(u)) {
            VideoUrl.Kind.HLS -> builder.setMimeType(MimeTypes.APPLICATION_M3U8)
            VideoUrl.Kind.DASH -> builder.setMimeType(MimeTypes.APPLICATION_MPD)
            else -> builder
        }
        builder.build()
    }

    val player = remember(urls, retryKey) {
        PlayerNet.buildPlayer(context)
            .apply {
                // Audio focus is handled here, via setAudioAttributes' second argument:
                // there is no separate setHandleAudioFocus call on the player in
                // Media3 1.11 (that call fails to resolve and poisons the whole
                // chain's type inference).
                setAudioAttributes(
                    androidx.media3.common.AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                        .build(),
                    true,
                )
                setPlaybackSpeed(speed)
                switchRateVolume.second?.let { volume = it }
                setMediaItems(buildItems(), currentIndex, initialSeekMs)
                prepare()
                // A pending resume prompt holds playback until the user
                // picks Resume or Restart; otherwise play straight away.
                // r234: entering while moving is the exception — the
                // passenger gate is up from the first frame and the
                // video plays behind it until it is answered; the
                // resume prompt follows the gate, not the reverse.
                playWhenReady = resumePromptMs == null || CarMotion.moving
            }
    }
    // Saves the current item's position (r22). A sub-10s position leaves
    // any stored entry untouched, and a >=95% position removes it, per
    // PlayerResume.save — so this is safe to call on pause, stop, and
    // dispose alike, including at position 0 before first play.
    // r194: the persisted half is gated on !private; the live half is not.
    fun saveCurrentPosition() {
        val idx = player.currentMediaItemIndex
        if (player.mediaItemCount == 0 || idx !in urls.indices) return
        val pos = player.currentPosition.coerceAtLeast(0L)
        val dur = player.duration.let { if (it == C.TIME_UNSET) 0L else it.coerceAtLeast(0L) }
        // r194: the persisted write is gated on !private (Mariner's
        // shouldSavePlaybackPosition) — a private-tab video never
        // leaves a resume entry behind. The in-memory holder below
        // stays ungated: it dies with the process.
        if (shouldSavePlaybackPosition(isPrivate)) {
            PlayerResume.save(context, urls[idx], pos, dur)
        }
        // r118: the same save feeds the shared live position, under
        // the same three-way rule (see VideoPositionSync).
        VideoPositionSync.saveLikeResume(urls[idx], pos, dur)
    }
    fun refreshTracks(p: Player) {
        val groups = p.currentTracks.groups
        val audios = mutableListOf<TrackChoice>()
        val texts = mutableListOf<TrackChoice>()
        val videos = mutableListOf<Pair<TrackChoice, Int>>()
        var selA: String? = null
        var selT: String? = null
        groups.forEachIndexed { gi, g ->
            if (g.type == C.TRACK_TYPE_VIDEO) {
                for (ti in 0 until g.length) {
                    val f = g.getTrackFormat(ti)
                    val label = when {
                        f.height > 0 -> "${f.height}p"
                        f.width > 0 -> "${f.width}x${f.height}"
                        else -> "Video ${videos.size + 1}"
                    }
                    videos.add(TrackChoice(gi, ti, label, "$gi:$ti") to f.height)
                }
                return@forEachIndexed
            }
            if (g.type != C.TRACK_TYPE_AUDIO && g.type != C.TRACK_TYPE_TEXT) return@forEachIndexed
            for (ti in 0 until g.length) {
                val f = g.getTrackFormat(ti)
                val fallback = if (g.type == C.TRACK_TYPE_AUDIO) "Audio ${audios.size + 1}" else "Subtitles ${texts.size + 1}"
                val label = f.label?.takeIf { it.isNotBlank() }
                    ?: f.language?.takeIf { it.isNotBlank() && it != "und" }
                        ?.let { runCatching { java.util.Locale.forLanguageTag(it).displayLanguage }.getOrNull() }
                    ?: fallback
                val choice = TrackChoice(gi, ti, label, "$gi:$ti")
                if (g.type == C.TRACK_TYPE_AUDIO) {
                    audios.add(choice)
                    if (g.isTrackSelected(ti)) selA = choice.id
                } else {
                    texts.add(choice)
                    if (g.isTrackSelected(ti)) selT = choice.id
                }
            }
        }
        audioTracks = audios
        textTracks = texts
        videoTracks = videos.sortedByDescending { it.second }.map { it.first }
        selectedAudioId = selA
        selectedTextId = selT
        subtitlesOff = texts.isNotEmpty() && selT == null
    }
    fun selectAudio(choice: TrackChoice) {
        val group = player.currentTracks.groups.getOrNull(choice.groupIndex) ?: return
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, choice.trackIndex))
            .build()
        selectedAudioId = choice.id
    }
    fun selectText(choice: TrackChoice?) {
        val builder = player.trackSelectionParameters.buildUpon()
        if (choice == null) {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            subtitlesOff = true
            selectedTextId = null
        } else {
            val group = player.currentTracks.groups.getOrNull(choice.groupIndex) ?: return
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, choice.trackIndex))
            subtitlesOff = false
            selectedTextId = choice.id
        }
        player.trackSelectionParameters = builder.build()
    }
    fun selectVideo(choice: TrackChoice?) {
        val builder = player.trackSelectionParameters.buildUpon()
            .setMinVideoBitrate(0)
            .setMaxVideoBitrate(Int.MAX_VALUE)
        if (choice == null) {
            builder.clearOverridesOfType(C.TRACK_TYPE_VIDEO)
            selectedVideoId = null
        } else {
            val group = player.currentTracks.groups.getOrNull(choice.groupIndex) ?: return
            builder.setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, choice.trackIndex))
            selectedVideoId = choice.id
        }
        selectedParsedBw = null
        player.trackSelectionParameters = builder.build()
    }
    fun selectParsedQuality(bandwidth: Long?) {
        val builder = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
        if (bandwidth == null) {
            builder.setMinVideoBitrate(0).setMaxVideoBitrate(Int.MAX_VALUE)
        } else {
            builder.setMinVideoBitrate(bandwidth.toInt()).setMaxVideoBitrate(bandwidth.toInt())
        }
        selectedVideoId = null
        selectedParsedBw = bandwidth
        player.trackSelectionParameters = builder.build()
    }

    val listener = remember {
        object : Player.Listener {
            override fun onIsPlayingChanged(v: Boolean) { isPlaying = v }
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                    // Natural end of an item: it completed, so its saved
                    // position goes (r22). Manual Next/Prev saves first in
                    // the button handler instead, so it is not cleared here.
                    // r194: clearing is a persisted write too — gated
                    // on !private, so a private completion cannot
                    // erase a non-private resume entry for the URL.
                    if (shouldSavePlaybackPosition(isPrivate)) {
                        urls.getOrNull(lastSeenIndex)?.let { PlayerResume.clear(context, it) }
                    }
                }
                lastSeenIndex = player.currentMediaItemIndex
                currentIndex = player.currentMediaItemIndex
                refreshTracks(player)
            }
            override fun onTracksChanged(tracks: Tracks) { refreshTracks(player) }
            override fun onPlayerError(e: PlaybackException) {
                error = e.message ?: "This video could not be played."
            }
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) {
                    // Playlist end: the finishing item completed, so its
                    // saved position goes (r22). mediaId is the URL here.
                    if (shouldSavePlaybackPosition(isPrivate)) {
                        player.currentMediaItem?.mediaId?.let { PlayerResume.clear(context, it) }
                    }
                }
                isBuffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_READY) {
                    stallRecoveries = 0
                    refreshTracks(player)
                }
            }
        }
    }
    DisposableEffect(player) {
        // r231: a fresh player (first open or post-retry) restores
        // the takeover page video when it leaves.
        suppressTakeoverRestore = false
        player.addListener(listener)
        // Hardware NEXT/PREVIOUS while this screen is up: seek the video by the
        // live skip-seconds setting, never skip a music track (see CarKeys.videoSeekHandler).
        // Registered here, at screen level, so it is live while the passenger gate dialog
        // is up too (the gate sits inside this composition and audio keeps playing), and
        // it is cleared BEFORE the player is released below, so no press can ever reach
        // a released player through it. The handler consumes every press while set:
        // when the player is not usable (STATE_IDLE covers not-yet-prepared and error
        // states; mediaItemCount == 0 covers nothing loaded) it does NOTHING — no seek
        // attempt, no crash, and no fall-through to music track skip. seekTo leaves
        // playWhenReady untouched, so a seek while paused stays paused, exactly like
        // the on-screen scrubber. Rapid presses each read currentPosition at press
        // time, so each steps from the latest seek target; ExoPlayer collapses
        // successive seeks natively rather than queueing a wild jump. Boundaries are
        // clamped here (0 at the start, duration at the end); a live/unknown duration
        // (TIME_UNSET) is only floored at 0. This touches NOTHING else: the on-screen
        // Prev/Next media-item buttons and the double-tap ±10s gesture are unchanged,
        // and the skip amount is read live from CarSettings.playerSkipSec at press
        // time, not from this screen's remembered skipSec copy.
        CarKeys.videoSeekHandler = { forward ->
            runCatching {
                if (player.mediaItemCount > 0 && player.playbackState != Player.STATE_IDLE) {
                    val deltaMs = CarSettings.playerSkipSec.value.coerceAtLeast(0) * 1000L
                    val dur = player.duration
                    val target = (player.currentPosition + if (forward) deltaMs else -deltaMs)
                        .coerceAtLeast(0L)
                    player.seekTo(if (dur > 0) target.coerceAtMost(dur) else target)
                }
            }
            true
        }
        onDispose {
            // r231: leaving a takeover player restores the page
            // video at this position, unhides and resumes it, and
            // exits page fullscreen. A retry recreates the player
            // without leaving, so it suppresses the restore.
            if (!suppressTakeoverRestore) {
                BrowserTakeoverState.url?.let { takeoverUrl ->
                    val currentUrl = urls.getOrNull(player.currentMediaItemIndex)
                    val restoreMs = if (currentUrl == takeoverUrl) {
                        player.currentPosition.coerceAtLeast(0L)
                    } else {
                        VideoPositionSync.livePositionFor(takeoverUrl) ?: 0L
                    }
                    GeckoBrowser.restoreTakeover(
                        takeoverUrl, restoreMs,
                        player.playbackParameters.speed, player.volume,
                    )
                }
            }
            // Leaving the player saves the position first (r22), while the
            // player still reports one — after release it reports nothing.
            // After a Stop press the position already reads 0, so this is
            // a no-op there and the pre-stop save in the Stop handler
            // stands.
            saveCurrentPosition()
            CarKeys.videoSeekHandler = null
            player.removeListener(listener)
            player.release()
        }
    }

    // r221 (audit P-08): the shared motion flow — 1 s ticks (GPS only
    // updates every 2 s) keep video-blanking lag to ~1–3 s.
    val moving by CarMotion.movingFlow.collectAsState(initial = CarMotion.moving)
    // Passenger gate, same per-session, never-persisted rule as
    // the browser's (corrected 2026-10-25: stopping does NOT clear
    // the allowance, so moving again does not re-ask a passenger
    // who already answered; answering "Yes" just leaves
    // passengerAllowed false,
    // which drops the player into the audio-only branch below.
    // r234: the gate state is correct from the FIRST frame. It
    // used to start closed and rely on the effect below to open
    // it, so an entry already moving composed the audio-only
    // branch first and the dialog depended on effect timing
    // against the shared motion flow. The driver's "Yes" is now
    // latched in state too (driverAnswered): a stop lapses it so
    // the next parked-to-moving transition re-asks, and stopping
    // never clears a passenger allowance.
    var gateOpen by remember { mutableStateOf(CarMotion.moving) }
    var passengerAllowed by remember { mutableStateOf(false) }
    var driverAnswered by remember { mutableStateOf(false) }
    // r235: an unanswered gate blocks auto-immersive and exits it.
    androidx.compose.runtime.SideEffect { AutoImmersiveState.setPlayerGateOpen(gateOpen) }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { AutoImmersiveState.setPlayerGateOpen(false) }
    }
    LaunchedEffect(moving) {
        if (!moving) { gateOpen = false; driverAnswered = false }
        else if (playerGateShouldOpen(moving, passengerAllowed, driverAnswered)) {
            gateOpen = true
        }
    }
    // r221 (audit P-10): the position read lives in scrubberRow now — the
    // only place that displays it. The index mirror stays here: the
    // track-change effects key on currentIndex and must run even while the
    // scrubber is hidden (or the player is paused), so the mirror reads the
    // two indices on the same 500 ms cadence as the old poll. Two int reads
    // only — no position read, no duration read, no sync write.
    LaunchedEffect(player) {
        while (true) {
            currentIndex = player.currentMediaItemIndex
            lastSeenIndex = player.currentMediaItemIndex
            delay(500)
        }
    }
    val currentTitle = titles.getOrNull(currentIndex) ?: urls.getOrNull(currentIndex) ?: "Video"
    val currentUrl = urls.getOrNull(currentIndex) ?: ""

    fun seekBy(deltaMs: Long) {
        // r221 (audit P-10): the position lives in scrubberRow now — read
        // the player directly instead of a cached tick.
        val cur = player.currentPosition
        val d = player.duration
        val target = (cur + deltaMs).coerceAtLeast(0L)
        player.seekTo(if (d > 0) target.coerceAtMost(d) else target)
    }
    fun cycleSpeed() {
        val steps = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
        val next = steps[(steps.indexOf(speed) + 1) % steps.size]
        speed = next
        CarSettings.setPlayerSpeed(next)
        player.setPlaybackSpeed(next)
    }
    fun cycleSleep() {
        val steps = listOf(0, 10, 20, 30, 60)
        sleepMinutes = steps[(steps.indexOf(sleepMinutes) + 1) % steps.size]
    }

    LaunchedEffect(player) { resetZoom() }
    // A new item starts on Auto: last item's manual quality override (and
    // its row) never follows the queue.
    LaunchedEffect(currentIndex) {
        resetZoom()
        selectedVideoId = null
        selectedParsedBw = null
        showQualityRow = false
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
            .setMinVideoBitrate(0)
            .setMaxVideoBitrate(Int.MAX_VALUE)
            .build()
    }
    // Parsed HLS qualities: when the player exposes fewer than two
    // renditions for an HLS master, the master's own variant list drives
    // the selector instead, and a pick is an exact bitrate pin. Probed by
    // content (#EXTM3U + #EXT-X-STREAM-INF), not by name. DASH renditions
    // come through the player's own track list, so no manifest parse is
    // needed there. The probe carries the player's browser identity, the
    // page's Referer, and the site's cookies — the same identity playback
    // itself uses (see PlayerNet.probeHeaders).
    LaunchedEffect(currentIndex) {
        parsedQualities = emptyList()
        val u = urls.getOrNull(currentIndex) ?: return@LaunchedEffect
        if (!u.startsWith("http", ignoreCase = true)) return@LaunchedEffect
        val text = withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val conn = java.net.URL(u).openConnection() as java.net.HttpURLConnection
                conn.connectTimeout = 10_000
                conn.readTimeout = 10_000
                // r193: the fetch carries the player's own browser
                // identity, the page's Referer, and the site's cookies
                // (HTTPS only for Referer/Cookie) — cookie-gated CDNs
                // refused this fetch (403) while the video played
                // in-page, and the failure was silent, so the quality
                // row simply never appeared on those videos.
                PlayerNet.probeHeaders(u).forEach { (name, value) ->
                    conn.setRequestProperty(name, value)
                }
                conn.inputStream.bufferedReader().use { reader ->
                    val sb = StringBuilder()
                    var line = reader.readLine() ?: return@use null
                    sb.append(line)
                    if (!line.trim().trimStart('﻿').startsWith("#EXTM3U")) return@use null
                    sb.append('\n').append(reader.readText())
                    sb.toString().take(300_000)
                }
            }.getOrNull()
        } ?: return@LaunchedEffect
        if (!text.contains("#EXT-X-STREAM-INF")) return@LaunchedEffect
        val found = mutableListOf<ParsedQuality>()
        val lines = text.lines()
        for (i in lines.indices) {
            val line = lines[i]
            if (!line.startsWith("#EXT-X-STREAM-INF")) continue
            val bw = Regex("BANDWIDTH=(\\d+)").find(line)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
            val res = Regex("RESOLUTION=(\\d+)x(\\d+)").find(line)
            val height = res?.groupValues?.get(2)?.toIntOrNull() ?: 0
            found.add(
                ParsedQuality(
                    label = when {
                        height > 0 -> "${height}p"
                        bw > 0 -> String.format(java.util.Locale.US, "%.1f Mbps", bw / 1_000_000.0)
                        else -> "Variant"
                    },
                    bandwidth = bw,
                ),
            )
        }
        parsedQualities = found.sortedByDescending { it.bandwidth }.distinctBy { it.label }
    }
    LaunchedEffect(controlsVisible, isPlaying, moving, interactionKey, error, listenMode) {
        if (controlsVisible && isPlaying && !moving && error == null && !listenMode) {
            delay(3_500)
            controlsVisible = false
            closeAllRows()
        }
    }
    // Phase 9 immersive: publish every controls change for CarUi, and
    // reset to shown when the player leaves, so the nav bar can never
    // stay hidden after the player closes. Tap toggles controls and
    // nav bar together because both read the same published value.
    LaunchedEffect(controlsVisible) {
        PlayerImmersiveState.controlsVisible.value = controlsVisible
    }
    DisposableEffect(Unit) {
        onDispose {
            PlayerImmersiveState.controlsVisible.value = true
            // The player-local brightness override dies with the player
            // (r22): the car's own brightness returns on the next screen.
            PlayerBrightnessOverride.override.value = null
        }
    }
    // Publish the player-local brightness override (r22); null publishes
    // "no override", i.e. follow the car's brightness.
    LaunchedEffect(playerBrightness) {
        PlayerBrightnessOverride.override.value = playerBrightness
    }
    // Sidecar discovery (r195 G6c): re-runs per item. Only plain file
    // paths have siblings directly; AutoSpace offline sources are
    // content:// URIs, so those resolve through the file's display
    // name into the public Downloads folder, where both the video and
    // any subtitle downloaded beside it live. A content:// URI from
    // anywhere else has no sibling to find.
    LaunchedEffect(currentIndex) {
        if (sidecarAuto) sidecarSubs = emptyList()
        val u = urls.getOrNull(currentIndex) ?: return@LaunchedEffect
        val found = withContext(kotlinx.coroutines.Dispatchers.IO) { findSidecarFile(context, u) }
            ?: return@LaunchedEffect
        val mime = sidecarMimeFor(found) ?: return@LaunchedEffect
        sidecarSubs = listOf(
            MediaItem.SubtitleConfiguration.Builder(android.net.Uri.fromFile(java.io.File(found)))
                .setMimeType(mime).setLanguage("und").build()
        )
        sidecarAuto = true
    }
    // Rebuild the load when a sidecar arrives, keeping the position
    // and the play/pause state (Mariner's shape, with the resume
    // prompt respected: a pending prompt holds playback, so play()
    // only runs when the player was already playing).
    LaunchedEffect(sidecarSubs) {
        if (sidecarSubs.isEmpty()) return@LaunchedEffect
        val pos = player.currentPosition.coerceAtLeast(0)
        val idx = player.currentMediaItemIndex
        val wasPlaying = player.playWhenReady
        player.setMediaItems(buildItems(), idx, pos)
        player.prepare()
        if (wasPlaying) player.play()
    }
    // Pausing saves the position (r22) — including the sleep timer's
    // pause, which is just a pause. At composition start isPlaying is
    // false with position 0, which PlayerResume.save ignores, so a
    // pending resume candidate survives an unplayed open.
    LaunchedEffect(isPlaying) {
        if (!isPlaying) saveCurrentPosition()
    }
    LaunchedEffect(sleepMinutes) {
        if (sleepMinutes > 0) {
            delay(sleepMinutes * 60_000L)
            player.pause()
            sleepMinutes = 0
        }
    }
    // Stall watchdog (Notscape 0.0.9995): a healthy buffer resolves in
    // seconds. Still buffering after 8 s with play intent: rebuild the load
    // at the current position, at most twice per item. Notscape leaves a
    // third stall buffering; the car build fails honestly instead, with a
    // named error on the error screen.
    LaunchedEffect(player, isBuffering) {
        if (!isBuffering) return@LaunchedEffect
        delay(8_000)
        if (player.playbackState == Player.STATE_BUFFERING && player.playWhenReady) {
            if (stallRecoveries < 2) {
                stallRecoveries++
                val idx = player.currentMediaItemIndex
                val at = player.currentPosition.coerceAtLeast(0)
                player.stop()
                player.setMediaItems(buildItems(), idx, at)
                player.prepare()
                player.play()
            } else {
                error = "The stream stalled and could not recover."
            }
        }
    }
    LaunchedEffect(isPlaying) { playerViewRef?.keepScreenOn = isPlaying }
    LaunchedEffect(playerViewRef) { if (playerViewRef != null) applyScaleMode(scaleMode) }
    LaunchedEffect(gestureLabel) {
        if (gestureLabel.isNotEmpty()) { delay(900); gestureLabel = "" }
    }
    // Hold-to-scan (Notscape iOS-style): holding a side of the video scans
    // through it in 3-second steps until release.
    val scanScope = rememberCoroutineScope()
    var scanJob by remember { mutableStateOf<Job?>(null) }
    fun startScan(dir: Int) {
        scanJob?.cancel()
        scanJob = scanScope.launch {
            while (true) {
                val d = if (player.duration == C.TIME_UNSET) 0L else player.duration.coerceAtLeast(0)
                player.seekTo((player.currentPosition + dir * 3_000L).coerceIn(0L, d))
                gestureLabel = if (dir > 0) "Fast-forward »" else "« Rewind"
                delay(220)
            }
        }
    }
    fun stopScan() {
        scanJob?.cancel()
        scanJob = null
        if (gestureLabel == "Fast-forward »" || gestureLabel == "« Rewind") gestureLabel = ""
    }
    fun openRow(row: String) {
        touchControls()
        val wasScale = row == "scale" && showScaleRow
        val wasAudio = row == "audio" && showAudioRow
        val wasText = row == "text" && showTextRow
        val wasQuality = row == "quality" && showQualityRow
        val wasBrightness = row == "brightness" && showBrightnessRow
        val wasPlaylist = row == "playlist" && showPlaylistRow
        closeAllRows()
        when (row) {
            "scale" -> showScaleRow = !wasScale
            "playlist" -> showPlaylistRow = !wasPlaylist
            "audio" -> showAudioRow = !wasAudio
            "text" -> showTextRow = !wasText
            "quality" -> showQualityRow = !wasQuality
            // Closing the row keeps the override (like closing the
            // quality row keeps the quality pick); Reset in the row, or
            // leaving the player, clears it.
            "brightness" -> showBrightnessRow = !wasBrightness
        }
    }
    // Shared by the parked centre cluster and the driving audio layout.
    @Composable
    fun centreCluster() {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            if (urls.size > 1) {
                PlayerIconButton(
                    Icons.Filled.SkipPrevious, "Previous",
                    { saveCurrentPosition(); player.seekToPreviousMediaItem(); touchControls() },
                    size = 60.dp, iconSize = 30.dp,
                )
            }
            if (isBuffering) {
                Spacer(Modifier.size(72.dp))
            } else {
                PlayerCircle(72.dp, { seekBy(-skipSec * 1000L); touchControls() }) { SkipBackIcon(skipSec) }
            }
            // Play/pause with Notscape's buffering treatment: while
            // buffering, the button fills and empties in a steady cycle
            // (tween 1600, Reverse) — a buffer has no honest progress.
            // Notscape's fill is primary at 0.35 over the frost circle,
            // and the icon is onSurface, not onPrimary: the old Gs
            // Primary box (primary background, onPrimary icon) is gone.
            PlayerCircle(96.dp, { if (isPlaying) player.pause() else player.play(); touchControls() }) {
                // r221 (audit G-10): the buffering fill is drawn, not laid
                // out — the old inner Box re-measured on every animation
                // frame. The transition exists only while buffering, and
                // the colour is read once at composition, not per frame.
                val bufferFill = if (isBuffering) {
                    rememberInfiniteTransition(label = "bufferFill").animateFloat(
                        initialValue = 0f, targetValue = 1f,
                        animationSpec = infiniteRepeatable(animation = tween(1600), repeatMode = RepeatMode.Reverse),
                        label = "bufferFillFrac",
                    )
                } else {
                    null
                }
                // r225 (Cluster only): the buffering fill is a progress fill, so it is blue.
                val bufferFillColor = clusterOnAccent().copy(alpha = 0.35f)
                Box(
                    Modifier.size(96.dp).clip(CircleShape)
                        .drawBehind {
                            val frac = bufferFill?.value ?: 0f
                            if (frac > 0f) drawRect(bufferFillColor, Offset.Zero, Size(size.width * frac, size.height))
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(44.dp),
                    )
                }
            }
            if (isBuffering) {
                Spacer(Modifier.size(72.dp))
            } else {
                PlayerCircle(72.dp, { seekBy(skipSec * 1000L); touchControls() }) { SkipForwardIcon(skipSec) }
            }
            if (urls.size > 1) {
                PlayerIconButton(
                    Icons.Filled.SkipNext, "Next",
                    { saveCurrentPosition(); player.seekToNextMediaItem(); touchControls() },
                    size = 60.dp, iconSize = 30.dp,
                )
            }
        }
    }
    @Composable
    fun scrubberRow(onVideo: Boolean = true) {
        // r221 (audit P-10): the 2 Hz position read lives here — the only
        // place that displays it — and only while playing, so a paused
        // player is never woken to read a position nobody watches. The
        // shared-position write fires only when the position moved at least
        // a second (or backwards, a seek), not on every tick.
        var position by remember { mutableStateOf(player.currentPosition to player.duration) }
        var lastWrittenPos by remember { mutableLongStateOf(-1L) }
        LaunchedEffect(player) {
            while (true) {
                if (player.isPlaying) {
                    position = player.currentPosition to player.duration
                }
                delay(500)
            }
        }
        val (pos, dur) = position
        LaunchedEffect(pos) {
            if (pos < lastWrittenPos || pos - lastWrittenPos >= 1_000) {
                urls.getOrNull(currentIndex)?.let { VideoPositionSync.update(it, pos.coerceAtLeast(0L)) }
                lastWrittenPos = pos
            }
        }
        val isLive = dur == C.TIME_UNSET || player.isCurrentMediaItemLive
        // Over video the times are white on the scrim; in the driving
        // audio layout they sit on the theme surface, so they take the
        // theme's colours instead (white there would be invisible).
        val timeColor = if (onVideo) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
        if (isLive) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                Text("LIVE", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = timeColor)
            }
        } else if (dur > 0) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(formatTime(pos), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = timeColor)
                Box(Modifier.weight(1f)) {
                    PlayerScrubber(
                        fraction = (pos.toFloat() / dur.toFloat()).coerceIn(0f, 1f),
                        // r225 (Cluster only): the scrubber is a progress
                        // fill, so it is blue — except over the video,
                        // where white stays for legibility over moving
                        // pictures (judgment call — one word changes it).
                        ink = if (LocalGsTheme.current.id == GsThemes.Cluster.id && !onVideo) MaterialTheme.colorScheme.secondary else timeColor,
                        onSeek = { fraction -> val target = (fraction * dur).toLong(); position = target to dur; player.seekTo(target); touchControls() },
                    )
                }
                Text(
                    "−" + formatTime((dur - pos).coerceAtLeast(0L)),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = timeColor,
                )
            }
        }
    }

    if (error != null) {
        // Error screen keeps the old pushed-down layout and always-visible
        // controls: there is nothing to auto-hide over. Close returns to
        // the browser, which is the car's Back here.
        Column(Modifier.fillMaxSize()) {
            PlayerScreenHeader(currentTitle, onClose)
            Column(
                Modifier.weight(1f).fillMaxWidth().padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    "Could not play this video.",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    error ?: "",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "Videos that need sign-in, DRM-locked streams, and YouTube pages " +
                        "are not playable here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    androidx.compose.material3.Button(onClick = {
                        suppressTakeoverRestore = true
                        error = null
                        retryKey++
                    }) { Text("Retry") }
                    androidx.compose.material3.OutlinedButton(onClick = onClose) { Text("Close") }
                }
            }
        }
    } else if (moving && !passengerAllowed && !gateOpen) {
        // Audio-only placeholder: no surface attached, so no video frame is sent.
        // This is the "Yes, I'm driving" branch of the passenger gate
        // (and the whole branch, before the gate existed). Note the
        // !gateOpen: while the gate is OPEN and unanswered, this
        // branch must NOT run — the video branch below stays composed
        // instead, so the surface stays attached and playback keeps
        // going behind the gate dialog (Robert 2026-10-25 08:15:
        // video must still be playing behind the popup; only "Yes"
        // drops to audio-only, and "I'm a passenger" then dismisses
        // with video already playing — no branch switch, so no
        // surface detach, no restart, no re-buffer). Nothing here
        // pauses the player: the only pause() calls are the sleep
        // timer and the transport button, neither gate-linked.
        // Controls stay visible and reachable while driving — they control audio.
        // The options capsule is parked chrome; driving shows transport only.
        Column(Modifier.fillMaxSize()) {
            PlayerScreenHeader(currentTitle, onClose)
            Column(
                Modifier.weight(1f).fillMaxWidth().padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    "Video hidden while driving — audio continues",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    currentTitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                scrubberRow(onVideo = false)
                Spacer(Modifier.height(12.dp))
                centreCluster()
                Spacer(Modifier.height(12.dp))
            }
        }
    } else {
        // Parked video: Notscape's iOS-26 player layout — one frosted capsule
        // of actions at the top-left, separate frosted transport circles in
        // the centre, and at the bottom a title block + options capsule over
        // a slim scrubber. Controls fade together and auto-hide while playing
        // (3.5s). Scrims/frost stand in for blur, which is never used over
        // the live stream (standing rule), even though a TextureView could
        // be backdrop-captured.
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            if (!listenMode) {
                AndroidView(
                    factory = { ctx ->
                        (LayoutInflater.from(ctx).inflate(R.layout.autospace_player_view, null) as PlayerView).apply {
                            playerViewRef = this
                        }
                    },
                    update = { pv ->
                        if (pv.player != player) pv.player = player
                        pv.resizeMode = when (scaleMode) {
                            ScaleMode.STRETCH -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                            ScaleMode.FILL, ScaleMode.CROP -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                            ScaleMode.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                        }
                        applySubtitleStyle(pv.context, pv)
                    },
                    onRelease = { it.player = null },
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        val eff = effScale()
                        scaleX = eff
                        scaleY = eff
                        translationX = panX
                        translationY = panY
                    },
                )
            } else {
                // Listen mode: headphones presentation, video surface gone.
                // Audio keeps playing from the same player; chrome stays up
                // (auto-hide is disabled in listen mode) and zoom is reset.
                Column(
                    Modifier.fillMaxSize().padding(32.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(Icons.Filled.Headphones, contentDescription = null, tint = Color.White, modifier = Modifier.size(96.dp))
                    Spacer(Modifier.height(16.dp))
                    Text(currentTitle, color = Color.White, style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(8.dp))
                    Text("Listen mode — audio continues", color = Color.White.copy(alpha = 0.7f))
                }
            }

            // Gesture layer, under the chrome so taps on buttons never reach it.
            // Four detectors, Notscape's arrangement: tap (with hold-to-scan),
            // drag (pan while zoomed), pinch counter, pinch transform.
            // NOT ported: phone brightness/volume drags (the car has its own
            // brightness slider and volume controls) and horizontal drag-seek
            // (the scrubber + skip buttons cover seeking; a car drag-seek is
            // imprecise and would fight pan-at-zoom).
            Box(
                Modifier.fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onPress = { offset ->
                                // Hold-to-scan lives in the SAME tap detector
                                // (Notscape Phase G repair): as a separate
                                // pointerInput it swallowed plain taps, so
                                // the controls only ever answered a slide.
                                // Arm after 480ms — a tap or double-tap
                                // releases long before that — then scan
                                // until the press ends.
                                val job = scanScope.launch {
                                    delay(480)
                                    startScan(if (offset.x < size.width / 2) -1 else 1)
                                }
                                tryAwaitRelease()
                                job.cancel()
                                stopScan()
                            },
                            onDoubleTap = { offset ->
                                val w = size.width
                                if (effScale() > 1.01f && offset.x > w / 3 && offset.x < 2 * w / 3) {
                                    // Zoomed: a centre double-tap resets the
                                    // zoom (side double-taps still seek).
                                    resetZoom()
                                    gestureLabel = "Zoom reset"
                                } else if (offset.x < w / 2) {
                                    player.seekTo((player.currentPosition - 10_000).coerceAtLeast(0))
                                    gestureLabel = "-10s"
                                } else {
                                    player.seekTo(player.currentPosition + 10_000)
                                    gestureLabel = "+10s"
                                }
                                touchControls()
                            },
                            onTap = {
                                if (controlsVisible) { controlsVisible = false; closeAllRows() }
                                else touchControls()
                            },
                        )
                    }
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDrag = { change, drag ->
                                if (transformActive) {
                                    // A pinch owns this gesture.
                                    change.consume()
                                    return@detectDragGestures
                                }
                                if (effScale() > 1.01f) {
                                    // Zoomed in: a one-finger drag pans the
                                    // picture (seek/brightness/volume return
                                    // at 1x — but the car has no surface
                                    // seek/brightness/volume gestures at
                                    // all, so at 1x a drag simply does
                                    // nothing).
                                    val eff = effScale()
                                    val maxX = (size.width * (eff - 1f) / 2f).coerceAtLeast(0f)
                                    val maxY = (size.height * (eff - 1f) / 2f).coerceAtLeast(0f)
                                    panX = (panX + drag.x).coerceIn(-maxX, maxX)
                                    panY = (panY + drag.y).coerceIn(-maxY, maxY)
                                    touchControls()
                                }
                                change.consume()
                            },
                        )
                    }
                    .pointerInput(Unit) {
                        // Pinch detection: this Compose version's
                        // detectTransformGestures has no start/end callbacks,
                        // so "a pinch is happening" is tracked by counting
                        // pressed pointers directly (Notscape 0.0.83).
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent()
                                transformActive = event.changes.count { it.pressed } >= 2
                            }
                        }
                    }
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            if (!listenMode) {
                                pinchScale = (pinchScale * zoom).coerceIn(1f, 3f)
                                val eff = effScale()
                                val maxX = (size.width * (eff - 1f) / 2f).coerceAtLeast(0f)
                                val maxY = (size.height * (eff - 1f) / 2f).coerceAtLeast(0f)
                                panX = (panX + pan.x).coerceIn(-maxX, maxX)
                                panY = (panY + pan.y).coerceIn(-maxY, maxY)
                                touchControls()
                            }
                        }
                    },
            )

            if (gestureLabel.isNotEmpty()) {
                Box(Modifier.align(Alignment.Center)) {
                    Text(
                        gestureLabel,
                        color = Color.White,
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.background(Color.Black.copy(alpha = 0.6f)).padding(12.dp),
                    )
                }
            }

            // ---- Top capsule: Close + Stop. No phone PiP in a car
            // Presentation — Close player is the car equivalent.
            AnimatedVisibility(
                visible = playerChromeVisible(controlsVisible, controlsLocked) && error == null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.TopStart),
            ) {
                Row(
                    Modifier.padding(16.dp)
                        .playerCapsule()
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PlayerIconButton(Icons.Filled.Close, "Close player", onClose, size = 56.dp, iconSize = 28.dp)
                    PlayerIconButton(
                        Icons.Filled.Stop, "Stop playback",
                        // Save BEFORE stop (r22): stop resets the reported
                        // position to 0, so the dispose save would be a
                        // no-op and the pre-stop position would be lost.
                        { saveCurrentPosition(); player.stop(); onClose },
                        size = 56.dp, iconSize = 28.dp,
                    )
                    // r231: no minimize during a fullscreen takeover:
                    // closing the player is what restores the page
                    // video, and a mini card would double the audio.
                    if (!BrowserTakeoverState.active) PlayerIconButton(
                        Icons.Filled.PictureInPictureAlt, "Minimize to mini card",
                        // r118: the reverse of the mini card's expand,
                        // position-preserving. Pause FIRST, so the mini
                        // player's creation can never overlap audible
                        // playback even if this screen's release lands
                        // a frame later in the same recomposition;
                        // then the switch position, then Home, where
                        // the mini card seeks to it. (popOut preserves
                        // a pending switch by design, so the order
                        // here — switch, then popOut — is safe.)
                        {
                            player.pause()
                            urls.getOrNull(currentIndex)?.let { url ->
                                VideoPositionSync.setSwitch(url, player.currentPosition.coerceAtLeast(0L))
                                // r194: minimize hands the mini the whole
                                // queue, so it can keep advancing after
                                // the handoff, like a fresh pop-out.
                                MiniVideoState.popOut(urls, titles, currentIndex, isPrivate)
                                navigator.home()
                            }
                        },
                        size = 56.dp, iconSize = 28.dp,
                    )
                }
            }

            // ---- Centre transport: separate frosted circles.
            AnimatedVisibility(
                visible = playerChromeVisible(controlsVisible, controlsLocked),
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.Center),
            ) {
                centreCluster()
            }

            // ---- Bottom: title + options capsule, then the slim scrubber.
            AnimatedVisibility(
                visible = playerChromeVisible(controlsVisible, controlsLocked),
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                Column(
                    Modifier.fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f)),
                            ),
                        )
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    // One row open at a time: opening one closes the others.
                    if (showScaleRow && !listenMode) {
                        Row(
                            Modifier.fillMaxWidth().padding(bottom = 10.dp),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            Row(
                                Modifier.playerCapsule()
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                ScaleMode.entries.forEach { m ->
                                    PlayerTextButton(
                                        m.label, selected = scaleMode == m,
                                        onClick = { touchControls(); applyScaleMode(m) },
                                    )
                                }
                            }
                        }
                    }
                    if (showQualityRow && (videoTracks.size > 1 || parsedQualities.size > 1)) {
                        Row(
                            Modifier.fillMaxWidth().padding(bottom = 10.dp),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            Row(
                                Modifier.playerCapsule()
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                    .horizontalScroll(rememberScrollState()),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                PlayerTextButton(
                                    "Auto", selected = selectedVideoId == null && selectedParsedBw == null,
                                    onClick = {
                                        touchControls()
                                        if (videoTracks.size > 1) selectVideo(null) else selectParsedQuality(null)
                                    },
                                )
                                if (videoTracks.size > 1) {
                                    videoTracks.forEach { choice ->
                                        PlayerTextButton(
                                            choice.label, selected = selectedVideoId == choice.id,
                                            onClick = { touchControls(); selectVideo(choice) },
                                        )
                                    }
                                } else {
                                    parsedQualities.forEach { q ->
                                        PlayerTextButton(
                                            q.label, selected = selectedParsedBw == q.bandwidth,
                                            onClick = { touchControls(); selectParsedQuality(q.bandwidth) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    // r153 (audit §4 A6): the playlist sheet — the queued titles in
                    // the player's own row style, tapping one seeks straight to it
                    // instead of stepping through the videos between. No
                    // PlayerResume change: resume stays per-URL as before.
                    if (showPlaylistRow && urls.size > 1) {
                        Column(
                            Modifier.fillMaxWidth().padding(bottom = 10.dp),
                            horizontalAlignment = Alignment.End,
                        ) {
                            Row(
                                Modifier.playerCapsule()
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Playlist", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            }
                            urls.forEachIndexed { i, url ->
                                Row(
                                    Modifier.fillMaxWidth().padding(bottom = 2.dp),
                                    horizontalArrangement = Arrangement.End,
                                ) {
                                    Row(
                                        Modifier.playerCapsule()
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                            .horizontalScroll(rememberScrollState()),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        PlayerTextButton(
                                            titles.getOrNull(i) ?: url, selected = i == currentIndex,
                                            onClick = {
                                                saveCurrentPosition()
                                                player.seekTo(i, 0)
                                                touchControls()
                                                showPlaylistRow = false
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (showAudioRow && audioTracks.isNotEmpty()) {
                        Row(
                            Modifier.fillMaxWidth().padding(bottom = 10.dp),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            Row(
                                Modifier.playerCapsule()
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                    .horizontalScroll(rememberScrollState()),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                audioTracks.forEach { choice ->
                                    PlayerTextButton(
                                        choice.label, selected = selectedAudioId == choice.id,
                                        onClick = { touchControls(); selectAudio(choice) },
                                    )
                                }
                            }
                        }
                    }
                    if (showTextRow && textTracks.isNotEmpty()) {
                        Row(
                            Modifier.fillMaxWidth().padding(bottom = 10.dp),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            Row(
                                Modifier.playerCapsule()
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                    .horizontalScroll(rememberScrollState()),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                PlayerTextButton(
                                    "Off", selected = subtitlesOff,
                                    onClick = { touchControls(); selectText(null) },
                                )
                                textTracks.forEach { choice ->
                                    PlayerTextButton(
                                        choice.label, selected = !subtitlesOff && selectedTextId == choice.id,
                                        onClick = { touchControls(); selectText(choice) },
                                    )
                                }
                            }
                        }
                    }
                    // Player-local brightness row (r22): nothing here
                    // shows until the brightness button is tapped. The
                    // slider is plain Material3 (the player uses zero Gs
                    // controls); the row is a frost capsule like the other
                    // option rows. Reset clears the override back to the
                    // car's brightness; hiding the row does not.
                    if (showBrightnessRow) {
                        Row(
                            Modifier.fillMaxWidth().padding(bottom = 10.dp),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            Row(
                                Modifier.playerCapsule()
                                    .padding(horizontal = 12.dp, vertical = 2.dp)
                                    .horizontalScroll(rememberScrollState()),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "${((playerBrightness ?: carBrightness) * 100).roundToInt()}%",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Slider(
                                    value = playerBrightness ?: carBrightness,
                                    onValueChange = {
                                        touchControls()
                                        playerBrightness = it.coerceIn(0.05f, 1f)
                                        CarSettings.setPlayerBrightnessValue(playerBrightness)
                                    },
                                    valueRange = 0.05f..1f,
                                    modifier = Modifier.width(220.dp).height(48.dp),
                                )
                                PlayerTextButton(
                                    "Reset", selected = playerBrightness == null,
                                    onClick = { touchControls(); playerBrightness = null; CarSettings.setPlayerBrightnessValue(null) },
                                )
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.Bottom) {
                        Column(Modifier.weight(1f).padding(end = 12.dp)) {
                            val host = remember(currentIndex) {
                                runCatching {
                                    android.net.Uri.parse(urls.getOrNull(currentIndex) ?: "").host ?: ""
                                }.getOrDefault("")
                            }
                            if (host.isNotBlank()) {
                                Text(
                                    host,
                                    color = Color.White.copy(alpha = 0.65f),
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                )
                            }
                            Text(
                                currentTitle,
                                color = Color.White,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            )
                        }
                        // Options capsule: listen, audio, quality, subtitles,
                        // scaling, speed, sleep. An active option's icon is
                        // tinted primary (Notscape's treatment); the scaling
                        // button is tinted whenever the mode is not Fit, and
                        // the sleep button whenever a timer is running.
                        Row(
                            Modifier.playerCapsule()
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PlayerIconButton(
                                Icons.Filled.Headphones, if (listenMode) "Show video" else "Listen mode",
                                {
                                    touchControls()
                                    listenMode = !listenMode
                                    if (listenMode) { resetZoom(); showScaleRow = false }
                                },
                                size = 56.dp, iconSize = 28.dp, active = listenMode,
                            )
                            if (audioTracks.size > 1) {
                                PlayerIconButton(
                                    Icons.Filled.Audiotrack, "Audio track",
                                    { openRow("audio") },
                                    size = 56.dp, iconSize = 28.dp, active = showAudioRow,
                                )
                            }
                            // r153 (audit §4 A6): the playlist button, shown only when
                            // there is actually a queue to list, like the audio and
                            // quality buttons gate on more than one track.
                            if (urls.size > 1) {
                                PlayerIconButton(
                                    Icons.Filled.List, "Playlist",
                                    { openRow("playlist") },
                                    size = 56.dp, iconSize = 28.dp, active = showPlaylistRow,
                                )
                            }
                            if ((videoTracks.size > 1 || parsedQualities.size > 1) && !listenMode) {
                                PlayerIconButton(
                                    Icons.Filled.HighQuality, "Video quality",
                                    { openRow("quality") },
                                    size = 56.dp, iconSize = 28.dp,
                                    active = showQualityRow || selectedVideoId != null || selectedParsedBw != null,
                                )
                            }
                            if (textTracks.isNotEmpty()) {
                                PlayerIconButton(
                                    Icons.Filled.Subtitles, "Subtitles",
                                    { openRow("text") },
                                    size = 56.dp, iconSize = 28.dp, active = showTextRow || !subtitlesOff,
                                )
                            }
                            // Player-local brightness (r22): sits with the
                            // subtitles/quality buttons; tapping it FIRST
                            // reveals the slider row above, nothing shows
                            // before that. This capsule exists only in the
                            // video branch, so in the audio-only driving
                            // branch the button is hidden outright (the
                            // whole capsule is absent there) — it is never
                            // a visible-but-dead button.
                            PlayerIconButton(
                                Icons.Filled.BrightnessMedium, "Brightness",
                                { openRow("brightness") },
                                size = 56.dp, iconSize = 28.dp,
                                active = showBrightnessRow || playerBrightness != null,
                            )
                            if (!listenMode) {
                                PlayerIconButton(
                                    Icons.Filled.AspectRatio, "Video scaling",
                                    { openRow("scale") },
                                    size = 56.dp, iconSize = 28.dp, active = showScaleRow || scaleMode != ScaleMode.FIT,
                                )
                            }
                            PlayerIconButton(
                                Icons.Filled.Lock, "Lock controls",
                                { touchControls(); closeAllRows(); controlsLocked = true },
                                size = 56.dp, iconSize = 28.dp,
                            )
                            PlayerTextButton(
                                if (speed == speed.toInt().toFloat()) "${speed.toInt()}×" else "${speed}×",
                                selected = false,
                                onClick = { touchControls(); cycleSpeed() },
                            )
                            PlayerTextButton(
                                if (sleepMinutes == 0) "Sleep" else "${sleepMinutes}m",
                                selected = sleepMinutes != 0,
                                onClick = { touchControls(); cycleSleep() },
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    scrubberRow()
                }
            }
            // r231: navigation over fullscreen video; tap opens maps.
            if (!listenMode) {
                NavVideoCard(onOpenMaps = { navigator.home() })
            }
            // r195 G5: the lock cover (Mariner P-m20). It swallows every
            // gesture except the unlock button itself. It lives inside
            // the video branch, so the error screen (a separate branch)
            // and the passenger gate (emitted after this Box) are never
            // covered by it — the hard rule for the lock.
            if (lockCoverVisible(controlsLocked, error)) {
                Box(
                    Modifier.fillMaxSize().clickable { },
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        PlayerIconButton(
                            Icons.Filled.LockOpen, "Unlock controls",
                            { controlsLocked = false; touchControls() },
                            size = 72.dp, iconSize = 48.dp,
                        )
                        Text(
                            "Tap to unlock",
                            color = Color.White,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
        }
    }
    // Passenger gate, emitted after the branch so it draws above the
    // video, the audio-only placeholder and the error screen alike.
    // "Yes" is NOT onClose: it keeps the player open on the
    // audio-only branch (the !gateOpen above then applies);
    // "I'm a passenger" dismisses with the video branch already
    // playing underneath. BACK rule unchanged: the player never
    // had a gate-specific BACK intercept, and none is added here —
    // BACK still leaves the player, exactly as before the gate.
    if (gateOpen) {
        VideoPassengerGateDialog(
            onDriving = { gateOpen = false; driverAnswered = true },
            onPassenger = { passengerAllowed = true; gateOpen = false },
        )
    }
    // Resume prompt (r22): player frost chrome only, same dim + capsule
    // language as the video passenger gate above. r234: it is NOT
    // drawn while the gate is open. Emitted after the gate, it used
    // to draw ON TOP of it (the old comment here claimed the
    // opposite), and its touch-swallowing scrim made the gate
    // behind it unreachable — on a fresh open while moving with a
    // saved position (the offline-library case) the driver saw a
    // resume prompt and then the audio-only branch, never the
    // passenger question. The gate is answered first; this follows.
    // Modal: the scrim swallows touches. Closing the player
    // without choosing leaves the stored position untouched (the dispose
    // save at position 0 is a no-op), so the prompt returns next open.
    if (resumePromptVisible(resumePromptMs != null, error != null, gateOpen)) {
        val candidate = resumePromptMs!!
        val openingUrl = urls.getOrNull(startIndex.coerceIn(0, (urls.size - 1).coerceAtLeast(0)))
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)).clickable(
                    indication = null,
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    onClick = {},
                ),
            )
            Box(
                Modifier.fillMaxWidth().padding(16.dp)
                    .playerCapsule(androidx.compose.foundation.shape.RoundedCornerShape(28.dp)),
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        "Resume this video?",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "You left off at ${formatTime(candidate)}.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(4.dp))
                    Box(
                        Modifier.fillMaxWidth().height(52.dp)
                            .playerCapsule(androidx.compose.foundation.shape.RoundedCornerShape(50))
                            .clickable(onClick = {
                                resumePromptMs = null
                                player.seekTo(candidate)
                                player.play()
                                touchControls()
                            }),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "Resume from ${formatTime(candidate)}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Box(
                        Modifier.fillMaxWidth().height(52.dp)
                            .playerCapsule(androidx.compose.foundation.shape.RoundedCornerShape(50))
                            .clickable(onClick = {
                                resumePromptMs = null
                                if (openingUrl != null && shouldSavePlaybackPosition(isPrivate)) PlayerResume.clear(context, openingUrl)
                                player.seekTo(0)
                                player.play()
                                touchControls()
                            }),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "Restart",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }
}

/**
 * The VIDEO passenger gate (Robert 2026-10-25 08:15, correcting the
 * same-day order that briefly restyled both gates): player frost
 * chrome ONLY — zero Gs controls, identical under every theme,
 * because this dialog sits over video and must wear the player's
 * material, not the kit's. The browser gate keeps the regular Gs
 * kit (see PassengerGateDialog); this one is a separate composable
 * at the player's own call site, sharing nothing but the texts.
 *
 * Texts, buttons, and the honesty-gate meaning are identical to
 * the browser gate, word for word — only the material differs.
 * The scrim is a DIM (Black 0.35), not the browser gate's 0.6 and
 * not opaque: the video behind it must stay visible and keep
 * playing (the video branch stays composed while this dialog is
 * up; see the !gateOpen audio-only condition). The scrim still
 * swallows every touch, so nothing behind the gate — video
 * controls included — is reachable until Yes or I'm a passenger
 * is tapped. In-composition overlay, never a real window, for the
 * same virtual-display reason as the browser gate.
 */
@Composable
private fun VideoPassengerGateDialog(
    onDriving: () -> Unit,
    onPassenger: () -> Unit,
) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        // Dimming, touch-swallowing scrim: video stays visible behind it.
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)).clickable(
                indication = null,
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                onClick = {},
            ),
        )
        Box(
            Modifier.fillMaxWidth().padding(16.dp)
                .playerCapsule(androidx.compose.foundation.shape.RoundedCornerShape(28.dp)),
        ) {
            Column(
                Modifier.fillMaxWidth().padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    "Are you driving?",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    "Browsing the web or watching video while driving is " +
                        "dangerous and could result in an accident, injury, " +
                        "or even death. Do not drive and browse or watch video.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                // Frost-pill buttons (player transport language), not GsButton.
                Box(
                    Modifier.fillMaxWidth().height(52.dp)
                        .playerCapsule(androidx.compose.foundation.shape.RoundedCornerShape(50))
                        .clickable(onClick = onDriving),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "Yes",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Box(
                    Modifier.fillMaxWidth().height(52.dp)
                        .playerCapsule(androidx.compose.foundation.shape.RoundedCornerShape(50))
                        .clickable(onClick = onPassenger),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "I'm a passenger",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

// ---- Notscape player chrome, exempt from AutoSpace's GsTheme styling ----
// Phase 8 (Robert 2026-10-25 00:32, correcting Phase 6/7): the player must
// be basically the exact same player as Notscape Mariner's, so its chrome
// wears Notscape's playerCapsule — the kit frostBar material — and NOT a
// Gs control, and it must NOT vary with GsTheme (Frost/Bare/Tactile/
// Keycap). Colours come from MaterialTheme's scheme (neutral/dynamic per
// scheme + mode), exactly as Notscape's do; on-video labels stay WHITE.
// Notscape's playerCapsule passes elevation 4dp (the kit default is 6dp);
// the car build uses 4dp to match Notscape's player, not the kit default.
// Car sizes are scale, not style, and stay: prev/next 60dp, skip 72dp,
// play-pause 96dp, options icons 56dp.
@Composable
private fun Modifier.playerCapsule(shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(50)): Modifier =
    this.frostBar(shape, elevation = 4.dp)

/** A frosted circular transport button, Notscape's FrostCircle, car-scaled. */
@Composable
private fun PlayerCircle(size: androidx.compose.ui.unit.Dp, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier.size(size).playerCapsule(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** A frost-capsule icon button: tint primary only when active, else onSurface (Notscape's rule). */
@Composable
private fun PlayerIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    size: androidx.compose.ui.unit.Dp = 56.dp,
    iconSize: androidx.compose.ui.unit.Dp = 28.dp,
    active: Boolean = false,
) {
    Box(
        modifier = Modifier.size(size).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon, contentDescription,
            // r225 (Cluster only): an engaged settings row is blue — the 'on' colour.
            tint = if (active) clusterOnAccent() else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(iconSize),
        )
    }
}

/** A frost-row text button: primary + bold only when selected, else onSurface. */
@Composable
private fun PlayerTextButton(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier.clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            // r225 (Cluster only): the selected choice is blue — the 'on' colour.
            color = if (selected) clusterOnAccent() else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
    }
}

/**
 * The player's slim scrubber (Notscape landscape language): a thin ink
 * track with a small round thumb, white over video, onSurface off video.
 * Tap or drag seeks; the seek commits on release, like GsSeekBar.
 */
@Composable
private fun PlayerScrubber(fraction: Float, ink: Color, onSeek: (Float) -> Unit) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    val shown = (dragging ?: fraction).coerceIn(0f, 1f)
    Box(
        modifier = Modifier.fillMaxWidth().height(36.dp)
            .pointerInput(Unit) {
                detectTapGestures { onSeek((it.x / size.width).coerceIn(0f, 1f)) }
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { dragging = (it.x / size.width).coerceIn(0f, 1f) },
                    onDragEnd = { dragging?.let(onSeek); dragging = null },
                    onDragCancel = { dragging = null },
                ) { change, _ -> dragging = (change.position.x / size.width).coerceIn(0f, 1f) }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(50))
                .background(ink.copy(alpha = 0.3f)),
        )
        Box(
            Modifier.fillMaxWidth().height(4.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                Modifier.fillMaxWidth(shown).fillMaxHeight().clip(RoundedCornerShape(50))
                    .background(ink),
            )
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val thumbX = (maxWidth - 16.dp) * shown
            Box(
                Modifier.padding(start = thumbX).size(16.dp).clip(CircleShape).background(ink),
            )
        }
    }
}

/** The error/driving branches' header: plain Material3, no Gs control. */
@Composable
private fun PlayerScreenHeader(title: String, onClose: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        GsIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", onClose, size = 56.dp, iconSize = 28.dp)
        Text(
            title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        GsIconButton(Icons.Filled.Close, "Close", onClose, size = 56.dp, iconSize = 28.dp)
    }
}

/** Skip-button faces (Notscape 0.0.9997): the baked glyph where Material
 * ships one (5/10/30), the plain curved arrow with the seconds beneath it
 * everywhere else on the ladder. Car-scaled up from Notscape's phone sizes. */
@Composable
private fun SkipBackIcon(sec: Int) {
    when (sec) {
        5 -> Icon(Icons.Filled.Replay5, "Back 5 seconds", tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(36.dp))
        10 -> Icon(Icons.Filled.Replay10, "Back 10 seconds", tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(36.dp))
        30 -> Icon(Icons.Filled.Replay30, "Back 30 seconds", tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(36.dp))
        else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Filled.Undo, "Back $sec seconds", modifier = Modifier.size(26.dp))
            Text(sec.toString(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
private fun SkipForwardIcon(sec: Int) {
    when (sec) {
        5 -> Icon(Icons.Filled.Forward5, "Forward 5 seconds", tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(36.dp))
        10 -> Icon(Icons.Filled.Forward10, "Forward 10 seconds", tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(36.dp))
        30 -> Icon(Icons.Filled.Forward30, "Forward 30 seconds", tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(36.dp))
        else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Filled.Redo, "Forward $sec seconds", modifier = Modifier.size(26.dp))
            Text(sec.toString(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

/** Player scaling modes (Notscape Phase C item 6): Fit, Stretch and Fill map
 * straight onto the Media3 resize modes; Crop is Fill (cover) with an extra
 * fixed 1.25x zoom on top, for a stronger centre crop. */
internal enum class ScaleMode(val label: String) { FIT("Fit"), STRETCH("Stretch"), FILL("Fill"), CROP("Crop") }

/** One selectable audio/subtitle/quality track in the player's track rows. */
private data class TrackChoice(
    val groupIndex: Int,
    val trackIndex: Int,
    val label: String,
    val id: String,
)

/** A quality parsed from an HLS master playlist (Notscape 0.0.967). */
private data class ParsedQuality(
    val label: String,
    val bandwidth: Long,
)

private fun formatTime(ms: Long): String {
    if (ms <= 0) return "0:00"
    val totalSeconds = ms / 1000
    val h = totalSeconds / 3600
    val m = (totalSeconds % 3600) / 60
    val s = totalSeconds % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

/** Notscape's subtitle styling (0.0.991), from the Video player settings
 * values. Applies only when at least one subtitle option is set — until
 * then the player's default (the system caption style) stands untouched.
 * Car limits: the Subtitles section in car Settings writes these
 * (audit fix, 2026-10-25). r195: the bundled opensans/inter fonts
 * (assets/fonts/, r187) now load from assets; custom font files are
 * still not offered. */
/** Scale mode from a stored label (Mariner playerScale); anything unknown is Fit. */
internal fun scaleModeFromLabel(label: String): ScaleMode = when (label) {
    "Stretch" -> ScaleMode.STRETCH
    "Fill" -> ScaleMode.FILL
    "Crop" -> ScaleMode.CROP
    else -> ScaleMode.FIT
}

/** The player chrome (top capsule, centre transport, bottom chrome) shows only when controls are visible AND unlocked. */
internal fun playerChromeVisible(controlsVisible: Boolean, controlsLocked: Boolean): Boolean =
    controlsVisible && !controlsLocked

/** The lock cover shows only when locked and there is no error screen — the hard rule: the lock never covers the error screen (the passenger gate is drawn after the video branch, so it is never covered either). */
internal fun lockCoverVisible(controlsLocked: Boolean, error: String?): Boolean =
    controlsLocked && error == null

/** A sidecar subtitle file's path for a video URL: plain file paths only; anything else (http, content://) has no sibling path of its own. */
internal fun sidecarPathFor(url: String): String? = when {
    url.startsWith("file://") -> url.removePrefix("file://")
    url.startsWith("/") -> url
    else -> null
}

/** Sidecar candidates beside a video (Mariner Beta.58(6)): the bare name, then .sub1-3. */
internal fun sidecarCandidates(basePath: String): List<String> = listOf(
    "$basePath.vtt", "$basePath.srt", "$basePath.ttml",
    "$basePath.sub1.vtt", "$basePath.sub2.vtt", "$basePath.sub3.vtt",
    "$basePath.sub1.ttml", "$basePath.sub2.ttml", "$basePath.sub3.ttml",
)

/** Sidecar candidates for a file by name inside a folder (the content:// path: the video's display name resolves into the public Downloads folder). */
internal fun sidecarCandidatesInDir(dirPath: String, fileName: String): List<String> {
    val base = "$dirPath/${fileName.substringBeforeLast('.', fileName)}"
    return sidecarCandidates(base)
}

/** Mime type for a sidecar path, as the MimeTypes values; null when the extension is not a subtitle format. */
internal fun sidecarMimeFor(path: String): String? = when (path.substringAfterLast('.', "")) {
    "vtt" -> "text/vtt"
    "srt" -> "application/x-subrip"
    "ttml" -> "application/ttml+xml"
    else -> null
}

/** Device-real sidecar lookup (not unit-tested; the pure seams above carry the tests): a plain file path's siblings, or — for a content:// source — the display name resolved into the public Downloads folder, where the video and any subtitle downloaded beside it live. */
private fun findSidecarFile(context: android.content.Context, url: String): String? {
    val path = sidecarPathFor(url)
    if (path != null) {
        val base = path.substringBeforeLast('.', path)
        return sidecarCandidates(base).firstOrNull { java.io.File(it).isFile }
    }
    if (!url.startsWith("content://")) return null
    val name = runCatching {
        context.contentResolver.query(
            android.net.Uri.parse(url),
            arrayOf(android.provider.MediaStore.MediaColumns.DISPLAY_NAME),
            null, null, null,
        )?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
    }.getOrNull() ?: return null
    val dir = android.os.Environment.getExternalStoragePublicDirectory(
        android.os.Environment.DIRECTORY_DOWNLOADS,
    ).absolutePath
    return sidecarCandidatesInDir(dir, name).firstOrNull { java.io.File(it).isFile }
}

private fun applySubtitleStyle(context: android.content.Context, view: PlayerView) {
    val font = CarSettings.subtitleFont()
    val size = CarSettings.subtitleSize()
    val color = CarSettings.subtitleColor()
    val bg = CarSettings.subtitleBg()
    val edge = CarSettings.subtitleEdge()
    if (font.isEmpty() && size.isEmpty() && color.isEmpty() && bg.isEmpty() && edge.isEmpty()) return
    val sv = view.subtitleView ?: return
    val fg = when (color) {
        "yellow" -> 0xFFFFFF00.toInt()
        "cyan" -> 0xFF00FFFF.toInt()
        "green" -> 0xFF00FF00.toInt()
        "magenta" -> 0xFFFF00FF.toInt()
        "red" -> 0xFFFF0000.toInt()
        "blue" -> 0xFF0000FF.toInt()
        "black" -> 0xFF000000.toInt()
        else -> 0xFFFFFFFF.toInt()
    }
    val bgColor = when (bg) {
        "black50" -> 0x80000000.toInt()
        "black75" -> 0xBF000000.toInt()
        "black" -> 0xFF000000.toInt()
        "white75" -> 0xBFFFFFFF.toInt()
        else -> 0
    }
    val edgeType = when (edge) {
        "shadow" -> CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW
        "none" -> CaptionStyleCompat.EDGE_TYPE_NONE
        else -> CaptionStyleCompat.EDGE_TYPE_OUTLINE
    }
    val face = when (font) {
        "opensans" -> runCatching { Typeface.createFromAsset(context.assets, "fonts/opensans.ttf") }.getOrNull()
        "inter" -> runCatching { Typeface.createFromAsset(context.assets, "fonts/inter.ttf") }.getOrNull()
        "roboto" -> Typeface.create("sans", Typeface.NORMAL)
        "serif" -> Typeface.SERIF
        "mono" -> Typeface.MONOSPACE
        else -> null
    }
    sv.setStyle(CaptionStyleCompat(fg, bgColor, 0, edgeType, 0xFF000000.toInt(), face))
    val pct = size.toIntOrNull() ?: 100
    sv.setFractionalTextSize(0.0533f * pct / 100f)
}
