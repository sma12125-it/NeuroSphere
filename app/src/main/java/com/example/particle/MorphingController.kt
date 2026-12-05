package com.example.particle

import kotlin.math.exp

/**
 * Manages smooth spring-damped morph transitions and dispersion impulses
 * without abrupt snaps or per-frame allocations.
 */
class MorphingController {
    var morphProgress: Float = 1.0f
        private set

    var dispersionEnergy: Float = 0.0f
        private set

    var dispersionTime: Float = 0.0f
        private set

    private var morphVelocity: Float = 0.0f
    private var isMorphing: Boolean = false

    fun beginMorph() {
        morphProgress = 0.0f
        morphVelocity = 0.0f
        isMorphing = true
    }

    fun triggerDispersion(strength: Float = 1.0f) {
        dispersionEnergy = strength.coerceIn(0.2f, 1.8f)
        dispersionTime = 0f
    }

    fun update(dt: Float, speedMultiplier: Float) {
        val clampedDt = dt.coerceIn(0.001f, 0.05f)
        val scaledDt = clampedDt * speedMultiplier.coerceIn(0.35f, 2.5f)

        if (isMorphing) {
            // Critically damped spring toward 1.0 with slight energetic overshoot feel
            val stiffness = 6.8f
            val damping = 4.6f
            val force = (1.0f - morphProgress) * stiffness - morphVelocity * damping
            morphVelocity += force * scaledDt
            morphProgress += morphVelocity * scaledDt

            if (morphProgress >= 0.999f && kotlin.math.abs(morphVelocity) < 0.004f) {
                morphProgress = 1.0f
                morphVelocity = 0.0f
                isMorphing = false
            } else {
                morphProgress = morphProgress.coerceIn(0f, 1.04f)
            }
        }

        if (dispersionEnergy > 0.001f) {
            dispersionTime += scaledDt
            // Exponential decay back into target structure
            dispersionEnergy *= exp(-1.55f * scaledDt)
            if (dispersionEnergy < 0.002f) {
                dispersionEnergy = 0f
            }
        }
    }
}
