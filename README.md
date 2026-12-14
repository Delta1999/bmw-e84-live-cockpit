# BMW E84 Live Cockpit

**Cuadro de instrumentos digital para un BMW X1 (E84) sobre una radio Android china, alimentado con datos reales del bus CAN del coche y del motor por OBD.**

*English summary: a digital instrument cluster (canvas-rendered speedometer/tachometer, telltales, night mode, navigation from Google Maps/Waze notifications) running as a WebView app on an Android 9 head unit (Autochips 825X Pro). It decodes the head unit's CAN stream and reads engine/gearbox/DSC values over BLE ELM327 using KWP2000 (reverse-engineered). Plain HTML/JS + hand-built Java APKs, no Gradle.*

![Dashboard](docs/img/escena1.png)

## Qué contiene

| Carpeta | Contenido |
|---|---|
| `dashboard/web/` | El cuadro: un único `index.html` (canvas 2D, sin dependencias). Velocímetro 0–240, cuentarrevoluciones, marcha, testigos, combustible, temperatura exterior, modo día/noche automático por posición solar, pantalla «Datos» con los valores crudos |
| `dashboard/android/` | Envoltorio Android (Java, WebView) con servicio de escucha de notificaciones para navegación (Google Maps / Waze), lectura OBD del refrigerante y grabación de sesiones en CSV. `build.sh` compila sin Gradle (javac + d8 + aapt2 + apksigner) |
| `captura_can/` | «Sonda» Android para registrar tramas del adaptador y scripts de captura |
| `tools/` | Utilidades: monitor CAN, búsqueda de la API de la radio, ayudas de `adb` |
| `web-simulador/` | Simulador web alternativo con parametrizador CAN y puente WebSocket (`obd_can_bridge.py`) |
| `docs/` | Sensores CAN conocidos, diseño de referencia, ideas pendientes, protocolos y PIDs |

## Qué se ha averiguado (ingeniería inversa)

- La radio (Autochips AC8257/8259, Android 9, CAN «BMW Zmyt», índice 176) emite tramas `2E | tipo | len | datos | checksum`, con checksum `(0x2D − suma) & 0xFF`; tipos `0x12` (luces, intermitentes, freno, marcha, puertas, temperatura exterior) y `0x18` (velocidad, RPM, kilometraje, autonomía, combustible).
- Valores contrastados con el cuadro original del coche (kilometraje, autonomía, nivel de combustible).
- Un adaptador **vLinker BM+** (ELM327 v2.2 por BLE) permite leer las centralitas por **KWP2000** sobre D-CAN, no UDS: formato BMW-FAST `8L <ECU> F1 <datos>`. Direcciones: motor DDE `0x12`, cambio EGS `0x18`, cuadro `0x60`, DSC `0x29`.
- Detalle de PIDs y escalas en [`docs/protocolo_obd_kwp2000.md`](docs/protocolo_obd_kwp2000.md).

## Aviso

- Proyecto de aficionado, **sin relación con BMW**. «BMW», «M» y «X1» son marcas de sus propietarios; el diseño es una réplica personal de un estilo de cuadro, no un producto.
- Solo **lectura** del bus: el código no envía comandos de escritura a las centralitas.
- No mires ni manipules el cuadro mientras conduces.
- Los firmwares de la radio, los ficheros de ECU de terceros y la fuente tipográfica original **no se incluyen** (licencias ajenas). El cuadro funciona con una fuente de reserva (Arial Black) sin ellos.

## Probar

```bash
cd dashboard/web && python3 -m http.server 8777 --bind 127.0.0.1   # abre http://127.0.0.1:8777 (no funciona con file://)
node dashboard/web/check_noche.mjs                                   # prueba de la lógica de modo noche
```

Para el APK: necesitas Android SDK (build-tools 36, plataforma 36) y JDK; `dashboard/android/build.sh` genera su propia clave de depuración local. `dashboard/android/test.sh` ejecuta las pruebas de la lógica pura en Java.

Más contexto, decisiones y limitaciones en [`docs/ANALISIS.md`](docs/ANALISIS.md).

## Licencia

MIT (solo el código propio).
