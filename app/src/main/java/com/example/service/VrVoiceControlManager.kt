package com.example.service

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import com.example.data.VrPreferencesRepository

/**
 * Hands-free VR voice command controller backed by Android SpeechRecognizer
 * plus direct command parsing for instant headset control.
 */
class VrVoiceControlManager(
    private val context: Context,
    private val onHapticFeedback: (Long) -> Unit = {},
    private val onClickCenterDot: () -> Unit = {},
    private val onPlayPauseToggle: () -> Unit = {}
) {
    private val prefsRepo = VrPreferencesRepository.getInstance(context)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null
    private var isListeningActive = false

    fun updateFromSettings() {
        val settings = prefsRepo.getSettings()
        if (settings.voiceControlEnabled) {
            startListeningIfPermitted()
        } else {
            stopListening()
        }
    }

    private fun startListeningIfPermitted() {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            prefsRepo.setVoiceStatus(
                isListening = false,
                commandText = "Mic permission required for hands-free voice listening"
            )
            return
        }

        mainHandler.post {
            if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                prefsRepo.setVoiceStatus(isListening = false, commandText = "Speech service unavailable on device")
                return@post
            }
            if (speechRecognizer == null) {
                speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                    setRecognitionListener(object : RecognitionListener {
                        override fun onReadyForSpeech(params: Bundle?) {
                            prefsRepo.setVoiceStatus(isListening = true)
                        }
                        override fun onBeginningOfSpeech() {}
                        override fun onRmsChanged(rmsdB: Float) {}
                        override fun onBufferReceived(buffer: ByteArray?) {}
                        override fun onEndOfSpeech() {
                            prefsRepo.setVoiceStatus(isListening = false)
                        }
                        override fun onError(error: Int) {
                            prefsRepo.setVoiceStatus(isListening = false)
                            if (prefsRepo.getSettings().voiceControlEnabled && isListeningActive) {
                                mainHandler.postDelayed({ restartRecognizer() }, 600L)
                            }
                        }
                        override fun onResults(results: Bundle?) {
                            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            val phrase = matches?.firstOrNull()
                            if (!phrase.isNullOrBlank()) {
                                executeVoiceCommand(phrase)
                            }
                            if (prefsRepo.getSettings().voiceControlEnabled && isListeningActive) {
                                mainHandler.postDelayed({ restartRecognizer() }, 350L)
                            }
                        }
                        override fun onPartialResults(partialResults: Bundle?) {}
                        override fun onEvent(eventType: Int, params: Bundle?) {}
                    })
                }
            }
            isListeningActive = true
            restartRecognizer()
        }
    }

    private fun restartRecognizer() {
        if (!isListeningActive || !prefsRepo.getSettings().voiceControlEnabled) return
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        }
        try {
            speechRecognizer?.startListening(intent)
        } catch (_: Exception) {}
    }

    private fun stopListening() {
        isListeningActive = false
        mainHandler.post {
            try {
                speechRecognizer?.stopListening()
                speechRecognizer?.destroy()
            } catch (_: Exception) {}
            speechRecognizer = null
            prefsRepo.setVoiceStatus(isListening = false)
        }
    }

    fun executeVoiceCommand(phrase: String) {
        val cmd = phrase.trim().lowercase()
        onHapticFeedback(25L)
        val a11y = VrAccessibilityService.instance

        val feedback = when {
            cmd.contains("click") || cmd.contains("tap") || cmd.contains("select") -> {
                onClickCenterDot()
                "🎙️ \"$phrase\" ➔ Clicked at Cursor"
            }
            cmd.contains("play") || cmd.contains("pause") -> {
                onPlayPauseToggle()
                "🎙️ \"$phrase\" ➔ Toggled Play / Pause"
            }
            cmd.contains("home") -> {
                a11y?.triggerHomeButton()
                "🎙️ \"$phrase\" ➔ Returned Home"
            }
            cmd.contains("back") -> {
                a11y?.triggerBackButton()
                "🎙️ \"$phrase\" ➔ Navigated Back"
            }
            cmd.contains("recenter") || cmd.contains("center") -> {
                prefsRepo.recenterCursor()
                VrOverlayService.instance?.recenterHeadPose()
                "🎙️ \"$phrase\" ➔ Recentered Forward View"
            }
            cmd.contains("swipe left") || cmd.contains("left") -> {
                prefsRepo.moveCursorByDelta(-0.18f, 0f)
                a11y?.dispatchDirectionalSlide("SWIPE_LEFT")
                "🎙️ \"$phrase\" ➔ Swiped Left"
            }
            cmd.contains("swipe right") || cmd.contains("right") -> {
                prefsRepo.moveCursorByDelta(+0.18f, 0f)
                a11y?.dispatchDirectionalSlide("SWIPE_RIGHT")
                "🎙️ \"$phrase\" ➔ Swiped Right"
            }
            cmd.contains("scroll down") || cmd.contains("down") -> {
                a11y?.dispatchDirectionalSlide("SWIPE_UP")
                prefsRepo.moveCursorByDelta(0f, +0.14f)
                "🎙️ \"$phrase\" ➔ Scrolled Down"
            }
            cmd.contains("scroll up") || cmd.contains("up") -> {
                a11y?.dispatchDirectionalSlide("SWIPE_DOWN")
                prefsRepo.moveCursorByDelta(0f, -0.14f)
                "🎙️ \"$phrase\" ➔ Scrolled Up"
            }
            cmd.contains("zoom in") || cmd.contains("bigger") -> {
                prefsRepo.adjustScale(+0.05f)
                "🎙️ \"$phrase\" ➔ Zoomed In"
            }
            cmd.contains("zoom out") || cmd.contains("smaller") -> {
                prefsRepo.adjustScale(-0.05f)
                "🎙️ \"$phrase\" ➔ Zoomed Out"
            }
            cmd.contains("wide") || cmd.contains("youtube") -> {
                prefsRepo.setCinemaScreenWidth(3.15f)
                prefsRepo.setCinemaAspectRatio(1.777f)
                "🎙️ \"$phrase\" ➔ Wide Theater Screen"
            }
            else -> {
                "🎙️ Heard \"$phrase\""
            }
        }
        prefsRepo.setVoiceStatus(commandText = feedback)
        prefsRepo.setLastDetectedGesture(feedback)
    }

    fun release() {
        stopListening()
    }
}
