package com.example.passevolte

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat

class MainActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var toggle: Button

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(48), dp(20), dp(24))
        }
        fun text(s: String, size: Float, bold: Boolean = false) = TextView(this).apply {
            text = s; textSize = size
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, 0, 0, dp(12))
        }
        fun button(s: String, onClick: () -> Unit) = Button(this).apply {
            text = s; setOnClickListener { onClick() }
        }

        col.addView(text("🎙️ Passe e Volte", 26f, true))
        col.addView(text(
            "Abra o Instagram, o YouTube ou o YouTube Music. O app percebe que abriu e fica " +
            "ouvindo. Diga \"passe\" para avançar e \"volte\" para voltar.", 16f))

        col.addView(text("Passo 1", 14f, true))
        col.addView(button("Permitir microfone e notificações") { askPermissions() })

        col.addView(text("Passo 2", 14f, true).apply { setPadding(0, dp(12), 0, dp(12)) })
        col.addView(button("Ativar na Acessibilidade") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })

        col.addView(text("Passo 3", 14f, true).apply { setPadding(0, dp(12), 0, dp(12)) })
        toggle = button("Ligar") { toggleService() }
        col.addView(toggle)

        status = text("", 15f).apply { setPadding(0, dp(20), 0, 0); gravity = Gravity.START }
        col.addView(status)

        setContentView(ScrollView(this).apply { addView(col) })
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun hasMic() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED

    private fun askPermissions() {
        val perms = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= 33) perms.add(Manifest.permission.POST_NOTIFICATIONS)
        requestPermissions(perms.toTypedArray(), 1)
    }

    override fun onRequestPermissionsResult(code: Int, p: Array<out String>, r: IntArray) {
        super.onRequestPermissionsResult(code, p, r)
        refresh()
    }

    private fun toggleService() {
        val i = Intent(this, ListenService::class.java)
        if (AppState.running) {
            stopService(i)
        } else {
            if (!hasMic()) { askPermissions(); return }
            ContextCompat.startForegroundService(this, i)
        }
        Handler(Looper.getMainLooper()).postDelayed({ refresh() }, 400)
    }

    private fun refresh() {
        val acc = ControlService.instance != null
        toggle.text = if (AppState.running) "Desligar" else "Ligar"
        status.text = buildString {
            append(if (hasMic()) "✅ Microfone permitido\n" else "❌ Microfone não permitido\n")
            append(if (acc) "✅ Acessibilidade ativada\n" else "❌ Acessibilidade desativada\n")
            append(if (AppState.running) "✅ Ouvindo comandos" else "⏸ Desligado")
        }
    }
}
