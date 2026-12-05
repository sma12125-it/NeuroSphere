package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.shapes.ShapeType
import com.example.shapes.TextPointCloudGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read app name from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("NeuroSphere", appName)
    }

    @Test
    fun `text point cloud generator creates centered volumetric cloud for latin and rtl`() {
        val latinCloud = TextPointCloudGenerator("NEURO").generate(2400)
        assertEquals(2400, latinCloud.pointCount)
        var minZ = Float.MAX_VALUE
        var maxZ = -Float.MAX_VALUE
        var sumX = 0f
        for (i in 0 until latinCloud.pointCount) {
            val x = latinCloud.positions[i * 3]
            val z = latinCloud.positions[i * 3 + 2]
            assertFalse(x.isNaN())
            assertFalse(z.isNaN())
            sumX += x
            if (z < minZ) minZ = z
            if (z > maxZ) maxZ = z
        }
        assertTrue("Expected 3D extrusion depth", (maxZ - minZ) > 0.1f)
        assertTrue("Expected centered X average", kotlin.math.abs(sumX / latinCloud.pointCount) < 0.25f)

        assertTrue(TextPointCloudGenerator.isRightToLeft("نور"))
        assertFalse(TextPointCloudGenerator.isRightToLeft("NEURO"))
        val rtlCloud = TextPointCloudGenerator("نور").generate(1200)
        assertEquals(1200, rtlCloud.pointCount)
    }

    @Test
    fun `all shape types have valid string resources`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        ShapeType.entries.forEach { shape ->
            val title = context.getString(shape.titleResId)
            val desc = context.getString(shape.descResId)
            assertTrue(title.isNotBlank())
            assertTrue(desc.isNotBlank())
        }
    }
}
