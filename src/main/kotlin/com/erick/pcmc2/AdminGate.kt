package com.erick.pcmc2

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberWindowState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * PERMISO DE ADMINISTRADOR DESDE EL PRINCIPIO (como la app vieja): si la app se abre sin permisos, explica por qué
 * se piden y lanza el aviso de Windows (UAC). Con «No mostrar de nuevo» se salta la explicación (Windows sigue
 * pidiendo el permiso; la seguridad no cambia y siempre verás la lista antes de borrar).
 */
const val KEY_ADMIN_NOTICE = "admin_notice"
fun adminNoticeOn() = Config.get(KEY_ADMIN_NOTICE, "1") != "0"

/** Vuelve a abrir el programa pidiendo administrador (UAC). true = Windows aceptó y ya hay otra copia abriéndose. */
fun relaunchAsAdmin(): Boolean {
    val info = ProcessHandle.current().info()
    val cmd = info.command().orElse("")
    if (cmd.isEmpty()) return false
    val args = info.arguments().orElse(emptyArray())
    val argList = if (args.isEmpty()) "" else " -ArgumentList @(" + args.joinToString(",") { psq(it) } + ")"
    return powershell("Start-Process -FilePath ${psq(cmd)}$argList -Verb RunAs -ErrorAction Stop", 120).ok
}

@Composable
fun AdminGateWindow(onClose: () -> Unit, onGranted: () -> Unit) {
    val state = rememberWindowState(size = DpSize(580.dp, 470.dp), position = WindowPosition(Alignment.Center))
    Window(onCloseRequest = onClose, title = "$APP_NAME", state = state, resizable = false, icon = painterResource("icon.png")) {
        val p = solidFallback(themeById(Config.get("theme", "dark")))
        val scope = rememberCoroutineScope()
        var dontShow by remember { mutableStateOf(false) }
        var busy by remember { mutableStateOf(false) }
        var msg by remember { mutableStateOf("") }
        CompositionLocalProvider(LocalPalette provides p) {
            Column(Modifier.fillMaxSize().background(p.bg).padding(horizontal = 28.dp, vertical = 24.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(40.dp).clip(RoundedCornerShape(11.dp)).background(p.accent), contentAlignment = Alignment.Center) { Glyph(G_LOGO, 20, p.onAccent) }
                    Spacer(Modifier.width(12.dp))
                    T(APP_NAME, 22, p.text, bold = true)
                }
                T("Se necesitan permisos de administrador", 16, p.accent, bold = true, modifier = Modifier.padding(top = 16.dp))
                T(
                    "Varias limpiezas tocan carpetas de Windows (temporales del sistema, restos de Windows Update, registros, Prefetch) y antes de limpiar se crea un punto de restauración. Para todo eso Windows pide permiso de administrador.\n\n" +
                        "Al presionar «Continuar», Windows te mostrará un aviso: elige «Sí».\nNada se borra sin que tú veas la lista y presiones «Limpiar».",
                    13, p.muted, modifier = Modifier.padding(top = 10.dp, bottom = 14.dp),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Check(dontShow) { dontShow = it }
                    Spacer(Modifier.width(10.dp))
                    T("No mostrar de nuevo", 13, p.muted)
                }
                Spacer(Modifier.weight(1f))
                if (msg.isNotEmpty()) T(msg, 12, p.yellow, modifier = Modifier.padding(bottom = 10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    Btn(if (busy) "Esperando a Windows..." else "Continuar", Kind.Primary, enabled = !busy, modifier = Modifier.width(190.dp)) {
                        if (dontShow) Config.set(KEY_ADMIN_NOTICE, "0")   // solo oculta este aviso informativo
                        busy = true; msg = ""
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) { relaunchAsAdmin() }
                            if (ok) onGranted() else { busy = false; msg = tr("No se dieron los permisos. Puedes intentarlo otra vez.") }
                        }
                    }
                }
            }
        }
    }
}
