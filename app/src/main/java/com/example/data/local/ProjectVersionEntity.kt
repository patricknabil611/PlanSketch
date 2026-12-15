package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "project_versions",
    indices = [Index(value = ["projectId", "savedAt"])]
)
data class ProjectVersionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val projectId: String,
    val savedAt: Long,
    val summary: String,
    val wallCount: Int,
    val roomCount: Int,
    val itemCount: Int,
    val contentHash: Int,
    val payloadJson: String
)
