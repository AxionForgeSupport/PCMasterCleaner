package com.erick.pcmc2

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Idioma de la interfaz. El texto del programa está escrito en español; [tr] lo pasa al inglés cuando se elige
 * English (frase exacta primero; si trae números o nombres, por plantilla). Lo que no tenga traducción se ve en español.
 */
object I18n {
    var lang by mutableStateOf(Config.get("lang", "es"))
        private set

    fun setLang(l: String, save: Boolean = true) { lang = if (l == "en") "en" else "es"; if (save) Config.set("lang", lang) }

    val isEn get() = lang == "en"

    private val exact: Map<String, String> by lazy { EN_EXACT + EN_EXTRA }
    private val templates: List<Pair<Regex, String>> by lazy { EN_TEMPLATES.map { Regex("^" + it.first + "$", RegexOption.DOT_MATCHES_ALL) to it.second } }
    private val cache = HashMap<String, String>()

    fun tr(s: String): String {
        if (lang != "en" || s.isEmpty()) return s
        cache[s]?.let { return it }
        val r = translate(s)
        if (cache.size < 5000) cache[s] = r
        return r
    }

    private fun translate(s: String): String {
        exact[s]?.let { return it }
        if (s.contains('\n')) return s.split('\n').joinToString("\n") { translate(it) }
        for ((re, out) in templates) {
            val m = re.find(s) ?: continue
            var res = out
            for (i in 1 until m.groupValues.size) res = res.replace("{$i}", translate(m.groupValues[i]))
            return res
        }
        // frases con « » o separadas por « · »
        if (s.contains(" · ")) return s.split(" · ").joinToString(" · ") { translate(it) }
        return s
    }
}

fun tr(s: String): String = I18n.tr(s)
