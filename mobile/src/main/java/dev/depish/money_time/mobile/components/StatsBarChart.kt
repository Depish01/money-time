package dev.depish.money_time.mobile.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.min

/**
 * One series of bars over time: thin, single-hue, rounded only at the data end, on a recessive
 * baseline. A tap anywhere in a bar's column selects it (the hit target is the whole column, not
 * the bar, which may be a few pixels high); the caller shows its value above the chart, and the
 * other bars step back so the selected one stands out.
 *
 * [labels] holds the text under each bar, or null to leave it out where they would crowd.
 */
@Composable
fun StatsBarChart(
    values: List<Long>,
    labels: List<String?>,
    color: Color,
    selectedIndex: Int?,
    onSelect: (Int?) -> Unit,
    description: String,
    modifier: Modifier = Modifier,
) {
    val textMeasurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val baselineColor = MaterialTheme.colorScheme.outlineVariant
    val maxValue = values.maxOrNull()?.takeIf { it > 0 } ?: 1L

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(160.dp)
            .semantics { contentDescription = description }
            .pointerInput(values.size) {
                detectTapGestures { offset ->
                    if (values.isEmpty()) return@detectTapGestures
                    val slot = size.width.toFloat() / values.size
                    val index = (offset.x / slot).toInt().coerceIn(0, values.lastIndex)
                    // A second tap on the same bar clears the selection.
                    onSelect(if (index == selectedIndex) null else index)
                }
            },
    ) {
        if (values.isEmpty()) return@Canvas
        val labelHeight = textMeasurer.measure("0", labelStyle).size.height.toFloat()
        val labelGap = 6.dp.toPx()
        val chartBottom = size.height - labelHeight - labelGap
        val slot = size.width / values.size
        // A 2px surface gap between neighbours at minimum; fewer, wider slots get airier bars.
        val gap = max(2.dp.toPx(), slot * if (values.size <= 12) 0.35f else 0.2f)
        val barWidth = max(1f, slot - gap)
        val radius = min(4.dp.toPx(), barWidth / 2)

        drawLine(
            color = baselineColor,
            start = Offset(0f, chartBottom),
            end = Offset(size.width, chartBottom),
            strokeWidth = 1.dp.toPx(),
        )

        values.forEachIndexed { index, value ->
            val left = index * slot + (slot - barWidth) / 2
            if (value > 0) {
                // At least a sliver, so a small amount next to a big one is still visibly "not zero".
                val height = max(2.dp.toPx(), (value.toFloat() / maxValue) * (chartBottom - 4.dp.toPx()))
                val top = chartBottom - height
                val dimmed = selectedIndex != null && index != selectedIndex
                val path = Path().apply {
                    addRoundRect(
                        RoundRect(
                            left = left,
                            top = top,
                            right = left + barWidth,
                            bottom = chartBottom,
                            topLeftCornerRadius = CornerRadius(radius),
                            topRightCornerRadius = CornerRadius(radius),
                        ),
                    )
                }
                drawPath(path, color = if (dimmed) color.copy(alpha = 0.35f) else color)
            }

            labels.getOrNull(index)?.let { label ->
                val measured = textMeasurer.measure(label, labelStyle)
                val x = (index * slot + slot / 2 - measured.size.width / 2)
                    .coerceIn(0f, size.width - measured.size.width)
                drawText(measured, topLeft = Offset(x, chartBottom + labelGap))
            }
        }
    }
}
