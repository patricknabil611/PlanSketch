package com.example.model

enum class HandednessMode(val label: String) {
    RIGHT("Right-handed"),
    LEFT("Left-handed")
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
