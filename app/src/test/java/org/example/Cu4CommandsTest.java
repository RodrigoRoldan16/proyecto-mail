package org.example;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Pruebas de la fase de solo lectura de CU4. */
class Cu4CommandsTest {

    private CommandDispatcher dispatcher;

    @BeforeEach
    void setUp() {
        dispatcher = new CommandDispatcher();
        Cu4Commands.register(dispatcher, 3);
    }

    @Test
    void validaParametrosYFiltros() {
        assertRechazado("LISTRA[\"categoria\"]", "Uso: LISTRA");
        assertRechazado("VERTRA[\"abc\"]", "id del tratamiento inválido");
        assertRechazado("LISPLA[\"doctor_id\",\"1\"]", "filtro de LISPLA");
        assertRechazado("LISPLA[\"status\",\"invalido\"]", "Estado de plan inválido");
        assertRechazado("LISITE[\"1\",\"2\"]", "Uso: LISITE");
        assertRechazado("LISHIS[\"abc\"]", "patient_id inválido");
        assertRechazado("VERHIS[\"0\"]", "consultation_id inválido");
        assertRechazado("LISREC[\"paciente\",\"1\"]", "filtro de LISREC");
        assertRechazado("LISREC[\"patient_id\",\"abc\"]", "patient_id inválido");
        assertRechazado("VERREC[\"1\",\"2\"]", "Uso: VERREC");
    }

    @Test
    void listaTratamientosConCategoriaLigada() {
        FakeCu4Db db = new FakeCu4Db();

        String html = dispatcher.dispatch("LISTRA[\"categoria\",\"Diagnóstico\"]", db);

        assertFalse(html.contains("Error de"), html);
        assertTrue(html.contains("Tratamientos de la categoría Diagnóstico"), html);
        assertTrue(db.sql.get().contains("lower(t.category) = lower(?)"), db.sql.get());
        assertTrue(db.params.get().contains("Diagnóstico"), "No ligó la categoría");
    }

    @Test
    void avisaCuandoLaListaSuperaElLimite() {
        FakeCu4Db db = new FakeCu4Db();
        db.muchosTratamientos = true;

        String html = dispatcher.dispatch("LISTRA[\"*\"]", db);

        assertTrue(html.contains("supera el máximo de 3 filas"), html);
    }

    @Test
    void muestraDetalleDeTratamiento() {
        FakeCu4Db db = new FakeCu4Db();

        String html = dispatcher.dispatch("VERTRA[\"1\"]", db);

        assertFalse(html.contains("Error de"), html);
        assertTrue(html.contains("TR-001"), html);
        assertTrue(html.contains("Revisión general"), html);
    }

    @Test
    void filtraPlanesPorPacienteYPorEstadoActivo() {
        FakeCu4Db db = new FakeCu4Db();

        String porPaciente = dispatcher.dispatch("LISPLA[\"patient_id\",\"1\"]", db);
        assertFalse(porPaciente.contains("Error de"), porPaciente);
        assertTrue(db.sql.get().contains("tp.patient_id = ?"), db.sql.get());
        assertTrue(db.params.get().contains(1L), "No ligó el patient_id");

        String porEstado = dispatcher.dispatch("LISPLA[\"status\",\"activo\"]", db);
        assertFalse(porEstado.contains("Error de"), porEstado);
        assertTrue(porEstado.contains("Planes en estado en_progreso"), porEstado);
        assertTrue(db.sql.get().contains("tp.status = ?"), db.sql.get());
        assertTrue(db.params.get().contains("en_progreso"), "No normalizó el alias");
    }

    @Test
    void verPlanMuestraItemsYRecalculaElTotal() {
        FakeCu4Db db = new FakeCu4Db();

        String html = dispatcher.dispatch("VERPLA[\"1\"]", db);

        assertFalse(html.contains("Error de"), html);
        assertTrue(html.contains("Procedimientos del plan"), html);
        assertTrue(html.contains("total registrado: 1700.00"), html);
        assertTrue(html.contains("total calculado: 500.00"), html);
        assertTrue(html.contains("Obturación con resina"), html);
    }

    @Test
    void listaItemsConPiezasFdiYSubtotales() {
        FakeCu4Db db = new FakeCu4Db();

        String html = dispatcher.dispatch("LISITE[\"1\"]", db);

        assertFalse(html.contains("Error de"), html);
        assertTrue(html.contains("pieza_fdi"), html);
        assertTrue(html.contains("46"), html);
        assertTrue(html.contains("350.00"), html);
        assertTrue(db.sql.get().contains("i.treatment_plan_id = ?"), db.sql.get());
    }

    @Test
    void historialUneConsultasPlanesYRecetas() {
        FakeCu4Db db = new FakeCu4Db();

        String html = dispatcher.dispatch("LISHIS[\"1\"]", db);

        assertFalse(html.contains("Error de"), html);
        assertTrue(html.contains("Historial clínico de PAC-0001"), html);
        assertTrue(html.contains("Consulta"), html);
        assertTrue(html.contains("Plan"), html);
        assertTrue(html.contains("Receta"), html);
        assertEquals(2, count(db.sql.get(), "UNION ALL"));
        assertEquals(4, db.params.get().size(), "Faltan parámetros ligados");
    }

    @Test
    void verHistorialIncluyeOdontogramaPlanesYRecetas() {
        FakeCu4Db db = new FakeCu4Db();

        String html = dispatcher.dispatch("VERHIS[\"1\"]", db);

        assertFalse(html.contains("Error de"), html);
        assertTrue(html.contains("Planes de tratamiento"), html);
        assertTrue(html.contains("Recetas"), html);
        assertTrue(html.contains("Arcada superior"), html);
        assertTrue(html.contains("Leyenda"), html);
        assertTrue(html.contains("Caries"), html);
    }

    @Test
    void listaYVeRecetaConSusMedicamentos() {
        FakeCu4Db db = new FakeCu4Db();

        String listado = dispatcher.dispatch("LISREC[\"patient_id\",\"1\"]", db);
        assertFalse(listado.contains("Error de"), listado);
        assertTrue(db.sql.get().contains("pr.patient_id = ?"), db.sql.get());
        assertTrue(db.params.get().contains(1L), "No ligó el patient_id");

        String detalle = dispatcher.dispatch("VERREC[\"1\"]", db);
        assertFalse(detalle.contains("Error de"), detalle);
        assertTrue(detalle.contains("Receta RX-0001"), detalle);
        assertTrue(detalle.contains("<th>Doctor</th><td>Dr. Pérez</td>"), detalle);
        assertTrue(detalle.contains("<th>Consulta</th><td>CON-0001</td>"), detalle);
        assertTrue(detalle.contains("Ibuprofeno"), detalle);
        assertTrue(detalle.contains("Amoxicilina"), detalle);
    }

    @Test
    void ningunComandoEscribeNiAbreTransacciones() {
        FakeCu4Db db = new FakeCu4Db();
        String[] subjects = {
            "LISTRA[\"*\"]", "VERTRA[\"1\"]", "LISPLA[\"*\"]", "VERPLA[\"1\"]",
            "LISITE[\"1\"]", "LISHIS[\"1\"]", "VERHIS[\"1\"]",
            "LISREC[\"patient_id\",\"1\"]", "VERREC[\"1\"]"
        };

        for (String subject : subjects) {
            String html = dispatcher.dispatch(subject, db);
            assertFalse(html.contains("Error de"), subject + ": " + html);
        }

        assertTrue(db.consultas.get() >= subjects.length, "No se ejecutaron las consultas");
        assertEquals(0, db.escrituras.get(), "CU4 no debe escribir");
    }

    private void assertRechazado(String subject, String expected) {
        String html = dispatcher.dispatch(subject, null);
        assertTrue(html.contains("Error de validación"), subject);
        assertTrue(html.contains(expected), subject + " → " + expected);
    }

    private static int count(String text, String needle) {
        int total = 0;
        int from = 0;
        while ((from = text.indexOf(needle, from)) >= 0) {
            total++;
            from += needle.length();
        }
        return total;
    }

    /** BD falsa: devuelve una fila representativa por cada consulta de CU4. */
    private static final class FakeCu4Db extends DataBase {

        private final AtomicReference<String> sql = new AtomicReference<>();
        private final AtomicReference<List<Object>> params = new AtomicReference<>();
        private final AtomicInteger consultas = new AtomicInteger();
        private final AtomicInteger escrituras = new AtomicInteger();
        private boolean muchosTratamientos;

        private FakeCu4Db() {
            super(Config.fromEnvironment());
        }

        @Override
        public SqlResult query(String consulta, Object... valores) throws SQLException {
            consultas.incrementAndGet();
            sql.set(consulta);
            params.set(Arrays.asList(valores));

            if (consulta.contains("FROM treatments t WHERE t.id = ?")) {
                return new SqlResult(
                    List.of("id", "codigo", "nombre", "categoria", "precio", "minutos",
                            "activo", "descripcion"),
                    List.of(List.of("1", "TR-001", "Consulta odontológica", "Diagnóstico",
                        "80.00", "30", "Sí", "Revisión general"))
                );
            }
            if (consulta.contains("FROM treatments t")) {
                List<List<String>> rows = new java.util.ArrayList<>();
                rows.add(List.of("1", "TR-001", "Consulta odontológica", "Diagnóstico",
                    "80.00", "30", "Sí"));
                rows.add(List.of("2", "TR-002", "Limpieza dental", "Prevención",
                    "150.00", "30", "Sí"));
                if (muchosTratamientos) {
                    rows.add(List.of("3", "TR-003", "Obturación", "Operatoria",
                        "350.00", "45", "Sí"));
                    rows.add(List.of("4", "TR-004", "Endodoncia", "Endodoncia",
                        "900.00", "60", "No"));
                }
                return new SqlResult(
                    List.of("id", "codigo", "nombre", "categoria", "precio", "minutos",
                            "activo"), rows
                );
            }
            if (consulta.contains("FROM patients p WHERE p.id = ?")) {
                return row("code", "nombre", "PAC-0001", "María López");
            }
            if (consulta.contains("UNION ALL")) {
                return new SqlResult(
                    List.of("fecha", "tipo", "codigo", "detalle", "estado"),
                    List.of(
                        List.of("2026-11-20 09:45", "Consulta", "CON-0001", "Caries", "abierta"),
                        List.of("2026-11-20 10:00", "Plan", "TP-0001", "Control", "en_progreso"),
                        List.of("2026-11-20 10:15", "Receta", "RX-0001", "Ibuprofeno", "con ítems")
                    )
                );
            }
            if (consulta.contains("FROM consultations c JOIN patients p")) {
                return new SqlResult(
                    List.of("id", "code", "paciente", "doctor", "fecha", "estado",
                            "motivo", "diagnostico", "observaciones"),
                    List.of(List.of("1", "CON-0001", "PAC-0001", "Dr. Pérez",
                        "2026-11-20 09:30", "abierta", "Dolor", "Caries", "Observaciones"))
                );
            }
            if (consulta.contains("FROM odontogram_entries")) {
                return new SqlResult(
                    List.of("tooth", "surface", "condition", "notes"),
                    List.of(List.of("16", "oclusal", "caries", "Profunda"))
                );
            }
            if (consulta.contains("FROM treatment_plans WHERE consultation_id = ?")) {
                return new SqlResult(
                    List.of("id", "codigo", "estado", "total"),
                    List.of(List.of("1", "TP-0001", "en_progreso", "1700.00"))
                );
            }
            if (consulta.contains("FROM prescriptions WHERE consultation_id = ?")) {
                return new SqlResult(
                    List.of("id", "codigo", "fecha"),
                    List.of(List.of("1", "RX-0001", "2026-11-20 09:45"))
                );
            }
            if (consulta.contains("FROM treatment_plans WHERE id = ?")) {
                return row("code", "TP-0001");
            }
            if (consulta.contains("FROM treatment_plans tp")) {
                return new SqlResult(
                    List.of("id", "codigo", "paciente", "nombre_paciente", "doctor",
                            "consulta", "estado", "inicio", "fin", "total", "items", "notas"),
                    List.of(List.of("1", "TP-0001", "PAC-0001", "María López", "Dr. Pérez",
                        "CON-0001", "en_progreso", "2026-11-20", "2026-12-20",
                        "1700.00", "3", "Control"))
                );
            }
            if (consulta.contains("FROM treatment_plan_items i")) {
                return new SqlResult(
                    List.of("id", "codigo_tratamiento", "tratamiento", "pieza_fdi",
                            "cantidad", "precio_unitario", "subtotal", "estado",
                            "sesiones_planificadas", "sesiones_realizadas", "notas"),
                    List.of(
                        List.of("1", "TR-003", "Obturación con resina", "46", "1",
                            "350.00", "350.00", "pendiente", "1", "0", ""),
                        List.of("2", "TR-002", "Limpieza dental", "", "1",
                            "150.00", "150.00", "pendiente", "1", "0", "")
                    )
                );
            }
            if (consulta.contains("FROM prescriptions pr")) {
                return new SqlResult(
                    List.of("id", "codigo", "fecha", "paciente", "nombre_paciente",
                            "doctor", "consulta", "items", "notas"),
                    List.of(List.of("1", "RX-0001", "2026-11-20 09:45", "PAC-0001",
                        "María López", "Dr. Pérez", "CON-0001", "2", "Control"))
                );
            }
            if (consulta.contains("FROM prescription_items pi")) {
                return new SqlResult(
                    List.of("id", "medication", "presentation", "dose", "frequency",
                            "duration", "quantity", "instructions"),
                    List.of(
                        List.of("1", "Ibuprofeno", "Tabletas", "1 tableta", "Cada 8 h",
                            "3 días", "9", "Tomar con agua"),
                        List.of("2", "Amoxicilina", "Cápsulas", "1 cápsula", "Cada 8 h",
                            "7 días", "21", "Tomar con agua")
                    )
                );
            }
            throw new AssertionError("SQL inesperado: " + consulta);
        }

        @Override
        public int update(String consulta, Object... valores) {
            escrituras.incrementAndGet();
            throw new AssertionError("CU4 no debe escribir: " + consulta);
        }

        @Override
        public <T> T transaction(SqlFunction<T> trabajo) throws SQLException {
            escrituras.incrementAndGet();
            throw new AssertionError("CU4 no debe abrir transacciones");
        }

        private static SqlResult row(String column, String value) {
            return new SqlResult(List.of(column), List.of(List.of(value)));
        }

        private static SqlResult row(
            String column1, String column2, String value1, String value2
        ) {
            return new SqlResult(
                List.of(column1, column2), List.of(List.of(value1, value2))
            );
        }
    }
}
