package com.example.render

import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import com.example.avatar.LivingAvatarSignal
import com.example.particle.AudioSpectrumState
import com.example.particle.MorphingController
import com.example.particle.MotionProfile
import com.example.particle.ParticleSystem
import com.example.particle.PerformanceMonitor
import com.example.particle.TouchMode
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.IntBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * OpenGL ES 3.0+ real-time GPU renderer for NeuroSphere.
 * Supports up to 180k particles via packed FloatBuffer VBO + 32-bit IntBuffer EBO,
 * Living AI Avatar Neural Speech Waves, and Procedural MotionProfile uniforms.
 * Designed for zero heap allocations inside onDrawFrame().
 */
class ParticleRenderer(
    private val particleSystem: ParticleSystem,
    private val morphingController: MorphingController,
    private val performanceMonitor: PerformanceMonitor,
    private val onTelemetryUpdate: (fps: Int, activeParticles: Int) -> Unit
) : GLSurfaceView.Renderer {

    private val modelMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val projMatrix = FloatArray(16)
    private val mvMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)
    private val invMvpMatrix = FloatArray(16)
    private val nearWorldVec = FloatArray(4)
    private val farWorldVec = FloatArray(4)
    private val ndcVec = FloatArray(4)

    // Pre-allocated direct native buffers
    private val vertexFloatBuffer: FloatBuffer = ByteBuffer
        .allocateDirect(ParticleSystem.MAX_PARTICLES * ParticleSystem.FLOATS_PER_VERTEX * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()

    private val lineIndexBuffer: IntBuffer = ByteBuffer
        .allocateDirect(ParticleSystem.MAX_CONNECTION_INDICES * 4)
        .order(ByteOrder.nativeOrder())
        .asIntBuffer()

    private val bgQuadBuffer: FloatBuffer = ByteBuffer
        .allocateDirect(8 * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply {
            put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
            position(0)
        }

    private val rippleQuadBuffer: FloatBuffer = ByteBuffer
        .allocateDirect(8 * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply {
            put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
            position(0)
        }

    @Volatile var glVersionInfo: String = "OpenGL ES 3.0"
        private set
    @Volatile var supportsEs31Compute: Boolean = false
        private set

    // GL handles
    private var particleProgram = 0
    private var lineProgram = 0
    private var bgProgram = 0
    private var rippleProgram = 0

    private var particleVboId = 0
    private var particleVaoId = 0
    private var lineEboId = 0
    private var bgVboId = 0
    private var bgVaoId = 0
    private var rippleVboId = 0
    private var rippleVaoId = 0

    // Cached uniform locations - Particle
    private var pMvpLoc = -1
    private var pMvLoc = -1
    private var pTimeLoc = -1
    private var pAnimSpeedLoc = -1
    private var pMorphLoc = -1
    private var pDispEnergyLoc = -1
    private var pDispTimeLoc = -1
    private var pSizeScaleLoc = -1
    private var pPixelRatioLoc = -1
    private var pGlowLoc = -1
    private var pAudioLowLoc = -1
    private var pAudioMidLoc = -1
    private var pAudioHighLoc = -1
    private var pAudioSensLoc = -1
    private var pTouchPosLoc = -1
    private var pTouchActiveLoc = -1
    private var pTouchModeLoc = -1
    private var pTouchStrengthLoc = -1
    private var pImpulsePosLoc = -1
    private var pImpulseAgeLoc = -1
    private var pImpulseStrengthLoc = -1
    private var pAvatarStateLoc = -1
    private var pSpeechEnergyLoc = -1
    private var pSpeechLowLoc = -1
    private var pSpeechMidLoc = -1
    private var pSpeechHighLoc = -1
    private var pSpeechPhaseLoc = -1
    private var pNeuralWaveLoc = -1
    private var pVisemeLoc = -1
    private var pMotionTypeLoc = -1
    private var pMotionFreqLoc = -1
    private var pMotionAmpLoc = -1
    private var pMotionTurbLoc = -1
    private var pMotionAxisLoc = -1

    // Cached uniform locations - Lines
    private var lMvpLoc = -1
    private var lMvLoc = -1
    private var lTimeLoc = -1
    private var lAnimSpeedLoc = -1
    private var lMorphLoc = -1
    private var lDispEnergyLoc = -1
    private var lDispTimeLoc = -1
    private var lAudioLowLoc = -1
    private var lAudioMidLoc = -1
    private var lAudioHighLoc = -1
    private var lAudioSensLoc = -1
    private var lTouchPosLoc = -1
    private var lTouchActiveLoc = -1
    private var lTouchModeLoc = -1
    private var lTouchStrengthLoc = -1
    private var lImpulsePosLoc = -1
    private var lImpulseAgeLoc = -1
    private var lImpulseStrengthLoc = -1
    private var lAvatarStateLoc = -1
    private var lSpeechEnergyLoc = -1
    private var lSpeechLowLoc = -1
    private var lSpeechMidLoc = -1
    private var lSpeechHighLoc = -1
    private var lSpeechPhaseLoc = -1
    private var lNeuralWaveLoc = -1
    private var lVisemeLoc = -1
    private var lMotionTypeLoc = -1
    private var lMotionFreqLoc = -1
    private var lMotionAmpLoc = -1
    private var lMotionTurbLoc = -1
    private var lMotionAxisLoc = -1
    private var lConnBrightLoc = -1
    private var lConnAnimLoc = -1

    private var bgTimeLoc = -1
    private var bgAudioLowLoc = -1
    private var bgThemeLoc = -1

    private var rMvpLoc = -1
    private var rCenterLoc = -1
    private var rRightLoc = -1
    private var rUpLoc = -1
    private var rScaleLoc = -1
    private var rAlphaLoc = -1
    private var rColorLoc = -1

    @Volatile var viewportWidth = 1080
        private set
    @Volatile var viewportHeight = 1920
        private set
    private var pixelRatio = 2.5f
    private var lastFrameNanos = 0L
    private var elapsedSeconds = 0f

    @Volatile var cameraYaw = 0f
    @Volatile var cameraPitch = 0.12f
    @Volatile var cameraDistance = 4.6f
    @Volatile var yawVelocity = 0f
    @Volatile var pitchVelocity = 0f

    // Configurable visual parameters
    @Volatile var particleSizeScale = 1.0f
    @Volatile var animationSpeed = 1.0f
    @Volatile var glowIntensity = 1.0f
    @Volatile var connectionLinesEnabled = true
    @Volatile var connectionBrightness = 1.0f
    @Volatile var connectionAnimationEnabled = true
    @Volatile var autoRotationEnabled = true
    @Volatile var interactionSensitivity = 1.0f
    @Volatile var audioSensitivity = 1.0f
    @Volatile var adaptiveFpsEnabled = true
    @Volatile var targetParticleCount = 45_000
    @Volatile var backgroundThemeIndex = 0

    // Living Avatar state
    @Volatile private var avatarStateCode = 0
    @Volatile private var speechEnergy = 0f
    @Volatile private var speechLow = 0f
    @Volatile private var speechMid = 0f
    @Volatile private var speechHigh = 0f
    @Volatile private var speechWavePhase = 0f
    @Volatile private var neuralWaveEnabled = 1f
    @Volatile private var visemeOpen = 0f

    // Shared procedural MotionProfile
    @Volatile var motionProfile: MotionProfile = MotionProfile()

    // Touch / interaction state
    @Volatile private var touchActive = false
    @Volatile private var touchTargetStrength = 0f
    @Volatile private var touchSmoothStrength = 0f
    @Volatile private var touchMode = TouchMode.REPEL
    @Volatile private var touchModelX = 0f
    @Volatile private var touchModelY = 0f
    @Volatile private var touchModelZ = 0f

    @Volatile private var impulsePosX = 0f
    @Volatile private var impulsePosY = 0f
    @Volatile private var impulsePosZ = 0f
    @Volatile private var impulseAge = 10f
    @Volatile private var impulseStrength = 0f

    @Volatile private var audioLow = 0f
    @Volatile private var audioMid = 0f
    @Volatile private var audioHigh = 0f

    private val uploadLock = Any()
    @Volatile private var pendingVertexUpload = true
    @Volatile private var pendingConnectionUpload = true
    @Volatile private var lastTelemetryPushNanos = 0L
    private var warmupFrameCount = 0

    fun markBuffersDirty(includeConnections: Boolean = true) {
        synchronized(uploadLock) {
            pendingVertexUpload = true
            if (includeConnections) {
                pendingConnectionUpload = true
            }
        }
    }

    fun updateAudioSpectrum(state: AudioSpectrumState) {
        if (state.isActive) {
            audioLow = state.lowEnergy
            audioMid = state.midEnergy
            audioHigh = state.highEnergy
        } else {
            audioLow *= 0.85f
            audioMid *= 0.85f
            audioHigh *= 0.85f
        }
    }

    fun updateAvatarSignal(signal: LivingAvatarSignal) {
        avatarStateCode = signal.state.shaderCode
        speechEnergy = signal.speechEnergy
        speechLow = signal.speechLow
        speechMid = signal.speechMid
        speechHigh = signal.speechHigh
        speechWavePhase = signal.wavePhase
        neuralWaveEnabled = if (signal.neuralWaveEnabled) 1f else 0f
        visemeOpen = signal.visemeOpen
    }

    fun setTouchState(
        active: Boolean,
        screenX: Float,
        screenY: Float,
        mode: TouchMode
    ) {
        touchMode = mode
        touchActive = active
        if (active) {
            mapScreenToModelSpace(screenX, screenY)
            touchTargetStrength = 1.0f
        } else {
            touchTargetStrength = 0f
        }
    }

    fun triggerTapImpulse(screenX: Float, screenY: Float, strength: Float = 1.0f) {
        mapScreenToModelSpace(screenX, screenY)
        impulsePosX = touchModelX
        impulsePosY = touchModelY
        impulsePosZ = touchModelZ
        impulseAge = 0f
        impulseStrength = strength * interactionSensitivity
    }

    fun addOrbitRotation(deltaYaw: Float, deltaPitch: Float) {
        cameraYaw += deltaYaw
        cameraPitch = (cameraPitch + deltaPitch).coerceIn(-1.25f, 1.25f)
        yawVelocity = deltaYaw * 18f
        pitchVelocity = deltaPitch * 18f
    }

    fun adjustZoom(scaleFactor: Float) {
        if (scaleFactor > 0.01f) {
            cameraDistance = (cameraDistance / scaleFactor).coerceIn(2.0f, 10.5f)
        }
    }

    fun resetCamera() {
        cameraYaw = 0f
        cameraPitch = 0.12f
        cameraDistance = 4.6f
        yawVelocity = 0f
        pitchVelocity = 0f
    }

    private fun mapScreenToModelSpace(screenX: Float, screenY: Float) {
        val w = viewportWidth.coerceAtLeast(1).toFloat()
        val h = viewportHeight.coerceAtLeast(1).toFloat()
        val ndcX = (2f * screenX / w) - 1f
        val ndcY = 1f - (2f * screenY / h)

        if (!Matrix.invertM(invMvpMatrix, 0, mvpMatrix, 0)) return

        ndcVec[0] = ndcX
        ndcVec[1] = ndcY
        ndcVec[2] = -1f
        ndcVec[3] = 1f
        Matrix.multiplyMV(nearWorldVec, 0, invMvpMatrix, 0, ndcVec, 0)
        if (nearWorldVec[3] != 0f) {
            nearWorldVec[0] /= nearWorldVec[3]
            nearWorldVec[1] /= nearWorldVec[3]
            nearWorldVec[2] /= nearWorldVec[3]
        }

        ndcVec[2] = 1f
        Matrix.multiplyMV(farWorldVec, 0, invMvpMatrix, 0, ndcVec, 0)
        if (farWorldVec[3] != 0f) {
            farWorldVec[0] /= farWorldVec[3]
            farWorldVec[1] /= farWorldVec[3]
            farWorldVec[2] /= farWorldVec[3]
        }

        val dx = farWorldVec[0] - nearWorldVec[0]
        val dy = farWorldVec[1] - nearWorldVec[1]
        val dz = farWorldVec[2] - nearWorldVec[2]

        val lenSq = dx * dx + dy * dy + dz * dz + 1e-6f
        val t = -(nearWorldVec[0] * dx + nearWorldVec[1] * dy + nearWorldVec[2] * dz) / lenSq
        touchModelX = (nearWorldVec[0] + dx * t).coerceIn(-2.5f, 2.5f)
        touchModelY = (nearWorldVec[1] + dy * t).coerceIn(-2.5f, 2.5f)
        touchModelZ = (nearWorldVec[2] + dz * t).coerceIn(-2.5f, 2.5f)
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        val ver = GLES30.glGetString(GLES30.GL_VERSION).orEmpty()
        glVersionInfo = ver.ifBlank { "OpenGL ES 3.0" }
        supportsEs31Compute = ver.contains("3.1") || ver.contains("3.2")

        GLES30.glClearColor(0.015f, 0.025f, 0.055f, 1.0f)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glEnable(GLES30.GL_BLEND)

        particleProgram = ShaderPrograms.compileProgram(
            ShaderPrograms.PARTICLE_VERTEX_SHADER,
            ShaderPrograms.PARTICLE_FRAGMENT_SHADER
        )
        lineProgram = ShaderPrograms.compileProgram(
            ShaderPrograms.LINE_VERTEX_SHADER,
            ShaderPrograms.LINE_FRAGMENT_SHADER
        )
        bgProgram = ShaderPrograms.compileProgram(
            ShaderPrograms.BG_VERTEX_SHADER,
            ShaderPrograms.BG_FRAGMENT_SHADER
        )
        rippleProgram = ShaderPrograms.compileProgram(
            ShaderPrograms.RIPPLE_VERTEX_SHADER,
            ShaderPrograms.RIPPLE_FRAGMENT_SHADER
        )

        cacheUniformLocations()
        setupBuffers()
        lastFrameNanos = System.nanoTime()
        markBuffersDirty(true)
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewportWidth = width.coerceAtLeast(1)
        viewportHeight = height.coerceAtLeast(1)
        GLES30.glViewport(0, 0, viewportWidth, viewportHeight)

        val minDim = minOf(viewportWidth, viewportHeight).toFloat()
        pixelRatio = (minDim / 420f).coerceIn(1.2f, 3.8f)

        val aspect = viewportWidth.toFloat() / viewportHeight.toFloat()
        Matrix.perspectiveM(projMatrix, 0, 44f, aspect, 0.2f, 32f)
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        val deltaNanos = (now - lastFrameNanos).coerceIn(1_000_000L, 50_000_000L)
        lastFrameNanos = now
        val dt = deltaNanos / 1_000_000_000f
        elapsedSeconds += dt

        morphingController.update(dt, animationSpeed)

        if (impulseAge < 3.0f) {
            impulseAge += dt
        }
        val targetTouch = if (touchActive) touchTargetStrength else 0f
        touchSmoothStrength += (targetTouch - touchSmoothStrength) * (dt * 12f).coerceAtMost(1f)

        if (!touchActive) {
            cameraYaw += yawVelocity * dt
            cameraPitch = (cameraPitch + pitchVelocity * dt).coerceIn(-1.25f, 1.25f)
            yawVelocity *= 0.92f
            pitchVelocity *= 0.92f
            if (autoRotationEnabled) {
                cameraYaw += dt * 0.24f * animationSpeed
            }
        }

        if (warmupFrameCount == 0) {
            warmupFrameCount = 1
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
            drawBackground()
            return
        }

        uploadPendingGpuBuffers()

        val floatY = if (autoRotationEnabled) sin(elapsedSeconds * 1.15f) * 0.08f else 0f
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, 0f, floatY, 0f)
        Matrix.rotateM(modelMatrix, 0, cameraPitch * (180f / PI.toFloat()), 1f, 0f, 0f)
        Matrix.rotateM(modelMatrix, 0, cameraYaw * (180f / PI.toFloat()), 0f, 1f, 0f)

        Matrix.setLookAtM(
            viewMatrix, 0,
            0f, 0f, cameraDistance,
            0f, 0f, 0f,
            0f, 1f, 0f
        )
        Matrix.multiplyMM(mvMatrix, 0, viewMatrix, 0, modelMatrix, 0)
        Matrix.multiplyMM(mvpMatrix, 0, projMatrix, 0, mvMatrix, 0)

        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)

        drawBackground()

        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE)
        if (connectionLinesEnabled && particleSystem.activeConnectionCount > 0) {
            drawSynapticLines()
        }

        drawParticles()
        drawTouchRipple()

        performanceMonitor.recordFrame(
            deltaNanos = deltaNanos,
            adaptiveEnabled = adaptiveFpsEnabled,
            targetParticleCount = targetParticleCount,
            currentActiveCount = particleSystem.activeParticleCount
        ) { adaptedCount ->
            particleSystem.setActiveCount(adaptedCount)
        }

        if (now - lastTelemetryPushNanos > 350_000_000L) {
            lastTelemetryPushNanos = now
            onTelemetryUpdate(performanceMonitor.currentFps, particleSystem.activeParticleCount)
        }
    }

    private fun uploadPendingGpuBuffers() {
        var doVerts = false
        var doLines = false
        synchronized(uploadLock) {
            doVerts = pendingVertexUpload
            doLines = pendingConnectionUpload
            pendingVertexUpload = false
            pendingConnectionUpload = false
        }

        if (doVerts) {
            val uploadFloatCount = particleSystem.preparedParticleCount.coerceAtMost(ParticleSystem.MAX_PARTICLES) *
                ParticleSystem.FLOATS_PER_VERTEX
            vertexFloatBuffer.clear()
            vertexFloatBuffer.put(particleSystem.packedVertexData, 0, uploadFloatCount)
            vertexFloatBuffer.position(0)
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, particleVboId)
            GLES30.glBufferSubData(
                GLES30.GL_ARRAY_BUFFER,
                0,
                uploadFloatCount * 4,
                vertexFloatBuffer
            )
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        }

        if (doLines && particleSystem.activeConnectionCount > 0) {
            val intCount = (particleSystem.activeConnectionCount * 2)
                .coerceAtMost(ParticleSystem.MAX_CONNECTION_INDICES)
            lineIndexBuffer.clear()
            lineIndexBuffer.put(particleSystem.connectionIndices, 0, intCount)
            lineIndexBuffer.position(0)
            GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, lineEboId)
            GLES30.glBufferSubData(
                GLES30.GL_ELEMENT_ARRAY_BUFFER,
                0,
                intCount * 4,
                lineIndexBuffer
            )
            GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0)
        }
    }

    private fun drawBackground() {
        if (bgProgram == 0) return
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glUseProgram(bgProgram)
        GLES30.glUniform1f(bgTimeLoc, elapsedSeconds)
        GLES30.glUniform1f(bgAudioLowLoc, (audioLow * audioSensitivity) + speechEnergy * 0.5f)
        GLES30.glUniform1i(bgThemeLoc, backgroundThemeIndex)
        GLES30.glBindVertexArray(bgVaoId)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glBindVertexArray(0)
    }

    private fun drawSynapticLines() {
        if (lineProgram == 0) return
        val mp = motionProfile
        GLES30.glUseProgram(lineProgram)
        GLES30.glUniformMatrix4fv(lMvpLoc, 1, false, mvpMatrix, 0)
        GLES30.glUniformMatrix4fv(lMvLoc, 1, false, mvMatrix, 0)
        GLES30.glUniform1f(lTimeLoc, elapsedSeconds)
        GLES30.glUniform1f(lAnimSpeedLoc, animationSpeed)
        GLES30.glUniform1f(lMorphLoc, morphingController.morphProgress)
        GLES30.glUniform1f(lDispEnergyLoc, morphingController.dispersionEnergy)
        GLES30.glUniform1f(lDispTimeLoc, morphingController.dispersionTime)
        GLES30.glUniform1f(lAudioLowLoc, audioLow)
        GLES30.glUniform1f(lAudioMidLoc, audioMid)
        GLES30.glUniform1f(lAudioHighLoc, audioHigh)
        GLES30.glUniform1f(lAudioSensLoc, audioSensitivity)
        GLES30.glUniform3f(lTouchPosLoc, touchModelX, touchModelY, touchModelZ)
        GLES30.glUniform1f(lTouchActiveLoc, touchSmoothStrength)
        GLES30.glUniform1i(lTouchModeLoc, touchMode.id)
        GLES30.glUniform1f(lTouchStrengthLoc, interactionSensitivity)
        GLES30.glUniform3f(lImpulsePosLoc, impulsePosX, impulsePosY, impulsePosZ)
        GLES30.glUniform1f(lImpulseAgeLoc, impulseAge)
        GLES30.glUniform1f(lImpulseStrengthLoc, impulseStrength)

        GLES30.glUniform1i(lAvatarStateLoc, avatarStateCode)
        GLES30.glUniform1f(lSpeechEnergyLoc, speechEnergy)
        GLES30.glUniform1f(lSpeechLowLoc, speechLow)
        GLES30.glUniform1f(lSpeechMidLoc, speechMid)
        GLES30.glUniform1f(lSpeechHighLoc, speechHigh)
        GLES30.glUniform1f(lSpeechPhaseLoc, speechWavePhase)
        GLES30.glUniform1f(lNeuralWaveLoc, neuralWaveEnabled)
        GLES30.glUniform1f(lVisemeLoc, visemeOpen)

        GLES30.glUniform1i(lMotionTypeLoc, mp.motionType.shaderCode)
        GLES30.glUniform1f(lMotionFreqLoc, mp.frequency)
        GLES30.glUniform1f(lMotionAmpLoc, mp.amplitude)
        GLES30.glUniform1f(lMotionTurbLoc, mp.turbulence)
        GLES30.glUniform3f(lMotionAxisLoc, mp.axisBiasX, mp.axisBiasY, mp.axisBiasZ)

        GLES30.glUniform1f(lConnBrightLoc, connectionBrightness)
        GLES30.glUniform1f(lConnAnimLoc, if (connectionAnimationEnabled) 1f else 0f)

        GLES30.glBindVertexArray(particleVaoId)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, lineEboId)
        GLES30.glDrawElements(
            GLES30.GL_LINES,
            particleSystem.activeConnectionCount * 2,
            GLES30.GL_UNSIGNED_INT,
            0
        )
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0)
        GLES30.glBindVertexArray(0)
    }

    private fun drawParticles() {
        if (particleProgram == 0) return
        val mp = motionProfile
        GLES30.glUseProgram(particleProgram)
        GLES30.glUniformMatrix4fv(pMvpLoc, 1, false, mvpMatrix, 0)
        GLES30.glUniformMatrix4fv(pMvLoc, 1, false, mvMatrix, 0)
        GLES30.glUniform1f(pTimeLoc, elapsedSeconds)
        GLES30.glUniform1f(pAnimSpeedLoc, animationSpeed)
        GLES30.glUniform1f(pMorphLoc, morphingController.morphProgress)
        GLES30.glUniform1f(pDispEnergyLoc, morphingController.dispersionEnergy)
        GLES30.glUniform1f(pDispTimeLoc, morphingController.dispersionTime)
        GLES30.glUniform1f(pSizeScaleLoc, particleSizeScale)
        GLES30.glUniform1f(pPixelRatioLoc, pixelRatio)
        GLES30.glUniform1f(pGlowLoc, glowIntensity)
        GLES30.glUniform1f(pAudioLowLoc, audioLow)
        GLES30.glUniform1f(pAudioMidLoc, audioMid)
        GLES30.glUniform1f(pAudioHighLoc, audioHigh)
        GLES30.glUniform1f(pAudioSensLoc, audioSensitivity)
        GLES30.glUniform3f(pTouchPosLoc, touchModelX, touchModelY, touchModelZ)
        GLES30.glUniform1f(pTouchActiveLoc, touchSmoothStrength)
        GLES30.glUniform1i(pTouchModeLoc, touchMode.id)
        GLES30.glUniform1f(pTouchStrengthLoc, interactionSensitivity)
        GLES30.glUniform3f(pImpulsePosLoc, impulsePosX, impulsePosY, impulsePosZ)
        GLES30.glUniform1f(pImpulseAgeLoc, impulseAge)
        GLES30.glUniform1f(pImpulseStrengthLoc, impulseStrength)

        GLES30.glUniform1i(pAvatarStateLoc, avatarStateCode)
        GLES30.glUniform1f(pSpeechEnergyLoc, speechEnergy)
        GLES30.glUniform1f(pSpeechLowLoc, speechLow)
        GLES30.glUniform1f(pSpeechMidLoc, speechMid)
        GLES30.glUniform1f(pSpeechHighLoc, speechHigh)
        GLES30.glUniform1f(pSpeechPhaseLoc, speechWavePhase)
        GLES30.glUniform1f(pNeuralWaveLoc, neuralWaveEnabled)
        GLES30.glUniform1f(pVisemeLoc, visemeOpen)

        GLES30.glUniform1i(pMotionTypeLoc, mp.motionType.shaderCode)
        GLES30.glUniform1f(pMotionFreqLoc, mp.frequency)
        GLES30.glUniform1f(pMotionAmpLoc, mp.amplitude)
        GLES30.glUniform1f(pMotionTurbLoc, mp.turbulence)
        GLES30.glUniform3f(pMotionAxisLoc, mp.axisBiasX, mp.axisBiasY, mp.axisBiasZ)

        GLES30.glBindVertexArray(particleVaoId)
        GLES30.glDrawArrays(GLES30.GL_POINTS, 0, particleSystem.activeParticleCount)
        GLES30.glBindVertexArray(0)
    }

    private fun drawTouchRipple() {
        if (rippleProgram == 0) return
        val showHold = touchSmoothStrength > 0.02f && touchMode != TouchMode.ORBIT
        val showImpulse = impulseAge < 0.85f && impulseStrength > 0.02f
        if (!showHold && !showImpulse) return

        GLES30.glUseProgram(rippleProgram)
        GLES30.glUniformMatrix4fv(rMvpLoc, 1, false, mvpMatrix, 0)
        GLES30.glUniform3f(rRightLoc, mvMatrix[0], mvMatrix[4], mvMatrix[8])
        GLES30.glUniform3f(rUpLoc, mvMatrix[1], mvMatrix[5], mvMatrix[9])
        GLES30.glBindVertexArray(rippleVaoId)

        if (showHold) {
            GLES30.glUniform3f(rCenterLoc, touchModelX, touchModelY, touchModelZ)
            val pulseScale = 0.42f + 0.06f * sin(elapsedSeconds * 8f)
            GLES30.glUniform1f(rScaleLoc, pulseScale)
            GLES30.glUniform1f(rAlphaLoc, touchSmoothStrength * 0.52f)
            when (touchMode) {
                TouchMode.ATTRACT -> GLES30.glUniform3f(rColorLoc, 0.62f, 0.30f, 0.96f)
                TouchMode.VORTEX -> GLES30.glUniform3f(rColorLoc, 0.16f, 0.48f, 1.0f)
                else -> GLES30.glUniform3f(rColorLoc, 0.0f, 0.94f, 1.0f)
            }
            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        }

        if (showImpulse) {
            val t = (impulseAge / 0.85f).coerceIn(0f, 1f)
            GLES30.glUniform3f(rCenterLoc, impulsePosX, impulsePosY, impulsePosZ)
            GLES30.glUniform1f(rScaleLoc, 0.18f + t * 1.1f)
            GLES30.glUniform1f(rAlphaLoc, (1f - t) * (1f - t) * 0.72f)
            GLES30.glUniform3f(rColorLoc, 0.0f, 0.94f, 1.0f)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        }

        GLES30.glBindVertexArray(0)
    }

    private fun setupBuffers() {
        val vaos = IntArray(3)
        val vbos = IntArray(4)
        GLES30.glGenVertexArrays(3, vaos, 0)
        GLES30.glGenBuffers(4, vbos, 0)

        particleVaoId = vaos[0]
        bgVaoId = vaos[1]
        rippleVaoId = vaos[2]

        particleVboId = vbos[0]
        lineEboId = vbos[1]
        bgVboId = vbos[2]
        rippleVboId = vbos[3]

        val strideBytes = ParticleSystem.FLOATS_PER_VERTEX * 4
        GLES30.glBindVertexArray(particleVaoId)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, particleVboId)
        GLES30.glBufferData(
            GLES30.GL_ARRAY_BUFFER,
            ParticleSystem.MAX_PARTICLES * strideBytes,
            null,
            GLES30.GL_DYNAMIC_DRAW
        )
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, strideBytes, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, strideBytes, 3 * 4)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 3, GLES30.GL_FLOAT, false, strideBytes, 6 * 4)
        GLES30.glEnableVertexAttribArray(3)
        GLES30.glVertexAttribPointer(3, 3, GLES30.GL_FLOAT, false, strideBytes, 9 * 4)
        GLES30.glEnableVertexAttribArray(4)
        GLES30.glVertexAttribPointer(4, 4, GLES30.GL_FLOAT, false, strideBytes, 12 * 4)

        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, lineEboId)
        GLES30.glBufferData(
            GLES30.GL_ELEMENT_ARRAY_BUFFER,
            ParticleSystem.MAX_CONNECTION_INDICES * 4,
            null,
            GLES30.GL_DYNAMIC_DRAW
        )
        GLES30.glBindVertexArray(0)

        GLES30.glBindVertexArray(bgVaoId)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, bgVboId)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, 8 * 4, bgQuadBuffer, GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 2 * 4, 0)
        GLES30.glBindVertexArray(0)

        GLES30.glBindVertexArray(rippleVaoId)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, rippleVboId)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, 8 * 4, rippleQuadBuffer, GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 2 * 4, 0)
        GLES30.glBindVertexArray(0)
    }

    private fun cacheUniformLocations() {
        pMvpLoc = GLES30.glGetUniformLocation(particleProgram, "uMvpMatrix")
        pMvLoc = GLES30.glGetUniformLocation(particleProgram, "uMvMatrix")
        pTimeLoc = GLES30.glGetUniformLocation(particleProgram, "uTime")
        pAnimSpeedLoc = GLES30.glGetUniformLocation(particleProgram, "uAnimSpeed")
        pMorphLoc = GLES30.glGetUniformLocation(particleProgram, "uMorphProgress")
        pDispEnergyLoc = GLES30.glGetUniformLocation(particleProgram, "uDispersionEnergy")
        pDispTimeLoc = GLES30.glGetUniformLocation(particleProgram, "uDispersionTime")
        pSizeScaleLoc = GLES30.glGetUniformLocation(particleProgram, "uParticleSizeScale")
        pPixelRatioLoc = GLES30.glGetUniformLocation(particleProgram, "uPixelRatio")
        pGlowLoc = GLES30.glGetUniformLocation(particleProgram, "uGlowIntensity")
        pAudioLowLoc = GLES30.glGetUniformLocation(particleProgram, "uAudioLow")
        pAudioMidLoc = GLES30.glGetUniformLocation(particleProgram, "uAudioMid")
        pAudioHighLoc = GLES30.glGetUniformLocation(particleProgram, "uAudioHigh")
        pAudioSensLoc = GLES30.glGetUniformLocation(particleProgram, "uAudioSens")
        pTouchPosLoc = GLES30.glGetUniformLocation(particleProgram, "uTouchPos")
        pTouchActiveLoc = GLES30.glGetUniformLocation(particleProgram, "uTouchActive")
        pTouchModeLoc = GLES30.glGetUniformLocation(particleProgram, "uTouchMode")
        pTouchStrengthLoc = GLES30.glGetUniformLocation(particleProgram, "uTouchStrength")
        pImpulsePosLoc = GLES30.glGetUniformLocation(particleProgram, "uImpulsePos")
        pImpulseAgeLoc = GLES30.glGetUniformLocation(particleProgram, "uImpulseAge")
        pImpulseStrengthLoc = GLES30.glGetUniformLocation(particleProgram, "uImpulseStrength")
        pAvatarStateLoc = GLES30.glGetUniformLocation(particleProgram, "uAvatarState")
        pSpeechEnergyLoc = GLES30.glGetUniformLocation(particleProgram, "uSpeechEnergy")
        pSpeechLowLoc = GLES30.glGetUniformLocation(particleProgram, "uSpeechLow")
        pSpeechMidLoc = GLES30.glGetUniformLocation(particleProgram, "uSpeechMid")
        pSpeechHighLoc = GLES30.glGetUniformLocation(particleProgram, "uSpeechHigh")
        pSpeechPhaseLoc = GLES30.glGetUniformLocation(particleProgram, "uSpeechWavePhase")
        pNeuralWaveLoc = GLES30.glGetUniformLocation(particleProgram, "uNeuralWaveEnabled")
        pVisemeLoc = GLES30.glGetUniformLocation(particleProgram, "uVisemeOpen")
        pMotionTypeLoc = GLES30.glGetUniformLocation(particleProgram, "uMotionType")
        pMotionFreqLoc = GLES30.glGetUniformLocation(particleProgram, "uMotionFreq")
        pMotionAmpLoc = GLES30.glGetUniformLocation(particleProgram, "uMotionAmp")
        pMotionTurbLoc = GLES30.glGetUniformLocation(particleProgram, "uMotionTurb")
        pMotionAxisLoc = GLES30.glGetUniformLocation(particleProgram, "uMotionAxis")

        lMvpLoc = GLES30.glGetUniformLocation(lineProgram, "uMvpMatrix")
        lMvLoc = GLES30.glGetUniformLocation(lineProgram, "uMvMatrix")
        lTimeLoc = GLES30.glGetUniformLocation(lineProgram, "uTime")
        lAnimSpeedLoc = GLES30.glGetUniformLocation(lineProgram, "uAnimSpeed")
        lMorphLoc = GLES30.glGetUniformLocation(lineProgram, "uMorphProgress")
        lDispEnergyLoc = GLES30.glGetUniformLocation(lineProgram, "uDispersionEnergy")
        lDispTimeLoc = GLES30.glGetUniformLocation(lineProgram, "uDispersionTime")
        lAudioLowLoc = GLES30.glGetUniformLocation(lineProgram, "uAudioLow")
        lAudioMidLoc = GLES30.glGetUniformLocation(lineProgram, "uAudioMid")
        lAudioHighLoc = GLES30.glGetUniformLocation(lineProgram, "uAudioHigh")
        lAudioSensLoc = GLES30.glGetUniformLocation(lineProgram, "uAudioSens")
        lTouchPosLoc = GLES30.glGetUniformLocation(lineProgram, "uTouchPos")
        lTouchActiveLoc = GLES30.glGetUniformLocation(lineProgram, "uTouchActive")
        lTouchModeLoc = GLES30.glGetUniformLocation(lineProgram, "uTouchMode")
        lTouchStrengthLoc = GLES30.glGetUniformLocation(lineProgram, "uTouchStrength")
        lImpulsePosLoc = GLES30.glGetUniformLocation(lineProgram, "uImpulsePos")
        lImpulseAgeLoc = GLES30.glGetUniformLocation(lineProgram, "uImpulseAge")
        lImpulseStrengthLoc = GLES30.glGetUniformLocation(lineProgram, "uImpulseStrength")
        lAvatarStateLoc = GLES30.glGetUniformLocation(lineProgram, "uAvatarState")
        lSpeechEnergyLoc = GLES30.glGetUniformLocation(lineProgram, "uSpeechEnergy")
        lSpeechLowLoc = GLES30.glGetUniformLocation(lineProgram, "uSpeechLow")
        lSpeechMidLoc = GLES30.glGetUniformLocation(lineProgram, "uSpeechMid")
        lSpeechHighLoc = GLES30.glGetUniformLocation(lineProgram, "uSpeechHigh")
        lSpeechPhaseLoc = GLES30.glGetUniformLocation(lineProgram, "uSpeechWavePhase")
        lNeuralWaveLoc = GLES30.glGetUniformLocation(lineProgram, "uNeuralWaveEnabled")
        lVisemeLoc = GLES30.glGetUniformLocation(lineProgram, "uVisemeOpen")
        lMotionTypeLoc = GLES30.glGetUniformLocation(lineProgram, "uMotionType")
        lMotionFreqLoc = GLES30.glGetUniformLocation(lineProgram, "uMotionFreq")
        lMotionAmpLoc = GLES30.glGetUniformLocation(lineProgram, "uMotionAmp")
        lMotionTurbLoc = GLES30.glGetUniformLocation(lineProgram, "uMotionTurb")
        lMotionAxisLoc = GLES30.glGetUniformLocation(lineProgram, "uMotionAxis")
        lConnBrightLoc = GLES30.glGetUniformLocation(lineProgram, "uConnectionBrightness")
        lConnAnimLoc = GLES30.glGetUniformLocation(lineProgram, "uConnectionAnimated")

        bgTimeLoc = GLES30.glGetUniformLocation(bgProgram, "uTime")
        bgAudioLowLoc = GLES30.glGetUniformLocation(bgProgram, "uAudioLow")
        bgThemeLoc = GLES30.glGetUniformLocation(bgProgram, "uBgTheme")

        rMvpLoc = GLES30.glGetUniformLocation(rippleProgram, "uMvpMatrix")
        rCenterLoc = GLES30.glGetUniformLocation(rippleProgram, "uRippleCenter")
        rRightLoc = GLES30.glGetUniformLocation(rippleProgram, "uCameraRight")
        rUpLoc = GLES30.glGetUniformLocation(rippleProgram, "uCameraUp")
        rScaleLoc = GLES30.glGetUniformLocation(rippleProgram, "uRippleScale")
        rAlphaLoc = GLES30.glGetUniformLocation(rippleProgram, "uRippleAlpha")
        rColorLoc = GLES30.glGetUniformLocation(rippleProgram, "uRippleColor")
    }
}
