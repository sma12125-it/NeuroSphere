package com.example.particle

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * High-density Structure-of-Arrays (SoA) particle pool & spatial neighbor builder.
 * Supports up to 180,000+ GPU-streamed particles without per-particle heap object overhead,
 * while preserving lazy `particles` compatibility for deterministic physics tests.
 */
class ParticleSystem(
    val maxCapacity: Int = MAX_PARTICLES
) {
    companion object {
        const val MAX_PARTICLES = 180_000
        const val MAX_CONNECTION_INDICES = 60_000 // up to 30,000 lines * 2 vertices
        // Packed vertex stride:
        // prevPos(3) + nextPos(3) + prevColor(3) + nextColor(3) + props(4: size, brightness, opacity, seed) = 16 floats
        const val FLOATS_PER_VERTEX = 16
    }

    // Primitive SoA storage eliminates 180k heap objects and GC pauses
    private val posX = FloatArray(maxCapacity)
    private val posY = FloatArray(maxCapacity)
    private val posZ = FloatArray(maxCapacity)
    private val targX = FloatArray(maxCapacity)
    private val targY = FloatArray(maxCapacity)
    private val targZ = FloatArray(maxCapacity)
    private val velX = FloatArray(maxCapacity)
    private val velY = FloatArray(maxCapacity)
    private val velZ = FloatArray(maxCapacity)
    private val colR = FloatArray(maxCapacity)
    private val colG = FloatArray(maxCapacity)
    private val colB = FloatArray(maxCapacity)
    private val pSize = FloatArray(maxCapacity)
    private val pBright = FloatArray(maxCapacity)
    private val pOpacity = FloatArray(maxCapacity)
    private val pSeed = FloatArray(maxCapacity) { index -> (index * 0.61803398875f) % 1.0f }

    private val particlesLazy = lazy(LazyThreadSafetyMode.NONE) {
        Array(maxCapacity) { i ->
            Particle(
                x = posX[i], y = posY[i], z = posZ[i],
                targetX = targX[i], targetY = targY[i], targetZ = targZ[i],
                vx = velX[i], vy = velY[i], vz = velZ[i],
                size = pSize[i], r = colR[i], g = colG[i], b = colB[i],
                opacity = pOpacity[i], brightness = pBright[i], behaviorSeed = pSeed[i]
            )
        }
    }
    val particles: Array<Particle> by particlesLazy

    // Packed buffer passed to OpenGL VBO only on shape morph or density changes
    val packedVertexData = FloatArray(maxCapacity * FLOATS_PER_VERTEX)

    // 32-bit IntArray neighbor index pairs for GL_LINES (supports > 65,535 particles safely!)
    val connectionIndices = IntArray(MAX_CONNECTION_INDICES)
    var activeConnectionCount: Int = 0
        private set

    var activeParticleCount: Int = minOf(4_000, maxCapacity)
        private set

    var preparedParticleCount: Int = activeParticleCount
        private set

    private val stateLock = Any()
    private var initializedCount: Int = 0

    private val spatialHead = IntArray(SPATIAL_GRID_BUCKETS)
    private val spatialNext = IntArray(maxCapacity)

    init {
        ensureInitializedRange(0, activeParticleCount)
        initializedCount = activeParticleCount
        packVerticesRange(0, activeParticleCount)
    }

    private fun ensureInitializedRange(from: Int, toExclusive: Int) {
        if (from >= toExclusive) return
        val rng = Random(1337L + from)
        for (i in from until toExclusive) {
            val u = rng.nextFloat() * 2f - 1f
            val theta = rng.nextFloat() * (2f * PI.toFloat())
            val r = 1.6f * sqrt(1f - u * u)
            posX[i] = r * cos(theta)
            posY[i] = u * 1.6f
            posZ[i] = r * sin(theta)
            targX[i] = posX[i]
            targY[i] = posY[i]
            targZ[i] = posZ[i]
            colR[i] = 0f
            colG[i] = 0.94f
            colB[i] = 1.0f
            pSize[i] = 0.7f + rng.nextFloat() * 0.9f
            pBright[i] = 0.65f + rng.nextFloat() * 0.55f
            pOpacity[i] = 0.75f + rng.nextFloat() * 0.25f
        }
    }

    fun setActiveCount(count: Int) = synchronized(stateLock) {
        val nextCount = count.coerceIn(500.coerceAtMost(maxCapacity), maxCapacity)
        if (nextCount > initializedCount) {
            ensureInitializedRange(initializedCount, nextCount)
            if (preparedParticleCount > 0) {
                for (i in initializedCount until nextCount) {
                    val src = i % preparedParticleCount
                    posX[i] = posX[src]; posY[i] = posY[src]; posZ[i] = posZ[src]
                    targX[i] = targX[src]; targY[i] = targY[src]; targZ[i] = targZ[src]
                    colR[i] = colR[src]; colG[i] = colG[src]; colB[i] = colB[src]
                    pSize[i] = pSize[src]; pBright[i] = pBright[src]
                }
            }
            packVerticesRange(initializedCount, nextCount)
            initializedCount = nextCount
        }
        activeParticleCount = nextCount
        if (activeParticleCount > preparedParticleCount) {
            preparedParticleCount = activeParticleCount
        }
    }

    /**
     * Updates target positions & colors across the existing reusable particle pool
     * without allocating new Particle objects.
     */
    fun applyTargetPointCloud(
        targets: FloatArray,
        colors: FloatArray,
        sizes: FloatArray?,
        brightnesses: FloatArray?,
        targetCount: Int,
        currentMorphProgress: Float,
        buildConnections: Boolean,
        maxConnections: Int,
        connectionMaxDist: Float = 0.22f,
        paletteOverride: PaletteTheme? = null
    ) = synchronized(stateLock) {
        if (targetCount <= 0) return@synchronized

        val eased = smoothStep(currentMorphProgress.coerceIn(0f, 1f))
        val poolCount = maxOf(activeParticleCount, targetCount).coerceAtMost(maxCapacity)
        if (poolCount > initializedCount) {
            ensureInitializedRange(initializedCount, poolCount)
            initializedCount = poolCount
        }

        for (i in 0 until poolCount) {
            val nx = posX[i] + (targX[i] - posX[i]) * eased
            val ny = posY[i] + (targY[i] - posY[i]) * eased
            val nz = posZ[i] + (targZ[i] - posZ[i]) * eased
            posX[i] = nx
            posY[i] = ny
            posZ[i] = nz

            val srcIdx = i % targetCount
            val tBase = srcIdx * 3

            val wrapLayer = i / targetCount
            val jitter = if (wrapLayer == 0) 0f else (0.011f * wrapLayer).coerceAtMost(0.055f)
            val angle = pSeed[i] * 6.2831855f
            val tx = targets[tBase] + cos(angle) * jitter
            val ty = targets[tBase + 1] + sin(angle) * jitter
            val tz = targets[tBase + 2] + cos(angle * 1.7f) * jitter
            targX[i] = tx
            targY[i] = ty
            targZ[i] = tz

            val vOffset = i * FLOATS_PER_VERTEX
            val prevR = lerp(packedVertexData[vOffset + 6], packedVertexData[vOffset + 9], eased)
            val prevG = lerp(packedVertexData[vOffset + 7], packedVertexData[vOffset + 10], eased)
            val prevB = lerp(packedVertexData[vOffset + 8], packedVertexData[vOffset + 11], eased)

            if (paletteOverride != null) {
                val mixT = pSeed[i]
                val (pr, pg, pb) = paletteOverride.primaryRgb
                val (sr, sg, sb) = paletteOverride.secondaryRgb
                val (ar, ag, ab) = paletteOverride.accentRgb
                if (mixT < 0.6f) {
                    val f = mixT / 0.6f
                    colR[i] = lerp(pr, sr, f)
                    colG[i] = lerp(pg, sg, f)
                    colB[i] = lerp(pb, sb, f)
                } else {
                    val f = (mixT - 0.6f) / 0.4f
                    colR[i] = lerp(sr, ar, f)
                    colG[i] = lerp(sg, ag, f)
                    colB[i] = lerp(sb, ab, f)
                }
            } else {
                colR[i] = colors[tBase]
                colG[i] = colors[tBase + 1]
                colB[i] = colors[tBase + 2]
            }

            if (sizes != null && srcIdx < sizes.size) {
                pSize[i] = sizes[srcIdx]
            }
            if (brightnesses != null && srcIdx < brightnesses.size) {
                pBright[i] = brightnesses[srcIdx]
            }

            packedVertexData[vOffset] = nx
            packedVertexData[vOffset + 1] = ny
            packedVertexData[vOffset + 2] = nz
            packedVertexData[vOffset + 3] = tx
            packedVertexData[vOffset + 4] = ty
            packedVertexData[vOffset + 5] = tz
            packedVertexData[vOffset + 6] = prevR
            packedVertexData[vOffset + 7] = prevG
            packedVertexData[vOffset + 8] = prevB
            packedVertexData[vOffset + 9] = colR[i]
            packedVertexData[vOffset + 10] = colG[i]
            packedVertexData[vOffset + 11] = colB[i]
            packedVertexData[vOffset + 12] = pSize[i]
            packedVertexData[vOffset + 13] = pBright[i]
            packedVertexData[vOffset + 14] = pOpacity[i]
            packedVertexData[vOffset + 15] = pSeed[i]
        }

        preparedParticleCount = poolCount

        if (particlesLazy.isInitialized()) {
            val arr = particlesLazy.value
            for (i in 0 until poolCount) {
                val p = arr[i]
                p.x = posX[i]; p.y = posY[i]; p.z = posZ[i]
                p.targetX = targX[i]; p.targetY = targY[i]; p.targetZ = targZ[i]
                p.r = colR[i]; p.g = colG[i]; p.b = colB[i]
                p.size = pSize[i]; p.brightness = pBright[i]
            }
        }

        if (buildConnections) {
            rebuildSynapticConnections(maxConnections, connectionMaxDist)
        } else {
            activeConnectionCount = 0
        }
    }

    fun recolorActivePalette(palette: PaletteTheme, morphProgress: Float) = synchronized(stateLock) {
        val eased = smoothStep(morphProgress.coerceIn(0f, 1f))
        val (pr, pg, pb) = palette.primaryRgb
        val (sr, sg, sb) = palette.secondaryRgb
        val (ar, ag, ab) = palette.accentRgb
        val limit = maxOf(activeParticleCount, preparedParticleCount).coerceAtMost(maxCapacity)

        for (i in 0 until limit) {
            val vOffset = i * FLOATS_PER_VERTEX
            val prevR = lerp(packedVertexData[vOffset + 6], packedVertexData[vOffset + 9], eased)
            val prevG = lerp(packedVertexData[vOffset + 7], packedVertexData[vOffset + 10], eased)
            val prevB = lerp(packedVertexData[vOffset + 8], packedVertexData[vOffset + 11], eased)

            val mixT = pSeed[i]
            val nr: Float; val ng: Float; val nb: Float
            if (mixT < 0.6f) {
                val f = mixT / 0.6f
                nr = lerp(pr, sr, f); ng = lerp(pg, sg, f); nb = lerp(pb, sb, f)
            } else {
                val f = (mixT - 0.6f) / 0.4f
                nr = lerp(sr, ar, f); ng = lerp(sg, ag, f); nb = lerp(sb, ab, f)
            }
            colR[i] = nr; colG[i] = ng; colB[i] = nb
            packedVertexData[vOffset + 6] = prevR
            packedVertexData[vOffset + 7] = prevG
            packedVertexData[vOffset + 8] = prevB
            packedVertexData[vOffset + 9] = nr
            packedVertexData[vOffset + 10] = ng
            packedVertexData[vOffset + 11] = nb
        }
    }

    /**
     * CPU-side spring step helper (used for physics state queries & deterministic tests).
     */
    fun stepSpringPhysics(
        dt: Float,
        stiffness: Float = 14f,
        damping: Float = 5.2f,
        repelX: Float = 0f,
        repelY: Float = 0f,
        repelZ: Float = 0f,
        repelStrength: Float = 0f,
        repelRadius: Float = 0.65f
    ) {
        val clampedDt = dt.coerceIn(0.001f, 0.05f)
        val hasObjects = particlesLazy.isInitialized()
        val arr = if (hasObjects) particlesLazy.value else null

        for (i in 0 until activeParticleCount) {
            var x = if (arr != null) arr[i].x else posX[i]
            var y = if (arr != null) arr[i].y else posY[i]
            var z = if (arr != null) arr[i].z else posZ[i]
            val tx = if (arr != null) arr[i].targetX else targX[i]
            val ty = if (arr != null) arr[i].targetY else targY[i]
            val tz = if (arr != null) arr[i].targetZ else targZ[i]
            var vx = if (arr != null) arr[i].vx else velX[i]
            var vy = if (arr != null) arr[i].vy else velY[i]
            var vz = if (arr != null) arr[i].vz else velZ[i]

            var ax = (tx - x) * stiffness - vx * damping
            var ay = (ty - y) * stiffness - vy * damping
            var az = (tz - z) * stiffness - vz * damping

            if (repelStrength != 0f) {
                val dx = x - repelX
                val dy = y - repelY
                val dz = z - repelZ
                val distSq = dx * dx + dy * dy + dz * dz + 0.0001f
                if (distSq < repelRadius * repelRadius) {
                    val dist = sqrt(distSq)
                    val falloff = 1f - (dist / repelRadius)
                    val force = repelStrength * falloff * falloff / dist
                    ax += dx * force
                    ay += dy * force
                    az += dz * force
                }
            }

            vx += ax * clampedDt
            vy += ay * clampedDt
            vz += az * clampedDt
            x += vx * clampedDt
            y += vy * clampedDt
            z += vz * clampedDt

            posX[i] = x; posY[i] = y; posZ[i] = z
            velX[i] = vx; velY[i] = vy; velZ[i] = vz
            if (arr != null) {
                arr[i].x = x; arr[i].y = y; arr[i].z = z
                arr[i].vx = vx; arr[i].vy = vy; arr[i].vz = vz
            }
        }
    }

    /**
     * Builds an O(N) spatially hashed local synaptic network supporting configurable
     * max distance and density without global spiderweb clutter.
     */
    fun rebuildSynapticConnections(
        maxConnections: Int,
        maxDistance: Float = 0.22f
    ) = synchronized(stateLock) {
        val cappedMax = maxConnections.coerceIn(0, MAX_CONNECTION_INDICES / 2)
        if (cappedMax <= 0) {
            activeConnectionCount = 0
            return@synchronized
        }
        spatialHead.fill(-1)
        val count = activeParticleCount.coerceAtMost(maxCapacity)
        val clampedDist = maxDistance.coerceIn(0.10f, 0.45f)
        val cellSize = clampedDist * 1.15f
        val maxDistSq = clampedDist * clampedDist
        val minDistSq = 0.028f * 0.028f

        // Subsample spatial hash insertions when particle count is massive (100k+) so rebuild stays < 4ms
        val stride = when {
            count > 90_000 -> 4
            count > 35_000 -> 2
            else -> 1
        }

        var idx = 0
        while (idx < count) {
            val cx = ((targX[idx] + 4f) / cellSize).toInt()
            val cy = ((targY[idx] + 4f) / cellSize).toInt()
            val cz = ((targZ[idx] + 4f) / cellSize).toInt()
            val bucket = hashCell(cx, cy, cz)
            spatialNext[idx] = spatialHead[bucket]
            spatialHead[bucket] = idx
            idx += stride
        }

        var lineCount = 0
        var i = 0
        while (i < count && lineCount < cappedMax) {
            val cx = ((targX[i] + 4f) / cellSize).toInt()
            val cy = ((targY[i] + 4f) / cellSize).toInt()
            val cz = ((targZ[i] + 4f) / cellSize).toInt()
            val bucket = hashCell(cx, cy, cz)

            var linksForNode = 0
            var candidate = spatialHead[bucket]
            var checks = 0
            while (candidate != -1 && linksForNode < 2 && checks < 12 && lineCount < cappedMax) {
                if (candidate > i) {
                    val dx = targX[i] - targX[candidate]
                    val dy = targY[i] - targY[candidate]
                    val dz = targZ[i] - targZ[candidate]
                    val d2 = dx * dx + dy * dy + dz * dz
                    if (d2 in minDistSq..maxDistSq) {
                        val outIdx = lineCount * 2
                        connectionIndices[outIdx] = i
                        connectionIndices[outIdx + 1] = candidate
                        lineCount++
                        linksForNode++
                    }
                }
                candidate = spatialNext[candidate]
                checks++
            }
            i += stride
        }
        activeConnectionCount = lineCount
    }

    private fun packVerticesRange(start: Int, limit: Int) {
        for (i in start until limit) {
            val vOffset = i * FLOATS_PER_VERTEX
            packedVertexData[vOffset] = posX[i]
            packedVertexData[vOffset + 1] = posY[i]
            packedVertexData[vOffset + 2] = posZ[i]
            packedVertexData[vOffset + 3] = targX[i]
            packedVertexData[vOffset + 4] = targY[i]
            packedVertexData[vOffset + 5] = targZ[i]
            packedVertexData[vOffset + 6] = colR[i]
            packedVertexData[vOffset + 7] = colG[i]
            packedVertexData[vOffset + 8] = colB[i]
            packedVertexData[vOffset + 9] = colR[i]
            packedVertexData[vOffset + 10] = colG[i]
            packedVertexData[vOffset + 11] = colB[i]
            packedVertexData[vOffset + 12] = pSize[i]
            packedVertexData[vOffset + 13] = pBright[i]
            packedVertexData[vOffset + 14] = pOpacity[i]
            packedVertexData[vOffset + 15] = pSeed[i]
        }
    }

    private fun hashCell(cx: Int, cy: Int, cz: Int): Int {
        val h = (cx * 73856093) xor (cy * 19349663) xor (cz * 83492791)
        return (h and 0x7FFFFFFF) % SPATIAL_GRID_BUCKETS
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    private fun smoothStep(t: Float): Float = t * t * (3f - 2f * t)
}

private const val SPATIAL_GRID_BUCKETS = 8192
