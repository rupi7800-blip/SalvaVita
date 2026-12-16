package it.salvavita.app;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class ContaTocchiTest {

    @Test public void cinqueTocchiDiFilaRaggiungonoLObiettivo() {
        ContaTocchi c = new ContaTocchi();
        assertEquals(1, c.registra(0));
        assertEquals(2, c.registra(300));
        assertEquals(3, c.registra(600));
        assertEquals(4, c.registra(900));
        assertEquals(ContaTocchi.OBIETTIVO, c.registra(1_200));
        assertEquals(0, c.attuale());     // riparte da zero
    }

    @Test public void quattroNonBastano() {
        ContaTocchi c = new ContaTocchi();
        for (int i = 0; i < 4; i++) assertEquals(i + 1, c.registra(i * 400L));
        assertEquals(4, c.attuale());
    }

    @Test public void unaPausaTroppoLungaRiparteDaUno() {
        ContaTocchi c = new ContaTocchi();
        c.registra(0);
        c.registra(300);
        c.registra(600);
        assertEquals(1, c.registra(600 + ContaTocchi.FINESTRA_MS + 1));
        assertEquals(1, c.attuale());
    }

    @Test public void alLimiteDellaFinestraVaBene() {
        ContaTocchi c = new ContaTocchi();
        c.registra(0);
        assertEquals(2, c.registra(ContaTocchi.FINESTRA_MS));
    }

    @Test public void quattroPoiPausaPoiQuattroNonRaggiungeMai() {
        ContaTocchi c = new ContaTocchi();
        for (int i = 0; i < 4; i++) c.registra(i * 200L);
        long dopo = 10_000;
        for (int i = 0; i < 4; i++) assertEquals(i + 1, c.registra(dopo + i * 200L));
    }

    @Test public void azzeraTutto() {
        ContaTocchi c = new ContaTocchi();
        c.registra(0);
        c.registra(100);
        c.azzera();
        assertEquals(0, c.attuale());
        assertEquals(1, c.registra(200));
    }

    @Test public void tempoAllIndietroRiparte() {
        ContaTocchi c = new ContaTocchi();
        c.registra(5_000);
        assertEquals(1, c.registra(1_000));
    }

    @Test public void dopoLObiettivoSiPuoRicominciare() {
        ContaTocchi c = new ContaTocchi();
        for (int i = 0; i < 5; i++) c.registra(i * 100L);
        assertEquals(1, c.registra(600));
    }
}
