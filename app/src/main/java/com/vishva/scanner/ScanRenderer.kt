package com.vishva.scanner

import android.app.Activity
import android.media.Image
import android.opengl.GLES11Ext
import android.opengl.GLES20.*
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.os.Build
import com.google.ar.core.ArCoreApk
import com.google.ar.core.Camera
import com.google.ar.core.CameraIntrinsics
import com.google.ar.core.Config
import com.google.ar.core.Coordinates2d
import com.google.ar.core.Frame
import com.google.ar.core.Session
import com.google.ar.core.TrackingFailureReason
import com.google.ar.core.TrackingState
import com.google.ar.core.exceptions.NotYetAvailableException
import java.io.File
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/**
 * Shows the camera feed and, while ARCore is tracking, turns depth (or feature points on devices
 * without the Depth API) into coloured world-space points, drawn live on top of the feed.
 */
class ScanRenderer(
    private val activity: Activity,
    private val onUpdate: (points: Int, hint: String?) -> Unit,
) : GLSurfaceView.Renderer {
    @Volatile var session: Session? = null; private set
    private var installRequested = false
    private var useDepth = false
    val cloud = PointCloud()

    private var cameraTex = 0
    private var bgProgram = 0
    private var points: PointsGl? = null
    private var boundSession: Session? = null
    private var geometryDirty = true
    private var width = 1
    private var height = 1
    private val quad = Gl.floats(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
    private val quadTex = Gl.floats(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)
    private val proj = FloatArray(16)
    private val view = FloatArray(16)
    private val mvp = FloatArray(16)
    private val pose = FloatArray(16)
    private var lastUpdateNs = 0L

    /** Main thread, from onResume. Returns a message to show, or null once the camera is running. */
    fun resume(): String? = try {
        val s = session ?: run {
            if (ArCoreApk.getInstance().requestInstall(activity, !installRequested) == ArCoreApk.InstallStatus.INSTALL_REQUESTED) {
                installRequested = true
                return "Installing Google Play Services for AR…"
            }
            Session(activity).also { s ->
                useDepth = s.isDepthModeSupported(Config.DepthMode.AUTOMATIC)
                s.configure(Config(s).apply {
                    focusMode = Config.FocusMode.AUTO
                    if (useDepth) depthMode = Config.DepthMode.AUTOMATIC
                })
                session = s
            }
        }
        s.resume()
        null
    } catch (e: Exception) {
        "AR isn't available on this device: ${e.message ?: e.javaClass.simpleName}"
    }

    /** GL thread (via queueEvent). Returns null when there is nothing to save. */
    fun save(dir: File): File? {
        if (cloud.size == 0) return null
        val f = File(dir, "scan-${System.currentTimeMillis()}.ply")
        val tmp = File(dir, f.name + ".tmp") // a crash mid-write must not leave a broken scan in the gallery
        tmp.outputStream().buffered().use(cloud::writePly)
        check(tmp.renameTo(f)) { "Could not save scan" }
        return f
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        glClearColor(0f, 0f, 0f, 1f)
        val t = IntArray(1)
        glGenTextures(1, t, 0)
        cameraTex = t[0]
        glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, cameraTex)
        glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE)
        glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
        glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GL_TEXTURE_MIN_FILTER, GL_LINEAR)
        glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
        bgProgram = Gl.program(
            """
            attribute vec2 aPos; attribute vec2 aTex; varying vec2 vTex;
            void main() { gl_Position = vec4(aPos, 0.0, 1.0); vTex = aTex; }
            """,
            """
            #extension GL_OES_EGL_image_external : require
            precision mediump float; uniform samplerExternalOES uTex; varying vec2 vTex;
            void main() { gl_FragColor = texture2D(uTex, vTex); }
            """
        )
        points = PointsGl(cloud.maxPoints).also { it.upload(cloud) }
        boundSession = null // new GL context: the camera texture must be handed to ARCore again
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        glViewport(0, 0, w, h)
        width = w
        height = h
        geometryDirty = true
    }

    override fun onDrawFrame(gl: GL10?) {
        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
        val s = session ?: return
        if (s !== boundSession) { s.setCameraTextureName(cameraTex); boundSession = s; geometryDirty = true }
        if (geometryDirty) { s.setDisplayGeometry(displayRotation(), width, height); geometryDirty = false }
        val frame = try { s.update() } catch (e: Exception) { return } // paused/closing underneath us
        if (frame.hasDisplayGeometryChanged()) {
            frame.transformCoordinates2d(
                Coordinates2d.OPENGL_NORMALIZED_DEVICE_COORDINATES, quad, Coordinates2d.TEXTURE_NORMALIZED, quadTex
            )
        }
        if (frame.timestamp == 0L) return
        drawBackground()

        val camera = frame.camera
        val due = frame.timestamp - lastUpdateNs > 250_000_000L // sample ~4x per second
        if (due) lastUpdateNs = frame.timestamp
        if (camera.trackingState != TrackingState.TRACKING) {
            if (due) onUpdate(cloud.size, hint(camera.trackingFailureReason))
            return
        }
        if (due) {
            sample(frame, camera)
            onUpdate(cloud.size, if (useDepth) null else "Limited mode: this phone has no depth sensor support, scans will be sparse")
        }
        camera.getProjectionMatrix(proj, 0, 0.05f, 50f)
        camera.getViewMatrix(view, 0)
        Matrix.multiplyMM(mvp, 0, proj, 0, view, 0)
        points?.run { upload(cloud); draw(mvp, 5f) }
    }

    private fun drawBackground() {
        glDisable(GL_DEPTH_TEST)
        glDepthMask(false)
        glUseProgram(bgProgram)
        glActiveTexture(GL_TEXTURE0)
        glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, cameraTex)
        val aPos = glGetAttribLocation(bgProgram, "aPos")
        val aTex = glGetAttribLocation(bgProgram, "aTex")
        glEnableVertexAttribArray(aPos); glVertexAttribPointer(aPos, 2, GL_FLOAT, false, 0, quad)
        glEnableVertexAttribArray(aTex); glVertexAttribPointer(aTex, 2, GL_FLOAT, false, 0, quadTex)
        glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)
        glDisableVertexAttribArray(aPos); glDisableVertexAttribArray(aTex)
        glDepthMask(true)
        glEnable(GL_DEPTH_TEST)
    }

    private fun sample(frame: Frame, camera: Camera) {
        val image = try { frame.acquireCameraImage() } catch (e: NotYetAvailableException) { return }
        image.use { img ->
            if (useDepth) sampleDepth(frame, camera, img) else sampleFeatures(frame, camera, img)
        }
    }

    // Depth pixel -> camera-space point (via texture intrinsics, which the depth image is aligned to) -> world.
    private fun sampleDepth(frame: Frame, camera: Camera, img: Image) {
        val depth = try { frame.acquireDepthImage16Bits() } catch (e: NotYetAvailableException) { return }
        depth.use { d ->
            val plane = d.planes[0]
            val buf = plane.buffer.order(ByteOrder.LITTLE_ENDIAN)
            val k = camera.textureIntrinsics
            val dims = k.imageDimensions
            val sx = d.width.toFloat() / dims[0]
            val sy = d.height.toFloat() / dims[1]
            val fx = k.focalLength[0] * sx; val fy = k.focalLength[1] * sy
            val cx = k.principalPoint[0] * sx; val cy = k.principalPoint[1] * sy
            camera.pose.toMatrix(pose, 0)
            val color = camera.imageIntrinsics
            val step = maxOf(1, d.width / 160)
            for (v in 0 until d.height step step) for (u in 0 until d.width step step) {
                val mm = buf.getShort(v * plane.rowStride + u * plane.pixelStride).toInt() and 0xFFFF
                // shortcut: fixed 0.2-3 m range suits objects and small rooms; make it a setting for large spaces.
                if (mm < 200 || mm > 3000) continue
                val z = mm / 1000f
                val x = (u + 0.5f - cx) / fx * z
                val y = (v + 0.5f - cy) / fy * z
                // Camera space is x right, y down, z forward; ARCore's pose is OpenGL-style (y up, -z forward).
                val lx = x; val ly = -y; val lz = -z
                val wx = pose[0] * lx + pose[4] * ly + pose[8] * lz + pose[12]
                val wy = pose[1] * lx + pose[5] * ly + pose[9] * lz + pose[13]
                val wz = pose[2] * lx + pose[6] * ly + pose[10] * lz + pose[14]
                val rgb = colorAt(img, color, x, y, z) ?: continue
                cloud.add(wx, wy, wz, rgb)
            }
        }
    }

    private fun sampleFeatures(frame: Frame, camera: Camera, img: Image) {
        val inv = FloatArray(16)
        camera.pose.inverse().toMatrix(inv, 0)
        val color = camera.imageIntrinsics
        frame.acquirePointCloud().use { pc ->
            val p = pc.points
            while (p.remaining() >= 4) {
                val wx = p.get(); val wy = p.get(); val wz = p.get(); val conf = p.get()
                if (conf < 0.3f) continue
                val lx = inv[0] * wx + inv[4] * wy + inv[8] * wz + inv[12]
                val ly = inv[1] * wx + inv[5] * wy + inv[9] * wz + inv[13]
                val lz = inv[2] * wx + inv[6] * wy + inv[10] * wz + inv[14]
                val rgb = colorAt(img, color, lx, -ly, -lz) ?: continue
                cloud.add(wx, wy, wz, rgb)
            }
        }
    }

    /** Projects a camera-space point into the CPU camera image and reads its YUV colour as packed RGB. */
    private fun colorAt(img: Image, k: CameraIntrinsics, x: Float, y: Float, z: Float): Int? {
        if (z <= 0f) return null
        val px = (k.focalLength[0] * x / z + k.principalPoint[0]).toInt()
        val py = (k.focalLength[1] * y / z + k.principalPoint[1]).toInt()
        if (px !in 0 until img.width || py !in 0 until img.height) return null
        val (yp, up, vp) = img.planes
        val lum = yp.buffer.get(py * yp.rowStride + px * yp.pixelStride).toInt() and 0xFF
        val u = (up.buffer.get(py / 2 * up.rowStride + px / 2 * up.pixelStride).toInt() and 0xFF) - 128
        val v = (vp.buffer.get(py / 2 * vp.rowStride + px / 2 * vp.pixelStride).toInt() and 0xFF) - 128
        val r = (lum + 1.402f * v).toInt().coerceIn(0, 255)
        val g = (lum - 0.344f * u - 0.714f * v).toInt().coerceIn(0, 255)
        val b = (lum + 1.772f * u).toInt().coerceIn(0, 255)
        return (r shl 16) or (g shl 8) or b
    }

    private fun hint(reason: TrackingFailureReason) = when (reason) {
        TrackingFailureReason.INSUFFICIENT_LIGHT -> "Too dark: find more light"
        TrackingFailureReason.EXCESSIVE_MOTION -> "Moving too fast: slow down"
        TrackingFailureReason.INSUFFICIENT_FEATURES -> "Point at a surface with more texture"
        TrackingFailureReason.CAMERA_UNAVAILABLE -> "Camera is in use by another app"
        else -> "Move the phone slowly to start tracking"
    }

    @Suppress("DEPRECATION")
    private fun displayRotation() =
        if (Build.VERSION.SDK_INT >= 30) activity.display!!.rotation else activity.windowManager.defaultDisplay.rotation
}
