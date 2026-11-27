package com.vishva.scanner

import android.annotation.SuppressLint
import android.content.Context
import android.opengl.GLES20.*
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import java.io.File
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Orbit viewer for a saved scan: drag to rotate, pinch to zoom. */
@SuppressLint("ViewConstructor")
class CloudViewer(context: Context, private val file: File, private val onError: (String) -> Unit) :
    GLSurfaceView(context), GLSurfaceView.Renderer {

    @Volatile private var yaw = 0f
    @Volatile private var pitch = 0.4f
    @Volatile private var zoom = 1.5f
    private var cloud: PointCloud? = null
    private var points: PointsGl? = null
    private val center = FloatArray(3)
    private var radius = 1f
    private var aspect = 1f
    private val proj = FloatArray(16)
    private val view = FloatArray(16)
    private val mvp = FloatArray(16)
    private var lastX = 0f
    private var lastY = 0f

    private val scale = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: ScaleGestureDetector): Boolean {
            zoom = (zoom / d.scaleFactor).coerceIn(0.2f, 10f)
            requestRender()
            return true
        }
    })

    init {
        setEGLContextClientVersion(2)
        setRenderer(this)
        renderMode = RENDERMODE_WHEN_DIRTY
        contentDescription = "3D view of ${file.nameWithoutExtension}. Drag to rotate, pinch to zoom."
    }

    @SuppressLint("ClickableViewAccessibility") // gestures only rotate the view; there is no click action
    override fun onTouchEvent(e: MotionEvent): Boolean {
        scale.onTouchEvent(e)
        if (e.actionMasked == MotionEvent.ACTION_MOVE && e.pointerCount == 1 && !scale.isInProgress) {
            yaw -= (e.x - lastX) * 0.01f
            pitch = (pitch + (e.y - lastY) * 0.01f).coerceIn(-1.5f, 1.5f)
            requestRender()
        }
        lastX = e.x
        lastY = e.y
        return true
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        glClearColor(Night.red, Night.green, Night.blue, 1f)
        glEnable(GL_DEPTH_TEST)
        val c = cloud ?: try {
            file.inputStream().use(PointCloud::readPly).also { cloud = it; fitCamera(it) }
        } catch (e: Exception) {
            post { onError("Couldn't open this scan: ${e.message}") }
            return
        }
        points = PointsGl(maxOf(1, c.size)).also { it.upload(c) }
    }

    private fun fitCamera(c: PointCloud) {
        if (c.size == 0) return
        for (i in 0 until c.size) for (a in 0..2) center[a] += c.xyz[3 * i + a]
        for (a in 0..2) center[a] /= c.size
        var r2 = 0f
        for (i in 0 until c.size) {
            val dx = c.xyz[3 * i] - center[0]; val dy = c.xyz[3 * i + 1] - center[1]; val dz = c.xyz[3 * i + 2] - center[2]
            r2 = maxOf(r2, dx * dx + dy * dy + dz * dz)
        }
        radius = maxOf(0.05f, sqrt(r2))
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        glViewport(0, 0, w, h)
        aspect = w.toFloat() / maxOf(1, h)
    }

    override fun onDrawFrame(gl: GL10?) {
        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
        val d = radius * zoom
        Matrix.setLookAtM(
            view, 0,
            center[0] + d * cos(pitch) * sin(yaw), center[1] + d * sin(pitch), center[2] + d * cos(pitch) * cos(yaw),
            center[0], center[1], center[2], 0f, 1f, 0f
        )
        Matrix.perspectiveM(proj, 0, 60f, aspect, radius * 0.01f, radius * 50f)
        Matrix.multiplyMM(mvp, 0, proj, 0, view, 0)
        points?.draw(mvp, 4f)
    }
}
