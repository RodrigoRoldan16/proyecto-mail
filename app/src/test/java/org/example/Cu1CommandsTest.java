package org.example;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class Cu1CommandsTest {

    private CommandDispatcher dispatcher;

    @BeforeEach
    void setUp() {
        dispatcher = new CommandDispatcher();
        Cu1Commands.register(dispatcher, 500);
    }

    @Test
    void validaParametros() {
        assertRechazado("LISUSR[\"nombre\",\"paciente\"]", "El filtro de LISUSR");
        assertRechazado("LISUSR[\"rol\"]", "Uso: LISUSR");
        assertRechazado("BUSUSR[\"a\"]", "al menos 2 caracteres");
        assertRechazado("VERUSR[\"abc\"]", "id de usuario inválido");
        assertRechazado("LISPAC[\"doctor\"]", "Uso: LISPAC");
        assertRechazado("LISPAC[\"doctor_id\",\"abc\"]", "doctor_id inválido");
        assertRechazado("VERPAC[\"0\"]", "id de paciente inválido");
    }

    @Test
    void listaUsuariosConRoles() {
        AtomicReference<String> sql = new AtomicReference<>();
        AtomicReference<List<Object>> params = new AtomicReference<>();
        String html = dispatcher.dispatch("LISUSR", fakeDb(sql, params));

        assertFalse(html.contains("Error de"), html);
        assertTrue(html.contains("Administrador del Sistema"));
        assertTrue(html.contains("administrador"), "No muestra los roles");
        assertTrue(html.contains("Sí"), "No formateó el campo activo");
        assertTrue(sql.get().contains("string_agg(r.name"), "No consulta los roles");
        assertEquals("App\\Models\\User", params.get().get(0));
    }

    @Test
    void filtraUsuariosPorRol() {
        AtomicReference<String> sql = new AtomicReference<>();
        AtomicReference<List<Object>> params = new AtomicReference<>();
        dispatcher.dispatch("LISUSR[\"rol\",\"paciente\"]", fakeDb(sql, params));

        assertTrue(sql.get().contains("lower(r.name) = lower(?)"),
            "No aplicó el filtro de rol");
        assertTrue(params.get().contains("paciente"),
            "No ligó el nombre del rol: " + params.get());
    }

    @Test
    void verUsuarioNoExponeSecretos() {
        String html = dispatcher.dispatch("VERUSR[\"6\"]",
            fakeDb(new AtomicReference<>(), new AtomicReference<>()));

        assertFalse(html.contains("Error de"), html);
        assertTrue(html.contains("María López"));
        assertTrue(html.contains("paciente"));
        assertTrue(html.contains("PAC-0001"));
        assertFalse(html.toLowerCase().contains("password"), "Expuso password");
        assertFalse(html.toLowerCase().contains("two_factor"), "Expuso two_factor");
    }

    @Test
    void buscaUsuariosPorNombreEmailOTelefono() {
        AtomicReference<String> sql = new AtomicReference<>();
        AtomicReference<List<Object>> params = new AtomicReference<>();
        String html = dispatcher.dispatch("BUSUSR[\"carlos\"]", fakeDb(sql, params));

        assertFalse(html.contains("Error de"), html);
        assertTrue(html.contains("Dr. Carlos Pérez"));
        assertTrue(sql.get().contains("u.name ILIKE ? OR u.email ILIKE ?"),
            "No busca por nombre y email");
        assertTrue(params.get().contains("%carlos%"),
            "No ligó el texto buscado: " + params.get());
    }

    @Test
    void listaPacientesFiltraPorDoctor() {
        AtomicReference<String> sql = new AtomicReference<>();
        AtomicReference<List<Object>> params = new AtomicReference<>();
        String html = dispatcher.dispatch("LISPAC[\"doctor_id\",\"1\"]",
            fakeDb(sql, params));

        assertFalse(html.contains("Error de"), html);
        assertTrue(html.contains("PAC-0001"));
        assertTrue(sql.get().contains("a.doctor_id = ?"), "No filtró por doctor");
        assertEquals(1L, params.get().get(0));
    }

    @Test
    void verPacienteMuestraDetalleYRespondaSiNoExiste() {
        String html = dispatcher.dispatch("VERPAC[\"1\"]",
            fakeDb(new AtomicReference<>(), new AtomicReference<>()));
        assertFalse(html.contains("Error de"), html);
        assertTrue(html.contains("PAC-0001"));
        assertTrue(html.contains("María"));
        assertTrue(html.contains("Alergias"));
        assertTrue(html.contains("paciente@clinica.test"));

        String missing = dispatcher.dispatch("VERPAC[\"999\"]",
            fakeDb(new AtomicReference<>(), new AtomicReference<>()));
        assertTrue(missing.contains("No existe un paciente con id 999"));
    }

    @Test
    void losComandosDeCu1SoloLeen() {
        DataBase db = fakeDb(new AtomicReference<>(), new AtomicReference<>());
        for (String subject : List.of(
            "LISUSR", "VERUSR[\"1\"]", "BUSUSR[\"ana\"]", "LISPAC", "VERPAC[\"1\"]"
        )) {
            assertFalse(dispatcher.dispatch(subject, db).contains("Error de ejecución"),
                subject);
        }
    }

    private void assertRechazado(String subject, String expected) {
        String html = dispatcher.dispatch(subject, null);
        assertTrue(html.contains("Error de validación"), subject);
        assertTrue(html.contains(expected), subject + " → " + expected);
    }

    /** BD falsa con una fila representativa por cada consulta de CU1. */
    private static DataBase fakeDb(
        AtomicReference<String> sqlUsada, AtomicReference<List<Object>> paramsUsados
    ) {
        return new DataBase(Config.fromEnvironment()) {
            @Override
            public int update(String sql, Object... params) {
                throw new AssertionError("CU1 solo lectura intentó escribir: " + sql);
            }

            @Override
            public SqlResult query(String sql, Object... params) {
                sqlUsada.set(sql);
                paramsUsados.set(Arrays.asList(params));
                if (sql.contains("WHERE p.id = ?")) {
                    if (params.length > 0 && Long.valueOf(999).equals(params[0])) {
                        return new SqlResult(List.of("id"), List.of());
                    }
                    return new SqlResult(
                        List.of("id", "code", "nombre", "apellido", "ci", "nacimiento",
                                "genero", "telefono", "email", "direccion", "tipo_sangre",
                                "alergias", "notas_medicas", "contacto_emergencia",
                                "telefono_emergencia", "activo", "usuario",
                                "usuario_email", "creado"),
                        List.of(List.of("1", "PAC-0001", "María", "López", "12345678",
                            "1992-04-18", "Femenino", "70000006", "paciente@clinica.test",
                            "Av. 1", "O+", "Penicilina", "Sin notas", "Ana", "70000001",
                            "Sí", "María López", "paciente@clinica.test",
                            "2026-11-20 19:32"))
                    );
                }
                if (sql.contains("ILIKE")) {
                    return new SqlResult(
                        List.of("id", "nombre", "email", "telefono", "activo", "roles",
                                "paciente", "doctor", "creado"),
                        List.of(List.of("3", "Dr. Carlos Pérez", "doctor@clinica.test",
                            "70000003", "Sí", "doctor", "", "1", "2026-11-20 19:32"))
                    );
                }
                if (sql.contains("WHERE u.id = ?")) {
                    return new SqlResult(
                        List.of("id", "nombre", "email", "telefono", "activo", "roles",
                                "paciente", "doctor", "creado"),
                        List.of(List.of("6", "María López", "paciente@clinica.test",
                            "70000006", "Sí", "paciente", "PAC-0001", "",
                            "2026-11-20 19:32"))
                    );
                }
                if (sql.contains("FROM patients p LEFT JOIN users u")) {
                    return new SqlResult(
                        List.of("id", "code", "nombre", "apellido", "ci", "nacimiento",
                                "genero", "telefono", "email", "usuario", "activo"),
                        List.of(List.of("1", "PAC-0001", "María", "López", "12345678",
                            "1992-04-18", "Femenino", "70000006",
                            "paciente@clinica.test", "María López", "Sí"))
                    );
                }
                return new SqlResult(
                    List.of("id", "nombre", "email", "telefono", "activo", "roles",
                            "paciente", "doctor", "creado"),
                    List.of(List.of("1", "Administrador del Sistema", "admin@clinica.test",
                        "70000001", "Sí", "administrador", "", "", "2026-11-20 19:32"))
                );
            }
        };
    }
}
