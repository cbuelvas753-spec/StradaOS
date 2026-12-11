package com.stradaos.launcher;

import android.app.Notification;
import android.app.PendingIntent;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.service.notification.StatusBarNotification;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.ArrayList;

/**
 * Indicaciones de navegación sobre el mapa de la pantalla principal: mientras Waze (o Maps, Sygic, OsmAnd…) navega
 * detrás de StradaOS, se lee su notificación fija (la siguiente maniobra, la distancia y la llegada) y Main la muestra
 * encima del mapa. Android no deja meter la pantalla de otra app dentro de StradaOS; esto es lo más cercano.
 * Usa el mismo «Acceso a notificaciones» de la música (MediaListener).
 */
final class NavNotif {

    static final class State {
        String pkg, app, title, text, sub;
        Bitmap icon;
        PendingIntent open;
        long when;
    }

    interface Listener { void onChanged(State s); }

    static volatile Listener listener;
    static volatile State current;
    private static final Handler UI = new Handler(Looper.getMainLooper());

    private NavNotif() { }

    static boolean isNav(String pkg) {
        if (pkg == null) return false;
        for (String p : Main.NAV_PKGS) if (p.equals(pkg)) return true;
        return false;
    }

    static String appName(String pkg) {
        if ("com.waze".equals(pkg)) return "Waze";
        if (pkg != null && pkg.startsWith("com.google.android.apps.maps")) return "Google Maps";
        if ("com.sygic.aura".equals(pkg)) return "Sygic";
        if (pkg != null && pkg.startsWith("net.osmand")) return "OsmAnd";
        return "Navegación";
    }

    static boolean enabled(Context c) {
        return c.getSharedPreferences("launcher", 0).getBoolean("nav_banner", true);
    }

    static void onPosted(Context c, StatusBarNotification sbn) {
        if (sbn == null || !isNav(sbn.getPackageName()) || !enabled(c)) return;
        Notification n = sbn.getNotification();
        if (n == null || (n.flags & Notification.FLAG_ONGOING_EVENT) == 0) return;   // solo la fija de la navegación
        if (MediaListener.isMedia(sbn)) return;
        State s = new State();
        s.pkg = sbn.getPackageName();
        s.app = appName(s.pkg);
        s.when = System.currentTimeMillis();
        s.open = n.contentIntent;
        Bundle x = null;
        try { x = n.extras; } catch (Throwable ignored) { }
        if (x != null) {
            s.title = str(x.getCharSequence(Notification.EXTRA_TITLE));
            s.text = str(x.getCharSequence(Notification.EXTRA_TEXT));
            String big = str(x.getCharSequence(Notification.EXTRA_BIG_TEXT));
            if (big != null && (s.text == null || big.length() > s.text.length())) s.text = big;
            s.sub = str(x.getCharSequence(Notification.EXTRA_SUB_TEXT));
            if (s.sub == null) s.sub = str(x.getCharSequence(Notification.EXTRA_INFO_TEXT));
            try {
                Object li = x.get(Notification.EXTRA_LARGE_ICON);
                if (li instanceof Bitmap) s.icon = (Bitmap) li;
                else if (li != null && Build.VERSION.SDK_INT >= 23) s.icon = iconBitmap(c, li);
            } catch (Throwable ignored) { }
        }
        if (s.icon == null) {
            try { if (n.largeIcon != null) s.icon = n.largeIcon; } catch (Throwable ignored) { }
        }
        // Waze y otras dibujan su notificación con una vista propia: se arma aquí y se leen sus textos e imagen
        if (s.title == null && s.text == null) readRemote(c, n, s);
        if (s.title == null && s.text == null) return;
        publish(s);
    }

    static void onRemoved(StatusBarNotification sbn) {
        State cur = current;
        if (cur == null || sbn == null || !cur.pkg.equals(sbn.getPackageName())) return;
        if ((sbn.getNotification().flags & Notification.FLAG_ONGOING_EVENT) == 0) return;
        publish(null);
    }

    static void clear() { publish(null); }

    private static void publish(final State s) {
        current = s;
        UI.post(new Runnable() { public void run() {
            Listener l = listener;
            if (l != null) try { l.onChanged(s); } catch (Throwable ignored) { }
        } });
    }

    private static String str(CharSequence cs) {
        if (cs == null) return null;
        String t = cs.toString().trim();
        return t.length() == 0 ? null : t;
    }

    private static Bitmap iconBitmap(Context c, Object icon) {
        try {
            Drawable d = ((android.graphics.drawable.Icon) icon).loadDrawable(c);
            return drawableBitmap(d);
        } catch (Throwable e) { return null; }
    }

    private static Bitmap drawableBitmap(Drawable d) {
        if (d == null) return null;
        if (d instanceof BitmapDrawable) return ((BitmapDrawable) d).getBitmap();
        int w = Math.max(1, Math.min(256, d.getIntrinsicWidth())), h = Math.max(1, Math.min(256, d.getIntrinsicHeight()));
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        d.setBounds(0, 0, w, h);
        d.draw(new Canvas(b));
        return b;
    }

    @SuppressWarnings("deprecation")
    private static void readRemote(Context c, Notification n, State s) {
        android.widget.RemoteViews rv = n.bigContentView != null ? n.bigContentView : n.contentView;
        if (rv == null) return;
        try {
            View v = rv.apply(c, new FrameLayout(c));
            ArrayList<String> texts = new ArrayList<String>();
            Bitmap[] img = new Bitmap[1];
            walk(v, texts, img);
            if (texts.size() > 0) s.title = texts.get(0);
            if (texts.size() > 1) s.text = texts.get(1);
            if (texts.size() > 2) s.sub = texts.get(2);
            if (s.icon == null) s.icon = img[0];
        } catch (Throwable ignored) { }
    }

    private static void walk(View v, ArrayList<String> texts, Bitmap[] img) {
        if (v.getVisibility() != View.VISIBLE) return;
        if (v instanceof TextView) {
            String t = str(((TextView) v).getText());
            if (t != null && !texts.contains(t)) texts.add(t);
        } else if (v instanceof ImageView && img[0] == null) {
            try {
                Bitmap b = drawableBitmap(((ImageView) v).getDrawable());
                if (b != null && b.getWidth() > 24) img[0] = b;
            } catch (Throwable ignored) { }
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) walk(g.getChildAt(i), texts, img);
        }
    }
}
