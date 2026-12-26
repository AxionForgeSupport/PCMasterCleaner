package com.erick.pcmc2

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.net.HttpURLConnection
import java.net.URI

/**
 * Aviso de versión nueva. Pregunta a GitHub (solo lectura, sin datos tuyos) cuál es la última «release» del repositorio.
 * Si es más nueva que esta versión, sale el botón «Actualizar» en la barra de arriba; al pulsarlo se abre la página de
 * esa versión en el navegador. Nada se descarga ni se instala solo. Se apaga en Configuración > Privacidad y datos.
 */
object Updater {
    const val REPO = "AxionForgeSupport/PCMasterCleaner"
    const val KEY = "update_check"
    class Info(val version: String, val url: String)

    var available by mutableStateOf<Info?>(null)
        private set

    fun enabled() = Config.get(KEY, "1") != "0"

    fun check() {
        if (!enabled()) { available = null; return }
        try {
            val c = URI("https://api.github.com/repos/$REPO/releases/latest").toURL().openConnection() as HttpURLConnection
            c.connectTimeout = 6000; c.readTimeout = 6000
            c.setRequestProperty("Accept", "application/vnd.github+json")
            c.setRequestProperty("User-Agent", "PCMasterCleaner")
            if (c.responseCode != 200) return        // 404 = todavía no hay ninguna versión publicada
            val body = c.inputStream.bufferedReader().readText()
            val tag = Regex(""""tag_name"\s*:\s*"([^"]+)"""").find(body)?.groupValues?.get(1) ?: return
            val url = Regex(""""html_url"\s*:\s*"(https://github\.com/[^"]+/releases/[^"]+)"""").find(body)?.groupValues?.get(1)
                ?: "https://github.com/$REPO/releases/latest"
            if (newer(tag, APP_VERSION)) available = Info(tag.removePrefix("v").removePrefix("V"), url)
        } catch (_: Exception) {}
    }

    fun newer(tag: String, cur: String): Boolean {
        fun parts(s: String) = s.trim().removePrefix("v").removePrefix("V").split('.', '-', '+').map { it.toIntOrNull() ?: 0 }
        val a = parts(tag); val b = parts(cur)
        for (i in 0 until maxOf(a.size, b.size)) { val x = a.getOrElse(i) { 0 }; val y = b.getOrElse(i) { 0 }; if (x != y) return x > y }
        return false
    }

    fun open() { available?.let { try { java.awt.Desktop.getDesktop().browse(URI(it.url)) } catch (_: Exception) {} } }
}
