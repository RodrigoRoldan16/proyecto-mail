package org.example;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Pruebas del enmascaramiento compartido por logs y auditoría. */
class RedactionTest {

    @Test
    void redactaParametrosDeAsuntoCorreosYNumerosLargos() {
        assertEquals("VERPAC[\"***\"]", Log.redact("VERPAC[\"4\"]"));
        String log = Log.redact("from=juan@example.com tel=70012345");
        assertFalse(log.contains("juan@example.com"), log);
        assertFalse(log.contains("70012345"), log);
    }

    @Test
    void enmascaraSecretosDeCualquierTipoSinPerderOtrosDatos() {
        String json = "{\"token\":12345,\"password\":\"abc\",\"secret\":null," +
            "\"status\":\"pagado\"}";
        String safe = Redaction.json(json);
        assertFalse(safe.contains("12345"), safe);
        assertFalse(safe.contains("abc"), safe);
        assertFalse(safe.contains("null"), safe);
        assertTrue(safe.contains("pagado"), safe);
        assertTrue(safe.contains("\"token\":\"***\""), safe);
    }

    @Test
    void conservaNumerosNegativosCortos() {
        assertEquals("-150.00", Redaction.basic("-150.00"));
    }
}
