package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Light — Warm Architectural Drafting Paper & Cobalt Ink
val LightPrimary = Color(0xFF0F5CE8)
val LightOnPrimary = Color(0xFFFFFFFF)
val LightPrimaryContainer = Color(0xFFDCE7FF)
val LightOnPrimaryContainer = Color(0xFF001A48)

val LightSecondary = Color(0xFF3A526B)
val LightOnSecondary = Color(0xFFFFFFFF)
val LightSecondaryContainer = Color(0xFFD6E4F4)
val LightOnSecondaryContainer = Color(0xFF10253A)

val LightTertiary = Color(0xFFC85D1F)
val LightOnTertiary = Color(0xFFFFFFFF)
val LightTertiaryContainer = Color(0xFFFFE2D1)
val LightOnTertiaryContainer = Color(0xFF3E1600)

val LightBackground = Color(0xFFF6F5F0)
val LightOnBackground = Color(0xFF141B24)
val LightSurface = Color(0xFFFBFAF6)
val LightOnSurface = Color(0xFF141B24)
val LightSurfaceVariant = Color(0xFFEAECE6)
val LightOnSurfaceVariant = Color(0xFF475569)
val LightOutline = Color(0xFFCBD5E1)
val LightOutlineVariant = Color(0xFFE2E6DF)
val LightSurfaceContainerLow = Color(0xFFF2F1EC)
val LightSurfaceContainer = Color(0xFFECEBE4)
val LightSurfaceContainerHigh = Color(0xFFE5E4DC)

val LightError = Color(0xFFBA1A1A)
val LightOnError = Color(0xFFFFFFFF)
val LightErrorContainer = Color(0xFFFFDAD6)
val LightOnErrorContainer = Color(0xFF410002)

// Dark — Midnight CAD Obsidian & Luminous Cyan
val DarkPrimary = Color(0xFF66B2FF)
val DarkOnPrimary = Color(0xFF002D5E)
val DarkPrimaryContainer = Color(0xFF09429E)
val DarkOnPrimaryContainer = Color(0xFFD8E9FF)

val DarkSecondary = Color(0xFFAEC7E0)
val DarkOnSecondary = Color(0xFF17314A)
val DarkSecondaryContainer = Color(0xFF28415A)
val DarkOnSecondaryContainer = Color(0xFFD5E6F7)

val DarkTertiary = Color(0xFFFFB27D)
val DarkOnTertiary = Color(0xFF532100)
val DarkTertiaryContainer = Color(0xFF7B3507)
val DarkOnTertiaryContainer = Color(0xFFFFE2D1)

val DarkBackground = Color(0xFF0D131A)
val DarkOnBackground = Color(0xFFE6EDF5)
val DarkSurface = Color(0xFF121A24)
val DarkOnSurface = Color(0xFFE6EDF5)
val DarkSurfaceVariant = Color(0xFF1E2936)
val DarkOnSurfaceVariant = Color(0xFF94A3B8)
val DarkOutline = Color(0xFF334155)
val DarkOutlineVariant = Color(0xFF233040)
val DarkSurfaceContainerLow = Color(0xFF16202C)
val DarkSurfaceContainer = Color(0xFF1B2634)
val DarkSurfaceContainerHigh = Color(0xFF233142)

val DarkError = Color(0xFFFFB4AB)
val DarkOnError = Color(0xFF690005)
val DarkErrorContainer = Color(0xFF93000A)
val DarkOnErrorContainer = Color(0xFFFFDAD6)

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
    val endpointHandleFill: Color,
    val hoverCursor: Color,
    val dimensionBadgeBg: Color,
    val dimensionBadgeText: Color,
    val roomLabelText: Color,
    val roomAreaText: Color,
    val scaleBarColor: Color
)

val LightDraftingCanvasColors = DraftingCanvasColors(
    canvasBackground = Color(0xFFF8F7F2),
    gridMinor = Color(0xFFE7E5DC),
    gridMajor = Color(0xFFD2D0C5),
    originAxis = Color(0xFF94A3B8),
    defaultWallOnCanvas = Color(0xFF1B263B),
    rawStroke = Color(0xFFD96B27),
    snapPreview = Color(0xFF0F5CE8),
    selectionAccent = Color(0xFF0F5CE8),
    endpointHandleFill = Color(0xFFFFFFFF),
    hoverCursor = Color(0xFF0F5CE8),
    dimensionBadgeBg = Color(0xEB141B24),
    dimensionBadgeText = Color(0xFFF8FAFC),
    roomLabelText = Color(0xFF0F172A),
    roomAreaText = Color(0xFF334155),
    scaleBarColor = Color(0xFF475569)
)

val DarkDraftingCanvasColors = DraftingCanvasColors(
    canvasBackground = Color(0xFF0C1219),
    gridMinor = Color(0xFF172230),
    gridMajor = Color(0xFF24354A),
    originAxis = Color(0xFF47607A),
    defaultWallOnCanvas = Color(0xFFE2ECF8),
    rawStroke = Color(0xFFFFA861),
    snapPreview = Color(0xFF66B2FF),
    selectionAccent = Color(0xFF66B2FF),
    endpointHandleFill = Color(0xFF0C1219),
    hoverCursor = Color(0xFF66B2FF),
    dimensionBadgeBg = Color(0xEB0F172A),
    dimensionBadgeText = Color(0xFFF1F5F9),
    roomLabelText = Color(0xFFF1F5F9),
    roomAreaText = Color(0xFFCBD5E1),
    scaleBarColor = Color(0xFF94A3B8)
)
