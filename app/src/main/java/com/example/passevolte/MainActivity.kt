package com.example.passevolte

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat

/**
 * Abrir o app = ligar. Se está tudo configurado, ele liga o serviço e fecha sozinho.
 * A tela só aparece na primeira vez, para dar as permissões.
 */
class MainActivity : Activity() {

    private lateinit var msg: TextView
    private lateinit var btnAcc: Button
    private lateinit var btnInfo: Button
    private var askedMic = false

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(64), dp(24), dp(24))
        }
        col.addView(TextView(this).apply {
            text = "🎙️ Passe e Volte"; textSize = 26f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, 0, 0, dp(16))
        })
        msg = TextView(this).apply { textSize = 16f; setPadding(0, 0, 0, dp(20)) }
        col.addView(msg)
        btnAcc = Button(this).apply {
            text = "Abrir Acessibilidade"
            setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        }
        btnInfo = Button(this).apply {
            text = "Está bloqueado? Abrir informações do app"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            }
        }
        col.addView(btnAcc)
        col.addView(btnInfo)
        setContentView(col)
    }

    override fun onResume() {
        super.onResume()
        proceed()
    }

    private fun hasMic() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED

    private fun accOn(): Boolean {
        val s = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            ?: return false
        return s.contains("$packageName/") && s.contains("ControlService")
    }

    private fun show(text: String, acc: Boolean, info: Boolean) {
        msg.text = text
        btnAcc.visibility = if (acc) View.VISIBLE else View.GONE
        btnInfo.visibility = if (info) View.VISIBLE else View.GONE
    }

    private fun proceed() {
        if (!hasMic()) {
            if (!askedMic) {
                askedMic = true
                val perms = mutableListOf(Manifest.permission.RECORD_AUDIO)
                if (Build.VERSION.SDK_INT >= 33) perms.add(Manifest.permission.POST_NOTIFICATIONS)
                requestPermissions(perms.toTypedArray(), 1)
                show("Permita o microfone na janela que apareceu.", acc = false, info = false)
            } else {
                show("O microfone é necessário. Toque no botão, vá em Permissões e permita o Microfone.",
                    acc = false, info = true)
            }
            return
        }
        if (!accOn()) {
            show("Falta só uma coisa, e é somente nesta primeira vez:\n\n" +
                    "1. Toque em \"Abrir Acessibilidade\".\n" +
                    "2. Escolha \"Passe e Volte\" e ligue.\n\n" +
                    "Se estiver bloqueado (cinza), toque no outro botão, abra o menu ⋮ no canto " +
                    "e escolha \"Permitir configurações restritas\".",
                acc = true, info = true)
            return
        }
        if (!AppState.running) {
            ContextCompat.startForegroundService(this, Intent(this, ListenService::class.java))
        }
        Toast.makeText(this, "Passe e Volte ligado ✅ Abra o Instagram ou o YouTube", Toast.LENGTH_LONG).show()
        finish()
    }

    override fun onRequestPermissionsResult(code: Int, p: Array<out String>, r: IntArray) {
        super.onRequestPermissionsResult(code, p, r)
        proceed()
    }
}
