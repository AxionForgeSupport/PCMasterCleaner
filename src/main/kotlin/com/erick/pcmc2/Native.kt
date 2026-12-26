package com.erick.pcmc2

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.sun.jna.ptr.IntByReference

/**
 * Efectos de Windows 11 sobre la ventana (Mica y acrílico) con la API oficial DWM. NO usa el registro:
 * son llamadas a la ventana, y se pierden al cerrar la app.
 */
object Dwm {
    interface DwmApi : Library {
        fun DwmSetWindowAttribute(hwnd: Pointer, attr: Int, value: IntByReference, size: Int): Int
        fun DwmExtendFrameIntoClientArea(hwnd: Pointer, m: Margins): Int
    }
    @Structure.FieldOrder("left", "right", "top", "bottom")
    class Margins(@JvmField var left: Int = 0, @JvmField var right: Int = 0, @JvmField var top: Int = 0, @JvmField var bottom: Int = 0) : Structure(), Structure.ByReference

    private val api: DwmApi? by lazy { try { Native.load("dwmapi", DwmApi::class.java) } catch (_: Throwable) { null } }

    const val NONE = 1
    const val MICA = 2
    const val ACRYLIC = 3
    const val TABBED = 4

    /** @return true si Windows aceptó el efecto (Windows 11 22H2 o más nuevo). */
    fun backdrop(hwndLong: Long, type: Int, dark: Boolean): Boolean {
        val a = api ?: return false
        if (hwndLong == 0L) return false
        val h = Pointer(hwndLong)
        return try {
            a.DwmSetWindowAttribute(h, 20, IntByReference(if (dark) 1 else 0), 4)           // modo oscuro de la ventana
            a.DwmSetWindowAttribute(h, 33, IntByReference(2), 4)                             // esquinas redondeadas
            val ext = if (type == NONE) Margins(0, 0, 0, 0) else Margins(-1, -1, -1, -1)
            a.DwmExtendFrameIntoClientArea(h, ext)
            a.DwmSetWindowAttribute(h, 38, IntByReference(type), 4) == 0                     // tipo de fondo
        } catch (_: Throwable) { false }
    }
}
