package com.example.particle

/**
 * Tracks rolling frame timing, thermal/frame-drop pressure, and performs adaptive
 * particle scaling when enabled so all device tiers stay smooth.
 */
class PerformanceMonitor {
    private var frameCount = 0
    private var accumulatedNanos = 0L
    private var lowFpsStreak = 0
    private var highFpsStreak = 0

    var currentFps: Int = 60
        private set

    var thermalThrottled: Boolean = false
        private set

    fun recordFrame(
        deltaNanos: Long,
        adaptiveEnabled: Boolean,
        targetParticleCount: Int,
        currentActiveCount: Int,
        onAdaptParticleCount: (Int) -> Unit
    ) {
        frameCount++
        accumulatedNanos += deltaNanos

        if (accumulatedNanos >= 500_000_000L) {
            val seconds = accumulatedNanos / 1_000_000_000.0
            currentFps = (frameCount / seconds).toInt().coerceIn(1, 120)
            frameCount = 0
            accumulatedNanos = 0L

            if (adaptiveEnabled) {
                if (currentFps < 38) {
                    lowFpsStreak++
                    highFpsStreak = 0
                    if (lowFpsStreak >= 2) {
                        thermalThrottled = true
                        val factor = if (currentFps < 24) 0.72f else 0.84f
                        val reduced = (currentActiveCount * factor).toInt().coerceAtLeast(8000)
                        if (reduced < currentActiveCount) {
                            onAdaptParticleCount(reduced)
                        }
                        lowFpsStreak = 0
                    }
                } else if (currentFps >= 54 && currentActiveCount < targetParticleCount) {
                    highFpsStreak++
                    lowFpsStreak = 0
                    if (highFpsStreak >= 4) {
                        thermalThrottled = false
                        val step = maxOf(1500, (targetParticleCount * 0.08f).toInt())
                        val increased = (currentActiveCount + step).coerceAtMost(targetParticleCount)
                        if (increased > currentActiveCount) {
                            onAdaptParticleCount(increased)
                        }
                        highFpsStreak = 0
                    }
                } else {
                    lowFpsStreak = 0
                    highFpsStreak = 0
                }
            } else {
                thermalThrottled = false
            }
        }
    }
}
