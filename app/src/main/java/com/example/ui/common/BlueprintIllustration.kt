package com.example.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalDraftingCanvasColors
import com.example.ui.theme.LocalPlanSketchColors

/**
 * Theme-reactive architectural floor-plan banner used in Sign-In and Empty states.
 * Renders cleanly in both Light (#EFF7F5 / #0B6E66 / #0F2E2B / #CDEBE4) and
 * Dark (#0C1716 / #5FD0C2 / #EAF5F3) teal palettes with zero legacy blue/orange accents.
 */
@Composable
fun TealBlueprintBanner(
    modifier: Modifier = Modifier
) {
    val drafting = LocalDraftingCanvasColors.current
    val ext = LocalPlanSketchColors.current
    val primary = MaterialTheme.colorScheme.primary
    val surface = MaterialTheme.colorScheme.surface

    Box(
        modifier = modifier.background(drafting.canvasBackground)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // Drafting grid (#D8E8E5 light / #1B302D dark)
            val step = 18.dp.toPx()
            var gx = 0f
            var ix = 0
            while (gx <= w) {
                val major = ix % 4 == 0
                drawLine(
                    color = if (major) drafting.gridMajor else drafting.gridMinor,
                    start = Offset(gx, 0f),
                    end = Offset(gx, h),
                    strokeWidth = if (major) 1.2f else 0.75f
                )
                gx += step
                ix++
            }
            var gy = 0f
            var iy = 0
            while (gy <= h) {
                val major = iy % 4 == 0
                drawLine(
                    color = if (major) drafting.gridMajor else drafting.gridMinor,
                    start = Offset(0f, gy),
                    end = Offset(w, gy),
                    strokeWidth = if (major) 1.2f else 0.75f
                )
                gy += step
                iy++
            }

            // Centered apartment plan proportions
            val planW = w * 0.68f
            val planH = h * 0.64f
            val left = (w - planW) * 0.5f
            val top = (h - planH) * 0.5f
            val splitX = left + planW * 0.56f
            val splitY = top + planH * 0.54f

            // Living room (selected room highlight #CDEBE4)
            drawRect(
                color = ext.selectedRoom,
                topLeft = Offset(left, top),
                size = Size(splitX - left, planH)
            )
            // Secondary room subtle fill
            drawRect(
                color = surface.copy(alpha = 0.65f),
                topLeft = Offset(splitX, top),
                size = Size(left + planW - splitX, splitY - top)
            )
            drawRect(
                color = ext.segmentedBackground.copy(alpha = 0.55f),
                topLeft = Offset(splitX, splitY),
                size = Size(left + planW - splitX, top + planH - splitY)
            )

            // Subtle furniture silhouettes inside living room
            val sofaW = (splitX - left) * 0.44f
            val sofaH = planH * 0.22f
            drawRect(
                color = primary.copy(alpha = 0.16f),
                topLeft = Offset(left + 16.dp.toPx(), top + 16.dp.toPx()),
                size = Size(sofaW, sofaH)
            )
            drawRect(
                color = primary.copy(alpha = 0.5f),
                topLeft = Offset(left + 16.dp.toPx(), top + 16.dp.toPx()),
                size = Size(sofaW, sofaH),
                style = Stroke(width = 1.4.dp.toPx())
            )

            // Crisp architectural walls (#0F2E2B light / #EAF5F3 dark)
            val wallStroke = 4.2.dp.toPx()
            val wallColor = drafting.defaultWallOnCanvas
            // Outer perimeter
            drawLine(wallColor, Offset(left, top), Offset(left + planW, top), wallStroke, StrokeCap.Square)
            drawLine(wallColor, Offset(left + planW, top), Offset(left + planW, top + planH), wallStroke, StrokeCap.Square)
            drawLine(wallColor, Offset(left + planW, top + planH), Offset(left, top + planH), wallStroke, StrokeCap.Square)
            drawLine(wallColor, Offset(left, top + planH), Offset(left, top), wallStroke, StrokeCap.Square)
            // Interior partitions with clean door gap
            val doorGap = planH * 0.22f
            drawLine(wallColor, Offset(splitX, top), Offset(splitX, splitY - doorGap), wallStroke * 0.8f, StrokeCap.Square)
            drawLine(wallColor, Offset(splitX, splitY), Offset(splitX, top + planH), wallStroke * 0.8f, StrokeCap.Square)
            drawLine(wallColor, Offset(splitX, splitY), Offset(left + planW, splitY), wallStroke * 0.8f, StrokeCap.Square)

            // Door leaf & quarter-circle swing arc in primary teal
            val hinge = Offset(splitX, splitY)
            drawLine(primary, hinge, Offset(splitX - doorGap, splitY), 2.dp.toPx(), StrokeCap.Round)
            drawArc(
                color = primary.copy(alpha = 0.72f),
                startAngle = 180f,
                sweepAngle = 90f,
                useCenter = false,
                topLeft = Offset(splitX - doorGap, splitY - doorGap),
                size = Size(doorGap * 2f, doorGap * 2f),
                style = Stroke(width = 1.5.dp.toPx())
            )

            // Top dimension callout line in primary teal
            val dimY = top - 12.dp.toPx()
            val tick = 4.dp.toPx()
            drawLine(primary, Offset(left, dimY), Offset(left + planW, dimY), 1.4.dp.toPx())
            drawLine(primary, Offset(left, dimY - tick), Offset(left, dimY + tick), 1.4.dp.toPx())
            drawLine(primary, Offset(left + planW, dimY - tick), Offset(left + planW, dimY + tick), 1.4.dp.toPx())
        }
    }
}
