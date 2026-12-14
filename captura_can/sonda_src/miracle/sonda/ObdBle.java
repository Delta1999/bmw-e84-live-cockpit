package miracle.sonda;

import android.bluetooth.*;
import android.bluetooth.le.*;
import android.content.Context;
import android.os.Build;
import android.util.Log;
import java.util.UUID;

/** Prueba de solo lectura: ELM327 por BLE (servicio 18F0). Pide 0105 (refrigerante) y 015C (aceite). */
public class ObdBle extends BluetoothGattCallback {
    static final String TAG = "MIRACLE_OBD";
    static final UUID SVC = UUID.fromString("000018f0-0000-1000-8000-00805f9b34fb");
    static final UUID RX = UUID.fromString("00002af0-0000-1000-8000-00805f9b34fb");   // notificaciones
    static final UUID TX = UUID.fromString("00002af1-0000-1000-8000-00805f9b34fb");   // escritura
    static final UUID CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");
    // Solo ATxx de configuración del adaptador y PIDs de lectura del modo 01
    // Solo configuración del adaptador (ATxx) y lecturas: modo 01 (datos), 03 (averías guardadas), 09 (VIN). Nunca 04 (borrar).
    final java.util.ArrayList<String> q = new java.util.ArrayList<>(java.util.Arrays.asList(
        "ATZ", "ATE0", "ATL0", "ATS0", "ATH0", "ATSP0", "0100", "ATDP", "0902", "0904", "03"));

    public interface Out { void line(String s); }

    final Out out; BluetoothGatt gatt; BluetoothGattCharacteristic tx;
    final StringBuilder buf = new StringBuilder(); int idx = -1;
    final java.util.HashSet<String> done = new java.util.HashSet<>();

    public ObdBle(Out out, boolean diag) {
        this.out = out;
        if (diag) {
            // Diagnóstico BMW (D-CAN, direccionamiento extendido): cabecera 6F1 + byte de ECU. SOLO servicio 22 (lectura).
            q.clear();
            q.addAll(java.util.Arrays.asList("ATZ", "ATE0", "ATL0", "ATS0", "ATH1", "ATCAF0", "ATSP6", "ATSH6F1",
                "12 03 22 F1 90",      // ECU motor (0x12): VIN, comprobar que contesta
                "12 03 22 58 22",      // pista sin confirmar: temperatura de aceite
                "12 03 22 58 21", "12 03 22 58 23",
                "18 03 22 F1 90",      // ECU caja de cambios (0x18): comprobar que contesta
                "ATH0"));
        }
    }

    void say(String s) { Log.i(TAG, s); out.line(s); }

    /** Escanea 15 s los anuncios BLE, los registra todos y se conecta al primero que parezca el adaptador. */
    public void scan(final Context c) {
        BluetoothLeScanner sc = BluetoothAdapter.getDefaultAdapter().getBluetoothLeScanner();
        if (sc == null) { say("sin escáner BLE"); return; }
        final java.util.HashSet<String> vistos = new java.util.HashSet<>();
        final ScanCallback cb = new ScanCallback() {
            boolean conectado;
            @Override public void onScanResult(int t, ScanResult r) {
                BluetoothDevice d = r.getDevice();
                String n = r.getScanRecord() != null ? r.getScanRecord().getDeviceName() : null;
                String id = d.getAddress();
                if (vistos.add(id)) say("BLE visto: " + id + " nombre=" + n + " rssi=" + r.getRssi()
                    + " uuids=" + (r.getScanRecord() != null ? r.getScanRecord().getServiceUuids() : null));
                boolean es = n != null && (n.toLowerCase().contains("vlinker") || n.toLowerCase().contains("obd") || n.toLowerCase().contains("elm"));
                boolean u = r.getScanRecord() != null && r.getScanRecord().getServiceUuids() != null
                    && r.getScanRecord().getServiceUuids().toString().toLowerCase().contains("18f0");
                if ((es || u) && !conectado) { conectado = true; sc.stopScan(this); say("candidato " + id); start(c, id); }
            }
            @Override public void onScanFailed(int e) { say("fallo de escaneo " + e); }
        };
        say("escaneando BLE…");
        sc.startScan(cb);
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> { sc.stopScan(cb); say("fin del escaneo, " + vistos.size() + " dispositivos"); }, 15000);
    }

    public void start(Context c, String addr) {
        BluetoothAdapter ad = BluetoothAdapter.getDefaultAdapter();
        if (ad == null || !ad.isEnabled()) { say("Bluetooth apagado"); return; }
        BluetoothDevice d = ad.getRemoteDevice(addr);
        say("conectando BLE a " + addr);
        gatt = d.connectGatt(c, false, this, BluetoothDevice.TRANSPORT_LE);
    }

    public void stop() { if (gatt != null) { gatt.close(); gatt = null; } }

    @Override public void onConnectionStateChange(BluetoothGatt g, int status, int state) {
        say("estado=" + state + " status=" + status);
        if (state == BluetoothProfile.STATE_CONNECTED) g.discoverServices();
    }

    @Override public void onServicesDiscovered(BluetoothGatt g, int status) {
        for (BluetoothGattService s : g.getServices()) say("servicio " + s.getUuid());
        BluetoothGattService s = g.getService(SVC);
        if (s == null) { say("no hay servicio 18F0"); return; }
        BluetoothGattCharacteristic rx = s.getCharacteristic(RX);
        tx = s.getCharacteristic(TX);
        if (rx == null || tx == null) { say("faltan características 2AF0/2AF1"); return; }
        tx.setWriteType(BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE);
        g.setCharacteristicNotification(rx, true);
        BluetoothGattDescriptor cc = rx.getDescriptor(CCCD);
        cc.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
        g.writeDescriptor(cc);
    }

    @Override public void onDescriptorWrite(BluetoothGatt g, BluetoothGattDescriptor d, int status) {
        say("notificaciones activas status=" + status);
        next();
    }

    @Override public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c) {
        buf.append(new String(c.getValue()));
        if (buf.indexOf(">") >= 0) {
            String r = buf.toString().replace("\r", " ").replace(">", "").trim();
            buf.setLength(0);
            String cmd = q.get(idx);
            say("<" + cmd + "> " + r + decode(cmd, r));
            expand(cmd, r);
            next();
        }
    }

    String decode(String cmd, String r) {
        String h = r.replace(" ", "");
        try {
            if (cmd.equals("0105") && h.contains("4105")) return "  => refrigerante " + (Integer.parseInt(h.substring(h.indexOf("4105") + 4, h.indexOf("4105") + 6), 16) - 40) + " °C";
            if (cmd.equals("015C") && h.contains("415C")) return "  => aceite " + (Integer.parseInt(h.substring(h.indexOf("415C") + 4, h.indexOf("415C") + 6), 16) - 40) + " °C";
            if (cmd.equals("010C") && h.contains("410C")) { int i = h.indexOf("410C") + 4; return "  => rpm " + Integer.parseInt(h.substring(i, i + 4), 16) / 4; }
        } catch (Throwable t) { return "  (no interpretable)"; }
        return "";
    }

    /** Tras cada 01x0 (00,20,40…) añade los PIDs que el coche dice soportar. */
    void expand(String cmd, String r) {
        if (!cmd.matches("01[0-9A-F]{2}") || !done.add(cmd)) return;
        int base = Integer.parseInt(cmd.substring(2), 16);
        if (base % 0x20 != 0) return;
        String h = r.replace(" ", ""), tag = "41" + cmd.substring(2);
        int i = h.indexOf(tag);
        if (i < 0 || h.length() < i + 12) return;
        long m = Long.parseLong(h.substring(i + 4, i + 12), 16);
        int pos = q.indexOf(cmd) + 1;
        for (int b = 0; b < 32; b++) if ((m & (1L << (31 - b))) != 0) {
            int pid = base + b + 1;
            String c = String.format("01%02X", pid);
            if (pid % 0x20 == 0) { if (!q.contains(c)) q.add(c); }      // siguiente bloque, al final
            else if (!q.contains(c)) q.add(pos++, c);
        }
    }

    void next() {
        idx++;
        if (idx >= q.size()) { say("fin de la secuencia (" + q.size() + " comandos)"); return; }
        String cmd = q.get(idx);
        tx.setValue((cmd + "\r").getBytes());
        say(">" + cmd);
        gatt.writeCharacteristic(tx);
    }
}
