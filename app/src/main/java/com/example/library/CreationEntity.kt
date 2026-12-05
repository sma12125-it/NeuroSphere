package com.example.library

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "creations")
data class CreationEntity(
    @PrimaryKey
    val id: String,
    val title: String,
    val prompt: String,
    val objectType: String,
    val shapeTypeName: String,
    val qualityLevelName: String,
    val sourceImagePath: String?,
    val pointCloudPath: String,
    val pointCount: Int,
    val motionTypeName: String,
    val motionFrequency: Float,
    val motionAmplitude: Float,
    val motionTurbulence: Float,
    val paletteThemeId: String,
    val backgroundTheme: Int,
    val particleSizeScale: Float,
    val glowIntensity: Float,
    val connectionLinesEnabled: Boolean,
    val providerSummary: String,
    val isFavorite: Boolean,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
)
