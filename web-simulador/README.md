# 🏎️ BMW E84 (X1) / E90 Digital Dashboard & CAN Bus Parameterizer

Aplicación completa de **Cuadro de Instrumentos Digital (Digital Cluster)** y **Parametrizador CAN Bus** diseñada a medida para radios Android de BMW E84 (X1) y E90, basada en las especificaciones y binarios del decodificador MCU **`jly_can_1302_1311_1312`**.

---

## 🌟 Características Principales

1. **4 Estilos / Modos de Iluminación Dinámicos**:
   - **M-Sport**: Estética azul neón con acentos M-Performance y luz de cambio (*Shift Lights*).
   - **Comfort Amber**: El clásico tono ámbar/naranja de iluminación tradicional BMW.
   - **Sport Red**: Cuadro deportivo rojo con telemetría de rendimiento y medidor de Turbo/G-Force.
   - **Eco Pro**: Estilo cian/azul para conducción eficiente.

2. **Telemetría y Esferas Analógico-Digitales (60 FPS)**:
   - **Velocímetro**: 0 a 260 km/h con marcador digital central.
   - **Cuentarrevoluciones**: 0 a 7000 RPM (motor N47 diésel) con selector de marchas (`P`, `R`, `N`, `D`, `M1-M6`, `S`).
   - **Banco de Potencia Dinámico (Dyno)**: Lectura estimada de CV y Par motor (Nm) en tiempo real.
   - **Indicadores de Vehículo**: Puertas abiertas (4 puertas + maletero + capó), temperatura de aceite/refrigerante, voltaje de batería, consumo medio y autonomía.
   - **Luces de Testigo (Telltales)**: Intermitentes, luz larga/cruce, avería de motor (MIL), ABS, DTC, freno de mano, cinturón y presión de neumáticos.

3. **Panel Flotante Parametrizador CAN Bus E84 (`⚙️ CAN BUS E84`)**:
   - **Selector de Perfiles MCU**: Envío del comando nativo `SET@E84_X1` (BMW X1 E84), `SET@E90_260`, `SET@E90_280`, `SET@E60_5_IO`, `SET@Z4_280`, `SET@R56_MINI`.
   - **Comandos de Diagnóstico**: `Fault reset` (Reset de fallos), `GetCIDInfo`, `ShowCMsg`.
   - **Consola de Tráficos CAN Hex**: Monitor en vivo de las tramas decodificadas (`0x1C4` Velocidad, `0x1A0` RPM, `0x396` Temperatura, `0x349` Combustible, `0x2FC` Puertas/Cinturón, `0x264` Luces).
   - **Suite de Simulación**: Deslizadores para probar en vivo sin necesidad de estar conectado al coche.

---

## 🚀 Cómo Ejecutar en tu Radio Android

### Opción A: Directamente desde el navegador de la radio
1. Abre el navegador Chrome o WebView en tu radio Android.
2. Ingresa la dirección IP de tu servidor o abre localmente:
   `http://localhost:8085`
3. Toca el botón **`⚙️ CAN BUS E84`** arriba a la derecha para seleccionar la fuente de datos:
   - **WebSerial**: Si tu radio soporta entrada serie USB directa desde la cajita CAN Bus JLY.
   - **WebSocket**: Conectando con el script de puente Python `obd_can_bridge.py` (`ws://localhost:8765`).
   - **Simulado**: Para demostraciones o pruebas visuales.

### Opción B: Iniciar con el servidor puente Python (`obd_can_bridge.py`)
```bash
python3 ./obd_can_bridge.py
```
Este script abre el puerto de la radio Android (`/dev/ttyUSB0` o el puerto de la MCU JLY a 115200 baud) y sirve el Dashboard automáticamente en `http://localhost:8080`.

---

## 📂 Archivos del Proyecto
* [`index.html`](file://./index.html): Estructura del cuadro, paneles de telemetría y drawer de parametrización.
* [`css/style.css`](file://./css/style.css): Sistema visual con variables HSL, temas M-Sport / Comfort / Sport / Eco Pro.
* [`js/gauges.js`](file://./js/gauges.js): Motor de renderizado en Canvas a 60 FPS con aguja neón y arcos.
* [`js/can_bus.js`](file://./js/can_bus.js): Decodificador de tramas CAN del BMW E84 y driver de protocolo JLY MCU.
* [`js/app.js`](file://./js/app.js): Controlador principal de estado, interactividad y simulación.
* [`obd_can_bridge.py`](file://./obd_can_bridge.py): Servidor puente WebSocket / HTTP.
