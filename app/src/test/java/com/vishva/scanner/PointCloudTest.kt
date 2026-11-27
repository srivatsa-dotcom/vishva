package com.vishva.scanner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class PointCloudTest {
    @Test
    fun keepsOnePointPerVoxel() {
        val c = PointCloud(voxel = 0.01f)
        assertTrue(c.add(0.001f, 0.001f, 0.001f, 0xFF0000))
        assertFalse(c.add(0.009f, 0.002f, 0.005f, 0x00FF00)) // same 1 cm cube
        assertTrue(c.add(-0.001f, 0.001f, 0.001f, 0x0000FF)) // neighbour cube across zero
        assertEquals(2, c.size)
    }

    @Test
    fun respectsMaxPoints() {
        val c = PointCloud(voxel = 0.01f, maxPoints = 2)
        repeat(5) { c.add(it.toFloat(), 0f, 0f, 0) }
        assertEquals(2, c.size)
    }

    @Test
    fun plyRoundTrip() {
        val c = PointCloud()
        repeat(10_000) { c.add(it * 0.01f, -it * 0.02f, 1.5f, 0x80FF01) } // > one write buffer, > initial array
        val bytes = ByteArrayOutputStream().also(c::writePly).toByteArray()
        val r = PointCloud.readPly(ByteArrayInputStream(bytes))
        assertEquals(c.size, r.size)
        assertEquals(c.size, PointCloud.readHeader(ByteArrayInputStream(bytes)))
        assertEquals(99.99f, r.xyz[3 * 9999], 1e-4f)
        assertEquals(-199.98f, r.xyz[3 * 9999 + 1], 1e-4f)
        assertEquals(0x80, r.rgb[0].toInt() and 0xFF)
        assertEquals(0x01, r.rgb[2].toInt() and 0xFF)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNonPly() {
        PointCloud.readPly(ByteArrayInputStream("hello\nworld\n".toByteArray()))
    }
}
