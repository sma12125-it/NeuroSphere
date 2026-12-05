package com.example.particle

import com.example.render.ParticleRenderer
import com.example.shapes.ShapeCloud
import com.example.shapes.ShapeType

/**
 * Coordinates the reusable ParticleSystem pool, MorphingController, MotionProfile, and GPU ParticleRenderer.
 * Never destroys or recreates the particle pool when morphing between shapes.
 */
class ParticleEngine(
    onTelemetryUpdate: (fps: Int, activeParticles: Int) -> Unit
) {
    val particleSystem = ParticleSystem()
    val morphingController = MorphingController()
    val performanceMonitor = PerformanceMonitor()
    val renderer = ParticleRenderer(
        particleSystem = particleSystem,
        morphingController = morphingController,
        performanceMonitor = performanceMonitor,
        onTelemetryUpdate = onTelemetryUpdate
    )

    var currentShape: ShapeType = ShapeType.BRAIN
        private set

    var activeCloud: ShapeCloud? = null
        private set

    private var maxConnections: Int = QualityPreset.BALANCED.maxConnectionLines
    private var connectionDensity: Float = 1.0f
    private var connectionDistance: Float = 0.22f
    private var linesEnabled: Boolean = true

    fun applyShape(
        cloud: ShapeCloud,
        shapeType: ShapeType,
        animateMorph: Boolean = true,
        motionProfile: MotionProfile? = null,
        paletteOverride: PaletteTheme? = null
    ) {
        currentShape = shapeType
        activeCloud = cloud
        if (motionProfile != null) {
            renderer.motionProfile = motionProfile
        }
        val effectiveConnLimit = (maxConnections * connectionDensity).toInt()
        particleSystem.applyTargetPointCloud(
            targets = cloud.positions,
            colors = cloud.colors,
            sizes = cloud.sizes,
            brightnesses = cloud.brightnesses,
            targetCount = cloud.pointCount,
            currentMorphProgress = if (animateMorph) morphingController.morphProgress else 1f,
            buildConnections = linesEnabled,
            maxConnections = effectiveConnLimit,
            connectionMaxDist = connectionDistance,
            paletteOverride = paletteOverride
        )
        if (animateMorph) {
            morphingController.beginMorph()
        }
        renderer.markBuffersDirty(includeConnections = true)
    }

    fun applyPalette(palette: PaletteTheme) {
        particleSystem.recolorActivePalette(palette, morphingController.morphProgress)
        morphingController.beginMorph()
        renderer.markBuffersDirty(includeConnections = false)
    }

    fun updateMotionProfile(profile: MotionProfile) {
        renderer.motionProfile = profile
    }

    fun disperse(strength: Float = 1.0f) {
        morphingController.triggerDispersion(strength)
    }

    fun updateSettings(
        qualityPreset: QualityPreset,
        densityFraction: Float,
        particleSize: Float,
        animationSpeed: Float,
        glowIntensity: Float,
        connectionLines: Boolean,
        connectionDensityScale: Float,
        connectionDist: Float,
        connectionBrightness: Float,
        connectionAnimated: Boolean,
        autoRotation: Boolean,
        interactionSensitivity: Float,
        audioSensitivity: Float,
        adaptiveFps: Boolean,
        backgroundTheme: Int
    ) {
        val desiredCount = (qualityPreset.baseParticles * densityFraction.coerceIn(0.4f, 1.15f))
            .toInt()
            .coerceIn(8000, ParticleSystem.MAX_PARTICLES)

        val prevCount = particleSystem.activeParticleCount
        val prevLines = linesEnabled
        val prevMaxConn = maxConnections
        val prevConnDensity = connectionDensity
        val prevConnDist = connectionDistance

        linesEnabled = connectionLines
        maxConnections = qualityPreset.maxConnectionLines
        connectionDensity = connectionDensityScale.coerceIn(0.2f, 1.5f)
        connectionDistance = connectionDist.coerceIn(0.12f, 0.42f)

        renderer.targetParticleCount = desiredCount
        renderer.particleSizeScale = particleSize * qualityPreset.pointSizeScale
        renderer.animationSpeed = animationSpeed
        renderer.glowIntensity = glowIntensity
        renderer.connectionLinesEnabled = connectionLines
        renderer.connectionBrightness = connectionBrightness
        renderer.connectionAnimationEnabled = connectionAnimated
        renderer.autoRotationEnabled = autoRotation
        renderer.interactionSensitivity = interactionSensitivity
        renderer.audioSensitivity = audioSensitivity
        renderer.adaptiveFpsEnabled = adaptiveFps
        renderer.backgroundThemeIndex = backgroundTheme

        particleSystem.setActiveCount(desiredCount)

        if (desiredCount != prevCount ||
            connectionLines != prevLines ||
            maxConnections != prevMaxConn ||
            connectionDensity != prevConnDensity ||
            connectionDistance != prevConnDist
        ) {
            if (connectionLines) {
                particleSystem.rebuildSynapticConnections(
                    maxConnections = (maxConnections * connectionDensity).toInt(),
                    maxDistance = connectionDistance
                )
            }
            renderer.markBuffersDirty(includeConnections = true)
        }
    }
}
