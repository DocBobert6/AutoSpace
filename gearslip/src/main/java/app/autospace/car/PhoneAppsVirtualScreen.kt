package app.autospace.car

import android.content.pm.PackageManager
import android.view.KeyEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.foundation.Image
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

    Box(Modifier.fillMaxSize()) {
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
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp)) {
        ScreenHeader("Phone apps")
        Spacer(Modifier.height(8.dp))
        Text(
            "Pick a phone app to open on the car screen. " + phoneAppsVirtualCeilings(),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        statusLine?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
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
                PhoneAppsVirtualTile(app, iconFrac, tileFrac) { onPick(app) }
            }
        }
    }
}

@Composable
private fun PhoneAppsVirtualTile(
    app: PhoneApp,
    iconFrac: Float,
    tileFrac: Float,
    onClick: () -> Unit,
) {
    GsIconBox(
        onClick = onClick,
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

/**
 * The running app: its surface, and the rail. The display is
 * created over the surface at the surface's own size — the car
 * frame minus the rail — and resized with it, so touches map
 * one-to-one and immersive only widens the same surface.
 */
@Composable
private fun PhoneAppsVirtualStage(
    app: PhoneApp,
    onStatus: (String?) -> Unit,
    onApps: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val frame by CarEnvironment.frame.collectAsState()
    val scope = rememberCoroutineScope()
    var started by remember(app.packageName) { mutableStateOf(false) }
    // r238: an inject failure (touch or key refused) shows in
    // the rail, stage-named, instead of failing silently.
    var injectStatus by remember(app.packageName) { mutableStateOf<String?>(null) }
    DisposableEffect(app.packageName) {
        PhoneAppsVirtualClient.onInjectError = { injectStatus = it }
        onDispose { PhoneAppsVirtualClient.onInjectError = null }
    }
    // r241 scope: this stage exists only inside the Phone apps
    // surface, which is on the auto-immersive eligibility list;
    // this rail auto-hide can never run on Home or its map.
    // r240 (Robert): the rail must not sit on the left for good.
    // It hides after about four seconds idle in this mode, and
    // at once when auto-immersive takes the screen (video
    // fullscreen); a small slider tab on the left edge brings it
    // back. Touching the app does not pin it; using the rail
    // resets the timer. Default flagged: four seconds.
    var railVisible by remember(app.packageName) { mutableStateOf(true) }
    var railTick by remember(app.packageName) { mutableStateOf(0) }
    val immersive by AutoImmersiveState.immersive.collectAsState()
    LaunchedEffect(immersive) { if (immersive) railVisible = false }
    val immersiveDelay by CarSettings.autoImmersiveDelay.collectAsState()
    LaunchedEffect(railVisible, railTick) {
        if (railVisible) {
            delay(4_000)
            railVisible = false
            // AutoSpace's own chrome hides on the same idle
            // beat, unless the driver turned auto-immersive off.
            if (immersiveDelay != AutoImmersiveDelay.OFF) {
                AutoImmersiveState.enter()
            }
        }
    }
    // No keep-screen-on here (r240, Robert): the virtual
    // display is ALWAYS_UNLOCKED and powered through the car
    // surface, so the phone screen itself may turn off while
    // the phone app keeps running on the car display. Nothing
    // in this mode holds a wake lock for the phone display.

    Row(Modifier.fillMaxSize()) {
      if (!railVisible) {
        // The slider tab: the only chrome left, on the edge.
        Box(Modifier.width(28.dp).fillMaxSize(), contentAlignment = Alignment.CenterStart) {
            GsButton(
                onClick = {
                    // The edge tab restores both rails.
                    AutoImmersiveState.exit()
                    AutoImmersiveState.touch()
                    railVisible = true
                    railTick++
                },
                tone = GsTone.Tonal,
                contentPadding = PaddingValues(horizontal = 2.dp, vertical = 10.dp),
                modifier = Modifier.width(28.dp).height(96.dp),
            ) { Text("›", maxLines = 1, softWrap = false) }
        }
      } else {
        // r240: rail sized for its labels. At 96dp with the
        // button's own horizontal padding the labels wrapped
        // ("Ba/ck") on device (beta.30); 140dp, tighter content
        // padding, icon plus single-line label, 64dp targets.
        Column(
            Modifier.width(140.dp).fillMaxSize().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // The running app's name heads the rail instead of
            // sitting stranded under the buttons.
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
        AndroidView(
            modifier = Modifier.weight(1f).fillMaxSize(),
            factory = { viewContext ->
                SurfaceView(viewContext).apply {
                    holder.addCallback(object : SurfaceHolder.Callback {
                        override fun surfaceCreated(holder: SurfaceHolder) {
                            if (started) return
                            started = true
                            val width = holder.surfaceFrame.width().takeIf { it > 0 } ?: frame.width
                            val height = holder.surfaceFrame.height().takeIf { it > 0 } ?: frame.height
                            scope.launch {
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
                                        width, height, frame.densityDpi, holder.surface,
                                    ) ?: run {
                                        val launch = context.packageManager
                                            .getLaunchIntentForPackage(app.packageName)
                                        val component = launch?.component?.flattenToString()
                                        if (component == null) {
                                            "${app.label} has no launchable screen."
                                        } else {
                                            PhoneAppsVirtualClient.launch(component)
                                        }
                                    }
                                }
                                if (error != null) {
                                    onStatus(error)
                                    PhoneAppsVirtualClient.releaseDisplay()
                                    onApps()
                                } else {
                                    onStatus(null)
                                }
                            }
                        }

                        override fun surfaceChanged(
                            holder: SurfaceHolder,
                            format: Int,
                            width: Int,
                            height: Int,
                        ) {
                            PhoneAppsVirtualClient.resize(width, height, frame.densityDpi)
                        }

                        override fun surfaceDestroyed(holder: SurfaceHolder) {
                            PhoneAppsVirtualClient.releaseDisplay()
                        }
                    })
                    setOnTouchListener { view, event ->
                        AutoImmersiveState.touch()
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
    }
}

/** One rail button: icon plus a label that can never wrap. */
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
