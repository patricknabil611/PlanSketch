package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ProjectVersionDao {
    @Query(
        """
        SELECT * FROM project_versions
        WHERE projectId = :projectId
        ORDER BY savedAt DESC, id DESC
        LIMIT 20
        """
    )
    fun observeVersionsForProject(projectId: String): Flow<List<ProjectVersionEntity>>

    @Query(
        """
        SELECT * FROM project_versions
        WHERE projectId = :projectId
        ORDER BY savedAt DESC, id DESC
        LIMIT 1
        """
    )
    suspend fun getLatestVersion(projectId: String): ProjectVersionEntity?

    @Query("SELECT * FROM project_versions WHERE id = :versionId LIMIT 1")
    suspend fun getVersionById(versionId: Long): ProjectVersionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVersion(entity: ProjectVersionEntity): Long

    @Query(
        """
        DELETE FROM project_versions
        WHERE projectId = :projectId
          AND id NOT IN (
              SELECT id FROM project_versions
              WHERE projectId = :projectId
              ORDER BY savedAt DESC, id DESC
              LIMIT :keepCount
          )
        """
    )
    suspend fun pruneOldVersions(projectId: String, keepCount: Int = 20)

    @Query("DELETE FROM project_versions WHERE projectId = :projectId")
    suspend fun deleteVersionsForProject(projectId: String)
}
