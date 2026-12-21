package org.example;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class Cu7CommandsTest {

    private CommandDispatcher dispatcher;

    @BeforeEach
    void setUp() {
        dispatcher = new CommandDispatcher();
        Cu7Commands.register(dispatcher, 500);
    }

    @Test
    void validaParametrosYRango() {
        assertRechazado("LISAUD[\"2026-13-01\",\"2026-11-30\"]", "inválida");
        assertRechazado("LISAUD[\"2026-11-01\"]", "acepta 2 parámetros");
        assertRechazado("LISAUD[\"abc\",\"2026-11-01\",\"2026-11-30\"]", "user_id inválido");
        assertRechazado("VERAUD[\"abc\"]", "id de auditoría inválido");
        assertRechazado("REPIND[\"2026-01-01\",\"2027-01-02\"]", "366 días");
    }

    @Test
    void listaAuditoriaConFiltroDeUsuario() {
        AtomicReference<String> sqlUsada = new AtomicReference<>();
        String html = dispatcher.dispatch(
            "LISAUD[\"1\",\"2026-11-01\",\"2026-11-30\"]", auditDb(sqlUsada)
        );
        assertFalse(html.contains("Error de"), html);
        assertTrue(html.contains("Cita creada"), "No muestra la descripción");
        assertTrue(html.contains("Admin"), "No muestra el usuario");
        assertTrue(sqlUsada.get().contains("a.causer_id = ?"), "No aplicó el filtro");
    }

    @Test
    void verAuditoriaEnmascaraDatosSensibles() {
        String html = dispatcher.dispatch("VERAUD[\"7\"]", auditDb(new AtomicReference<>()));
        assertFalse(html.contains("Error de"), html);
        assertTrue(html.contains("***"), "No enmascaró la contraseña");
        assertFalse(html.contains("secreto123"), "Filtró la contraseña");
        assertFalse(html.contains("12345"), "Filtró un token numérico");
        assertFalse(html.contains("abc123"), "Filtró el token de la descripción");
        assertFalse(html.contains("juan@example.com"), "Filtró el correo");
        assertTrue(html.contains("pagado"), "Perdió los datos no sensibles");
    }

    @Test
    void indicadoresIncluyenAuditoriaYCitas() {
        String list = dispatcher.dispatch("LISIND[\"2026-11-01\",\"2026-11-30\"]", auditDb(new AtomicReference<>()));
        String report = dispatcher.dispatch("REPIND[\"2026-11-01\",\"2026-11-30\"]", auditDb(new AtomicReference<>()));
        for (String html : List.of(list, report)) {
            assertFalse(html.contains("Error de"), html);
            assertTrue(html.contains("Registros de auditoría"), "Falta el conteo de auditoría");
            assertTrue(html.contains("programada"), "Faltan las citas por estado");
        }
        assertTrue(report.contains("Ingresos por día y tipo"));
        assertTrue(report.contains("Stock y vencimientos"));
    }

    @Test
    void indicadoresIncluyenOcupacionPorDoctor() {
        AtomicReference<String> sqlOcupacion = new AtomicReference<>();
        AtomicReference<Object[]> paramsOcupacion = new AtomicReference<>();
        DataBase db = auditDb(sqlOcupacion, paramsOcupacion);
        String list = dispatcher.dispatch("LISIND[\"2026-11-01\",\"2026-11-30\"]", db);
        String report = dispatcher.dispatch("REPIND[\"2026-11-01\",\"2026-11-30\"]", db);
        for (String html : List.of(list, report)) {
            assertFalse(html.contains("Error de"), html);
            assertTrue(html.contains("Ocupación por doctor"), "Falta la sección de ocupación");
            assertTrue(html.contains("class='section-title'>Ocupación por doctor"),
                "La sección no usa el título visual del reporte");
            assertTrue(html.contains("Dra. Sofía Rojas"), "Falta el doctor");
            assertTrue(html.contains("<table class='occupancy'>"), "Falta la tabla de ocupación");
            assertTrue(html.contains("class='meter-cell'"), "Falta la celda de la barra");
            assertTrue(html.contains("class='meter-on'>█</span>"), "Faltan bloques ocupados");
            assertTrue(html.contains("class='meter-off'>░</span>"), "Faltan bloques libres");
            assertTrue(html.contains("0.3%"), "Falta el porcentaje");
        }
        assertTrue(sqlOcupacion.get().contains("JOIN doctor_schedules s"),
            "La ocupación no usa los horarios activos");
        Object[] params = paramsOcupacion.get();
        assertEquals("2026-11-01", String.valueOf(params[0]));
        assertEquals("2026-12-01", String.valueOf(params[1]));
        assertEquals("2026-11-01", String.valueOf(params[2]));
        assertEquals("2026-12-01", String.valueOf(params[3]));
        assertEquals(501, params[4]);
    }

    @Test
    void losComandosDeCu7NoGeneranAdjuntos() {
        var result = dispatcher.dispatchWithResult(
            "REPIND[\"2026-11-01\",\"2026-11-30\"]", auditDb(new AtomicReference<>())
        );
        assertTrue(result.attachments().isEmpty());
    }

    private void assertRechazado(String subject, String expected) {
        CommandDispatcher.CommandResult result = dispatcher.dispatchWithResult(subject, null);
        assertTrue(result.html().contains("Error de validación"), subject);
        assertTrue(result.html().contains(expected), subject + " → " + expected);
        assertTrue(result.attachments().isEmpty());
    }

    /** BD falsa que devuelve una fila representativa por cada consulta de CU7. */
    private static DataBase auditDb(AtomicReference<String> sqlUsada) {
        return auditDb(sqlUsada, new AtomicReference<>());
    }

    /** Variante que captura los parámetros de la consulta de ocupación. */
    private static DataBase auditDb(
        AtomicReference<String> sqlUsada, AtomicReference<Object[]> paramsUsados
    ) {
        return new DataBase(Config.fromEnvironment()) {
            @Override
            public SqlResult query(String sql, Object... params) {
                if (sql.contains("JOIN doctor_schedules s")) {
                    sqlUsada.set(sql);
                    paramsUsados.set(params);
                    return new SqlResult(
                        List.of("doctor", "citas", "franjas", "libres", "porcentaje"),
                        List.of(
                            List.of("Dra. Sofía Rojas", "3", "1008", "1005", "0.3"),
                            List.of("Dr. Carlos Pérez", "168", "336", "168", "50.0")
                        )
                    );
                }
                if (sql.contains("FROM activity_log a LEFT JOIN users")) {
                    sqlUsada.set(sql);
                    if (sql.contains("WHERE a.id = ?")) {
                        return new SqlResult(
                            List.of("id", "fecha", "log", "evento", "descripcion",
                                    "usuario", "tipo_usuario", "sujeto", "sujeto_id",
                                    "propiedades", "cambios"),
                            List.of(List.of("7", "2026-11-20 19:38", "clinica", "registro",
                                "Cita creada para juan@example.com {\"token\":\"abc123\"}",
                                "Admin", "App\\Models\\User", "Appointment",
                                "3", "{\"password\":\"secreto123\",\"token\":12345," +
                                    "\"secret\":null,\"status\":\"pagado\"}",
                                "{}"))
                        );
                    }
                    return new SqlResult(
                        List.of("id", "fecha", "evento", "descripcion", "log",
                                "usuario", "sujeto", "sujeto_id"),
                        List.of(List.of("1", "2026-11-20 19:38", "registro",
                            "Cita creada", "clinica", "Admin", "Appointment", "3"))
                    );
                }
                if (sql.contains("COUNT(*) AS total FROM activity_log")) {
                    return new SqlResult(List.of("total"), List.of(List.of("32")));
                }
                if (sql.contains("AS asistencia")) {
                    return new SqlResult(
                        List.of("ingresos", "nuevos", "pendientes", "en_progreso",
                                "stock_bajo", "por_vencer", "comprobantes", "asistencia"),
                        List.of(List.of("1749.00", "3", "1", "1", "0", "0", "2", "75.0"))
                    );
                }
                if (sql.contains("FROM appointments GROUP BY status")) {
                    return new SqlResult(
                        List.of("estado", "citas", "porcentaje"),
                        List.of(List.of("programada", "1", "25.0"))
                    );
                }
                if (sql.contains("FROM payments WHERE status='pagado'")) {
                    return new SqlResult(
                        List.of("dia", "tipo", "pagos", "total"),
                        List.of(List.of("2026-11-20", "cuota", "3", "1700.00"))
                    );
                }
                if (sql.contains("SUM(nuevos)")) {
                    return new SqlResult(
                        List.of("fecha", "nuevos", "acumulados"),
                        List.of(List.of("2026-11-20", "3", "3"))
                    );
                }
                if (sql.contains("FROM treatment_plans tp")) {
                    return new SqlResult(
                        List.of("estado", "doctor", "planes", "total"),
                        List.of(List.of("aprobado", "Dr. Carlos Pérez", "1", "900.00"))
                    );
                }
                if (sql.contains("FROM products p")) {
                    return new SqlResult(
                        List.of("sku", "producto", "stock", "minimo", "estado",
                                "lotes", "proximo_vencimiento", "por_vencer"),
                        List.of(List.of("RESIN-A2", "Resina", "30", "10", "NORMAL",
                                        "1", "2028-01-20", "0"))
                    );
                }
                throw new AssertionError("SQL inesperado: " + sql);
            }
        };
    }
}
