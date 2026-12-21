package org.example;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.SQLException;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

/** Pruebas de listados y agenda de CU2. */
class Cu2CommandsTest {

    private CommandDispatcher dispatcher;

    @BeforeEach
    void setUp() {
        dispatcher = new CommandDispatcher();
        Cu2Commands.register(dispatcher, 500);
    }

    @AfterEach
    void restoreLimit() {
        Cu2Commands.register(new CommandDispatcher(), 500);
    }

    @Test
    void agendaTerminaConUnBloqueQueLlegaAMedianoche() {
        AgendaDb db = new AgendaDb("22:00", "23:59", "60");

        String html = assertTimeoutPreemptively(Duration.ofSeconds(2),
            () -> dispatcher.dispatch("AGENDA[\"3\",\"2026-11-20\"]", db));

        assertFalse(html.contains("Error de"), html);
        assertTrue(html.contains("Agenda 2026-11-20"), html);
        assertTrue(html.contains("22:00"), html);
        assertTrue(html.contains("23:00"), html);
        assertFalse(html.contains("00:00"), html);
    }

    @Test
    void agendaRechazaIntervalosNoPositivos() {
        AgendaDb db = new AgendaDb("22:00", "23:59", "0");

        String html = dispatcher.dispatch("AGENDA[\"3\",\"2026-11-20\"]", db);

        assertTrue(html.contains("intervalo del horario debe ser mayor que cero"), html);
    }

    @Test
    void listadosRespetanElLimiteYEscapanComodines() {
        Cu2Commands.register(dispatcher, 2);
        AtomicReference<String> sql = new AtomicReference<>();
        AtomicReference<List<Object>> params = new AtomicReference<>();

        String html = dispatcher.dispatch("LISESP[\"%_\"]", new ListDb(sql, params));

        assertFalse(html.contains("Error de"), html);
        assertTrue(html.contains("supera el máximo de 2 filas"), html);
        assertTrue(sql.get().contains("ILIKE ? ESCAPE '\\'"), sql.get());
        assertTrue(sql.get().contains("LIMIT ?"), sql.get());
        assertTrue(params.get().contains("%\\%\\_%"), "No escapó los comodines: " + params.get());
    }

    /** BD falsa para la agenda. */
    private static final class AgendaDb extends DataBase {

        private final String start;
        private final String end;
        private final String slot;

        private AgendaDb(String start, String end, String slot) {
            super(Config.fromEnvironment());
            this.start = start;
            this.end = end;
            this.slot = slot;
        }

        @Override
        public SqlResult query(String consulta, Object... valores) throws SQLException {
            if (consulta.contains("SELECT 1 FROM doctors WHERE id = ?")) {
                return new SqlResult(List.of("1"), List.of(List.of("1")));
            }
            if (consulta.contains("FROM doctor_schedules")) {
                return new SqlResult(
                    List.of("inicio", "fin", "slot_minutes", "consultorio"),
                    List.of(List.of(start, end, slot, "Consultorio 1"))
                );
            }
            if (consulta.contains("FROM appointments")) {
                return new SqlResult(
                    List.of("hora", "duration_minutes", "motivo", "paciente", "status"),
                    List.of()
                );
            }
            throw new AssertionError("SQL inesperado: " + consulta);
        }
    }

    /** BD falsa para LISESP con más filas que el límite configurado. */
    private static final class ListDb extends DataBase {

        private final AtomicReference<String> sql;
        private final AtomicReference<List<Object>> params;

        private ListDb(AtomicReference<String> sql, AtomicReference<List<Object>> params) {
            super(Config.fromEnvironment());
            this.sql = sql;
            this.params = params;
        }

        @Override
        public SqlResult query(String consulta, Object... valores) {
            sql.set(consulta);
            params.set(Arrays.asList(valores));
            return new SqlResult(
                List.of("id", "nombre", "descripcion", "color", "activo"),
                List.of(
                    List.of("1", "Uno", "", "", "true"),
                    List.of("2", "Dos", "", "", "true"),
                    List.of("3", "Tres", "", "", "true")
                )
            );
        }
    }
}
