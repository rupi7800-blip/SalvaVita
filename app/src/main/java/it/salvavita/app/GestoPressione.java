package it.salvavita.app;

/**
 * Riconosce il "tocco mantenuto": dito appoggiato e fermo per 3 secondi.
 * Se il dito si sposta troppo o si alza prima, non vale. Nessuna dipendenza da Android (si prova con i test).
 */
final class GestoPressione {
    static final long DURATA_MS = 3_000;
    /** Un tocco più breve di questo (e senza movimento) è un "tocco semplice". */
    static final long TOCCO_MAX_MS = 800;

    private final float tolleranza;
    private float x0, y0, distanzaMax;
    private long t0, durata;
    private boolean attivo;
    private boolean valido;
    private boolean completato;

    /** @param tolleranzaMovimento quanto il dito può muoversi senza invalidare (pixel). */
    GestoPressione(float tolleranzaMovimento) {
        this.tolleranza = Math.max(1f, tolleranzaMovimento);
    }

    void inizia(float x, float y, long t) {
        x0 = x;
        y0 = y;
        t0 = t;
        distanzaMax = 0;
        durata = 0;
        attivo = true;
        valido = true;
        completato = false;
    }

    /** Aggiorna la posizione. false se il dito si è spostato troppo (la pressione non vale più). */
    boolean muovi(float x, float y) {
        if (!attivo) return valido;
        float d = (float) Math.hypot(x - x0, y - y0);
        distanzaMax = Math.max(distanzaMax, d);
        if (distanzaMax > tolleranza) valido = false;
        return valido;
    }

    /** Avanzamento da 0 a 1 all'istante t (1 = tenuto per tutto il tempo). */
    float progresso(long t) {
        if (completato) return 1f;
        if (!attivo || !valido) return 0f;
        float p = Math.min(1f, Math.max(0f, (t - t0) / (float) DURATA_MS));
        if (p >= 1f) completato = true;
        return p;
    }

    void rilascia(long t) {
        if (attivo) durata = Math.max(0, t - t0);
        attivo = false;
    }

    boolean completato() {
        return completato;
    }

    boolean spostato() {
        return !valido;
    }

    /** Dopo il rilascio: true se è stato un tocco breve e fermo. */
    boolean eTocco() {
        return !completato && valido && durata < TOCCO_MAX_MS;
    }
}
