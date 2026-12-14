# Dashboard de referencia

## Fuentes

- **SimHub BMW Dashboard (OverTake):** https://www.overtake.gg/downloads/simhub-bmw-dashboard.78880/
  — la que el usuario eligió como estilo objetivo. Necesita SimHub + UDP Connector; no se instala en Android.
- **BMW M2 SimHub Dash (ibanezcollector):** https://assettocorsamods.io/miscellaneous/bmw_m2_simhub_dash/
  — punto de partida propuesto para velocímetro y RPM. (Descarga externa; no incluida.)

## Diseño visual (OverTake)

- Dos relojes redondos grandes: velocímetro a la izquierda (0–360), RPM a la derecha (0–9 ×1000).
- Agujas rojas.
- Combustible pequeño («74 km») y temperatura, hora, marcha central, coche rojo sobre carretera,
  kilometraje total (00936 km) y parcial (0.7 km).
- Iconos superiores: luces, ABS, control de tracción, freno de mano, intermitentes.

## Layout del M2 (SimHub 9.7.10, 1280×720, fondo negro)

| Elemento | Posición / tamaño | Enlace SimHub | Equivalente CAN (Zmyt) |
|---|---|---|---|
| Fondo | 0,0 · 1280×720 | — | — |
| Velocímetro | 150,155 · 450×450 | `[SpeedMph]/20` | 0x18 `Speed` |
| RPM | 688,155 · 450×450 | `[Rpms]/1000` | 0x18 `Rpm` |
| Barra de combustible | 277,549 · 200×8 | `[Fuel]` | 0x18 `Syyl` / `EndurOil` |
| Marcha | 887,5 · 510 | `[Gear]` | 0x12 byte 1 (**mapeo sin confirmar**) |
| Temperatura | 595,540 | `format([AirTemperature],'0.0°')` | 0x12 temperatura exterior |
| Hora | 1032,640 | `format([DataCorePlugin.CurrentDateTime],'hh:mm')` | 0x34 |
| ABS, TC | texto | — | no disponible |
| Vueltas, posición, etc. | — | — | no aplica (carreras) |

Assets: imágenes de fondo y agujas, `.ressources` (1,2 MB) y fuente `EurostileExtendedBlack.ttf`.
Las previsualizaciones del paquete son **JPG** (no PNG): `01.jpg` (1280×720, pantalla de
arranque con el logo BMW Motorsport, sin relojes), `02.jpg` (1280×720, el dash real) y
`03.jpg` (155×155, miniatura de la 02).

## Estilo observado (02.jpg)

- **Marco:** fondo oscuro con bisel redondeado gris metálico, como un cuadro de instrumentos real.
- **Relojes:** dos esferas de unos 450 px con aro cromado/blanco grueso y fondo de **fibra de carbono**.
  - Izquierda, velocímetro: 0–180 mph de 20 en 20 (en nuestro caso **km/h**), etiqueta pequeña «mph».
  - Derecha, cuentarrevoluciones: 0–8 de 1 en 1, «1min x 1000», con el logo «M2» y las franjas
    tricolor M arriba en el centro, más «READY» / «OFF».
- **Numeración:** blanca, ancha (Eurostile Extended Black); marcas blancas y las últimas en rojo.
- **Agujas:** rojas brillantes, finas y afiladas, con tapa negra en el eje; barrido de ~240°
  (medido en `02.jpg`: el 0 a ~152° y el final a ~28°, ángulos de canvas; el prototipo usa 150° + 240°).
- **Cuña negra inferior** en cada reloj:
  - Izquierda: «CURRENT LAP» en rojo, icono de surtidor con «FUEL REMAINING» y barra de relleno rojo.
  - Derecha: «PREVIOUS LAP» en rojo, recuadro con la marcha («4») y un arco azul→rojo con icono de batería.
- **Centro inferior:** temperatura («65.5°»), «FUEL LAPS», «LAPS», «POSITION» y el aviso
  naranja «Ignition switched on».
- **Esquinas inferiores:** icono de cinturón + «ABS 0 TC 0» (izquierda) y hora «08:08» (derecha).

### Qué se conserva, se quita y se adapta para el X1

| Elemento | Decisión |
|---|---|
| Marco, aros, fibra de carbono, agujas rojas, tipografía | Conservar tal cual |
| Velocímetro mph 0–180 | Pasar a km/h (0–240, a confirmar) |
| Cuentarrevoluciones 0–8 | Escala y zona roja según motor (gasolina/diésel: **sin confirmar**) |
| Barra de combustible + «FUEL REMAINING» | Conservar: `Syyl` (litros) y `EndurOil` (autonomía) |
| Recuadro de marcha | Conservar: byte 1 de 0x12 (mapeo sin confirmar) |
| Temperatura central | Exterior (0x12); la del motor no llega por CAN |
| Hora | 0x34 (hora del coche) |
| Vueltas, posición, vuelta anterior, fuel laps, ABS/TC | Quitar (no hay dato) |
| «Ignition switched on» y arco azul→rojo | Reutilizar para avisos CAN (puertas, luces, freno de mano) o quitar |
| Logo «M2» y franjas M | Sustituir por logo neutro/BMW propio |

## Notas

- El `.simhubdash` solo lo interpreta el renderizador de SimHub: **no es reutilizable tal cual**.
  Solo sirven las imágenes, la fuente y las posiciones como guía.
- Por CAN solo hay **temperatura exterior**, no la del motor (ver `sensores_can.md`);
  el indicador de temperatura del diseño mostraría esa.
- Sin ABS/TC por CAN: esos iconos se omiten o se dejan fijos.
- Camino práctico: app o launcher propio con vistas dibujadas (canvas/SVG) que
  lea las tramas CAN y reproduzca este layout.

## Pendiente

1. ~~Ver las previsualizaciones del M2 para copiar proporciones y estilo~~ (hecho, ver «Estilo observado»).
2. Decidir tecnología de la app (vistas Android propias) y fuente de datos
   (logcat, `BROADCAST_CAN_INFO` o `ICarInfoService`).
3. ~~Prototipo del dashboard con datos CAN simulados~~ (hecho y verificado en navegador el 2026-11-01:
   `dashboard/prototipo/index.html`).

## Qué implementa el prototipo

- Esferas con bisel cromado, fibra de carbono, agujas rojas y Eurostile; velocímetro 0–240 km/h,
  cuentarrevoluciones 0–8 con zona roja provisional desde 6,5.
- Sector negro del velocímetro: litros, barra de combustible (E/F encima) y autonomía.
- Sector negro del cuentarrevoluciones: recuadro de marcha (P/R/N/D + número), como en el M2.
- Logo propio en el cuentarrevoluciones (sitio del «///M2»): franjas tricolor + «X1» en cursiva; texto en `CFG.logo`.
- Arco azul→rojo del M2 (allí, consumo en mpg) reutilizado como **temperatura del motor** 50–130 °C
  (azul < 70, rojo > 110; `CFG.engArc`): marcas que se encienden hasta el valor; con `engTemp: null` quedan apagadas.
- Entre relojes: temperatura exterior. Fila inferior: kilometraje total y hora.
- Fila superior de testigos (estilo OverTake): intermitentes, largas, freno de mano, puertas.
- Panel de simulación (sliders + ciclo automático) y API `window.dash.set({...})`.
- No implementado (decisión pendiente): avisos tipo «Ignition switched on», marco gris exterior.
