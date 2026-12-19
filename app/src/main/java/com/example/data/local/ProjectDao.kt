package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ProjectDao {
    @Query("SELECT * FROM projects WHERE deletedAt IS NULL ORDER BY updatedAt DESC")
    fun observeAllProjects(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC")
    fun observeTrashedProjects(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE deletedAt IS NULL ORDER BY updatedAt DESC")
    suspend fun getAllProjectsOnce(): List<ProjectEntity>

    @Query("SELECT * FROM projects WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC")
    suspend fun getTrashedProjectsOnce(): List<ProjectEntity>

    @Query("SELECT * FROM projects ORDER BY updatedAt DESC")
    suspend fun getAllIncludingTrashedOnce(): List<ProjectEntity>

    @Query("SELECT * FROM projects WHERE storageScope = 'GUEST' AND deletedAt IS NULL ORDER BY updatedAt DESC")
    suspend fun getGuestProjectsOnce(): List<ProjectEntity>

    @Query("SELECT COUNT(*) FROM projects WHERE storageScope = 'GUEST' AND deletedAt IS NULL")
    suspend fun countGuestProjects(): Int

    @Query("SELECT * FROM projects WHERE storageScope = 'ACCOUNT' AND accountUid = :accountUid ORDER BY updatedAt DESC")
    suspend fun getAccountProjectsIncludingTrashed(accountUid: String): List<ProjectEntity>

    @Query("SELECT id FROM projects WHERE storageScope = 'ACCOUNT' AND accountUid = :accountUid")
    suspend fun getAccountProjectIds(accountUid: String): List<String>

    @Query("DELETE FROM projects WHERE storageScope = 'ACCOUNT' AND accountUid = :accountUid")
    suspend fun deleteAccountProjects(accountUid: String)

    @Query("SELECT * FROM projects WHERE id = :id LIMIT 1")
    suspend fun getProjectById(id: String): ProjectEntity?

    @Query("SELECT * FROM projects WHERE id = :id AND deletedAt IS NULL LIMIT 1")
    fun observeProjectById(id: String): Flow<ProjectEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProject(entity: ProjectEntity)

    @Query("UPDATE projects SET deletedAt = :deletedAt WHERE id = :id")
    suspend fun markTrashed(id: String, deletedAt: Long)

    @Query("UPDATE projects SET deletedAt = NULL, updatedAt = :updatedAt WHERE id = :id")
    suspend fun restoreFromTrash(id: String, updatedAt: Long)

    @Query("UPDATE projects SET lastSyncedRemoteUpdatedAt = :remoteUpdatedAt WHERE id = :id")
    suspend fun updateLastSyncedRemoteUpdatedAt(id: String, remoteUpdatedAt: Long)

    @Query("DELETE FROM projects WHERE id = :id")
    suspend fun deleteProjectById(id: String)

    @Query("SELECT id FROM projects WHERE deletedAt IS NOT NULL AND deletedAt <= :cutoffMs")
    suspend fun getExpiredTrashIds(cutoffMs: Long): List<String>

    @Query("DELETE FROM projects WHERE deletedAt IS NOT NULL AND deletedAt <= :cutoffMs")
    suspend fun purgeExpiredTrash(cutoffMs: Long)
}
