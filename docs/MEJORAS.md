# Dashboard MIRACLE — mejoras y novedades (2026-11-10)

## Noche naranja: qué pasa
- El modo Auto decide con la fecha/hora **de la radio** + puesta de sol en Cádiz (`CFG.lat/lon`), noche desde 20 min antes de la puesta. El dash no tiene reloj propio ni usa las luces del coche.
- En el navegador funciona (21:54 → ámbar). Si en el coche sigue en día de noche: (1) reloj/zona horaria/fecha de la radio mal, (2) el APK de 18:31 no está instalado, (3) solo cambian números, marcas, agujas y texto; el bisel plateado y los testigos no se tiñen.
- Cambios de hoy: el selector **Luz** recuerda Día/Noche entre arranques y enseña `reloj HH:MM → Auto: noche/día` para ver qué hora cree la radio. Comprobación: `node dashboard/prototipo/check_noche.mjs`.

## Mejoras
1. **Noche por luces del coche** (`LowBeam` pos. 21 / `Ill` pos. 25 de `requestCarBaseInfo`): más fiable que el reloj. Falta verificar en el coche que el Zmyt rellena esos campos (menú Datos).
2. Teñir el bisel y los testigos en modo noche; atenuar brillo además de cambiar color.
3. ~~Reloj/ubicación del GPS de la radio en vez de Cádiz fijo.~~ **Hecho (2026-11-10):** `MainActivity` envía `loc:{lat,lon,t}` con el último fix (si tiene <60 s); el dash corrige su reloj y recalcula la puesta de sol con esa posición. El cálculo va en UTC (no depende de la zona horaria). Sin fix usa Cádiz. Sin ecuación del tiempo (error de ~15 min en el ocaso). Falta verificarlo en el coche (GPS de la radio).
4. Avisos de temperatura de aceite/refrigerante y de regeneración DPF (confirmar el bit en marcha).
5. Arreglar la animación de las esferas al ocultar el menú izquierdo.
6. Confirmar mapeos CAN sin verificar: marcha, temperatura de motor, escala diésel, capacidad del depósito.

## Novedades posibles
- ~~Consumo medio/instantáneo y tarjeta de viaje~~ **Ya existía** (página «viaje» de la tarjeta central: distancia, tiempo, velocidad media, consumo, depósito, autonomía).
- Marcha grande en modo manual y aviso de cambio.
- ~~Registro de datos (GRABAR) y exportación~~ **Ya existía** (panel «GRABAR SENSORES» en DATOS, CSV).
- ~~Página de mantenimiento~~ **Hecha (2026-11-10):** página «MANTENIMIENTO» en la tarjeta central (toque para cambiar de página) y panel DATOS → «MANTENIM. ›» con botón HECHO por revisión (guarda km y fecha en `localStorage`). Los intervalos de la tabla `MANT` son **supuestos**: ajustar con el libro de mantenimiento. No usa `Maintenance_Mileage` del CAN.
- Paneles de turbo/presión y EGT si el DDE los da.
