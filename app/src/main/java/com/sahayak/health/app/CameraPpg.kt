package com.sahayak.health.app

import android.content.Context
import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.Range
import android.util.Size
import android.view.Surface

/**
 * Reads the average colour of a patch of the camera image about 30 times a second,
 * for pulse checks. Fingertip mode: back camera with the flash on as a torch, the
 * finger covering both. Face mode: front camera, no flash, a patch in the middle of
 * the face. Exposure and white balance are locked after a moment so the camera's
 * own adjustments don't look like a pulse. Nothing is saved or sent anywhere.
 */
class CameraPpg(
    private val context: Context,
    private val front: Boolean,
    private val preview: SurfaceTexture?,
    private val listener: Listener,
) {
    interface Listener {
        /** Seconds since start, and the patch's average red, green, blue (0 to 255). */
        fun onFrame(t: Double, r: Double, g: Double, b: Double)
        fun onCameraError(message: String)
        fun onCameraStarted(torch: Boolean)
    }

    private val main = Handler(Looper.getMainLooper())
    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var device: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var reader: ImageReader? = null
    private var previewSurface: Surface? = null
    private var t0 = -1L
    @Volatile private var stopped = false

    fun start() {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val wanted = if (front) CameraCharacteristics.LENS_FACING_FRONT else CameraCharacteristics.LENS_FACING_BACK
        val id = try {
            cm.cameraIdList.firstOrNull { id ->
                val c = cm.getCameraCharacteristics(id)
                c.get(CameraCharacteristics.LENS_FACING) == wanted &&
                    (front || c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true)
            } ?: cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == wanted }
        } catch (t: Throwable) { null }
        if (id == null) { fail(if (front) "This phone has no front camera." else "This phone has no back camera."); return }
        val chars = cm.getCameraCharacteristics(id)
        val torch = !front && chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val sizes = map?.getOutputSizes(ImageFormat.YUV_420_888)?.toList() ?: emptyList()
        // A small image is plenty for an average colour, and keeps 30 frames a second easy.
        val size = sizes.filter { it.width >= 240 && it.height >= 160 }.minByOrNull { it.width * it.height }
            ?: sizes.minByOrNull { it.width * it.height } ?: Size(320, 240)
        val fpsRanges = chars.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)?.toList() ?: emptyList()
        val fps = fpsRanges.filter { it.upper == 30 }.maxByOrNull { it.lower } ?: fpsRanges.maxByOrNull { it.upper }

        val ht = HandlerThread("healix-camera"); ht.start()
        thread = ht
        val h = Handler(ht.looper); handler = h
        val r = ImageReader.newInstance(size.width, size.height, ImageFormat.YUV_420_888, 4)
        reader = r
        r.setOnImageAvailableListener({ ir -> onImage(ir) }, h)
        if (preview != null) {
            val ps = map?.getOutputSizes(SurfaceTexture::class.java)?.filter { it.width <= 1280 }?.maxByOrNull { it.width * it.height }
            if (ps != null) preview.setDefaultBufferSize(ps.width, ps.height)
            previewSurface = Surface(preview)
        }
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
                            repeat(camera, s, torch, fps, lock = false)
                            main.post { listener.onCameraStarted(torch) }
                            // After the camera settles, lock exposure and colour balance.
                            h.postDelayed({ if (!stopped) repeat(camera, s, torch, fps, lock = true) }, 1500)
                        }
                        override fun onConfigureFailed(s: CameraCaptureSession) { fail("The camera couldn't start.") }
                    }, h)
                }
                override fun onDisconnected(camera: CameraDevice) { camera.close(); fail("Another app took the camera.") }
                override fun onError(camera: CameraDevice, error: Int) { camera.close(); fail("The camera stopped (error $error).") }
            }, h)
        } catch (e: SecurityException) {
            fail("Healix needs the camera permission for this check.")
        } catch (t: Throwable) {
            fail("The camera couldn't start: ${t.message}")
        }
    }

    private fun repeat(camera: CameraDevice, s: CameraCaptureSession, torch: Boolean, fps: Range<Int>?, lock: Boolean) {
        try {
            val b = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW)
            reader?.surface?.let { b.addTarget(it) }
            previewSurface?.let { b.addTarget(it) }
            if (torch) b.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_TORCH)
            if (fps != null) b.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, fps)
            b.set(CaptureRequest.CONTROL_AE_LOCK, lock)
            b.set(CaptureRequest.CONTROL_AWB_LOCK, lock)
            s.setRepeatingRequest(b.build(), null, handler)
        } catch (t: Throwable) {
            if (!stopped) fail("The camera stopped: ${t.message}")
        }
    }

    private fun onImage(ir: ImageReader) {
        val img = try { ir.acquireLatestImage() } catch (t: Throwable) { null } ?: return
        try {
            if (stopped) return
            val w = img.width; val hgt = img.height
            // Fingertip: the middle half. Face: a smaller middle patch (cheeks and nose).
            val frac = if (front) 0.36 else 0.5
            val x0 = (w * (1 - frac) / 2).toInt(); val x1 = (w * (1 + frac) / 2).toInt()
            val y0 = (hgt * (1 - frac) / 2).toInt(); val y1 = (hgt * (1 + frac) / 2).toInt()
            val planes = img.planes
            val yP = planes[0]; val uP = planes[1]; val vP = planes[2]
            val yb = yP.buffer; val ub = uP.buffer; val vb = vP.buffer
            var sy = 0L; var su = 0L; var sv = 0L; var n = 0L
            var y = y0
            while (y < y1) {
                var x = x0
                while (x < x1) {
                    sy += yb.get(y * yP.rowStride + x * yP.pixelStride).toInt() and 0xFF
                    val cy = y / 2; val cx = x / 2
                    su += ub.get(cy * uP.rowStride + cx * uP.pixelStride).toInt() and 0xFF
                    sv += vb.get(cy * vP.rowStride + cx * vP.pixelStride).toInt() and 0xFF
                    n++
                    x += 4
                }
                y += 4
            }
            if (n == 0L) return
            val my = sy.toDouble() / n; val mu = su.toDouble() / n - 128; val mv = sv.toDouble() / n - 128
            val r = my + 1.402 * mv
            val g = my - 0.344 * mu - 0.714 * mv
            val b = my + 1.772 * mu
            if (t0 < 0) t0 = img.timestamp
            val t = (img.timestamp - t0) / 1e9
            main.post { if (!stopped) listener.onFrame(t, r, g, b) }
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
            try { device?.close() } catch (_: Throwable) {}   // closing the camera also turns the torch off
            try { reader?.close() } catch (_: Throwable) {}
            try { previewSurface?.release() } catch (_: Throwable) {}
            session = null; device = null; reader = null
            thread?.quitSafely()
        }
        if (h != null) h.post(work) else work.run()
    }
}
