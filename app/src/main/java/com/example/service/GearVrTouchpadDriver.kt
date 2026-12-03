package com.example.service

import android.content.Context
import android.hardware.input.InputManager
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import com.example.MainActivity
import com.example.data.VrPreferencesRepository
import com.example.model.VrSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Handles Gear VR headset USB-C/HID touchpad & on-screen VR touchpad surface gestures.
 * Translates swipes, taps, and hover events into 3D stereoscopic reticle movement,
 * remote app scrolling, spatial zoom/IPD adjustments, and clicks.
 */
class GearVrTouchpadDriver(
    private val context: Context,
    private val onHapticFeedback: (Long) -> Unit = {}
) : InputManager.InputDeviceListener {

    private val prefsRepo = VrPreferencesRepository.getInstance(context)
    private val inputManager = context.getSystemService(Context.INPUT_SERVICE) as? InputManager

    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var downTime = 0L
    private var totalDistancePx = 0f
    private var scrollAccumX = 0f
    private var scrollAccumY = 0f
    private var isStarted = false

    fun start() {
        if (isStarted) return
        isStarted = true
        refreshConnectedDevices()
        try {
            inputManager?.registerInputDeviceListener(this, null)
        } catch (_: Exception) {}
    }

    fun stop() {
        if (!isStarted) return
        isStarted = false
        try {
            inputManager?.unregisterInputDeviceListener(this)
        } catch (_: Exception) {}
    }

    override fun onInputDeviceAdded(deviceId: Int) = refreshConnectedDevices()
    override fun onInputDeviceRemoved(deviceId: Int) = refreshConnectedDevices()
    override fun onInputDeviceChanged(deviceId: Int) = refreshConnectedDevices()

    private fun refreshConnectedDevices() {
        val manager = inputManager ?: return
        var detectedName: String? = null
        for (id in manager.inputDeviceIds) {
            val device = manager.getInputDevice(id) ?: continue
            val nameLower = device.name.lowercase()
            val hasTouchpadOrMouse =
                (device.sources and InputDevice.SOURCE_TOUCHPAD) == InputDevice.SOURCE_TOUCHPAD ||
                        (device.sources and InputDevice.SOURCE_MOUSE) == InputDevice.SOURCE_MOUSE
            if (hasTouchpadOrMouse && !device.isVirtual &&
                (nameLower.contains("gear") || nameLower.contains("vr") ||
                        nameLower.contains("touchpad") || nameLower.contains("mouse") ||
                        nameLower.contains("samsung"))
            ) {
                detectedName = device.name
                break
            }
        }
        _detectedDeviceName.value = detectedName ?: "Side Trackpad + HID Ready"
    }

    fun handleTouchpadMotionEvent(event: MotionEvent, viewWidth: Int, viewHeight: Int): Boolean {
        val settings = prefsRepo.getSettings()
        if (!settings.gearVrTouchpadEnabled) return false

        val w = viewWidth.coerceAtLeast(100).toFloat()
        val h = viewHeight.coerceAtLeast(100).toFloat()

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                lastX = event.x
                lastY = event.y
                downTime = SystemClock.uptimeMillis()
                totalDistancePx = 0f
                scrollAccumX = 0f
                scrollAccumY = 0f
                return true
            }

            MotionEvent.ACTION_HOVER_MOVE -> {
                if (lastX != 0f || lastY != 0f) {
                    val dx = (event.x - lastX) / w
                    val dy = (event.y - lastY) / h
                    if (abs(dx) < 0.35f && abs(dy) < 0.35f) {
                        prefsRepo.moveCursorByDelta(dx, dy)
                    }
                }
                lastX = event.x
                lastY = event.y
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                val dxPx = event.x - lastX
                val dyPx = event.y - lastY
                lastX = event.x
                lastY = event.y
                totalDistancePx += hypot(dxPx, dyPx)

                val dxNorm = dxPx / w
                val dyNorm = dyPx / h

                when (settings.touchpadMode) {
                    VrSettings.TOUCHPAD_MODE_SCROLL -> {
                        scrollAccumX += dxPx
                        scrollAccumY += dyPx
                        val threshold = 48f
                        if (abs(scrollAccumY) >= threshold) {
                            val dir = if (scrollAccumY < 0) "SWIPE_UP" else "SWIPE_DOWN"
                            VrAccessibilityService.instance?.dispatchDirectionalSlide(dir)
                            scrollAccumY = 0f
                            onHapticFeedback(12L)
                        } else if (abs(scrollAccumX) >= threshold) {
                            val dir = if (scrollAccumX < 0) "SWIPE_LEFT" else "SWIPE_RIGHT"
                            VrAccessibilityService.instance?.dispatchDirectionalSlide(dir)
                            scrollAccumX = 0f
                            onHapticFeedback(12L)
                        }
                    }

                    VrSettings.TOUCHPAD_MODE_ZOOM_IPD -> {
                        if (abs(dyNorm) > 0.01f) {
                            prefsRepo.adjustScale(-dyNorm * 0.45f)
                        }
                        if (abs(dxNorm) > 0.015f) {
                            prefsRepo.adjustIpd(dxNorm * 0.12f)
                        }
                    }

                    else -> {
                        prefsRepo.moveCursorByDelta(dxNorm, dyNorm)
                    }
                }
                return true
            }

            MotionEvent.ACTION_SCROLL -> {
                val vScroll = event.getAxisValue(MotionEvent.AXIS_VSCROLL)
                if (abs(vScroll) > 0.05f) {
                    val dir = if (vScroll > 0) "SWIPE_DOWN" else "SWIPE_UP"
                    VrAccessibilityService.instance?.dispatchDirectionalSlide(dir)
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                val elapsed = SystemClock.uptimeMillis() - downTime
                if (elapsed < 280L && totalDistancePx < 18f) {
                    onHapticFeedback(30L)
                    val service = VrOverlayService.instance
                    if (service != null) {
                        service.triggerTouchpadClickAtCursor()
                    } else {
                        val s = prefsRepo.getSettings()
                        prefsRepo.setCursorClicking(true)
                        MainActivity.dispatchInAppTouchAtNormalized(s.cursorX, s.cursorY)
                        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                            prefsRepo.setCursorClicking(false)
                        }, 200L)
                    }
                }
                return true
            }
        }
        return false
    }

    companion object {
        private val _detectedDeviceName = MutableStateFlow("Side Trackpad + HID Ready")
        val detectedDeviceName: StateFlow<String> = _detectedDeviceName.asStateFlow()
    }
}
