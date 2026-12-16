package it.salvavita.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class EmergencyEngineTest {

    /** Ambiente finto con orologio manuale. */
    static final class Finto implements EmergencyEngine.Ambiente {
        static final class Voce { long quando; long ordine; Runnable r; }
        long t = 0, seq = 0;
        final List<Voce> voci = new ArrayList<>();
        final List<String> sms = new ArrayList<>();
        final List<String> chiamate = new ArrayList<>();
        final List<String> fine = new ArrayList<>();
        boolean chiamaRiesce = true;
        boolean smsDaEsitare = true;
        EmergencyEngine motore;

        @Override public void programma(Runnable r, long ms) {
            Voce v = new Voce(); v.quando = t + ms; v.ordine = seq++; v.r = r; voci.add(v);
        }
        @Override public void annulla(Runnable r) {
            for (int i = voci.size() - 1; i >= 0; i--) if (voci.get(i).r == r) voci.remove(i);
        }
        @Override public void inviaSms(int sessione, String numero, String testo) {
            sms.add(numero);
        }
        @Override public boolean chiama(String numero) {
            chiamate.add(numero);
            return chiamaRiesce;
        }
        @Override public void statoCambiato(EmergencyEngine.Stato s) {}
        @Override public void terminato(String m) { fine.add(m); }

        void avanza(long ms) {
            long target = t + ms;
            while (true) {
                Voce best = null;
                for (Voce v : voci) {
                    if (v.quando <= target && (best == null || v.quando < best.quando
                            || (v.quando == best.quando && v.ordine < best.ordine))) best = v;
                }
                if (best == null) break;
                voci.remove(best);
                t = Math.max(t, best.quando);
                best.r.run();
            }
            t = target;
        }
    }

    Finto f;
    EmergencyEngine m;
    final List<String> tre = Arrays.asList("3331112222", "3334445555", "3336667777");

    @Before public void prepara() {
        f = new Finto();
        m = new EmergencyEngine(f);
        f.motore = m;
    }

    private void partiFinoAlleChiamate() {
        assertTrue(m.avvia(tre, "AIUTO", true));
        f.avanza(EmergencyEngine.SECONDI_CONTO * 1000L);
    }

    @Test public void contoAllaRovesciaPoiSmsATuttiEPrimaChiamata() {
        assertTrue(m.avvia(tre, "AIUTO", true));
        assertEquals(EmergencyEngine.Fase.CONTO, m.stato().fase);
        f.avanza(4_000);
        assertEquals(0, f.sms.size());
        assertEquals(0, f.chiamate.size());
        f.avanza(1_000);
        assertEquals(tre, f.sms);
        assertEquals(Arrays.asList("3331112222"), f.chiamate);
        assertEquals(EmergencyEngine.Fase.CHIAMATA, m.stato().fase);
    }

    @Test public void annullaDuranteIlContoNonInviaNulla() {
        m.avvia(tre, "AIUTO", true);
        f.avanza(2_000);
        m.annulla();
        f.avanza(60_000);
        assertEquals(0, f.sms.size());
        assertEquals(0, f.chiamate.size());
        assertEquals(EmergencyEngine.Fase.RIPOSO, m.stato().fase);
        assertEquals(Arrays.asList("Annullato"), f.fine);
        assertTrue(f.voci.isEmpty());
    }

    @Test public void annullaDopoLaPartenzaNonFaNulla() {
        partiFinoAlleChiamate();
        m.annulla();
        assertEquals(EmergencyEngine.Fase.CHIAMATA, m.stato().fase);
    }

    @Test public void nonSiAvviaDueVolteNeSenzaNumeri() {
        assertFalse(m.avvia(new ArrayList<String>(), "x", true));
        assertTrue(m.avvia(tre, "x", true));
        assertFalse(m.avvia(tre, "x", true));
    }

    @Test public void chiamataFinitaPausaPoiProssimoNumero() {
        partiFinoAlleChiamate();
        m.chiamataIniziata();
        f.avanza(40_000);
        m.chiamataTerminata();
        assertEquals(EmergencyEngine.Fase.PAUSA, m.stato().fase);
        f.avanza(9_000);
        assertEquals(1, f.chiamate.size());
        f.avanza(1_000);
        assertEquals(Arrays.asList("3331112222", "3334445555"), f.chiamate);
        assertEquals(EmergencyEngine.Fase.CHIAMATA, m.stato().fase);
    }

    @Test public void catenaCompletaEPoiFine() {
        partiFinoAlleChiamate();
        for (int i = 0; i < 3; i++) {
            m.chiamataIniziata();
            f.avanza(30_000);
            m.chiamataTerminata();
            f.avanza(10_000);
        }
        assertEquals(tre, f.chiamate);
        assertEquals(0, f.fine.size());
        // gli SMS non hanno ancora dato esito: non si chiude
        assertEquals(EmergencyEngine.Fase.CHIAMATA, m.stato().fase);
        for (String n : tre) m.esitoSms(1, n, true);
        assertEquals(EmergencyEngine.Fase.RIPOSO, m.stato().fase);
        assertEquals(Arrays.asList("Concluso"), f.fine);
        assertTrue(f.voci.isEmpty());
    }

    @Test public void chiamataCheNonParteMaiSiPassaAlProssimo() {
        partiFinoAlleChiamate();
        f.avanza(24_000);
        assertEquals(1, f.chiamate.size());
        f.avanza(1_000);
        assertEquals(2, f.chiamate.size());
    }

    @Test public void chiamataImpossibileSiPassaSubitoAlProssimo() {
        f.chiamaRiesce = false;
        partiFinoAlleChiamate();
        f.avanza(1_000);
        assertEquals(2, f.chiamate.size());
        f.avanza(1_000);
        assertEquals(3, f.chiamate.size());
        f.avanza(1_000);
        for (String n : tre) m.esitoSms(1, n, true);
        assertEquals(EmergencyEngine.Fase.RIPOSO, m.stato().fase);
    }

    @Test public void fermaDuranteLaPausaTermina() {
        partiFinoAlleChiamate();
        m.chiamataIniziata();
        m.chiamataTerminata();
        assertEquals(EmergencyEngine.Fase.PAUSA, m.stato().fase);
        for (String n : tre) m.esitoSms(1, n, true);
        m.ferma();
        assertEquals(EmergencyEngine.Fase.RIPOSO, m.stato().fase);
        f.avanza(120_000);
        assertEquals(1, f.chiamate.size());
        assertTrue(f.voci.isEmpty());
    }

    @Test public void fermaDuranteLaChiamataBloccaLeSuccessive() {
        partiFinoAlleChiamate();
        m.chiamataIniziata();
        m.ferma();
        assertEquals(EmergencyEngine.Fase.CHIAMATA, m.stato().fase);
        m.chiamataTerminata();
        for (String n : tre) m.esitoSms(1, n, true);
        f.avanza(120_000);
        assertEquals(1, f.chiamate.size());
        assertEquals(EmergencyEngine.Fase.RIPOSO, m.stato().fase);
    }

    @Test public void fermaMentreComponeNonChiamaAltri() {
        partiFinoAlleChiamate();
        m.ferma();
        f.avanza(30_000);
        assertEquals(1, f.chiamate.size());
        for (String n : tre) m.esitoSms(1, n, true);
        assertEquals(EmergencyEngine.Fase.RIPOSO, m.stato().fase);
    }

    @Test public void smsFallitoVieneRiprovatoPoiContatoComeFallito() {
        m.avvia(Arrays.asList("3331112222"), "AIUTO", true);
        f.avanza(5_000);
        assertEquals(1, f.sms.size());
        m.esitoSms(1, "3331112222", false);
        f.avanza(20_000);
        assertEquals(2, f.sms.size());
        m.esitoSms(1, "3331112222", false);
        f.avanza(20_000);
        assertEquals(3, f.sms.size());
        m.esitoSms(1, "3331112222", false);
        // terza volta fallito: nessun altro tentativo
        f.avanza(60_000);
        assertEquals(3, f.sms.size());
        assertEquals(1, m.stato().smsFalliti);
        m.chiamataIniziata();
        m.chiamataTerminata();
        assertEquals(EmergencyEngine.Fase.RIPOSO, m.stato().fase);
        assertTrue(f.fine.get(0).contains("non è partito"));
    }

    @Test public void smsRiuscitoAlSecondoTentativo() {
        m.avvia(Arrays.asList("3331112222"), "AIUTO", true);
        f.avanza(5_000);
        m.esitoSms(1, "3331112222", false);
        f.avanza(20_000);
        m.esitoSms(1, "3331112222", true);
        assertEquals(1, m.stato().smsOk);
        assertEquals(0, m.stato().smsFalliti);
    }

    @Test public void numeriCortiComeCentododiciSoloChiamata() {
        m.avvia(Arrays.asList("112", "3331112222"), "AIUTO", true);
        f.avanza(5_000);
        assertEquals(Arrays.asList("3331112222"), f.sms);
        assertEquals(Arrays.asList("112"), f.chiamate);
        assertEquals(1, m.stato().smsTotali);
    }

    @Test public void senzaPoterSeguireLeChiamateSiFaSoloLaPrima() {
        m.avvia(tre, "AIUTO", false);
        f.avanza(5_000);
        for (String n : tre) m.esitoSms(1, n, true);
        assertEquals(Arrays.asList("3331112222"), f.chiamate);
        assertEquals(EmergencyEngine.Fase.RIPOSO, m.stato().fase);
        f.avanza(300_000);
        assertEquals(1, f.chiamate.size());
    }

    @Test public void esitoDiUnaSessioneVecchiaSiIgnora() {
        m.avvia(Arrays.asList("3331112222"), "AIUTO", true);
        m.annulla();
        m.avvia(Arrays.asList("3331112222"), "AIUTO", true);
        f.avanza(5_000);
        m.esitoSms(1, "3331112222", true);   // sessione 1, vecchia
        assertEquals(0, m.stato().smsOk);
        m.esitoSms(2, "3331112222", true);
        assertEquals(1, m.stato().smsOk);
    }

    @Test public void limiteDiTempoChiudeSempre() {
        m.avvia(Arrays.asList("3331112222"), "AIUTO", true);
        f.avanza(5_000);
        // nessun esito SMS e nessuna chiamata concludono mai: scatta il limite
        f.avanza(EmergencyEngine.LIMITE_BASE_MS + EmergencyEngine.LIMITE_PER_NUMERO_MS + 1_000);
        assertEquals(EmergencyEngine.Fase.RIPOSO, m.stato().fase);
        assertEquals(Arrays.asList("Tempo massimo raggiunto"), f.fine);
        assertTrue(f.voci.isEmpty());
    }

    @Test public void siPuoRiavviareDopoLaFine() {
        m.avvia(Arrays.asList("3331112222"), "AIUTO", true);
        m.annulla();
        assertTrue(m.avvia(Arrays.asList("3331112222"), "AIUTO", true));
        f.avanza(5_000);
        assertEquals(1, f.sms.size());
    }

    @Test public void richiamataDuranteLaPausaFermaLaCatena() {
        partiFinoAlleChiamate();
        m.chiamataIniziata();
        m.chiamataTerminata();
        assertEquals(EmergencyEngine.Fase.PAUSA, m.stato().fase);
        m.squillo();                       // un contatto richiama
        f.avanza(60_000);
        assertEquals(1, f.chiamate.size());  // nessuna nuova chiamata sopra quella in arrivo
        for (String n : tre) m.esitoSms(1, n, true);
        assertEquals(EmergencyEngine.Fase.RIPOSO, m.stato().fase);
        assertTrue(f.voci.isEmpty());
    }

    @Test public void rispostaARichiamataInPausaFermaLaCatena() {
        partiFinoAlleChiamate();
        m.chiamataIniziata();
        m.chiamataTerminata();
        m.chiamataIniziata();              // l'utente risponde (OFFHOOK) senza squillo visto
        f.avanza(60_000);
        assertEquals(1, f.chiamate.size());
    }

    @Test public void richiamataConSmsInSospesoNonRiavviaLaCatena() {
        partiFinoAlleChiamate();
        m.chiamataIniziata();
        m.chiamataTerminata();
        m.squillo();                       // richiamata, SMS ancora senza esito
        m.chiamataIniziata();              // l'utente risponde
        m.chiamataTerminata();             // riaggancia
        f.avanza(120_000);
        assertEquals(1, f.chiamate.size());  // nessuna nuova chiamata
        for (String n : tre) m.esitoSms(1, n, true);
        assertEquals(EmergencyEngine.Fase.RIPOSO, m.stato().fase);
    }

    @Test public void squilloFuoriPausaNonFaNulla() {
        partiFinoAlleChiamate();
        m.squillo();
        assertEquals(EmergencyEngine.Fase.CHIAMATA, m.stato().fase);
        f.avanza(25_000);
        assertEquals(2, f.chiamate.size());
    }

    @Test public void eventiTelefonoFuoriFaseSiIgnorano() {
        m.chiamataIniziata();
        m.chiamataTerminata();
        m.ferma();
        m.annulla();
        m.esitoSms(1, "x", true);
        assertEquals(EmergencyEngine.Fase.RIPOSO, m.stato().fase);
        assertEquals(0, f.fine.size());
    }
}
