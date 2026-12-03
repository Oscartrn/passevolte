package com.example.passevolte

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

class ListenService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var listening = false
    private var destroyed = false
    private var lastAction = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        AppState.running = true
        startAsForeground()
        recognizer = SpeechRecognizer.createSpeechRecognizer(this).also {
            it.setRecognitionListener(listener)
        }
        tick()
    }

    override fun onDestroy() {
        destroyed = true
        AppState.running = false
        handler.removeCallbacksAndMessages(null)
        recognizer?.destroy()
        super.onDestroy()
    }

    private fun startAsForeground() {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel("voz", "Comandos de voz", NotificationManager.IMPORTANCE_LOW)
        )
        val n = Notification.Builder(this, "voz")
            .setContentTitle("Passe e Volte ativo")
            .setContentText("Aguardando você abrir Instagram ou YouTube")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(1, n)
        }
    }

    // Verifica a cada 400 ms: se um app suportado está aberto, escuta; senão, fica em espera.
    private fun tick() {
        if (destroyed) return
        val supported = Supported.apps.containsKey(AppState.currentPackage) &&
                ControlService.instance != null
        if (supported && !listening) {
            startListening()
        } else if (!supported && listening) {
            recognizer?.cancel()
            listening = false
        }
        handler.postDelayed({ tick() }, 400)
    }

    private fun startListening() {
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        }
        listening = true
        recognizer?.startListening(i)
    }

    private fun handleResults(b: Bundle?, final: Boolean) {
        val list = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
        var cmd: Cmd? = null
        for (t in list) { cmd = Parser.parse(t); if (cmd != null) break }
        val now = System.currentTimeMillis()
        if (cmd != null && now - lastAction > 1000) {
            lastAction = now
            ControlService.instance?.perform(cmd)
            recognizer?.cancel()   // limpa o texto e reinicia no próximo tick
            listening = false
        } else if (final) {
            listening = false
        }
    }

    private val listener = object : RecognitionListener {
        override fun onPartialResults(partialResults: Bundle?) = handleResults(partialResults, false)
        override fun onResults(results: Bundle?) = handleResults(results, true)
        override fun onError(error: Int) { listening = false }
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(eventType: Int, params: Bundle?) {}
    }
}
