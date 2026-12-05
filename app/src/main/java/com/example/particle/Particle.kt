package com.example.particle

/**
 * Represents the core simulation properties of an individual particle in 3D space.
 * The GPU vertex buffer mirrors these attributes in flat packed arrays for zero-allocation rendering.
 */
data class Particle(
    var x: Float = 0f,
    var y: Float = 0f,
    var z: Float = 0f,
    var targetX: Float = 0f,
    var targetY: Float = 0f,
    var targetZ: Float = 0f,
    var vx: Float = 0f,
    var vy: Float = 0f,
    var vz: Float = 0f,
    var size: Float = 1.0f,
    var r: Float = 0f,
    var g: Float = 0.94f,
    var b: Float = 1.0f,
    var opacity: Float = 1.0f,
    var brightness: Float = 1.0f,
    var behaviorSeed: Float = 0f
)

enum class TouchMode(val id: Int) {
    REPEL(0),
    ATTRACT(1),
    VORTEX(2),
    ORBIT(3)
}

enum class QualityPreset(
    val baseParticles: Int,
    val maxConnectionLines: Int,
    val pointSizeScale: Float
) {
    LOW(baseParticles = 16_000, maxConnectionLines = 3_000, pointSizeScale = 1.12f),
    BALANCED(baseParticles = 45_000, maxConnectionLines = 8_000, pointSizeScale = 0.88f),
    HIGH(baseParticles = 96_000, maxConnectionLines = 16_000, pointSizeScale = 0.72f),
    ULTRA(baseParticles = 160_000, maxConnectionLines = 28_000, pointSizeScale = 0.62f)
}

data class AudioSpectrumState(
    val isActive: Boolean = false,
    val amplitude: Float = 0f,
    val volumeIntensity: Float = 0f,
    val lowEnergy: Float = 0f,
    val midEnergy: Float = 0f,
    val highEnergy: Float = 0f
)
