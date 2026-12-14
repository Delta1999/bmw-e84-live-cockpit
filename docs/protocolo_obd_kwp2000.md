# Protocolo OBD y PIDs descubiertos

## Ingeniería inversa del vLinker BM+

- Capturas hechas con la app «sonda» (carpeta `captura_can/`); los logs en bruto no se publican.
- Dispositivo BLE "vLinker BM-IOS", ELM327 v2.2, protocolo ISO 15765-4 CAN 11/500.
- Secuencia de arranque típica: ATZ, ATE0, ATSP0, 0100, 0902.
- Todas las ECU hablan **KWP2000** (no UDS) por D-CAN en formato BMW-FAST: `8L <ECU> F1 <datos>`.
- Direcciones: DDE (motor) 0x12, EGS (cambio) 0x18, cuadro 0x60, DSC 0x29.

## PIDs descubiertos

Fórmula general: valor = raw × MUL + ADD.

### Motor (DDE 0x12) — petición KWP `2C 10 <ID16>…`, respuesta `6C 10`

| Medida | ID | Escala |
|---|---|---|
| Temp. aceite | 0x0458 | ×0.01 −100 °C |
| Presión turbo real | 0x076D | ×0.091554 hPa |
| Presión turbo objetivo | 0x01F4 | ×0.091554 hPa |
| Refrigerante | 0x0547 | ×0.01 −100 °C |
| Depósito combustible | 0x0384 | ×0.001907 l |
| Hollín DPF | 0x03EA | ×0.015259 g |
| Regeneraciones DPF | 0x0407 | ×1 |
| Aire de carga | 0x076F | ×0.01 −100 °C |
| Escape pre-DPF | 0x041B | ×0.031281 −50 °C |

Otros (ver INVENTARIO.md): temp. aceite a CAN 0x01BA, temp. combustible 0x0385, batería IBS corriente/temp./tensión 0x01B2/0x01B8/0x01B9, presión escape pre-turbo 0x03E0, estado DPF 0x0404/0x03EE/0x05AA.

### Cambio (EGS 0x18)
Marcha `21 0A`; marcha en pantalla `22 DA 20`; temp. aceite `21 01` (°C = raw − 48); contadores D/S/M `22 DA 37`; posición solicitada `22 44 2B`.

### Cuadro (komb87, 0x60)
`21 0A`, litros = raw / 128.

### DSC (dxc_90, 0x29)
`21 02`, valores con signo little-endian: ángulo de volante, guiñada, presión de freno, aceleración lateral/longitudinal.

## Protocolo CAN de la radio (Zmyt)

Trama del MCU: `2E | tipo | len | datos | checksum`, con checksum = (0x2D − suma) & 0xFF.
Tipos: 0x12 info básica, 0x18 datos dinámicos, 0x21/0x22 teclas, 0x26 radar, 0x30 versión, 0x34 fecha/hora.
La temperatura de motor/refrigerante **no** viene en Zmyt: hay que sacarla por OBD.

## Dashboard

Prototipo HTML canvas 1280×720, estilo M2 SimHub, API `window.dash.set({...})`.
APK Android: `01_.../dashboard/android/` (se compila con `build.sh`, resultado `dash.apk`).
Ideas pendientes: `dashboard/MEJORAS.md`.

## Qué NO se copió (a propósito)

- Zips "Dashboard Update" y "BMW LOGO File", `dashboard (N).zip` en cuarentena (duplicados/blobs externos).
- Venv de Python (94 MB) y cachés/builds.
- Historial `.gemini/precision-obd-monitor`.
