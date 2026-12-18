package com.sahayak.health.app

import android.content.Context
import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.Size
import android.view.Surface

/**
 * Front (or back) camera for the live workout counter. Each frame's brightness is
 * shrunk to a small grey grid (64 along the long side, 48 along the short side) and
 * handed over, about 15 times a second. Nothing is saved or sent anywhere.
 */
class MotionCamera(
    private val context: Context,
    private val front: Boolean,
    private val preview: SurfaceTexture?,
    private val listener: Listener,
) {
    interface Listener {
        /** A grey grid [w] × [h]; [verticalIsX] when the screen's up-down runs along the grid's x. */
        fun onGrid(grey: IntArray, w: Int, h: Int, tMillis: Long, verticalIsX: Boolean)
        fun onCameraError(message: String)
        fun onCameraStarted(previewSize: Size?, sensorDegrees: Int)
    }

    private val main = Handler(Looper.getMainLooper())
    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var device: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var reader: ImageReader? = null
    private var previewSurface: Surface? = null
    private var verticalIsX = true
    private var lastFrame = 0L
    @Volatile private var stopped = false

    fun start() {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val wanted = if (front) CameraCharacteristics.LENS_FACING_FRONT else CameraCharacteristics.LENS_FACING_BACK
        val id = try {
            cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == wanted }
                ?: cm.cameraIdList.firstOrNull()
        } catch (t: Throwable) { null }
        if (id == null) { fail("This phone has no camera Healix can use."); return }
        val chars = cm.getCameraCharacteristics(id)
        val sensor = chars.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
        // The app runs upright, so a sensor turned 90 or 270 degrees has the screen's up-down along x.
        verticalIsX = sensor % 180 == 90
        val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val sizes = map?.getOutputSizes(ImageFormat.YUV_420_888)?.toList() ?: emptyList()
        val size = sizes.filter { it.width >= 320 && it.height >= 240 }.minByOrNull { it.width * it.height }
            ?: sizes.minByOrNull { it.width * it.height } ?: Size(320, 240)
        var ps: Size? = null
        val ht = HandlerThread("healix-workout-cam"); ht.start()
        thread = ht
        val h = Handler(ht.looper); handler = h
        val r = ImageReader.newInstance(size.width, size.height, ImageFormat.YUV_420_888, 3)
        reader = r
        r.setOnImageAvailableListener({ ir -> onImage(ir) }, h)
        if (preview != null) {
            ps = map?.getOutputSizes(SurfaceTexture::class.java)?.filter { it.width <= 1280 }?.maxByOrNull { it.width * it.height }
            if (ps != null) preview.setDefaultBufferSize(ps.width, ps.height)
            previewSurface = Surface(preview)
        }
        val previewSize = ps
        try {
            cm.openCamera(id, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    if (stopped) { camera.close(); return }
                    device = camera
                    val targets = listOfNotNull(r.surface, previewSurface)
                    camera.createCaptureSession(targets, object : CameraCaptureSession.StateCallback() {
                        override fun onConfigured(s: CameraCaptureSession) {
                            if (stopped) { s.close(); return }
                            session = s
                            try {
                                val b = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW)
                                b.addTarget(r.surface)
                                previewSurface?.let { b.addTarget(it) }
                                s.setRepeatingRequest(b.build(), null, h)
                                main.post { if (!stopped) listener.onCameraStarted(previewSize, sensor) }
                            } catch (t: Throwable) { fail("The camera couldn't start.") }
                        }
                        override fun onConfigureFailed(s: CameraCaptureSession) { fail("The camera couldn't start.") }
                    }, h)
                }
                override fun onDisconnected(camera: CameraDevice) { camera.close(); fail("Another app took the camera.") }
                override fun onError(camera: CameraDevice, error: Int) { camera.close(); fail("The camera stopped (error $error).") }
            }, h)
        } catch (e: SecurityException) {
            fail("Healix needs the camera permission to count reps.")
        } catch (t: Throwable) {
            fail("The camera couldn't start: ${t.message}")
        }
    }

    private fun onImage(ir: ImageReader) {
        val img = try { ir.acquireLatestImage() } catch (t: Throwable) { null } ?: return
        try {
            if (stopped) return
            val now = img.timestamp / 1_000_000L
            if (now - lastFrame < 60) return      // about 15 frames a second is plenty
            lastFrame = now
            val w = img.width; val hgt = img.height
            val gw = if (w >= hgt) 64 else 48
            val gh = if (w >= hgt) 48 else 64
            val yP = img.planes[0]
            val yb = yP.buffer
            val grid = IntArray(gw * gh)
            for (gy in 0 until gh) {
                val sy = (gy * hgt + hgt / 2) / gh
                for (gx in 0 until gw) {
                    val sx = (gx * w + w / 2) / gw
                    grid[gy * gw + gx] = yb.get(sy * yP.rowStride + sx * yP.pixelStride).toInt() and 0xFF
                }
            }
            val vx = if (w >= hgt) verticalIsX else !verticalIsX
            main.post { if (!stopped) listener.onGrid(grid, gw, gh, now, vx) }
        } catch (t: Throwable) {
            // A bad frame is skipped.
        } finally {
            img.close()
        }
    }

    private fun fail(message: String) {
        if (stopped) return
        main.post { if (!stopped) listener.onCameraError(message) }
        stop()
    }

    fun stop() {
        if (stopped) return
        stopped = true
        val h = handler
        val work = Runnable {
            try { session?.close() } catch (_: Throwable) {}
            try { device?.close() } catch (_: Throwable) {}
            try { reader?.close() } catch (_: Throwable) {}
            try { previewSurface?.release() } catch (_: Throwable) {}
            session = null; device = null; reader = null
            thread?.quitSafely()
        }
        if (h != null) h.post(work) else work.run()
    }
}
