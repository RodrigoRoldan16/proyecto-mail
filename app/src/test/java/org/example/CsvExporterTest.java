package org.example;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class CsvExporterTest {

    @Test
    void separaConPuntoYComillaYEscapeaComillas() {
        SqlResult result = new SqlResult(
            List.of("producto", "detalle"),
            List.of(List.of("Resina A2", "color; claro"),
                    List.of("Gasas \"estériles\"", "pack 10"))
        );
        String csv = new String(CsvExporter.toCsv(result), StandardCharsets.UTF_8);
        assertEquals(
            "producto;detalle\r\n" +
            "Resina A2;\"color; claro\"\r\n" +
            "\"Gasas \"\"estériles\"\"\";pack 10\r\n",
            csv
        );
    }

    @Test
    void nombraElAdjuntoConElTipoYElRango() {
        SMTPSend.Attachment attachment = CsvExporter.attachment(
            "pacientes", LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30),
            new SqlResult(List.of("fecha"), List.of())
        );
        assertEquals("reporte_pacientes_2026-11-01_2026-11-30.csv", attachment.filename());
        assertTrue(attachment.mimeType().startsWith("text/csv"));
    }
}
