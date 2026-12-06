package com.example.passevolte

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

/**
 * Escuta os comandos com o Vosk (reconhecimento offline). Diferente do SpeechRecognizer
 * do Android, ele não toma o foco de áudio, então não pausa a música nem faz "bip".
 */
class ListenService : Service() {

    companion object {
        private const val MODEL_NAME = "vosk-model-small-pt-0.3"
        private const val MODEL_URL = "https://alphacephei.com/vosk/models/$MODEL_NAME.zip"
        private const val GRAMMAR = "[\"passe\", \"volte\", \"parar\", \"som\", \"[unk]\"]"
        private const val WAITING = "Aguardando você abrir Instagram ou YouTube"
    }

    private val handler = Handler(Looper.getMainLooper())
    private var model: Model? = null
    private var recognizer: Recognizer? = null
    private var speech: SpeechService? = null
    private var destroyed = false
    @Volatile private var fired = 0
    @Volatile private var lastAction = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        AppState.running = true
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel("voz", "Comandos de voz", NotificationManager.IMPORTANCE_LOW)
        )
        val n = buildNotif("Preparando…")
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(1, n)
        }
        loadModelInBackground()
        tick()
    }

    override fun onDestroy() {
        destroyed = true
        AppState.running = false
        handler.removeCallbacksAndMessages(null)
        stopSpeech()
        try { recognizer?.close() } catch (e: Exception) {}
        try { model?.close() } catch (e: Exception) {}
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "STOP") stopSelf()
        return START_NOT_STICKY
    }

    private fun buildNotif(text: String): Notification {
        val stop = PendingIntent.getService(
            this, 0,
            Intent(this, ListenService::class.java).setAction("STOP"),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val action = Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel),
            "Desligar", stop
        ).build()
        return Notification.Builder(this, "voz")
            .setContentTitle("Passe e Volte")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setOngoing(true)
            .addAction(action)
            .build()
    }

    private fun setNotif(text: String) {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(1, buildNotif(text))
    }

    // ---------- Modelo de voz (baixa uma única vez, ~30 MB) ----------

    private fun loadModelInBackground() {
        Thread {
            try {
                val dir = File(filesDir, MODEL_NAME)
                if (!File(dir, "am").exists()) {
                    setNotif("Baixando modelo de voz (cerca de 30 MB)…")
                    download()
                }
                setNotif("Carregando modelo de voz…")
                val m = Model(dir.absolutePath)
                val r = Recognizer(m, 16000f, GRAMMAR)
                handler.post {
                    if (destroyed) {
                        try { r.close(); m.close() } catch (e: Exception) {}
                    } else {
                        model = m
                        recognizer = r
                        setNotif(WAITING)
                    }
                }
            } catch (e: Exception) {
                setNotif("Falha ao preparar a voz. Verifique a internet e ligue de novo.")
            }
        }.start()
    }

    private fun download() {
        val tmp = File(filesDir, "model_tmp")
        tmp.deleteRecursively()
        tmp.mkdirs()
        val conn = URL(MODEL_URL).openConnection() as HttpURLConnection
        conn.connectTimeout = 15000
        conn.readTimeout = 30000
        ZipInputStream(conn.inputStream.buffered()).use { zis ->
            var e = zis.nextEntry
            while (e != null) {
                val out = File(tmp, e.name)
                if (!out.canonicalPath.startsWith(tmp.canonicalPath)) throw SecurityException("zip")
                if (e.isDirectory) {
                    out.mkdirs()
                } else {
                    out.parentFile?.mkdirs()
                    out.outputStream().use { zis.copyTo(it) }
                }
                e = zis.nextEntry
            }
        }
        val dest = File(filesDir, MODEL_NAME)
        dest.deleteRecursively()
        if (!File(tmp, MODEL_NAME).renameTo(dest)) throw IOException("renomear")
        tmp.deleteRecursively()
    }

    // ---------- Escuta ----------

    // A cada 400 ms: app suportado aberto -> escuta; senão -> espera.
    private fun tick() {
        if (destroyed) return
        val supported = Supported.apps.containsKey(AppState.currentPackage) &&
                ControlService.instance != null
        if (supported && recognizer != null && speech == null) {
            startSpeech()
        } else if (!supported && speech != null) {
            stopSpeech()
        }
        handler.postDelayed({ tick() }, 400)
    }

    private fun startSpeech() {
        val r = recognizer ?: return
        try {
            r.reset()
            fired = 0
            val s = SpeechService(r, 16000f)
            s.startListening(listener)
            speech = s
        } catch (e: Exception) {
            speech = null
        }
    }

    private fun stopSpeech() {
        speech?.let {
            try { it.stop(); it.shutdown() } catch (e: Exception) {}
        }
        speech = null
    }

    private fun onText(json: String?, key: String, final: Boolean) {
        val text = try { JSONObject(json ?: "").optString(key) } catch (e: Exception) { "" }
        val cmds = Parser.all(text)
        // Só age em comandos novos da frase atual, para não repetir.
        if (cmds.size > fired) {
            fired = cmds.size
            val now = System.currentTimeMillis()
            if (now - lastAction > 600) {
                lastAction = now
                val c = cmds.last()
                handler.post {
                    val result = ControlService.instance?.perform(c) ?: "acessibilidade desligada"
                    setNotif("Ouvi \"${Parser.label(c)}\" → $result")
                }
            }
        }
        if (final) fired = 0
    }

    private val listener = object : RecognitionListener {
        override fun onPartialResult(hypothesis: String?) = onText(hypothesis, "partial", false)
        override fun onResult(hypothesis: String?) = onText(hypothesis, "text", true)
        override fun onFinalResult(hypothesis: String?) {}
        override fun onError(exception: Exception?) { handler.post { stopSpeech() } }
        override fun onTimeout() {}
    }
}
