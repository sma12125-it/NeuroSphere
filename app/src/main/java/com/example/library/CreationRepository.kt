package com.example.library

import android.content.Context
import android.graphics.Bitmap
import com.example.ai.security.SecureCredentialVault
import com.example.particle.MotionProfile
import com.example.particle.MotionType
import com.example.particle.PaletteTheme
import com.example.shapes.DepthQualityLevel
import com.example.shapes.ShapeCloud
import com.example.shapes.ShapeType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID

/**
 * Persistent Local Creation Library repository backed by Room + compact binary point-cloud storage.
 * Supports Save, Rename, Delete, Duplicate, Reopen, Favorite, and sanitized PLY/JSON scene export.
 * Explicitly guarantees zero API keys or credentials are ever written to exported scene files.
 */
class CreationRepository(
    private val context: Context,
    private val dao: CreationDao = NeuroDatabase.getInstance(context).creationDao()
) {
    private val cloudsDir: File by lazy {
        File(context.filesDir, "creations_clouds").apply { mkdirs() }
    }
    private val imagesDir: File by lazy {
        File(context.filesDir, "creations_images").apply { mkdirs() }
    }
    private val exportsDir: File by lazy {
        File(context.filesDir, "exports").apply { mkdirs() }
    }

    val creationsFlow: Flow<List<CreationEntity>> = dao.observeAll()

    suspend fun saveCreation(
        title: String,
        prompt: String,
        objectType: String,
        shapeType: ShapeType,
        qualityLevel: DepthQualityLevel,
        cloud: ShapeCloud,
        sourceBitmap: Bitmap?,
        motionProfile: MotionProfile,
        backgroundTheme: Int,
        particleSizeScale: Float,
        glowIntensity: Float,
        connectionLinesEnabled: Boolean,
        providerSummary: String
    ): CreationEntity = withContext(Dispatchers.IO) {
        val id = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val cloudFile = File(cloudsDir, "$id.npc")
        writePointCloudBinary(cloudFile, cloud)

        val imgPath = sourceBitmap?.let { bmp ->
            val f = File(imagesDir, "$id.png")
            FileOutputStream(f).use { out ->
                bmp.compress(Bitmap.CompressFormat.PNG, 92, out)
            }
            f.absolutePath
        }

        val entity = CreationEntity(
            id = id,
            title = title.trim().ifEmpty { "NeuroSphere Creation" },
            prompt = SecureCredentialVault.redactSecrets(prompt),
            objectType = objectType,
            shapeTypeName = shapeType.name,
            qualityLevelName = qualityLevel.name,
            sourceImagePath = imgPath,
            pointCloudPath = cloudFile.absolutePath,
            pointCount = cloud.pointCount,
            motionTypeName = motionProfile.motionType.name,
            motionFrequency = motionProfile.frequency,
            motionAmplitude = motionProfile.amplitude,
            motionTurbulence = motionProfile.turbulence,
            paletteThemeId = motionProfile.paletteHint.id,
            backgroundTheme = backgroundTheme,
            particleSizeScale = particleSizeScale,
            glowIntensity = glowIntensity,
            connectionLinesEnabled = connectionLinesEnabled,
            providerSummary = SecureCredentialVault.redactSecrets(providerSummary),
            isFavorite = false,
            createdAtMillis = now,
            updatedAtMillis = now
        )
        dao.upsert(entity)
        entity
    }

    suspend fun loadPointCloud(entity: CreationEntity): ShapeCloud? = withContext(Dispatchers.IO) {
        val file = File(entity.pointCloudPath)
        if (!file.exists()) return@withContext null
        readPointCloudBinary(file)
    }

    suspend fun renameCreation(id: String, newTitle: String) {
        val clean = newTitle.trim()
        if (clean.isEmpty()) return
        dao.rename(id, clean, System.currentTimeMillis())
    }

    suspend fun setFavorite(entity: CreationEntity, favorite: Boolean) {
        dao.setFavorite(entity.id, favorite, System.currentTimeMillis())
    }

    suspend fun duplicateCreation(entity: CreationEntity): CreationEntity = withContext(Dispatchers.IO) {
        val newId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()

        val srcCloud = File(entity.pointCloudPath)
        val dstCloud = File(cloudsDir, "$newId.npc")
        if (srcCloud.exists()) {
            srcCloud.copyTo(dstCloud, overwrite = true)
        }

        val dstImgPath = entity.sourceImagePath?.let { srcPath ->
            val srcImg = File(srcPath)
            if (srcImg.exists()) {
                val dstImg = File(imagesDir, "$newId.png")
                srcImg.copyTo(dstImg, overwrite = true)
                dstImg.absolutePath
            } else null
        }

        val copy = entity.copy(
            id = newId,
            title = "${entity.title} (Copy)",
            sourceImagePath = dstImgPath,
            pointCloudPath = dstCloud.absolutePath,
            isFavorite = false,
            createdAtMillis = now,
            updatedAtMillis = now
        )
        dao.upsert(copy)
        copy
    }

    suspend fun deleteCreation(entity: CreationEntity) = withContext(Dispatchers.IO) {
        dao.delete(entity)
        runCatching { File(entity.pointCloudPath).delete() }
        entity.sourceImagePath?.let { runCatching { File(it).delete() } }
    }

    /**
     * Builds a clean, credential-free JSON scene export string + file.
     */
    fun buildSanitizedSceneJson(entity: CreationEntity, cloud: ShapeCloud): String {
        val root = JSONObject()
            .put("format", "neurosphere_scene_v1")
            .put("title", entity.title)
            .put("prompt", SecureCredentialVault.redactSecrets(entity.prompt))
            .put("objectType", entity.objectType)
            .put("qualityLevel", entity.qualityLevelName)
            .put("pointCount", cloud.pointCount)
            .put(
                "motionProfile",
                JSONObject()
                    .put("motionType", entity.motionTypeName)
                    .put("frequency", entity.motionFrequency.toDouble())
                    .put("amplitude", entity.motionAmplitude.toDouble())
                    .put("turbulence", entity.motionTurbulence.toDouble())
                    .put("paletteThemeId", entity.paletteThemeId)
            )
            .put(
                "sceneSettings",
                JSONObject()
                    .put("backgroundTheme", entity.backgroundTheme)
                    .put("particleSizeScale", entity.particleSizeScale.toDouble())
                    .put("glowIntensity", entity.glowIntensity.toDouble())
                    .put("connectionLinesEnabled", entity.connectionLinesEnabled)
            )

        val step = maxOf(1, cloud.pointCount / 20_000) // keep exported JSON text manageable
        val pts = JSONArray()
        var i = 0
        while (i < cloud.pointCount) {
            val b = i * 3
            pts.put(
                JSONArray()
                    .put(round3(cloud.positions[b]))
                    .put(round3(cloud.positions[b + 1]))
                    .put(round3(cloud.positions[b + 2]))
                    .put(round3(cloud.colors[b]))
                    .put(round3(cloud.colors[b + 1]))
                    .put(round3(cloud.colors[b + 2]))
            )
            i += step
        }
        root.put("pointsSampled", pts)
        return root.toString(2)
    }

    suspend fun exportToShareableFile(
        entity: CreationEntity,
        cloud: ShapeCloud,
        asPly: Boolean
    ): File = withContext(Dispatchers.IO) {
        val safeName = entity.title.replace(Regex("[^A-Za-z0-9_-]"), "_").take(32).ifBlank { "creation" }
        if (asPly) {
            val out = File(exportsDir, "${safeName}.ply")
            BufferedOutputStream(FileOutputStream(out)).bufferedWriter().use { w ->
                w.write("ply\n")
                w.write("format ascii 1.0\n")
                w.write("comment Generated by NeuroSphere Living AI\n")
                w.write("element vertex ${cloud.pointCount}\n")
                w.write("property float x\nproperty float y\nproperty float z\n")
                w.write("property uchar red\nproperty uchar green\nproperty uchar blue\n")
                w.write("end_header\n")
                for (i in 0 until cloud.pointCount) {
                    val b = i * 3
                    val r = (cloud.colors[b].coerceIn(0f, 1f) * 255).toInt()
                    val g = (cloud.colors[b + 1].coerceIn(0f, 1f) * 255).toInt()
                    val bl = (cloud.colors[b + 2].coerceIn(0f, 1f) * 255).toInt()
                    w.write("${cloud.positions[b]} ${cloud.positions[b + 1]} ${cloud.positions[b + 2]} $r $g $bl\n")
                }
            }
            out
        } else {
            val out = File(exportsDir, "${safeName}.neurosphere.json")
            out.writeText(buildSanitizedSceneJson(entity, cloud))
            out
        }
    }

    fun extractMotionProfile(entity: CreationEntity): MotionProfile {
        val mType = runCatching { MotionType.valueOf(entity.motionTypeName) }
            .getOrDefault(MotionType.BREATHE)
        val palette = PaletteTheme.fromNameOrNull(entity.paletteThemeId) ?: PaletteTheme.NEURO_CYBER
        return MotionProfile(
            motionType = mType,
            frequency = entity.motionFrequency,
            amplitude = entity.motionAmplitude,
            turbulence = entity.motionTurbulence,
            paletteHint = palette
        )
    }

    private fun writePointCloudBinary(file: File, cloud: ShapeCloud) {
        DataOutputStream(BufferedOutputStream(FileOutputStream(file))).use { out ->
            out.writeInt(0x4E535043) // 'NSPC'
            out.writeInt(1) // version
            out.writeInt(cloud.pointCount)
            for (v in cloud.positions) out.writeFloat(v)
            for (v in cloud.colors) out.writeFloat(v)
            for (v in cloud.sizes) out.writeFloat(v)
            for (v in cloud.brightnesses) out.writeFloat(v)
        }
    }

    private fun readPointCloudBinary(file: File): ShapeCloud? {
        return runCatching {
            DataInputStream(BufferedInputStream(FileInputStream(file))).use { inp ->
                val magic = inp.readInt()
                val version = inp.readInt()
                if (magic != 0x4E535043 || version != 1) return null
                val count = inp.readInt()
                val pos = FloatArray(count * 3) { inp.readFloat() }
                val col = FloatArray(count * 3) { inp.readFloat() }
                val sz = FloatArray(count) { inp.readFloat() }
                val br = FloatArray(count) { inp.readFloat() }
                ShapeCloud(count, pos, col, sz, br)
            }
        }.getOrNull()
    }

    private fun round3(v: Float): Double = kotlin.math.round(v * 1000.0) / 1000.0
}
