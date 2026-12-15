package com.example.model

enum class SPenBarrelAction(val label: String, val subtitle: String) {
    TOGGLE_PAN_DRAW("Pan / Draw Toggle", "Press or hold S Pen button to pan canvas instead of drawing"),
    UNDO("Quick Undo", "Press S Pen button to undo your last drafting action")
}

enum class SPenDoubleTapAction(val label: String, val subtitle: String) {
    SWITCH_LAST_TOOL("Switch Last Tool", "Double-tap pen to swap between current and previous tool"),
    TOGGLE_ERASER("Toggle Eraser", "Double-tap pen to quickly switch to Eraser and back"),
    OFF("Disabled", "Ignore pen double-tap gestures")
}

enum class HandednessMode(val label: String) {
    RIGHT("Right-handed"),
    LEFT("Left-handed")
}

enum class SnapPreviewKind(val badge: String) {
    NONE(""),
    GRID("Grid"),
    ENDPOINT("Corner"),
    WALL("Wall"),
    FURNITURE("Align")
}

data class ProjectVersion(
    val id: Long,
    val projectId: String,
    val savedAt: Long,
    val summary: String,
    val wallCount: Int,
    val roomCount: Int,
    val itemCount: Int
)

data class TrashedProject(
    val project: Project,
    val deletedAt: Long,
    val daysRemaining: Int
)
