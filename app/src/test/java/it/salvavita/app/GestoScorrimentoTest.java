package it.salvavita.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class GestoScorrimentoTest {
    private static final float L = 1000f;    // larghezza schermo
    private static final float SLOP = 20f;

    private GestoScorrimento nuovo() {
        return new GestoScorrimento(L, SLOP);
    }

    @Test public void strisciataLungaOrizzontaleCompleta() {
        GestoScorrimento g = nuovo();
        g.inizia(100, 500, 0);
        assertEquals(0f, g.muovi(100, 500, 10), 0.001f);
        float meta = g.muovi(100 + 275, 510, 200);       // metà strada (soglia = 550 px)
        assertEquals(0.5f, meta, 0.01f);
        assertFalse(g.completato());
        assertEquals(1f, g.muovi(100 + 560, 520, 400), 0.001f);
        assertTrue(g.completato());
        assertFalse(g.eTocco());
    }

    @Test public void valeAncheDaDestraASinistra() {
        GestoScorrimento g = nuovo();
        g.inizia(900, 500, 0);
        assertEquals(1f, g.muovi(300, 505, 300), 0.001f);
        assertTrue(g.completato());
    }

    @Test public void troppoCortaNonCompleta() {
        GestoScorrimento g = nuovo();
        g.inizia(100, 500, 0);
        float p = g.muovi(400, 500, 300);
        assertTrue(p < 1f);
        assertFalse(g.completato());
        assertFalse(g.eTocco());
    }

    @Test public void troppoInclinataNonCompleta() {
        GestoScorrimento g = nuovo();
        g.inizia(100, 100, 0);
        assertEquals(0f, g.muovi(700, 700, 300), 0.001f);   // diagonale a 45°
        assertFalse(g.completato());
    }

    @Test public void troppoLentaNonCompleta() {
        GestoScorrimento g = nuovo();
        g.inizia(100, 500, 0);
        g.muovi(300, 500, 1000);
        assertEquals(0f, g.muovi(700, 500, GestoScorrimento.DURATA_MAX_MS + 1), 0.001f);
        assertFalse(g.completato());
        // anche se poi arriva in fondo, resta non valida
        assertEquals(0f, g.muovi(900, 500, GestoScorrimento.DURATA_MAX_MS + 100), 0.001f);
        assertFalse(g.completato());
        assertTrue(g.scaduto());
    }

    @Test public void toccoSempliceESiRiconosce() {
        GestoScorrimento g = nuovo();
        g.inizia(300, 300, 0);
        g.muovi(305, 302, 50);
        assertTrue(g.eTocco());
        assertFalse(g.completato());
    }

    @Test public void dopoIlCompletamentoRestaCompletatoEUnaVolta() {
        GestoScorrimento g = nuovo();
        g.inizia(0, 500, 0);
        assertEquals(1f, g.muovi(700, 500, 100), 0.001f);
        assertEquals(1f, g.muovi(50, 500, 200), 0.001f);   // tornare indietro non lo annulla
        assertTrue(g.completato());
    }

    @Test public void riinizioAzzeraTutto() {
        GestoScorrimento g = nuovo();
        g.inizia(0, 500, 0);
        g.muovi(700, 500, 100);
        g.inizia(0, 500, 10_000);
        assertFalse(g.completato());
        assertEquals(0f, g.muovi(0, 500, 10_010), 0.001f);
    }

    @Test public void schermoStrettoNonDivideperZero() {
        GestoScorrimento g = new GestoScorrimento(0f, 0f);
        g.inizia(0, 0, 0);
        assertEquals(1f, g.muovi(5, 0, 10), 0.001f);
    }
}
