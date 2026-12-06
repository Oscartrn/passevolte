package com.example.passevolte

import java.text.Normalizer

// FEED = Instagram e YouTube (rolagem vertical). MUSIC = YouTube Music (botões de mídia).
enum class Mode { FEED, MUSIC }
enum class Cmd { NEXT, PREV, TOGGLE, SOUND }

object Supported {
    // Para adicionar outro app, inclua o nome do pacote aqui.
    val apps = mapOf(
        "com.instagram.android" to Mode.FEED,
        "com.google.android.youtube" to Mode.FEED,
        "com.google.android.apps.youtube.music" to Mode.MUSIC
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
                "parar", "pare", "pausar", "continuar" -> Cmd.TOGGLE
                "som", "audio" -> Cmd.SOUND
                else -> null
            }
        }

    fun label(c: Cmd) = when (c) {
        Cmd.NEXT -> "passe"
        Cmd.PREV -> "volte"
        Cmd.TOGGLE -> "parar"
        Cmd.SOUND -> "som"
    }
}
