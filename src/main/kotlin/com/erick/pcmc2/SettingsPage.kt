package com.erick.pcmc2

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.system.exitProcess

// ------------------------------------------------------------------------------------------ CONFIGURACIÓN
// Pestañas como en la app vieja: Apariencia, Limpieza automática, Privacidad y datos, Apoyo.
// (La pestaña «Actualizaciones» de la vieja no existe aquí: esta versión no se conecta a internet.)
val SETTINGS_TABS = listOf("apariencia" to "Apariencia", "limpieza" to "Limpieza automática", "privacidad" to "Privacidad y datos", "apoyo" to "Apoyo")
object SettingsTab { var current by mutableStateOf("apariencia") }   // se recuerda al salir y volver a Configuración

@Composable
fun Toggle(on: Boolean, onChange: (Boolean) -> Unit) {
    val p = LocalPalette.current
    val x by animateDpAsState(if (on) 24.dp else 2.dp, tween(150))
    Box(Modifier.size(46.dp, 24.dp).clip(CircleShape).background(if (on) p.accent else p.border).clickable { onChange(!on) }) {
        Box(Modifier.offset(x, 2.dp).size(20.dp).clip(CircleShape).background(Color.White))
    }
}

/** Barra de opciones en una cápsula: la elegida lleva el color de acento (como la _Barra de la vieja). */
@Composable
fun Seg(values: List<String>, selected: Int, itemWidth: Dp = 130.dp, tab: Boolean = false, onSelect: (Int) -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.clip(RoundedCornerShape(10.dp)).background(p.card2).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        values.forEachIndexed { i, v ->
            val sel = i == selected
            Hit(Modifier.width(itemWidth).height(36.dp), RoundedCornerShape(8.dp), if (sel) (if (tab) p.tab else p.accent) else Color.Transparent, if (sel) (if (tab) p.tab else p.accent) else p.border, onClick = { onSelect(i) }) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { T(v, 13, if (sel) (if (tab) p.text else p.onAccent) else p.text, bold = true, maxLines = 1) }
            }
        }
    }
}

/** Menú desplegable (Día, Hora, Minuto). */
@Composable
fun Drop(values: List<String>, current: String, width: Dp, onSelect: (Int) -> Unit) {
    val p = LocalPalette.current
    var open by remember { mutableStateOf(false) }
    val dens = LocalDensity.current
    Box {
        Hit(Modifier.width(width).height(36.dp), RoundedCornerShape(8.dp), p.card2, p.border, onClick = { open = true }) {
            T(current, 13, p.text, maxLines = 1, modifier = Modifier.weight(1f).padding(start = 12.dp))
            Box(Modifier.width(30.dp).fillMaxHeight().background(p.accent), contentAlignment = Alignment.Center) { Glyph(G_DOWN, 10, p.onAccent) }
        }
        if (open) Popup(alignment = Alignment.TopStart, offset = IntOffset(0, with(dens) { 40.dp.roundToPx() }), onDismissRequest = { open = false }, properties = PopupProperties(focusable = true)) {
            Column(Modifier.width(width).heightIn(max = 250.dp).clip(RoundedCornerShape(8.dp)).background(p.card).border(1.dp, p.border, RoundedCornerShape(8.dp)).verticalScroll(rememberScrollState())) {
                values.forEachIndexed { i, v ->
                    Hit(Modifier.fillMaxWidth().height(32.dp), RectangleShape, if (v == current) p.card2 else Color.Transparent, p.card2, onClick = { open = false; onSelect(i) }) { T(v, 13, p.text, maxLines = 1, modifier = Modifier.padding(start = 12.dp)) }
                }
            }
        }
    }
}

@Composable
private fun SCard(title: String, subtitle: String = "", content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPalette.current
    Card(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        T(title, 17, p.text, bold = true)
        if (subtitle.isNotEmpty()) T(subtitle, 12, p.muted, modifier = Modifier.padding(top = 2.dp, bottom = 10.dp)) else Spacer(Modifier.height(8.dp))
        content()
    }
}

@Composable
fun SettingsPage(themeId: String, onTheme: (String) -> Unit, restoreOn: Boolean, onRestore: (Boolean) -> Unit, admin: Boolean, vidrio: Boolean, onVidrio: (Boolean) -> Unit) {
    val p = LocalPalette.current
    val scope = rememberCoroutineScope()
    var msg by remember { mutableStateOf("") }
    var showPrivacy by remember { mutableStateOf(false) }
    var confirmAuto by remember { mutableStateOf<(() -> Unit)?>(null) }
    var noticeOn by remember { mutableStateOf(adminNoticeOn()) }
    var updOn by remember { mutableStateOf(Updater.enabled()) }
    val tab = SettingsTab.current

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            PageTitle("Configuración", "Elige el idioma y los colores del programa. Los cambios se aplican al instante y se guardan para la próxima vez.")
            Seg(SETTINGS_TABS.map { tr(it.second) }, SETTINGS_TABS.indexOfFirst { it.first == tab }.coerceAtLeast(0), 190.dp, tab = true) { SettingsTab.current = SETTINGS_TABS[it].first }
            Spacer(Modifier.height(10.dp))
            Box(Modifier.weight(1f)) {
                ScrollPage {
                    when (tab) {
                        "apariencia" -> {
                            SCard("Idioma / Language", "Idioma de todos los textos del programa.") {
                                Seg(listOf("Español", "English"), if (I18n.isEn) 1 else 0, 150.dp) { I18n.setLang(if (it == 1) "en" else "es") }
                            }
                            SCard("Tema", "Colores y menú de la ventana: cada tema navega distinto.") {
                                PICKER_THEMES.chunked(3).forEach { rowThemes ->
                                    Row(Modifier.padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        rowThemes.forEach { t ->
                                            val sel = t.id == themeId || (t.id == "glass" && themeId == "liquid")
                                            val preview = solidFallback(t)
                                            Column(
                                                Modifier.clip(RoundedCornerShape(12.dp)).background(p.card2).border(if (sel) 2.dp else 1.dp, if (sel) p.accent else p.border, RoundedCornerShape(12.dp))
                                                    .clickable { onTheme(t.id) }.padding(8.dp).width(150.dp),
                                            ) {
                                                Box(Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(8.dp)).background(preview.bg)) {
                                                    Box(Modifier.align(Alignment.CenterStart).padding(start = 18.dp).size(66.dp, 31.dp).clip(RoundedCornerShape(5.dp)).background(preview.card))
                                                    Box(Modifier.align(Alignment.CenterEnd).padding(end = 18.dp).size(26.dp, 31.dp).clip(RoundedCornerShape(5.dp)).background(t.accent))
                                                }
                                                Spacer(Modifier.height(6.dp))
                                                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { T(t.label, 13, p.text, bold = true) }
                                            }
                                        }
                                    }
                                }
                                Box(Modifier.fillMaxWidth().height(1.dp).background(p.rowLine))
                                Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f).padding(end = 16.dp)) {
                                        T("Desenfoque de Windows", 14, p.text, bold = true)
                                        T("Solo en el tema Glass: pone el desenfoque real de Windows detrás de la ventana. Apágalo si en tu pantalla la ventana se ve vacía.", 12, p.muted, modifier = Modifier.padding(top = 2.dp))
                                    }
                                    T(if (vidrio) "Encendido" else "Apagado", 13, p.text, bold = true, modifier = Modifier.padding(end = 10.dp))
                                    Toggle(vidrio) { onVidrio(it) }
                                }
                            }
                        }
                        "limpieza" -> ScheduleCard(requestConfirmAuto = { confirmAuto = it })
                        "privacidad" -> {
                            T("Los ajustes se guardan en: ${dataDir().path}", 11, p.muted, modifier = Modifier.padding(start = 4.dp, bottom = 10.dp))
                            SCard("Privacidad", "PC Master Cleaner no recopila datos personales. Aquí puedes leer la política completa.") {
                                Row { Btn("Ver política de privacidad", Kind.Ghost) { showPrivacy = true } }
                            }
                            SCard("Mostrar aviso de permisos de administrador", "Al abrir el programa sin permisos, explica por qué se piden antes del aviso de Windows. Ocultarlo no cambia la seguridad: Windows sigue pidiendo el permiso y siempre verás la lista antes de borrar.") {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Toggle(noticeOn) { noticeOn = it; Config.set(KEY_ADMIN_NOTICE, if (it) "1" else "0") }
                                    Spacer(Modifier.width(10.dp)); T(if (noticeOn) "Encendido" else "Apagado", 13, p.text, bold = true)
                                }
                            }
                            SCard("Avisar cuando haya una versión nueva", "Al abrir el programa pregunta a GitHub cuál es la última versión publicada (solo lee, no envía datos tuyos). Si hay una más nueva, sale el botón «Actualizar» arriba, que abre su página en el navegador. Nada se descarga ni se instala solo.") {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Toggle(updOn) { updOn = it; Config.set(Updater.KEY, if (it) "1" else "0"); if (it) Thread { Updater.check() }.start() else Thread { Updater.check() }.start() }
                                    Spacer(Modifier.width(10.dp)); T(if (updOn) "Encendido" else "Apagado", 13, p.text, bold = true)
                                }
                            }
                            SCard("Seguridad") {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Check(restoreOn) { onRestore(it) }
                                    Spacer(Modifier.width(10.dp))
                                    Column { T("Crear un punto de restauración antes de limpiar", 14, p.text); T("Necesita administrador. Windows solo permite uno cada 24 horas.", 12, p.muted) }
                                }
                                Spacer(Modifier.height(12.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    T(if (admin) "Ejecutando como administrador" else "Ejecutando sin permisos de administrador", 14, if (admin) p.green else p.yellow, bold = true, modifier = Modifier.weight(1f))
                                    if (!admin) Btn("Reiniciar como administrador", Kind.Ghost) {
                                        scope.launch(Dispatchers.IO) { if (relaunchAsAdmin()) exitProcess(0) else msg = "No se reinició (¿cancelaste el aviso de Windows?)." }
                                    }
                                }
                                if (msg.isNotEmpty()) T(msg, 12, p.yellow, modifier = Modifier.padding(top = 6.dp))
                            }
                            SCard("Reglas de esta app") {
                                SAFETY_RULES.forEach { T("•  $it", 13, p.muted, modifier = Modifier.padding(top = 5.dp)) }
                                Spacer(Modifier.height(10.dp))
                                Row { Btn("Abrir carpeta de datos", Kind.Ghost) { openFolder(dataDir().path) } }
                            }
                        }
                        else -> SCard("Apoyar el proyecto", "El programa es gratis. Si quieres apoyar el proyecto, puedes invitarme un cafecito por PayPal.") {
                            Row { Btn(DONATE_TEXT, Kind.Primary) { openDonate() } }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
        if (showPrivacy) Modal({ showPrivacy = false }, 720.dp) {
            T("Política de privacidad", 20, p.text, bold = true)
            Box(Modifier.weight(1f).padding(vertical = 12.dp).clip(RoundedCornerShape(8.dp)).background(p.bg)) {
                val st = rememberScrollState()
                Column(Modifier.fillMaxSize().verticalScroll(st).padding(14.dp)) { T(if (I18n.isEn) PRIVACY_EN else PRIVACY_ES, 13, p.text) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { Btn("Cerrar") { showPrivacy = false } }
        }
        confirmAuto?.let { go ->
            val chosen = allCategories().filter { it.id in Scheduler.load().cats || true }.let { all -> all.filter { it.id in Scheduler.SAFE_IDS && it.id in autoDraftCats } }
            Modal({ confirmAuto = null }, 640.dp) {
                T("¿Limpiar sola, sin preguntar?", 20, p.text, bold = true)
                T("Esto es una excepción a la regla de confirmar antes de borrar: solo vale para esta lista, que ves y aceptas ahora.", 13, p.muted, modifier = Modifier.padding(top = 2.dp, bottom = 10.dp))
                Box(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(p.bg).padding(10.dp)) {
                    ListBox(Modifier.fillMaxSize()) { items(chosen.size) { i -> T("•  ${chosen[i].name}", 13, p.text, modifier = Modifier.padding(vertical = 2.dp)) } }
                }
                T("Nunca se limpian solas las cookies, la Papelera, la hibernación, Windows.old ni DISM. No se crea punto de restauración (son temporales).", 12, p.muted, modifier = Modifier.padding(top = 10.dp))
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.End) {
                    Btn("Cancelar", Kind.Ghost) { confirmAuto = null }
                    Spacer(Modifier.width(8.dp))
                    Btn("Sí, activar", Kind.Danger) { confirmAuto = null; go() }
                }
            }
        }
    }
}

val SAFETY_RULES = listOf(
    "Nunca borra sin mostrar antes la lista con tamaños y esperar tu confirmación.",
    "No toca el registro de Windows: nunca escribe ni borra nada ahí (solo Windows lee la lista de programas instalados).",
    "Los modelos de Ollama solo se borran si marcas cada uno.",
    "No toca Documentos, Escritorio, Imágenes, Videos, Música ni Descargas al limpiar.",
    "100% local: no envía datos a ningún servidor ni publica nada.",
)

/** Categorías marcadas en el formulario de limpieza programada (para mostrarlas en la confirmación del modo «sola»). */
private var autoDraftCats: List<String> = emptyList()

/** Limpieza programada, como la de la app vieja: activar, Diaria/Semanal/Mensual, día, hora, categorías y Guardar. Nada cambia hasta pulsar Guardar. */
@Composable
fun ScheduleCard(requestConfirmAuto: (() -> Unit) -> Unit) {
    val p = LocalPalette.current
    val scope = rememberCoroutineScope()
    var cfg by remember { mutableStateOf(Scheduler.load()) }
    var status by remember { mutableStateOf("") }
    var next by remember { mutableStateOf<String?>(null) }
    val cats = remember { allCategories().filter { it.id in Scheduler.SAFE_IDS } }
    LaunchedEffect(Unit) { next = withContext(Dispatchers.IO) { Scheduler.nextRun() } }
    val freqKeys = listOf("diaria", "semanal", "mensual")
    val freqNames = listOf("Diaria", "Semanal", "Mensual")
    val monthDays = (1..28).map { it.toString() }

    fun statusText(c: Scheduler.Cfg): String {
        if (!c.active) return tr("Apagada. Presiona «Guardar» para quitar la tarea de Windows.")
        val h = "%02d:%02d".format(c.hour, c.minute)
        val cuando = when (c.freq) {
            "semanal" -> (if (I18n.isEn) "Every ${tr(Scheduler.DAY_FULL[c.day])} at $h" else "Cada ${Scheduler.DAY_FULL[c.day]} a las $h")
            "mensual" -> (if (I18n.isEn) "On day ${c.day} of each month at $h" else "El día ${c.day} de cada mes a las $h")
            else -> (if (I18n.isEn) "Every day at $h" else "Todos los días a las $h")
        }
        return (if (I18n.isEn) "Scheduled: $cuando." else "Programada: $cuando.")
    }
    LaunchedEffect(Unit) { status = statusText(Scheduler.load()) }
    autoDraftCats = cfg.cats

    fun save() {
        val c = cfg
        if (c.active && c.cats.isEmpty()) { status = tr("Marca al menos una categoría para la limpieza programada."); return }
        Scheduler.save(c)
        scope.launch(Dispatchers.IO) {
            val (ok, why) = Scheduler.apply(c)
            val n = Scheduler.nextRun()
            withContext(Dispatchers.Main) { next = n; status = if (ok) statusText(c) else tr("No se pudo programar la limpieza") + ": $why" }
        }
    }

    Card(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        T("Limpieza programada", 17, p.text, bold = true)
        T("Limpia en el horario que elijas usando el Programador de tareas de Windows (no toca el registro). Solo limpia las categorías seguras que marques aquí. Funciona si la PC está encendida y tu sesión iniciada a esa hora.", 12, p.muted, modifier = Modifier.padding(top = 2.dp, bottom = 10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Toggle(cfg.active) { cfg = cfg.copy(active = it) }
            Spacer(Modifier.width(10.dp))
            T(if (cfg.active) "Encendida" else "Apagada", 13, p.text, bold = true)
            Spacer(Modifier.weight(1f))
            next?.let { T("Próxima: $it", 12, p.muted) }
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Seg(freqNames.map { tr(it) }, freqKeys.indexOf(cfg.freq).coerceAtLeast(0), 110.dp) { i -> cfg = cfg.copy(freq = freqKeys[i], day = if (freqKeys[i] == "mensual") 1 else 0) }
            if (cfg.freq == "semanal") {
                T("Día", 13, p.text, bold = true, modifier = Modifier.padding(start = 18.dp, end = 8.dp))
                Drop(Scheduler.DAY_FULL.map { tr(it) }, tr(Scheduler.DAY_FULL[cfg.day.coerceIn(0, 6)]), 150.dp) { cfg = cfg.copy(day = it) }
            }
            if (cfg.freq == "mensual") {
                T("Día", 13, p.text, bold = true, modifier = Modifier.padding(start = 18.dp, end = 8.dp))
                Drop(monthDays, cfg.day.coerceIn(1, 28).toString(), 90.dp) { cfg = cfg.copy(day = it + 1) }
            }
        }
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            T("Hora", 13, p.text, bold = true, modifier = Modifier.padding(end = 8.dp))
            Drop((0..23).map { "%02d".format(it) }, "%02d".format(cfg.hour), 80.dp) { cfg = cfg.copy(hour = it) }
            T(":", 16, p.text, bold = true, modifier = Modifier.padding(horizontal = 6.dp))
            Drop(listOf("00", "15", "30", "45"), "%02d".format(cfg.minute), 80.dp) { cfg = cfg.copy(minute = listOf(0, 15, 30, 45)[it]) }
        }
        Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            T("Qué hace a esa hora", 13, p.text, bold = true, modifier = Modifier.padding(end = 10.dp))
            Seg(listOf(tr("Abrir y preguntarme"), tr("Limpiar sola")), if (cfg.mode == "auto") 1 else 0, 190.dp) { cfg = cfg.copy(mode = if (it == 1) "auto" else "ask") }
        }
        T(if (cfg.mode == "ask") "A la hora elegida se abre la app, analiza y te muestra la lista; tú confirmas. No se borra nada sin tu confirmación."
        else "Limpia sin preguntar SOLO las categorías de abajo (sin cookies, hibernación, Windows.old, DISM ni Papelera) y lo anota en el Historial.", 12, p.muted, modifier = Modifier.padding(top = 6.dp))
        T(if (cfg.mode == "auto") "Categorías que se limpian solas" else "Categorías que se marcan al abrir", 13, p.text, bold = true, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
        Box(Modifier.fillMaxWidth().heightIn(max = 190.dp).clip(RoundedCornerShape(10.dp)).background(p.card2)) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(10.dp)) {
                cats.chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth()) {
                        pair.forEach { c ->
                            Row(Modifier.weight(1f).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Check(c.id in cfg.cats) { v -> cfg = cfg.copy(cats = if (v) cfg.cats + c.id else cfg.cats - c.id) }
                                Spacer(Modifier.width(10.dp)); T(c.name, 13, p.text, maxLines = 1)
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
        Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Btn("Guardar", Kind.Primary, modifier = Modifier.width(150.dp)) {
                // «Limpiar sola» solo se activa tras ver y aceptar la lista (regla de la app)
                val c = cfg
                val prev = Scheduler.load()
                if (c.active && c.mode == "auto" && c.cats.isNotEmpty() && !(prev.active && prev.mode == "auto" && prev.cats.toSet() == c.cats.toSet())) requestConfirmAuto { save() } else save()
            }
            if (status.isNotEmpty()) T(status, 12, p.muted, modifier = Modifier.padding(start = 14.dp).weight(1f))
        }
    }
}

val PRIVACY_ES = """Última actualización: 25 de diciembre de 2026.

PC Master Cleaner es una aplicación gratuita para limpiar Windows. Esta política explica qué datos maneja la aplicación.

1. No recopilamos ningún dato personal

PC Master Cleaner no recopila, no almacena fuera de tu PC ni transmite ningún dato personal. La aplicación funciona 100% en local: no tiene anuncios, no tiene rastreadores y no envía telemetría. No crea cuentas ni pide nombre, correo, ni ningún dato personal.

2. Qué hace la aplicación en tu equipo

La aplicación solo lee y elimina los archivos que tú seleccionas en tu propio equipo, después de mostrarte la lista con sus tamaños y esperar tu confirmación (archivos temporales, caché, duplicados, programas a desinstalar y demás categorías que tú marcas). Nada de eso sale de tu computadora: ningún archivo, nombre, ruta ni resultado se envía a ningún servidor. La aplicación no escribe ni borra nada en el registro de Windows.

El historial de limpiezas y los ajustes se guardan solo en tu equipo, en la carpeta de datos del programa (%LOCALAPPDATA%\PCMasterCleaner). Puedes borrarlos cuando quieras: el botón «Borrar historial» está en la pantalla Historial, y «Abrir carpeta de datos» (en Configuración, Privacidad y datos) abre la carpeta donde están.

3. Conexiones a internet

La aplicación no se conecta a internet por su cuenta: no busca actualizaciones y no envía ni recibe ningún dato. Funciona igual sin conexión.

4. Enlaces externos

El botón «Donar para el cafecito» abre la página de PayPal en tu navegador. PayPal es un servicio externo con su propia política de privacidad; PC Master Cleaner no recibe ningún dato de esa visita.

5. Cambios a esta política

Si esta política cambia, la nueva versión se incluirá en la aplicación junto con la versión que la trae.

6. Contacto

Si tienes preguntas sobre esta política, escríbenos a axionforge.support@gmail.com.
"""

val PRIVACY_EN = """Last updated: December 25, 2026.

PC Master Cleaner is a free application for cleaning Windows. This policy explains what data the application handles.

1. We collect no personal data

PC Master Cleaner does not collect, store outside your PC or transmit any personal data. The application works 100% locally: it has no ads, no trackers and sends no telemetry. It does not create accounts or ask for your name, email or any personal data.

2. What the application does on your computer

The application only reads and deletes the files you select on your own computer, after showing you the list with sizes and waiting for your confirmation (temporary files, cache, duplicates, programs to uninstall and the other categories you tick). None of that leaves your computer: no file, name, path or result is sent to any server. The application does not write or delete anything in the Windows registry.

The cleaning history and the settings are stored only on your computer, in the program's data folder (%LOCALAPPDATA%\PCMasterCleaner). You can delete them whenever you want: the "Delete history" button is in the History screen, and "Open data folder" (in Settings, Privacy and data) opens the folder where they are.

3. Internet connections

The application does not connect to the internet on its own: it does not check for updates and does not send or receive any data. It works the same without a connection.

4. External links

The "Donate for a coffee" button opens the PayPal page in your browser. PayPal is an external service with its own privacy policy; PC Master Cleaner receives no data from that visit.

5. Changes to this policy

If this policy changes, the new version will be included in the application together with the version that carries it.

6. Contact

If you have questions about this policy, write to axionforge.support@gmail.com.
"""
