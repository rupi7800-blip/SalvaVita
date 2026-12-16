package it.salvavita.app;

/**
 * Riconosce il "tocco mantenuto": lo schermo resta toccato, senza interruzioni, per 3 secondi.
 * Non importa con quante dita, dove, né se si muovono (nel panico si appoggia la mano come capita):
 * conta solo che il contatto non si interrompa. Nessuna dipendenza da Android (si prova con i test).
 */
final class GestoPressione {
    static final long DURATA_MS = 3_000;
    /** Un contatto più breve di questo è un "tocco semplice". */
    static final long TOCCO_MAX_MS = 800;

    private long t0, durata;
    private boolean attivo;
    private boolean completato;

    /** Il primo dito si appoggia (contatto iniziato). */
    void inizia(long t) {
        t0 = t;
        durata = 0;
        attivo = true;
        completato = false;
    }

    /** Avanzamento da 0 a 1 all'istante t (1 = contatto tenuto per tutto il tempo). */
    float progresso(long t) {
        if (completato) return 1f;
        if (!attivo) return 0f;
        float p = Math.min(1f, Math.max(0f, (t - t0) / (float) DURATA_MS));
        if (p >= 1f) completato = true;
        return p;
    }

    /** L'ultimo dito si stacca (contatto finito). */
    void rilascia(long t) {
        if (attivo) durata = Math.max(0, t - t0);
        attivo = false;
    }

    boolean completato() {
        return completato;
    }

    /** Dopo il rilascio: true se è stato un contatto breve. */
    boolean eTocco() {
        return !completato && durata < TOCCO_MAX_MS;
    }
}
