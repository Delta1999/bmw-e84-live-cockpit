# Análisis técnico — BMW E84 Live Cockpit

## Contexto y objetivo
La radio Android 825X Pro de un BMW X1 E84 trae una interfaz genérica. El objetivo era sustituirla por un cuadro digital propio (estilo SimHub/M2) con datos **reales** del coche, empezando por el cuadro y dejando el lanzador para después.

## Decisiones técnicas
1. **Un solo `index.html` con canvas 2D, sin dependencias.** Se renderiza en el WebView de Android 9 de la radio, que es lento y viejo. La capa estática (esferas, marcas, bisel) se cachea en un canvas fuera de pantalla y solo se redibuja la aguja cada fotograma, con interpolación exponencial (`k = 1 − e^(−10·dt)`) para movimiento suave.
2. **Una sola fuente de verdad.** La app Android no tiene su copia del HTML: `build.sh` lo copia desde `dashboard/web/`. Así el navegador de escritorio sirve de banco de pruebas, con una API `window.dash.set({...})` y sliders de simulación.
3. **Android sin Gradle.** `javac` + `d8` + `aapt2` + `apksigner` en un script de 12 líneas: APK de ~78 KB y sin descargar dependencias.
4. **Datos de dos fuentes:** (a) el flujo CAN que la propia radio ya decodifica (velocidad, RPM, luces, combustible…), validado contra el cuadro original; (b) lectura OBD por BLE de lo que la radio no expone (temperatura de aceite/refrigerante, presión de turbo, hollín del DPF, DSC), tras comprobar que las centralitas hablan KWP2000 y no UDS.
5. **Modo noche por posición solar** (`wantNight`), sin depender de un sensor de luz: se calcula en UTC con latitud/longitud configurables, enciende 20 minutos antes de la puesta y se prueba con `check_noche.mjs` en tres zonas horarias, incluido el meridiano de cambio de fecha.
6. **Navegación sin SDK de mapas:** Google Maps y Waze publican maniobra, distancia, calle y hora de llegada en una notificación; un `NotificationListenerService` la lee (el usuario concede el permiso una vez).

## Problemas reales resueltos
- La fuente tipográfica original la rechazaba el navegador (subtabla `cmap` formato 4 con longitud declarada de 672 bytes y solo 410 reales); se diagnosticó con el validador del navegador y se reparó con `fontTools`. *(La fuente en sí no se publica.)*
- Etiquetas del velocímetro que se pisaban con las marcas, aguja que rozaba la lectura digital a ~160 km/h, indicador de combustible oculto bajo el bisel y una muesca en el anillo cromado por una regla `evenodd`.
- El emparejamiento Bluetooth clásico falla en la radio; BLE sí conecta sin emparejar.

## Verificación
- `node dashboard/web/check_noche.mjs` → `wantNight OK` (ejecutado al preparar este repositorio).
- Pruebas de lógica pura en Java (`dashboard/android/test.sh`): **no se han podido ejecutar al preparar el repositorio** (no hay JDK ni Android SDK en esta máquina).
- Validado en el coche en su día: kilometraje, autonomía y nivel de combustible del flujo CAN coinciden con el cuadro original; `dash.apk` instalado en la radio.

## Limitaciones
- Solo probado en un coche (X1 E84 sDrive18d, motor N47) y en una radio concreta; los PIDs son de esa combinación.
- Algunas fórmulas de decodificación CAN del simulador web (`web-simulador/`) están sin verificar; el valor contrastado es el del flujo de la radio.
- El simulador y el cuadro comparten ideas pero no código; habría que unificarlos.
- Sin pruebas automáticas de la UI ni integración continua.
- Los logs de captura, firmwares y ficheros de ECU de terceros no se publican.

## Qué demuestra
Ingeniería inversa de protocolos de automoción (CAN, ELM327/BLE, KWP2000), desarrollo embebido sobre Android con herramientas mínimas, gráficos 2D de alto rendimiento en hardware limitado y trabajo disciplinado con datos medidos frente a supuestos.
