# Trazo

Visor de rutas GPX para Android con mapa claro de estilo deportivo, color verde pistacho
y un puntero que marca dónde estás mientras sigues la ruta.

## Qué hace
- Abre un .gpx (botón "Abrir GPX" o desde el gestor de archivos), ponle el nombre que quieras y guárdalo en "Mis rutas" (renombrar y borrar con pulsación larga).
- Dibuja el trazado en pistacho; la parte ya recorrida se oscurece.
- Puntero GPS con un cono que señala hacia dónde apunta el móvil (brújula); "Centrar" te sigue y mantiene la pantalla encendida.
- Mapa giratorio con dos dedos; la brújula marca el norte y al tocarla alterna "norte arriba" y "mi dirección arriba".
- Distancia total, desnivel positivo, distancia restante, aviso de "fuera de ruta" (>60 m) y perfil de altitud.
- Dos mapas: Claro (Esri World Topo) y Satélite (Esri).

## Conseguir el APK sin instalar nada (GitHub Actions)
1. Crea un repositorio en GitHub y sube el contenido de esta carpeta a la rama `main`.
2. La acción "Compilar APK" se lanza sola (~4 min).
3. Descarga `Trazo.apk` desde la sección **Releases** del repo (directamente desde el móvil).
4. Instálalo permitiendo "instalar apps desconocidas" para tu navegador.

## Compilar en local
Abre la carpeta con Android Studio (Hedgehog o superior) y pulsa Run, o ejecuta `gradle assembleRelease`
con Gradle 8.7+ y JDK 17.

Requisitos: Android 8.0 (API 26) o superior. Los mapas necesitan conexión a internet (las teselas vistas quedan en caché).
