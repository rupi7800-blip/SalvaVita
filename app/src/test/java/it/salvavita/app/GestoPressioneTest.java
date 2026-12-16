package it.salvavita.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class GestoPressioneTest {

    @Test public void contattoTreSecondiCompleta() {
        GestoPressione g = new GestoPressione();
        g.inizia(1_000);
        assertEquals(0f, g.progresso(1_000), 0.001f);
        assertEquals(0.5f, g.progresso(2_500), 0.001f);
        assertFalse(g.completato());
        assertEquals(1f, g.progresso(4_000), 0.001f);
        assertTrue(g.completato());
    }

    @Test public void duemilanovecentoNonBasta() {
        GestoPressione g = new GestoPressione();
        g.inizia(0);
        assertTrue(g.progresso(2_900) < 1f);
        g.rilascia(2_900);
        assertFalse(g.completato());
        assertFalse(g.eTocco());     // contatto lungo ma interrotto: non è un tocco breve
    }

    @Test public void toccoBreveESiRiconosce() {
        GestoPressione g = new GestoPressione();
        g.inizia(0);
        g.rilascia(150);
        assertTrue(g.eTocco());
        assertFalse(g.completato());
    }

    @Test public void contattoDiUnSecondoNonEUnTocco() {
        GestoPressione g = new GestoPressione();
        g.inizia(0);
        g.rilascia(1_000);
        assertFalse(g.eTocco());
    }

    @Test public void dopoIlCompletamentoRestaCompleto() {
        GestoPressione g = new GestoPressione();
        g.inizia(0);
        g.progresso(3_000);
        g.rilascia(3_200);
        assertTrue(g.completato());
        assertFalse(g.eTocco());
        assertEquals(1f, g.progresso(9_000), 0.001f);
    }

    @Test public void rilasciatoNonAvanzaPiu() {
        GestoPressione g = new GestoPressione();
        g.inizia(0);
        g.rilascia(1_000);
        assertEquals(0f, g.progresso(5_000), 0.001f);
        assertFalse(g.completato());
    }

    @Test public void riinizioAzzeraTutto() {
        GestoPressione g = new GestoPressione();
        g.inizia(0);
        g.progresso(3_000);
        g.rilascia(3_100);
        g.inizia(10_000);
        assertFalse(g.completato());
        assertEquals(0.5f, g.progresso(11_500), 0.001f);
    }

    @Test public void tempoAllIndietroNonDaValoriStrani() {
        GestoPressione g = new GestoPressione();
        g.inizia(5_000);
        assertEquals(0f, g.progresso(4_000), 0.001f);
    }
}
