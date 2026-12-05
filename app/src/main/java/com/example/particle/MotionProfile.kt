package com.example.particle

enum class MotionType(val shaderCode: Int, val displayName: String) {
    BREATHE(0, "Organic Breathe"),
    WING_FLAP(1, "Wing Flap"),
    HEARTBEAT(2, "Heartbeat Pulse"),
    ORBITAL_SPIN(3, "Orbital Swirl"),
    SWAY_WAVE(4, "Fluid Sway"),
    NEURAL_PULSE(5, "Neural Wave"),
    FLOATING_DRIFT(6, "Zero-G Drift")
}

/**
 * Shared procedural motion descriptor executed on the GPU shader for any built-in
 * or AI-generated 3D object. Driven by natural language or saved scene presets.
 */
data class MotionProfile(
    val motionType: MotionType = MotionType.BREATHE,
    val frequency: Float = 1.0f,
    val amplitude: Float = 1.0f,
    val turbulence: Float = 0.35f,
    val axisBiasX: Float = 0f,
    val axisBiasY: Float = 1f,
    val axisBiasZ: Float = 0f,
    val paletteHint: PaletteTheme = PaletteTheme.NEURO_CYBER
) {
    companion object {
        fun defaultForShapeName(name: String): MotionProfile {
            val lower = name.lowercase()
            return when {
                "butterfly" in lower || "bird" in lower || "angel" in lower || "eagle" in lower || "wing" in lower || "dragon" in lower || "bat" in lower ->
                    MotionProfile(MotionType.WING_FLAP, frequency = 1.35f, amplitude = 1.15f, turbulence = 0.25f)
                "heart" in lower ->
                    MotionProfile(MotionType.HEARTBEAT, frequency = 1.15f, amplitude = 1.1f, turbulence = 0.2f, paletteHint = PaletteTheme.CRIMSON_ROSE)
                "galaxy" in lower || "spiral" in lower || "planet" in lower || "saturn" in lower || "solar" in lower || "dna" in lower || "atom" in lower ->
                    MotionProfile(MotionType.ORBITAL_SPIN, frequency = 1.0f, amplitude = 1.0f, turbulence = 0.3f)
                "tree" in lower || "flower" in lower || "flame" in lower || "fire" in lower || "ocean" in lower || "wave" in lower || "jellyfish" in lower ->
                    MotionProfile(MotionType.SWAY_WAVE, frequency = 1.05f, amplitude = 1.0f, turbulence = 0.45f)
                "brain" in lower ->
                    MotionProfile(MotionType.NEURAL_PULSE, frequency = 1.0f, amplitude = 1.0f, turbulence = 0.35f)
                else -> MotionProfile(MotionType.BREATHE, frequency = 1.0f, amplitude = 1.0f, turbulence = 0.35f)
            }
        }
    }
}

enum class PaletteTheme(
    val id: String,
    val displayName: String,
    val primaryRgb: Triple<Float, Float, Float>,
    val secondaryRgb: Triple<Float, Float, Float>,
    val accentRgb: Triple<Float, Float, Float>
) {
    NEURO_CYBER(
        "neuro_cyber",
        "Cyber Cyan & Violet",
        Triple(0.0f, 0.94f, 1.0f),
        Triple(0.16f, 0.48f, 1.0f),
        Triple(0.62f, 0.30f, 0.96f)
    ),
    SOLAR_GOLD(
        "solar_gold",
        "Solar Gold & Amber",
        Triple(1.0f, 0.84f, 0.26f),
        Triple(1.0f, 0.48f, 0.14f),
        Triple(1.0f, 0.96f, 0.78f)
    ),
    CRIMSON_ROSE(
        "crimson_rose",
        "Crimson & Magenta",
        Triple(1.0f, 0.24f, 0.46f),
        Triple(0.84f, 0.16f, 0.72f),
        Triple(1.0f, 0.72f, 0.82f)
    ),
    EMERALD_BIO(
        "emerald_bio",
        "Bioluminescent Emerald",
        Triple(0.14f, 0.96f, 0.68f),
        Triple(0.0f, 0.78f, 0.88f),
        Triple(0.76f, 1.0f, 0.86f)
    ),
    ARCTIC_ICE(
        "arctic_ice",
        "Arctic Sapphire",
        Triple(0.58f, 0.88f, 1.0f),
        Triple(0.24f, 0.56f, 1.0f),
        Triple(0.95f, 0.98f, 1.0f)
    ),
    PERSIAN_TURQUOISE(
        "persian_turquoise",
        "Persian Turquoise & Lapis",
        Triple(0.08f, 0.88f, 0.84f),
        Triple(0.12f, 0.32f, 0.88f),
        Triple(0.96f, 0.78f, 0.32f)
    );

    companion object {
        fun fromNameOrNull(query: String?): PaletteTheme? {
            if (query.isNullOrBlank()) return null
            val q = query.lowercase()
            return when {
                "gold" in q || "amber" in q || "sun" in q || "fire" in q || "yellow" in q -> SOLAR_GOLD
                "red" in q || "crimson" in q || "rose" in q || "pink" in q || "magenta" in q -> CRIMSON_ROSE
                "green" in q || "emerald" in q || "mint" in q || "forest" in q || "bio" in q -> EMERALD_BIO
                "ice" in q || "white" in q || "silver" in q || "arctic" in q -> ARCTIC_ICE
                "turquoise" in q || "lapis" in q || "persian" in q || "teal" in q -> PERSIAN_TURQUOISE
                "cyan" in q || "blue" in q || "violet" in q || "purple" in q || "cyber" in q -> NEURO_CYBER
                else -> entries.firstOrNull { it.id.equals(q, ignoreCase = true) }
            }
        }
    }
}
