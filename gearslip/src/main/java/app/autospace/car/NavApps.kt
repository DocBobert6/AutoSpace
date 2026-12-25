package app.autospace.car

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.autospace.car.theme.GsButton
import app.autospace.car.theme.GsTone
import app.autospace.car.theme.cardShapeForLook
import app.autospace.car.theme.gsButtonShape
import app.autospace.car.theme.clusterOnAccent
import app.autospace.car.theme.clusterOnContainer
import app.autospace.car.theme.gsLook
import app.autospace.host.CarAppConnection
import app.autospace.media.CarMedia
import app.autospace.CarFocus
import app.autospace.R
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What a built-in app's id carries in a pin, so it can't collide with an installed app's component. */
internal const val BUILT_IN_PREFIX = "gearslip:"

/** Material's "directions car", drawn here because only the core icon set is bundled. */
private val CarGlyph: ImageVector = ImageVector.Builder("Car", 24.dp, 24.dp, 24f, 24f).addPath(
    PathParser().parsePathString(
        "M18.92,6.01C18.72,5.42 18.16,5 17.5,5h-11c-0.66,0 -1.21,0.42 -1.42,1.01L3,12v8c0,0.55 0.45,1 1,1h1" +
            "c0.55,0 1,-0.45 1,-1v-1h12v1c0,0.55 0.45,1 1,1h1c0.55,0 1,-0.45 1,-1v-8l-2.08,-5.99z" +
            "M6.5,16c-0.83,0 -1.5,-0.67 -1.5,-1.5S5.67,13 6.5,13s1.5,0.67 1.5,1.5S7.33,16 6.5,16z" +
            "M17.5,16c-0.83,0 -1.5,-0.67 -1.5,-1.5s0.67,-1.5 1.5,-1.5 1.5,0.67 1.5,1.5 -0.67,1.5 -1.5,1.5z" +
            "M5,11l1.5,-4.5h11L19,11L5,11z",
    ).toNodes(),
    fill = SolidColor(Color.Black),
).build()

/**
 * One of Gearslip's own apps: a screen, with nothing running behind it once you leave. [screen] is
 * null for an action like Exit, which has no screen and so never shows as open.
 */
internal class BuiltInApp(
    val id: String,
    val label: String,
    val glyph: ImageVector,
    val screen: CarScreen?,
    /**
     * r116: a bitmap tile that replaces the glyph where one is set. Only the Browser carries
     * one — the Notscape Mariner icon as a circle (drawable-nodpi/browser_mariner_circle.png,
     * composed from Mariner's own icon source). Every other built-in keeps its vector glyph,
     * and installed apps keep their own icons, so icon packs never touch this tile.
     * Declared before [open] on purpose: [open] must stay the last parameter so the
     * trailing-lambda call sites below keep binding to it.
     */
    val circleIconRes: Int? = null,
    val open: (CarNavigator) -> Unit,
)

internal object BuiltInApps {
    val Web = BuiltInApp("web", "Browser", Icons.Filled.Search, CarScreen.App("web"), circleIconRes = R.drawable.browser_mariner_circle) { it.open("web") }
    val ScreenSharing = BuiltInApp("phone", "Screen sharing", Icons.Filled.Share, CarScreen.App("phone")) { it.open("phone") }
    val Phone = BuiltInApp("dialer", "Phone", Icons.Filled.Call, CarScreen.App("dialer")) { it.open("dialer") }

    /** r236/r237: phone apps through Shevery/Shizuku; the tile exists only while the setting is on. */
    val PhoneAppsVirtual = BuiltInApp("phoneapps", "Phone apps", Icons.Filled.Apps, CarScreen.App("phoneapps")) { it.open("phoneapps") }

    val VehicleData = BuiltInApp("vehicle", "Vehicle data", Icons.Filled.Info, CarScreen.VehicleData) { it.vehicleData() }
    val Settings = BuiltInApp("settings", "Settings", Icons.Filled.Settings, CarScreen.Settings) { it.settings() }

    /** r89: the Games library — a launcher tile that opens the Games section. */
    val Games = BuiltInApp("games", "Games", Icons.Filled.SportsEsports, CarScreen.App("games")) { it.open("games") }

    /** r161: the Bookshelf — a launcher tile that opens the EPUB reader section. */
    val Books = BuiltInApp("books", "Bookshelf", Icons.Filled.MenuBook, CarScreen.App("books")) { it.open("books") }

    /** Hands the screen back to the car's own interface, like Android Auto's Exit. */
    val Exit = BuiltInApp("exit", "Exit", CarGlyph, screen = null) { CarFocus.exitToCar() }

    val all = listOf(Web, ScreenSharing, Phone, PhoneAppsVirtual, VehicleData, Settings, Games, Books, Exit)

    /** The phone-apps tile is gated by its default-off setting, read live on each access. */
    val entries: List<Entry>
        get() = all
            .filter { it.id != "phoneapps" || CarSettings.phoneAppsVirtual.value }
            .map { Entry(it.label, icon = null, builtIn = it) }
}


/**
 * Where an open app lives - decides where tapping it goes and how it closes. Gearslip's own
 * apps have no connection behind them, so [SCREEN] is simply "on screen right now".
 */
internal enum class RunningSlot { NAV, BROWSE, MEDIA, SCREEN }

/**
 * Apps open right now, as component id to where they live, in the order the nav bar shows them:
 * the map, then a browsed templated app, then the media app, then whichever built-in app is on
 * screen. The map and a browsed app count from the moment they start connecting until they're
 * closed. The media app counts while it has something loaded to play - the same rule the nav
 * bar's player follows, so the two always show up together - or while its own screen is up.
 */
@Composable
internal fun rememberRunningApps(): Map<String, RunningSlot> {
    val navStatus by CarServices.nav.status.collectAsState()
    val browseStatus by CarServices.browse.status.collectAsState()
    val mediaApp by CarServices.mediaApp.collectAsState()
    val mediaPhase by CarServices.media.phase.collectAsState()
    val now by CarServices.media.now.collectAsState()
    val current = LocalCarNavigator.current.current

    fun CarAppConnection.liveId(phase: CarAppConnection.Phase) =
        connectedComponent?.flattenToString()?.takeIf {
            phase == CarAppConnection.Phase.BINDING ||
                phase == CarAppConnection.Phase.HANDSHAKE ||
                phase == CarAppConnection.Phase.RUNNING
        }

    return buildMap {
        CarServices.nav.liveId(navStatus.phase)?.let { put(it, RunningSlot.NAV) }
        CarServices.browse.liveId(browseStatus.phase)?.let { put(it, RunningSlot.BROWSE) }
        val mediaLive = when (mediaPhase) {
            CarMedia.Phase.CONNECTING -> true
            CarMedia.Phase.READY -> now.isActive || current == CarScreen.Media
            else -> false
        }
        mediaApp?.component?.flattenToString()?.takeIf { mediaLive }?.let { put(it, RunningSlot.MEDIA) }
        BuiltInApps.all.firstOrNull { it.screen != null && it.screen == current }?.let { put(BUILT_IN_PREFIX + it.id, RunningSlot.SCREEN) }
        (current as? CarScreen.Messages)?.let { put(MESSAGING_PREFIX + it.packageName, RunningSlot.SCREEN) }
    }
}

/** The screen an open app is showing on, so its nav bar icon can stay pressed in while it's up. */
internal fun RunningSlot.isShowing(current: CarScreen): Boolean = when (this) {
    RunningSlot.NAV -> current == CarScreen.Home
    RunningSlot.BROWSE -> current == CarScreen.Browse
    RunningSlot.MEDIA -> current == CarScreen.Media
    RunningSlot.SCREEN -> true
}

/**
 * Brings an app up: back to its screen if it's already open - never a reconnect, which would
 * throw away the route or restart the session - otherwise a fresh launch.
 */
internal fun openApp(entry: Entry, slot: RunningSlot?, navigator: CarNavigator, frame: CarEnvironment.Frame) {
    when (slot) {
        RunningSlot.NAV -> navigator.home()
        RunningSlot.BROWSE -> navigator.browse(entry.label)
        RunningSlot.MEDIA -> navigator.media()
        RunningSlot.SCREEN -> Unit
        null -> launchEntry(entry, navigator, frame)
    }
}

internal fun closeApp(slot: RunningSlot, navigator: CarNavigator) {
    when (slot) {
        RunningSlot.NAV -> CarServices.stopNav()
        RunningSlot.BROWSE -> CarServices.stopBrowse()
        RunningSlot.MEDIA -> CarServices.closeMedia()
        RunningSlot.SCREEN -> Unit
    }
    if (slot != RunningSlot.NAV && slot.isShowing(navigator.current)) navigator.back()
}

/**
 * What a long press on an app offers - pin it to or unpin it from the nav bar, move it along the
 * launcher, and close it if it's open - as a card in the middle of the screen with car-sized buttons, over a scrim that
 * dismisses it. Drawn in the car UI's own layout rather than a system popup window, which the
 * car's virtual display has no reason to host well.
 */
@Composable
internal fun AppMenu(navigator: CarNavigator, running: Map<String, RunningSlot>, contentPadding: PaddingValues = PaddingValues()) {
    val id = navigator.appMenu ?: return
    val entry = findEntry(id)
    if (entry == null) {
        navigator.dismissAppMenu()
        return
    }
    val pinned by CarSettings.pinnedApps.collectAsState()
    val hiddenApps by CarSettings.hiddenApps.collectAsState()
    val isPinned = id in pinned
    val barFull = !isPinned && pinned.size >= CarSettings.MAX_PINNED
    val slot = running[id]

    // r87: the scrim stays full-screen (a tap anywhere outside the
    // card dismisses, rail included), but the card itself centers
    // inside the content inset, so it never draws in the rail strip.
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.5f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = navigator::dismissAppMenu,
                ),
        )
        Box(
            Modifier.fillMaxSize().padding(contentPadding),
            contentAlignment = Alignment.Center,
        ) {
            // Phase 7 kit dialog: solid sheet colour, 28dp corners.
            Surface(
                // r54 (D3): dialog shape through the style rule, so Pitlane squares it.
                shape = gsButtonShape(RoundedCornerShape(28.dp)),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                // Swallows taps on the card itself, so only the scrim around it dismisses.
                modifier = Modifier
                    .widthIn(max = 420.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
            ) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        entry.icon?.let { Image(it, null, Modifier.size(44.dp).clip(RoundedCornerShape(10.dp))) }
                        entry.builtIn?.let { Icon(it.glyph, null, Modifier.size(36.dp)) }
                        Text(
                            entry.label,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(start = 14.dp),
                        )
                    }
                    GsButton(
                        onClick = {
                            CarSettings.togglePin(id)
                            navigator.dismissAppMenu()
                        },
                        tone = GsTone.Tonal,
                        enabled = !barFull,
                        modifier = Modifier.fillMaxWidth().height(56.dp),
                    ) {
                        Text(
                            when {
                                isPinned -> "Unpin from nav bar"
                                barFull -> "Nav bar is full (${CarSettings.MAX_PINNED} pinned)"
                                else -> "Pin to nav bar"
                            },
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                    // r153 (audit §4 A4): hide this app from the launcher grid.
                    // Settings and Exit never get the row — the car needs them —
                    // and a hidden app's row offers to show it again. The menu
                    // closes so the grid behind it already reflects the change.
                    if (entry.builtIn?.id != "settings" && entry.builtIn?.id != "exit") {
                        val isHidden = id in hiddenApps
                        GsButton(
                            onClick = {
                                CarSettings.setAppHidden(id, !isHidden)
                                navigator.dismissAppMenu()
                            },
                            tone = GsTone.Tonal,
                            modifier = Modifier.fillMaxWidth().height(56.dp),
                        ) {
                            Text(
                                if (isHidden) "Show in launcher" else "Hide from launcher",
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                    }
                    // r81 icon packs: only for installed apps, and only
                    // while a pack is selected — the picker draws from the
                    // selected pack, so with no pack there is nothing to
                    // pick from. Built-in tiles keep their glyphs and get
                    // no row. The menu closes first; the picker is its own
                    // sheet over everything, drawn next to this menu.
                    val packSelected by CarSettings.iconPack.collectAsState()
                    if (entry.builtIn == null && packSelected != null) {
                        GsButton(
                            onClick = {
                                navigator.dismissAppMenu()
                                navigator.showIconPicker(id)
                            },
                            tone = GsTone.Tonal,
                            modifier = Modifier.fillMaxWidth().height(56.dp),
                        ) { Text("Change icon", style = MaterialTheme.typography.titleMedium) }
                    }
                    if (navigator.current == CarScreen.Apps) MoveButtons(id)
                    if (slot != null) {
                        GsButton(
                            onClick = {
                                closeApp(slot, navigator)
                                navigator.dismissAppMenu()
                            },
                            tone = GsTone.Danger,
                            modifier = Modifier.fillMaxWidth().height(56.dp),
                        ) { Text("Close app", style = MaterialTheme.typography.titleMedium) }
                    }
                    GsButton(
                        onClick = navigator::dismissAppMenu,
                        tone = GsTone.Neutral,
                        modifier = Modifier.fillMaxWidth().height(56.dp),
                    ) { Text("Cancel", style = MaterialTheme.typography.titleMedium) }
                }
            }
        }
    }
}

/**
 * r81 icon packs: the per-app icon picker, a sheet over everything like
 * [AppMenu]. It shows every drawable in the selected pack's
 * appfilter.xml, alphabetically, so the grid is stable across opens.
 * Tapping one stores a per-app override (checked
 * before the pack's auto-map at scan time, so it survives rescans)
 * and rescans the launcher on IO, so the tile changes at once.
 * "Reset to automatic" clears the override and is only offered while
 * one exists. With no pack selected the sheet cannot open — the menu
 * never offers the row then — and a pack that vanished mid-flight
 * shows an honest line instead of an empty grid. Bitmaps load lazily
 * per visible cell through a small session cache.
 */
@Composable
internal fun IconPickerSheet(navigator: CarNavigator, contentPadding: PaddingValues = PaddingValues()) {
    val id = navigator.iconPickerFor ?: return
    val entry = findEntry(id)
    if (entry == null) {
        navigator.dismissIconPicker()
        return
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val packPkg by CarSettings.iconPack.collectAsState()
    val overrides by CarSettings.iconOverrides.collectAsState()
    var mapping by remember { mutableStateOf<Map<String, String>?>(null) }
    var loaded by remember { mutableStateOf(false) }
    LaunchedEffect(packPkg) {
        loaded = false
        mapping = withContext(Dispatchers.IO) {
            packPkg?.let { loadIconPackMapping(context, it) }
        }
        loaded = true
    }
    val currentOverride = overrides[id]
    fun rescanAndClose() {
        scope.launch { withContext(Dispatchers.IO) { warmLauncherApps(context) } }
        navigator.dismissIconPicker()
    }
    // r87: the scrim stays full-screen (a tap anywhere outside the
    // card dismisses, rail included), but the card itself centers
    // inside the content inset, so it never draws in the rail strip.
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.5f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = navigator::dismissIconPicker,
                ),
        )
        Box(
            Modifier.fillMaxSize().padding(contentPadding),
            contentAlignment = Alignment.Center,
        ) {
            // Phase 7 kit dialog: solid sheet colour, 28dp corners.
            Surface(
                shape = gsButtonShape(RoundedCornerShape(28.dp)),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                // Swallows taps on the card itself, so only the scrim around it dismisses.
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxWidth(0.92f)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
            ) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        entry.icon?.let { Image(it, null, Modifier.size(44.dp).clip(RoundedCornerShape(10.dp))) }
                        entry.builtIn?.let { Icon(it.glyph, null, Modifier.size(36.dp)) }
                        Text(
                            entry.label,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(start = 14.dp),
                        )
                    }
                    Text(
                        "Choose an icon from the pack for this app only.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val map = mapping
                    when {
                        !loaded -> Text(
                            "Loading icons…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        map == null -> Text(
                            "This icon pack is no longer available — the app keeps its own icon.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        else -> {
                            val drawables = map.values.toSortedSet()
                            LazyVerticalGrid(
                                columns = GridCells.Adaptive(minSize = 72.dp),
                                modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(drawables.toList()) { drawable ->
                                    // packPkg is non-null here by the effect
                                    // key: a null pack reloads the mapping
                                    // to null, which takes the branch above.
                                    PackIconCell(
                                        packPkg = packPkg!!,
                                        drawable = drawable,
                                        selected = drawable == currentOverride,
                                    ) {
                                        CarSettings.setIconOverride(id, drawable)
                                        rescanAndClose()
                                    }
                                }
                            }
                        }
                    }
                    if (currentOverride != null) {
                        GsButton(
                            onClick = {
                                CarSettings.setIconOverride(id, null)
                                rescanAndClose()
                            },
                            tone = GsTone.Tonal,
                            modifier = Modifier.fillMaxWidth().height(56.dp),
                        ) { Text("Reset to automatic", style = MaterialTheme.typography.titleMedium) }
                    }
                    GsButton(
                        onClick = navigator::dismissIconPicker,
                        tone = GsTone.Neutral,
                        modifier = Modifier.fillMaxWidth().height(56.dp),
                    ) { Text("Cancel", style = MaterialTheme.typography.titleMedium) }
                }
            }
        }
    }
}

/** One pack drawable cell: its bitmap, loaded lazily on IO and cached for the session. */
@Composable
private fun PackIconCell(packPkg: String, drawable: String, selected: Boolean, onClick: () -> Unit) {
    val context = LocalContext.current
    var bitmap by remember(packPkg, drawable) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(packPkg, drawable) {
        bitmap = withContext(Dispatchers.IO) { IconPackBitmaps.bitmapFor(context, packPkg, drawable) }
    }
    val shape = cardShapeForLook(gsLook(), RoundedCornerShape(14.dp))
    Box(
        Modifier
            .aspectRatio(1f)
            .clip(shape)
            .background(
                // r225 (Cluster only): the selected tile is blue — the
                // "on" colour — never white.
                if (selected) clusterOnContainer()
                else MaterialTheme.colorScheme.surfaceContainerHigh,
            )
            .then(if (selected) Modifier.border(2.dp, clusterOnAccent(), shape) else Modifier)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        bitmap?.let { Image(it, drawable, Modifier.size(48.dp)) }
    }
}

/**
 * Moves the app one place left or right on the launcher. The menu stays open so a tile can be
 * walked several places, and the grid behind the scrim shows where it went.
 */
@Composable
private fun MoveButtons(id: String) {
    val custom by CarSettings.appOrder.collectAsState()
    val hiddenApps by CarSettings.hiddenApps.collectAsState()
    // r153: the move order matches the grid exactly, hidden apps excluded, so a
    // walked tile lands where the grid shows it.
    val order = launcherOrder(rememberAllEntries(), custom, hiddenApps).mapNotNull { it.componentId }
    val index = order.indexOf(id)
    if (index < 0) return
    fun move(by: Int) {
        val next = order.toMutableList()
        java.util.Collections.swap(next, index, index + by)
        CarSettings.setAppOrder(next)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        GsButton(
            onClick = { move(-1) },
            tone = GsTone.Tonal,
            enabled = index > 0,
            modifier = Modifier.weight(1f).height(56.dp),
        ) { Text("Move left", style = MaterialTheme.typography.titleMedium) }
        GsButton(
            onClick = { move(1) },
            tone = GsTone.Tonal,
            enabled = index < order.lastIndex,
            modifier = Modifier.weight(1f).height(56.dp),
        ) { Text("Move right", style = MaterialTheme.typography.titleMedium) }
    }
    if (custom.isNotEmpty()) {
        GsButton(
            onClick = { CarSettings.setAppOrder(emptyList()) },
            tone = GsTone.Neutral,
            modifier = Modifier.fillMaxWidth().height(56.dp),
        ) { Text("Reset app order", style = MaterialTheme.typography.titleMedium) }
    }
}
