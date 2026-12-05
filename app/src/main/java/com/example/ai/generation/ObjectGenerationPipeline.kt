package com.example.ai.generation

import android.graphics.Bitmap
import android.util.Log
import com.example.ai.model.AiTask
import com.example.ai.provider.StructuredJsonProperty
import com.example.ai.registry.AiProviderRegistry
import com.example.particle.MotionProfile
import com.example.particle.MotionType
import com.example.particle.PaletteTheme
import com.example.shapes.BitmapConversionConfig
import com.example.shapes.BitmapToPointCloudConverter
import com.example.shapes.DepthQualityLevel
import com.example.shapes.ShapeCloud
import com.example.shapes.VolumeShapeModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

private const val TAG = "ObjectGenPipeline"

data class GeneratedObjectSpec(
    val objectName: String,
    val volumeModel: VolumeShapeModel,
    val depthThickness: Float,
    val imagePrompt: String,
    val motionProfile: MotionProfile,
    val summary: String
)

data class Generated3DResult(
    val title: String,
    val cloud: ShapeCloud,
    val motionProfile: MotionProfile,
    val qualityLevel: DepthQualityLevel,
    val sourceBitmap: Bitmap,
    val summary: String,
    val providerSummary: String
)

/**
 * Multi-stage 3D AI Creation Pipeline:
 *  Stage 1: Structured Reasoning (`GENERATION_3D` / `REASONING`) derives volumetric geometry & motion profile.
 *  Stage 2: Image Synthesis (`IMAGE_GENERATION`, e.g. `gemini-nano-banana-2.1`) generates an isolated high-contrast 3D object image.
 *  Stage 3: Foreground segmentation + curvature-weighted depth reconstruction builds the live particle cloud.
 *
 * Also supports converting user-picked Gallery or Camera photos (Local Level 1 or consented AI Depth-Assisted Level 2).
 */
class ObjectGenerationPipeline(
    private val aiRegistry: AiProviderRegistry
) {

    suspend fun generateFromPrompt(
        userPrompt: String,
        targetParticleCount: Int,
        onStageProgress: (String) -> Unit
    ): Result<Generated3DResult> = runCatching {
        val trimmed = userPrompt.trim()
        require(trimmed.isNotEmpty()) { "Enter an object description first." }

        onStageProgress("Planning 3D volumetric structure & motion…")
        val spec = planObjectSpec(trimmed)

        onStageProgress("Synthesizing isolated 3D visual via AI Image model…")
        val imgTarget = aiRegistry.resolveExecutionTarget(AiTask.IMAGE_GENERATION).getOrThrow()
        val bitmap = imgTarget.adapter.generateImage(
            config = imgTarget.config,
            apiKey = imgTarget.apiKey,
            prompt = spec.imagePrompt
        )

        onStageProgress("Extracting foreground & curvature-weighted 3D depth…")
        val cloud = withContext(Dispatchers.Default) {
            BitmapToPointCloudConverter.convert(
                source = bitmap,
                targetPoints = targetParticleCount,
                config = BitmapConversionConfig(
                    volumeModel = spec.volumeModel,
                    depthThickness = spec.depthThickness,
                    qualityLevel = DepthQualityLevel.LEVEL_2_DEPTH_ASSISTED,
                    paletteHint = spec.motionProfile.paletteHint,
                    blendSourceColor = 0.78f
                )
            )
        }

        Generated3DResult(
            title = spec.objectName,
            cloud = cloud,
            motionProfile = spec.motionProfile,
            qualityLevel = DepthQualityLevel.LEVEL_2_DEPTH_ASSISTED,
            sourceBitmap = bitmap,
            summary = spec.summary,
            providerSummary = "${imgTarget.config.name} (${imgTarget.config.selectedModelId})"
        )
    }

    suspend fun convertPhotoTo3D(
        bitmap: Bitmap,
        targetParticleCount: Int,
        useAiDepthAssist: Boolean,
        customLabel: String = "Photo Scan",
        onStageProgress: (String) -> Unit
    ): Result<Generated3DResult> = runCatching {
        if (!useAiDepthAssist) {
            onStageProgress("Reconstructing on-device Level 1 depth cloud…")
            val cloud = withContext(Dispatchers.Default) {
                BitmapToPointCloudConverter.convert(
                    source = bitmap,
                    targetPoints = targetParticleCount,
                    config = BitmapConversionConfig(
                        volumeModel = VolumeShapeModel.LAYERED_RELIEF,
                        depthThickness = 0.55f,
                        qualityLevel = DepthQualityLevel.LEVEL_1_DEPTH_EXTRUDED,
                        paletteHint = null,
                        blendSourceColor = 0.92f
                    )
                )
            }
            return@runCatching Generated3DResult(
                title = customLabel,
                cloud = cloud,
                motionProfile = MotionProfile.defaultForShapeName(customLabel),
                qualityLevel = DepthQualityLevel.LEVEL_1_DEPTH_EXTRUDED,
                sourceBitmap = bitmap,
                summary = "Local privacy-preserving depth extrusion",
                providerSummary = "On-device (Offline)"
            )
        }

        onStageProgress("Analyzing object volume & motion with AI Vision…")
        val visionTarget = aiRegistry.resolveExecutionTarget(AiTask.IMAGE_UNDERSTANDING).getOrThrow()
        val analysisRaw = visionTarget.adapter.analyzeImage(
            config = visionTarget.config,
            apiKey = visionTarget.apiKey,
            bitmap = bitmap,
            prompt = """
                Analyze the main foreground subject of this image for 3D particle reconstruction.
                Reply with raw JSON only:
                {
                  "objectName": "short 2-3 word name",
                  "volumeModel": "SPHERICAL or BILATERAL_FLAT or CYLINDRICAL or LAYERED_RELIEF",
                  "depthThickness": 0.25 to 1.1,
                  "motionType": "BREATHE or WING_FLAP or HEARTBEAT or ORBITAL_SPIN or SWAY_WAVE or NEURAL_PULSE or FLOATING_DRIFT",
                  "summary": "short 1-sentence visual description"
                }
            """.trimIndent()
        )

        val json = parseJsonLenient(analysisRaw)
        val objName = json?.optString("objectName")?.takeIf { it.isNotBlank() } ?: customLabel
        val vol = parseVolumeModel(json?.optString("volumeModel"))
        val thickness = (json?.optDouble("depthThickness", 0.6) ?: 0.6).toFloat().coerceIn(0.25f, 1.2f)
        val motionType = parseMotionType(json?.optString("motionType"), objName)
        val summary = json?.optString("summary")?.takeIf { it.isNotBlank() }
            ?: "AI-assisted volumetric depth profile"

        val profile = MotionProfile(
            motionType = motionType,
            frequency = 1.0f,
            amplitude = 1.0f,
            turbulence = 0.3f
        )

        onStageProgress("Sampling curvature & volumetric particles…")
        val cloud = withContext(Dispatchers.Default) {
            BitmapToPointCloudConverter.convert(
                source = bitmap,
                targetPoints = targetParticleCount,
                config = BitmapConversionConfig(
                    volumeModel = vol,
                    depthThickness = thickness,
                    qualityLevel = DepthQualityLevel.LEVEL_2_DEPTH_ASSISTED,
                    paletteHint = null,
                    blendSourceColor = 0.88f
                )
            )
        }

        Generated3DResult(
            title = objName,
            cloud = cloud,
            motionProfile = profile,
            qualityLevel = DepthQualityLevel.LEVEL_2_DEPTH_ASSISTED,
            sourceBitmap = bitmap,
            summary = summary,
            providerSummary = "${visionTarget.config.name} (${visionTarget.config.selectedModelId})"
        )
    }

    private suspend fun planObjectSpec(userPrompt: String): GeneratedObjectSpec {
        val targetRes = aiRegistry.resolveExecutionTarget(AiTask.GENERATION_3D)
            .recoverCatching { aiRegistry.resolveExecutionTarget(AiTask.REASONING).getOrThrow() }
            .recoverCatching { aiRegistry.resolveExecutionTarget(AiTask.CONVERSATION).getOrThrow() }

        val target = targetRes.getOrNull()
        if (target != null) {
            try {
                val jsonRaw = target.adapter.generateStructuredJson(
                    config = target.config,
                    apiKey = target.apiKey,
                    prompt = "Plan a 3D particle sculpture for the user request: \"$userPrompt\"",
                    systemPrompt = """
                        You plan 3D holographic particle sculptures.
                        Design an isolated single-subject studio image prompt on a pure solid pitch-black (#000000) background
                        with crisp luminous rim lighting, centered framing, and zero text/watermarks.
                        Select the most fitting volumeModel and procedural motionType.
                    """.trimIndent(),
                    properties = listOf(
                        StructuredJsonProperty("objectName", StructuredJsonProperty.PropertyType.STRING, "Short 2-4 word object name"),
                        StructuredJsonProperty(
                            "volumeModel",
                            StructuredJsonProperty.PropertyType.STRING,
                            "3D depth model",
                            enumValues = listOf("SPHERICAL", "BILATERAL_FLAT", "CYLINDRICAL", "LAYERED_RELIEF")
                        ),
                        StructuredJsonProperty("depthThickness", StructuredJsonProperty.PropertyType.NUMBER, "Depth factor 0.3 to 1.15"),
                        StructuredJsonProperty(
                            "motionType",
                            StructuredJsonProperty.PropertyType.STRING,
                            "Best procedural GPU motion",
                            enumValues = MotionType.entries.map { it.name }
                        ),
                        StructuredJsonProperty("motionFrequency", StructuredJsonProperty.PropertyType.NUMBER, "Frequency 0.5 to 2.0"),
                        StructuredJsonProperty("motionAmplitude", StructuredJsonProperty.PropertyType.NUMBER, "Amplitude 0.5 to 1.6"),
                        StructuredJsonProperty(
                            "paletteTheme",
                            StructuredJsonProperty.PropertyType.STRING,
                            "Color palette theme",
                            enumValues = PaletteTheme.entries.map { it.id }
                        ),
                        StructuredJsonProperty("imagePrompt", StructuredJsonProperty.PropertyType.STRING, "Isolated luminous 3D render prompt on pure black background"),
                        StructuredJsonProperty("summary", StructuredJsonProperty.PropertyType.STRING, "Short 1-sentence description")
                    )
                )
                val obj = JSONObject(jsonRaw)
                val name = obj.optString("objectName").ifBlank { userPrompt.take(28) }
                val vol = parseVolumeModel(obj.optString("volumeModel"))
                val depth = obj.optDouble("depthThickness", 0.65).toFloat().coerceIn(0.3f, 1.2f)
                val mType = parseMotionType(obj.optString("motionType"), userPrompt)
                val freq = obj.optDouble("motionFrequency", 1.0).toFloat().coerceIn(0.4f, 2.5f)
                val amp = obj.optDouble("motionAmplitude", 1.0).toFloat().coerceIn(0.3f, 1.8f)
                val palette = PaletteTheme.fromNameOrNull(obj.optString("paletteTheme")) ?: PaletteTheme.NEURO_CYBER
                val imgPrompt = obj.optString("imagePrompt").ifBlank { defaultStudioImagePrompt(userPrompt) }
                val summary = obj.optString("summary").ifBlank { "AI-generated 3D particle structure" }

                return GeneratedObjectSpec(
                    objectName = name,
                    volumeModel = vol,
                    depthThickness = depth,
                    imagePrompt = imgPrompt,
                    motionProfile = MotionProfile(
                        motionType = mType,
                        frequency = freq,
                        amplitude = amp,
                        turbulence = 0.32f,
                        paletteHint = palette
                    ),
                    summary = summary
                )
            } catch (e: Exception) {
                Log.w(TAG, "Structured spec planning failed (${e.message}), using deterministic spec", e)
            }
        }

        val fallbackMotion = MotionProfile.defaultForShapeName(userPrompt)
        return GeneratedObjectSpec(
            objectName = userPrompt.take(28),
            volumeModel = if (fallbackMotion.motionType == MotionType.WING_FLAP) {
                VolumeShapeModel.BILATERAL_FLAT
            } else {
                VolumeShapeModel.SPHERICAL
            },
            depthThickness = 0.65f,
            imagePrompt = defaultStudioImagePrompt(userPrompt),
            motionProfile = fallbackMotion,
            summary = "3D holographic particle reconstruction of $userPrompt"
        )
    }

    private fun defaultStudioImagePrompt(subject: String): String =
        "Single centered 3D holographic sculpture of $subject, luminous bioluminescent cyan electric blue and violet rim lighting, crisp anatomical/geometric surface detail, isolated on a pure solid pitch-black #000000 background, no text, no floor, no watermark."

    private fun parseJsonLenient(raw: String): JSONObject? {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return runCatching { JSONObject(raw.substring(start, end + 1)) }.getOrNull()
    }

    private fun parseVolumeModel(raw: String?): VolumeShapeModel {
        return runCatching { VolumeShapeModel.valueOf(raw.orEmpty().trim().uppercase()) }
            .getOrDefault(VolumeShapeModel.LAYERED_RELIEF)
    }

    private fun parseMotionType(raw: String?, hint: String): MotionType {
        return runCatching { MotionType.valueOf(raw.orEmpty().trim().uppercase()) }
            .getOrElse { MotionProfile.defaultForShapeName(hint).motionType }
    }
}
