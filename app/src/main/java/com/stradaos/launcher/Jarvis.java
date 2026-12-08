package com.stradaos.launcher;

import android.content.Context;
import android.content.SharedPreferences;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Asistente por voz (2.48): conversación con la IA elegida en Ajustes (Claude, Gemini, Groq…), con respuestas
 * cortas pensadas para escucharse manejando. Recuerda la conversación unos minutos para poder seguir hablando.
 */
final class Jarvis {

    /** Lo que se sabe del momento, para que la respuesta tenga sentido (lo arma Main). */
    static final class Ctx {
        String song, artist, navTo, city;
        int speedKmh = -1;
    }

    private static final List<String[]> turns = new ArrayList<String[]>();
    private static long lastAt;
    static volatile boolean busy;

    private Jarvis() { }

    static boolean enabled(Context c) { return Obd.prefs(c).getBoolean("jarvis_on", true); }

    static boolean ready(Context c) { return enabled(c) && DtcInfo.aiReady(c); }

    static String name(Context c) {
        String n = Obd.prefs(c).getString("jarvis_name", "Jarvis").trim();
        return n.length() > 0 ? n : "Jarvis";
    }

    static synchronized void reset() { turns.clear(); }

    /** Pregunta y entrega la respuesta (o el error) en el hilo principal. */
    static void ask(Context c, String said, Ctx x, final DtcInfo.AiCb cb) {
        final List<String[]> copy;
        synchronized (Jarvis.class) {
            if (System.currentTimeMillis() - lastAt > 10 * 60000L) turns.clear();   // otra conversación
            turns.add(new String[]{"user", said});
            while (turns.size() > 12) turns.remove(0);
            if (!"user".equals(turns.get(0)[0])) turns.remove(0);
            copy = new ArrayList<String[]>(turns);
            lastAt = System.currentTimeMillis();
        }
        busy = true;
        DtcInfo.chat(c, system(c, x), copy, new DtcInfo.AiCb() { public void on(String text, String error) {
            busy = false;
            synchronized (Jarvis.class) {
                if (text != null) {
                    text = forSpeech(text);
                    turns.add(new String[]{"assistant", text});
                } else if (!turns.isEmpty()) {
                    turns.remove(turns.size() - 1);   // que se pueda volver a preguntar
                }
                lastAt = System.currentTimeMillis();
            }
            cb.on(text, error);
        }});
    }

    private static String system(Context c, Ctx x) {
        SharedPreferences p = Obd.prefs(c);
        String user = p.getString("user_name", "").trim();
        String car = p.getString("car_name", "").trim();
        StringBuilder b = new StringBuilder();
        b.append("Eres ").append(name(c)).append(", el asistente de voz de la pantalla del carro");
        if (car.length() > 0) b.append(" (").append(car).append(")");
        b.append(". ");
        if (user.length() > 0) b.append("El conductor se llama ").append(user).append(". ");
        b.append("Hablas español de Colombia, con un tono cercano, amable y un poco ingenioso, como un copiloto de confianza. ")
         .append("Tu respuesta se va a leer en voz alta mientras la persona maneja: responde en una a tres frases cortas, ")
         .append("sin listas, sin viñetas, sin emojis, sin markdown, sin enlaces y sin símbolos raros. Di las cifras como se pronuncian. ")
         .append("Si algo necesita más detalle, da lo esencial y ofrece seguir. ")
         .append("Nunca animes a mirar o tocar la pantalla mientras el carro va en movimiento; la seguridad va primero. ")
         .append("Si te piden música, rutas, volumen, abrir apps o mensajes, eso lo hace la pantalla directamente: ")
         .append("explica en una frase cómo pedirlo (por ejemplo «di: llévame a Sincelejo» o «di: pon Diomedes Díaz»). ")
         .append("No tienes acceso a internet en vivo: si te preguntan por noticias, resultados, precios o el clima de hoy, dilo con franqueza. ");
        b.append("\nDatos del momento: ")
         .append(new SimpleDateFormat("EEEE d 'de' MMMM 'de' yyyy, h:mm a", new Locale("es", "CO")).format(new Date())).append(".");
        if (x != null) {
            if (x.city != null && x.city.length() > 0) b.append(" Ubicación aproximada: ").append(x.city).append(".");
            if (x.speedKmh >= 0) b.append(" Velocidad: ").append(x.speedKmh).append(" km/h.");
            if (x.navTo != null) b.append(" Navegando hacia: ").append(x.navTo).append(".");
            if (x.song != null) b.append(" Suena: ").append(x.song).append(x.artist != null ? " de " + x.artist : "").append(".");
        }
        return b.toString();
    }

    /** Quita lo que la voz leería mal (markdown, viñetas, emojis). */
    static String forSpeech(String t) {
        String s = t.replaceAll("\\*\\*|__|`|#+\\s*", "")
            .replaceAll("(?m)^\\s*[-•*]\\s+", "")
            .replaceAll("\\[(.+?)\\]\\(.+?\\)", "$1")
            .replaceAll("[\\x{1F000}-\\x{1FAFF}\\x{2600}-\\x{27BF}\\x{FE0F}]", "")
            .replaceAll("\\s*\\n+\\s*", " ")
            .replaceAll("\\s{2,}", " ")
            .trim();
        return s.length() > 900 ? s.substring(0, 900) : s;
    }

    /** «Gracias», «listo», «eso es todo»: termina la conversación. */
    static boolean isGoodbye(String said) {
        String n = Voz.norm(said);
        return n.matches("(gracias|muchas gracias|listo|ya|nada|eso es todo|eso era todo|chao|adios|hasta luego|ok gracias|perfecto|no gracias|nada mas|ya esta|dale gracias)( .*)?")
            && n.split(" ").length <= 5;
    }
}
