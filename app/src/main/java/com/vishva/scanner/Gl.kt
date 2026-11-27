package com.vishva.scanner

import android.opengl.GLES20.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

object Gl {
    fun program(vs: String, fs: String): Int {
        val p = glCreateProgram()
        glAttachShader(p, shader(GL_VERTEX_SHADER, vs))
        glAttachShader(p, shader(GL_FRAGMENT_SHADER, fs))
        glLinkProgram(p)
        val ok = IntArray(1)
        glGetProgramiv(p, GL_LINK_STATUS, ok, 0)
        check(ok[0] != 0) { "GL link failed: ${glGetProgramInfoLog(p)}" }
        return p
    }

    private fun shader(type: Int, src: String): Int {
        val s = glCreateShader(type)
        glShaderSource(s, src)
        glCompileShader(s)
        val ok = IntArray(1)
        glGetShaderiv(s, GL_COMPILE_STATUS, ok, 0)
        check(ok[0] != 0) { "GL compile failed: ${glGetShaderInfoLog(s)}" }
        return s
    }

    fun floats(vararg v: Float): FloatBuffer =
        ByteBuffer.allocateDirect(v.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(v); position(0) }
}

/** Draws a [PointCloud] from GPU buffers; only newly added points are uploaded each time. Must be used on the GL thread. */
class PointsGl(private val capacity: Int) {
    private val program = Gl.program(
        """
        uniform mat4 uMvp; uniform float uSize;
        attribute vec3 aPos; attribute vec3 aCol; varying vec3 vCol;
        void main() { gl_Position = uMvp * vec4(aPos, 1.0); gl_PointSize = uSize; vCol = aCol; }
        """,
        """
        precision mediump float; varying vec3 vCol;
        void main() { gl_FragColor = vec4(vCol, 1.0); }
        """
    )
    private val aPos = glGetAttribLocation(program, "aPos")
    private val aCol = glGetAttribLocation(program, "aCol")
    private val uMvp = glGetUniformLocation(program, "uMvp")
    private val uSize = glGetUniformLocation(program, "uSize")
    private val vbo = IntArray(2).also { glGenBuffers(2, it, 0) }
    private var uploaded = 0

    init {
        glBindBuffer(GL_ARRAY_BUFFER, vbo[0]); glBufferData(GL_ARRAY_BUFFER, capacity * 12, null, GL_DYNAMIC_DRAW)
        glBindBuffer(GL_ARRAY_BUFFER, vbo[1]); glBufferData(GL_ARRAY_BUFFER, capacity * 3, null, GL_DYNAMIC_DRAW)
        glBindBuffer(GL_ARRAY_BUFFER, 0)
    }

    fun upload(c: PointCloud) {
        val n = minOf(c.size, capacity)
        if (n <= uploaded) return
        val k = n - uploaded
        glBindBuffer(GL_ARRAY_BUFFER, vbo[0])
        glBufferSubData(GL_ARRAY_BUFFER, uploaded * 12, k * 12, FloatBuffer.wrap(c.xyz, uploaded * 3, k * 3))
        glBindBuffer(GL_ARRAY_BUFFER, vbo[1])
        glBufferSubData(GL_ARRAY_BUFFER, uploaded * 3, k * 3, ByteBuffer.wrap(c.rgb, uploaded * 3, k * 3))
        glBindBuffer(GL_ARRAY_BUFFER, 0)
        uploaded = n
    }

    fun draw(mvp: FloatArray, pointSize: Float) {
        if (uploaded == 0) return
        glUseProgram(program)
        glUniformMatrix4fv(uMvp, 1, false, mvp, 0)
        glUniform1f(uSize, pointSize)
        glBindBuffer(GL_ARRAY_BUFFER, vbo[0])
        glEnableVertexAttribArray(aPos); glVertexAttribPointer(aPos, 3, GL_FLOAT, false, 0, 0)
        glBindBuffer(GL_ARRAY_BUFFER, vbo[1])
        glEnableVertexAttribArray(aCol); glVertexAttribPointer(aCol, 3, GL_UNSIGNED_BYTE, true, 0, 0)
        glDrawArrays(GL_POINTS, 0, uploaded)
        glDisableVertexAttribArray(aPos); glDisableVertexAttribArray(aCol)
        glBindBuffer(GL_ARRAY_BUFFER, 0)
    }
}
