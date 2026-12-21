package org.example;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.junit.jupiter.api.Test;

class MailProcessorTest {

    @Test
    void extraeYDdecodificaCabeceras() {
        String subject = Base64.getEncoder().encodeToString(
            "Consulta móvil".getBytes(StandardCharsets.UTF_8)
        );
        String raw = "From: Juan Pérez <juan@example.com>\n" +
            "Subject: =?UTF-8?B?" + subject + "?=\n" +
            "X-Otro: valor\n\nCuerpo";

        assertEquals(
            "Consulta móvil",
            MailProcessor.header(raw, "Subject:")
        );
        assertEquals(
            "juan@example.com",
            MailProcessor.extractAddress(MailProcessor.header(raw, "From:"))
        );
        assertNull(MailProcessor.header(raw, "Cc:"));
    }
}
