package com.stradaos.launcher;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;

/**
 * Comandos de voz (2.48): convierte lo que dijo el conductor en una orden.
 * Solo interpreta el texto; quién lo ejecuta es Main (música, navegación, apps, volumen).
 * Sin dependencias de Android para poder probarlo en el computador.
 */
final class Voz {

    static final int UNKNOWN = 0, PLAY = 1, PAUSE = 2, NEXT = 3, PREV = 4, PLAY_QUERY = 5,
        VOL_UP = 6, VOL_DOWN = 7, MUTE = 8, NAV_TO = 9, NAV_HOME = 10, NAV_WORK = 11, NAV_STOP = 12,
        OPEN = 13, TIME = 14, WHAT_SONG = 15, HELP = 16, CANCEL = 17, READ_MSGS = 18, REPLY = 19;

    static final class Cmd {
        final int type;
        final String arg;      // destino, app o canción (tal como se dijo, sin el verbo)
        final String heard;    // lo que se escuchó
        Cmd(int type, String arg, String heard) { this.type = type; this.arg = arg; this.heard = heard; }
        public String toString() { return type + (arg != null ? ":" + arg : ""); }
    }

    private Voz() { }

    /** Ayuda corta que se muestra y se lee. */
    static final String HELP_TEXT =
        "Puedes decir:\n"
        + "• «Pon música», «pausa», «siguiente», «anterior»\n"
        + "• «Pon Diomedes Díaz» (busca en tu app de música)\n"
        + "• «Sube el volumen», «baja el volumen», «silencio»\n"
        + "• «Llévame a Macayepos», «llévame a casa», «al trabajo»\n"
        + "• «Cancela la ruta»\n"
        + "• «Abre WhatsApp», «abre ajustes», «abre Android Auto»\n"
        + "• «¿Qué hora es?», «¿qué canción es?»\n"
        + "• «Lee mis mensajes», «responde», «dile que ya voy llegando»\n"
        + "• Cualquier otra pregunta la responde el asistente (si configuraste la IA). Di «gracias» para terminar";

    /** El primer resultado del reconocedor que se entienda; si ninguno, UNKNOWN con el primero. */
    static Cmd parse(List<String> candidates) {
        if (candidates == null || candidates.isEmpty()) return new Cmd(UNKNOWN, null, "");
        for (String c : candidates) {
            Cmd r = parse(c);
            if (r.type != UNKNOWN) return r;
        }
        return new Cmd(UNKNOWN, null, candidates.get(0));
    }

    static Cmd parse(String said) {
        String heard = said == null ? "" : said.trim();
        String n = norm(heard);
        if (n.length() == 0) return new Cmd(UNKNOWN, null, heard);

        // ── cancelar el propio comando ──
        if (n.matches("(nada|olvidalo|cancelar|cancela|no nada)")) return new Cmd(CANCEL, null, heard);

        // ── ayuda ──
        if (has(n, "que puedo decir", "que comandos", "ayuda", "que sabes hacer")) return new Cmd(HELP, null, heard);

        // ── mensajes (2.48) ──
        String rep = after(n, heard, new String[]{"respondele que", "responde que", "respondale que", "contestale que", "contesta que",
            "dile que", "digale que", "escribele que", "respondele", "responde", "contestale", "contesta", "responder", "contestar"});
        if (rep != null) return new Cmd(REPLY, rep.length() > 0 ? rep : null, heard);
        if (has(n, "lee mis mensajes", "lee los mensajes", "lee el mensaje", "leer mensajes", "lee el ultimo mensaje", "que me escribieron",
                "que me escribio", "tengo mensajes", "hay mensajes", "mensajes nuevos", "repite el mensaje", "repite", "quien me escribio"))
            return new Cmd(READ_MSGS, null, heard);

        // ── navegación: detener ──
        if (n.matches(".*\\b(cancela|cancelar|detener|deten|para|parar|termina|terminar|quita|quitar|apaga|apagar)\\b.*\\b(ruta|navegacion|viaje|gps|guia)\\b.*"))
            return new Cmd(NAV_STOP, null, heard);

        // ── navegación: ir a ──
        String dest = after(n, heard, new String[]{
            "llevame a la", "llevame al", "llevame a", "llevame hasta", "llevame para", "lleveme a",
            "navega a la", "navega al", "navega a", "navegar a", "navegar hasta",
            "ruta a la", "ruta al", "ruta a", "ruta hacia", "ruta para",
            "como llego a la", "como llego al", "como llego a",
            "vamos a la", "vamos al", "vamos para", "vamos pa", "vamos pal", "vamos a", "llevame pa", "llevame pal",
            "quiero ir a la", "quiero ir al", "quiero ir a",
            "ir a la", "ir al", "ir a", "direccion a", "dirigete a"});
        if (dest != null) {
            String d = norm(dest);
            if (d.matches("(mi )?casa|la casa|mi hogar|hogar")) return new Cmd(NAV_HOME, null, heard);
            if (d.matches("(mi |el )?trabajo|la oficina|oficina|el colegio|colegio|la escuela")) return new Cmd(NAV_WORK, null, heard);
            if (d.length() > 1) return new Cmd(NAV_TO, dest, heard);
        }
        if (n.matches("(a |pa |para )?(la )?casa")) return new Cmd(NAV_HOME, null, heard);
        if (n.matches("(al |pal |para el )?trabajo")) return new Cmd(NAV_WORK, null, heard);

        // ── hora y canción ──
        if (has(n, "que hora es", "que horas son", "dime la hora", "la hora")) return new Cmd(TIME, null, heard);
        if (has(n, "que cancion", "que suena", "que esta sonando", "quien canta", "como se llama la cancion", "que tema es"))
            return new Cmd(WHAT_SONG, null, heard);

        // ── volumen ──
        if (has(n, "silencio", "silencia", "mute", "quita el sonido", "sin sonido")) return new Cmd(MUTE, null, heard);
        if (n.matches(".*\\b(sube|subir|subele|aumenta|aumentar|mas)\\b.*\\b(volumen|sonido|duro)\\b.*") || has(n, "mas duro", "mas alto"))
            return new Cmd(VOL_UP, null, heard);
        if (n.matches(".*\\b(baja|bajar|bajale|disminuye|reduce|menos)\\b.*\\b(volumen|sonido|duro)\\b.*") || has(n, "mas bajo", "mas suave", "menos duro"))
            return new Cmd(VOL_DOWN, null, heard);

        // ── música: pista ──
        if (n.matches("(la )?(siguiente|proxima|otra)( cancion| pista| tema)?( por favor)?") || has(n, "pasa la cancion", "cambia la cancion", "siguiente cancion", "proxima cancion", "adelanta"))
            return new Cmd(NEXT, null, heard);
        if (n.matches("(la )?anterior( cancion| pista| tema)?( por favor)?") || has(n, "cancion anterior", "la de antes", "devuelve la cancion", "regresa la cancion", "atras"))
            return new Cmd(PREV, null, heard);
        if (n.matches("(pausa|pausar|pausala|para|parar|detener|deten|stop|para la musica|pausa la musica|deten la musica|detener la musica|apaga la musica|quita la musica)( por favor)?"))
            return new Cmd(PAUSE, null, heard);
        if (n.matches("(play|dale play|reproduce|reproducir|continua|continuar|sigue|seguir|reanuda|pon musica|ponme musica|pon la musica|pon algo|musica|pon una cancion|dale)( por favor)?"))
            return new Cmd(PLAY, null, heard);

        // «pon …», «reproduce …», «quiero escuchar …»: buscar en la app de música
        String song = after(n, heard, new String[]{"ponme a", "ponme", "pon a", "pon", "reproduce a", "reproduce", "reproducir",
            "quiero escuchar a", "quiero escuchar", "quiero oir", "escuchar a", "escuchar", "toca", "busca la cancion", "busca"});
        if (song != null) {
            String sn = norm(song);
            if (sn.matches("(la )?musica|algo|una cancion|la cancion")) return new Cmd(PLAY, null, heard);
            if (sn.length() > 1) return new Cmd(PLAY_QUERY, cleanSong(song), heard);
        }

        // ── abrir apps ──
        String app = after(n, heard, new String[]{"abre la app de", "abre la aplicacion de", "abre la app", "abre la aplicacion",
            "abre el", "abre la", "abre", "abrir el", "abrir la", "abrir", "inicia", "iniciar", "lanza", "muestrame el", "muestrame la", "muestrame",
            "ve a", "entra a", "entrar a"});
        if (app != null && norm(app).length() > 0) return new Cmd(OPEN, app, heard);

        return new Cmd(UNKNOWN, null, heard);
    }

    // ───────────── utilidades ─────────────

    /** Minúsculas, sin tildes ni signos, espacios simples. */
    static String norm(String s) {
        if (s == null) return "";
        String t = Normalizer.normalize(s.toLowerCase(Locale.ROOT), Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        t = t.replaceAll("[^a-z0-9ñ ]", " ").replaceAll("\\s+", " ").trim();
        // muletillas al comienzo
        t = t.replaceAll("^(oye|ok|okey|hey|ey|bueno|por favor|porfa|stradaos|strada|jarvis|carro)( |$)", "").trim();
        t = t.replaceAll("^(oye|ok|por favor|porfa)( |$)", "").trim();
        return t;
    }

    private static boolean has(String n, String... parts) {
        for (String p : parts) if ((" " + n + " ").contains(" " + p + " ")) return true;
        return false;
    }

    private static final java.util.Set<String> FILLER = new java.util.HashSet<String>(java.util.Arrays.asList(
        "oye", "ok", "okey", "hey", "ey", "bueno", "por", "favor", "porfa", "stradaos", "strada", "jarvis", "carro", "y", "ahora"));

    private static String word(String w) {
        return Normalizer.normalize(w.toLowerCase(Locale.ROOT), Normalizer.Form.NFD).replaceAll("\\p{M}+", "").replaceAll("[^a-z0-9ñ]", "");
    }

    /**
     * Si lo dicho empieza (tras muletillas como «oye», «por favor») por uno de los prefijos, devuelve lo que sigue
     * tomado del texto original: conserva mayúsculas y tildes para buscar mejor.
     */
    private static String after(String n, String heard, String[] prefixes) {
        String[] w = heard.replaceAll("[¿?¡!,;:]", " ").trim().split("\\s+");
        java.util.ArrayList<Integer> idx = new java.util.ArrayList<Integer>();
        java.util.ArrayList<String> tok = new java.util.ArrayList<String>();
        for (int i = 0; i < w.length; i++) { String t = word(w[i]); if (t.length() > 0) { idx.add(i); tok.add(t); } }
        int start = 0;
        while (start < tok.size() && FILLER.contains(tok.get(start))) start++;
        for (String p : prefixes) {
            String[] pt = p.split(" ");
            if (start + pt.length > tok.size()) continue;
            boolean ok = true;
            for (int j = 0; j < pt.length && ok; j++) ok = tok.get(start + j).equals(pt[j]);
            if (!ok) continue;
            int from = start + pt.length < tok.size() ? idx.get(start + pt.length) : w.length;
            StringBuilder sb = new StringBuilder();
            for (int i = from; i < w.length; i++) { if (sb.length() > 0) sb.append(' '); sb.append(w[i]); }
            return sb.toString().replaceAll("(?i)[\\s,.]*(por favor|porfa)[\\s.!?]*$", "").replaceAll("[.!?]+$", "").trim();
        }
        return null;
    }

    /** «Diomedes Díaz en Spotify» → «Diomedes Díaz». */
    private static String cleanSong(String s) {
        return s.replaceAll("(?i)\\s+(en|de|desde)\\s+(spotify|youtube( music)?|apple music|deezer|la app)\\s*$", "").trim();
    }

    /** Qué tan bien se parece el nombre de una app a lo que se dijo (0 = nada). */
    static int appScore(String label, String said) {
        String l = norm(label), q = norm(said);
        if (l.length() == 0 || q.length() == 0) return 0;
        if (l.equals(q)) return 100;
        if (l.replace(" ", "").equals(q.replace(" ", ""))) return 95;
        if (l.startsWith(q + " ") || l.startsWith(q)) return 80;
        if (q.startsWith(l + " ")) return 70;
        if ((" " + l + " ").contains(" " + q + " ")) return 60;
        if (l.contains(q) && q.length() >= 4) return 40;
        return 0;
    }
}
