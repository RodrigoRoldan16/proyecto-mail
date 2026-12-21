package org.example;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class Cu8CommandsTest {

    private CommandDispatcher dispatcher;

    @BeforeEach
    void setUp() {
        dispatcher = new CommandDispatcher();
        Cu8Commands.register(dispatcher, 500, 5_000);
    }

    @Test
    void validaFechasTipoYRango() {
        assertRechazado("REPING[\"2026-13-01\",\"2026-11-30\"]", "inválida");
        assertRechazado("REPING[\"2026-11-30\",\"2026-11-01\"]", "posterior");
        assertRechazado("REPING[\"2026-01-01\",\"2027-01-02\"]", "366 días");
        assertRechazado("REPING[\"2026-11-01\"]", "requiere 2 parámetros");
        assertRechazado("EXPREP[\"noexiste\",\"2026-11-01\",\"2026-11-30\"]",
            "Tipo de reporte no válido");
        assertRechazado("EXPREP[\"ingresos\",\"2026-11-01\"]", "requiere tipo, desde y hasta");
        assertRechazado("REPSTOCK[\"todo\"]", "acepta únicamente");
    }

    @Test
    void reporteDeStockUsaProductosYLotes() {
        String html = dispatcher.dispatch("REPSTOCK[\"*\"]", stockDb());
        assertFalse(html.contains("Error de"), html);
        assertTrue(html.contains("ANEST-LIDO"), "No muestra el producto de prueba");
        assertTrue(html.contains("BAJO"), "No marca el stock bajo");
        assertTrue(html.contains("2027-07-20"), "No muestra el vencimiento");
    }

    @Test
    void expresAdjuntaCsvConCabeceraYDatos() {
        CommandDispatcher.CommandResult result = dispatcher.dispatchWithResult(
            "EXPREP[\"ingresos\",\"2026-11-01\",\"2026-11-30\"]", incomeDb()
        );
        assertEquals(1, result.attachments().size());
        SMTPSend.Attachment attachment = result.attachments().get(0);
        assertEquals("reporte_ingresos_2026-11-01_2026-11-30.csv", attachment.filename());
        String csv = new String(attachment.data(), StandardCharsets.UTF_8);
        assertTrue(csv.startsWith("\uFEFFdia;tipo;pagos;total\r\n"), csv);
        assertTrue(csv.contains("2026-11-20;cuota;3;1700.00"), csv);
        assertTrue(result.html().contains("Vista previa"));
    }

    @Test
    void losComandosSinAdjuntoSiguenDevolviendoSoloHtml() {
        CommandDispatcher.CommandResult result = dispatcher.dispatchWithResult(
            "REPSTOCK[\"*\"]", stockDb()
        );
        assertTrue(result.attachments().isEmpty());
        assertTrue(result.html().contains("<!DOCTYPE html>"));
    }

    private void assertRechazado(String subject, String expected) {
        CommandDispatcher.CommandResult result = dispatcher.dispatchWithResult(subject, null);
        assertTrue(result.html().contains("Error de validación"), subject + ": " + expected);
        assertTrue(result.html().contains(expected), subject + ": " + expected);
        assertTrue(result.attachments().isEmpty());
    }

    private static DataBase stockDb() {
        return new DataBase(Config.fromEnvironment()) {
            @Override
            public SqlResult query(String sql, Object... params) {
                assertTrue(sql.contains("FROM products p"), sql);
                return new SqlResult(
                    List.of("sku", "producto", "stock", "minimo", "estado",
                            "lotes", "proximo_vencimiento", "por_vencer"),
                    List.of(List.of("ANEST-LIDO", "Anestesia lidocaína 2%", "5", "20",
                                    "BAJO", "1", "2027-07-20", "0"))
                );
            }
        };
    }

    private static DataBase incomeDb() {
        return new DataBase(Config.fromEnvironment()) {
            @Override
            public SqlResult query(String sql, Object... params) {
                assertTrue(sql.contains("FROM payments"), sql);
                return new SqlResult(
                    List.of("dia", "tipo", "pagos", "total"),
                    List.of(List.of("2026-11-20", "cuota", "3", "1700.00"))
                );
            }
        };
    }
}
