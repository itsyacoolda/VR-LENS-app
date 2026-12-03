package com.example.service

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Surface
import androidx.core.content.ContextCompat
import com.example.data.VrPreferencesRepository

/**
 * Manages rear-camera Hardware SurfaceTexture streaming via Camera2 for Augmented Reality (AR)
 * passthrough behind the virtual VR theater screen.
 */
class VrArCameraHandController(
    private val context: Context,
    private val onHapticFeedback: (Long) -> Unit = {},
    private val onPlayPauseToggle: () -> Unit = {}
) {
    private val tag = "VrArCameraController"
    private val prefsRepo = VrPreferencesRepository.getInstance(context)
    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager

    private var cameraSurfaceTexture: SurfaceTexture? = null
    private var previewSurface: Surface? = null
    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var backgroundThread: HandlerThread? = null
    private var backgroundHandler: Handler? = null
    private var isOpening = false

    fun setGlCameraSurfaceTexture(surfaceTexture: SurfaceTexture) {
        cameraSurfaceTexture = surfaceTexture
        surfaceTexture.setDefaultBufferSize(1280, 720)
    }

    fun updateStateFromSettings() {
        val settings = prefsRepo.getSettings()
        val needsCamera = settings.arPassthroughEnabled || settings.handTrackingEnabled
        if (needsCamera) {
            startCameraIfPermitted()
        } else {
            stopCamera()
        }
    }

    private fun startCameraIfPermitted() {
        if (cameraDevice != null || isOpening) return
        val st = cameraSurfaceTexture ?: return

        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            prefsRepo.setLastDetectedGesture("Grant Camera permission in Android Settings for AR Passthrough")
            return
        }

        val manager = cameraManager ?: return
        val rearCameraId = try {
            manager.cameraIdList.firstOrNull { id ->
                val chars = manager.getCameraCharacteristics(id)
                chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            } ?: manager.cameraIdList.firstOrNull()
        } catch (e: Exception) {
            Log.w(tag, "Failed to query cameras: ${e.message}")
            null
        } ?: return

        ensureBackgroundThread()
        isOpening = true
        try {
            manager.openCamera(
                rearCameraId,
                object : CameraDevice.StateCallback() {
                    override fun onOpened(camera: CameraDevice) {
                        isOpening = false
                        cameraDevice = camera
                        createPreviewSession(camera, st)
                    }

                    override fun onDisconnected(camera: CameraDevice) {
                        isOpening = false
                        camera.close()
                        cameraDevice = null
                    }

                    override fun onError(camera: CameraDevice, error: Int) {
                        isOpening = false
                        camera.close()
                        cameraDevice = null
                        Log.w(tag, "Camera2 error: $error")
                    }
                },
                backgroundHandler
            )
        } catch (e: SecurityException) {
            isOpening = false
            Log.w(tag, "Camera permission denied: ${e.message}")
        } catch (e: Exception) {
            isOpening = false
            Log.w(tag, "Unable to open camera: ${e.message}")
        }
    }

    private fun createPreviewSession(camera: CameraDevice, st: SurfaceTexture) {
        try {
            previewSurface?.release()
            val surface = Surface(st)
            previewSurface = surface
            val builder = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                addTarget(surface)
                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
            }
            @Suppress("DEPRECATION")
            camera.createCaptureSession(
                listOf(surface),
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(session: CameraCaptureSession) {
                        if (cameraDevice == null) return
                        captureSession = session
                        try {
                            session.setRepeatingRequest(builder.build(), null, backgroundHandler)
                            onHapticFeedback(20L)
                        } catch (e: Exception) {
                            Log.w(tag, "Preview repeating request failed: ${e.message}")
                        }
                    }

                    override fun onConfigureFailed(session: CameraCaptureSession) {
                        Log.w(tag, "Camera capture session configuration failed")
                    }
                },
                backgroundHandler
            )
        } catch (e: Exception) {
            Log.w(tag, "Error creating Camera2 preview session: ${e.message}")
        }
    }

    private fun stopCamera() {
        isOpening = false
        try {
            captureSession?.close()
        } catch (_: Exception) {}
        captureSession = null

        try {
            cameraDevice?.close()
        } catch (_: Exception) {}
        cameraDevice = null

        try {
            previewSurface?.release()
        } catch (_: Exception) {}
        previewSurface = null

        backgroundThread?.quitSafely()
        backgroundThread = null
        backgroundHandler = null
    }

    private fun ensureBackgroundThread() {
        if (backgroundThread != null) return
        backgroundThread = HandlerThread("VrArCameraThread").apply {
            start()
            backgroundHandler = Handler(looper)
        }
    }

    fun release() {
        stopCamera()
        cameraSurfaceTexture = null
    }
}
