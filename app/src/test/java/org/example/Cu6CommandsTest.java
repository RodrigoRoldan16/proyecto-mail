package org.example;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Pruebas de la fase de solo lectura de CU6. */
class Cu6CommandsTest {

    private CommandDispatcher dispatcher;

    @BeforeEach
    void setUp() {
        dispatcher = new CommandDispatcher();
        Cu6Commands.register(dispatcher, 500);
    }

    @Test
    void validaParametrosYFiltros() {
        assertRechazado("LISVENTA[\"x\"]", "Uso: LISVENTA");
        assertRechazado("VERVENTA[\"abc\"]", "id de la venta inválido");
        assertRechazado("LISPG[\"status\",\"invalido\"]", "Estado de pago inválido");
        assertRechazado("LISPG[\"2026-13-01\",\"2026-13-02\"]", "inválida");
        assertRechazado("LISPG[\"1\"]", "Uso: LISPG");
        assertRechazado("VERPG[\"0\"]", "id del pago inválido");
        assertRechazado("LISCMP[\"2026-11-20\"]", "Uso: LISCMP");
        assertRechazado("VERCOMP[\"abc\"]", "id del comprobante inválido");
        assertRechazado("LISPLANP[\"abc\"]", "patient_id inválido");
        assertRechazado("VERPLANP[\"1\",\"2\"]", "Uso: VERPLANP");
    }

    @Test
    void listaVentasConRangoLigado() {
        FakeCu6Db db = new FakeCu6Db();

        String html = dispatcher.dispatch(
            "LISVENTA[\"2026-11-01\",\"2026-11-30\"]", db
        );

        assertFalse(html.contains("Error de"), html);
        assertTrue(html.contains("Ventas del 2026-11-01 a 2026-11-30"), html);
        assertTrue(html.contains("VEN-0001"), html);
        assertTrue(db.sql.get().contains("ps.sold_at >= ?"), db.sql.get());
        assertEquals(3, db.params.get().size(), "Faltan los límites del rango");
    }

    @Test
    void verVentaRecalculaElSubtotal() {
        FakeCu6Db db = new FakeCu6Db();

        String html = dispatcher.dispatch("VERVENTA[\"1\"]", db);

        assertFalse(html.contains("Error de"), html);
        assertTrue(html.contains("Venta VEN-0001"), html);
        assertTrue(html.contains("Productos de la venta"), html);
        assertTrue(html.contains("subtotal calculado: 150.00"), html);
        assertTrue(html.contains("Ibuprofeno 400 mg"), html);
        assertTrue(db.sql.get().contains("si.pharmacy_sale_id = ?"), db.sql.get());
    }

    @Test
    void listaPagosPorEstadoYPorRango() {
        FakeCu6Db db = new FakeCu6Db();

        String porEstado = dispatcher.dispatch("LISPG[\"status\",\"pendiente\"]", db);
        assertFalse(porEstado.contains("Error de"), porEstado);
        assertTrue(porEstado.contains("Pagos en estado pendiente"), porEstado);
        assertTrue(db.sql.get().contains("pg.status = ?"), db.sql.get());
        assertTrue(db.params.get().contains("pendiente"), "No ligó el estado");

        String porRango = dispatcher.dispatch(
            "LISPG[\"2026-11-01\",\"2026-11-30\"]", db
        );
        assertFalse(porRango.contains("Error de"), porRango);
        assertTrue(porRango.contains("Pagos del 2026-11-01 a 2026-11-30"), porRango);
        assertTrue(db.sql.get().contains("pg.created_at >= ?"), db.sql.get());
        assertEquals(3, db.params.get().size(), "Faltan los límites del rango");
    }

    @Test
    void verPagoMuestraTransaccionesSinDatosSensibles() {
        FakeCu6Db db = new FakeCu6Db();

        String html = dispatcher.dispatch("VERPG[\"1\"]", db);

        assertFalse(html.contains("Error de"), html);
        assertTrue(html.contains("Pago PAY-0001"), html);
        assertTrue(html.contains("Transacciones de pasarela"), html);
        assertTrue(html.contains("TX-001"), html);
        assertFalse(html.contains("qr_payload"), html);
        assertFalse(html.contains("gateway_response"), html);
        assertFalse(db.allSql.get().contains("qr_payload"), db.allSql.get());
        assertFalse(db.allSql.get().contains("gateway_response"), db.allSql.get());
    }

    @Test
    void listaYVeComprobanteSinExponerElQr() {
        FakeCu6Db db = new FakeCu6Db();

        String listado = dispatcher.dispatch(
            "LISCMP[\"2026-11-01\",\"2026-11-30\"]", db
        );
        assertFalse(listado.contains("Error de"), listado);
        assertTrue(listado.contains("Comprobantes del 2026-11-01 a 2026-11-30"), listado);
        assertTrue(db.sql.get().contains("rc.issued_at >= ?"), db.sql.get());

        String detalle = dispatcher.dispatch("VERCOMP[\"1\"]", db);
        assertFalse(detalle.contains("Error de"), detalle);
        assertTrue(detalle.contains("Comprobante REC-0001"), detalle);
        assertTrue(detalle.contains("<th>Cliente</th><td>María López</td>"), detalle);
        assertTrue(detalle.contains("<th>Pago</th><td>PAY-0001</td>"), detalle);
        assertTrue(detalle.contains("<th>Venta</th><td>VEN-0001</td>"), detalle);
        assertFalse(db.allSql.get().contains("qr_data"), db.allSql.get());
        assertFalse(detalle.contains("qr_data"), detalle);
    }

    @Test
    void listaYVePlanDePagoConSusCuotas() {
        FakeCu6Db db = new FakeCu6Db();

        String listado = dispatcher.dispatch("LISPLANP[\"1\"]", db);
        assertFalse(listado.contains("Error de"), listado);
        assertTrue(listado.contains("Planes de pago de PAC-0001"), listado);
        assertTrue(db.sql.get().contains("pp.patient_id = ?"), db.sql.get());
        assertTrue(db.params.get().contains(1L), "No ligó el patient_id");

        String detalle = dispatcher.dispatch("VERPLANP[\"1\"]", db);
        assertFalse(detalle.contains("Error de"), detalle);
        assertTrue(detalle.contains("Cuotas del plan"), detalle);
        assertTrue(detalle.contains("pagado calculado: 1700.00"), detalle);
        assertTrue(detalle.contains("TP-0001"), detalle);
        assertTrue(detalle.contains("2027-01-20"), detalle);
    }

    @Test
    void ningunComandoEscribeNiConsultaCamposSensibles() {
        FakeCu6Db db = new FakeCu6Db();
        String[] subjects = {
            "LISVENTA[\"*\"]", "VERVENTA[\"1\"]", "LISPG[\"*\"]", "VERPG[\"1\"]",
            "LISCMP[\"*\"]", "VERCOMP[\"1\"]", "LISPLANP[\"1\"]", "VERPLANP[\"1\"]"
        };

        for (String subject : subjects) {
            String html = dispatcher.dispatch(subject, db);
            assertFalse(html.contains("Error de"), subject + ": " + html);
        }

        assertTrue(db.consultas.get() >= subjects.length, "No se ejecutaron consultas");
        assertEquals(0, db.escrituras.get(), "CU6 no debe escribir");
        String sql = db.allSql.get().toLowerCase(Locale.ROOT);
        for (String field : List.of(
            "token", "qr_payload", "qr_data", "gateway_response", "request", "response"
        )) {
            assertFalse(sql.contains(field), "Se consultó el campo sensible " + field);
        }
    }

    private void assertRechazado(String subject, String expected) {
        String html = dispatcher.dispatch(subject, null);
        assertTrue(html.contains("Error de validación"), subject);
        assertTrue(html.contains(expected), subject + " → " + expected);
    }

    /** BD falsa con una fila representativa por cada consulta de CU6. */
    private static final class FakeCu6Db extends DataBase {

        private final AtomicReference<String> sql = new AtomicReference<>();
        private final AtomicReference<List<Object>> params = new AtomicReference<>();
        private final AtomicReference<String> allSql = new AtomicReference<>("");
        private final AtomicInteger consultas = new AtomicInteger();
        private final AtomicInteger escrituras = new AtomicInteger();

        private FakeCu6Db() {
            super(Config.fromEnvironment());
        }

        @Override
        public SqlResult query(String consulta, Object... valores) throws SQLException {
            consultas.incrementAndGet();
            sql.set(consulta);
            params.set(Arrays.asList(valores));
            allSql.set(allSql.get() + "\n" + consulta);

            if (consulta.contains("FROM pharmacy_sale_items si")) {
                return new SqlResult(
                    List.of("id", "sku", "producto", "lote", "cantidad",
                            "precio_unitario", "subtotal"),
                    List.of(
                        List.of("1", "IBU-400", "Ibuprofeno 400 mg", "LOT-IBU-001",
                            "10", "8.00", "80.00"),
                        List.of("2", "GLOVES-NIT", "Guantes de nitrilo", "LOT-GLO-001",
                            "20", "3.50", "70.00")
                    )
                );
            }
            if (consulta.contains("FROM pharmacy_sales ps")) {
                return new SqlResult(
                    List.of("id", "numero", "paciente", "nombre_paciente", "subtotal",
                            "descuento", "total", "estado", "fecha", "vendido_por"),
                    List.of(List.of("1", "VEN-0001", "PAC-0001", "María López",
                        "150.00", "0.00", "150.00", "completada",
                        "2026-11-19 19:32", "Dr. Pérez"))
                );
            }
            if (consulta.contains("FROM gateway_transactions gt")) {
                return new SqlResult(
                    List.of("id", "gateway", "transaccion", "estado", "monto", "fecha"),
                    List.of(List.of("1", "simulado", "TX-001", "aprobado",
                        "150.00", "2026-11-20 19:32"))
                );
            }
            if (consulta.contains("FROM receipts rc")) {
                return new SqlResult(
                    List.of("id", "numero", "tipo", "cliente", "nit", "monto",
                            "emitido_el", "estado", "pago", "venta"),
                    List.of(List.of("1", "REC-0001", "recibo", "María López",
                        "123", "150.00", "2026-11-20 19:32", "emitido",
                        "PAY-0001", "VEN-0001"))
                );
            }
            if (consulta.contains("FROM payment_plan_installments i")) {
                return new SqlResult(
                    List.of("id", "numero", "vencimiento", "monto", "pagado",
                            "estado", "pagado_el"),
                    List.of(
                        List.of("1", "1", "2026-11-20", "566.67", "566.67",
                            "pagado", "2026-11-20 19:32"),
                        List.of("2", "2", "2026-12-20", "566.67", "566.67",
                            "pagado", "2026-11-20 19:32"),
                        List.of("3", "3", "2027-01-20", "566.66", "566.66",
                            "pagado", "2026-11-20 19:32")
                    )
                );
            }
            if (consulta.contains("FROM payment_plans pp")) {
                return new SqlResult(
                    List.of("id", "paciente", "nombre_paciente", "concepto", "total",
                            "cuotas", "frecuencia", "inicio", "estado", "pagado",
                            "plan_tratamiento"),
                    List.of(List.of("1", "PAC-0001", "María López",
                        "Plan de rehabilitación oral", "1700.00", "3", "mensual",
                        "2026-11-20", "activo", "1700.00", "TP-0001"))
                );
            }
            if (consulta.contains("SELECT code FROM patients WHERE id = ?")) {
                return new SqlResult(
                    List.of("code"), List.of(List.of("PAC-0001"))
                );
            }
            if (consulta.contains("FROM payments pg")) {
                return new SqlResult(
                    List.of("id", "referencia", "paciente", "nombre_paciente", "tipo",
                            "metodo", "origen", "id_origen", "monto", "moneda",
                            "estado", "pasarela", "ref_pasarela", "pagado_el"),
                    List.of(List.of("1", "PAY-0001", "PAC-0001", "María López",
                        "cuota", "QR Simple", "installment", "1", "150.00",
                        "BOB", "pagado", "simulado", "TX-001",
                        "2026-11-20 19:32"))
                );
            }
            throw new AssertionError("SQL inesperado: " + consulta);
        }

        @Override
        public int update(String consulta, Object... valores) {
            escrituras.incrementAndGet();
            throw new AssertionError("CU6 no debe escribir: " + consulta);
        }

        @Override
        public <T> T transaction(SqlFunction<T> trabajo) throws SQLException {
            escrituras.incrementAndGet();
            throw new AssertionError("CU6 no debe abrir transacciones");
        }
    }
}
