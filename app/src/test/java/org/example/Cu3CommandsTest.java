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

class Cu3CommandsTest {

    private CommandDispatcher dispatcher;

    @BeforeEach
    void setUp() {
        dispatcher = new CommandDispatcher();
        Cu3Commands.register(dispatcher, 500);
    }

    @Test
    void validaParametros() {
        assertRechazado("LISCIT[\"doctor_id\",\"1\"]", "Uso: LISCIT");
        assertRechazado("LISCIT[\"2026-13-20\"]", "inválida");
        assertRechazado("LISCIT[\"doctor_id\",\"1\",\"fecha\"]", "inválida");
        assertRechazado("LISCON[\"doctor_id\",\"1\"]", "Uso: LISCON");
        assertRechazado("INSCIT[\"1\",\"1\",\"2026-11-20 09:00\",\"30\"]", "Uso: INSCIT");
        assertRechazado("UPDCIT[\"1\",\"campo\"]", "Uso: UPDCIT");
        assertRechazado("UPDCON[\"1\",\"campo\"]", "Uso: UPDCON");
        assertRechazado("REGODO[\"1\",\"16\",\"oclusal\",\"caries\"]", "Uso: REGODO");
        assertRechazado("REGODO[\"1\",\"99\",\"oclusal\",\"caries\",\"\"]", "pieza FDI");
        assertRechazado("REGODO[\"1\",\"16\",\"cara\",\"caries\",\"\"]", "La cara");
        assertRechazado("REGODO[\"1\",\"16\",\"oclusal\",\"coco\",\"\"]", "La condición");
    }

    @Test
    void listaCitasConFiltroDeDoctorDeTresParametros() {
        FakeCu3Db db = new FakeCu3Db();

        String html = dispatcher.dispatch(
            "LISCIT[\"doctor_id\",\"1\",\"2026-11-20\"]", db
        );

        assertFalse(html.contains("Error de"), html);
        assertTrue(html.contains("Citas del 2026-11-20 | doctor 1"), html);
        assertTrue(db.sql.get().contains("a.doctor_id = ?"), db.sql.get());
        assertTrue(db.params.get().contains(1L), "No ligó el doctor_id");
    }

    @Test
    void listaConsultasConFiltroDeDoctorDeTresParametros() {
        FakeCu3Db db = new FakeCu3Db();

        String html = dispatcher.dispatch(
            "LISCON[\"doctor_id\",\"1\",\"2026-11-20\"]", db
        );

        assertFalse(html.contains("Error de"), html);
        assertTrue(html.contains("consultas del doctor 1 el 2026-11-20"), html);
        assertTrue(db.sql.get().contains("c.doctor_id = ?"), db.sql.get());
        assertTrue(db.params.get().contains(1L), "No ligó el doctor_id");
    }

    @Test
    void rechazaCitaQueSeSolapaAntesDeTransaccionar() {
        FakeCu3Db db = new FakeCu3Db();
        db.haySolape = true;

        String html = dispatcher.dispatch(
            "INSCIT[\"1\",\"1\",\"2026-11-20 09:00\",\"30\",\"Control\"]", db
        );

        assertTrue(html.contains("se solapa"), html);
        assertEquals(0, db.transacciones.get(), "No debió abrir transacción");
    }

    @Test
    void creaConsultaDentroDeUnaTransaccion() {
        FakeCu3Db db = new FakeCu3Db();

        String html = dispatcher.dispatch(
            "INSCON[\"3\",\"Motivo\",\"Diagnóstico\",\"Observaciones\"]", db
        );

        assertFalse(html.contains("Error de"), html);
        assertTrue(html.contains("CON-0003"), html);
        assertTrue(html.contains("Cita 3 marcada como atendida"), html);
        assertEquals(1, db.transacciones.get());
        assertTrue(db.actualizacion.get().contains("UPDATE appointments"),
            db.actualizacion.get());
        assertTrue(db.sql.get().contains("INSERT INTO consultations"), db.sql.get());
    }

    @Test
    void registraActualizaYEliminaHallazgoDelOdontograma() {
        FakeCu3Db db = new FakeCu3Db();
        String registrado = dispatcher.dispatch(
            "REGODO[\"1\",\"16\",\"oclusal\",\"caries\",\"Caries profunda\"]", db
        );

        assertFalse(registrado.contains("Error de"), registrado);
        assertTrue(registrado.contains("Hallazgo 10 registrado en la pieza 16"), registrado);
        assertTrue(registrado.contains("Arcada superior"), registrado);
        assertTrue(registrado.contains("Leyenda"), registrado);

        String actualizado = dispatcher.dispatch(
            "UPDODO[\"10\",\"condition\",\"obturado\"]", db
        );
        assertFalse(actualizado.contains("Error de"), actualizado);
        assertTrue(db.actualizacion.get().contains("condition = ?"),
            db.actualizacion.get());
        assertTrue(db.paramsActualizacion.get().contains("obturado"),
            "No normalizó la condición: " + db.paramsActualizacion.get());

        String eliminado = dispatcher.dispatch("DELODO[\"10\"]", db);
        assertFalse(eliminado.contains("Error de"), eliminado);
        assertTrue(eliminado.contains("Hallazgo 10 eliminado"), eliminado);
    }

    @Test
    void rechazaHallazgosEnConsultaCerrada() {
        FakeCu3Db db = new FakeCu3Db();
        db.estadoConsulta = "cerrada";

        String html = dispatcher.dispatch(
            "REGODO[\"1\",\"16\",\"oclusal\",\"caries\",\"\"]", db
        );

        assertTrue(html.contains("consulta cerrada"), html);
    }

    private void assertRechazado(String subject, String expected) {
        String html = dispatcher.dispatch(subject, null);
        assertTrue(html.contains("Error de validación"), subject);
        assertTrue(html.contains(expected), subject + " → " + expected);
    }

    /** BD falsa con una fila representativa por cada consulta de CU3. */
    private static final class FakeCu3Db extends DataBase {

        private final AtomicReference<String> sql = new AtomicReference<>();
        private final AtomicReference<List<Object>> params = new AtomicReference<>();
        private final AtomicReference<String> actualizacion = new AtomicReference<>();
        private final AtomicReference<List<Object>> paramsActualizacion = new AtomicReference<>();
        private final AtomicInteger transacciones = new AtomicInteger();
        private boolean haySolape;
        private String estadoConsulta = "abierta";

        private FakeCu3Db() {
            super(Config.fromEnvironment());
        }

        @Override
        public SqlResult query(String consulta, Object... valores) throws SQLException {
            sql.set(consulta);
            params.set(Arrays.asList(valores));
            if (consulta.contains("SELECT id FROM patients WHERE id = ?")
                || consulta.contains("SELECT id FROM doctors WHERE id = ?")
                || consulta.contains("SELECT id FROM appointments WHERE status NOT IN")) {
                if (consulta.contains("status NOT IN")) {
                    return haySolape
                        ? fila("id", "9")
                        : new SqlResult(List.of("id"), List.of());
                }
                return fila("id", "1");
            }
            if (consulta.contains("FROM appointments WHERE id = ?")) {
                return new SqlResult(
                    List.of("id", "patient_id", "doctor_id", "fecha", "minutos", "status"),
                    List.of(List.of("3", "1", "1", "2026-11-20 09:00", "30", "programada"))
                );
            }
            if (consulta.contains("SELECT id FROM consultations WHERE appointment_id = ?")) {
                return new SqlResult(List.of("id"), List.of());
            }
            if (consulta.contains("MAX(NULLIF")) {
                return fila("next", "3");
            }
            if (consulta.contains("INSERT INTO appointments")) {
                return fila("id", "6");
            }
            if (consulta.contains("INSERT INTO consultations")) {
                return fila("id", "7");
            }
            if (consulta.contains("SELECT patient_id::text, code, status FROM consultations")) {
                return new SqlResult(
                    List.of("patient_id", "code", "status"),
                    List.of(List.of("1", "CON-0001", estadoConsulta))
                );
            }
            if (consulta.contains("SELECT code FROM consultations WHERE id = ?")) {
                return fila("code", "CON-0001");
            }
            if (consulta.contains("INSERT INTO odontogram_entries")) {
                return fila("id", "10");
            }
            if (consulta.contains("FROM odontogram_entries WHERE consultation_id = ?")) {
                return new SqlResult(
                    List.of("tooth", "surface", "condition", "notes"),
                    List.of(List.of("16", "oclusal", "caries", "Caries profunda"))
                );
            }
            if (consulta.contains("FROM consultations c")) {
                return new SqlResult(
                    List.of("id", "code", "fecha", "paciente", "doctor", "estado", "motivo"),
                    List.of(List.of("1", "CON-0001", "2026-11-20 09:15", "PAC-0001",
                        "Admin", "abierta", "Motivo"))
                );
            }
            if (consulta.contains("FROM appointments a")) {
                return new SqlResult(
                    List.of("id", "fecha", "minutos", "estado", "paciente",
                            "nombre_paciente", "doctor", "motivo"),
                    List.of(List.of("1", "2026-11-20 09:00", "30", "programada",
                        "PAC-0001", "María López", "Admin", "Motivo"))
                );
            }
            throw new AssertionError("SQL inesperado: " + consulta);
        }

        @Override
        public int update(String consulta, Object... valores) {
            actualizacion.set(consulta);
            paramsActualizacion.set(Arrays.asList(valores));
            return 1;
        }

        @Override
        public <T> T transaction(SqlFunction<T> trabajo) throws SQLException {
            transacciones.incrementAndGet();
            return trabajo.apply();
        }

        private static SqlResult fila(String columna, String valor) {
            return new SqlResult(List.of(columna), List.of(List.of(valor)));
        }
    }
}
