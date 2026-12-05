package com.example

import com.example.audio.AudioAnalyzer
import com.example.particle.MorphingController
import com.example.particle.ParticleSystem
import com.example.shapes.BrainShapeGenerator
import com.example.shapes.DnaHelixGenerator
import com.example.shapes.GalaxyGenerator
import com.example.shapes.HumanFaceGenerator
import com.example.shapes.ShapeGenerator
import com.example.shapes.ShapeType
import com.example.shapes.SphereGenerator
import com.example.shapes.SpiralGenerator
import com.example.shapes.TorusGenerator
import com.example.voice.VoiceAction
import com.example.voice.VoiceCommandParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class NeuroSphereEngineTest {

    @Test
    fun `all 3d procedural shapes produce bounded non-flat point clouds`() {
        val generators: List<ShapeGenerator> = listOf(
            BrainShapeGenerator(),
            SphereGenerator(),
            TorusGenerator(),
            DnaHelixGenerator(),
            HumanFaceGenerator(),
            SpiralGenerator(),
            GalaxyGenerator()
        )
        generators.forEach { gen ->
            val cloud = gen.generate(3000)
            assertEquals(3000, cloud.pointCount)
            var minX = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE
            var minY = Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
            var minZ = Float.MAX_VALUE; var maxZ = -Float.MAX_VALUE
            for (i in 0 until cloud.pointCount) {
                val x = cloud.positions[i * 3]
                val y = cloud.positions[i * 3 + 1]
                val z = cloud.positions[i * 3 + 2]
                assertFalse(x.isNaN() || y.isNaN() || z.isNaN())
                minX = minOf(minX, x); maxX = maxOf(maxX, x)
                minY = minOf(minY, y); maxY = maxOf(maxY, y)
                minZ = minOf(minZ, z); maxZ = maxOf(maxZ, z)
            }
            assertTrue("X span too small for ${gen::class.simpleName}", (maxX - minX) > 0.8f)
            assertTrue("Y span too small for ${gen::class.simpleName}", (maxY - minY) > 0.4f)
            assertTrue("Z span too small for ${gen::class.simpleName}", (maxZ - minZ) > 0.4f)
        }
    }

    @Test
    fun `particle system reuses particle pool and steps spring attraction and repulsion`() {
        val system = ParticleSystem(maxCapacity = 2000)
        val firstParticleRef = system.particles[0]
        system.setActiveCount(1600)

        val brain = BrainShapeGenerator().generate(1600)
        system.applyTargetPointCloud(
            targets = brain.positions,
            colors = brain.colors,
            sizes = brain.sizes,
            brightnesses = brain.brightnesses,
            targetCount = brain.pointCount,
            currentMorphProgress = 1f,
            buildConnections = true,
            maxConnections = 600
        )
        assertTrue(system.activeConnectionCount > 0)

        val sphere = SphereGenerator().generate(900) // smaller count tests graceful wrapping
        system.applyTargetPointCloud(
            targets = sphere.positions,
            colors = sphere.colors,
            sizes = sphere.sizes,
            brightnesses = sphere.brightnesses,
            targetCount = sphere.pointCount,
            currentMorphProgress = 0.5f,
            buildConnections = true,
            maxConnections = 600
        )

        // Pool objects are reused without reallocation
        assertSame(firstParticleRef, system.particles[0])

        // Spring attraction moves particle toward target
        val p = system.particles[0]
        p.x = 2.5f; p.y = 2.5f; p.z = 2.5f
        p.targetX = 0f; p.targetY = 0f; p.targetZ = 0f
        p.vx = 0f; p.vy = 0f; p.vz = 0f
        val startDist = p.x * p.x + p.y * p.y + p.z * p.z
        repeat(10) { system.stepSpringPhysics(0.016f) }
        val endDist = p.x * p.x + p.y * p.y + p.z * p.z
        assertTrue("Expected spring attraction closer to target", endDist < startDist)

        // Localized repulsion pushes nearby particle outward
        p.x = 0.1f; p.y = 0f; p.z = 0f
        p.targetX = 0.1f; p.targetY = 0f; p.targetZ = 0f
        p.vx = 0f; p.vy = 0f; p.vz = 0f
        system.stepSpringPhysics(
            dt = 0.016f,
            repelX = 0f, repelY = 0f, repelZ = 0f,
            repelStrength = 40f,
            repelRadius = 1.0f
        )
        assertTrue("Expected repulsion velocity +X", p.vx > 0f)
    }

    @Test
    fun `morphing controller converges morph progress and decays dispersion`() {
        val controller = MorphingController()
        controller.beginMorph()
        assertEquals(0f, controller.morphProgress, 0.001f)
        repeat(120) { controller.update(0.016f, 1.0f) }
        assertTrue(controller.morphProgress > 0.98f)

        controller.triggerDispersion(1.2f)
        assertTrue(controller.dispersionEnergy > 1.0f)
        repeat(240) { controller.update(0.016f, 1.0f) }
        assertTrue(controller.dispersionEnergy < 0.05f)
    }

    @Test
    fun `audio analyzer separates low mid and high frequency sine waves`() {
        val analyzer = AudioAnalyzer()
        val sampleRate = 44100
        val lowPcm = generateSinePcm(110f, sampleRate, AudioAnalyzer.FFT_SIZE)
        val highPcm = generateSinePcm(4200f, sampleRate, AudioAnalyzer.FFT_SIZE)

        val lowState = analyzer.analyzePcmWindow(lowPcm, lowPcm.size, sampleRate)
        val highState = analyzer.analyzePcmWindow(highPcm, highPcm.size, sampleRate)

        assertTrue("Low energy should dominate 110Hz tone", lowState.lowEnergy > lowState.highEnergy * 3f)
        assertTrue("High energy should dominate 4200Hz tone", highState.highEnergy > highState.lowEnergy * 3f)
        assertTrue(lowState.amplitude > 0.2f)
    }

    @Test
    fun `voice command parser handles all expected natural commands`() {
        assertEquals(VoiceAction.MorphShape(ShapeType.BRAIN), VoiceCommandParser.parse("Show brain"))
        assertEquals(VoiceAction.MorphShape(ShapeType.SPHERE), VoiceCommandParser.parse("Show sphere"))
        assertEquals(VoiceAction.MorphShape(ShapeType.DNA_HELIX), VoiceCommandParser.parse("Create DNA"))
        assertEquals(VoiceAction.MorphShape(ShapeType.SPIRAL), VoiceCommandParser.parse("Create a spiral"))
        assertEquals(VoiceAction.MorphShape(ShapeType.TEXT_3D, "Cosmos"), VoiceCommandParser.parse("Show text Cosmos"))
        assertEquals(VoiceAction.Disperse, VoiceCommandParser.parse("Disperse particles"))
        assertEquals(VoiceAction.ResetBrain, VoiceCommandParser.parse("Return to brain"))
    }

    private fun generateSinePcm(freqHz: Float, sampleRate: Int, count: Int): ShortArray {
        return ShortArray(count) { i ->
            val v = sin(2.0 * PI * freqHz * i / sampleRate) * 18000.0
            v.toInt().toShort()
        }
    }
}
