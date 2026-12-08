package com.stradaos.launcher;

import android.app.Notification;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Parcelable;
import android.service.notification.StatusBarNotification;

import java.util.ArrayList;
import java.util.List;

/**
 * Mensajes en voz alta (2.48): toma los mensajes nuevos de WhatsApp, Telegram y SMS de las notificaciones del
 * equipo, los lee con la voz del sistema y deja contestarlos dictando (con la respuesta rápida de la propia app,
 * la misma que usan los relojes y Android Auto). Necesita el «Acceso a notificaciones» que ya pide StradaOS · música.
 */
final class Msgs {

    static final String[][] APPS = {
        {"com.whatsapp", "WhatsApp"}, {"com.whatsapp.w4b", "WhatsApp Business"},
        {"org.telegram.messenger", "Telegram"}, {"org.thunderdog.challegram", "Telegram"},
        {"com.google.android.apps.messaging", "Mensajes"}, {"com.samsung.android.messaging", "Mensajes"},
        {"com.android.mms", "Mensajes"}, {"com.facebook.orca", "Messenger"}, {"org.thoughtcrime.securesms", "Signal"},
    };

    static final class Msg {
        String pkg, app, sender, text;
        long when;
        Notification.Action reply;    // null = la app no deja responder desde la notificación
        boolean canReply() { return reply != null; }
    }

    interface Listener { void onMessage(Msg m); }

    static volatile Listener listener;
    private static final ArrayList<Msg> recent = new ArrayList<Msg>();
    private static final Handler UI = new Handler(Looper.getMainLooper());
    private static String lastKey;
    private static long lastKeyAt;

    private Msgs() { }

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("launcher", 0); }

    static boolean enabled(Context c) { return prefs(c).getBoolean("msg_read", true); }

    static String appName(String pkg) {
        for (String[] a : APPS) if (a[0].equals(pkg)) return a[1];
        return null;
    }

    /** El último mensaje recibido (o null). */
    static synchronized Msg last() { return recent.isEmpty() ? null : recent.get(recent.size() - 1); }

    /** Los mensajes sin leer en voz alta todavía, del más viejo al más nuevo (máx. 10). */
    static synchronized List<Msg> all() { return new ArrayList<Msg>(recent); }

    static synchronized void clear() { recent.clear(); }

    /** Lo llama MediaListener con cada notificación nueva. */
    static void onPosted(final Context c, StatusBarNotification sbn) {
        if (Build.VERSION.SDK_INT < 19 || !enabled(c)) return;
        String pkg = sbn.getPackageName();
        String app = appName(pkg);
        if (app == null) return;
        Notification n = sbn.getNotification();
        if (n == null) return;
        if ((n.flags & Notification.FLAG_ONGOING_EVENT) != 0) return;
        if (Build.VERSION.SDK_INT >= 20 && (n.flags & 0x200 /* FLAG_GROUP_SUMMARY */) != 0) return;
        Bundle ex = n.extras;
        if (ex == null) return;

        String sender = str(ex.getCharSequence(Notification.EXTRA_TITLE));
        String text = str(ex.getCharSequence(Notification.EXTRA_TEXT));
        // MessagingStyle (Android 7+): el último mensaje y quién lo mandó (en grupos el título es el grupo)
        try {
            Parcelable[] arr = ex.getParcelableArray("android.messages");
            if (arr != null && arr.length > 0 && arr[arr.length - 1] instanceof Bundle) {
                Bundle b = (Bundle) arr[arr.length - 1];
                String t = str(b.getCharSequence("text"));
                CharSequence who = b.getCharSequence("sender");
                if (t.length() > 0) text = t;
                String conv = str(ex.getCharSequence("android.conversationTitle"));
                if (who != null && who.length() > 0) sender = conv.length() > 0 ? who + " " + "en" + " " + conv : who.toString();
            }
        } catch (Throwable ignored) { }
        if (sender.length() == 0 || text.length() == 0) return;
        if (looksLikeSummary(text)) return;
        // WhatsApp a veces repite la misma notificación (al actualizarse el grupo)
        String key = pkg + "|" + sender + "|" + text;
        long now = System.currentTimeMillis();
        synchronized (Msgs.class) {
            if (key.equals(lastKey) && now - lastKeyAt < 90000) return;
            lastKey = key; lastKeyAt = now;
        }

        final Msg m = new Msg();
        m.pkg = pkg; m.app = app; m.sender = clean(sender); m.text = text; m.when = now;
        m.reply = findReply(n);
        synchronized (Msgs.class) {
            recent.add(m);
            while (recent.size() > 10) recent.remove(0);
        }
        BtBridge.log("Mensaje de " + app + (m.canReply() ? " (se puede responder)" : " (sin respuesta rápida)"));
        UI.post(new Runnable() { public void run() {
            Listener l = listener;
            if (l != null) l.onMessage(m);
            else announce(c, m);   // StradaOS no está a la vista: igual se lee
        }});
    }

    /** Lo que se dice al llegar un mensaje. */
    static String spoken(Context c, Msg m) {
        String who = I18n.t("Mensaje de") + " " + m.sender;
        if (!prefs(c).getBoolean("msg_read_text", true)) return who;
        String t = m.text.length() > 400 ? m.text.substring(0, 400) : m.text;
        return who + ": " + t;
    }

    static void announce(Context c, Msg m) {
        Nav.speakAlways(c, spoken(c, m));
    }

    /** Envía la respuesta con la acción de respuesta rápida de la app. */
    static boolean reply(Context c, Msg m, String text) {
        if (m == null || m.reply == null || Build.VERSION.SDK_INT < 20) return false;
        try {
            android.app.RemoteInput[] ins = m.reply.getRemoteInputs();
            if (ins == null || ins.length == 0) return false;
            Intent fill = new Intent();
            Bundle res = new Bundle();
            for (android.app.RemoteInput ri : ins) res.putCharSequence(ri.getResultKey(), text);
            android.app.RemoteInput.addResultsToIntent(ins, fill, res);
            m.reply.actionIntent.send(c, 0, fill);
            m.reply = null;   // la notificación cambia al responder: no se reutiliza
            return true;
        } catch (PendingIntent.CanceledException e) {
            BtBridge.log("Responder: la notificación ya no existe");
        } catch (Throwable e) {
            BtBridge.log("Responder falló: " + e);
        }
        return false;
    }

    private static Notification.Action findReply(Notification n) {
        if (Build.VERSION.SDK_INT < 20) return null;
        try {
            if (n.actions != null) {
                for (Notification.Action a : n.actions) {
                    android.app.RemoteInput[] ri = a.getRemoteInputs();
                    if (ri != null && ri.length > 0 && a.actionIntent != null) return a;
                }
            }
            // relojes (WearableExtender): algunas apps solo ponen ahí la respuesta
            Notification.WearableExtender we = new Notification.WearableExtender(n);
            for (Notification.Action a : we.getActions()) {
                android.app.RemoteInput[] ri = a.getRemoteInputs();
                if (ri != null && ri.length > 0 && a.actionIntent != null) return a;
            }
        } catch (Throwable ignored) { }
        return null;
    }

    private static String str(CharSequence s) { return s == null ? "" : s.toString().trim(); }

    /** «Juan (3 mensajes)» → «Juan». */
    private static String clean(String s) {
        return s.replaceAll("\\s*\\(\\d+\\s*\\w*\\)\\s*$", "").replaceAll("\\s*:\\s*$", "").trim();
    }

    private static boolean looksLikeSummary(String t) {
        String n = Voz.norm(t);
        return n.matches("\\d+ (mensajes|mensajes nuevos|new messages|messages)( de \\d+ chats| from \\d+ chats)?.*")
            || n.startsWith("buscando mensajes nuevos") || n.startsWith("checking for new messages")
            || n.equals("llamada de voz entrante") || n.equals("incoming voice call") || n.startsWith("llamada perdida");
    }
}
