package com.vishva.scanner

import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.floor

/** Coloured points in world space (metres). [add] keeps at most one point per [voxel]-sized cube. */
class PointCloud(private val voxel: Float = 0.005f, val maxPoints: Int = 1_000_000) {
    private val occupied = HashSet<Long>()
    var xyz = FloatArray(3 * 4096); private set
    var rgb = ByteArray(3 * 4096); private set
    var size = 0; private set

    fun add(x: Float, y: Float, z: Float, rgbPacked: Int): Boolean {
        if (size >= maxPoints || !occupied.add(voxelKey(x, y, z))) return false
        append(x, y, z, rgbPacked shr 16 and 0xFF, rgbPacked shr 8 and 0xFF, rgbPacked and 0xFF)
        return true
    }

    private fun append(x: Float, y: Float, z: Float, r: Int, g: Int, b: Int) {
        if (3 * size == xyz.size) {
            xyz = xyz.copyOf(xyz.size * 2)
            rgb = rgb.copyOf(rgb.size * 2)
        }
        val i = 3 * size
        xyz[i] = x; xyz[i + 1] = y; xyz[i + 2] = z
        rgb[i] = r.toByte(); rgb[i + 1] = g.toByte(); rgb[i + 2] = b.toByte()
        size++
    }

    // 21 bits per axis: +-5 km of range at 5 mm voxels.
    private fun voxelKey(x: Float, y: Float, z: Float): Long {
        fun cell(v: Float) = floor(v / voxel).toLong() and 0x1FFFFF
        return (cell(x) shl 42) or (cell(y) shl 21) or cell(z)
    }

    /** Binary PLY, readable by MeshLab, CloudCompare, Blender. */
    fun writePly(out: OutputStream) {
        out.write(
            ("ply\nformat binary_little_endian 1.0\nelement vertex $size\n" +
                "property float x\nproperty float y\nproperty float z\n" +
                "property uchar red\nproperty uchar green\nproperty uchar blue\nend_header\n")
                .toByteArray(Charsets.US_ASCII)
        )
        val buf = ByteBuffer.allocate(15 * 4096).order(ByteOrder.LITTLE_ENDIAN)
        for (p in 0 until size) {
            if (buf.remaining() < 15) { out.write(buf.array(), 0, buf.position()); buf.clear() }
            val i = 3 * p
            buf.putFloat(xyz[i]).putFloat(xyz[i + 1]).putFloat(xyz[i + 2])
            buf.put(rgb[i]).put(rgb[i + 1]).put(rgb[i + 2])
        }
        out.write(buf.array(), 0, buf.position())
    }

    companion object {
        // shortcut: reads only the exact layout writePly produces; add a general PLY parser if users import other apps' files.
        fun readPly(input: InputStream): PointCloud {
            val ins = DataInputStream(BufferedInputStream(input))
            val count = readHeader(ins)
            val cloud = PointCloud(maxPoints = count)
            val rec = ByteArray(15)
            val bb = ByteBuffer.wrap(rec).order(ByteOrder.LITTLE_ENDIAN)
            repeat(count) {
                ins.readFully(rec)
                cloud.append(
                    bb.getFloat(0), bb.getFloat(4), bb.getFloat(8),
                    rec[12].toInt() and 0xFF, rec[13].toInt() and 0xFF, rec[14].toInt() and 0xFF
                )
            }
            return cloud
        }

        /** Reads the PLY header and returns the number of points; leaves [ins] at the first point. */
        fun readHeader(ins: InputStream): Int {
            require(readLine(ins) == "ply") { "Not a PLY file" }
            var count = -1
            while (true) {
                val line = readLine(ins)
                if (line.startsWith("element vertex ")) count = line.substringAfterLast(' ').toInt()
                if (line == "end_header") break
            }
            require(count >= 0) { "PLY file has no vertices" }
            return count
        }

        private fun readLine(ins: InputStream): String {
            val sb = StringBuilder()
            while (true) {
                val c = ins.read()
                require(c >= 0) { "Truncated PLY header" }
                if (c == '\n'.code) return sb.toString()
                require(sb.length < 256) { "Not a PLY file" }
                sb.append(c.toChar())
            }
        }
    }
}
