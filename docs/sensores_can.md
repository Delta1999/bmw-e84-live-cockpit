# Sensores por CAN — Radio 825X Pro en BMW X1 E84

Estado a 2026-11-01. Origen de los datos: tramas MCU→Android del protocolo
**BMW (Zmyt)** (`libcan59.so`, clase `CCanBMW_ZMYT`), leídas por `logcat`
(etiqueta `[lgb]CanNative`, líneas «Rx: …»). No se ha tocado nada en la radio.

## Formato de trama

```
2E | tipo | len | datos… | checksum
checksum = (0x2D − suma de todos los bytes anteriores) & 0xFF
```

## 1. Sensores que SÍ llegan por CAN

| Dato | Trama | Dónde / fórmula | Estado |
|---|---|---|---|
| Velocidad | 0x18 | campo `Speed` | Decodificado; **sin comprobar en marcha** |
| RPM | 0x18 | campo `Rpm` | Decodificado; sin comprobar en marcha |
| Kilometraje total | 0x18 | campo `Distance` | **Verificado en coche** (237 236 km, coincide con el cuadro) |
| Autonomía | 0x18 | campo `EndurOil` | **Verificado** (121 km) |
| Combustible restante | 0x18 | campo `Syyl` | **Verificado** (~8 L) |
| Temperatura exterior | 0x12 | `byte5 × 5 − 400` en décimas de °C | Decodificado |
| Luces | 0x12 | bits de estado | Decodificado |
| Intermitentes | 0x12 | bits de estado | Decodificado |
| Freno de mano | 0x12 | bits de estado | Decodificado |
| Puertas | 0x12 | bits de estado | Decodificado |
| Marcha | 0x12 | byte 1 | **Confirmado** vía `requestCarBaseInfo()[24]`: P=0, R=1, N=2, D=4 |
| Radar de aparcamiento | 0x26 | 2 grupos de 4 sensores | Decodificado |
| Fecha y hora del coche | 0x34 | — | Decodificado |
| Teclas del volante/mandos | 0x21 / 0x22 | — | Sin identificar qué botón es cuál |
| Versión del módulo | 0x30 | cadena con contador | Informativo |

La trama 0x2E (estado) existe en el código pero no se ha visto en el coche.

## 2. Sensores que FALTAN

| Dato | Situación |
|---|---|
| **Temperatura del motor / refrigerante** | No existe en el protocolo Zmyt. Solo se podría obtener por OBD2 (no comprobado) o con otro protocolo CAN. |
| Temperatura / presión de aceite | No aparece en ninguna trama. |
| Presión de turbo, par, carga | No aparece. |
| Marcha engranada (mapeo) | El dato llega (byte 1 de 0x12) pero falta confirmar qué valor es cada marcha. |
| Velocidad y RPM en movimiento | Decodificadas desde el código, pero solo comprobadas con el coche parado. |
| Parcial (trip) | No lo manda el coche; lo calcularía la app integrando velocidad en el tiempo. |
| Teclas | Llegan, pero sin tabla botón → código. |

Consecuencia para el dashboard: el indicador de «temperatura» del diseño de
referencia mostraría la **temperatura exterior**, no la del motor.

## 3. Por qué se mantiene CAN 176 «BMW (Zmyt)»

- La radio tiene un perfil etiquetado «X1» / E84, pero **el que funciona bien
  es el índice 176** (`Can_Com_Para.bin` = `b0 00 00 00 01 00 00 00`).
- Con 176 se verificó en el coche que kilometraje, autonomía y combustible
  coinciden con el cuadro. Eso es una prueba real; la etiqueta de un perfil no
  garantiza que el protocolo case con el coche.
- El mismo ajuste está documentado en otra 825X Pro de un BMW E90
  (PanduruIonut/bmw-e90-android-headunit-825x): 176 = `CanBmwZmytWithCD`.
- Cambiar el índice puede dejar de decodificar lo que ya funciona y obliga a
  reabrir el menú de fábrica (8878), donde además el botón *Device ID* borra
  el sistema. Riesgo alto, beneficio nulo hoy.
- **Prueba del usuario (2026-11-01):** el 176 venía por defecto; al probar el perfil «E84» dejaron de funcionar
  los mandos del volante y los botones del iDrive multimedia. Con el 176 sí funcionan. Motivo extra para no cambiarlo.
- Regla: **no cambiar el índice 176** sin decisión expresa del usuario.

## Pendientes de verificación

1. Con el coche en marcha: confirmar Speed y Rpm contra el cuadro.
2. Registrar 0x12 cambiando de marcha para fijar el mapeo.
3. Pulsar cada tecla y anotar la trama 0x21/0x22.
4. Comprobar si `com.ts.can.carinfo.ICarInfoService` o el broadcast
   `com.ts.can.BROADCAST_CAN_INFO` (vistos en `MainUI.apk`) son accesibles a
   una app externa; si no, se leerá por logcat.
5. Valorar OBD2 para la temperatura del motor.

## Verificado en el coche el 2026-11-01 (vía `requestCarBaseInfo()` de `CarInfoService`)
Speed [2], Rpm [3], EndurOil [13], Distance [14], Syyl [30] (L), OutTemp [67] (`v×0,5−40` °C), HighBeam [20], TurnLeft [17],
TurnRight [18], FootBrake [22], HandBrake [23], Stalls [24] (P0 R1 N2 D4) funcionan con el 176.
**WaterTemp [4] y OilTemp [68] no llegan (siempre 0)**: hay que usar OBD2 o probar otro perfil.
