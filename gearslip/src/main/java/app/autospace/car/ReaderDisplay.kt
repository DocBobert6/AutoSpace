package app.autospace.car

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.autospace.car.theme.GsColors
import app.autospace.car.theme.GsIconBox
import java.util.Locale

/**
 * The reader's display sheet: theme swatches (White / Sepia /
 * Gray / Night — the reader document's own palettes, shown as
 * the colors they are), font chips, and text-size / line-spacing
 * steppers, all in the shared Gs row language. The same stored
 * keys the Page & display settings page writes; this sheet is
 * the contextual route from inside the reader. Every pick
 * applies to the live reader at once.
 */
@Composable
fun ReaderDisplaySheet(
    currentTheme: String,
    fontSizePx: Int,
    font: String,
    lineMult: Float,
    onTheme: (String) -> Unit,
    onFontSize: (Int) -> Unit,
    onFont: (String) -> Unit,
    onLineMult: (Float) -> Unit,
    onClose: () -> Unit,
) {
    BrowserSheet(title = "Reader display", onClose = onClose) {
        BrowserSectionHeader("Theme")
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            listOf(
                "white" to "White",
                "sepia" to "Sepia",
                "gray" to "Gray",
                "night" to "Night",
            ).forEach { (key, label) ->
                val pal = readerPalette(key)
                val selected = currentTheme == key
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    GsIconBox(
                        onClick = { onTheme(key) },
                        modifier = Modifier.size(52.dp)
                            .border(
                                if (selected) 3.dp else 1.dp,
                                if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outline
                                },
                                CircleShape,
                            ),
                        colors = GsColors(
                            Color(android.graphics.Color.parseColor(pal.bg)),
                            Color(android.graphics.Color.parseColor(pal.fg)),
                        ),
                        shape = CircleShape,
                        latched = selected,
                    ) {
                        if (selected) {
                            Icon(Icons.Filled.Check, "Selected", Modifier.size(22.dp))
                        }
                    }
                    Text(
                        label,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }
        BrowserChipRow(
            title = "Font",
            options = listOf(
                "opensans" to "Open Sans",
                "roboto" to "Roboto",
                "inter" to "Inter",
            ),
            selected = readerFontKey(font),
            onSelect = onFont,
        )
        BrowserStepperRow(
            title = "Text size",
            valueLabel = "$fontSizePx",
            minusLabel = "A−",
            plusLabel = "A+",
            onMinus = { onFontSize(fontSizePx - 1) },
            onPlus = { onFontSize(fontSizePx + 1) },
        )
        BrowserStepperRow(
            title = "Line spacing",
            valueLabel = "%.1f".format(Locale.US, lineMult),
            onMinus = { onLineMult(lineMult - 0.1f) },
            onPlus = { onLineMult(lineMult + 0.1f) },
        )
        Box(Modifier.fillMaxWidth()) {
            BrowserEmptyNote("Changes apply to the reader at once.")
        }
    }
}
