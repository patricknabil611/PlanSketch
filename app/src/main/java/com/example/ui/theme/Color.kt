package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Light — Architectural Mint & Deep Teal Palette
val LightBackground = Color(0xFFEFF7F5)
val LightOnBackground = Color(0xFF0F2E2B)
val LightSurface = Color(0xFFFFFFFF)
val LightOnSurface = Color(0xFF0F2E2B)

val LightPrimary = Color(0xFF0B6E66)
val LightOnPrimary = Color(0xFFFFFFFF)
val LightPrimaryContainer = Color(0xFFCDEBE4)
val LightOnPrimaryContainer = Color(0xFF0F2E2B)

val LightSecondary = Color(0xFF335B57)
val LightOnSecondary = Color(0xFFFFFFFF)
val LightSecondaryContainer = Color(0xFFDCEDE9)
val LightOnSecondaryContainer = Color(0xFF0F2E2B)

val LightTertiary = Color(0xFF147D73)
val LightOnTertiary = Color(0xFFFFFFFF)
val LightTertiaryContainer = Color(0xFFCDEBE4)
val LightOnTertiaryContainer = Color(0xFF0F2E2B)

val LightSurfaceVariant = Color(0xFFDCEDE9)
val LightOnSurfaceVariant = Color(0xFF4C6864)
val LightOutline = Color(0xFFC5DDD9)
val LightOutlineVariant = Color(0xFFD8E8E5)
val LightSurfaceContainerLow = Color(0xFFF4FAF9)
val LightSurfaceContainer = Color(0xFFE9F4F1)
val LightSurfaceContainerHigh = Color(0xFFDCEDE9)

val LightSegmentedBackground = Color(0xFFDCEDE9)
val LightSelectedRoom = Color(0xFFCDEBE4)
val LightGridLines = Color(0xFFD8E8E5)
val LightInputBackground = Color(0xFFF4FAF9)
val LightInputBorder = Color(0xFFC5DDD9)
val LightSoftShadow = Color(0x180F2E2B)

val LightError = Color(0xFFBA1A1A)
val LightOnError = Color(0xFFFFFFFF)
val LightErrorContainer = Color(0xFFFFDAD6)
val LightOnErrorContainer = Color(0xFF410002)

// Dark — Matching Dark Teal Architectural Palette
val DarkBackground = Color(0xFF0C1716)
val DarkOnBackground = Color(0xFFEAF5F3)
val DarkSurface = Color(0xFF152624)
val DarkOnSurface = Color(0xFFEAF5F3)

val DarkPrimary = Color(0xFF5FD0C2)
val DarkOnPrimary = Color(0xFF06201D)
val DarkPrimaryContainer = Color(0xFF1B4742)
val DarkOnPrimaryContainer = Color(0xFFEAF5F3)

val DarkSecondary = Color(0xFF8ABCB5)
val DarkOnSecondary = Color(0xFF082420)
val DarkSecondaryContainer = Color(0xFF1D3431)
val DarkOnSecondaryContainer = Color(0xFFEAF5F3)

val DarkTertiary = Color(0xFF7CDAD0)
val DarkOnTertiary = Color(0xFF06201D)
val DarkTertiaryContainer = Color(0xFF1A403B)
val DarkOnTertiaryContainer = Color(0xFFD7F3EE)

val DarkSurfaceVariant = Color(0xFF1D3431)
val DarkOnSurfaceVariant = Color(0xFFA3BDB9)
val DarkOutline = Color(0xFF2B4743)
val DarkOutlineVariant = Color(0xFF1F3835)
val DarkSurfaceContainerLow = Color(0xFF11201E)
val DarkSurfaceContainer = Color(0xFF182C2A)
val DarkSurfaceContainerHigh = Color(0xFF1D3431)

val DarkSegmentedBackground = Color(0xFF1D3431)
val DarkSelectedRoom = Color(0xFF1B4742)
val DarkGridLines = Color(0xFF1B302D)
val DarkInputBackground = Color(0xFF11201E)
val DarkInputBorder = Color(0xFF2B4743)
val DarkSoftShadow = Color(0x40040B0A)

val DarkError = Color(0xFFFFB4AB)
val DarkOnError = Color(0xFF690005)
val DarkErrorContainer = Color(0xFF93000A)
val DarkOnErrorContainer = Color(0xFFFFDAD6)

// Extended PlanSketch Semantic UI Tokens
data class PlanSketchExtendedColors(
    val segmentedBackground: Color,
    val selectedRoom: Color,
    val gridLines: Color,
    val inputBackground: Color,
    val inputBorder: Color,
    val softShadow: Color
)

val LightPlanSketchExtendedColors = PlanSketchExtendedColors(
    segmentedBackground = LightSegmentedBackground,
    selectedRoom = LightSelectedRoom,
    gridLines = LightGridLines,
    inputBackground = LightInputBackground,
    inputBorder = LightInputBorder,
    softShadow = LightSoftShadow
)

val DarkPlanSketchExtendedColors = PlanSketchExtendedColors(
    segmentedBackground = DarkSegmentedBackground,
    selectedRoom = DarkSelectedRoom,
    gridLines = DarkGridLines,
    inputBackground = DarkInputBackground,
    inputBorder = DarkInputBorder,
    softShadow = DarkSoftShadow
)

// Canvas-specific Drafting Tokens
data class DraftingCanvasColors(
    val canvasBackground: Color,
    val gridMinor: Color,
    val gridMajor: Color,
    val originAxis: Color,
    val defaultWallOnCanvas: Color,
    val rawStroke: Color,
    val snapPreview: Color,
    val selectionAccent: Color,
    val selectedRoomFill: Color,
    val windowAccent: Color,
    val wallSnapGuide: Color,
    val objectSnapGuide: Color,
    val endpointHandleFill: Color,
    val dimensionBadgeBg: Color,
    val dimensionBadgeText: Color,
    val roomLabelText: Color,
    val roomAreaText: Color,
    val scaleBarColor: Color,
    val eraserCursor: Color
)

val LightDraftingCanvasColors = DraftingCanvasColors(
    canvasBackground = LightBackground,
    gridMinor = LightGridLines,
    gridMajor = LightInputBorder,
    originAxis = Color(0xFF8AAEA8),
    defaultWallOnCanvas = LightOnBackground,
    rawStroke = LightPrimary,
    snapPreview = LightPrimary,
    selectionAccent = LightPrimary,
    selectedRoomFill = LightSelectedRoom,
    windowAccent = Color(0xFF147D73),
    wallSnapGuide = LightPrimary,
    objectSnapGuide = Color(0xFF2A8C82),
    endpointHandleFill = LightSurface,
    dimensionBadgeBg = Color(0xEB0F2E2B),
    dimensionBadgeText = LightSurface,
    roomLabelText = LightOnBackground,
    roomAreaText = LightOnSurfaceVariant,
    scaleBarColor = LightOnSurfaceVariant,
    eraserCursor = LightError
)

val DarkDraftingCanvasColors = DraftingCanvasColors(
    canvasBackground = DarkBackground,
    gridMinor = DarkGridLines,
    gridMajor = DarkInputBorder,
    originAxis = Color(0xFF476F6A),
    defaultWallOnCanvas = DarkOnBackground,
    rawStroke = DarkPrimary,
    snapPreview = DarkPrimary,
    selectionAccent = DarkPrimary,
    selectedRoomFill = DarkSelectedRoom,
    windowAccent = DarkPrimary,
    wallSnapGuide = DarkPrimary,
    objectSnapGuide = Color(0xFF8EE3D8),
    endpointHandleFill = DarkBackground,
    dimensionBadgeBg = Color(0xEB152624),
    dimensionBadgeText = DarkOnBackground,
    roomLabelText = DarkOnBackground,
    roomAreaText = DarkOnSurfaceVariant,
    scaleBarColor = DarkOnSurfaceVariant,
    eraserCursor = DarkError
)
