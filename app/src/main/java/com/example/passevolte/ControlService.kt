package com.example.passevolte

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.text.Normalizer

class ControlService : AccessibilityService() {

    companion object {
        @Volatile var instance: ControlService? = null
    }

    private val main = Handler(Looper.getMainLooper())

    override fun onServiceConnected() {
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        // Ignora a barra de status e o teclado, que não são "apps abertos".
        if (pkg == "com.android.systemui" || pkg.contains("inputmethod")) return
        AppState.currentPackage = pkg
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    /** Executa o comando e devolve um texto curto dizendo o que foi feito (aparece na notificação). */
    fun perform(cmd: Cmd): String {
        val pkg = AppState.currentPackage
        val mode = Supported.apps[pkg] ?: return "app não suportado"
        return when (cmd) {
            Cmd.NEXT, Cmd.PREV ->
                if (mode == Mode.MUSIC) {
                    mediaKey(if (cmd == Cmd.NEXT) KeyEvent.KEYCODE_MEDIA_NEXT else KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                    "botão de mídia"
                } else swipe(cmd)
            Cmd.TOGGLE ->
                if (pkg == "com.instagram.android") tap()
                else { mediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE); "pausar/tocar" }
            Cmd.SOUND ->
                if (mode == Mode.FEED) unmute() else "sem efeito aqui"
        }
    }

    // ---------- Gestos ----------

    private fun swipe(cmd: Cmd): String {
        val dm = resources.displayMetrics
        val x = dm.widthPixels / 2f
        val low = dm.heightPixels * 0.78f
        val high = dm.heightPixels * 0.22f
        val path = Path()
        if (cmd == Cmd.NEXT) { path.moveTo(x, low); path.lineTo(x, high) }   // para cima
        else { path.moveTo(x, high); path.lineTo(x, low) }                   // para baixo
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 180))
            .build()
        val cb = object : GestureResultCallback() {
            override fun onCancelled(gestureDescription: GestureDescription?) {
                scrollNode(cmd) // plano B se o gesto for cancelado
            }
        }
        val ok = dispatchGesture(g, cb, main)
        if (!ok) return if (scrollNode(cmd)) "rolagem" else "falhou"
        return "deslizar"
    }

    private fun tap(): String {
        val dm = resources.displayMetrics
        val path = Path().apply { moveTo(dm.widthPixels / 2f, dm.heightPixels * 0.4f) }
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 60))
            .build()
        return if (dispatchGesture(g, null, null)) "toque na tela" else "falhou"
    }

    // ---------- Rolagem pela árvore de acessibilidade (plano B) ----------

    private fun scrollNode(cmd: Cmd): Boolean {
        val root = rootInActiveWindow ?: return false
        var best: AccessibilityNodeInfo? = null
        var bestArea = 0
        val r = Rect()
        fun walk(n: AccessibilityNodeInfo?) {
            if (n == null) return
            if (n.isScrollable) {
                n.getBoundsInScreen(r)
                val a = r.width() * r.height()
                if (a > bestArea) { bestArea = a; best = n }
            }
            for (i in 0 until n.childCount) walk(n.getChild(i))
        }
        walk(root)
        val action = if (cmd == Cmd.NEXT) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
        else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        return best?.performAction(action) ?: false
    }

    // ---------- Botões de mídia ----------

    private fun mediaKey(code: Int) {
        val am = getSystemService(AUDIO_SERVICE) as AudioManager
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }

    // ---------- Som (ativar áudio do Instagram/YouTube) ----------

    private fun norm(s: String) =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")

    // true = mudo, false = com som, null = não parece botão de som
    private fun audioState(raw: String): Boolean? {
        val n = norm(raw)
        if (n.isEmpty() || n.length > 40) return null
        if (!(n.contains("audio") || n.contains("som") || n.contains("sound") || n.contains("mute"))) return null
        val muted = n.contains("desativado") || n.contains("desligado") || n.contains("is muted") ||
                n.contains("audio off") || n.contains("unmute") ||
                (n.contains("ativar") && !n.contains("desativar"))
        if (muted) return true
        val sound = n.contains("desativar") || n.contains("silenciar") || n.contains("ativado") ||
                n.contains("audio on") || n.contains("turn off") || n.contains("mute")
        return if (sound) false else null
    }

    private fun unmute(): String {
        val root = rootInActiveWindow
        if (root != null) {
            var found: AccessibilityNodeInfo? = null
            var state: Boolean? = null
            fun walk(n: AccessibilityNodeInfo?) {
                if (n == null || found != null) return
                val label = n.contentDescription?.toString() ?: n.text?.toString() ?: ""
                val s = audioState(label)
                if (s != null) { found = n; state = s; return }
                for (i in 0 until n.childCount) walk(n.getChild(i))
            }
            walk(root)
            val node = found
            if (node != null) {
                if (state == false) return "já estava com som"
                var t: AccessibilityNodeInfo? = node
                while (t != null && !t.isClickable) t = t.parent
                if (t != null && t.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return "som ativado"
            }
        }
        // Plano B: sobe o volume um nível; o Instagram reativa o som ao notar a mudança.
        val am = getSystemService(AUDIO_SERVICE) as AudioManager
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        if (cur >= max) {
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, 0)
            main.postDelayed({
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, 0)
            }, 150)
        } else {
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, 0)
        }
        return "volume +1"
    }
}
