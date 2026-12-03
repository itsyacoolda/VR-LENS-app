package com.example.service

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.opengl.Matrix
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import android.view.WindowManager
import com.example.data.VrPreferencesRepository
import com.example.graphics.VrFrameHolder
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * High-performance 3DoF (Degrees of Freedom) Quaternion/Matrix Head Tracker for VR Overlay.
 *
 * Uses full 3x3 rotation matrix -> unit quaternion relative orientation (R_rel = R_ref^T * R_cur)
 * to completely eliminate Euler-angle gimbal lock and upside-down roll flips when holding the phone
 * vertically inside a VR headset.
 *
 * Key optimizations for low-latency VR playback:
 * - Dedicated urgent-display background HandlerThread.
 * - Cached Display rotation via DisplayListener (zero WindowManager IPC inside sensor callbacks).
 * - Zero heap allocations inside the 200Hz-400Hz sensor loop.
 * - Captures initial reference pose from the first real sensor reading (never 0,0,0).
 * - Only emits UI HeadPoseFlow telemetry while MainActivity is visible.
 */
class VrHeadTracker(
    private val context: Context,
    private val onHeadPoseChanged: (yaw: Float, pitch: Float, roll: Float, headMatrix: FloatArray) -> Unit
) : SensorEventListener {

    private val tag = "VrHeadTracker"
    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val prefsRepo = VrPreferencesRepository.getInstance(context)

    private var handlerThread: HandlerThread? = null
    private var sensorHandler: Handler? = null

    private var activeSensor: Sensor? = null
    private var sensorName: String = "Detecting Sensors..."
    private var isUsingDirectFusion = false
    private var gyroSensor: Sensor? = null
    private var accelSensor: Sensor? = null

    @Volatile
    private var isTracking = false

    @Volatile
    private var pendingRecenter = true

    @Volatile
    private var hasInitialPose = false

    @Volatile
    private var cachedDisplayRotation: Int = Surface.ROTATION_90

    // Pre-allocated 3x3 row-major matrices (zero GC in sensor loop)
    private val rawRotMat = FloatArray(9)
    private val curViewerMat = FloatArray(9)
    private val refViewerMat = FloatArray(9)
    private val relRotMat = FloatArray(9)
    private val headMatrix = FloatArray(16).apply { Matrix.setIdentityM(this, 0) }

    // Smoothed unit quaternion (w, x, y, z)
    private var qSmoothW = 1f
    private var qSmoothX = 0f
    private var qSmoothY = 0f
    private var qSmoothZ = 0f

    // Direct gyro+accel fallback state
    private var lastGyroTimestamp = 0L
    private var fusionPitch = 0f
    private var fusionRoll = 0f
    private var fusionYaw = 0f
    private val fallbackR = FloatArray(9)

    // UI telemetry rate limiter (~15 Hz, only while MainActivity is visible)
    private var lastTelemetryDispatchTime = 0L

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) {}
        override fun onDisplayRemoved(displayId: Int) {}
        override fun onDisplayChanged(displayId: Int) {
            onDisplayRotationChanged()
        }
    }

    fun onDisplayRotationChanged() {
        val newRot = queryDisplayRotation()
        if (newRot != cachedDisplayRotation) {
            cachedDisplayRotation = newRot
            // Re-capture reference forward pose for the new screen orientation
            pendingRecenter = true
            Log.i(tag, "Display rotation updated to $newRot; pending head recenter")
        }
    }

    private fun queryDisplayRotation(): Int {
        return try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                context.display?.rotation
                    ?: displayManager?.getDisplay(android.view.Display.DEFAULT_DISPLAY)?.rotation
                    ?: Surface.ROTATION_90
            } else {
                @Suppress("DEPRECATION")
                windowManager.defaultDisplay.rotation
            }
        } catch (_: Exception) {
            Surface.ROTATION_90
        }
    }

    fun start() {
        if (isTracking) return

        cachedDisplayRotation = queryDisplayRotation()
        hasInitialPose = false
        pendingRecenter = true
        qSmoothW = 1f
        qSmoothX = 0f
        qSmoothY = 0f
        qSmoothZ = 0f
        Matrix.setIdentityM(headMatrix, 0)

        handlerThread = HandlerThread("VrHeadTrackerThread", android.os.Process.THREAD_PRIORITY_URGENT_DISPLAY).apply {
            start()
            sensorHandler = Handler(looper)
        }

        val handler = sensorHandler
        try {
            displayManager?.registerDisplayListener(displayListener, handler)
        } catch (_: Exception) {}

        // 1. Prefer Game Rotation Vector (low-latency IMU fusion without magnetometer jumps)
        var sensor = sensorManager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
        var name = "Game Rotation Vector (Gyro + Accel Fusion)"

        // 2. Fallback to standard Rotation Vector
        if (sensor == null) {
            sensor = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
            name = "Rotation Vector (6-Axis IMU)"
        }

        if (sensor != null) {
            activeSensor = sensor
            sensorName = name
            isUsingDirectFusion = false
            sensorManager.registerListener(
                this,
                sensor,
                SensorManager.SENSOR_DELAY_FASTEST,
                handler
            )
            Log.i(tag, "Head tracking started with sensor: $name (rotation=$cachedDisplayRotation)")
        } else {
            // 3. Fallback to direct Gyroscope + Accelerometer fusion
            gyroSensor = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
            accelSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            if (gyroSensor != null && accelSensor != null) {
                isUsingDirectFusion = true
                lastGyroTimestamp = 0L
                sensorName = "Dual IMU Fusion (Gyroscope + Accelerometer)"
                sensorManager.registerListener(this, gyroSensor, SensorManager.SENSOR_DELAY_FASTEST, handler)
                sensorManager.registerListener(this, accelSensor, SensorManager.SENSOR_DELAY_FASTEST, handler)
                Log.i(tag, "Head tracking started with direct Gyro + Accel fusion")
            } else {
                sensorName = "No Gyroscope Hardware Found"
                Log.w(tag, "No suitable gyroscope/rotation sensors found for head tracking")
            }
        }

        isTracking = true
        Matrix.setIdentityM(headMatrix, 0)
        onHeadPoseChanged(0f, 0f, 0f, headMatrix)
        prefsRepo.updateHeadOrientation(0f, 0f, 0f, sensorName)
    }

    fun stop() {
        if (!isTracking) return
        isTracking = false
        try {
            displayManager?.unregisterDisplayListener(displayListener)
        } catch (_: Exception) {}
        try {
            sensorManager.unregisterListener(this)
        } catch (e: Exception) {
            Log.w(tag, "Error unregistering sensors: ${e.message}")
        }
        handlerThread?.quitSafely()
        handlerThread = null
        sensorHandler = null
        hasInitialPose = false
        Log.i(tag, "Head tracking stopped")
    }

    /**
     * Recenters the forward-facing reference direction to wherever the user is currently looking.
     */
    fun recenter() {
        if (hasInitialPose) {
            System.arraycopy(curViewerMat, 0, refViewerMat, 0, 9)
            pendingRecenter = false
        } else {
            // Wait for the first actual sensor event instead of anchoring to zero
            pendingRecenter = true
        }
        qSmoothW = 1f
        qSmoothX = 0f
        qSmoothY = 0f
        qSmoothZ = 0f
        Matrix.setIdentityM(headMatrix, 0)
        onHeadPoseChanged(0f, 0f, 0f, headMatrix)
        prefsRepo.updateHeadOrientation(0f, 0f, 0f, sensorName)
        Log.i(tag, "Head tracking reference recentered")
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null || !isTracking) return

        when (event.sensor.type) {
            Sensor.TYPE_GAME_ROTATION_VECTOR, Sensor.TYPE_ROTATION_VECTOR -> {
                processRotationVectorEvent(event)
            }
            Sensor.TYPE_GYROSCOPE -> {
                if (isUsingDirectFusion) {
                    processGyroscopeEvent(event)
                }
            }
            Sensor.TYPE_ACCELEROMETER -> {
                if (isUsingDirectFusion) {
                    processAccelerometerEvent(event)
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private fun processRotationVectorEvent(event: SensorEvent) {
        try {
            SensorManager.getRotationMatrixFromVector(rawRotMat, event.values)
            mapSensorMatrixToViewerBasis(rawRotMat, cachedDisplayRotation, curViewerMat)
            processViewerMatrix()
        } catch (e: Exception) {
            Log.w(tag, "Rotation vector process error: ${e.message}")
        }
    }

    /**
     * Maps the 3x3 device-to-world matrix into right-handed screen/viewer axes:
     * +X = screen right, +Y = screen up, +Z = out of screen toward viewer's eyes (-Z = forward).
     */
    private fun mapSensorMatrixToViewerBasis(src: FloatArray, rotation: Int, dst: FloatArray) {
        when (rotation) {
            Surface.ROTATION_90 -> {
                // Device rotated 90 deg CCW: +X_viewer = -Y_device, +Y_viewer = +X_device, +Z_viewer = +Z_device
                dst[0] = -src[1]; dst[1] = src[0]; dst[2] = src[2]
                dst[3] = -src[4]; dst[4] = src[3]; dst[5] = src[5]
                dst[6] = -src[7]; dst[7] = src[6]; dst[8] = src[8]
            }
            Surface.ROTATION_270 -> {
                // Device rotated 270 deg CCW (90 deg CW): +X_viewer = +Y_device, +Y_viewer = -X_device
                dst[0] = src[1]; dst[1] = -src[0]; dst[2] = src[2]
                dst[3] = src[4]; dst[4] = -src[3]; dst[5] = src[5]
                dst[6] = src[7]; dst[7] = -src[6]; dst[8] = src[8]
            }
            Surface.ROTATION_180 -> {
                // Upside-down portrait: +X_viewer = -X_device, +Y_viewer = -Y_device
                dst[0] = -src[0]; dst[1] = -src[1]; dst[2] = src[2]
                dst[3] = -src[3]; dst[4] = -src[4]; dst[5] = src[5]
                dst[6] = -src[6]; dst[7] = -src[7]; dst[8] = src[8]
            }
            else -> {
                // Natural portrait (ROTATION_0)
                System.arraycopy(src, 0, dst, 0, 9)
            }
        }
    }

    private fun processViewerMatrix() {
        val settings = prefsRepo.getSettings()
        if (!settings.headTrackingEnabled) return

        // Capture reference pose on first real sample or after recenter / rotation change
        if (!hasInitialPose || pendingRecenter) {
            System.arraycopy(curViewerMat, 0, refViewerMat, 0, 9)
            hasInitialPose = true
            pendingRecenter = false
            qSmoothW = 1f
            qSmoothX = 0f
            qSmoothY = 0f
            qSmoothZ = 0f
            Matrix.setIdentityM(headMatrix, 0)
            onHeadPoseChanged(0f, 0f, 0f, headMatrix)
            return
        }

        // Compute R_rel = R_ref^T * R_cur (3x3 row-major)
        for (i in 0 until 3) {
            val r0 = refViewerMat[i]
            val r1 = refViewerMat[3 + i]
            val r2 = refViewerMat[6 + i]
            val rowOffset = i * 3
            relRotMat[rowOffset]     = r0 * curViewerMat[0] + r1 * curViewerMat[3] + r2 * curViewerMat[6]
            relRotMat[rowOffset + 1] = r0 * curViewerMat[1] + r1 * curViewerMat[4] + r2 * curViewerMat[7]
            relRotMat[rowOffset + 2] = r0 * curViewerMat[2] + r1 * curViewerMat[5] + r2 * curViewerMat[8]
        }

        // Convert R_rel to unit quaternion using Shepperd's singularity-free method
        val r00 = relRotMat[0]; val r01 = relRotMat[1]; val r02 = relRotMat[2]
        val r10 = relRotMat[3]; val r11 = relRotMat[4]; val r12 = relRotMat[5]
        val r20 = relRotMat[6]; val r21 = relRotMat[7]; val r22 = relRotMat[8]

        var qw: Float
        var qx: Float
        var qy: Float
        var qz: Float
        val tr = r00 + r11 + r22
        if (tr > 0f) {
            val s = sqrt((tr + 1f).coerceAtLeast(1e-6f)) * 2f
            qw = 0.25f * s
            qx = (r21 - r12) / s
            qy = (r02 - r20) / s
            qz = (r10 - r01) / s
        } else if (r00 > r11 && r00 > r22) {
            val s = sqrt((1f + r00 - r11 - r22).coerceAtLeast(1e-6f)) * 2f
            qw = (r21 - r12) / s
            qx = 0.25f * s
            qy = (r01 + r10) / s
            qz = (r02 + r20) / s
        } else if (r11 > r22) {
            val s = sqrt((1f + r11 - r00 - r22).coerceAtLeast(1e-6f)) * 2f
            qw = (r02 - r20) / s
            qx = (r01 + r10) / s
            qy = 0.25f * s
            qz = (r12 + r21) / s
        } else {
            val s = sqrt((1f + r22 - r00 - r11).coerceAtLeast(1e-6f)) * 2f
            qw = (r10 - r01) / s
            qx = (r02 + r20) / s
            qy = (r12 + r21) / s
            qz = 0.25f * s
        }

        val qNorm = sqrt(qw * qw + qx * qx + qy * qy + qz * qz)
        if (qNorm > 1e-6f) {
            val inv = 1f / qNorm
            qw *= inv
            qx *= inv
            qy *= inv
            qz *= inv
        } else {
            qw = 1f; qx = 0f; qy = 0f; qz = 0f
        }

        // Enforce shortest-path quaternion hemisphere
        var dot = qSmoothW * qw + qSmoothX * qx + qSmoothY * qy + qSmoothZ * qz
        if (dot < 0f) {
            qw = -qw; qx = -qx; qy = -qy; qz = -qz
            dot = -dot
        }

        // Angular delta in radians
        val moveDist = 2f * acos(dot.coerceIn(0f, 1f))
        val deadband = 0.0008f
        if (moveDist < deadband) {
            return
        }

        // Responsive NLERP: lower headTrackingSmoothing -> faster direct response (aligned with UI labels)
        val damping = settings.headTrackingSmoothing.coerceIn(0.05f, 0.50f)
        val baseAlpha = (1.0f - damping * 1.4f).coerceIn(0.28f, 0.92f)
        val speedFactor = (moveDist * 6f).coerceIn(0f, 0.40f)
        val alpha = (baseAlpha + speedFactor).coerceIn(0.32f, 0.96f)

        val nw = qSmoothW + alpha * (qw - qSmoothW)
        val nx = qSmoothX + alpha * (qx - qSmoothX)
        val ny = qSmoothY + alpha * (qy - qSmoothY)
        val nz = qSmoothZ + alpha * (qz - qSmoothZ)
        val sNorm = sqrt(nw * nw + nx * nx + ny * ny + nz * nz)
        if (sNorm > 1e-6f) {
            val inv = 1f / sNorm
            qSmoothW = nw * inv
            qSmoothX = nx * inv
            qSmoothY = ny * inv
            qSmoothZ = nz * inv
        }

        // Apply sensitivity multiplier and optional axis inversions cleanly via axis-angle
        var fw = qSmoothW
        var fx = qSmoothX
        var fy = qSmoothY
        var fz = qSmoothZ
        val sens = settings.headTrackingSensitivity.coerceIn(0.2f, 3.0f)
        if (kotlin.math.abs(sens - 1.0f) > 0.01f || settings.headTrackingInvertYaw || settings.headTrackingInvertPitch) {
            val halfAngle = acos(fw.coerceIn(-1f, 1f))
            val sinHalf = sqrt((1f - fw * fw).coerceAtLeast(0f))
            if (sinHalf > 1e-5f) {
                var ax = fx / sinHalf
                var ay = fy / sinHalf
                val az = fz / sinHalf
                if (settings.headTrackingInvertPitch) ax = -ax
                if (settings.headTrackingInvertYaw) ay = -ay
                val newHalf = (halfAngle * sens).coerceAtMost(PI.toFloat() * 0.98f)
                val sinNew = sin(newHalf)
                fw = cos(newHalf)
                fx = ax * sinNew
                fy = ay * sinNew
                fz = az * sinNew
            }
        }

        // Build 4x4 Column-Major OpenGL rotation matrix
        val xx = fx * fx; val yy = fy * fy; val zz = fz * fz
        val xy = fx * fy; val xz = fx * fz; val yz = fy * fz
        val wx = fw * fx; val wy = fw * fy; val wz = fw * fz

        headMatrix[0] = 1f - 2f * (yy + zz)
        headMatrix[1] = 2f * (xy + wz)
        headMatrix[2] = 2f * (xz - wy)
        headMatrix[3] = 0f

        headMatrix[4] = 2f * (xy - wz)
        headMatrix[5] = 1f - 2f * (xx + zz)
        headMatrix[6] = 2f * (yz + wx)
        headMatrix[7] = 0f

        headMatrix[8] = 2f * (xz + wy)
        headMatrix[9] = 2f * (yz - wx)
        headMatrix[10] = 1f - 2f * (xx + yy)
        headMatrix[11] = 0f

        headMatrix[12] = 0f
        headMatrix[13] = 0f
        headMatrix[14] = 0f
        headMatrix[15] = 1f

        // Compute clean singularity-free yaw/pitch/roll for Gaze Aim and UI telemetry
        val fwdX = -headMatrix[8]
        val fwdY = -headMatrix[9]
        val fwdZ = -headMatrix[10]
        val yaw = atan2(fwdX, -fwdZ)
        val pitch = atan2(fwdY, hypot(fwdX, fwdZ))
        val upY = headMatrix[5]
        val rightY = headMatrix[1]
        val roll = atan2(rightY, upY)

        // Dispatch directly to OpenGL ES renderer
        onHeadPoseChanged(yaw, pitch, roll, headMatrix)

        // Update UI telemetry StateFlow ONLY when MainActivity preview is actually on screen
        if (VrFrameHolder.isMainActivityVisible) {
            val now = SystemClock.uptimeMillis()
            if (now - lastTelemetryDispatchTime >= 60L) {
                lastTelemetryDispatchTime = now
                prefsRepo.updateHeadOrientation(yaw, pitch, roll, sensorName)
            }
        }
    }

    private fun processGyroscopeEvent(event: SensorEvent) {
        val now = event.timestamp
        if (lastGyroTimestamp != 0L) {
            val dt = (now - lastGyroTimestamp) * 1.0e-9f
            if (dt in 0.0001f..0.2f) {
                val gx = event.values[0]
                val gy = event.values[1]
                val gz = event.values[2]

                fusionPitch += gx * dt
                fusionYaw += gy * dt
                fusionRoll += gz * dt

                buildFallbackMatrix(fusionYaw, fusionPitch, fusionRoll)
                mapSensorMatrixToViewerBasis(fallbackR, cachedDisplayRotation, curViewerMat)
                processViewerMatrix()
            }
        }
        lastGyroTimestamp = now
    }

    private fun processAccelerometerEvent(event: SensorEvent) {
        val ax = event.values[0]
        val ay = event.values[1]
        val az = event.values[2]

        val norm = sqrt(ax * ax + ay * ay + az * az)
        if (norm > 0.1f) {
            val nax = ax / norm
            val nay = ay / norm
            val naz = az / norm
            val accelPitch = atan2(nay, sqrt(nax * nax + naz * naz))
            val accelRoll = atan2(-nax, naz)
            fusionPitch = 0.96f * fusionPitch + 0.04f * accelPitch
            fusionRoll = 0.96f * fusionRoll + 0.04f * accelRoll
        }
    }

    private fun buildFallbackMatrix(yaw: Float, pitch: Float, roll: Float) {
        val cy = cos(yaw); val sy = sin(yaw)
        val cp = cos(pitch); val sp = sin(pitch)
        val cr = cos(roll); val sr = sin(roll)
        // Z (roll) * X (pitch) * Y (yaw)
        fallbackR[0] = cr * cy - sr * sp * sy
        fallbackR[1] = -sr * cp
        fallbackR[2] = cr * sy + sr * sp * cy
        fallbackR[3] = sr * cy + cr * sp * sy
        fallbackR[4] = cr * cp
        fallbackR[5] = sr * sy - cr * sp * cy
        fallbackR[6] = -cp * sy
        fallbackR[7] = sp
        fallbackR[8] = cp * cy
    }
}
