package com.example.export

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class ExportOutputFormat(val label: String, val extension: String, val mimeType: String) {
    PNG("PNG Image", "png", "image/png"),
    PDF("Vector PDF", "pdf", "application/pdf")
}

enum class ExportResolutionPreset(val label: String, val widthPx: Int, val subtitle: String) {
    STANDARD("Standard", 1600, "1600 px"),
    HD_3X("HD (3×)", 3240, "3240 px"),
    ULTRA_4X("Ultra (4×)", 4320, "4320 px"),
    CUSTOM("Custom", 2400, "Custom px")
}

enum class ExportBackgroundStyle(val label: String) {
    BOARD("Board"),
    WHITE("White (Print)"),
    TRANSPARENT("Transparent"),
    BLUEPRINT("Blueprint")
}

enum class PdfPaperSize(
    val label: String,
    val shortEdgeMm: Double,
    val longEdgeMm: Double,
    val shortEdgePt: Int,
    val longEdgePt: Int
) {
    A4("A4", 210.0, 297.0, 595, 842),
    A3("A3", 297.0, 420.0, 842, 1191)
}

enum class PdfOrientation(val label: String) {
    LANDSCAPE("Landscape"),
    PORTRAIT("Portrait")
}

data class ExportOptions(
    val format: ExportOutputFormat = ExportOutputFormat.PNG,
    val resolutionPreset: ExportResolutionPreset = ExportResolutionPreset.HD_3X,
    val customWidthPx: Int = 2400,
    val paperSize: PdfPaperSize = PdfPaperSize.A4,
    val orientation: PdfOrientation = PdfOrientation.LANDSCAPE,
    val backgroundStyle: ExportBackgroundStyle = ExportBackgroundStyle.BOARD,
    val showGrid: Boolean = true,
    val showDimensions: Boolean = true,
    val showRoomNamesAndAreas: Boolean = true,
    val showFurniture: Boolean = true,
    val showScaleBar: Boolean = true,
    val showNorthArrow: Boolean = true,
    val showTitleBlock: Boolean = true,
    val titleBlockProjectName: String = "",
    val titleBlockDate: String = defaultExportDateString(),
    val titleBlockAuthor: String = "",
    val titleBlockScaleOverride: String = ""
) {
    fun resolvedPngWidthPx(): Int {
        val raw = when (resolutionPreset) {
            ExportResolutionPreset.CUSTOM -> customWidthPx
            else -> resolutionPreset.widthPx
        }
        return raw.coerceIn(MIN_CUSTOM_WIDTH_PX, MAX_CUSTOM_WIDTH_PX)
    }

    fun resolvedPdfSizePt(): Pair<Int, Int> {
        return if (orientation == PdfOrientation.LANDSCAPE) {
            paperSize.longEdgePt to paperSize.shortEdgePt
        } else {
            paperSize.shortEdgePt to paperSize.longEdgePt
        }
    }

    fun resolvedPdfSizeMm(): Pair<Double, Double> {
        return if (orientation == PdfOrientation.LANDSCAPE) {
            paperSize.longEdgeMm to paperSize.shortEdgeMm
        } else {
            paperSize.shortEdgeMm to paperSize.longEdgeMm
        }
    }

    companion object {
        const val MIN_CUSTOM_WIDTH_PX = 600
        const val MAX_CUSTOM_WIDTH_PX = 8192

        fun defaultExportDateString(): String {
            return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        }
    }
}

data class ExportLayoutMetrics(
    val canvasWidth: Float,
    val canvasHeight: Float,
    val planMinXMm: Double,
    val planMinYMm: Double,
    val planMaxXMm: Double,
    val planMaxYMm: Double,
    val scaleUnitsPerMm: Double,
    val planOriginX: Float,
    val planOriginY: Float,
    val drawRectLeft: Float,
    val drawRectTop: Float,
    val drawRectRight: Float,
    val drawRectBottom: Float,
    val marginPx: Float,
    val titleBlockHeightPx: Float,
    val autoScaleLabel: String
)
