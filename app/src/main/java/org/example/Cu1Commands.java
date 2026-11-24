package org.example;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * CU1 (fase de solo lectura): consulta de usuarios y pacientes.
 *
 * <p>Comandos registrados:</p>
 * <ul>
 *   <li>{@code LISUSR["*"]} y {@code LISUSR["rol","paciente"]}</li>
 *   <li>{@code VERUSR["id"]}</li>
 *   <li>{@code BUSUSR["texto"]}</li>
 *   <li>{@code LISPAC["*"]} y {@code LISPAC["doctor_id","3"]}</li>
 *   <li>{@code VERPAC["id"]}</li>
 * </ul>
 *
 * <p>No escribe en la base. Los roles se leen de `model_has_roles`/`roles` y
 * los datos sensibles (`password`, `two_factor_*`, `remember_token`) nunca se
 * seleccionan. Las altas, actualizaciones y bajas quedan para la fase de
 * escritura de CU1, que necesitará BCrypt, códigos y una transacción.</p>
 */
public final class Cu1Commands {

    private static final String MODEL_TYPE = "App\\Models\\User";
    private static int maxRows = 500;

    private Cu1Commands() {}

    /** Registra CU1 con el límite por defecto de 500 filas. */
    public static void register(CommandDispatcher dispatcher) {
        register(dispatcher, 500);
    }

    /** Registra CU1 con el límite de filas leído de configuración. */
    public static void register(CommandDispatcher dispatcher, int maxRows) {
        Cu1Commands.maxRows = Math.max(1, maxRows);
        dispatcher
            .register("LISUSR", "Usuarios",
                "LISUSR[\"*\" | \"rol\",\"nombre_rol\"]",
                "Lista usuarios con sus roles; el filtro es opcional.",
                Cu1Commands::listUsers)
            .register("VERUSR", "Usuarios", "VERUSR[\"id\"]",
                "Detalle de un usuario, sin contraseñas ni secretos.",
                Cu1Commands::viewUser)
            .register("BUSUSR", "Usuarios", "BUSUSR[\"texto\"]",
                "Busca usuarios por nombre, email o teléfono (mínimo 2 caracteres).",
                Cu1Commands::searchUsers)
            .register("LISPAC", "Pacientes",
                "LISPAC[\"*\" | \"doctor_id\",\"id\"]",
                "Lista pacientes; el filtro por doctor es opcional.",
                Cu1Commands::listPatients)
            .register("VERPAC", "Pacientes", "VERPAC[\"id\"]",
                "Detalle de un paciente y su usuario asociado.",
                Cu1Commands::viewPatient);
    }

    // ------------------------------------------------------------------
    // Usuarios
    // ------------------------------------------------------------------

    private static String listUsers(ParsedCommand command, DataBase db)
        throws SQLException {
        if (command.paramCount() > 2
            || (command.paramCount() == 1
                && !"*".equals(command.params().get(0).trim()))) {
            throw new IllegalArgumentException(
                "Uso: LISUSR[\"*\" | \"rol\",\"nombre_rol\"]"
            );
        }
        String role = command.paramCount() == 2
            ? command.params().get(1).trim() : "";
        if (command.paramCount() == 2
            && !"rol".equals(command.params().get(0).trim().toLowerCase(Locale.ROOT))
            && !"role".equals(command.params().get(0).trim().toLowerCase(Locale.ROOT))) {
            throw new IllegalArgumentException(
                "El filtro de LISUSR debe ser \"rol\": " + command.params().get(0)
            );
        }
        if (command.paramCount() == 2 && role.isEmpty()) {
            throw new IllegalArgumentException("El rol a filtrar es obligatorio");
        }

        List<Object> params = new ArrayList<>();
        // El primer ? pertenece al subquery de roles de USER_SELECT.
        params.add(MODEL_TYPE);
        String where = role.isEmpty() ? "" : " WHERE EXISTS ("
            + "SELECT 1 FROM model_has_roles m JOIN roles r ON r.id = m.role_id "
            + "WHERE m.model_type = ? AND m.model_id = u.id "
            + "AND lower(r.name) = lower(?))";
        if (!role.isEmpty()) {
            params.add(MODEL_TYPE);
            params.add(role);
        }
        params.add(maxRows + 1);
        SqlResult rows = db.query(USER_SELECT + where + " ORDER BY u.id LIMIT ?",
            params.toArray());

        String label = role.isEmpty() ? "todos los roles" : "rol " + role;
        return HtmlBuilder.info("Usuarios activos e inactivos | " + label)
            + limitedTable(rows, "usuarios");
    }

    private static String viewUser(ParsedCommand command, DataBase db)
        throws SQLException {
        requireOne(command, "VERUSR[\"id\"]", "El id de usuario");
        long id = positiveId(command.params().get(0), "El id de usuario");
        SqlResult row = db.query(USER_SELECT + " WHERE u.id = ?", MODEL_TYPE, id);
        if (row.isEmpty()) {
            return HtmlBuilder.info("No existe un usuario con id " + id);
        }
        return HtmlBuilder.detailTable(
            "Usuario #" + id,
            List.of("ID", "Nombre", "Email", "Teléfono", "Activo", "Roles",
                    "Paciente", "Doctor", "Creado"),
            List.of(
                value(row, 0, 0), value(row, 0, 1), value(row, 0, 2),
                value(row, 0, 3), value(row, 0, 4), value(row, 0, 5),
                value(row, 0, 6), value(row, 0, 7), value(row, 0, 8)
            )
        );
    }

    private static String searchUsers(ParsedCommand command, DataBase db)
        throws SQLException {
        requireOne(command, "BUSUSR[\"texto\"]", "El texto a buscar");
        String text = command.params().get(0).trim();
        if (text.length() < 2) {
            throw new IllegalArgumentException(
                "El texto a buscar debe tener al menos 2 caracteres"
            );
        }
        String like = "%" + text + "%";
        SqlResult rows = db.query(
            USER_SELECT + " WHERE u.name ILIKE ? OR u.email ILIKE ? "
            + "OR COALESCE(u.phone,'') ILIKE ? ORDER BY u.id LIMIT ?",
            MODEL_TYPE, like, like, like, maxRows + 1
        );
        return HtmlBuilder.info("Usuarios que coinciden con \"" + text + "\"")
            + limitedTable(rows, "usuarios");
    }

    private static final String USER_SELECT =
        "SELECT u.id::text AS id, u.name AS nombre, u.email, " +
        "COALESCE(u.phone,'') AS telefono, " +
        "CASE WHEN u.active THEN 'Sí' ELSE 'No' END AS activo, " +
        "COALESCE((SELECT string_agg(r.name, ', ' ORDER BY r.name) " +
        "FROM model_has_roles m JOIN roles r ON r.id = m.role_id " +
        "WHERE m.model_type = ? AND m.model_id = u.id),'') AS roles, " +
        "COALESCE((SELECT p.code FROM patients p WHERE p.user_id = u.id " +
        "ORDER BY p.id LIMIT 1),'') AS paciente, " +
        "COALESCE((SELECT d.id::text FROM doctors d WHERE d.user_id = u.id " +
        "ORDER BY d.id LIMIT 1),'') AS doctor, " +
        "COALESCE(to_char(u.created_at,'YYYY-MM-DD HH24:MI'),'') AS creado " +
        "FROM users u";

    // ------------------------------------------------------------------
    // Pacientes
    // ------------------------------------------------------------------

    private static String listPatients(ParsedCommand command, DataBase db)
        throws SQLException {
        if (command.paramCount() > 2
            || (command.paramCount() == 1
                && !"*".equals(command.params().get(0).trim()))) {
            throw new IllegalArgumentException(
                "Uso: LISPAC[\"*\" | \"doctor_id\",\"id\"]"
            );
        }
        String where = "";
        List<Object> params = new ArrayList<>();
        String label = "todos los pacientes";
        if (command.paramCount() == 2) {
            String field = command.params().get(0).trim().toLowerCase(Locale.ROOT);
            if (!"doctor_id".equals(field)) {
                throw new IllegalArgumentException(
                    "El filtro de LISPAC debe ser \"doctor_id\": " + command.params().get(0)
                );
            }
            long doctorId = positiveId(command.params().get(1), "El doctor_id");
            where = " WHERE EXISTS (SELECT 1 FROM appointments a "
                + "WHERE a.patient_id = p.id AND a.doctor_id = ?)";
            params.add(doctorId);
            label = "pacientes atendidos por el doctor " + doctorId;
        }
        params.add(maxRows + 1);
        SqlResult rows = db.query(PATIENT_SELECT + where + " ORDER BY p.id LIMIT ?",
            params.toArray());
        return HtmlBuilder.info(label) + limitedTable(rows, "pacientes");
    }

    private static String viewPatient(ParsedCommand command, DataBase db)
        throws SQLException {
        requireOne(command, "VERPAC[\"id\"]", "El id de paciente");
        long id = positiveId(command.params().get(0), "El id de paciente");
        SqlResult row = db.query(
            "SELECT p.id::text AS id, p.code, p.first_name AS nombre, " +
            "p.last_name AS apellido, COALESCE(p.ci,'') AS ci, " +
            "COALESCE(to_char(p.birth_date,'YYYY-MM-DD'),'') AS nacimiento, " +
            "COALESCE(p.gender,'') AS genero, COALESCE(p.phone,'') AS telefono, " +
            "COALESCE(p.email,'') AS email, COALESCE(p.address,'') AS direccion, " +
            "COALESCE(p.blood_type,'') AS tipo_sangre, " +
            "COALESCE(p.allergies,'') AS alergias, " +
            "COALESCE(p.medical_notes,'') AS notas_medicas, " +
            "COALESCE(p.emergency_contact_name,'') AS contacto_emergencia, " +
            "COALESCE(p.emergency_contact_phone,'') AS telefono_emergencia, " +
            "CASE WHEN p.active THEN 'Sí' ELSE 'No' END AS activo, " +
            "COALESCE(u.name,'') AS usuario, COALESCE(u.email,'') AS usuario_email, " +
            "COALESCE(to_char(p.created_at,'YYYY-MM-DD HH24:MI'),'') AS creado " +
            "FROM patients p LEFT JOIN users u ON u.id = p.user_id WHERE p.id = ?",
            id
        );
        if (row.isEmpty()) {
            return HtmlBuilder.info("No existe un paciente con id " + id);
        }
        return HtmlBuilder.detailTable(
            "Paciente #" + id + " (" + value(row, 0, 1) + ")",
            List.of("ID", "Código", "Nombre", "Apellido", "CI", "Nacimiento",
                    "Género", "Teléfono", "Email", "Dirección", "Tipo de sangre",
                    "Alergias", "Notas médicas", "Contacto de emergencia",
                    "Teléfono de emergencia", "Activo", "Usuario", "Email usuario",
                    "Creado"),
            List.of(
                value(row, 0, 0), value(row, 0, 1), value(row, 0, 2),
                value(row, 0, 3), value(row, 0, 4), value(row, 0, 5),
                value(row, 0, 6), value(row, 0, 7), value(row, 0, 8),
                value(row, 0, 9), value(row, 0, 10), value(row, 0, 11),
                value(row, 0, 12), value(row, 0, 13), value(row, 0, 14),
                value(row, 0, 15), value(row, 0, 16), value(row, 0, 17),
                value(row, 0, 18)
            )
        );
    }

    private static final String PATIENT_SELECT =
        "SELECT p.id::text AS id, p.code, p.first_name AS nombre, " +
        "p.last_name AS apellido, COALESCE(p.ci,'') AS ci, " +
        "COALESCE(to_char(p.birth_date,'YYYY-MM-DD'),'') AS nacimiento, " +
        "COALESCE(p.gender,'') AS genero, COALESCE(p.phone,'') AS telefono, " +
        "COALESCE(p.email,'') AS email, COALESCE(u.name,'') AS usuario, " +
        "CASE WHEN p.active THEN 'Sí' ELSE 'No' END AS activo " +
        "FROM patients p LEFT JOIN users u ON u.id = p.user_id";

    // ------------------------------------------------------------------
    // Utilidades
    // ------------------------------------------------------------------

    private static void requireOne(ParsedCommand command, String usage, String label) {
        if (command.paramCount() != 1) {
            throw new IllegalArgumentException("Uso: " + usage);
        }
        if (command.params().get(0) == null || command.params().get(0).isBlank()) {
            throw new IllegalArgumentException(label + " es obligatorio");
        }
    }

    private static long positiveId(String value, String label) {
        try {
            long id = Long.parseLong(value == null ? "" : value.trim());
            if (id <= 0) throw new NumberFormatException();
            return id;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(label + " inválido: " + value);
        }
    }

    private static String value(SqlResult result, int row, int column) {
        return ReportData.cell(result, row, column);
    }

    private static String limitedTable(SqlResult result, String label) {
        if (result.rows().size() > maxRows) {
            return HtmlBuilder.info(
                "La lista de " + label + " supera el máximo de " + maxRows +
                " filas por correo. Añade un filtro para acotarla."
            );
        }
        return HtmlBuilder.table(result);
    }
}
