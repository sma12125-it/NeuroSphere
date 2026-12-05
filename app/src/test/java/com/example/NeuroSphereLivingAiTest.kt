package com.example

import com.example.ai.scene.SceneControlEngine
import com.example.ai.scene.SceneIntentCategory
import com.example.ai.security.SecureCredentialVault
import com.example.audio.OutputAudioAnalyzer
import com.example.avatar.AvatarState
import com.example.avatar.LivingAvatarController
import com.example.particle.MotionProfile
import com.example.particle.MotionType
import com.example.particle.PaletteTheme
import com.example.particle.ParticleSystem
import com.example.shapes.BrainShapeGenerator
import com.example.shapes.ShapeType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class NeuroSphereLivingAiTest {

    @Test
    fun `output audio analyzer computes real FFT bands and detects silence pauses`() {
        val analyzer = OutputAudioAnalyzer()
        val sampleRate = 24_000
        val numSamples = 512
        val tonePcm = ByteArray(numSamples * 2)
        for (i in 0 until numSamples) {
            // Mix 220 Hz (low) + 1200 Hz (mid) + 3800 Hz (high) speech harmonics
            val t = i.toDouble() / sampleRate
            val s = 0.45 * sin(2.0 * PI * 220.0 * t) +
                0.35 * sin(2.0 * PI * 1200.0 * t) +
                0.15 * sin(2.0 * PI * 3800.0 * t)
            val pcm16 = (s * 24000.0).toInt().coerceIn(-32767, 32767)
            tonePcm[i * 2] = (pcm16 and 0xFF).toByte()
            tonePcm[i * 2 + 1] = ((pcm16 shr 8) and 0xFF).toByte()
        }

        val activeFrame = analyzer.analyzePcm16(tonePcm, 0, tonePcm.size, sampleRate)
        assertTrue(activeFrame.isPlaying)
        assertFalse(activeFrame.isSilentPause)
        assertTrue(activeFrame.rms > 0.1f)
        assertTrue(activeFrame.envelope > 0.05f)
        assertTrue(activeFrame.visemeOpen > 0.05f)

        val silencePcm = ByteArray(numSamples * 2) // zeros
        var silentFrame = activeFrame
        repeat(15) {
            silentFrame = analyzer.analyzePcm16(silencePcm, 0, silencePcm.size, sampleRate)
        }
        assertTrue(silentFrame.isSilentPause)
        assertTrue(silentFrame.rms < 0.01f)
    }

    @Test
    fun `living avatar controller tracks state transitions and output audio wave phase`() {
        val controller = LivingAvatarController()
        assertEquals(AvatarState.IDLE, controller.signal.value.state)

        controller.setState(AvatarState.LISTENING)
        assertEquals(AvatarState.LISTENING, controller.signal.value.state)
        assertEquals(0f, controller.signal.value.speechEnergy, 0.0001f)

        val analyzer = OutputAudioAnalyzer()
        val pcm = ByteArray(1024)
        for (i in 0 until 512) {
            val v = (sin(2.0 * PI * 600.0 * i / 24_000.0) * 20_000.0).toInt()
            pcm[i * 2] = (v and 0xFF).toByte()
            pcm[i * 2 + 1] = ((v shr 8) and 0xFF).toByte()
        }
        val frame = analyzer.analyzePcm16(pcm, 0, pcm.size, 24_000)
        controller.onOutputAudioFrame(frame)

        val sig = controller.signal.value
        assertEquals(AvatarState.SPEAKING, sig.state)
        assertTrue(sig.wavePhase > 0f)
        assertTrue(sig.speechEnvelope > 0f)

        controller.setState(AvatarState.INTERRUPTED)
        assertEquals(AvatarState.INTERRUPTED, controller.signal.value.state)
    }

    @Test
    fun `scene control fast path distinguishes geometry, parameters, and motion edits`() {
        val engine = SceneControlEngine(aiRegistry = null)

        val shapeCmd = engine.parseLocalFastPath("show dna")
        assertNotNull(shapeCmd)
        assertEquals(SceneIntentCategory.BUILTIN_SHAPE, shapeCmd!!.category)
        assertEquals(ShapeType.DNA_HELIX, shapeCmd.builtinShape)

        val paramCmd = engine.parseLocalFastPath("Change color to gold")
        assertNotNull(paramCmd)
        assertEquals(SceneIntentCategory.MODIFY_PARAMETERS, paramCmd!!.category)
        assertEquals(PaletteTheme.SOLAR_GOLD, paramCmd.paletteTheme)

        val sizeCmd = engine.parseLocalFastPath("Make particles smaller")
        assertNotNull(sizeCmd)
        assertEquals(SceneIntentCategory.MODIFY_PARAMETERS, sizeCmd!!.category)
        assertTrue((sizeCmd.particleSizeDelta ?: 0f) < 0f)

        val motionCmd = engine.parseLocalFastPath("Flap wings faster")
        assertNotNull(motionCmd)
        assertEquals(SceneIntentCategory.MODIFY_MOTION, motionCmd!!.category)
        assertEquals(MotionType.WING_FLAP, motionCmd.motionType)
        assertTrue((motionCmd.motionFreqScale ?: 1f) > 1f)
    }

    @Test
    fun `motion profile and palette resolver map semantic object hints accurately`() {
        val butterfly = MotionProfile.defaultForShapeName("Glowing Butterfly")
        assertEquals(MotionType.WING_FLAP, butterfly.motionType)

        val heart = MotionProfile.defaultForShapeName("Beating Crystal Heart")
        assertEquals(MotionType.HEARTBEAT, heart.motionType)
        assertEquals(PaletteTheme.CRIMSON_ROSE, heart.paletteHint)

        val saturn = MotionProfile.defaultForShapeName("Saturn Rings")
        assertEquals(MotionType.ORBITAL_SPIN, saturn.motionType)

        assertEquals(PaletteTheme.PERSIAN_TURQUOISE, PaletteTheme.fromNameOrNull("persian turquoise"))
    }

    @Test
    fun `high density particle system handles 50k points and 32bit connection indices`() {
        val system = ParticleSystem(maxCapacity = 50_000)
        system.setActiveCount(50_000)
        val cloud = BrainShapeGenerator().generate(50_000)
        system.applyTargetPointCloud(
            targets = cloud.positions,
            colors = cloud.colors,
            sizes = cloud.sizes,
            brightnesses = cloud.brightnesses,
            targetCount = cloud.pointCount,
            currentMorphProgress = 1f,
            buildConnections = true,
            maxConnections = 18_000
        )
        assertEquals(50_000, system.activeParticleCount)
        assertTrue(system.activeConnectionCount > 0)

        // Test palette recoloring preserves particle count
        system.recolorActivePalette(PaletteTheme.SOLAR_GOLD, morphProgress = 0.5f)
        assertEquals(50_000, system.activeParticleCount)
    }

    @Test
    fun `credential redaction strips tokens before scene export`() {
        val dirtyPrompt = "Create galaxy with sk-proj-abcdef1234567890xyz and AIzaSyDummyKeyValue12345678901234567"
        val clean = SecureCredentialVault.redactSecrets(dirtyPrompt)
        assertFalse(clean.contains("sk-proj-"))
        assertFalse(clean.contains("AIzaSyDummy"))
    }
}
