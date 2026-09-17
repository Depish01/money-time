package com.example.money_time.presentation.components

import android.view.HapticFeedbackConstants
import android.view.ViewConfiguration
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.example.money_time.data.CategoryEntity
import com.example.money_time.presentation.icons.categoryIconFor
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

private const val SELECTED_SCALE = 1.3f
private const val ROTARY_IDLE_RESET_MS = 250L
private const val DEGREES_TO_RADIANS = (PI / 180).toFloat()

private val dialSpring = spring<Float>(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow)

/**
 * Categories arranged around the edge of the round screen. The ring turns together with the
 * bezel/crown or a finger dragged along the edge; the category at 12 o'clock is the selected one.
 * Tapping an icon or the center picks a category.
 *
 * Position is measured in items: item `i` sits at the top when position == i. The position is never
 * wrapped, so the ring spins endlessly in either direction.
 */
@Composable
fun CategoryDial(
    categories: List<CategoryEntity>,
    initialIndex: Int,
    onCategoryChosen: (CategoryEntity) -> Unit,
    modifier: Modifier = Modifier,
) {
    val count = categories.size
    if (count == 0) return

    val stepDegrees = 360f / count
    val position = remember(count) { Animatable(initialIndex.coerceIn(0, count - 1).toFloat()) }
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val currentCategories by rememberUpdatedState(categories)
    val currentOnChosen by rememberUpdatedState(onCategoryChosen)

    // A single bezel detent reports roughly one scroll factor, so it always moves exactly one item.
    val rotaryThreshold = remember(view) { ViewConfiguration.get(view.context).scaledVerticalScrollFactor * 0.5f }
    val rotary = remember { RotaryAccumulator() }

    val selectedIndex = Math.floorMod(position.value.roundToInt(), count)

    LaunchedEffect(count) {
        snapshotFlow { Math.floorMod(position.value.roundToInt(), count) }
            .drop(1)
            .collect { view.performHapticFeedback(HapticFeedbackConstants.SEGMENT_FREQUENT_TICK) }
    }

    fun choose(index: Int) {
        scope.launch { position.animateTo(position.value + shortestStepDelta(index - position.value, count), dialSpring) }
        currentOnChosen(currentCategories[index])
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .onRotaryScrollEvent { event ->
                if (event.uptimeMillis - rotary.lastEventTime > ROTARY_IDLE_RESET_MS) rotary.accumulated = 0f
                rotary.lastEventTime = event.uptimeMillis
                rotary.accumulated += event.verticalScrollPixels
                if (abs(rotary.accumulated) >= rotaryThreshold) {
                    // Clockwise rotation (positive pixels) turns the ring clockwise and brings the next item to the top.
                    val step = if (rotary.accumulated > 0) 1 else -1
                    rotary.accumulated = 0f
                    val target = position.targetValue.roundToInt() + step
                    scope.launch { position.animateTo(target.toFloat(), dialSpring) }
                }
                true
            }
            .requestFocusOnHierarchyActive()
            .focusable(),
        contentAlignment = Alignment.Center,
    ) {
        val density = LocalDensity.current
        val diameter = minOf(maxWidth, maxHeight)
        val slotSize = (diameter / 2 - 32.dp) * (2 * PI.toFloat()) / count
        val itemSize = minOf(diameter * 0.19f, slotSize * 0.72f)
        val ringRadius = diameter / 2 - itemSize * SELECTED_SCALE / 2 - 4.dp
        val centerDiameter = (ringRadius - itemSize * SELECTED_SCALE / 2) * 2 - 8.dp

        val ringRadiusPx = with(density) { ringRadius.toPx() }
        val itemRadiusPx = with(density) { itemSize.toPx() } / 2
        val centerRadiusPx = with(density) { centerDiameter.toPx() } / 2

        val colors = MaterialTheme.colorScheme
        val trackColor = colors.outlineVariant.copy(alpha = 0.35f)

        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(color = trackColor, radius = ringRadiusPx, style = Stroke(width = 1.dp.toPx()))
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(count, ringRadiusPx, itemRadiusPx, centerRadiusPx) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val center = Offset(size.width / 2f, size.height / 2f)
                        // The center is a button of its own and keeps swipe-to-dismiss available.
                        if ((down.position - center).getDistance() < centerRadiusPx) return@awaitEachGesture

                        var dragging = false
                        var dragPosition = position.value
                        var lastAngle = 0f
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                if (!dragging) {
                                    hitTestItem(down.position - center, position.value, count, stepDegrees, ringRadiusPx, itemRadiusPx)
                                        ?.let(::choose)
                                }
                                break
                            }
                            if (!dragging && (change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                                dragging = true
                                dragPosition = position.value
                                lastAngle = angleDegrees(change.position - center)
                            }
                            if (dragging) {
                                val angle = angleDegrees(change.position - center)
                                dragPosition += normalizeDegrees(angle - lastAngle) / stepDegrees
                                lastAngle = angle
                                val snapTarget = dragPosition
                                scope.launch { position.snapTo(snapTarget) }
                                change.consume()
                            }
                        }
                        if (dragging) {
                            val target = dragPosition.roundToInt()
                            scope.launch { position.animateTo(target.toFloat(), dialSpring) }
                        }
                    }
                },
        ) {
            categories.forEachIndexed { index, category ->
                val relative = shortestStepDelta(index - position.value, count)
                val angle = -relative * stepDegrees * DEGREES_TO_RADIANS
                val emphasis = (1f - abs(relative)).coerceIn(0f, 1f)
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .offset {
                            IntOffset(
                                x = (ringRadiusPx * sin(angle)).roundToInt(),
                                y = (-ringRadiusPx * cos(angle)).roundToInt(),
                            )
                        }
                        .graphicsLayer {
                            val scale = lerp(1f, SELECTED_SCALE, emphasis)
                            scaleX = scale
                            scaleY = scale
                        }
                        .size(itemSize)
                        .clip(CircleShape)
                        .background(lerp(colors.surfaceContainer, colors.primary, emphasis)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = categoryIconFor(category.icon),
                        contentDescription = category.name,
                        tint = lerp(colors.onSurface, colors.onPrimary, emphasis),
                        modifier = Modifier.size(itemSize * 0.55f),
                    )
                }
            }
        }

        val selected = categories[selectedIndex]
        Box(
            modifier = Modifier
                .size(centerDiameter)
                .clip(CircleShape)
                .background(colors.surfaceContainerLow)
                .clickable { choose(selectedIndex) }
                .semantics { contentDescription = "Выбрать категорию ${selected.name}" },
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.padding(horizontal = 8.dp),
            ) {
                val nameStyle = MaterialTheme.typography.titleMedium
                BasicText(
                    text = selected.name,
                    style = nameStyle.copy(color = colors.onSurface, textAlign = TextAlign.Center),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = nameStyle.fontSize),
                )
                Text(
                    text = "Выбрать",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                )
            }
        }
    }
}

private class RotaryAccumulator {
    var accumulated = 0f
    var lastEventTime = 0L
}

/** Signed offset in items, wrapped into (-count/2, count/2], so every item takes the short way round. */
private fun shortestStepDelta(steps: Float, count: Int): Float {
    val wrapped = ((steps % count) + count) % count
    return if (wrapped > count / 2f) wrapped - count else wrapped
}

/** Screen angle in degrees, growing clockwise because y points down. */
private fun angleDegrees(fromCenter: Offset): Float =
    Math.toDegrees(atan2(fromCenter.y, fromCenter.x).toDouble()).toFloat()

private fun normalizeDegrees(degrees: Float): Float = ((degrees % 360f) + 540f) % 360f - 180f

private fun hitTestItem(
    tap: Offset,
    position: Float,
    count: Int,
    stepDegrees: Float,
    ringRadiusPx: Float,
    itemRadiusPx: Float,
): Int? = (0 until count).firstOrNull { index ->
    val angle = -shortestStepDelta(index - position, count) * stepDegrees * DEGREES_TO_RADIANS
    val itemCenter = Offset(ringRadiusPx * sin(angle), -ringRadiusPx * cos(angle))
    (tap - itemCenter).getDistance() <= itemRadiusPx * SELECTED_SCALE
}
