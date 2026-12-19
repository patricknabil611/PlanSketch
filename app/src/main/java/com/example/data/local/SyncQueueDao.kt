package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface SyncQueueDao {
    @Query("SELECT * FROM sync_queue ORDER BY enqueuedAt ASC")
    fun observeAll(): Flow<List<SyncQueueEntity>>

    @Query("SELECT * FROM sync_queue ORDER BY enqueuedAt ASC")
    suspend fun getAllOnce(): List<SyncQueueEntity>

    @Query("SELECT * FROM sync_queue WHERE accountUid = :accountUid OR accountUid = '' ORDER BY enqueuedAt ASC")
    suspend fun getForAccountOnce(accountUid: String): List<SyncQueueEntity>

    @Query("SELECT COUNT(*) FROM sync_queue")
    fun observePendingCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM sync_queue WHERE accountUid = :accountUid OR accountUid = ''")
    fun observePendingCountForAccount(accountUid: String): Flow<Int>

    @Query("SELECT COUNT(*) FROM sync_queue WHERE accountUid = :accountUid OR accountUid = ''")
    suspend fun getPendingCountForAccount(accountUid: String): Int

    @Query("SELECT * FROM sync_queue WHERE projectId = :projectId LIMIT 1")
    suspend fun getForProject(projectId: String): SyncQueueEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun enqueue(item: SyncQueueEntity)

    @Query("DELETE FROM sync_queue WHERE projectId = :projectId")
    suspend fun remove(projectId: String)

    @Query("DELETE FROM sync_queue WHERE accountUid = :accountUid OR accountUid = ''")
    suspend fun clearForAccount(accountUid: String)

    @Query("DELETE FROM sync_queue")
    suspend fun clearAll()
}
