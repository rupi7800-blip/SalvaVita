package it.salvavita.app;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Cuore dell'emergenza, senza nulla di Android: conto alla rovescia, SMS (con nuovi tentativi),
 * catena di chiamate con pausa, tempi limite. Tutto gira sul thread principale.
 * Si prova con test automatici (vedi EmergencyEngineTest).
 */
final class EmergencyEngine {

    enum Fase { RIPOSO, CONTO, CHIAMATA, PAUSA }

    static final int SECONDI_CONTO = 5;
    static final long PAUSA_MS = 10_000;            // tempo per fermare la catena tra una chiamata e l'altra
    static final long ATTESA_AVVIO_MS = 25_000;     // se la chiamata non parte, si passa alla prossima
    static final long ATTESA_ERRORE_MS = 1_000;     // se la chiamata non si può nemmeno tentare
    static final long SMS_RITENTO_MS = 20_000;
    static final int SMS_TENTATIVI_MAX = 3;
    static final long LIMITE_BASE_MS = 120_000;
    static final long LIMITE_PER_NUMERO_MS = 120_000;

    interface Ambiente {
        void programma(Runnable r, long ritardoMs);
        void annulla(Runnable r);
        /** Prova a spedire l'SMS; l'esito torna con esitoSms(). */
        void inviaSms(int sessione, String numero, String testo);
        /** true se la chiamata è stata avviata (non vuol dire che qualcuno risponda). */
        boolean chiama(String numero);
        void statoCambiato(Stato s);
        void terminato(String messaggio);
    }

    static final class Stato {
        final Fase fase;
        final int secondi;
        final int chiamataN;
        final int totale;
        final String numero;
        final int smsOk, smsFalliti, smsTotali;
        final String messaggio;

        Stato(Fase fase, int secondi, int chiamataN, int totale, String numero,
              int smsOk, int smsFalliti, int smsTotali, String messaggio) {
            this.fase = fase;
            this.secondi = secondi;
            this.chiamataN = chiamataN;
            this.totale = totale;
            this.numero = numero;
            this.smsOk = smsOk;
            this.smsFalliti = smsFalliti;
            this.smsTotali = smsTotali;
            this.messaggio = messaggio;
        }
    }

    private final Ambiente amb;
    private Fase fase = Fase.RIPOSO;
    private int sessione = 0;
    private List<String> numeri = new ArrayList<>();
    private String testo = "";
    private boolean seguiChiamate;
    private int secondi;
    private int indice = -1;
    private boolean inLinea;          // visto lo stato "in chiamata" per la chiamata corrente
    private boolean fermata;          // l'utente ha chiesto di non fare altre chiamate
    private boolean chiamateFinite;
    private int smsTotali, smsOk, smsFalliti;
    private final Map<String, Integer> tentativi = new HashMap<>();
    private final List<Runnable> ritenti = new ArrayList<>();
    private String messaggio;

    EmergencyEngine(Ambiente amb) {
        this.amb = amb;
    }

    // ---- comandi ----

    /** Avvia il conto alla rovescia. false se non si può (già in corso o nessun numero). */
    boolean avvia(List<String> elenco, String testoSms, boolean seguireChiamate) {
        if (fase != Fase.RIPOSO || elenco == null || elenco.isEmpty()) return false;
        sessione++;
        numeri = new ArrayList<>(elenco);
        testo = testoSms == null ? "" : testoSms;
        seguiChiamate = seguireChiamate;
        secondi = SECONDI_CONTO;
        indice = -1;
        inLinea = false;
        fermata = false;
        chiamateFinite = false;
        smsTotali = 0;
        smsOk = 0;
        smsFalliti = 0;
        tentativi.clear();
        ritenti.clear();
        messaggio = null;
        fase = Fase.CONTO;
        amb.programma(tick, 1000);
        notifica();
        return true;
    }

    /** Annulla durante il conto alla rovescia (falso allarme). */
    void annulla() {
        if (fase == Fase.CONTO) termina("Annullato");
    }

    /** Ferma la catena: nessuna altra chiamata (gli SMS già partiti restano). */
    void ferma() {
        if (fase == Fase.PAUSA) {
            chiamateFinite = true;
            termina("Fermato: nessun'altra chiamata");
        } else if (fase == Fase.CHIAMATA) {
            fermata = true;
            messaggio = "Dopo questa chiamata mi fermo";
            notifica();
        }
    }

    /** Qualcuno richiama (squillo) mentre siamo in pausa tra due chiamate: non lo si interrompe. */
    void squillo() {
        if (fase == Fase.PAUSA) fermaPerChiamataInArrivo();
    }

    private void fermaPerChiamataInArrivo() {
        amb.annulla(finePausa);
        chiamateFinite = true;
        fermata = true;
        fase = Fase.CHIAMATA;
        inLinea = false;
        messaggio = "Mi fermo: c'è una chiamata in corso";
        notifica();
        controllaFine();
    }

    void chiamataIniziata() {
        if (fase == Fase.PAUSA) {
            fermaPerChiamataInArrivo();   // l'utente ha risposto a una richiamata (o chiama lui)
            return;
        }
        if (fase != Fase.CHIAMATA) return;
        inLinea = true;
        amb.annulla(scadenzaAvvio);
        notifica();
    }

    void chiamataTerminata() {
        if (fase != Fase.CHIAMATA || !inLinea) return;
        inLinea = false;
        if (fermata || chiamateFinite || indice + 1 >= numeri.size()) {
            chiamateFinite = true;
            controllaFine();
            return;
        }
        fase = Fase.PAUSA;
        amb.programma(finePausa, PAUSA_MS);
        notifica();
    }

    void esitoSms(int sess, String numero, boolean ok) {
        if (sess != sessione || fase == Fase.RIPOSO) return;
        if (ok) {
            smsOk++;
        } else {
            Integer t = tentativi.get(numero);
            int fatti = t == null ? SMS_TENTATIVI_MAX : t;
            if (fatti < SMS_TENTATIVI_MAX) {
                tentativi.put(numero, fatti + 1);
                final String n = numero;
                final int s = sessione;
                Runnable r = new Runnable() {
                    @Override public void run() {
                        if (s == sessione && fase != Fase.RIPOSO) amb.inviaSms(sessione, n, testo);
                    }
                };
                ritenti.add(r);
                amb.programma(r, SMS_RITENTO_MS);
            } else {
                smsFalliti++;
            }
        }
        notifica();
        controllaFine();
    }

    Stato stato() {
        int n = (indice >= 0 && indice < numeri.size()) ? indice + 1 : Math.min(numeri.size(), Math.max(indice + 1, 0));
        String num = (indice >= 0 && indice < numeri.size()) ? numeri.get(indice) : "";
        return new Stato(fase, secondi, n, numeri.size(), num, smsOk, smsFalliti, smsTotali, messaggio);
    }

    // ---- interno ----

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (fase != Fase.CONTO) return;
            secondi--;
            if (secondi <= 0) {
                partenza();
            } else {
                notifica();
                amb.programma(this, 1000);
            }
        }
    };

    private final Runnable scadenzaAvvio = new Runnable() {
        @Override public void run() {
            if (fase == Fase.CHIAMATA && !inLinea) prossimaChiamata();
        }
    };

    private final Runnable finePausa = new Runnable() {
        @Override public void run() {
            if (fase == Fase.PAUSA) prossimaChiamata();
        }
    };

    private final Runnable limiteTotale = new Runnable() {
        @Override public void run() {
            if (fase != Fase.RIPOSO) termina("Tempo massimo raggiunto");
        }
    };

    private void partenza() {
        fase = Fase.CHIAMATA;
        amb.programma(limiteTotale, LIMITE_BASE_MS + LIMITE_PER_NUMERO_MS * numeri.size());
        for (String n : new ArrayList<>(numeri)) {
            if (Numeri.accettaSms(n)) {
                smsTotali++;
                tentativi.put(n, 1);
                amb.inviaSms(sessione, n, testo);
                if (fase == Fase.RIPOSO) return;
            }
        }
        prossimaChiamata();
    }

    private void prossimaChiamata() {
        if (fase == Fase.RIPOSO) return;
        amb.annulla(scadenzaAvvio);
        amb.annulla(finePausa);
        indice++;
        inLinea = false;
        if (fermata || indice >= numeri.size()) {
            chiamateFinite = true;
            fase = Fase.CHIAMATA;
            notifica();
            controllaFine();
            return;
        }
        fase = Fase.CHIAMATA;
        boolean avviata = amb.chiama(numeri.get(indice));
        if (fase == Fase.RIPOSO) return;
        notifica();
        if (!seguiChiamate) {
            // non posso seguire lo stato del telefono: faccio solo la prima chiamata
            chiamateFinite = true;
            controllaFine();
            return;
        }
        amb.programma(scadenzaAvvio, avviata ? ATTESA_AVVIO_MS : ATTESA_ERRORE_MS);
    }

    private void controllaFine() {
        if (fase == Fase.RIPOSO || !chiamateFinite) return;
        if (smsOk + smsFalliti < smsTotali) return;
        termina(smsFalliti > 0
                ? "Concluso, ma " + smsFalliti + (smsFalliti == 1 ? " SMS non è partito" : " SMS non sono partiti")
                : "Concluso");
    }

    private void termina(String msg) {
        if (fase == Fase.RIPOSO) return;
        amb.annulla(tick);
        amb.annulla(scadenzaAvvio);
        amb.annulla(finePausa);
        amb.annulla(limiteTotale);
        for (Runnable r : ritenti) amb.annulla(r);
        ritenti.clear();
        fase = Fase.RIPOSO;
        messaggio = msg;
        notifica();
        amb.terminato(msg);
    }

    private void notifica() {
        amb.statoCambiato(stato());
    }
}
