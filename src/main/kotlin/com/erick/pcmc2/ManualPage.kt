package com.erick.pcmc2

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp

/** Un texto en los dos idiomas. */
class L(val es: String, val en: String) { fun get() = if (I18n.isEn) en else es }
private class Sec(val glyph: String, val title: L, val paras: List<L>)

private val SECTIONS = listOf(
    Sec("", L("Limpieza", "Cleaning"), listOf(
        L("Es la pantalla principal. Encuentra y borra archivos que no sirven y ocupan espacio: temporales de Windows y de programas, Papelera, caché de navegadores, restos de Windows Update, logs, volcados de memoria, miniaturas, caché de gráficos, informes de errores y cachés de Steam, Discord, Spotify, Zoom, Teams, Office y OneDrive.",
          "The main screen. It finds and deletes useless files that take up space: Windows and program temp files, Recycle Bin, browser cache, Windows Update leftovers, logs, memory dumps, thumbnails, graphics cache, error reports and the caches of Steam, Discord, Spotify, Zoom, Teams, Office and OneDrive."),
        L("Cómo se usa:", "How to use it:"),
        L("1. Pulsa «Analizar»: verás cuánto ocupa cada categoría.\n2. Marca o desmarca las casillas.\n3. Pulsa «Limpiar...»: aparece la lista EXACTA de cada archivo con su tamaño.\n4. Si estás de acuerdo, confirma con «Sí, borrar».",
          "1. Press “Analyze”: you will see how much each category takes.\n2. Tick or untick the boxes.\n3. Press “Clean...”: the EXACT list of every file with its size appears.\n4. If you agree, confirm with “Yes, delete”."),
        L("Nada se borra sin que veas antes la lista. Las opciones delicadas (cookies, hibernación, Windows.old, DISM) vienen desmarcadas y avisan. Algunas categorías necesitan permisos de administrador.",
          "Nothing is deleted before you see the list. Delicate options (cookies, hibernation, Windows.old, DISM) are unticked and warn you. Some categories need administrator rights."),
    )),
    Sec("", L("Disco", "Disk"), listOf(
        L("Muestra qué carpetas ocupan más espacio en la unidad que elijas, de mayor a menor. Solo lee: aquí no se borra nada.",
          "Shows which folders take the most space on the drive you choose, largest first. Read-only: nothing is deleted here."),
    )),
    Sec("", L("Gigas ocultos", "Hidden gigabytes"), listOf(
        L("Busca el espacio que no se ve: discos virtuales de Docker/WSL, carpetas gigantes de AppData, node_modules de proyectos sin tocar hace 90 días, modelos de Ollama y cachés grandes (npm, pip, Gradle...). Solo se pueden borrar los node_modules viejos y las cachés; lo demás es informativo. Nada viene marcado.",
          "Finds the space you cannot see: Docker/WSL virtual disks, huge AppData folders, node_modules of projects untouched for 90 days, Ollama models and large caches (npm, pip, Gradle...). Only old node_modules and caches can be deleted; the rest is informational. Nothing is ticked."),
    )),
    Sec("", L("Pronóstico", "Forecast"), listOf(
        L("Anota el espacio libre de C: cada vez que abres la app (como mucho una vez cada 3 horas) y calcula en cuántos días se llenaría al ritmo actual. Solo guarda fecha y espacio libre.",
          "Records the free space of C: whenever you open the app (at most once every 3 hours) and estimates in how many days it would fill up at the current pace. It only stores date and free space."),
    )),
    Sec("", L("Salud del disco", "Disk health"), listOf(
        L("Lee estado, temperatura, desgaste y horas de uso de tus discos. Solo lee. Algunos datos requieren administrador; si el disco no informa algo, aparece «—» (nunca se inventan números).",
          "Reads status, temperature, wear and power-on hours of your drives. Read-only. Some data needs administrator rights; if the drive does not report something it shows “—” (numbers are never invented)."),
    )),
    Sec("", L("Duplicados", "Duplicates"), listOf(
        L("Busca archivos idénticos por contenido (mayores de 1 MB) en las carpetas que elijas. Tú marcas cuáles borrar; nunca se pueden borrar todas las copias de un grupo. Lo borrado va a la Papelera.",
          "Finds identical files by content (larger than 1 MB) in the folders you pick. You tick which to delete; all copies of a group can never be deleted. Deleted files go to the Recycle Bin."),
    )),
    Sec("", L("Inicio", "Startup"), listOf(
        L("Lista lo que arranca con Windows. Puedes quitar accesos de la carpeta Inicio y desactivar (no borrar) tareas programadas que arrancan al iniciar sesión. Las entradas «Run» del registro solo se muestran: esta app no toca el registro; desactívalas desde el Administrador de tareas.",
          "Lists what starts with Windows. You can remove shortcuts from the Startup folder and disable (not delete) scheduled tasks that run at sign-in. The registry “Run” entries are only shown: this app does not touch the registry; disable them from Task Manager."),
    )),
    Sec("", L("Apps", "Apps"), listOf(
        L("Lista los programas instalados y las apps de la Tienda de Windows. «Desinstalar» abre el desinstalador del propio programa (tú lo terminas ahí). Las apps de la Tienda se quitan con el comando oficial de Windows. Siempre con lista y confirmación.",
          "Lists installed programs and Microsoft Store apps. “Uninstall” opens the program’s own uninstaller (you finish it there). Store apps are removed with the official Windows command. Always with a list and confirmation."),
    )),
    Sec("", L("Restos de programas", "Program leftovers"), listOf(
        L("Busca en AppData carpetas de programas que ya no están instalados. Ninguna viene marcada; lo que marques va a la Papelera y se puede recuperar. Ante la duda, no propone la carpeta. No toca el registro: las claves huérfanas quedan sin tocar a propósito.",
          "Looks in AppData for folders of programs that are no longer installed. None is ticked; what you tick goes to the Recycle Bin and can be recovered. When in doubt, it does not suggest the folder. It does not touch the registry: orphan keys are deliberately left alone."),
    )),
    Sec("", L("Docker e IA", "Docker & AI"), listOf(
        L("Muestra y limpia contenedores detenidos e imágenes sin uso de Docker, la caché de npm y los modelos de Ollama. Los modelos NUNCA se marcan solos: marcas cada uno. Se usan los comandos oficiales (docker rm/rmi, ollama rm) sin --force y los volúmenes no se tocan.",
          "Shows and cleans stopped Docker containers, unused images, the npm cache and Ollama models. Models are NEVER ticked automatically: you tick each one. Official commands are used (docker rm/rmi, ollama rm) without --force and volumes are not touched."),
    )),
    Sec("\uE719", L("Apps de Windows", "Windows apps"), listOf(
        L("Lista las aplicaciones de la Microsoft Store de tu usuario, con editor, versión, tamaño y fecha. Marca una o varias y pulsa «Desinstalar marcadas»; se usa el comando oficial de Windows. Las marcadas como «Sistema» son de Windows y piden una confirmación extra. Puedes volver a instalarlas desde la Microsoft Store.",
          "Lists your Microsoft Store apps with publisher, version, size and date. Tick one or more and press “Uninstall ticked”; the official Windows command is used. Those marked “System” belong to Windows and ask for an extra confirmation. You can reinstall them from the Microsoft Store."),
    )),
    Sec("\uE777", L("Restauración", "Restore"), listOf(
        L("Muestra los puntos de restauración de Windows. Puedes crear uno ahora, borrar uno viejo (el más reciente siempre se conserva) o abrir «Restaurar sistema» de Windows. Necesita permisos de administrador.",
          "Shows the Windows restore points. You can create one now, delete an old one (the newest is always kept) or open Windows “System Restore”. It needs administrator rights."),
    )),
    Sec("", L("Historial", "History"), listOf(
        L("Registro de cada limpieza: fecha, cuánto espacio se liberó y cuántos elementos. Se guarda solo en tu PC y puedes borrarlo.",
          "A record of every cleaning: date, space freed and number of items. It is stored only on your PC and you can delete it."),
    )),
    Sec("", L("Configuración y limpieza programada", "Settings and scheduled cleaning"), listOf(
        L("Aquí eliges el tema (Atardecer, Medianoche, Glass, Modo claro y Modo oscuro; cada uno con su menú), el idioma, el punto de restauración y la limpieza programada.",
          "Here you choose the theme (Sunset, Midnight, Glass, Light mode and Dark mode; each with its own menu), the language, the restore point and the scheduled cleaning."),
        L("Limpieza programada: usa el Programador de tareas de Windows (no el registro). Eliges diaria, semanal o mensual y la hora. Modo «Abrir y preguntarme» (recomendado): a esa hora se abre la app, analiza y te muestra la lista para que confirmes. Modo «Limpiar sola»: solo categorías seguras que tú ves y aceptas al activarlo; nunca cookies, Papelera, hibernación, Windows.old ni DISM. Solo corre con tu sesión abierta.",
          "Scheduled cleaning: uses the Windows Task Scheduler (not the registry). Choose daily, weekly or monthly and the time. “Open and ask me” mode (recommended): at that time the app opens, analyzes and shows you the list to confirm. “Clean by itself” mode: only safe categories that you see and accept when enabling it; never cookies, Recycle Bin, hibernation, Windows.old or DISM. It only runs while you are signed in."),
        L("Mica y Glass líquido usan los efectos reales de Windows 11 (necesitan Windows 11 22H2 o más nuevo); si no están disponibles, se usan colores sólidos parecidos.",
          "Mica and Liquid Glass use the real Windows 11 effects (they need Windows 11 22H2 or newer); if they are not available, similar solid colors are used."),
    )),
)

private val SAFETY = listOf(
    L("Nunca borra nada sin mostrarte antes la lista exacta con tamaños y sin que tú lo confirmes.", "It never deletes anything without first showing you the exact list with sizes and without your confirmation."),
    L("Nunca toca Documentos, Escritorio, Imágenes, Videos, Música ni Descargas al limpiar (salvo los node_modules viejos si tú los marcas).", "It never touches Documents, Desktop, Pictures, Videos, Music or Downloads when cleaning (except old node_modules if you tick them)."),
    L("No toca el registro de Windows: no escribe ni borra nada ahí.", "It does not touch the Windows registry: it neither writes nor deletes anything there."),
    L("Si un archivo está en uso, lo salta y lo anota. Nunca cierra tus programas.", "If a file is in use, it skips it and notes it. It never closes your programs."),
    L("Los modelos de Ollama solo se borran si marcas cada uno.", "Ollama models are only deleted if you tick each one."),
    L("Funciona 100% en local: no envía datos ni publica nada en internet.", "It works 100% locally: it sends no data and publishes nothing on the internet."),
)

@Composable
fun ManualPage() {
    val p = LocalPalette.current
    Column(Modifier.fillMaxSize()) {
        PageTitle("Manual de usuario", "Qué hace cada parte de PC Master Cleaner y cómo usarla.")
        ListBox(modifier = Modifier.weight(1f).fillMaxWidth()) {
            items(SECTIONS.size) { i ->
                val s = SECTIONS[i]
                Card(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Glyph(s.glyph, 20, p.accent, Modifier.width(32.dp))
                        T(s.title.get(), 18, p.text, bold = true)
                    }
                    s.paras.forEach { para ->
                        val txt = para.get()
                        val sub = txt.endsWith(":") && txt.length < 40
                        T(txt, if (sub) 14 else 13, if (sub) p.accent else p.muted, bold = sub, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            }
            item {
                Column(Modifier.fillMaxWidth().padding(bottom = 16.dp).clip(RoundedCornerShape(12.dp)).background(p.safeBg).padding(16.dp)) {
                    T(if (I18n.isEn) "Your safety" else "Tu seguridad", 18, p.green, bold = true)
                    SAFETY.forEach { T("✓  " + it.get(), 13, p.text, modifier = Modifier.padding(top = 6.dp)) }
                }
            }
        }
    }
}
