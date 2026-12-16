package it.salvavita.app;

/**
 * Riconosce la "strisciata" del dito da un lato all'altro dello schermo (in qualsiasi direzione).
 * Valida solo se è abbastanza lunga, abbastanza orizzontale e fatta in tempi ragionevoli:
 * così un dito appoggiato o un colpo per sbaglio non fanno partire l'emergenza.
 * Nessuna dipendenza da Android (si prova con i test).
 */
final class GestoScorrimento {
    /** Frazione della larghezza dello schermo da percorrere. */
    static final float SOGLIA_LARGHEZZA = 0.55f;
    /** Quanto può scostarsi in verticale rispetto al percorso orizzontale. */
    static final float RAPPORTO_VERTICALE_MAX = 0.6f;
    static final long DURATA_MAX_MS = 5_000;

    private final float larghezza;
    private final float tolleranzaTocco;
    private float x0, y0, distanzaMax;
    private long t0;
    private boolean attivo;
    private boolean completato;
    private boolean scaduto;

    GestoScorrimento(float larghezzaSchermo, float tolleranzaTocco) {
        this.larghezza = Math.max(1f, larghezzaSchermo);
        this.tolleranzaTocco = Math.max(1f, tolleranzaTocco);
    }

    void inizia(float x, float y, long t) {
        x0 = x;
        y0 = y;
        t0 = t;
        distanzaMax = 0;
        attivo = true;
        completato = false;
        scaduto = false;
    }

    /** Aggiorna con la posizione del dito. Restituisce l'avanzamento da 0 a 1 (1 = strisciata completata). */
    float muovi(float x, float y, long t) {
        if (completato) return 1f;
        if (!attivo) return 0f;
        float dx = Math.abs(x - x0);
        float dy = Math.abs(y - y0);
        distanzaMax = Math.max(distanzaMax, (float) Math.hypot(dx, dy));
        if (t - t0 > DURATA_MAX_MS) {
            attivo = false;   // dito fermo o trascinato troppo lentamente: non vale
            scaduto = true;
            return 0f;
        }
        if (dx < tolleranzaTocco) return 0f;
        if (dy > dx * RAPPORTO_VERTICALE_MAX) return 0f;
        float p = Math.min(1f, dx / (larghezza * SOGLIA_LARGHEZZA));
        if (p >= 1f) {
            completato = true;
            attivo = false;
        }
        return p;
    }

    boolean completato() {
        return completato;
    }

    /** true se la strisciata è stata scartata perché troppo lenta. */
    boolean scaduto() {
        return scaduto && !completato;
    }

    /** Dopo il rilascio: true se è stato un semplice tocco (il dito non si è mosso). */
    boolean eTocco() {
        return !completato && distanzaMax < tolleranzaTocco;
    }
}
