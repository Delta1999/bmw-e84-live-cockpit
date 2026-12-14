/* ==========================================================================
   BMW E84 / E90 CAN BUS DECODER & JLY MCU PROTOCOL DRIVER
   ========================================================================== */

class BMWCANProtocol {
    constructor(onDataCallback, onLogCallback) {
        this.onData = onDataCallback;
        this.onLog = onLogCallback;
        
        this.port = null;
        this.reader = null;
        this.writer = null;
        this.socket = null;
        
        this.activeSource = 'sim'; // 'sim', 'webserial', 'websocket', 'elm'
        this.isConnected = false;
        
        this.currentModel = 'SET@E84_X1';
    }

    log(msg, type = 'sys') {
        if (this.onLog) this.onLog(msg, type);
    }

    // Connect via WebSerial API (Chrome / Android WebView with WebUSB/WebSerial)
    async connectWebSerial(baudRate = 115200) {
        if (!('serial' in navigator)) {
            this.log('[ERROR] WebSerial API no soportado en este navegador/radio. Usando modo simulado o WebSocket.', 'sys');
            alert('WebSerial API no está soportado en este navegador. Puedes usar el puente WebSocket OBD.');
            return false;
        }

        try {
            this.log(`[SYS] Solicitando puerto serie (Baudrate: ${baudRate})...`, 'sys');
            this.port = await navigator.serial.requestPort();
            await this.port.open({ baudRate: parseInt(baudRate) });

            this.writer = this.port.writable.getWriter();
            this.reader = this.port.readable.getReader();

            this.isConnected = true;
            this.activeSource = 'webserial';
            this.log('[SYS] ¡Conectado con éxito al puerto serie MCU JLY!', 'sys');

            // Send initial E84 configuration command
            await this.sendMCUCommand('SET@E84_X1');

            this.readSerialLoop();
            return true;
        } catch (err) {
            this.log(`[ERROR] Fallo al conectar WebSerial: ${err.message}`, 'sys');
            return false;
        }
    }

    async readSerialLoop() {
        let buffer = '';
        try {
            while (this.isConnected && this.reader) {
                const { value, done } = await this.reader.read();
                if (done) break;
                if (value) {
                    const text = new TextDecoder().decode(value);
                    buffer += text;
                    const lines = buffer.split('\n');
                    buffer = lines.pop(); // Keep incomplete line

                    for (const line of lines) {
                        this.parseRawFrame(line.trim());
                    }
                }
            }
        } catch (err) {
            this.log(`[ERROR] Error de lectura serie: ${err.message}`, 'sys');
        }
    }

    // Connect via WebSocket OBD Bridge (e.g. obd_bridge.py / python websocket server)
    connectWebSocket(url = 'ws://localhost:8765') {
        this.log(`[SYS] Conectando al puente WebSocket CAN (${url})...`, 'sys');
        try {
            this.socket = new WebSocket(url);

            this.socket.onopen = () => {
                this.isConnected = true;
                this.activeSource = 'websocket';
                this.log('[SYS] ¡Conectado al servidor WebSocket OBD CAN E84!', 'sys');
                this.sendMCUCommand('SET@E84_X1');
            };

            this.socket.onmessage = (event) => {
                this.parseRawFrame(event.data);
            };

            this.socket.onerror = (err) => {
                this.log(`[ERROR] Error en WebSocket CAN: ${err}`, 'sys');
            };

            this.socket.onclose = () => {
                this.isConnected = false;
                this.log('[SYS] WebSocket CAN desconectado.', 'sys');
            };
        } catch (e) {
            this.log(`[ERROR] Excepción WebSocket: ${e.message}`, 'sys');
        }
    }

    // Disconnect
    async disconnect() {
        this.isConnected = false;
        if (this.reader) {
            await this.reader.cancel();
            this.reader.releaseLock();
        }
        if (this.writer) {
            this.writer.releaseLock();
        }
        if (this.port) {
            await this.port.close();
        }
        if (this.socket) {
            this.socket.close();
        }
        this.log('[SYS] Conexión CAN cerrada.', 'sys');
    }

    // Transmit command to MCU (e.g. SET@E84_X1, Fault reset, GetCIDInfo)
    async sendMCUCommand(cmdString) {
        this.currentModel = cmdString;
        this.log(`[TX CMD] Enviando comando MCU: ${cmdString}`, 'tx');

        if (this.activeSource === 'webserial' && this.writer) {
            const encoder = new TextEncoder();
            await this.writer.write(encoder.encode(cmdString + '\r\n'));
        } else if (this.activeSource === 'websocket' && this.socket && this.socket.readyState === WebSocket.OPEN) {
            this.socket.send(JSON.stringify({ type: 'cmd', command: cmdString }));
        }
    }

    // Parse incoming raw CAN frame / MCU text string
    parseRawFrame(rawStr) {
        if (!rawStr) return;

        // Example raw inputs from JLY MCU binary / ELM:
        // "RX 0x1C4: 08 34 2E 00 12 00 00 00"
        // "0x1A0 0A F0 11 0B 00 00 00 00"
        // "umsg rx 05 20 02 03 06"

        this.log(`[RX RAW] ${rawStr}`, 'rx');

        // Regex parser for CAN ID and 8 bytes hex payload
        const canRegex = /(?:0x)?([0-9A-Fa-f]{3})\s*:?\s*([0-9A-Fa-f]{2}(?:\s+[0-9A-Fa-f]{2}){7})/;
        const match = rawStr.match(canRegex);

        if (match) {
            const canId = parseInt(match[1], 16);
            const bytes = match[2].split(/\s+/).map(b => parseInt(b, 16));

            this.decodeBMWFrame(canId, bytes);
        }
    }

    // BMW E84 / E90 CAN Signal Mapping Engine
    decodeBMWFrame(canId, b) {
        const decoded = {};

        switch (canId) {
            // CAN ID 0x1A0: Motor RPM & Engine Speed (DDE EDC17C41)
            case 0x1A0:
                // RPM = ((Byte 3 << 8) | Byte 2) / 4
                decoded.rpm = Math.round(((b[3] << 8) | b[2]) / 4);
                break;

            // CAN ID 0x1C4: Wheel Speed / Vehicle Speed
            case 0x1C4:
                // Speed = ((Byte 1 & 0x0F) << 8 | Byte 0) / 16
                decoded.speed = Math.round(((b[1] & 0x0F) << 8 | b[0]) / 16);
                break;

            // CAN ID 0x396: Engine Coolant & Oil Temp
            case 0x396:
                // Temp = Byte 1 - 48
                decoded.coolantTemp = b[1] - 48;
                decoded.oilTemp = b[2] - 48;
                break;

            // CAN ID 0x349: Fuel Level & Range
            case 0x349:
                decoded.fuelPercent = Math.round((b[0] / 255) * 100);
                decoded.fuelRange = Math.round((b[0] / 255) * 800);
                break;

            // CAN ID 0x1D2: Transmission Gear (E84 Automatic / Manual)
            case 0x1D2:
                const gearCode = b[0] & 0x0F;
                const gearMap = { 0: 'P', 1: 'R', 2: 'N', 3: 'D', 4: 'M1', 5: 'M2', 6: 'M3', 7: 'M4', 8: 'M5', 9: 'M6', 10: 'S' };
                decoded.gear = gearMap[gearCode] || 'D';
                break;

            // CAN ID 0x2FC: Doors & Seatbelts
            case 0x2FC:
                decoded.doorFL = Boolean(b[0] & 0x01);
                decoded.doorFR = Boolean(b[0] & 0x02);
                decoded.doorRL = Boolean(b[0] & 0x04);
                decoded.doorRR = Boolean(b[0] & 0x08);
                decoded.doorHood = Boolean(b[0] & 0x10);
                decoded.doorBoot = Boolean(b[0] & 0x20);
                decoded.seatbelt = Boolean(b[1] & 0x01);
                break;

            // CAN ID 0x264: Lights & Turn Signals
            case 0x264:
                decoded.indLeft = Boolean(b[0] & 0x01);
                decoded.indRight = Boolean(b[0] & 0x02);
                decoded.highBeam = Boolean(b[0] & 0x04);
                decoded.lowBeam = Boolean(b[0] & 0x08);
                break;
        }

        if (Object.keys(decoded).length > 0 && this.onData) {
            this.onData(decoded);
        }
    }
}
