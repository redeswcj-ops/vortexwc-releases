# Código fuente de VortexWC para Android

Copyright (C) 2026 VortexWC. Se distribuye bajo la licencia [GNU GPL versión 3](LICENSE), sin ninguna garantía.

El código de cada versión publicada está en la etiqueta de esa versión.

## Compilar

Requiere JDK 17, Gradle 8.7, Python 3 con pip y el SDK de Android 34.

```
gradle testDebugUnitTest assembleDebug
```

Para firmar una versión `release` con tu propia clave, indica la ruta de tu archivo de propiedades con `-PVORTEX_FIRMA=ruta`.

Los paquetes de Python y yt-dlp se descargan durante la compilación, con versión y huella fijas (`app/src/main/python/requirements.txt` y `app/build.gradle.kts`).

## Componentes de otros proyectos incluidos en el APK

| Componente | Licencia | Código fuente |
|---|---|---|
| youtubedl-android 0.18.1 (incluye Python, FFmpeg y QuickJS) | GPL-3.0 | https://github.com/yausername/youtubedl-android |
| FFmpeg, con x264 y x265 | GPL-3.0 o posterior en esta compilación | https://ffmpeg.org y https://github.com/termux/termux-packages |
| gallery-dl 1.32.23 | GPL-2.0 | https://github.com/mikf/gallery-dl |
| yt-dlp 2026.12.12 | Unlicense | https://github.com/yt-dlp/yt-dlp |
| requests | Apache-2.0 | https://github.com/psf/requests |
| urllib3 | MIT | https://github.com/urllib3/urllib3 |
| certifi | MPL-2.0 | https://github.com/certifi/python-certifi |
| idna | BSD-3-Clause | https://github.com/kjd/idna |
| charset-normalizer | MIT | https://github.com/jawah/charset_normalizer |
| AndroidX, Jetpack Compose, Kotlin y Coil | Apache-2.0 | https://github.com/androidx/androidx, https://github.com/JetBrains/kotlin, https://github.com/coil-kt/coil |

La app muestra la lista completa y los textos en su pantalla «Licencias».

`app/src/main/python/vortex_gallery.py`, que usa gallery-dl en un proceso aparte, puede usarse también con la GPL versión 2.
