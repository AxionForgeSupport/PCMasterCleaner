<p align="center">
  <img src="src/main/resources/icon.png" alt="PC Master Cleaner" width="128">
</p>

<h1 align="center">PC Master Cleaner</h1>

<p align="center">
  Limpieza y análisis de tu PC con Windows, en español e inglés.
</p>

<p align="center">
  <strong>Versión 2.5.0</strong> · Kotlin · Compose Desktop · Windows
</p>

## Qué hace

PC Master Cleaner analiza tu computadora y te muestra qué está ocupando espacio antes de limpiar: archivos temporales y cachés, descargas, duplicados, programas de inicio, aplicaciones instaladas y restos de programas, además de herramientas para revisar el disco y el espacio de Docker y modelos de IA.

- Análisis del disco y de las carpetas que más espacio ocupan.
- Limpieza de temporales, cachés y descargas, revisando la lista antes de borrar.
- Buscador de archivos duplicados y de archivos grandes.
- Revisión de programas de inicio y de aplicaciones instaladas.
- Historial de limpiezas y punto de restauración antes de borrar.
- Interfaz en español e inglés, con temas de color.

## Tecnología

- Kotlin 2.2.20
- Compose Desktop (JetBrains Compose 1.9.0)
- Instalador para Windows con Inno Setup (`PC Master Cleaner.iss`)

## Compilar

En Windows, con un JDK compatible instalado:

```bat
gradlew.bat build
```

El script `build.ps1` genera la distribución y el instalador.

---

Hecho por AxionForge.
