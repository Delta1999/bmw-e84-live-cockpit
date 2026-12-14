package miracle.dash;

import android.app.Notification;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.util.Base64;

/** Lee la notificación de navegación (Google Maps / Waze). Solo lectura; requiere "acceso a notificaciones" para miracle.dash. */
public class NavListener extends NotificationListenerService {
    static final String[] PKGS = {"com.google.android.apps.maps", "com.waze"};
    /** Objeto JS {t,x,s,i} con título, texto, subtexto e icono (PNG base64) de la navegación activa, o "null". */
    static volatile String nav = "null";
    private String lastKey = "";
    private String lastIcon = "";

    @Override public void onListenerConnected() { refresh(); }
    @Override public void onNotificationPosted(StatusBarNotification s) { refresh(); }
    @Override public void onNotificationRemoved(StatusBarNotification s) { refresh(); }

    private void refresh() {
        try {
            StatusBarNotification[] all = getActiveNotifications();
            if (all != null) for (StatusBarNotification s : all) {
                boolean ours = false;
                for (String p : PKGS) if (p.equals(s.getPackageName())) ours = true;
                Notification n = s.getNotification();
                if (!ours || n == null) continue;
                Bundle e = n.extras;
                String t = str(e.getCharSequence(Notification.EXTRA_TITLE)), x = str(e.getCharSequence(Notification.EXTRA_TEXT)),
                       sub = str(e.getCharSequence(Notification.EXTRA_SUB_TEXT));
                if (!isNav(Notification.CATEGORY_NAVIGATION.equals(n.category), s.isOngoing(), t, x)) continue;
                String key = t + "|" + x + "|" + sub;
                if (!key.equals(lastKey)) { lastKey = key; lastIcon = icon(n); }
                nav = "{\"t\":" + q(t) + ",\"x\":" + q(x) + ",\"s\":" + q(sub) + ",\"i\":\"" + lastIcon + "\"}";
                return;
            }
        } catch (Throwable ignored) { /* sin permiso o servicio caído: sin datos */ }
        nav = "null"; lastKey = "";
    }

    /** Categoría de navegación; o, sin ella, ongoing con título y texto (descarta servicios en segundo plano). */
    static boolean isNav(boolean categoryNav, boolean ongoing, String title, String text) {
        return categoryNav || (ongoing && !title.isEmpty() && !text.isEmpty());
    }

    private String icon(Notification n) {
        try {
            Icon ic = n.getLargeIcon();
            if (ic == null) return "";
            Drawable d = ic.loadDrawable(this);
            if (d == null) return "";
            Bitmap bm = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888);
            d.setBounds(0, 0, 160, 160); d.draw(new Canvas(bm));
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
            bm.compress(Bitmap.CompressFormat.PNG, 100, o);
            return Base64.encodeToString(o.toByteArray(), Base64.NO_WRAP);
        } catch (Throwable t) { return ""; }
    }

    static String str(CharSequence c) { return c == null ? "" : c.toString(); }

    static String q(String s) {
        StringBuilder b = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            if (c == '"' || c == '\\') b.append('\\').append(c);
            else if (c < 32) b.append(' ');
            else b.append(c);
        }
        return b.append('"').toString();
    }
}
