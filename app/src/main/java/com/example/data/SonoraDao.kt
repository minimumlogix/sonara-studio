package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface SonoraDao {
    @Query("SELECT * FROM projects ORDER BY updatedAt DESC")
    fun observeProjects(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE id = :id LIMIT 1")
    suspend fun getProjectById(id: String): ProjectEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProject(project: ProjectEntity)

    @Query("DELETE FROM projects WHERE id = :id")
    suspend fun deleteProjectById(id: String)

    @Query("SELECT COUNT(*) FROM projects")
    suspend fun countProjects(): Int

    @Query("SELECT * FROM templates ORDER BY createdAt DESC")
    fun observeTemplates(): Flow<List<TemplateEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTemplate(template: TemplateEntity)

    @Query("DELETE FROM templates WHERE id = :id")
    suspend fun deleteTemplateById(id: String)

    @Query("SELECT COUNT(*) FROM templates")
    suspend fun countTemplates(): Int

    @Query("SELECT * FROM export_jobs ORDER BY CASE status WHEN 'RUNNING' THEN 0 WHEN 'QUEUED' THEN 1 ELSE 2 END, createdAt ASC")
    fun observeExportJobs(): Flow<List<ExportJobEntity>>

    @Query("SELECT * FROM export_jobs WHERE id = :id LIMIT 1")
    suspend fun getExportJobById(id: String): ExportJobEntity?

    @Query("SELECT * FROM export_jobs WHERE status = 'QUEUED' ORDER BY createdAt ASC LIMIT 1")
    suspend fun getNextQueuedExportJob(): ExportJobEntity?

    @Query("SELECT COUNT(*) FROM export_jobs WHERE status IN ('QUEUED', 'RUNNING')")
    suspend fun countActiveOrQueuedExports(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExportJob(job: ExportJobEntity)

    @Query("DELETE FROM export_jobs WHERE id = :id")
    suspend fun deleteExportJobById(id: String)

    @Query("DELETE FROM export_jobs WHERE status IN ('COMPLETED', 'FAILED', 'CANCELLED')")
    suspend fun clearFinishedExportJobs()

    @Query("UPDATE export_jobs SET status = 'CANCELLED', statusText = 'Cancelled', updatedAt = :now WHERE status = 'QUEUED'")
    suspend fun cancelAllQueuedExportJobs(now: Long)

    @Query("UPDATE export_jobs SET status = 'QUEUED', progress = 0, statusText = 'Queued (resumed)', errorMessage = NULL, updatedAt = :now WHERE status = 'RUNNING'")
    suspend fun recoverInterruptedRunningJobs(now: Long)
}
