package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey val id: String,
    val name: String,
    val aspectRatio: String,
    val durationMs: Long,
    val previewAssetId: String,
    val updatedAt: Long,
    val createdAt: Long,
    val manifestJson: String,
)

@Entity(tableName = "templates")
data class TemplateEntity(
    @PrimaryKey val id: String,
    val name: String,
    val subtitle: String,
    val aspectRatio: String,
    val previewAssetId: String,
    val createdAt: Long,
    val projectJson: String,
)

@Entity(tableName = "export_jobs")
data class ExportJobEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val projectName: String,
    val format: String,
    val ratioLabel: String,
    val resolution: String,
    val fps: Int,
    val codec: String,
    val bitrateMbps: Int,
    val durationSec: Int,
    val snapshotTimeMs: Long,
    val status: String,
    val progress: Float,
    val statusText: String,
    val fpsMeasured: Float,
    val speedMultiplier: Float,
    val etaSeconds: Int,
    val outputPath: String?,
    val outputUri: String?,
    val errorMessage: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val projectSnapshotJson: String,
    val configJson: String,
)
