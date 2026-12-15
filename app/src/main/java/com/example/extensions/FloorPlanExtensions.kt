package com.example.extensions

import com.example.model.PointMm
import com.example.model.Project
import java.io.OutputStream

/**
 * Clean extension contracts shared across Export and 3D Visualization modules.
 */

enum class ExportFormat {
    SVG,
    PDF,
    DXF,
    PNG
}

interface FloorPlanExporter {
    val supportedFormats: Set<ExportFormat>
    suspend fun export(project: Project, format: ExportFormat, output: OutputStream): Result<Unit>
}

data class ExtrudedWallSpec(
    val wallId: String,
    val startMm: PointMm,
    val endMm: PointMm,
    val thicknessMm: Double,
    val heightMm: Double,
    val colorArgb: Long
)

data class FloorSlabSpec(
    val roomId: String,
    val name: String,
    val polygonMm: List<PointMm>,
    val elevationMm: Double,
    val colorArgb: Long
)

data class FloorPlan3DSceneSpec(
    val projectId: String,
    val defaultCeilingHeightMm: Double = 2700.0,
    val walls: List<ExtrudedWallSpec>,
    val slabs: List<FloorSlabSpec>
)

interface FloorPlan3DSceneBuilder {
    fun buildScene(
        project: Project,
        ceilingHeightMm: Double = project.settings.defaultWallHeightMm
    ): FloorPlan3DSceneSpec
}
