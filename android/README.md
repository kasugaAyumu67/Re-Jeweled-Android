# Re-Jeweled en Android

Port de Re-Jeweled (Bejeweled Blitz Live, XBLA, título 58410A57) a Android, sobre ReXGlue v0.10.0: la misma
versión del SDK que usan los ports de Earthworm Jim y Rayman Origins en dispositivos Mali.

> **Estado: primera versión, sin compilar todavía.** El workflow `.github/workflows/android.yml` construye el SDK,
> el juego y el APK en GitHub Actions. Hasta que una ejecución termine en verde, nada de esto está probado en un
> dispositivo. Ver «Lo que falta» más abajo.

## Qué incluye

| Parte | Dónde | Estado |
|---|---|---|
| Juego traducido (ReXGlue) | `generated/default/` (commiteado, no hace falta el `.xex`) | Del proyecto base |
| Punto de entrada del juego | `native/main_android.cpp` | Escrito, sin compilar |
| Importar tu ZIP del juego | `GameImporter.kt` | Escrito |
| Descompresión XCTD en el teléfono | `native/xctd/` → `librejeweled_xctd.so` | Escrito, sin compilar |
| Arranque en pantalla completa (SDLActivity) | `GameActivity.kt` | Escrito |
| Icono de la app | `app/src/main/res/mipmap-*/` (a partir de la imagen que enviaste) | Hecho |
| Opción de pantalla con bordes 16:9 | Ajuste en el lanzador → `--present_letterbox` | Hecho (única modalidad por ahora) |
| Mandos inalámbricos | Los lee SDL directamente | Sin remapeo |

## Lo que falta (en orden)

1. **Compilar y arrancar.** Primera ejecución de CI pendiente. Los puntos de fallo probables son los del port de
   Earthworm Jim (en el repo Earthworm-Jim-HD-Android-Port, `docs/ANDROID-PORT.md`, log de ejecuciones): el SDK para Android, las dependencias de
   escritorio y el enlazado.
2. **Ultrawide sin estirar.** La opción de bordes es la única que funciona. Para mostrar más escenario a los lados hay
   que cambiar el viewport y la proyección del juego, no un ajuste: requiere investigar cómo el código traducido
   dibuja la pantalla de 1280×720.
3. **Controles táctiles sobre el tablero.** Hay que tocar las piedras directamente. El juego se maneja con un cursor
   (stick o cruceta) y A para seleccionar, así que el táctil debe escribir la posición del cursor y disparar la
   selección. Requiere localizar en el código traducido el estado del cursor.
4. **Remapeo de mandos.** Pendiente de diseño (en el repo de Earthworm Jim está `ewj/src/input_remap.cpp`, del
   lado de escritorio).

## Cómo se construye (GitHub Actions)

- Job `sdk`: clona ReXGlue v0.10.0, aplica `native/sdk-patches/` (los parches de Android de Rayman Origins, el mismo SDK),
  copia `native/sdk-overrides/`, compila el SDK y SDL3 como biblioteca compartida, y guarda las cabeceras de libmspack.
  Se guarda en caché si termina bien.
- Job `apk`: compila `libmain.so` (el juego) y `librejeweled_xctd.so` (el decodificador), copia las bibliotecas
  del SDK y `libc++_shared.so` a `app/src/main/jniLibs/`, y genera el APK con Gradle.
- Se ejecuta a mano (`workflow_dispatch`) o al hacer push a `android-port` cuando cambian `android/`, `generated/`,
  `src/` o el propio workflow.

Secretos opcionales para firmar con tu clave: `RJ_KEYSTORE_B64`, `RJ_KEYSTORE_PASSWORD`, `RJ_KEY_ALIAS`,
`RJ_KEY_PASSWORD`. Sin ellos, el APK se firma con una clave temporal de la ejecución.

## Cómo se usa

1. Instala el APK y abre **Re-Jeweled**.
2. Pulsa **IMPORTAR ZIP DEL JUEGO** y elige un ZIP con tu copia legal del juego. Debe contener `Default.xex`,
   `blitz.pak`, `blitzgfx.pak`, `blitztitle.pak`, `blitz.xpr` y las carpetas `loc/`, `properties/` y `video/`.
   El importador descomprime los archivos XCTD una sola vez.
3. Pulsa **JUGAR**.

No se incluye ni se descarga ningún archivo del juego.
