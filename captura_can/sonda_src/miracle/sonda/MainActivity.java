package miracle.sonda;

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
import android.widget.TextView;
import java.util.Arrays;

/** Solo lectura: llama a requestCarBaseInfo() (transacción 6) de ICarInfoService cada segundo. */
public class MainActivity extends Activity {
    static final String DESC = "com.ts.can.carinfo.ICarInfoService";
    static final int T_BASE_INFO = 6;
    // posición -> campo (de requestCarBaseInfo, análisis estático de MainUI.apk)
    static final int[] POS = {2, 3, 4, 68, 67, 24, 30, 13, 14, 15, 17, 18, 20, 23, 0};
    static final String[] NOM = {"Speed", "Rpm", "WaterTemp", "OilTemp", "OutTemp", "Stalls", "Syyl",
        "EndurOil", "Distance", "BatV", "TurnLeft", "TurnRight", "HighBeam", "HandBrake", "Avalid"};

    ObdBle obd;
    TextView tv;
    IBinder svc;
    final Handler h = new Handler(Looper.getMainLooper());

    final ServiceConnection conn = new ServiceConnection() {
        public void onServiceConnected(ComponentName n, IBinder b) { svc = b; Log.i("MIRACLE", "conectado " + n); }
        public void onServiceDisconnected(ComponentName n) { svc = null; Log.i("MIRACLE", "desconectado"); }
    };

    final Runnable tick = new Runnable() {
        public void run() {
            if (svc != null) {
                Parcel d = Parcel.obtain(), r = Parcel.obtain();
                try {
                    d.writeInterfaceToken(DESC);
                    svc.transact(T_BASE_INFO, d, r, 0);
                    r.readException();
                    int[] a = r.createIntArray();
                    StringBuilder s = new StringBuilder("len=" + (a == null ? -1 : a.length) + "\n");
                    if (a != null) {
                        for (int i = 0; i < POS.length; i++)
                            s.append(NOM[i]).append(" [").append(POS[i]).append("] = ")
                             .append(POS[i] < a.length ? a[POS[i]] : "?").append('\n');
                        Log.i("MIRACLE", "base=" + Arrays.toString(a));
                    }
                    Parcel d2 = Parcel.obtain(), r2 = Parcel.obtain();
                    try {
                        d2.writeInterfaceToken(DESC); d2.writeInt(0);
                        svc.transact(25, d2, r2, 0);   // requestCanRecevieData(0): datos crudos recibidos
                        r2.readException();
                        Log.i("MIRACLE", "recv=" + Arrays.toString(r2.createIntArray()));
                    } finally { d2.recycle(); r2.recycle(); }
                    tv.setText(s);
                } catch (Throwable t) {
                    Log.e("MIRACLE", "fallo transact", t);
                    tv.setText("fallo: " + t);
                } finally { d.recycle(); r.recycle(); }
            }
            h.postDelayed(this, 1000);
        }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        tv = new TextView(this);
        tv.setTextSize(22);
        tv.setText("conectando…");
        setContentView(tv);
        Intent i = new Intent("com.ts.can.carinfo.CarInfoService")
            .setComponent(new ComponentName("com.ts.MainUI", "com.ts.can.carinfo.CarInfoService"));
        boolean ok = bindService(i, conn, Context.BIND_AUTO_CREATE);
        Log.i("MIRACLE", "bindService=" + ok);
        h.post(tick);
        String addr = getIntent().getStringExtra("addr");
        if (addr != null) {
            obd = new ObdBle(l -> runOnUiThread(() -> tv.append("\n" + l)), getIntent().getBooleanExtra("diag", false));
            if (addr.equals("scan")) obd.scan(this); else obd.start(this, addr);
        }
    }

    @Override protected void onDestroy() {
        if (obd != null) obd.stop();
        h.removeCallbacks(tick);
        try { unbindService(conn); } catch (Throwable ignored) {}
        super.onDestroy();
    }
}
