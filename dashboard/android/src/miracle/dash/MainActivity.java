package miracle.dash;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.util.Log;
import android.view.View;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.view.WindowManager;

/** Dashboard: WebView con el prototipo + datos de CarInfoService (CAN del 176) + refrigerante por OBD2 BLE. Solo lectura. */
public class MainActivity extends Activity {
    static final String TAG = "MIRACLE_DASH";
    static final String DESC = "com.ts.can.carinfo.ICarInfoService";
    static final int T_BASE_INFO = 6;       // requestCarBaseInfo
    // posiciones de requestCarBaseInfo() (verificadas en el coche el 2026-11-01)
    static final int SPEED = 2, RPM = 3, ENDUR = 13, DIST = 14, SYYL = 30, LEFT = 17, RIGHT = 18,
        HIGH = 20, HAND = 23, STALLS = 24, OUTTEMP = 67;

    WebView web;
    IBinder svc;
    volatile boolean running = true;
    volatile boolean wantData;                      // el menú Datos está abierto: solo entonces se envían raw y obd
    volatile int engTemp = Integer.MIN_VALUE;      // °C del refrigerante (OBD2 BLE); sin dato = MIN_VALUE
    ObdCoolant obd;
    final Handler ui = new Handler(Looper.getMainLooper());

    final ServiceConnection conn = new ServiceConnection() {
        public void onServiceConnected(ComponentName n, IBinder b) { svc = b; Log.i(TAG, "CarInfoService conectado"); }
        public void onServiceDisconnected(ComponentName n) { svc = null; }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        web = new WebView(this);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setAllowFileAccess(true);
        web.setBackgroundColor(0xFF000000);
        web.addJavascriptInterface(new Object() {
            @JavascriptInterface public int v() { return 1; }
            /** Apps lanzables [{l:etiqueta,p:paquete}], ordenadas por nombre, sin la propia. */
            @JavascriptInterface public String apps() {
                android.content.pm.PackageManager pm = getPackageManager();
                java.util.List<android.content.pm.ResolveInfo> l = pm.queryIntentActivities(
                    new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
                java.util.TreeMap<String, String> m = new java.util.TreeMap<>(String.CASE_INSENSITIVE_ORDER);
                for (android.content.pm.ResolveInfo r : l)
                    if (!r.activityInfo.packageName.equals(getPackageName()))
                        m.put(r.loadLabel(pm).toString() + "\u0000" + r.activityInfo.packageName, r.activityInfo.packageName);
                StringBuilder sb = new StringBuilder("[");
                for (java.util.Map.Entry<String, String> e : m.entrySet()) {
                    if (sb.length() > 1) sb.append(',');
                    sb.append("{\"l\":\"").append(e.getKey().split("\u0000")[0].replace("\\", "\\\\").replace("\"", "\\\"")).append("\",\"p\":\"").append(e.getValue()).append("\"}");
                }
                return sb.append(']').toString();
            }
            /** Icono de la app en PNG (96x96) en base64; "" si no hay. */
            @JavascriptInterface public String icon(String pkg) {
                try {
                    android.graphics.drawable.Drawable d = getPackageManager().getApplicationIcon(pkg);
                    android.graphics.Bitmap bm = android.graphics.Bitmap.createBitmap(96, 96, android.graphics.Bitmap.Config.ARGB_8888);
                    android.graphics.Canvas c = new android.graphics.Canvas(bm);
                    d.setBounds(0, 0, 96, 96); d.draw(c);
                    java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
                    bm.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, o);
                    return android.util.Base64.encodeToString(o.toByteArray(), android.util.Base64.NO_WRAP);
                } catch (Throwable t) { return ""; }
            }
            /** Control del reproductor activo: "toggle", "next", "prev". */
            @JavascriptInterface public void media(String cmd) {
                android.media.session.MediaController c = mediaCtl();
                if (c == null) return;
                android.media.session.MediaController.TransportControls t = c.getTransportControls();
                if (cmd.equals("next")) t.skipToNext();
                else if (cmd.equals("prev")) t.skipToPrevious();
                else if (c.getPlaybackState() != null && c.getPlaybackState().getState() == android.media.session.PlaybackState.STATE_PLAYING) t.pause();
                else t.play();
            }
            /** El menú Datos pide (true) o deja de pedir (false) los 82 valores CAN y los PIDs OBD2. */
            @JavascriptInterface public void wantData(boolean w) { wantData = w; }
            /** El panel de la cadena de distribución pide sus lecturas del DDE (solo entonces se leen). */
            @JavascriptInterface public void wantChain(boolean w) { if (obd != null) obd.chain = w; }
            @JavascriptInterface public void wantTurbo(boolean w) { if (obd != null) obd.turbo = w; }
            @JavascriptInterface public void wantDpf(boolean w) { if (obd != null) obd.dpf = w; }
            @JavascriptInterface public void wantAll(boolean w) { if (obd != null) obd.all = w; }
            /** Grabación: abre el CSV (se guarda en la radio línea a línea, por si se corta la corriente). */
            @JavascriptInterface public boolean recOpen(String name, String head) {
                try {
                    recClose();
                    java.io.File d = recDir(); d.mkdirs();
                    recFile = new java.io.File(d, name.replaceAll("[^A-Za-z0-9_.-]", "_"));
                    recOut = new java.io.FileWriter(recFile, false);
                    recOut.write(head + "\n"); recOut.flush();
                    return true;
                } catch (Throwable t) { Log.e(TAG, "recOpen", t); return false; }
            }
            @JavascriptInterface public void recLine(String l) {
                try { if (recOut != null) { recOut.write(l + "\n"); recOut.flush(); } } catch (Throwable t) { Log.e(TAG, "recLine", t); }
            }
            @JavascriptInterface public void recClose() {
                try { if (recOut != null) recOut.close(); } catch (Throwable ignored) {}
                recOut = null;
            }
            /** Envía el CSV por HTTP POST al destino de grabaciones/destino.txt (línea 1: URL, línea 2: token opcional). Avisa con dash.recResult. */
            @JavascriptInterface public void recSend(String name) { final java.io.File f = recFile; new Thread(() -> sendRec(f), "rec-send").start(); }
            @JavascriptInterface public void launch(String pkg) {
                Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
                if (i != null) { i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(i); }
            }
        }, "Android");
        if (android.os.Build.VERSION.SDK_INT >= 23 && checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION)
                != android.content.pm.PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{android.Manifest.permission.ACCESS_FINE_LOCATION}, 1);   // el escaneo BLE lo exige
        web.loadUrl("file:///android_asset/index.html");
        setContentView(web);
        hideBars();

        bindService(new Intent("com.ts.can.carinfo.CarInfoService")
            .setComponent(new ComponentName("com.ts.MainUI", "com.ts.can.carinfo.CarInfoService")), conn, Context.BIND_AUTO_CREATE);

        try {
            android.location.LocationManager lm = (android.location.LocationManager) getSystemService(Context.LOCATION_SERVICE);
            lm.requestLocationUpdates(android.location.LocationManager.GPS_PROVIDER, 1000, 0, new android.location.LocationListener() {
                public void onLocationChanged(android.location.Location l) {
                    locLat = l.getLatitude(); locLon = l.getLongitude(); locT = l.getTime(); locAt = System.currentTimeMillis();
                    if (l.hasSpeed()) { gpsKmh = Math.round(l.getSpeed() * 3.6f); gpsT = System.currentTimeMillis(); ObdCoolant.gps = gpsKmh; }
                }
                public void onStatusChanged(String p, int s, Bundle e) {}
                public void onProviderEnabled(String p) {}
                public void onProviderDisabled(String p) {}
            });
        } catch (Exception e) { Log.w(TAG, "GPS no disponible: " + e); }   // sin permiso concedido aún

        obd = new ObdCoolant(t -> engTemp = t);
        obd.scanAndRun(this);

        new Thread(this::poll, "poll-can").start();
        new Thread(this::pollMedia, "poll-media").start();
    }

    java.io.File recFile; java.io.Writer recOut;
    java.io.File recDir() { java.io.File e = getExternalFilesDir(null); return new java.io.File(e != null ? e : getFilesDir(), "grabaciones"); }

    void recResult(boolean ok, String msg) {
        final String js = "dash.recResult(" + ok + "," + NavListener.q(msg) + ")";
        ui.post(() -> web.evaluateJavascript(js, null));
    }

    void sendRec(java.io.File f) {
        java.net.HttpURLConnection c = null;
        try {
            if (f == null || !f.exists()) { recResult(false, "No hay grabación."); return; }
            java.io.File cfg = new java.io.File(recDir(), "destino.txt");
            if (!cfg.exists()) { recResult(false, "Falta " + cfg.getPath() + " (URL en la 1ª línea, token en la 2ª)."); return; }
            java.util.List<String> cl = java.nio.file.Files.readAllLines(cfg.toPath());
            if (cl.isEmpty() || cl.get(0).trim().isEmpty()) { recResult(false, "destino.txt vacío."); return; }
            c = (java.net.HttpURLConnection) new java.net.URL(cl.get(0).trim()).openConnection();
            c.setConnectTimeout(8000); c.setReadTimeout(20000); c.setRequestMethod("POST"); c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "text/csv"); c.setRequestProperty("X-Filename", f.getName());
            if (cl.size() > 1 && !cl.get(1).trim().isEmpty()) c.setRequestProperty("Authorization", "Bearer " + cl.get(1).trim());
            c.setFixedLengthStreamingMode(f.length());
            try (java.io.InputStream in = new java.io.FileInputStream(f); java.io.OutputStream o = c.getOutputStream()) {
                byte[] b = new byte[8192]; int n; while ((n = in.read(b)) > 0) o.write(b, 0, n);
            }
            int code = c.getResponseCode();
            if (code >= 200 && code < 300) recResult(true, f.getName() + " (" + f.length() / 1024 + " kB)");
            else recResult(false, "El servidor respondió " + code + ".");
        } catch (Throwable t) { Log.e(TAG, "sendRec", t); recResult(false, "Sin conexión con la caja (" + t.getClass().getSimpleName() + ")."); }
        finally { if (c != null) c.disconnect(); }
    }

    /** Reproductor en marcha, o el primero activo (necesita acceso a notificaciones); null sin permiso o sin sesión. */
    android.media.session.MediaController mediaCtl() {
        try {
            java.util.List<android.media.session.MediaController> l = ((android.media.session.MediaSessionManager)
                getSystemService(Context.MEDIA_SESSION_SERVICE)).getActiveSessions(new ComponentName(this, NavListener.class));
            for (android.media.session.MediaController c : l)
                if (c.getPlaybackState() != null && c.getPlaybackState().getState() == android.media.session.PlaybackState.STATE_PLAYING) return c;
            return l.isEmpty() ? null : l.get(0);
        } catch (Throwable t) { return null; }
    }

    /** ¿Tiene miracle.dash acceso a notificaciones? (sin él no hay navegación ni música). */
    boolean notifOk() {
        try { return ((android.app.NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE)).isNotificationListenerAccessGranted(new ComponentName(this, NavListener.class)); }
        catch (Throwable t) { return false; }
    }

    String artKey = "", artB64 = "";

    String mediaJson() {
        android.media.session.MediaController c = mediaCtl();
        android.media.MediaMetadata m = c == null ? null : c.getMetadata();
        if (m == null) return "null";
        String t = NavListener.str(m.getText(android.media.MediaMetadata.METADATA_KEY_TITLE)),
               a = NavListener.str(m.getText(android.media.MediaMetadata.METADATA_KEY_ARTIST));
        if (!(t + "|" + a).equals(artKey)) {
            artKey = t + "|" + a; artB64 = "";
            android.graphics.Bitmap b = m.getBitmap(android.media.MediaMetadata.METADATA_KEY_ALBUM_ART);
            if (b == null) b = m.getBitmap(android.media.MediaMetadata.METADATA_KEY_ART);
            if (b != null) {
                java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
                android.graphics.Bitmap.createScaledBitmap(b, 120, 120, true).compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, o);
                artB64 = android.util.Base64.encodeToString(o.toByteArray(), android.util.Base64.NO_WRAP);
            }
        }
        boolean play = c.getPlaybackState() != null && c.getPlaybackState().getState() == android.media.session.PlaybackState.STATE_PLAYING;
        return "{\"t\":" + NavListener.q(t) + ",\"a\":" + NavListener.q(a) + ",\"p\":" + play + ",\"i\":\"" + artB64 + "\"}";
    }

    /** Cada segundo envía navegación y música al WebView, solo si cambian. */
    void pollMedia() {
        String lastNav = "", lastMedia = "", lastPerm = "";
        while (running) {
            try {
                String n = NavListener.nav, m = mediaJson();
                if (!n.equals(lastNav)) { lastNav = n; final String js = "dash.setNav(" + n + ")"; ui.post(() -> web.evaluateJavascript(js, null)); }
                if (!m.equals(lastMedia)) { lastMedia = m; final String js = "dash.setMedia(" + m + ")"; ui.post(() -> web.evaluateJavascript(js, null)); }
                String pm = String.valueOf(notifOk());
                if (!pm.equals(lastPerm)) { lastPerm = pm; final String js = "dash.set({notifOk:" + pm + "})"; ui.post(() -> web.evaluateJavascript(js, null)); }
            } catch (Throwable t) { Log.e(TAG, "media", t); }
            try { Thread.sleep(1000); } catch (InterruptedException e) { return; }
        }
    }

    void hideBars() {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    @Override public void onWindowFocusChanged(boolean f) { super.onWindowFocusChanged(f); if (f) hideBars(); }

    /** Datos OBD2 crudos como pares JS "05":"75",… (solo hex; sin datos = vacío). */
    String obdJson() {
        StringBuilder b = new StringBuilder();
        if (obd != null) for (java.util.Map.Entry<String, String> e : obd.data.entrySet()) {
            if (e.getKey().equals("00")) continue;
            if (b.length() > 0) b.append(',');
            b.append('"').append(e.getKey()).append("\":\"").append(e.getValue().replaceAll("[^0-9A-Fa-f]", "")).append('"');
        }
        return b.toString();
    }

    static String gear(int v, String prev) {
        switch (v) { case 0: return "P"; case 1: return "R"; case 2: return "N"; case 4: return "D"; default: return prev; }
    }

    volatile int gpsKmh = -1; volatile long gpsT;
    volatile double locLat, locLon; volatile long locT, locAt;   // último fix: posición y hora GPS (UTC)
    String lastRaw = ""; long lastRawLog;

    void poll() {
        String g = "P";
        while (running) {
            try {
                if (svc != null) {
                    Parcel d = Parcel.obtain(), r = Parcel.obtain();
                    int[] a;
                    try {
                        d.writeInterfaceToken(DESC);
                        svc.transact(T_BASE_INFO, d, r, 0);
                        r.readException();
                        a = r.createIntArray();
                    } finally { d.recycle(); r.recycle(); }
                    if (a != null && a.length > OUTTEMP) {
                        g = gear(a[STALLS], g);
                        String rs = java.util.Arrays.toString(a);
                        if (!rs.equals(lastRaw) && System.currentTimeMillis() - lastRawLog > 250) { lastRaw = rs; lastRawLog = System.currentTimeMillis(); Log.i(TAG, "RAW " + rs); }   // para tools/can_watch.py
                        StringBuilder js = new StringBuilder("dash.set({");
                        js.append("speed:").append(a[SPEED]).append(",rpm:").append(a[RPM])
                          .append(",fuel:").append(a[SYYL]).append(",range:").append(a[ENDUR]).append(",odo:").append(a[DIST])
                          .append(",gearSel:'").append(g).append("'")
                          .append(",gps:").append(System.currentTimeMillis() - gpsT < 3000 ? gpsKmh : -1)
                          .append(System.currentTimeMillis() - locAt < 60000 && locAt != 0
                              ? String.format(java.util.Locale.US, ",loc:{lat:%.4f,lon:%.4f,t:%d}", locLat, locLon, locT + (System.currentTimeMillis() - locAt)) : "")
                          .append(",outTemp:").append(a[OUTTEMP] * 5 - 400)        // v*0,5-40 °C, en décimas
                          .append(",engTemp:").append(engTemp == Integer.MIN_VALUE ? "null" : String.valueOf(engTemp))
                          .append(obd != null ? ",ecu:{" + obd.ecuJson() + "}" : "")
                          .append(wantData ? ",raw:" + java.util.Arrays.toString(a) + ",obd:{" + obdJson() + "}" : "")
                          .append(",lights:{left:").append(a[LEFT] != 0).append(",right:").append(a[RIGHT] != 0)
                          .append(",high:").append(a[HIGH] != 0).append(",hand:").append(a[HAND] != 0).append("}})");
                        final String s = js.toString();
                        ui.post(() -> web.evaluateJavascript(s, null));
                    }
                }
            } catch (Throwable t) { Log.e(TAG, "poll", t); }
            try { Thread.sleep(100); } catch (InterruptedException e) { return; }
        }
    }

    @Override protected void onDestroy() {
        running = false;
        if (obd != null) obd.stop();
        try { unbindService(conn); } catch (Throwable ignored) {}
        super.onDestroy();
    }
}
