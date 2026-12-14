package app.autospace.car

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.autospace.car.theme.GsColors
import app.autospace.car.theme.GsIconBox
import app.autospace.car.theme.GsIconButton
import app.autospace.car.theme.GsSectionHeader
import app.autospace.car.theme.GsSheetSurface
import app.autospace.car.theme.GsTone
import app.autospace.car.theme.clusterOnAccent
import app.autospace.car.theme.clusterOnContent

/**
 * r232: the one row language for every browser surface — settings
 * category pages, the browser menu, lists, prompts, the tab
 * switcher, the start page. Rows are GsIconBox controls, so every
 * style's ControlLook decorations (chamfer, rocker, LED, engraved
 * headers through GsSectionHeader, hazard stripes on Danger, ring
 * glow) apply exactly as on the rest of the car UI, and the kit's
 * legend gate keeps text on a bright fill near-black. No raw
 * Material surfaces or buttons, no hardcoded colors: containers
 * and content come from the scheme, selected/latched rows wear
 * the cluster-aware on-accent (steel blue under Cluster, primary
 * elsewhere), and every row is at least 52dp tall with a 48dp
 * minimum target. Descriptions are one line; value rows carry a
 * chevron; mutually exclusive choices are chips; toggle rows
 * carry a state pill.
 */

@Composable
internal fun BrowserSheet(
    title: String,
    onClose: () -> Unit,
    onBack: (() -> Unit)? = null,
    // A caller that jumps to a section (the lists sheet) owns the
    // scroll state; everyone else gets the sheet's own.
    scrollState: ScrollState? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Box(
            Modifier.fillMaxSize()
                .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.6f))
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() },
                    onClick = onClose,
                ),
        )
        GsSheetSurface(
            // The car nav bar overlays the bottom of the browser
            // screen; 80dp clears it with the usual margin.
            modifier = Modifier.fillMaxWidth().padding(
                start = 16.dp, end = 16.dp, top = 16.dp, bottom = 80.dp,
            ),
        ) {
            Column(
                Modifier.fillMaxWidth()
                    .verticalScroll(scrollState ?: rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (onBack != null) {
                        GsIconButton(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            "Back",
                            onBack,
                            size = 48.dp,
                            iconSize = 24.dp,
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        title,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    GsIconButton(
                        Icons.Filled.Close,
                        "Close",
                        onClose,
                        size = 48.dp,
                        iconSize = 24.dp,
                    )
                }
                content()
            }
        }
    }
}

@Composable
internal fun BrowserSectionHeader(text: String, detail: String? = null) {
    GsSectionHeader(text, detail = detail)
}

@Composable
internal fun BrowserEmptyNote(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
    )
}

/** The ON/OFF state pill a toggle row carries instead of a paragraph. */
@Composable
internal fun BrowserStatePill(on: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    GsIconBox(
        onClick = onClick,
        modifier = Modifier.height(36.dp).width(64.dp),
        colors = if (on) GsColors(clusterOnAccent(), clusterOnContent())
        else GsColors(scheme.surfaceContainerHighest, scheme.onSurfaceVariant),
        latched = on,
    ) {
        Text(
            if (on) "ON" else "OFF",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

/**
 * The shared browser row. [checked] latches the row in the
 * on-accent with a visible check; [value] rides at the end with
 * an optional chevron; [trailing] replaces the value area (the
 * toggle pill, a stepper pair, a Remove button).
 */
@Composable
internal fun BrowserRow(
    title: String,
    description: String? = null,
    icon: ImageVector? = null,
    value: String? = null,
    checked: Boolean = false,
    showCheck: Boolean = false,
    chevron: Boolean = false,
    danger: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    GsIconBox(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        colors = when {
            danger -> GsColors(scheme.error, scheme.onError)
            checked -> GsColors(clusterOnAccent(), clusterOnContent())
            else -> GsColors(scheme.surfaceContainerHigh, scheme.onSurface)
        },
        latched = checked,
        tone = if (danger) GsTone.Danger else GsTone.Neutral,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showCheck) {
                if (checked) {
                    Icon(Icons.Filled.Check, null, Modifier.size(24.dp))
                } else {
                    Spacer(Modifier.size(24.dp))
                }
                Spacer(Modifier.width(10.dp))
            }
            if (icon != null) {
                Icon(icon, null, Modifier.size(24.dp))
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (checked) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!description.isNullOrBlank()) {
                    Text(
                        description,
                        style = MaterialTheme.typography.bodySmall,
                        color = LocalContentColor.current.copy(alpha = 0.75f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (trailing != null) {
                Spacer(Modifier.width(10.dp))
                trailing()
            } else if (value != null || chevron) {
                Spacer(Modifier.width(10.dp))
                if (value != null) {
                    Text(
                        value,
                        style = MaterialTheme.typography.titleMedium,
                        color = LocalContentColor.current.copy(alpha = 0.8f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (chevron) {
                    Icon(
                        Icons.Filled.KeyboardArrowRight,
                        null,
                        Modifier.size(24.dp),
                        tint = LocalContentColor.current.copy(alpha = 0.8f),
                    )
                }
            }
        }
    }
}

/** A compact toggle row: title, one-line description, state pill. */
@Composable
internal fun BrowserToggleRow(
    title: String,
    description: String? = null,
    icon: ImageVector? = null,
    checked: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    BrowserRow(
        title = title,
        description = description,
        icon = icon,
        onClick = { onToggle(!checked) },
        trailing = { BrowserStatePill(checked) { onToggle(!checked) } },
    )
}

/** Mutually exclusive choices as latched chips, one row rhythm. */
@Composable
internal fun BrowserChipRow(
    title: String?,
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
) {
    if (title != null) BrowserSectionHeader(title)
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { (value, label) ->
            val on = value == selected
            GsIconBox(
                onClick = { onSelect(value) },
                modifier = Modifier.weight(1f).height(52.dp),
                colors = if (on) GsColors(clusterOnAccent(), clusterOnContent())
                else GsColors(scheme.surfaceContainerHigh, scheme.onSurface),
                latched = on,
            ) {
                Row(
                    Modifier.padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    if (on) {
                        Icon(Icons.Filled.Check, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        label,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** A stepper row: minus, value, plus, each a full-size target. */
@Composable
internal fun BrowserStepperRow(
    title: String,
    description: String? = null,
    valueLabel: String,
    minusLabel: String = "−",
    plusLabel: String = "+",
    onMinus: () -> Unit,
    onPlus: () -> Unit,
) {
    BrowserRow(
        title = title,
        description = description,
        onClick = {},
        trailing = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                GsIconBox(
                    onClick = onMinus,
                    modifier = Modifier.size(width = 56.dp, height = 48.dp),
                ) {
                    Text(
                        minusLabel,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Text(
                    valueLabel,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    modifier = Modifier.width(72.dp),
                )
                GsIconBox(
                    onClick = onPlus,
                    modifier = Modifier.size(width = 56.dp, height = 48.dp),
                ) {
                    Text(
                        plusLabel,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        },
    )
}

/** Scrim color for prompt overlays, scheme-driven (no hardcoded black). */
@Composable
internal fun browserScrim(): Color =
    MaterialTheme.colorScheme.scrim.copy(alpha = 0.6f)
