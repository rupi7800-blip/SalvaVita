package it.salvavita.app;

/** Pulizia e controllo dei numeri di telefono. Nessuna dipendenza da Android (così si prova con i test). */
final class Numeri {
    static final int CIFRE_MAX = 20;
    /** Sotto questo numero di cifre (112, 118...) si fa solo la chiamata: gli SMS non funzionano. */
    static final int CIFRE_MIN_PER_SMS = 4;

    private Numeri() {}

    /** Restituisce il numero pulito (cifre ed eventuale + iniziale) oppure "" se non valido. */
    static String normalizza(String grezzo) {
        if (grezzo == null) return "";
        String s = grezzo.trim();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '0' && c <= '9') {
                sb.append(c);
            } else if (c == '+' && sb.length() == 0) {
                sb.append(c);
            } else if (c == ' ' || c == '-' || c == '.' || c == '(' || c == ')' || c == '/' || c == ' ') {
                continue;
            } else {
                return "";
            }
        }
        String r = sb.toString();
        int n = cifre(r);
        return (n >= 3 && n <= CIFRE_MAX) ? r : "";
    }

    static int cifre(String s) {
        int n = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '0' && c <= '9') n++;
        }
        return n;
    }

    static boolean accettaSms(String numero) {
        return cifre(numero) >= CIFRE_MIN_PER_SMS;
    }
}
