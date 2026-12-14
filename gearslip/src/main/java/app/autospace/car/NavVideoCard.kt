package app.autospace.car

import androidx.car.app.navigation.model.NavigationTemplate
import androidx.car.app.navigation.model.RoutingInfo
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.autospace.host.clockTime
import app.autospace.host.display
import app.autospace.host.remainingTime
import app.autospace.host.text
import app.autospace.notify.CarMotion
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.roundToInt

/**
 * r231: the navigation card over fullscreen video. While a route is
 * running and a video is fullscreen — the AutoSpace player, a Gecko
 * fullscreen takeover, or the in-page picture-fit fallback — the
 * current maneuver stays glanceable on a small floating card:
 * glyph, distance, road, ETA/remaining, and the next step. Default
 * bottom right; press-and-hold drag moves it parked-only (the
 * MiniVideo precedent) and the position is session-only. Tap opens
 * maps. No route, no card. The card wears fixed dark scrim colors
 * so it reads over any picture and never themes the page or the
 * player.
 */
object NavVideoCardState {
    /** Session-only drag offset in dp from the bottom-right anchor. */
    val offsetDp = MutableStateFlow(0f to 0f)

    fun moveBy(dxDp: Float, dyDp: Float, frameWidthDp: Float, frameHeightDp: Float) {
        val (x, y) = offsetDp.value
        offsetDp.value = clampNavCardOffset(
            x + dxDp, y + dyDp, frameWidthDp, frameHeightDp,
            NAV_CARD_WIDTH_DP, NAV_CARD_HEIGHT_DP,
        )
    }

    fun reset() {
        offsetDp.value = 0f to 0f
    }
}

internal const val NAV_CARD_WIDTH_DP = 300f
internal const val NAV_CARD_HEIGHT_DP = 132f

@Composable
fun NavVideoCard(onOpenMaps: () -> Unit, modifier: Modifier = Modifier) {
    val nav = CarServices.navOrNull() ?: return
    val template by nav.template.collectAsState()
    val navigation = template as? NavigationTemplate ?: return
    val info = navigation.navigationInfo as? RoutingInfo ?: return
    val step = info.currentStep ?: return
    if (!navCardVisible(navigating = true, fullscreenVideo = true)) return

    val moving by CarMotion.movingFlow.collectAsState(initial = CarMotion.moving)
    val offset by NavVideoCardState.offsetDp.collectAsState()
    val density = LocalDensity.current
    var armed by remember { mutableStateOf(false) }
    val movingNow = rememberUpdatedState(moving)

    BoxWithConstraints(modifier.fillMaxSize()) {
        val frameWidthDp = maxWidth.value
        val frameHeightDp = maxHeight.value
        val estimate = navigation.destinationTravelEstimate
        val etaLine = listOfNotNull(
            estimate?.let { remainingTime(it.remainingTimeSeconds) }
                ?.takeIf { it.isNotEmpty() },
            estimate?.arrivalTimeAtDestination.clockTime()
                .takeIf { it.isNotEmpty() }?.let { "ETA $it" },
            estimate?.remainingDistance.display().takeIf { it.isNotEmpty() },
        ).joinToString("  •  ")
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
                .offset {
                    IntOffset(
                        (offset.first * density.density).roundToInt(),
                        (offset.second * density.density).roundToInt(),
                    )
                }
                .width(NAV_CARD_WIDTH_DP.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color.Black.copy(alpha = 0.72f))
                .clickable { onOpenMaps() }
                .pointerInput(Unit) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = {
                            armed = navCardDragApplies(movingNow.value)
                        },
                        onDragEnd = { armed = false },
                        onDragCancel = { armed = false },
                    ) { change, dragAmount ->
                        if (!armed || !navCardDragApplies(movingNow.value)) {
                            armed = false
                            return@detectDragGesturesAfterLongPress
                        }
                        change.consume()
                        NavVideoCardState.moveBy(
                            dragAmount.x / density.density,
                            dragAmount.y / density.density,
                            frameWidthDp,
                            frameHeightDp,
                        )
                    }
                }
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            CompositionLocalProvider(LocalContentColor provides Color.White) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CarGlyph(step.maneuver?.icon, Modifier.size(40.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        val distance = info.currentDistance.display()
                        if (distance.isNotEmpty()) {
                            Text(
                                distance,
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                            )
                        }
                        val road = step.road.text().ifEmpty { step.cue.text() }
                        if (road.isNotEmpty()) {
                            Text(
                                road,
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                if (etaLine.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        etaLine,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                info.nextStep?.let { next ->
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "then",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.7f),
                        )
                        Spacer(Modifier.width(6.dp))
                        CarGlyph(next.maneuver?.icon, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            next.cue.text().ifEmpty { next.road.text() },
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            }
        }
    }
}
