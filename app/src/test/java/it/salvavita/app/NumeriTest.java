package it.salvavita.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class NumeriTest {
    @Test public void pulisce() {
        assertEquals("+393331234567", Numeri.normalizza(" +39 333-123.4567 "));
        assertEquals("0332123456", Numeri.normalizza("(0332) 123456"));
        assertEquals("112", Numeri.normalizza("112"));
    }

    @Test public void rifiutaInvalidi() {
        assertEquals("", Numeri.normalizza(null));
        assertEquals("", Numeri.normalizza(""));
        assertEquals("", Numeri.normalizza("12"));
        assertEquals("", Numeri.normalizza("mamma"));
        assertEquals("", Numeri.normalizza("333+123456"));
        assertEquals("", Numeri.normalizza("123456789012345678901"));
    }

    @Test public void smsSoloSeNumeroLungo() {
        assertFalse(Numeri.accettaSms("112"));
        assertTrue(Numeri.accettaSms("3331234567"));
    }
}
