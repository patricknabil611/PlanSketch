package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

object ProjectStorageScope {
    const val GUEST = "GUEST"
    const val ACCOUNT = "ACCOUNT"
    const val LEGACY = "LEGACY"
}

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey val id: String,
    val name: String,
    val createdAt: Long,
    val updatedAt: Long,
    val payloadJson: String,
    val deletedAt: Long? = null,
    val storageScope: String = ProjectStorageScope.LEGACY,
    val accountUid: String = "",
    val lastSyncedRemoteUpdatedAt: Long = 0L
)
