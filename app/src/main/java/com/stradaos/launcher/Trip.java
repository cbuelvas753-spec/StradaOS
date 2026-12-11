package com.stradaos.launcher;

/**
 * Viaje Sincelejo → Marinilla (Antioquia) por la Troncal de Occidente (Ruta 25) y la autopista Medellín–Bogotá.
 * Datos de referencia (diciembre de 2026): distancias aproximadas por tramo (Invías) y peajes categoría I según
 * peajescolombia.co (2026). Las tarifas cambian: son para tener una idea, no un valor exacto.
 * La ruta real la decide Waze; esto sirve para ver por dónde vas, el próximo peaje y cuánto falta.
 */
final class Trip {
    private Trip() { }

    static final String DEST_NAME = "Marinilla";
    static final String DEST_QUERY = "Marinilla, Antioquia";
    static final double DEST_LAT = 6.174, DEST_LON = -75.336;

    /** Punto de la ruta: nombre, lat, lon, km aproximado desde Sincelejo, peaje antes de llegar (o null) y su tarifa. */
    static final class P {
        final String name, toll, note; final double lat, lon; final int km, tollCop;
        P(String n, double la, double lo, int k, String t, int c, String no) { name = n; lat = la; lon = lo; km = k; toll = t; tollCop = c; note = no; }
    }

    static final P[] ROUTE = {
        new P("Sincelejo", 9.304, -75.398, 0, null, 0, "Salida. Tanque lleno y llantas revisadas"),
        new P("Sampués", 9.183, -75.381, 17, null, 0, null),
        new P("Chinú", 9.105, -75.398, 33, null, 0, null),
        new P("Sahagún", 8.946, -75.445, 55, null, 0, "Buen sitio para tanquear"),
        new P("Planeta Rica", 8.409, -75.585, 114, "Carimagua", 18600, null),
        new P("La Apartada", 8.050, -75.336, 155, "Manguitos", 19300, null),
        new P("Caucasia", 7.986, -75.193, 181, "La Apartada", 19300, "Parada recomendada: almuerzo y gasolina"),
        new P("Tarazá", 7.578, -75.401, 245, "Tarazá", 13000, "Empieza la montaña"),
        new P("Valdivia", 7.165, -75.439, 300, null, 0, "Subida larga y curvas: vigila la temperatura del motor"),
        new P("Yarumal", 6.963, -75.418, 330, null, 0, "Zona alta: puede haber neblina y frío"),
        new P("Santa Rosa de Osos", 6.646, -75.461, 370, "Los Llanos", 13000, "Parte más alta del viaje"),
        new P("Don Matías", 6.486, -75.395, 395, "Pandequeso", 17700, "Bajada larga: usa el freno de motor"),
        new P("Barbosa (Hatillo)", 6.438, -75.333, 410, "Trapiche", 20300, null),
        new P("Girardota", 6.378, -75.445, 425, null, 0, null),
        new P("Copacabana", 6.348, -75.509, 435, null, 0, "Tomar la autopista Medellín–Bogotá (no hay que cruzar Medellín)"),
        new P("Guarne", 6.280, -75.444, 455, "Copacabana", 0, "Peaje Copacabana: tarifa 2026 por confirmar"),
        new P("Marinilla", 6.174, -75.336, 475, null, 0, "Llegada"),
    };

    static int totalKm() { return ROUTE[ROUTE.length - 1].km; }

    /** Suma de los peajes con tarifa conocida. */
    static int tollsKnown() { int s = 0; for (P p : ROUTE) s += p.tollCop; return s; }

    static int tollCount() { int n = 0; for (P p : ROUTE) if (p.toll != null) n++; return n; }

    static double dist(double la1, double lo1, double la2, double lo2) {
        double r = 6371, dLa = Math.toRadians(la2 - la1), dLo = Math.toRadians(lo2 - lo1);
        double a = Math.sin(dLa / 2) * Math.sin(dLa / 2)
                + Math.cos(Math.toRadians(la1)) * Math.cos(Math.toRadians(la2)) * Math.sin(dLo / 2) * Math.sin(dLo / 2);
        return 2 * r * Math.asin(Math.sqrt(a));
    }

    /** Dónde va: índice del próximo punto de la ruta (por el más cercano), o -1 si está lejos de la ruta (> 40 km). */
    static int nextIndex(double lat, double lon) {
        if (Double.isNaN(lat)) return -1;
        int best = -1; double bd = 1e9;
        for (int i = 0; i < ROUTE.length; i++) {
            double d = dist(lat, lon, ROUTE[i].lat, ROUTE[i].lon);
            if (d < bd) { bd = d; best = i; }
        }
        if (bd > 40) return -1;
        // si ya pasó el más cercano (está más cerca del siguiente que el más cercano del anterior), va hacia el siguiente
        if (best < ROUTE.length - 1 && best > 0) {
            double toNext = dist(lat, lon, ROUTE[best + 1].lat, ROUTE[best + 1].lon);
            double seg = dist(ROUTE[best].lat, ROUTE[best].lon, ROUTE[best + 1].lat, ROUTE[best + 1].lon);
            if (toNext < seg) return best + 1;
        }
        return best == 0 ? 1 : best;
    }

    /** Km que faltan, aproximados (por carretera: tramo hasta el próximo punto + lo que sigue). */
    static int kmLeft(double lat, double lon, int next) {
        if (next < 0) return -1;
        P n = ROUTE[next];
        double toNext = dist(lat, lon, n.lat, n.lon) * 1.3;   // la carretera es más larga que la línea recta
        return (int) Math.round(toNext + (totalKm() - n.km));
    }

    /** Próximo peaje desde el punto next (incluido), o -1. */
    static int nextToll(int next) {
        if (next < 0) return -1;
        for (int i = next; i < ROUTE.length; i++) if (ROUTE[i].toll != null) return i;
        return -1;
    }

    static String cop(int v) {
        return "$" + String.format(java.util.Locale.US, "%,d", v).replace(',', '.');
    }
}
