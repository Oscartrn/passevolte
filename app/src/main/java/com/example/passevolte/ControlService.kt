package com.example.passevolte

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.media.AudioManager
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent

class ControlService : AccessibilityService() {

    companion object {
        @Volatile var instance: ControlService? = null
    }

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

    fun perform(cmd: Cmd) {
        when (Supported.apps[AppState.currentPackage]) {
            Mode.SWIPE -> swipe(cmd)
            Mode.MEDIA_KEYS -> mediaKey(cmd)
            null -> {}
        }
    }

    private fun swipe(cmd: Cmd) {
        val dm = resources.displayMetrics
        val x = dm.widthPixels / 2f
        val low = dm.heightPixels * 0.75f
        val high = dm.heightPixels * 0.25f
        val path = Path()
        if (cmd == Cmd.NEXT) { path.moveTo(x, low); path.lineTo(x, high) }   // desliza para cima
        else { path.moveTo(x, high); path.lineTo(x, low) }                   // desliza para baixo
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 220))
            .build()
        dispatchGesture(g, null, null)
    }

    private fun mediaKey(cmd: Cmd) {
        val am = getSystemService(AUDIO_SERVICE) as AudioManager
        val code = if (cmd == Cmd.NEXT) KeyEvent.KEYCODE_MEDIA_NEXT else KeyEvent.KEYCODE_MEDIA_PREVIOUS
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }
}
