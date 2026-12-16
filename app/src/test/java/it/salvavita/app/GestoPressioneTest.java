package it.salvavita.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class GestoPressioneTest {
    private static final float TOLL = 100f;

    private GestoPressione nuovo() {
        return new GestoPressione(TOLL);
    }

    @Test public void tenutoTreSecondiCompleta() {
        GestoPressione g = nuovo();
        g.inizia(500, 800, 1_000);
        assertEquals(0f, g.progresso(1_000), 0.001f);
        assertEquals(0.5f, g.progresso(2_500), 0.001f);
        assertFalse(g.completato());
        assertEquals(1f, g.progresso(4_000), 0.001f);
        assertTrue(g.completato());
    }

    @Test public void duemilanovecentoNonBasta() {
        GestoPressione g = nuovo();
        g.inizia(0, 0, 0);
        assertTrue(g.progresso(2_900) < 1f);
        assertFalse(g.completato());
        g.rilascia(2_900);
        assertFalse(g.completato());
        assertFalse(g.eTocco());     // non è un tocco breve: è una pressione interrotta
    }

    @Test public void piccoloTremoloDelDitoVaBene() {
        GestoPressione g = nuovo();
        g.inizia(500, 800, 0);
        assertTrue(g.muovi(520, 790));
        assertTrue(g.muovi(480, 830));
        assertEquals(1f, g.progresso(3_100), 0.001f);
        assertTrue(g.completato());
    }

    @Test public void dittoCheSiSpostaTroppoInvalida() {
        GestoPressione g = nuovo();
        g.inizia(500, 800, 0);
        assertFalse(g.muovi(700, 800));
        assertTrue(g.spostato());
        assertEquals(0f, g.progresso(3_500), 0.001f);
        assertFalse(g.completato());
        // tornare indietro non lo riabilita
        assertFalse(g.muovi(500, 800));
        assertEquals(0f, g.progresso(5_000), 0.001f);
    }

    @Test public void toccoBreveESiRiconosce() {
        GestoPressione g = nuovo();
        g.inizia(300, 300, 0);
        g.rilascia(150);
        assertTrue(g.eTocco());
        assertFalse(g.completato());
    }

    @Test public void pressioneDiUnSecondoNonEUnTocco() {
        GestoPressione g = nuovo();
        g.inizia(300, 300, 0);
        g.progresso(1_000);
        g.rilascia(1_000);
        assertFalse(g.eTocco());
        assertFalse(g.completato());
    }

    @Test public void dopoIlCompletamentoRestaCompleto() {
        GestoPressione g = nuovo();
        g.inizia(0, 0, 0);
        g.progresso(3_000);
        g.rilascia(3_200);
        assertTrue(g.completato());
        assertFalse(g.eTocco());
        assertEquals(1f, g.progresso(9_000), 0.001f);
    }

    @Test public void riinizioAzzeraTutto() {
        GestoPressione g = nuovo();
        g.inizia(0, 0, 0);
        g.muovi(900, 900);
        g.inizia(10, 10, 10_000);
        assertFalse(g.spostato());
        assertFalse(g.completato());
        assertEquals(0.5f, g.progresso(11_500), 0.001f);
    }

    @Test public void tempoAllIndietroNonDaValoriStrani() {
        GestoPressione g = nuovo();
        g.inizia(0, 0, 5_000);
        assertEquals(0f, g.progresso(4_000), 0.001f);
    }

    @Test public void tolleranzaZeroNonDaProblemi() {
        GestoPressione g = new GestoPressione(0f);
        g.inizia(0, 0, 0);
        assertTrue(g.muovi(0, 0));
        assertEquals(1f, g.progresso(3_000), 0.001f);
    }
}
