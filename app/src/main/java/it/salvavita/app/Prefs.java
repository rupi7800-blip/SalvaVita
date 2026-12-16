package it.salvavita.app;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;

/** Memoria locale: numeri di emergenza e testo del messaggio (tutto sul telefono, nessuna rete). */
final class Prefs {
    static final String MESSAGGIO_PREDEFINITO =
            "EMERGENZA! Ho bisogno di aiuto. Chiamami subito o manda qualcuno da me.";

    private static final String FILE = "salvavita";
    private static final String K_NUMERI = "numeri";
    private static final String K_MESSAGGIO = "messaggio";

    private Prefs() {}

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    /** Numeri validi, puliti e senza doppioni, nell'ordine in cui verranno chiamati. */
    static List<String> numeri(Context c) {
        List<String> out = new ArrayList<>();
        String raw = sp(c).getString(K_NUMERI, "");
        for (String s : raw.split("\n")) {
            String n = Numeri.normalizza(s);
            if (!n.isEmpty() && !out.contains(n)) out.add(n);
        }
        return out;
    }

    @SuppressLint("ApplySharedPref") // si vuole il salvataggio immediato, prima di uscire
    static void salvaNumeri(Context c, List<String> numeri) {
        StringBuilder sb = new StringBuilder();
        List<String> visti = new ArrayList<>();
        for (String n : numeri) {
            String t = Numeri.normalizza(n);
            if (t.isEmpty() || visti.contains(t)) continue;
            visti.add(t);
            if (sb.length() > 0) sb.append('\n');
            sb.append(t);
        }
        sp(c).edit().putString(K_NUMERI, sb.toString()).commit();
    }

    static String messaggio(Context c) {
        String m = sp(c).getString(K_MESSAGGIO, MESSAGGIO_PREDEFINITO);
        return (m == null || m.trim().isEmpty()) ? MESSAGGIO_PREDEFINITO : m;
    }

    @SuppressLint("ApplySharedPref")
    static void salvaMessaggio(Context c, String m) {
        sp(c).edit().putString(K_MESSAGGIO, m == null ? "" : m.trim()).commit();
    }
}
