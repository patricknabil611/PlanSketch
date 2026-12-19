package com.example.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.example.model.ArchitecturalPalette
import com.example.model.BoardBackgroundPreset
import com.example.model.ProjectSettings
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Resolves adaptive drafting board colors (grid lines, default ink, room labels,
 * dimension badges, scale bar, and accents) so every board background preset and
 * any custom HEX color remains crisp and readable.
 */
object BoardBackgroundEngine {

    fun relativeLuminance(argb: Long): Double {
        val r = linearize(((argb shr 16) and 0xFFL) / 255.0)
        val g = linearize(((argb shr 8) and 0xFFL) / 255.0)
        val b = linearize((argb and 0xFFL) / 255.0)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    fun contrastRatio(fgArgb: Long, bgArgb: Long): Double {
        val l1 = relativeLuminance(fgArgb)
        val l2 = relativeLuminance(bgArgb)
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    fun isDarkBackground(argb: Long): Boolean = relativeLuminance(argb) < 0.30

    fun readableTextOn(bgArgb: Long): Long =
        if (contrastRatio(0xFFFFFFFFL, bgArgb) >= contrastRatio(0xFF0F2E2BL, bgArgb)) {
            0xFFFFFFFFL
        } else {
            0xFF0F2E2BL
        }

    fun blendArgb(baseArgb: Long, overlayArgb: Long, ratio: Double): Long {
        val t = ratio.coerceIn(0.0, 1.0)
        val br = ((baseArgb shr 16) and 0xFFL).toDouble()
        val bg = ((baseArgb shr 8) and 0xFFL).toDouble()
        val bb = (baseArgb and 0xFFL).toDouble()
        val or = ((overlayArgb shr 16) and 0xFFL).toDouble()
        val og = ((overlayArgb shr 8) and 0xFFL).toDouble()
        val ob = (overlayArgb and 0xFFL).toDouble()
        val r = (br + (or - br) * t).roundToInt().coerceIn(0, 255)
        val g = (bg + (og - bg) * t).roundToInt().coerceIn(0, 255)
        val b = (bb + (ob - bb) * t).roundToInt().coerceIn(0, 255)
        return (0xFFL shl 24) or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()
    }

    fun resolveCanvasColors(settings: ProjectSettings): DraftingCanvasColors =
        resolveCanvasColors(settings.boardBackgroundPreset, settings.boardBackgroundColorArgb)

    fun resolveCanvasColors(
        preset: BoardBackgroundPreset,
        customColorArgb: Long = 0xFFFFFFFFL
    ): DraftingCanvasColors = when (preset) {
        BoardBackgroundPreset.WHITE -> DraftingCanvasColors(
            canvasBackground = Color(0xFFFFFFFF),
            gridMinor = Color(0xFFE6ECEB),
            gridMajor = Color(0xFFCBD8D6),
            originAxis = Color(0xFF8AAEA8),
            defaultWallOnCanvas = Color(0xFF0F2E2B),
            rawStroke = LightPrimary,
            snapPreview = LightPrimary,
            selectionAccent = LightPrimary,
            selectedRoomFill = LightSelectedRoom,
            windowAccent = Color(0xFF147D73),
            wallSnapGuide = LightPrimary,
            objectSnapGuide = Color(0xFF2A8C82),
            endpointHandleFill = Color(0xFFFFFFFF),
            dimensionBadgeBg = Color(0xEB0F2E2B),
            dimensionBadgeText = Color(0xFFFFFFFF),
            roomLabelText = Color(0xFF0F2E2B),
            roomAreaText = Color(0xFF3D5955),
            scaleBarColor = Color(0xFF3D5955),
            eraserCursor = LightError
        )

        BoardBackgroundPreset.CREAM -> DraftingCanvasColors(
            canvasBackground = Color(0xFFFAF6EE),
            gridMinor = Color(0xFFEBE3D2),
            gridMajor = Color(0xFFD6C8AE),
            originAxis = Color(0xFFA89678),
            defaultWallOnCanvas = Color(0xFF1B2724),
            rawStroke = LightPrimary,
            snapPreview = LightPrimary,
            selectionAccent = LightPrimary,
            selectedRoomFill = Color(0xFFCDEBE4),
            windowAccent = Color(0xFF147D73),
            wallSnapGuide = LightPrimary,
            objectSnapGuide = Color(0xFF2A8C82),
            endpointHandleFill = Color(0xFFFAF6EE),
            dimensionBadgeBg = Color(0xEB1B2724),
            dimensionBadgeText = Color(0xFFFFFFFF),
            roomLabelText = Color(0xFF1B2724),
            roomAreaText = Color(0xFF4F5A54),
            scaleBarColor = Color(0xFF4F5A54),
            eraserCursor = LightError
        )

        BoardBackgroundPreset.LIGHT_GREY -> DraftingCanvasColors(
            canvasBackground = Color(0xFFECEFF1),
            gridMinor = Color(0xFFDCE2E6),
            gridMajor = Color(0xFFC1CBD2),
            originAxis = Color(0xFF8899A6),
            defaultWallOnCanvas = Color(0xFF122126),
            rawStroke = LightPrimary,
            snapPreview = LightPrimary,
            selectionAccent = LightPrimary,
            selectedRoomFill = Color(0xFFCDEBE4),
            windowAccent = Color(0xFF0F766E),
            wallSnapGuide = LightPrimary,
            objectSnapGuide = Color(0xFF2A8C82),
            endpointHandleFill = Color(0xFFFFFFFF),
            dimensionBadgeBg = Color(0xEB122126),
            dimensionBadgeText = Color(0xFFFFFFFF),
            roomLabelText = Color(0xFF122126),
            roomAreaText = Color(0xFF3D4E56),
            scaleBarColor = Color(0xFF3D4E56),
            eraserCursor = LightError
        )

        BoardBackgroundPreset.MINT -> LightDraftingCanvasColors

        BoardBackgroundPreset.DARK -> DraftingCanvasColors(
            canvasBackground = Color(0xFF121B1A),
            gridMinor = Color(0xFF1E302E),
            gridMajor = Color(0xFF2D4744),
            originAxis = Color(0xFF4E7A74),
            defaultWallOnCanvas = Color(0xFFEAF5F3),
            rawStroke = DarkPrimary,
            snapPreview = DarkPrimary,
            selectionAccent = DarkPrimary,
            selectedRoomFill = Color(0xFF1B4742),
            windowAccent = Color(0xFF7CDAD0),
            wallSnapGuide = DarkPrimary,
            objectSnapGuide = Color(0xFF8EE3D8),
            endpointHandleFill = Color(0xFF121B1A),
            dimensionBadgeBg = Color(0xF01C3633),
            dimensionBadgeText = Color(0xFFEAF5F3),
            roomLabelText = Color(0xFFEAF5F3),
            roomAreaText = Color(0xFFB3CEC9),
            scaleBarColor = Color(0xFFB3CEC9),
            eraserCursor = DarkError
        )

        BoardBackgroundPreset.BLUEPRINT -> DraftingCanvasColors(
            canvasBackground = Color(0xFF0A2A54),
            gridMinor = Color(0xFF174178),
            gridMajor = Color(0xFF275EA3),
            originAxis = Color(0xFF6BB5FF),
            defaultWallOnCanvas = Color(0xFFFFFFFF),
            rawStroke = Color(0xFF7CE8FF),
            snapPreview = Color(0xFF7CE8FF),
            selectionAccent = Color(0xFF7CE8FF),
            selectedRoomFill = Color(0xFF1D5294),
            windowAccent = Color(0xFFAEEBFF),
            wallSnapGuide = Color(0xFF7CE8FF),
            objectSnapGuide = Color(0xFFAEEBFF),
            endpointHandleFill = Color(0xFF0A2A54),
            dimensionBadgeBg = Color(0xF0061B38),
            dimensionBadgeText = Color(0xFFFFFFFF),
            roomLabelText = Color(0xFFFFFFFF),
            roomAreaText = Color(0xFFCDE5FF),
            scaleBarColor = Color(0xFFE0F0FF),
            eraserCursor = Color(0xFFFF8A80)
        )

        BoardBackgroundPreset.CUSTOM -> buildCustomCanvasColors(
            ArchitecturalPalette.opaqueOf(customColorArgb)
        )
    }

    private fun buildCustomCanvasColors(bgArgb: Long): DraftingCanvasColors {
        val dark = isDarkBackground(bgArgb)
        val gridTarget = if (dark) 0xFFFFFFFFL else 0xFF000000L
        val gridMinor = Color(blendArgb(bgArgb, gridTarget, if (dark) 0.12 else 0.09))
        val gridMajor = Color(blendArgb(bgArgb, gridTarget, if (dark) 0.24 else 0.19))
        val originAxis = Color(blendArgb(bgArgb, gridTarget, if (dark) 0.42 else 0.34))

        val primaryTextArgb = if (dark) 0xFFF4F8F9L else 0xFF0D1E20L
        val secondaryTextArgb = if (dark) 0xFFCFE0E4L else 0xFF32494CL
        val defaultWallArgb = if (dark) 0xFFF5FAFAL else 0xFF102226L

        // Choose a high-contrast selection accent even if user picks a teal custom board
        val candidateAccent = if (dark) 0xFF5FD0C2L else 0xFF0B6E66L
        val fallbackAccent = if (dark) 0xFFFFD166L else 0xFF1D4ED8L
        val accentArgb = if (contrastRatio(candidateAccent, bgArgb) >= 3.2) {
            candidateAccent
        } else {
            fallbackAccent
        }

        val windowArgb = if (dark) {
            if (contrastRatio(0xFF8BE8E0L, bgArgb) >= 3.2) 0xFF8BE8E0L else 0xFFFFFFFFL
        } else {
            if (contrastRatio(0xFF0F766EL, bgArgb) >= 3.2) 0xFF0F766EL else 0xFF1E3A8AL
        }

        val badgeBgArgb = if (dark) 0xF0081114L else 0xEB0F2E2BL
        val badgeTextArgb = 0xFFFFFFFFL

        return DraftingCanvasColors(
            canvasBackground = Color(bgArgb),
            gridMinor = gridMinor,
            gridMajor = gridMajor,
            originAxis = originAxis,
            defaultWallOnCanvas = Color(defaultWallArgb),
            rawStroke = Color(accentArgb),
            snapPreview = Color(accentArgb),
            selectionAccent = Color(accentArgb),
            selectedRoomFill = Color(blendArgb(bgArgb, accentArgb, 0.24)),
            windowAccent = Color(windowArgb),
            wallSnapGuide = Color(accentArgb),
            objectSnapGuide = Color(windowArgb),
            endpointHandleFill = Color(bgArgb),
            dimensionBadgeBg = Color(badgeBgArgb),
            dimensionBadgeText = Color(badgeTextArgb),
            roomLabelText = Color(primaryTextArgb),
            roomAreaText = Color(secondaryTextArgb),
            scaleBarColor = Color(secondaryTextArgb),
            eraserCursor = if (dark) DarkError else LightError
        )
    }

    /**
     * Computes a readable label color for text drawn over a translucent furniture/room fill
     * composited over the current board background.
     */
    fun readableTextOverFill(
        fillColorArgb: Long,
        fillAlpha: Float,
        boardBgColor: Color,
        defaultTextColor: Color
    ): Color {
        val boardArgb = boardBgColor.toArgb().toLong() and 0xFFFFFFFFL
        val composited = blendArgb(boardArgb, ArchitecturalPalette.opaqueOf(fillColorArgb), fillAlpha.toDouble())
        val defaultArgb = defaultTextColor.toArgb().toLong() and 0xFFFFFFFFL
        if (contrastRatio(defaultArgb, composited) >= 4.2) return defaultTextColor
        return Color(readableTextOn(composited))
    }

    private fun linearize(channel: Double): Double =
        if (channel <= 0.03928) channel / 12.92 else ((channel + 0.055) / 1.055).pow(2.4)
}
