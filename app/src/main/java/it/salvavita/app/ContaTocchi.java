package it.salvavita.app;

/**
 * Conta i tocchi brevi consecutivi: per annullare l'allarme servono 5 tocchi di fila,
 * ciascuno entro 1,5 secondi dal precedente. Nessuna dipendenza da Android (si prova con i test).
 */
final class ContaTocchi {
    static final int OBIETTIVO = 5;
    static final long FINESTRA_MS = 1_500;

    private int conteggio;
    private long ultimo;

    /**
     * Registra un tocco all'istante t. Restituisce quanti tocchi di fila ci sono (da 1 a OBIETTIVO).
     * Quando arriva a OBIETTIVO il conteggio riparte da zero e viene restituito OBIETTIVO.
     */
    int registra(long t) {
        if (conteggio == 0 || t < ultimo || t - ultimo > FINESTRA_MS) conteggio = 0;
        conteggio++;
        ultimo = t;
        int c = conteggio;
        if (c >= OBIETTIVO) conteggio = 0;
        return c;
    }

    /** Tocchi di fila in corso (0 se nessuno). */
    int attuale() {
        return conteggio;
    }

    void azzera() {
        conteggio = 0;
    }
}
