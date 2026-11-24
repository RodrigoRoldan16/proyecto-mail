package org.example;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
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
        assertTrue(sql.get().contains(
            "u.name ILIKE ? ESCAPE '\\' OR u.email ILIKE ? ESCAPE '\\'"),
            "No busca por nombre y email: " + sql.get());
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

    @Test
    void validaComandosDeEscritura() {
        WriteCu1Db db = new WriteCu1Db();
        assertRechazado(db, "INSUSR[\"a\",\"b\",\"c\"]", "Uso: INSUSR");
        assertRechazado(db, "INSUSR[\"a\",\"correo-mal\",\"\",\"paciente\"]", "email inválido");
        assertRechazado(db, "UPDUSR[\"1\",\"campo\",\"x\"]", "Campo no permitido");
        assertRechazado(db, "DELUSR[\"abc\"]", "id de usuario inválido");
        assertRechazado(db,
            "INSPAC[\"a\",\"b\",\"123\",\"2026-13-01\",\"Femenino\",\"\",\"p@e.com\",\"\",\"\"]",
            "inválida");
        assertRechazado(db,
            "INSPAC[\"a\",\"b\",\"123\",\"1990-01-01\",\"X\",\"\",\"p@e.com\",\"\",\"\"]",
            "género");
        assertRechazado(db, "UPDPAC[\"1\",\"campo\",\"x\"]", "Campo no permitido");
        assertRechazado(db, "DELPAC[\"0\"]", "id de paciente inválido");
    }

    @Test
    void creaUsuarioConBcryptYRol() {
        WriteCu1Db db = new WriteCu1Db();

        String html = dispatcher.dispatch(
            "INSUSR[\"Carlos Nuevo\",\"nuevo@clinica.test\",\"70000099\",\"doctor\"]", db
        );

        assertFalse(html.contains("Error de"), html);
        assertTrue(html.contains("Usuario 7 creado con rol doctor"), html);
        assertFalse(html.contains("$2"), "La respuesta filtró el hash");
        String hash = String.valueOf(db.insertParams.get().get(2));
        assertTrue(hash.matches("^\\$2[aby]\\$\\d{2}\\$.+"), "No es BCrypt: " + hash);
        assertEquals(1, db.transacciones.get());
        assertTrue(db.actualizaciones.get(0).contains("INSERT INTO model_has_roles"));
    }

    @Test
    void rechazaEmailDuplicadoAlCrearUsuario() {
        WriteCu1Db db = new WriteCu1Db();
        db.emailUsuarioOcupado = true;

        String html = dispatcher.dispatch(
            "INSUSR[\"Carlos\",\"ocupado@clinica.test\",\"\",\"paciente\"]", db
        );

        assertTrue(html.contains("Ya existe un usuario con el email"), html);
        assertTrue(db.actualizaciones.isEmpty());
    }

    @Test
    void creaPacienteConCodigoYUsuarioEnTransaccion() {
        WriteCu1Db db = new WriteCu1Db();

        String html = dispatcher.dispatch(
            "INSPAC[\"Ana\",\"Nueva\",\"99999998\",\"1995-06-15\",\"Femenino\"," +
            "\"70000100\",\"anueva@clinica.test\",\"Penicilina\",\"Nota\"]", db
        );

        assertFalse(html.contains("Error de"), html);
        assertTrue(html.contains("PAC-0004"), html);
        assertTrue(html.contains("usuario 7"), html);
        assertEquals(1, db.transacciones.get());
        assertTrue(db.pacienteParams.get().contains("PAC-0004"),
            "No ligó el código: " + db.pacienteParams.get());
        assertTrue(db.pacienteParams.get().contains("Femenino"),
            "No normalizó el género: " + db.pacienteParams.get());
        assertTrue(String.valueOf(db.insertParams.get().get(2)).startsWith("$2"),
            "El usuario del paciente no tiene BCrypt");
    }

    @Test
    void actualizaUsuarioConCamposPermitidos() {
        WriteCu1Db db = new WriteCu1Db();

        String html = dispatcher.dispatch(
            "UPDUSR[\"6\",\"name\",\"María Actualizada\",\"phone\",\"70000200\"]", db
        );

        assertFalse(html.contains("Error de"), html);
        assertTrue(db.actualizaciones.get(0).contains("UPDATE users SET"),
            db.actualizaciones.get(0));
        assertTrue(db.actualizaciones.get(0).contains("name = ?"),
            db.actualizaciones.get(0));
        assertTrue(db.actualizaciones.get(0).contains("phone = ?"),
            db.actualizaciones.get(0));
    }

    @Test
    void updateUsuarioNoPuedeDesactivarAlUltimoAdministrador() {
        WriteCu1Db db = new WriteCu1Db();
        db.rolesDelUsuario = List.of(List.of("administrador"));
        db.otrosActivosDelRol = 0;

        String html = dispatcher.dispatch(
            "UPDUSR[\"1\",\"active\",\"false\"]", db
        );

        assertTrue(html.contains("último administrador activo"), html);
        assertTrue(db.actualizaciones.isEmpty(), "No debió desactivar al usuario");
    }

    @Test
    void updatePacienteNoPuedeDesactivarAlUltimoEncargado() {
        WriteCu1Db db = new WriteCu1Db();
        db.rolesDelUsuario = List.of(List.of("encargado"));
        db.otrosActivosDelRol = 0;

        String html = dispatcher.dispatch(
            "UPDPAC[\"4\",\"active\",\"false\"]", db
        );

        assertTrue(html.contains("último encargado activo"), html);
        assertTrue(db.actualizaciones.isEmpty(), "No debió desactivar al usuario");
    }

    @Test
    void protegeAlUltimoAdministradorActivo() {
        WriteCu1Db db = new WriteCu1Db();
        db.rolesDelUsuario = List.of(List.of("administrador"));
        db.otrosActivosDelRol = 0;

        String html = dispatcher.dispatch("DELUSR[\"1\"]", db);

        assertTrue(html.contains("último administrador activo"), html);
        assertTrue(db.actualizaciones.isEmpty(), "No debió desactivar al usuario");
    }

    @Test
    void actualizaPacienteYSincronizaUsuario() {
        WriteCu1Db db = new WriteCu1Db();

        String html = dispatcher.dispatch(
            "UPDPAC[\"4\",\"email\",\"sincronizado@clinica.test\",\"active\",\"false\"]", db
        );

        assertFalse(html.contains("Error de"), html);
        assertEquals(1, db.transacciones.get());
        assertTrue(db.actualizaciones.stream()
            .anyMatch(sql -> sql.startsWith("UPDATE patients SET")), db.actualizaciones.toString());
        assertTrue(db.actualizaciones.stream()
            .anyMatch(sql -> sql.contains("UPDATE users SET email = ?")), db.actualizaciones.toString());
        assertTrue(db.actualizaciones.stream()
            .anyMatch(sql -> sql.contains("UPDATE users SET active = ?")), db.actualizaciones.toString());
    }

    @Test
    void bajaPacienteDesactivaSuUsuario() {
        WriteCu1Db db = new WriteCu1Db();

        String html = dispatcher.dispatch("DELPAC[\"4\"]", db);

        assertFalse(html.contains("Error de"), html);
        assertEquals(1, db.transacciones.get());
        assertTrue(db.actualizaciones.stream()
            .anyMatch(sql -> sql.contains("UPDATE patients SET active = false")),
            db.actualizaciones.toString());
        assertTrue(db.actualizaciones.stream()
            .anyMatch(sql -> sql.contains("UPDATE users SET active = false")),
            db.actualizaciones.toString());
    }

    private void assertRechazado(String subject, String expected) {
        String html = dispatcher.dispatch(subject, null);
        assertTrue(html.contains("Error de validación"), subject);
        assertTrue(html.contains(expected), subject + " → " + expected);
    }

    private void assertRechazado(DataBase db, String subject, String expected) {
        String html = dispatcher.dispatch(subject, db);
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

    /** BD falsa para la fase de escritura de CU1. */
    private static final class WriteCu1Db extends DataBase {

        private final AtomicReference<String> sql = new AtomicReference<>();
        private final AtomicReference<List<Object>> params = new AtomicReference<>();
        private final AtomicReference<List<Object>> insertParams = new AtomicReference<>();
        private final AtomicReference<List<Object>> pacienteParams = new AtomicReference<>();
        private final List<String> actualizaciones = new ArrayList<>();
        private final List<List<Object>> paramsActualizacion = new ArrayList<>();
        private final AtomicInteger transacciones = new AtomicInteger();
        private boolean emailUsuarioOcupado;
        private List<List<String>> rolesDelUsuario = List.of(List.of("paciente"));
        private long otrosActivosDelRol = 1;
        private boolean usuarioActivo = true;

        private WriteCu1Db() {
            super(Config.fromEnvironment());
        }

        @Override
        public SqlResult query(String consulta, Object... valores) throws SQLException {
            sql.set(consulta);
            params.set(Arrays.asList(valores));
            if (consulta.contains("FROM roles WHERE lower(name)")) {
                return fila("id", "5");
            }
            if (consulta.contains("SELECT id FROM users WHERE lower(email)")) {
                return emailUsuarioOcupado
                    ? fila("id", "9")
                    : new SqlResult(List.of("id"), List.of());
            }
            if (consulta.contains("SELECT id FROM patients WHERE lower(email)")) {
                return new SqlResult(List.of("id"), List.of());
            }
            if (consulta.contains("SELECT id FROM patients WHERE ci = ?")) {
                return new SqlResult(List.of("id"), List.of());
            }
            if (consulta.contains("MAX(NULLIF")) {
                return fila("next", "4");
            }
            if (consulta.contains("INSERT INTO users")) {
                insertParams.set(Arrays.asList(valores));
                return fila("id", "7");
            }
            if (consulta.contains("INSERT INTO patients")) {
                pacienteParams.set(Arrays.asList(valores));
                return fila("id", "4");
            }
            if (consulta.contains("SELECT id::text, email FROM users WHERE id = ?")) {
                return new SqlResult(
                    List.of("id", "email"),
                    List.of(List.of("6", "paciente@clinica.test"))
                );
            }
            if (consulta.contains("SELECT id FROM patients WHERE user_id = ?")) {
                return fila("id", "4");
            }
            if (consulta.contains("SELECT id::text, COALESCE(user_id::text")
                && consulta.contains("FROM patients WHERE id = ?")) {
                return new SqlResult(
                    List.of("id", "user_id"), List.of(List.of("4", "6"))
                );
            }
            if (consulta.contains("SELECT active::text FROM users WHERE id = ?")) {
                return fila("active", String.valueOf(usuarioActivo));
            }
            if (consulta.contains("SELECT r.name FROM roles r")) {
                return new SqlResult(List.of("name"), rolesDelUsuario);
            }
            if (consulta.contains("SELECT COUNT(*) FROM users u")) {
                return fila("count", String.valueOf(otrosActivosDelRol));
            }
            throw new AssertionError("SQL inesperado: " + consulta);
        }

        @Override
        public int update(String consulta, Object... valores) {
            actualizaciones.add(consulta);
            paramsActualizacion.add(Arrays.asList(valores));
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
