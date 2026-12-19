package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

object SyncAction {
    const val UPSERT = "UPSERT"
    const val SHARING = "SHARING"
    const val DELETE = "DELETE"
}

@Entity(tableName = "sync_queue")
data class SyncQueueEntity(
    @PrimaryKey val projectId: String,
    val action: String,
    val enqueuedAt: Long = System.currentTimeMillis(),
    val accountUid: String = ""
)
