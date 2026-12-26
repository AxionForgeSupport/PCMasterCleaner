package com.erick.pcmc2

/** Traducciones de lo añadido en 2.2.0 (menús por tema, aviso de administrador, Configuración con pestañas). */
val EN_EXTRA: Map<String, String> = mapOf(
    "Avisar cuando haya una versión nueva" to "Notify when a new version is available",
    "Al abrir el programa pregunta a GitHub cuál es la última versión publicada (solo lee, no envía datos tuyos). Si hay una más nueva, sale el botón «Actualizar» arriba, que abre su página en el navegador. Nada se descarga ni se instala solo." to "On start, the program asks GitHub for the latest published version (read-only, none of your data is sent). If there is a newer one, an \"Update\" button appears at the top and opens its page in your browser. Nothing is downloaded or installed automatically.",
    "Modo oscuro" to "Dark mode", "Modo claro" to "Light mode",
    "PRINCIPAL" to "MAIN", "PROGRAMAS" to "PROGRAMS", "SISTEMA" to "SYSTEM", "AYUDA" to "HELP", "AJUSTES" to "SETTINGS", "MENÚ" to "MENU", "Programas" to "Programs",
    "Plegar menú" to "Collapse menu", "Expandir menú" to "Expand menu", "Buscar pantallas" to "Search screens", "Ninguna pantalla coincide" to "No screen matches",
    "Donar para el cafecito" to "Donate for a coffee", "100% local" to "100% local", "Solo ver" to "View only", "SOLO VER" to "VIEW ONLY", "ADMIN" to "ADMIN",
    "100% local · sin anuncios · sin telemetría" to "100% local · no ads · no telemetry", "100% local · sin anuncios" to "100% local · no ads",
    "Sin administrador: algunas limpiezas se saltan" to "No administrator: some cleanings are skipped",
    "Se necesitan permisos de administrador" to "Administrator permissions are needed",
    "Varias limpiezas tocan carpetas de Windows (temporales del sistema, restos de Windows Update, registros, Prefetch) y antes de limpiar se crea un punto de restauración. Para todo eso Windows pide permiso de administrador.\n\nAl presionar «Continuar», Windows te mostrará un aviso: elige «Sí».\nNada se borra sin que tú veas la lista y presiones «Limpiar»." to
        "Several cleanings touch Windows folders (system temp files, Windows Update leftovers, logs, Prefetch) and a restore point is created before cleaning. Windows asks for administrator permission for all of that.\n\nWhen you press \"Continue\", Windows will show a prompt: choose \"Yes\".\nNothing is deleted until you see the list and press \"Clean\".",
    "No mostrar de nuevo" to "Don't show again", "Continuar" to "Continue", "Esperando a Windows..." to "Waiting for Windows...",
    "No se dieron los permisos. Puedes intentarlo otra vez." to "Permissions were not granted. You can try again.",
    "Apariencia" to "Appearance", "Limpieza automática" to "Automatic cleaning", "Privacidad y datos" to "Privacy and data", "Apoyo" to "Support",
    "Elige el idioma y los colores del programa. Los cambios se aplican al instante y se guardan para la próxima vez." to "Choose the language and colors of the program. Changes apply instantly and are saved for next time.",
    "Idioma de todos los textos del programa." to "Language of all the program's texts.",
    "Colores y menú de la ventana: cada tema navega distinto." to "Window colors and menu: each theme navigates differently.",
    "Desenfoque de Windows" to "Windows blur", "Solo en el tema Glass: pone el desenfoque real de Windows detrás de la ventana. Apágalo si en tu pantalla la ventana se ve vacía." to "Glass theme only: puts the real Windows blur behind the window. Turn it off if the window looks empty on your screen.",
    "Encendido" to "On", "Apagado" to "Off", "Encendida" to "On", "Apagada" to "Off",
    "Privacidad" to "Privacy", "PC Master Cleaner no recopila datos personales. Aquí puedes leer la política completa." to "PC Master Cleaner collects no personal data. Here you can read the full policy.",
    "Ver política de privacidad" to "View privacy policy", "Política de privacidad" to "Privacy policy",
    "Mostrar aviso de permisos de administrador" to "Show administrator permissions notice",
    "Al abrir el programa sin permisos, explica por qué se piden antes del aviso de Windows. Ocultarlo no cambia la seguridad: Windows sigue pidiendo el permiso y siempre verás la lista antes de borrar." to
        "When the program opens without permissions, it explains why they are requested before the Windows prompt. Hiding it does not change security: Windows still asks for permission and you will always see the list before deleting.",
    "Seguridad" to "Security", "Reglas de esta app" to "Rules of this app",
    "Apoyar el proyecto" to "Support the project", "El programa es gratis. Si quieres apoyar el proyecto, puedes invitarme un cafecito por PayPal." to "The program is free. If you want to support the project, you can buy me a coffee through PayPal.",
    "Limpieza programada" to "Scheduled cleaning",
    "Limpia en el horario que elijas usando el Programador de tareas de Windows (no toca el registro). Solo limpia las categorías seguras que marques aquí. Funciona si la PC está encendida y tu sesión iniciada a esa hora." to
        "Cleans on the schedule you choose using the Windows Task Scheduler (it does not touch the registry). It only cleans the safe categories you tick here. It works if the PC is on and you are signed in at that time.",
    "Diaria" to "Daily", "Semanal" to "Weekly", "Mensual" to "Monthly", "Día" to "Day", "Hora" to "Hour", "Guardar" to "Save",
    "Lunes" to "Monday", "Martes" to "Tuesday", "Miércoles" to "Wednesday", "Jueves" to "Thursday", "Viernes" to "Friday", "Sábado" to "Saturday", "Domingo" to "Sunday",
    "Qué hace a esa hora" to "What it does at that time", "Abrir y preguntarme" to "Open and ask me", "Limpiar sola" to "Clean on its own",
    "Categorías que se limpian solas" to "Categories cleaned on their own", "Categorías que se marcan al abrir" to "Categories ticked on opening",
    "Apagada. Presiona «Guardar» para quitar la tarea de Windows." to "Off. Press \"Save\" to remove the Windows task.",
    "Marca al menos una categoría para la limpieza programada." to "Tick at least one category for the scheduled cleaning.",
    "No se pudo programar la limpieza" to "The cleaning could not be scheduled",
    "Los ajustes se guardan en" to "Settings are saved in",
)
