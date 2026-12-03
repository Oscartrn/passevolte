package com.example.passevolte

import java.text.Normalizer

enum class Mode { SWIPE, MEDIA_KEYS }
enum class Cmd { NEXT, PREV }

object Supported {
    // Para adicionar outro app, inclua o nome do pacote aqui.
    val apps = mapOf(
        "com.instagram.android" to Mode.SWIPE,                 // Reels
        "com.google.android.youtube" to Mode.SWIPE,            // Shorts
        "com.google.android.apps.youtube.music" to Mode.MEDIA_KEYS
    )
}

object AppState {
    @Volatile var currentPackage: String = ""
    @Volatile var running: Boolean = false
}

object Parser {
    private fun norm(s: String) =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")

    // Devolve todos os comandos encontrados, na ordem em que foram falados.
    fun all(text: String): List<Cmd> =
        norm(text).split(Regex("[^a-z]+")).mapNotNull {
            when (it) {
                "passe", "passa", "proximo" -> Cmd.NEXT
                "volte", "volta", "anterior" -> Cmd.PREV
                else -> null
            }
        }
}
