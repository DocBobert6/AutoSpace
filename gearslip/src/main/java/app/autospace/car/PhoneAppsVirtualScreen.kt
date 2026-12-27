package app.autospace.car

import android.content.pm.PackageManager
import android.view.KeyEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items as lazyItems
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.autospace.car.theme.GsButton
import app.autospace.car.theme.GsColors
import app.autospace.car.theme.GsGroupedCard
import app.autospace.car.theme.GsIconBox
import app.autospace.car.theme.GsSwitch
import app.autospace.car.theme.GsTone
import app.autospace.car.theme.gsButtonShape
import app.autospace.mirror.PhoneApp
import app.autospace.mirror.PhoneApps
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku

/**
 * r236: the phone-apps screen and its Settings section, kept
 * file-level so neither CarUi nor the settings screen grows a
 * method. The picker lists launcher apps through the manifest
 * MAIN/LAUNCHER queries entry — the same visibility route screen
 * sharing uses — so no QUERY_ALL_PACKAGES is declared. Picking
 * an app binds the shell service (Shizuku, or Shevery through
 * its Compatibility Stubs — r237), creates the trusted
 * display over this screen's surface, and launches the app onto
 * it; touches on the surface are forwarded to that display, and
 * the rail carries Back, Apps and Close. The passenger gate is
 * the browser's exact dialog and rules, emitted last so it draws
 * above the app, and an unanswered gate blocks auto-immersive
 * exactly as the browser and player gates do.
 */

private const val SHIZUKU_REQUEST_CODE = 2360

@Composable
fun PhoneAppsVirtualScreen() {
    val context = LocalContext.current
    val navigator = LocalCarNavigator.current
    val enabled by CarSettings.phoneAppsVirtual.collectAsState()
    var refreshTick by remember { mutableStateOf(0) }
    val state = remember(enabled, refreshTick) { PrivilegeStatus.state(context, enabled) }
    val provider = remember(refreshTick) { PrivilegeStatus.provider(context) }
    var runningApp by remember { mutableStateOf<PhoneApp?>(null) }
    var statusLine by remember { mutableStateOf<String?>(null) }
    var gateOpen by remember { mutableStateOf(false) }
    // r242: first-run card once, and shortcut/voice launches.
    remember(context) { PhoneAppsUxStore.ensureLoaded(context); true }
    val firstRunSeen by PhoneAppsUxStore.firstRunSeen.collectAsState()
    val pendingLaunch by PhoneAppsLaunchRequest.pending.collectAsState()
    LaunchedEffect(pendingLaunch, state) {
        val pkg = pendingLaunch ?: return@LaunchedEffect
        PhoneAppsLaunchRequest.consume()
        val known = PhoneApps.cached()?.firstOrNull { it.packageName == pkg }
        val label = known?.label ?: pkg
        when (shortcutLaunchDecision(state)) {
            ShortcutLaunch.LAUNCH -> {
                statusLine = "Starting $label…"
                runningApp = known ?: PhoneApp(pkg, label, null)
            }
            ShortcutLaunch.GUIDANCE -> statusLine = shortcutGuidance(label, state, provider)
        }
    }

    DisposableEffect(Unit) {
        val listener = Shizuku.OnRequestPermissionResultListener { _, _ -> refreshTick++ }
        runCatching { Shizuku.addRequestPermissionResultListener(listener) }
        val binderListener = Shizuku.OnBinderReceivedListener { refreshTick++ }
        runCatching { Shizuku.addBinderReceivedListenerSticky(binderListener) }
        onDispose {
            runCatching { Shizuku.removeRequestPermissionResultListener(listener) }
            runCatching { Shizuku.removeBinderReceivedListener(binderListener) }
            PhoneAppsVirtualClient.shutdown(context.applicationContext)
            AutoImmersiveState.setPhoneAppsGateOpen(false)
        }
    }

    // Head-unit BACK: the gate's Yes while the gate is up, the
    // phone app's own Back while it runs, the screen's back
    // otherwise. Auto-immersive still outranks this in CarUi
    // while no gate is unanswered, exactly as in the browser.
    DisposableEffect(runningApp, gateOpen) {
        navigator.backInterceptor = when {
            gateOpen -> {
                {
                    PhoneAppsVirtualClient.releaseDisplay()
                    runningApp = null
                    navigator.forceBack()
                    true
                }
            }
            runningApp != null -> {
                {
                    PhoneAppsVirtualClient.key(KeyEvent.KEYCODE_BACK)
                    true
                }
            }
            else -> null
        }
        onDispose { navigator.backInterceptor = null }
    }

    Column(Modifier.fillMaxSize()) {
        if (enabled && !firstRunSeen && runningApp == null) {
            PhoneAppsFirstRunCard(onDismiss = { PhoneAppsUxStore.markFirstRunSeen(context) })
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
        when {
            state != PhoneAppsVirtualState.READY -> PhoneAppsVirtualStateCard(
                state = state,
                provider = provider,
                onGrant = {
                    runCatching { Shizuku.requestPermission(SHIZUKU_REQUEST_CODE) }
                        .onFailure {
                            statusLine = "${provider.displayName} did not answer the grant request."
                        }
                },
                onRecheck = { refreshTick++ },
                statusLine = statusLine,
            )
            runningApp == null -> PhoneAppsVirtualPicker(
                statusLine = statusLine,
                onPick = { app ->
                    statusLine = "Starting ${app.label}…"
                    runningApp = app
                },
            )
            else -> PhoneAppsVirtualStage(
                app = runningApp!!,
                onStatus = { statusLine = it },
                onApps = {
                    PhoneAppsVirtualClient.releaseDisplay()
                    runningApp = null
                },
                onClose = {
                    PhoneAppsVirtualClient.releaseDisplay()
                    runningApp = null
                    navigator.forceBack()
                },
                onOpenMaps = {
                    PhoneAppsVirtualClient.releaseDisplay()
                    runningApp = null
                    navigator.home()
                },
            )
        }
        // The gate, last and on top, with the browser's rules:
        // per entry while moving, again when the car starts
        // moving, Yes closes, passenger allows until this screen
        // is left, a stop closes an unanswered gate.
        if (state == PhoneAppsVirtualState.READY) {
            BrowserPassengerGate(
                typingActive = { false },
                onDriving = {
                    PhoneAppsVirtualClient.releaseDisplay()
                    runningApp = null
                    navigator.forceBack()
                },
                onGateOpenChanged = { gateOpen = it },
                reportGate = AutoImmersiveState::setPhoneAppsGateOpen,
            )
        }
        }
    }
}

/** r242: the honest first-run card; dismissed once, never shown again. */
@Composable
private fun PhoneAppsFirstRunCard(onDismiss: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            "Before your first phone app",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            phoneAppsFirstRunText(),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        GsButton(onClick = onDismiss, modifier = Modifier.height(56.dp)) {
            Text("Got it", style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun PhoneAppsVirtualStateCard(
    state: PhoneAppsVirtualState,
    provider: PrivilegeProvider,
    onGrant: () -> Unit,
    onRecheck: () -> Unit,
    statusLine: String?,
) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenHeader("Phone apps")
        val (headline, body) = when (state) {
            PhoneAppsVirtualState.OFF ->
                "This is off" to
                    "Phone apps on the car screen is an experiment and stays off until " +
                    "you turn it on in Settings, under Screen & sharing. It needs " +
                    "Shevery or Shizuku running on the phone."
            PhoneAppsVirtualState.PROVIDER_MISSING ->
                "Shevery or Shizuku is not installed" to providerMissingGuidance()
            PhoneAppsVirtualState.PROVIDER_STOPPED ->
                "${provider.displayName} is not running" to providerStoppedGuidance(provider)
            PhoneAppsVirtualState.NEEDS_GRANT ->
                "${provider.displayName} needs your grant" to
                    "${provider.displayName} is running. Grant AutoSpace in " +
                    "${provider.displayName} so it may create the car display and " +
                    "send touches to it. Nothing runs until you do."
            PhoneAppsVirtualState.READY ->
                "Ready" to ""
        }
        Text(headline, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Text(
            body,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            phoneAppsVirtualCeilings(),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        statusLine?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (state == PhoneAppsVirtualState.NEEDS_GRANT) {
                GsButton(onClick = onGrant, modifier = Modifier.height(56.dp)) {
                    Text(providerGrantLabel(provider), style = MaterialTheme.typography.titleMedium)
                }
            }
            if (state != PhoneAppsVirtualState.OFF) {
                GsButton(onClick = onRecheck, tone = GsTone.Tonal, modifier = Modifier.height(56.dp)) {
                    Text("Recheck", style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

/** The ceilings, in the words the driver reads before trusting the experiment. */
fun phoneAppsVirtualCeilings(): String =
    "Experimental: some apps will not open on a second display, DRM and " +
        "secure-window apps (banking, some video) show black, the phone " +
        "keyboard may not appear, and rotation is best-effort. The car " +
        "display stays usable while the phone itself is locked. While the " +
        "car is moving the passenger question applies, exactly as in the browser."

@Composable
private fun PhoneAppsVirtualPicker(statusLine: String?, onPick: (PhoneApp) -> Unit) {
    val context = LocalContext.current
    val iconFrac by CarSettings.iconSize.collectAsState()
    val tileFrac by CarSettings.tileSize.collectAsState()
    val apps by produceState(initialValue = PhoneApps.cached() ?: emptyList(), context) {
        value = PhoneApps.cached()
            ?: withContext(Dispatchers.IO) { PhoneApps.installed(context).also { PhoneApps.warm(context) } }
    }
    // r242: recents, pins and per-app choices.
    remember(context) { PhoneAppsUxStore.ensureLoaded(context); true }
    val recents by PhoneAppsUxStore.phoneAppsRecents.collectAsState()
    val pinnedIds by CarSettings.pinnedApps.collectAsState()
    var optionsFor by remember { mutableStateOf<PhoneApp?>(null) }
    var optionsStatus by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp)) {
        ScreenHeader("Phone apps")
        Spacer(Modifier.height(8.dp))
        Text(
            "Pick a phone app to open on the car screen. Long-press an app for " +
                "a shortcut in Apps, its display density, and whether it starts " +
                "fullscreen. " + phoneAppsVirtualCeilings(),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        statusLine?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }
        optionsStatus?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }
        optionsFor?.let { app ->
            Spacer(Modifier.height(12.dp))
            PhoneAppOptions(
                app = app,
                pinned = (PHONE_APP_PREFIX + app.packageName) in pinnedIds,
                onPinToggle = {
                    val id = PHONE_APP_PREFIX + app.packageName
                    val wasPinned = id in CarSettings.pinnedApps.value
                    CarSettings.togglePin(id)
                    optionsStatus = when {
                        wasPinned -> null
                        id in CarSettings.pinnedApps.value -> null
                        else -> "The nav bar is full (${CarSettings.MAX_PINNED} pinned). " +
                            "Unpin something first, then pin ${app.label}."
                    }
                },
                onClose = { optionsFor = null },
            )
        }
        val recentApps = recents.mapNotNull { pkg -> apps.firstOrNull { it.packageName == pkg } }
        if (recentApps.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Text(
                "Recent phone apps",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                lazyItems(recentApps) { app ->
                    PhoneAppsVirtualTile(app, iconFrac, tileFrac, onLongClick = { optionsFor = app }) {
                        onPick(app)
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 320.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            items(apps) { app ->
                PhoneAppsVirtualTile(app, iconFrac, tileFrac, onLongClick = { optionsFor = app }) {
                    onPick(app)
                }
            }
        }
    }
}

@Composable
private fun PhoneAppsVirtualTile(
    app: PhoneApp,
    iconFrac: Float,
    tileFrac: Float,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    GsIconBox(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = Modifier.height((72f * tileFrac).coerceAtLeast(56f).dp),
        colors = GsColors(MaterialTheme.colorScheme.surfaceContainerLow, MaterialTheme.colorScheme.onSurface),
        shape = gsButtonShape(androidx.compose.foundation.shape.RoundedCornerShape(50)),
    ) {
        Row(
            Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (iconFrac > 0f) {
                app.icon?.let { Image(it, contentDescription = null, modifier = Modifier.size(48.dp * iconFrac)) }
            }
            Text(
                app.label,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Start,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** r242: one app's shortcut, density and start-fullscreen choices. */
@Composable
private fun PhoneAppOptions(
    app: PhoneApp,
    pinned: Boolean,
    onPinToggle: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val allPrefs by PhoneAppsUxStore.prefs.collectAsState()
    val prefs = allPrefs[app.packageName] ?: PhoneAppPrefs()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "${app.label} options",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GsButton(onClick = onPinToggle, tone = GsTone.Tonal, modifier = Modifier.height(56.dp)) {
                Text(if (pinned) "Remove shortcut" else "Pin shortcut in Apps")
            }
            GsButton(
                onClick = {
                    PhoneAppsUxStore.setPrefs(
                        context, app.packageName,
                        prefs.copy(density = prefs.density.next()),
                    )
                },
                tone = GsTone.Tonal,
                modifier = Modifier.height(56.dp),
            ) { Text("Density: ${prefs.density.label}") }
            GsButton(onClick = onClose, tone = GsTone.Neutral, modifier = Modifier.height(56.dp)) {
                Text("Done")
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Start fullscreen",
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            GsSwitch(prefs.startImmersive, onCheckedChange = { on ->
                PhoneAppsUxStore.setPrefs(
                    context, app.packageName, prefs.copy(startImmersive = on),
                )
            })
        }
    }
}

/**
 * The running app: its surface full-bleed, chrome over it only
 * when summoned. r242 (Robert's Twitch photo): touching the app
 * never brings chrome back. The rail, the car rail and the Exit
 * fullscreen pill appear together only on a deliberate summon —
 * left-edge swipe, the faint edge sliver, BACK, or the knob —
 * and fade together after four seconds untouched. The display
 * keeps its system decorations (status bar and dock bands
 * inside the surface); summoned chrome overlays briefly and
 * fades, it never removes them. This stage exists only inside
 * the Phone apps surface, which is on the auto-immersive
 * eligibility list; none of this can run on Home or its map.
 * No keep-screen-on: the phone screen itself may turn off.
 */
@Composable
private fun PhoneAppsVirtualStage(
    app: PhoneApp,
    onStatus: (String?) -> Unit,
    onApps: () -> Unit,
    onClose: () -> Unit,
    onOpenMaps: () -> Unit,
) {
    val context = LocalContext.current
    val frame by CarEnvironment.frame.collectAsState()
    val scope = rememberCoroutineScope()
    var started by remember(app.packageName) { mutableStateOf(false) }
    var injectStatus by remember(app.packageName) { mutableStateOf<String?>(null) }
    remember(context) { PhoneAppsUxStore.ensureLoaded(context); true }
    val prefs = remember(app.packageName) { PhoneAppsUxStore.prefsFor(app.packageName) }
    val densityDpi = phoneAppDensityDpi(frame.densityDpi, prefs)
    DisposableEffect(app.packageName) {
        PhoneAppsVirtualClient.onInjectError = { injectStatus = it }
        PhoneAppsRunningState.setRunning(true)
        onDispose {
            PhoneAppsVirtualClient.onInjectError = null
            PhoneAppsRunningState.setRunning(false)
            AutoImmersiveState.fadeChrome()
        }
    }
    var railVisible by remember(app.packageName) { mutableStateOf(!prefs.startImmersive) }
    var railTick by remember(app.packageName) { mutableStateOf(0) }
    val immersive by AutoImmersiveState.immersive.collectAsState()
    val summoned by AutoImmersiveState.chromeSummoned.collectAsState()
    val immersiveDelay by CarSettings.autoImmersiveDelay.collectAsState()
    LaunchedEffect(app.packageName) {
        if (prefs.startImmersive) AutoImmersiveState.enter()
    }
    LaunchedEffect(immersive, summoned) {
        if (immersive && !summoned) railVisible = false
        if (summoned) railVisible = true
    }
    LaunchedEffect(railVisible, railTick, summoned) {
        if (railVisible) {
            delay(PHONE_APPS_CHROME_FADE_SEC * 1_000L)
            railVisible = false
            AutoImmersiveState.fadeChrome()
            if (immersiveDelay != AutoImmersiveDelay.OFF || prefs.startImmersive) {
                AutoImmersiveState.enter()
            }
        }
    }
    fun summon() {
        if (!chromeSummonApplies(ChromeSummonSource.EDGE_TAB)) return
        AutoImmersiveState.summonChrome()
        railVisible = true
        railTick++
    }

    Box(Modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { viewContext ->
                SurfaceView(viewContext).apply {
                    holder.addCallback(object : SurfaceHolder.Callback {
                        override fun surfaceCreated(holder: SurfaceHolder) {
                            if (started) return
                            started = true
                            val width = holder.surfaceFrame.width().takeIf { it > 0 } ?: frame.width
                            val height = holder.surfaceFrame.height().takeIf { it > 0 } ?: frame.height
                            scope.launch {
                              // r243: the whole start is guarded. This
                              // coroutine used to let any Throwable from
                              // resolving or launching the app escape
                              // scope.launch and crash AutoSpace; now
                              // every leg reads as a stage-named error
                              // and the picker comes back. Cancellation
                              // still cancels.
                              try {
                                // r243: refuse the default home
                                // launcher before binding or creating
                                // any display (see phoneAppHomeRefusal).
                                val refusal = withContext(Dispatchers.IO) {
                                    phoneAppHomeRefusal(
                                        app.label,
                                        defaultHomePackage(context.applicationContext) ==
                                            app.packageName,
                                    )
                                }
                                if (refusal != null) {
                                    onStatus(refusal)
                                    onApps()
                                    return@launch
                                }
                                // Resolve the launch component before
                                // creating the display, guarded: a
                                // HOME-only or vanished package reads
                                // as "no launchable screen", not a crash.
                                val component = withContext(Dispatchers.IO) {
                                    runCatching {
                                        context.packageManager
                                            .getLaunchIntentForPackage(app.packageName)
                                            ?.component?.flattenToString()
                                    }.getOrNull()
                                }
                                if (component == null) {
                                    onStatus("${app.label} has no launchable screen.")
                                    onApps()
                                    return@launch
                                }
                                val bindError = withContext(Dispatchers.IO) {
                                    var result: String? = "Binding…"
                                    val latch = java.util.concurrent.CountDownLatch(1)
                                    PhoneAppsVirtualClient.bind(context.applicationContext) {
                                        result = it
                                        latch.countDown()
                                    }
                                    latch.await(10, java.util.concurrent.TimeUnit.SECONDS)
                                    result
                                }
                                if (bindError != null) {
                                    onStatus(bindError)
                                    onApps()
                                    return@launch
                                }
                                val error = withContext(Dispatchers.IO) {
                                    PhoneAppsVirtualClient.createDisplay(
                                        width, height, densityDpi, holder.surface,
                                    ) ?: PhoneAppsVirtualClient.launch(component)
                                }
                                if (error != null) {
                                    onStatus(error)
                                    PhoneAppsVirtualClient.releaseDisplay()
                                    onApps()
                                } else {
                                    runCatching {
                                        PhoneAppsUxStore.recordLaunch(context, app.packageName)
                                    }
                                    onStatus(null)
                                }
                              } catch (t: CancellationException) {
                                throw t
                              } catch (t: Throwable) {
                                onStatus(
                                    phoneAppsStageError(
                                        PhoneAppsStage.LAUNCH,
                                        "${t.javaClass.simpleName}: ${t.message}",
                                    ),
                                )
                                runCatching { PhoneAppsVirtualClient.releaseDisplay() }
                                onApps()
                              }
                            }
                        }

                        override fun surfaceChanged(
                            holder: SurfaceHolder,
                            format: Int,
                            width: Int,
                            height: Int,
                        ) {
                            PhoneAppsVirtualClient.resize(width, height, densityDpi)
                        }

                        override fun surfaceDestroyed(holder: SurfaceHolder) {
                            PhoneAppsVirtualClient.releaseDisplay()
                        }
                    })
                    setOnTouchListener { view, event ->
                        // r242: app touches go to the app only; they
                        // never resurrect hidden chrome.
                        AutoImmersiveState.contentTouch()
                        val (x, y) = mapVirtualTouch(
                            event.x, event.y,
                            view.width, view.height,
                            PhoneAppsVirtualClient.displayWidth,
                            PhoneAppsVirtualClient.displayHeight,
                        )
                        PhoneAppsVirtualClient.touch(
                            event.actionMasked, x, y, event.downTime, event.eventTime,
                        )
                        true
                    }
                }
            },
        )
        // r242: the maneuver card over the phone app, navigating
        // only — the same card as over fullscreen video. It
        // draws nothing when no route is running.
        NavVideoCard(onOpenMaps = onOpenMaps)
        if (!railVisible) {
            // The faint sliver: a narrow, translucent mark on the
            // left edge with a wider touch strip. Tap it, or
            // swipe right from it, to summon chrome.
            Box(
                Modifier.width(28.dp).fillMaxHeight()
                    .clickable { summon() }
                    .pointerInput(app.packageName) {
                        var dragged = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { dragged = 0f },
                            onDragEnd = { if (dragged > 48f) summon() },
                            onDragCancel = { dragged = 0f },
                        ) { change, amount ->
                            dragged += amount
                            change.consume()
                        }
                    },
                contentAlignment = Alignment.CenterStart,
            ) {
                Box(
                    Modifier.width(PHONE_APPS_SLIVER_WIDTH_DP.dp).height(96.dp)
                        .alpha(PHONE_APPS_SLIVER_ALPHA)
                        .background(MaterialTheme.colorScheme.onSurface),
                )
            }
        } else {
            Column(
                Modifier.width(140.dp).fillMaxHeight().padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    app.icon?.let {
                        Image(it, contentDescription = null, modifier = Modifier.size(32.dp))
                    }
                    Text(
                        app.label,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                PhoneAppsRailButton("Back", Icons.AutoMirrored.Filled.ArrowBack, GsTone.Tonal) {
                    railTick++
                    PhoneAppsVirtualClient.key(KeyEvent.KEYCODE_BACK)
                }
                PhoneAppsRailButton("Apps", Icons.Filled.Apps, GsTone.Tonal, onApps)
                PhoneAppsRailButton("Close", Icons.Filled.Close, GsTone.Neutral, onClose)
                injectStatus?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

@Composable
private fun PhoneAppsRailButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tone: GsTone,
    onClick: () -> Unit,
) {
    GsButton(
        onClick = onClick,
        tone = tone,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
        modifier = Modifier.fillMaxWidth().height(64.dp),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, maxLines = 1, softWrap = false)
    }
}

/**
 * The Settings section (Screen & sharing): the default-off
 * switch, the live provider state, the grant button, and the
 * ceilings. The label here, the stored key and the screen's
 * reader are pinned together by test.
 */
@Composable
fun PhoneAppsVirtualSettingsSection() {
    val context = LocalContext.current
    val enabled by CarSettings.phoneAppsVirtual.collectAsState()
    var refreshTick by remember { mutableStateOf(0) }
    val state = remember(enabled, refreshTick) { PrivilegeStatus.state(context, enabled) }
    val provider = remember(refreshTick) { PrivilegeStatus.provider(context) }

    DisposableEffect(Unit) {
        val listener = Shizuku.OnRequestPermissionResultListener { _, _ -> refreshTick++ }
        runCatching { Shizuku.addRequestPermissionResultListener(listener) }
        val binderListener = Shizuku.OnBinderReceivedListener { refreshTick++ }
        runCatching { Shizuku.addBinderReceivedListenerSticky(binderListener) }
        onDispose {
            runCatching { Shizuku.removeRequestPermissionResultListener(listener) }
            runCatching { Shizuku.removeBinderReceivedListener(binderListener) }
        }
    }

    GsGroupedCard(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(PHONE_APPS_VIRTUAL_LABEL, style = MaterialTheme.typography.titleMedium)
                Text(
                    "Opens a chosen phone app on a car-sized display through " +
                        "Shevery or Shizuku, instead of mirroring the phone. Off by default; " +
                        "the Phone apps tile appears in Apps only while this is on.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(12.dp))
            GsSwitch(enabled, CarSettings::setPhoneAppsVirtual)
        }
    }
    if (enabled) {
        val status = when (state) {
            PhoneAppsVirtualState.OFF -> ""
            PhoneAppsVirtualState.PROVIDER_MISSING ->
                "Neither Shevery nor Shizuku is installed on the phone. " +
                    providerMissingGuidance()
            PhoneAppsVirtualState.PROVIDER_STOPPED -> providerStoppedGuidance(provider)
            PhoneAppsVirtualState.NEEDS_GRANT ->
                "${provider.displayName} is running but has not granted AutoSpace yet."
            PhoneAppsVirtualState.READY ->
                "${provider.displayName} is running and AutoSpace is granted. " +
                    "Open Apps, then Phone apps."
        }
        Text(
            status + " " + phoneAppsVirtualCeilings(),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (state == PhoneAppsVirtualState.NEEDS_GRANT) {
                GsButton(
                    onClick = { runCatching { Shizuku.requestPermission(SHIZUKU_REQUEST_CODE) } },
                    modifier = Modifier.height(56.dp),
                ) { Text(providerGrantLabel(provider), style = MaterialTheme.typography.titleMedium) }
            }
            GsButton(
                onClick = { refreshTick++ },
                tone = GsTone.Tonal,
                modifier = Modifier.height(56.dp),
            ) {
                Text(
                    if (provider == PrivilegeProvider.NONE) "Recheck"
                    else "Recheck ${provider.displayName}",
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }
    }
}

/**
 * True when the provider's grant is already held; kept beside
 * the request code it pairs with. The grant check itself goes
 * through the legacy binder either provider delivers.
 */
fun phoneAppsVirtualGranted(): Boolean =
    PrivilegeStatus.granted() &&
        runCatching { Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED }
            .getOrDefault(false)
