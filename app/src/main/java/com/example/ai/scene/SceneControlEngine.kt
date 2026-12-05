package com.example.ai.scene

import android.util.Log
import com.example.ai.model.AiTask
import com.example.ai.provider.StructuredJsonProperty
import com.example.ai.registry.AiProviderRegistry
import com.example.particle.MotionType
import com.example.particle.PaletteTheme
import com.example.shapes.ShapeType
import org.json.JSONObject

private const val TAG = "SceneControlEngine"

enum class SceneIntentCategory {
    BUILTIN_SHAPE,
    REGENERATE_GEOMETRY,
    MODIFY_PARAMETERS,
    MODIFY_MOTION
}

data class SceneControlCommand(
    val category: SceneIntentCategory,
    val summary: String,
    val builtinShape: ShapeType? = null,
    val customText: String? = null,
    val newObjectPrompt: String? = null,
    val particleSizeDelta: Float? = null,
    val densityScaleDelta: Float? = null,
    val glowDelta: Float? = null,
    val animationSpeedScale: Float? = null,
    val paletteTheme: PaletteTheme? = null,
    val backgroundTheme: Int? = null,
    val connectionLinesEnabled: Boolean? = null,
    val autoRotationEnabled: Boolean? = null,
    val triggerDispersion: Boolean = false,
    val motionType: MotionType? = null,
    val motionFreqScale: Float? = null,
    val motionAmpScale: Float? = null
)

data class SceneTurnRecord(
    val prompt: String,
    val summary: String,
    val category: SceneIntentCategory
)

/**
 * Natural-language Scene Control interpreter with session memory and clear-history support.
 * Distinguishes strictly between:
 *  A) Regenerating / switching geometry
 *  B) Modifying visual/particle parameters without losing current geometry
 *  C) Modifying procedural motion / rotation profiles
 */
class SceneControlEngine(
    private val aiRegistry: AiProviderRegistry? = null
) {
    private val _history = mutableListOf<SceneTurnRecord>()
    val history: List<SceneTurnRecord> get() = _history.toList()

    fun clearHistory() {
        _history.clear()
    }

    suspend fun interpretCommand(
        rawCommand: String,
        activeObjectTitle: String
    ): Result<SceneControlCommand> {
        val text = rawCommand.trim()
        if (text.isEmpty()) {
            return Result.failure(IllegalArgumentException("Enter a scene command."))
        }

        // 1. Check fast deterministic local rules for instant offline control
        parseLocalFastPath(text)?.let { localCmd ->
            _history.add(SceneTurnRecord(text, localCmd.summary, localCmd.category))
            return Result.success(localCmd)
        }

        // 2. Use active AI provider with structured JSON schema + scene context
        val registry = aiRegistry
        if (registry != null) {
            val targetRes = registry.resolveExecutionTarget(AiTask.CONVERSATION)
                .recoverCatching { registry.resolveExecutionTarget(AiTask.REASONING).getOrThrow() }

            val target = targetRes.getOrNull()
            if (target != null) {
                try {
                    val contextStr = if (_history.isEmpty()) {
                        "Current object: $activeObjectTitle."
                    } else {
                        "Current object: $activeObjectTitle. Recent scene edits: " +
                            _history.takeLast(4).joinToString("; ") { "${it.prompt} -> ${it.summary}" }
                    }
                    val jsonRaw = target.adapter.generateStructuredJson(
                        config = target.config,
                        apiKey = target.apiKey,
                        prompt = "$contextStr\nUser instruction: \"$text\"",
                        systemPrompt = """
                            You are the NeuroSphere 3D Scene Controller. Classify the user's command:
                            - Use BUILTIN_SHAPE if they clearly ask for one of: BRAIN, SPHERE, TORUS, DNA_HELIX, HUMAN_FACE, SPIRAL, TEXT_3D, GALAXY.
                            - Use REGENERATE_GEOMETRY ONLY if they ask to create/switch to a brand-new 3D object (e.g. "butterfly", "heart", "rocket", "پروانه").
                            - Use MODIFY_PARAMETERS if they want to edit colors, particle size, density, glow, background, dispersion, or connection lines on the EXISTING object.
                            - Use MODIFY_MOTION if they want to change movement, wing flapping speed, heartbeat speed, rotation, or motion style on the EXISTING object.
                            Return numeric deltas/scales ONLY for fields the user explicitly wants changed (otherwise 0 or empty string).
                        """.trimIndent(),
                        properties = listOf(
                            StructuredJsonProperty(
                                "category",
                                StructuredJsonProperty.PropertyType.STRING,
                                "Command category",
                                enumValues = SceneIntentCategory.entries.map { it.name }
                            ),
                            StructuredJsonProperty("summary", StructuredJsonProperty.PropertyType.STRING, "Short 4-8 word confirmation"),
                            StructuredJsonProperty("builtinShape", StructuredJsonProperty.PropertyType.STRING, "Optional builtin shape name or empty", required = false),
                            StructuredJsonProperty("customText", StructuredJsonProperty.PropertyType.STRING, "Optional 3D text if TEXT_3D", required = false),
                            StructuredJsonProperty("newObjectPrompt", StructuredJsonProperty.PropertyType.STRING, "Object prompt if REGENERATE_GEOMETRY", required = false),
                            StructuredJsonProperty("particleSizeDelta", StructuredJsonProperty.PropertyType.NUMBER, "-0.4 to +0.5 or 0", required = false),
                            StructuredJsonProperty("densityScaleDelta", StructuredJsonProperty.PropertyType.NUMBER, "-0.3 to +0.4 or 0", required = false),
                            StructuredJsonProperty("glowDelta", StructuredJsonProperty.PropertyType.NUMBER, "-0.5 to +0.6 or 0", required = false),
                            StructuredJsonProperty("animationSpeedScale", StructuredJsonProperty.PropertyType.NUMBER, "0.5 to 2.0 or 0 if unchanged", required = false),
                            StructuredJsonProperty("paletteTheme", StructuredJsonProperty.PropertyType.STRING, "Optional palette id/color name or empty", required = false),
                            StructuredJsonProperty("backgroundTheme", StructuredJsonProperty.PropertyType.INTEGER, "-1 unchanged, 0 cosmic, 1 obsidian, 2 violet, 3 pure black", required = false),
                            StructuredJsonProperty("connectionLinesState", StructuredJsonProperty.PropertyType.STRING, "unchanged | on | off", required = false),
                            StructuredJsonProperty("autoRotationState", StructuredJsonProperty.PropertyType.STRING, "unchanged | on | off", required = false),
                            StructuredJsonProperty("triggerDispersion", StructuredJsonProperty.PropertyType.BOOLEAN, "true to explode/disperse particles", required = false),
                            StructuredJsonProperty("motionType", StructuredJsonProperty.PropertyType.STRING, "Optional MotionType enum or empty", required = false),
                            StructuredJsonProperty("motionFreqScale", StructuredJsonProperty.PropertyType.NUMBER, "0.5 to 2.0 or 0", required = false)
                        )
                    )
                    val parsed = parseStructuredSceneCommand(jsonRaw, text)
                    if (parsed != null) {
                        _history.add(SceneTurnRecord(text, parsed.summary, parsed.category))
                        return Result.success(parsed)
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "AI scene control failed (${e.message}), falling back to local parser", e)
                }
            }
        }

        // 3. If no AI available and not a parameter edit, treat as geometry creation prompt if descriptive
        val fallback = SceneControlCommand(
            category = SceneIntentCategory.REGENERATE_GEOMETRY,
            summary = "Creating 3D \"$text\"",
            newObjectPrompt = text
        )
        _history.add(SceneTurnRecord(text, fallback.summary, fallback.category))
        return Result.success(fallback)
    }

    fun parseLocalFastPath(raw: String): SceneControlCommand? {
        val lower = raw.lowercase().trim()

        // Builtin shapes (English + Persian keywords)
        when {
            lower == "brain" || lower == "show brain" || lower == "reset brain" || "مغز" in lower ->
                return SceneControlCommand(SceneIntentCategory.BUILTIN_SHAPE, "Morphing to neural brain", builtinShape = ShapeType.BRAIN)
            lower == "sphere" || lower == "show sphere" || "کره" in lower ->
                return SceneControlCommand(SceneIntentCategory.BUILTIN_SHAPE, "Morphing to geodesic sphere", builtinShape = ShapeType.SPHERE)
            lower == "torus" || lower == "show torus" ->
                return SceneControlCommand(SceneIntentCategory.BUILTIN_SHAPE, "Morphing to torus field", builtinShape = ShapeType.TORUS)
            lower == "dna" || lower == "show dna" || lower == "create dna" || "دی ان ای" in lower ->
                return SceneControlCommand(SceneIntentCategory.BUILTIN_SHAPE, "Morphing to DNA helix", builtinShape = ShapeType.DNA_HELIX)
            lower == "face" || lower == "human face" || lower == "show face" || "چهره" in lower ->
                return SceneControlCommand(SceneIntentCategory.BUILTIN_SHAPE, "Morphing to 3D face", builtinShape = ShapeType.HUMAN_FACE)
            lower == "spiral" || lower == "show spiral" || "مارپیچ" in lower ->
                return SceneControlCommand(SceneIntentCategory.BUILTIN_SHAPE, "Morphing to spiral vortex", builtinShape = ShapeType.SPIRAL)
            lower == "galaxy" || lower == "show galaxy" || "کهکشان" in lower ->
                return SceneControlCommand(SceneIntentCategory.BUILTIN_SHAPE, "Morphing to spiral galaxy", builtinShape = ShapeType.GALAXY)
        }

        // Disperse / rebuild
        if ("disperse" in lower || "explode" in lower || "scatter" in lower || "پخش" in lower) {
            return SceneControlCommand(
                category = SceneIntentCategory.MODIFY_PARAMETERS,
                summary = "Dispersing particle cloud",
                triggerDispersion = true
            )
        }

        // Parameter edits (color, size, glow, background, lines)
        val palette = PaletteTheme.fromNameOrNull(lower)
        val isColorCommand = palette != null && (
            "color" in lower || "gold" in lower || "crimson" in lower || "emerald" in lower ||
                "turquoise" in lower || "blue" in lower || "violet" in lower || "cyan" in lower ||
                "red" in lower || "green" in lower || "arctic" in lower || "رنگ" in lower
            )
        if (isColorCommand && ("make" in lower || "change" in lower || "turn" in lower || "set" in lower || "color" in lower || "رنگ" in lower || lower.split(" ").size <= 2)) {
            return SceneControlCommand(
                category = SceneIntentCategory.MODIFY_PARAMETERS,
                summary = "Palette → ${palette!!.displayName}",
                paletteTheme = palette
            )
        }

        if ("smaller particle" in lower || ("particle" in lower && ("smaller" in lower || "tiny" in lower || "decrease" in lower)) || "ذرات کوچک" in lower) {
            return SceneControlCommand(SceneIntentCategory.MODIFY_PARAMETERS, "Decreasing particle size", particleSizeDelta = -0.22f)
        }
        if ("larger particle" in lower || "bigger particle" in lower || ("particle" in lower && ("larger" in lower || "bigger" in lower || "increase" in lower)) || "ذرات بزرگ" in lower) {
            return SceneControlCommand(SceneIntentCategory.MODIFY_PARAMETERS, "Increasing particle size", particleSizeDelta = 0.25f)
        }
        if ("more glow" in lower || "brighter" in lower || "increase glow" in lower || "درخشش بیشتر" in lower) {
            return SceneControlCommand(SceneIntentCategory.MODIFY_PARAMETERS, "Boosting particle glow", glowDelta = 0.30f)
        }
        if ("less glow" in lower || "dimmer" in lower || "decrease glow" in lower) {
            return SceneControlCommand(SceneIntentCategory.MODIFY_PARAMETERS, "Softening particle glow", glowDelta = -0.25f)
        }
        if ("pure black" in lower || "black background" in lower) {
            return SceneControlCommand(SceneIntentCategory.MODIFY_PARAMETERS, "Background → Pure Black", backgroundTheme = 3)
        }
        if ("violet background" in lower || "nebula background" in lower) {
            return SceneControlCommand(SceneIntentCategory.MODIFY_PARAMETERS, "Background → Nebula Violet", backgroundTheme = 2)
        }
        if ("hide connection" in lower || "disable line" in lower || "no line" in lower || "remove line" in lower) {
            return SceneControlCommand(SceneIntentCategory.MODIFY_PARAMETERS, "Synaptic lines off", connectionLinesEnabled = false)
        }
        if ("show connection" in lower || "enable line" in lower || "add line" in lower) {
            return SceneControlCommand(SceneIntentCategory.MODIFY_PARAMETERS, "Synaptic lines on", connectionLinesEnabled = true)
        }

        // Motion edits
        if ("stop rotat" in lower || "freeze rotat" in lower || "pause spin" in lower) {
            return SceneControlCommand(SceneIntentCategory.MODIFY_MOTION, "Auto-rotation paused", autoRotationEnabled = false)
        }
        if ("start rotat" in lower || "resume rotat" in lower || "auto rotate" in lower) {
            return SceneControlCommand(SceneIntentCategory.MODIFY_MOTION, "Auto-rotation resumed", autoRotationEnabled = true)
        }
        if ("flap" in lower && ("wing" in lower || "faster" in lower || "slower" in lower)) {
            val scale = if ("slower" in lower) 0.7f else 1.45f
            return SceneControlCommand(
                SceneIntentCategory.MODIFY_MOTION,
                if (scale > 1f) "Wing flap faster" else "Wing flap calmer",
                motionType = MotionType.WING_FLAP,
                motionFreqScale = scale
            )
        }
        if ("heartbeat" in lower || "pulse" in lower) {
            return SceneControlCommand(
                SceneIntentCategory.MODIFY_MOTION,
                "Motion → Heartbeat Pulse",
                motionType = MotionType.HEARTBEAT
            )
        }
        if ("faster" in lower || "speed up" in lower || "سریع" in lower) {
            return SceneControlCommand(SceneIntentCategory.MODIFY_MOTION, "Animation speed up", animationSpeedScale = 1.35f)
        }
        if ("slower" in lower || "slow down" in lower || "آرام" in lower) {
            return SceneControlCommand(SceneIntentCategory.MODIFY_MOTION, "Animation slowed", animationSpeedScale = 0.72f)
        }

        return null
    }

    private fun parseStructuredSceneCommand(raw: String, originalPrompt: String): SceneControlCommand? {
        return try {
            val obj = JSONObject(raw)
            val cat = runCatching { SceneIntentCategory.valueOf(obj.optString("category")) }
                .getOrDefault(SceneIntentCategory.REGENERATE_GEOMETRY)
            val summary = obj.optString("summary").ifBlank { "Updated scene" }

            val builtin = obj.optString("builtinShape").takeIf { it.isNotBlank() }?.let { s ->
                runCatching { ShapeType.valueOf(s.uppercase()) }.getOrNull()
            }
            val connStr = obj.optString("connectionLinesState").lowercase()
            val rotStr = obj.optString("autoRotationState").lowercase()
            val bgInt = obj.optInt("backgroundTheme", -1).takeIf { it in 0..3 }
            val palette = PaletteTheme.fromNameOrNull(obj.optString("paletteTheme"))
            val motion = obj.optString("motionType").takeIf { it.isNotBlank() }?.let { m ->
                runCatching { MotionType.valueOf(m.uppercase()) }.getOrNull()
            }

            val sizeDelta = obj.optDouble("particleSizeDelta", 0.0).toFloat().takeIf { kotlin.math.abs(it) > 0.02f }
            val densDelta = obj.optDouble("densityScaleDelta", 0.0).toFloat().takeIf { kotlin.math.abs(it) > 0.02f }
            val glowDelta = obj.optDouble("glowDelta", 0.0).toFloat().takeIf { kotlin.math.abs(it) > 0.02f }
            val animScale = obj.optDouble("animationSpeedScale", 0.0).toFloat().takeIf { it in 0.25f..3.0f }
            val freqScale = obj.optDouble("motionFreqScale", 0.0).toFloat().takeIf { it in 0.25f..3.0f }

            SceneControlCommand(
                category = cat,
                summary = summary,
                builtinShape = builtin,
                customText = obj.optString("customText").takeIf { it.isNotBlank() },
                newObjectPrompt = obj.optString("newObjectPrompt").takeIf { it.isNotBlank() }
                    ?: if (cat == SceneIntentCategory.REGENERATE_GEOMETRY) originalPrompt else null,
                particleSizeDelta = sizeDelta,
                densityScaleDelta = densDelta,
                glowDelta = glowDelta,
                animationSpeedScale = animScale,
                paletteTheme = palette,
                backgroundTheme = bgInt,
                connectionLinesEnabled = when (connStr) {
                    "on", "true" -> true
                    "off", "false" -> false
                    else -> null
                },
                autoRotationEnabled = when (rotStr) {
                    "on", "true" -> true
                    "off", "false" -> false
                    else -> null
                },
                triggerDispersion = obj.optBoolean("triggerDispersion", false),
                motionType = motion,
                motionFreqScale = freqScale
            )
        } catch (_: Exception) {
            null
        }
    }
}
