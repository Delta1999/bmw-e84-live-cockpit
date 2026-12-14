package miracle.dash;

import android.bluetooth.*;
import android.bluetooth.le.*;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import java.util.UUID;

/** Refrigerante (PID 0105) por BLE con un ELM327 (vLinker, servicio 18F0). Solo lectura. Reintenta si se pierde. */
public class ObdCoolant extends BluetoothGattCallback {
    static final String TAG = "MIRACLE_DASH";
    static final UUID SVC = UUID.fromString("000018f0-0000-1000-8000-00805f9b34fb");
    static final UUID RX = UUID.fromString("00002af0-0000-1000-8000-00805f9b34fb");
    static final UUID TX = UUID.fromString("00002af1-0000-1000-8000-00805f9b34fb");
    static final UUID CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");
    static final String[] INIT = {"ATZ", "ATE0", "ATL0", "ATS0", "ATH0", "ATSP0", "0100"};
    /** KWP2000 sobre D-CAN (BMW): ID 6F1 con byte de dirección extendida = ECU. Si no contesta nadie se vuelve al OBD2 normal. */
    static final String[] INIT_KWP = {"ATZ", "ATE0", "ATL0", "ATS0", "ATH0", "ATSTC8", "ATSP6", "ATSH6F1", "ATFCSH6F1"};

    /** Petición KWP: ECU, bytes de la petición, prefijo de la respuesta positiva. */
    static final class Job {
        final int ecu; final String req, tag;
        Job(int ecu, String req, String tag) { this.ecu = ecu; this.req = req; this.tag = tag; }
    }
    // DDE 0x12: 2C 10 + 2 IDs de 16 bits (con la dirección extendida y el PCI, una trama sencilla admite 6 bytes: 2 IDs)
    static final Job[] JOBS = {
        new Job(0x12, "2C10076D01F4", "6C10"),                     // 0 turbo real, turbo objetivo
        new Job(0x12, "2C1004580547", "6C10"),                     // 1 aceite, refrigerante
        new Job(0x12, "2C10076F0384", "6C10"),                     // 2 aire de carga, depósito
        new Job(0x12, "2C1003EA0407", "6C10"),                     // 3 hollín DPF, regeneraciones
        new Job(0x18, "210A", "610A"),                             // 4 EGS: marcha real
        new Job(0x18, "22DA20", "62DA20"),                         // 5 EGS: marcha en el cuadro (0 = D; 5–12 = modo M/S)
        new Job(0x18, "2101", "6101"),                             // 6 EGS: temperatura del aceite de la caja
        new Job(0x29, "2102", "6102"),                             // 7 DSC: volante y aceleraciones
        new Job(0x12, "2C1015E5083B", "6C10"),                     // 8 cadena: offset árbol de levas (u16), evaluación del árbol (u8)
        new Job(0x12, "2C10083A15E4", "6C10"),                     // 9 cadena: señal del cigüeñal (u8, u8)
        new Job(0x12, "2C1003E00BF0", "6C10"),                     // 10 turbo: presión de escape antes de turbina, posición real del actuador
        new Job(0x12, "2C1001F90BF9", "6C10"),                     // 11 turbo: desviación del regulador de presión, posición pedida
        new Job(0x12, "2C1001FB0BFB", "6C10"),                     // 12 turbo: caso de desconexión (u8), estado de la monitorización (u16)
        new Job(0x12, "2C10043C041B", "6C10"),                     // 13 DPF: presión diferencial, temperatura antes del DPF
        new Job(0x12, "2C1003E903EB", "6C10"),                     // 14 DPF: masa de ceniza (u16), distancia desde la última regeneración (u32, m)
        new Job(0x12, "2C1003EE03F3", "6C10"),                     // 15 DPF: bloqueo de regeneración (u8), intervalo medio (u16, km)
        new Job(0x12, "2C10040403EC", "6C10"),                     // 16 DPF: petición de regeneración (u8), interrupción (u16)
        new Job(0x12, "2C1005AA", "6C10"),                         // 17 DPF: modo de operación (u32; el bit 1 = regenerando, según STATUS_REGENERATION_CSF)
        new Job(0x12, "2C1003EE", "6C10"),                         // 18 DPF: bloqueo de regeneración, pedido solo
        new Job(0x12, "2C1003F3", "6C10"),                         // 19 DPF: intervalo medio, pedido solo
        new Job(0x12, "2C101881", "6C10"),                         // 20 régimen del motor (u16 × 0,5 rpm)
        new Job(0x12, "2C10000D0884", "6C10"),                     // 21 velocidad: la del PID 0D (u8 km/h) y la de la vigilancia (u16 × 0,01 km/h); la 0x0B40 da 0

        new Job(0x29, "2101", "6101"),                             // 22 DSC: velocidad de ruedas (solo log, para localizar los campos)
        new Job(0x18, "22DA37", "62DA37"),                         // 23 EGS: contadores D/S/M (solo log, diagnóstico de S1)
        new Job(0x12, "2C1005DC", "6C10"),                         // 24 kilometraje (u16 × 8 km)
    };
    /** Reserva si la velocidad KWP no vale: PID 0D por OBD2 normal al DDE (7E0 → 7E8), sin dirección extendida. */
    static final Job OBD_SPEED = new Job(-1, "010D", "410D");
    static final int FIRST_PANEL = 8;                              // los jobs desde aquí solo se piden con su panel abierto
    static final int[] GROUP = {0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 2, 2, 2, 3, 3, 3, 3, 0, 3, 3, 0, 0, 0, 0, 0};   // 0 siempre, 1 cadena, 2 turbo, 3 DPF (el job 17, modo de operación, va siempre: avisa de la regeneración)
    /** Ciclo por tramos: DDE (régimen, velocidad, régimen, un job lento) y caja (marcha y un job de cola). Así la marcha y la velocidad
     *  se leen en cada tramo (≈ 0,7 s) con solo dos cambios de ECU; lo lento (temperaturas, paneles) va rotando en el hueco. */
    static final int[] SLOW = {0, 1, 0, 2, 17, 3, 0, 24, 8, 0, 9, 10, 0, 11, 12, 17, 13, 14, 0, 15, 16, 0, 17, 18, 0, 19};
    static final int[] TAIL = {5, 7, 6, 7, 5, 7, 22};                // tras la marcha: modo M/S, DSC (volante y G), aceite de la caja
    static final int[] ORDER = order();
    static int[] order() {
        int[] o = new int[SLOW.length * 6]; int n = 0;
        for (int i = 0; i < SLOW.length; i++) { o[n++] = 20; o[n++] = 21; o[n++] = 20; o[n++] = SLOW[i]; o[n++] = 4; o[n++] = TAIL[i % TAIL.length]; }
        return o;
    }
    public volatile boolean chain, turbo, dpf, all;   // all: grabación de sensores (pide todos los paneles)
    boolean wanted(int j) { int g = GROUP[j]; return g == 0 || all || (g == 1 && chain) || (g == 2 && turbo) || (g == 3 && dpf); }

    public interface Out { void temp(int c); }

    final Out out; final Handler h = new Handler(Looper.getMainLooper());
    BluetoothGatt gatt; BluetoothGattCharacteristic tx; Context ctx; boolean stopped;
    final StringBuilder buf = new StringBuilder(); int step = 0; boolean scanning;
    /** Último dato crudo (hex) de cada PID del modo 01, p. ej. "0C" -> "0C36". */
    public final java.util.concurrent.ConcurrentHashMap<String, String> data = new java.util.concurrent.ConcurrentHashMap<>();
    final java.util.ArrayList<String> pids = new java.util.ArrayList<>();           // PIDs de datos soportados
    final java.util.ArrayDeque<String> disc = new java.util.ArrayDeque<>();         // bloques por descubrir (0120, 0140…)
    String cur = ""; int rr = 0;
    /** Lecturas KWP ya convertidas: clave del dash -> {valor, instante}. */
    final java.util.concurrent.ConcurrentHashMap<String, double[]> ecu = new java.util.concurrent.ConcurrentHashMap<>();
    final java.util.ArrayDeque<String> pend = new java.util.ArrayDeque<>();         // comandos AT y petición por enviar
    static volatile int gps = -1;   // km/h del GPS de la radio, -1 sin fijación
    String[] diag = new String[2]; int miss, okLog, lastShown = -2; boolean kwp = true; int kEcu, kp, kOk, kFail; Job kjob;
    boolean obdSpeed; int spBad;    // velocidad por el PID 0D en vez de KWP; lecturas KWP malas seguidas

    public ObdCoolant(Out out) { this.out = out; }

    /** Pares JS "oilT":92.3,… de lo leído por KWP; lo que lleva más de 15 s sin actualizarse va como null. */
    public String ecuJson() {
        StringBuilder b = new StringBuilder(); long now = System.currentTimeMillis();
        for (java.util.Map.Entry<String, double[]> e : ecu.entrySet()) {
            if (b.length() > 0) b.append(',');
            b.append(e.getKey()).append(':');
            if (now - (long) e.getValue()[1] > 15000) b.append("null"); else b.append(String.format(java.util.Locale.US, "%.3f", e.getValue()[0]));
        }
        return b.toString();
    }

    public void scanAndRun(Context c) {
        ctx = c; stopped = false;
        if (scanning || gatt != null) return;          // ya hay un escaneo o una conexión en curso
        BluetoothAdapter ad = BluetoothAdapter.getDefaultAdapter();
        if (ad == null || !ad.isEnabled()) { retry(10000); return; }
        final BluetoothLeScanner sc = ad.getBluetoothLeScanner();
        if (sc == null) { retry(10000); return; }
        scanning = true;
        final ScanCallback cb = new ScanCallback() {
            @Override public void onScanResult(int t, ScanResult r) {
                String n = r.getScanRecord() != null ? r.getScanRecord().getDeviceName() : null;
                boolean u = r.getScanRecord() != null && r.getScanRecord().getServiceUuids() != null
                    && r.getScanRecord().getServiceUuids().toString().toLowerCase().contains("18f0");
                if (scanning && (u || (n != null && n.toLowerCase().contains("vlinker")))) {
                    scanning = false; sc.stopScan(this);
                    Log.i(TAG, "adaptador BLE " + r.getDevice().getAddress());
                    step = 0; buf.setLength(0); pids.clear(); disc.clear(); rr = 0;
                    kwp = true; kEcu = 0; kp = 0; kOk = 0; kFail = 0; kjob = null; pend.clear(); obdSpeed = false; spBad = 0;
                    gatt = r.getDevice().connectGatt(ctx, false, ObdCoolant.this, BluetoothDevice.TRANSPORT_LE);
                }
            }
        };
        sc.startScan(cb);
        h.postDelayed(() -> { if (scanning) { scanning = false; sc.stopScan(cb); retry(5000); } }, 15000);
    }

    void retry(long ms) { if (!stopped) h.postDelayed(() -> scanAndRun(ctx), ms); }

    public void stop() { stopped = true; scanning = false; h.removeCallbacksAndMessages(null); if (gatt != null) { gatt.close(); gatt = null; } }

    @Override public void onConnectionStateChange(BluetoothGatt g, int status, int state) {
        if (state == BluetoothProfile.STATE_CONNECTED) g.discoverServices();
        else { g.close(); gatt = null; out.temp(Integer.MIN_VALUE); retry(3000); }
    }

    @Override public void onServicesDiscovered(BluetoothGatt g, int status) {
        BluetoothGattService s = g.getService(SVC);
        if (s == null) { g.disconnect(); return; }
        BluetoothGattCharacteristic rx = s.getCharacteristic(RX);
        tx = s.getCharacteristic(TX);
        if (rx == null || tx == null) { g.disconnect(); return; }
        tx.setWriteType(BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE);
        g.setCharacteristicNotification(rx, true);
        BluetoothGattDescriptor cc = rx.getDescriptor(CCCD);
        cc.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
        g.writeDescriptor(cc);
    }

    @Override public void onDescriptorWrite(BluetoothGatt g, BluetoothGattDescriptor d, int status) { send(INIT[0]); }

    void send(String cmd) {
        if (gatt == null || tx == null) return;
        buf.setLength(0); cur = cmd;
        tx.setValue((cmd + "\r").getBytes());
        gatt.writeCharacteristic(tx);
    }

    /** 01x0 (00,20,40…): añade los PIDs soportados y encola el siguiente bloque si procede. */
    void learn(String cmd, String h) {
        int i = h.indexOf("41" + cmd.substring(2));
        if (i < 0 || h.length() < i + 12) return;
        int base = Integer.parseInt(cmd.substring(2), 16);
        long m = Long.parseLong(h.substring(i + 4, i + 12), 16);
        for (int b = 0; b < 32; b++) if ((m & (1L << (31 - b))) != 0) {
            int pid = base + b + 1;
            String id = String.format("%02X", pid);
            if (pid % 0x20 == 0) { if (!disc.contains("01" + id) && !data.containsKey(id)) disc.add("01" + id); }
            else if (!pids.contains(id)) pids.add(id);
        }
    }

    @Override public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c) {
        buf.append(new String(c.getValue()));
        if (buf.indexOf(">") < 0) return;
        final String raw = buf.toString();
        String h = raw.replace("\r", " ").replace(">", "").replace(" ", "");
        final String[] ini = kwp ? INIT_KWP : INIT;
        if (step < ini.length) {                       // configuración del adaptador; en OBD2 la última (0100) trae la 1.ª máscara
            if (!kwp && ini[step].equals("0100")) { learn("0100", h); data.put("00", "x"); }
            step++;
            if (step < ini.length) { send(ini[step]); return; }
            if (kwp) { kNext(); return; }
        } else if (kwp) {
            kResp(raw); kNext(); return;
        } else if (cur.matches("01[0-9A-F]{2}")) {
            String id = cur.substring(2), tag = "41" + id;
            int i = h.indexOf(tag);
            if (Integer.parseInt(id, 16) % 0x20 == 0) learn(cur, h);
            else if (i >= 0 && h.length() > i + 4) data.put(id, h.substring(i + 4));
            if (id.equals("05") && i >= 0 && h.length() >= i + 6)
                try { out.temp(Integer.parseInt(h.substring(i + 4, i + 6), 16) - 40); } catch (Throwable ignored) {}
        }
        h2();
    }

    /** Siguiente comando KWP: si cambia la ECU, antes van ATCEA/ATCRA (y la cabecera si se viene del PID 0D); después la petición. */
    void kNext() {
        if (pend.isEmpty()) {
            int j;
            do j = ORDER[kp++ % ORDER.length]; while (!wanted(j));
            kjob = j == 21 && obdSpeed ? OBD_SPEED : JOBS[j];
            if (kjob.ecu != kEcu) {
                if (kjob.ecu < 0) { pend.add("ATCEA"); pend.add("ATSH7E0"); pend.add("ATCRA7E8"); }
                else {
                    if (kEcu < 0) pend.add("ATSH6F1");
                    String e = String.format("%02X", kjob.ecu);
                    pend.add("ATCEA" + e); pend.add("ATCRA6" + e);
                }
                kEcu = kjob.ecu;
            }
            pend.add(kjob.req);
        }
        final String next = pend.poll();
        h.postDelayed(() -> send(next), 10);
    }

    /** Hex de la respuesta sin espacios; las tramas múltiples ("0:…", "1:…") se unen y se descarta la línea de longitud. */
    static String joinFrames(String raw) {
        StringBuilder b = new StringBuilder();
        for (String l : raw.split("[\r\n]+")) {
            l = l.replace(" ", "").replace(">", "");
            if (l.length() > 1 && l.charAt(1) == ':') b.append(l.substring(2));
            else if (l.length() > 3 && l.matches("[0-9A-Fa-f]+")) b.append(l);
        }
        return b.toString().toUpperCase();
    }

    /** u16 big-endian en el byte o del payload (hex), -1 si falta o es 0xFFFF (no válido). */
    static int u16(String p, int o) {
        if (p.length() < 2 * o + 4) return -1;
        int v = Integer.parseInt(p.substring(2 * o, 2 * o + 4), 16);
        return v == 0xFFFF ? -1 : v;
    }

    /** u8 en el byte o del payload (hex), -1 si falta. */
    static int u8(String p, int o) {
        return p.length() < 2 * o + 2 ? -1 : Integer.parseInt(p.substring(2 * o, 2 * o + 2), 16);
    }

    /** u32 big-endian en el byte o, -1 si falta o es 0xFFFFFFFF. */
    static long u32(String p, int o) {
        if (p.length() < 2 * o + 8) return -1;
        long v = Long.parseLong(p.substring(2 * o, 2 * o + 8), 16);
        return v == 0xFFFFFFFFL ? -1 : v;
    }

    /** i16 little-endian en el byte o (DSC). */
    static int s16le(String p, int o) {
        if (p.length() < 2 * o + 4) return Integer.MIN_VALUE;
        return (short) (Integer.parseInt(p.substring(2 * o + 2, 2 * o + 4) + p.substring(2 * o, 2 * o + 2), 16));
    }

    /** km/h de la respuesta del job 21: la mayor de las dos lecturas válidas, -1 si no hay ninguna. */
    static double kwpSpeed(String p) {
        int a = u8(p, 0), b = u16(p, 1);
        return Math.max(a == 0xFF ? -1 : a, b < 0 ? -1 : b * 0.01);
    }

    /** Marca la velocidad KWP como mala (sin respuesta, o 0 con el GPS en marcha); a la 3.ª/5.ª seguida, pasa al PID 0D. */
    void speedBad(boolean bad, int max, String why) {
        spBad = bad ? spBad + 1 : 0;
        if (spBad >= max && !obdSpeed) { obdSpeed = true; Log.w(TAG, "velocidad KWP " + why + ": paso al PID 0D"); }
    }

    void put(String k, double v) { ecu.put(k, new double[]{v, System.currentTimeMillis()}); }
    void put(String k, int raw, double mul, double add) { if (raw >= 0) put(k, raw * mul + add); }

    /** Respuesta del último job: la busca por prefijo y la convierte a unidades; sin éxito en 12 intentos seguidos, vuelve al OBD2. */
    void kResp(String raw) {
        if (kjob == null || !cur.equals(kjob.req)) return;          // era la respuesta de un comando AT
        String j = joinFrames(raw);
        int i = j.indexOf(kjob.tag);
        if (i < 0) {
            int ji = java.util.Arrays.asList(JOBS).indexOf(kjob);
            if (ji >= 0 && (miss & (1 << ji)) == 0) { miss |= 1 << ji; Log.w(TAG, "KWP job " + ji + " " + kjob.req + " -> [" + j + "] raw=" + raw.replace("\r", "|").replace("\n", "|")); }
            if (ji < 0 && (miss & (1 << 30)) == 0) { miss |= 1 << 30; Log.w(TAG, "PID 0D -> [" + j + "]"); }
            if (ji == 21) speedBad(true, 3, "sin respuesta");
            if (++kFail >= 12 && kOk == 0) {
                Log.w(TAG, "KWP sin respuesta (" + j + "); vuelvo al OBD2");
                kwp = false; step = 0; pend.clear(); send(INIT[0]);
            }
            return;
        }
        kFail = 0; kOk++;
        String p = j.substring(i + kjob.tag.length());
        if (kjob == OBD_SPEED) { put("speedK", u8(p, 0), 1, 0); return; }
        int jk = java.util.Arrays.asList(JOBS).indexOf(kjob);
        if (jk >= 13 && (okLog & (1 << jk)) == 0) { okLog |= 1 << jk; Log.w(TAG, "KWP job " + jk + " " + kjob.req + " OK p=" + p); }
        try {
            switch (java.util.Arrays.asList(JOBS).indexOf(kjob)) {
                case 0: put("boost", u16(p, 0), 0.091554, 0); put("boostTgt", u16(p, 2), 0.091554, 0); break;
                case 1: { put("oilT", u16(p, 0), 0.01, -100);
                    int c = u16(p, 2); put("coolant", c, 0.01, -100); if (c >= 0) out.temp((int) Math.round(c * 0.01 - 100)); break; }
                case 2: put("charge", u16(p, 0), 0.01, -100); put("tankL", u16(p, 2), 0.001907, 0); break;
                case 3: put("soot", u16(p, 0), 0.015259, 0); put("regen", u16(p, 2), 1, 0); break;
                case 4: { int g = u16(p, 0); put("gear", g >= 1 && g <= 8 ? g : 0); break; }     // 0 N, 0x0A R → sin número
                case 5: { int s = u16(p, 0); if (s != lastShown) { lastShown = s; Log.w(TAG, "EGS 22DA20 shown=" + s + " p=" + p); } put("shown", s >= 5 && s <= 12 ? s - 4 : 0); break; }   // 0 = D; >0 = modo M/S (marcha mostrada)
                case 6: { int t = u16(p, 0); if (t >= 0) put("gbT", t - 48); break; }
                case 8: put("camOfs", u16(p, 0), 0.003052, -100); put("camSt", u8(p, 2), 1, 0); break;
                case 9: put("crkSt", u8(p, 0), 1, 0); put("crkSt2", u8(p, 1), 1, 0); break;
                case 10: put("exhP", u16(p, 0), 0.038148, 500); put("tcAct", u16(p, 2), 0.001526, 0); break;
                case 11: put("govDvt", u16(p, 0), 0.999985, -32767); put("tcDes", u16(p, 2), 0.01, 0); break;
                case 12: put("tcCut", u8(p, 0), 1, 0); put("tcMon", u16(p, 1), 1, 0); break;
                case 13: put("dpfDp", u16(p, 0), 0.045777, -1000); put("exhT", u16(p, 2), 0.031281, -50); break;
                case 14: put("ash", u16(p, 0), 0.015259, 0); { long m = u32(p, 2); if (m >= 0) put("sinceKm", m / 1000.0); } break;
                case 15: put("rgnLock", u8(p, 0), 1, 0); put("rgnAvg", u16(p, 1), 1, 0); break;
                case 16: put("rgnReq", u8(p, 0), 1, 0); put("rgnInt", u16(p, 1), 1, 0); break;
                case 20: put("rpm", u16(p, 0), 0.5, 0); break;
                case 22: if (!p.equals(diag[0])) { diag[0] = p; Log.w(TAG, "DSC 2101 p=" + p + " gps=" + gps); } break;
                case 21: { if (!p.equals(diag[1])) { diag[1] = p; Log.w(TAG, "KWP 000D/0884 p=" + p + " gps=" + gps); }
                    double v = kwpSpeed(p); if (v >= 0) put("speedK", v);
                    speedBad(v < 2 && gps >= 20, 5, "a 0 con GPS " + gps); break; }
                case 24: put("odoK", u16(p, 0), 8, 0); break;
                case 18: put("rgnLock", u8(p, 0), 1, 0); break;
                case 19: put("rgnAvg", u16(p, 0), 1, 0); break;
                case 17: { long m = u32(p, 0); if (m >= 0) put("rgnRun", (m & 2) != 0 ? 1 : 0); break; }
                case 7: {
                    int st = s16le(p, 0), la = s16le(p, 6), lo = s16le(p, 19);
                    if (st != Integer.MIN_VALUE) put("steer", st * 0.1);
                    if (la != Integer.MIN_VALUE) put("latG", la * 0.02713 / 9.81);
                    if (lo != Integer.MIN_VALUE) put("lonG", lo * 0.02713 / 9.81);
                    break;
                }
            }
        } catch (NumberFormatException e) { Log.w(TAG, "KWP respuesta ilegible: " + j); }
    }

    /** Siguiente petición: primero los bloques por descubrir, luego los PIDs en bucle (el 05 también va en medio). */
    void h2() {
        final String next;
        if (!disc.isEmpty()) next = disc.poll();
        else if (pids.isEmpty()) next = "0100";
        else { next = "01" + pids.get(rr % pids.size()); rr++; }
        h.postDelayed(() -> send(next), 20);
    }
}
