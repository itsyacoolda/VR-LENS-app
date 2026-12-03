package com.example.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Path
import android.media.AudioManager
import android.os.Build
import android.provider.Settings
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import com.example.data.VrPreferencesRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * AccessibilityService providing:
 * 1. Trusted TYPE_ACCESSIBILITY_OVERLAY WindowManager context (bypasses Android 12+ untrusted touch blocking).
 * 2. Real GestureDescription tap & swipe injection at the 3D VR reticle / cursor coordinates.
 * 3. Hardware Gear VR Home / Back / Volume button actions inside any app.
 */
class VrAccessibilityService : AccessibilityService() {

    private val tag = "VrAccessibilityService"

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _isConnected.value = true
        Log.i(tag, "VrAccessibilityService connected (Trusted Touch & Gesture Dispatch active)")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Not inspecting third-party window content; service is solely used for trusted VR overlay & gestures.
    }

    override fun onInterrupt() {
        Log.w(tag, "VrAccessibilityService interrupted")
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        if (instance === this) {
            instance = null
        }
        _isConnected.value = false
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (instance === this) {
            instance = null
        }
        _isConnected.value = false
        super.onDestroy()
    }

    fun getTrustedWindowManager(): WindowManager {
        return getSystemService(Context.WINDOW_SERVICE) as WindowManager
    }

    private fun getScreenDimensions(): Pair<Int, Int> {
        val wm = getTrustedWindowManager()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            Pair(bounds.width().coerceAtLeast(100), bounds.height().coerceAtLeast(100))
        } else {
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(dm)
            Pair(dm.widthPixels.coerceAtLeast(100), dm.heightPixels.coerceAtLeast(100))
        }
    }

    fun dispatchTapAtCursor() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return
        val prefs = VrPreferencesRepository.getInstance(applicationContext)
        val settings = prefs.getSettings()
        val (w, h) = getScreenDimensions()
        val x = (settings.cursorX * w).coerceIn(8f, (w - 8).toFloat())
        val y = (settings.cursorY * h).coerceIn(8f, (h - 8).toFloat())

        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 45L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        dispatchGesture(gesture, null, null)
    }

    fun dispatchDirectionalSlide(direction: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return
        val (w, h) = getScreenDimensions()
        val cx = w * 0.5f
        val cy = h * 0.5f
        val spanX = w * 0.25f
        val spanY = h * 0.25f

        val (startX, startY, endX, endY) = when (direction.uppercase()) {
            "SWIPE_LEFT" -> listOf(cx + spanX, cy, cx - spanX, cy)
            "SWIPE_RIGHT" -> listOf(cx - spanX, cy, cx + spanX, cy)
            "SWIPE_UP" -> listOf(cx, cy + spanY, cx, cy - spanY)
            "SWIPE_DOWN" -> listOf(cx, cy - spanY, cx, cy + spanY)
            else -> return
        }

        val path = Path().apply {
            moveTo(startX, startY)
            lineTo(endX, endY)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 220L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        dispatchGesture(gesture, null, null)
    }

    fun triggerHomeButton() {
        performGlobalAction(GLOBAL_ACTION_HOME)
        VrPreferencesRepository.getInstance(applicationContext)
            .setLastHardwareButtonEvent("🏠 Gear VR Home Button ➔ Returned Home")
    }

    fun triggerBackButton() {
        performGlobalAction(GLOBAL_ACTION_BACK)
        VrPreferencesRepository.getInstance(applicationContext)
            .setLastHardwareButtonEvent("🔙 Gear VR Back Button ➔ Navigated Back")
    }

    fun handleVolumeUpButton(
        mode: Int = VrPreferencesRepository.getInstance(applicationContext).getSettings().volumeButtonsMode
    ) {
        val prefs = VrPreferencesRepository.getInstance(applicationContext)
        when (mode) {
            0 -> {
                prefs.setLastHardwareButtonEvent("🔊 Gear VR Vol+ ➔ Clicked at Center Dot!")
                dispatchTapAtCursor()
            }
            1 -> {
                prefs.adjustScale(+0.04f)
                prefs.setLastHardwareButtonEvent("🔊 Gear VR Vol+ ➔ Spatial Zoom In (+4%)")
            }
            else -> {
                val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                am?.adjustStreamVolume(
                    AudioManager.STREAM_MUSIC,
                    AudioManager.ADJUST_RAISE,
                    AudioManager.FLAG_SHOW_UI
                )
                prefs.setLastHardwareButtonEvent("🔊 Gear VR Vol+ ➔ Media Volume Up")
            }
        }
    }

    fun handleVolumeDownButton(
        mode: Int = VrPreferencesRepository.getInstance(applicationContext).getSettings().volumeButtonsMode
    ) {
        val prefs = VrPreferencesRepository.getInstance(applicationContext)
        when (mode) {
            0 -> {
                prefs.setLastHardwareButtonEvent("🔉 Gear VR Vol- ➔ Scrolled App Down")
                dispatchDirectionalSlide("SWIPE_UP")
            }
            1 -> {
                prefs.adjustScale(-0.04f)
                prefs.setLastHardwareButtonEvent("🔉 Gear VR Vol- ➔ Spatial Zoom Out (-4%)")
            }
            else -> {
                val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                am?.adjustStreamVolume(
                    AudioManager.STREAM_MUSIC,
                    AudioManager.ADJUST_LOWER,
                    AudioManager.FLAG_SHOW_UI
                )
                prefs.setLastHardwareButtonEvent("🔉 Gear VR Vol- ➔ Media Volume Down")
            }
        }
    }

    companion object {
        @Volatile
        var instance: VrAccessibilityService? = null
            private set

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        fun isAccessibilityServiceEnabled(context: Context): Boolean {
            if (instance != null) return true
            return try {
                val enabledServices = Settings.Secure.getString(
                    context.contentResolver,
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
                ) ?: return false
                val targetName = "${context.packageName}/${VrAccessibilityService::class.java.name}"
                val shortName = "${context.packageName}/.service.VrAccessibilityService"
                enabledServices.split(':').any {
                    it.equals(targetName, ignoreCase = true) || it.equals(shortName, ignoreCase = true)
                }
            } catch (_: Exception) {
                false
            }
        }
    }
}
