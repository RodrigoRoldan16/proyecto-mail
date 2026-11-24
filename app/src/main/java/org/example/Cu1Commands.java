package org.example;

import java.sql.Date;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.mindrot.jbcrypt.BCrypt;

/**
 * CU1: gestión de usuarios y pacientes.
 *
 * <p>Comandos registrados:</p>
 * <ul>
 *   <li>Solo lectura: {@code LISUSR}, {@code VERUSR}, {@code BUSUSR},
 *       {@code LISPAC}, {@code VERPAC}</li>
 *   <li>Escritura: {@code INSUSR}, {@code UPDUSR}, {@code DELUSR},
 *       {@code INSPAC}, {@code UPDPAC}, {@code DELPAC}</li>
 * </ul>
 *
 * <p>Las contraseñas se generan al azar y se guardan con BCrypt; nunca se
 * incluyen en la respuesta. Los datos sensibles tampoco se seleccionan en las
 * consultas de lectura. Las operaciones que abarcan varias tablas usan
 * {@link DataBase#transaction} y todos los parámetros van ligados.</p>
 */
public final class Cu1Commands {

    private static final String MODEL_TYPE = "App\\Models\\User";
    private static final String GUARD_NAME = "web";
    private static final Set<String> USER_FIELDS = Set.of(
        "name", "email", "phone", "active"
    );
    private static final Set<String> PATIENT_FIELDS = Set.of(
        "phone", "email", "address", "allergies", "medical_notes", "active"
    );
    private static final Set<String> GENDERS = Set.of("femenino", "masculino");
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
            .register("INSUSR", "Usuarios",
                "INSUSR[\"name\",\"email\",\"phone\",\"rol\"]",
                "Crea un usuario con contraseña BCrypt y le asigna un rol.",
                Cu1Commands::insertUser)
            .register("UPDUSR", "Usuarios", "UPDUSR[\"id\",\"campo\",\"valor\",...]",
                "Actualiza nombre, email, teléfono o estado de un usuario.",
                Cu1Commands::updateUser)
            .register("DELUSR", "Usuarios", "DELUSR[\"id\"]",
                "Da de baja un usuario (active=false) protegiendo admin/encargado.",
                Cu1Commands::deleteUser)
            .register("BUSUSR", "Usuarios", "BUSUSR[\"texto\"]",
                "Busca usuarios por nombre, email o teléfono (mínimo 2 caracteres).",
                Cu1Commands::searchUsers)
            .register("LISPAC", "Pacientes",
                "LISPAC[\"*\" | \"doctor_id\",\"id\"]",
                "Lista pacientes; el filtro por doctor es opcional.",
                Cu1Commands::listPatients)
            .register("VERPAC", "Pacientes", "VERPAC[\"id\"]",
                "Detalle de un paciente y su usuario asociado.",
                Cu1Commands::viewPatient)
            .register("INSPAC", "Pacientes",
                "INSPAC[\"first_name\",\"last_name\",\"ci\",\"birth_date\",\"gender\"," +
                "\"phone\",\"email\",\"allergies\",\"medical_notes\"]",
                "Crea usuario, rol paciente y ficha con código PAC-#### en transacción.",
                Cu1Commands::insertPatient)
            .register("UPDPAC", "Pacientes", "UPDPAC[\"id\",\"campo\",\"valor\",...]",
                "Actualiza teléfono, email, dirección, alergias, notas o estado.",
                Cu1Commands::updatePatient)
            .register("DELPAC", "Pacientes", "DELPAC[\"id\"]",
                "Da de baja al paciente y a su usuario asociado.",
                Cu1Commands::deletePatient);
    }

    // ------------------------------------------------------------------
    // Usuarios: solo lectura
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
        String like = ReportData.likePattern(text);
        SqlResult rows = db.query(
            USER_SELECT + " WHERE u.name ILIKE ? ESCAPE '\\' "
            + "OR u.email ILIKE ? ESCAPE '\\' "
            + "OR COALESCE(u.phone,'') ILIKE ? ESCAPE '\\' ORDER BY u.id LIMIT ?",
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
    // Usuarios: escritura
    // ------------------------------------------------------------------

    private static String insertUser(ParsedCommand command, DataBase db)
        throws SQLException {
        requireParams(command, 4, 4,
            "INSUSR[\"name\",\"email\",\"phone\",\"rol\"]");
        String name = required(param(command, 0), "El nombre", 255);
        String email = email(param(command, 1), "El email", 255, false);
        String phone = optional(param(command, 2), "El teléfono", 30);
        String role = required(param(command, 3), "El rol", 255);

        long roleId = requireRole(db, role);
        checkEmailAvailable(db, email, 0, 0);

        return db.transaction(() -> {
            checkEmailAvailable(db, email, 0, 0);
            String password = BCrypt.hashpw(
                UUID.randomUUID().toString(), BCrypt.gensalt()
            );
            SqlResult inserted = db.query(
                "INSERT INTO users (name, email, password, phone, active, " +
                "created_at, updated_at) VALUES (?, ?, ?, ?, true, NOW(), NOW()) " +
                "RETURNING id",
                name, email, password, phone
            );
            long id = Long.parseLong(value(inserted, 0, 0));
            db.update(
                "INSERT INTO model_has_roles (role_id, model_type, model_id) " +
                "VALUES (?, ?, ?)",
                roleId, MODEL_TYPE, id
            );
            return HtmlBuilder.success("Usuario " + id + " creado con rol " + role)
                + HtmlBuilder.info(
                    "Contraseña generada y guardada con BCrypt; no se envía por correo."
                );
        });
    }

    private static String updateUser(ParsedCommand command, DataBase db)
        throws SQLException {
        requirePairs(command, "UPDUSR[\"id\",\"campo\",\"valor\",...]");
        long id = positiveId(param(command, 0), "El id de usuario");
        Map<String, String> changes = pairs(command, 1);
        requireChanges(changes);
        requireUser(db, id);
        if (wantsDeactivation(changes)) {
            ensureDeactivationAllowed(db, id);
        }

        List<Object> values = new ArrayList<>();
        StringBuilder sql = new StringBuilder("UPDATE users SET ");
        for (Map.Entry<String, String> entry : changes.entrySet()) {
            String field = entry.getKey();
            if (!USER_FIELDS.contains(field)) {
                throw new IllegalArgumentException("Campo no permitido: " + field);
            }
            if (sql.length() > "UPDATE users SET ".length()) sql.append(", ");
            sql.append(field).append(" = ?");
            if ("email".equals(field)) {
                String email = email(entry.getValue(), "El email", 255, false);
                checkEmailAvailable(db, email, id, patientIdForUser(db, id));
                values.add(email);
            } else {
                values.add(userValue(field, entry.getValue()));
            }
        }
        sql.append(", updated_at = NOW() WHERE id = ?");
        values.add(id);
        int affected = db.update(sql.toString(), values.toArray());
        if (affected == 0) throw new IllegalArgumentException("No existe el usuario " + id);
        return HtmlBuilder.success("Usuario " + id + " actualizado");
    }

    private static String deleteUser(ParsedCommand command, DataBase db)
        throws SQLException {
        requireOne(command, "DELUSR[\"id\"]", "El id de usuario");
        long id = positiveId(command.params().get(0), "El id de usuario");
        requireUser(db, id);
        ensureDeactivationAllowed(db, id);

        int affected = db.update(
            "UPDATE users SET active = false, updated_at = NOW() " +
            "WHERE id = ? AND active = true", id
        );
        if (affected == 0) {
            throw new IllegalArgumentException("El usuario " + id + " ya está inactivo");
        }
        return HtmlBuilder.success("Usuario " + id + " dado de baja");
    }

    // ------------------------------------------------------------------
    // Pacientes: solo lectura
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
    // Pacientes: escritura
    // ------------------------------------------------------------------

    private static String insertPatient(ParsedCommand command, DataBase db)
        throws SQLException {
        requireParams(command, 9, 9,
            "INSPAC[\"first_name\",\"last_name\",\"ci\",\"birth_date\",\"gender\"," +
            "\"phone\",\"email\",\"allergies\",\"medical_notes\"]");
        String firstName = required(param(command, 0), "El nombre", 255);
        String lastName = required(param(command, 1), "El apellido", 255);
        String ci = optional(param(command, 2), "El CI", 20);
        Date birthDate = date(param(command, 3), "La fecha de nacimiento");
        String gender = gender(param(command, 4));
        String phone = optional(param(command, 5), "El teléfono", 30);
        String email = email(param(command, 6), "El email", 255, false);
        String allergies = optional(param(command, 7), "Las alergias", 4000);
        String notes = optional(param(command, 8), "Las notas médicas", 4000);

        long roleId = requireRole(db, "paciente");
        checkEmailAvailable(db, email, 0, 0);
        if (ci != null) checkCiAvailable(db, ci, 0);

        return db.transaction(() -> {
            checkEmailAvailable(db, email, 0, 0);
            if (ci != null) checkCiAvailable(db, ci, 0);
            String code = nextPatientCode(db);
            String password = BCrypt.hashpw(
                UUID.randomUUID().toString(), BCrypt.gensalt()
            );
            SqlResult user = db.query(
                "INSERT INTO users (name, email, password, phone, active, " +
                "created_at, updated_at) VALUES (?, ?, ?, ?, true, NOW(), NOW()) " +
                "RETURNING id",
                firstName + " " + lastName, email, password, phone
            );
            long userId = Long.parseLong(value(user, 0, 0));
            db.update(
                "INSERT INTO model_has_roles (role_id, model_type, model_id) " +
                "VALUES (?, ?, ?)",
                roleId, MODEL_TYPE, userId
            );
            SqlResult patient = db.query(
                "INSERT INTO patients (user_id, code, first_name, last_name, ci, " +
                "birth_date, gender, phone, email, allergies, medical_notes, " +
                "active, created_at, updated_at) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, true, NOW(), NOW()) " +
                "RETURNING id",
                userId, code, firstName, lastName, ci, birthDate, gender,
                phone, email, allergies, notes
            );
            String id = value(patient, 0, 0);
            return HtmlBuilder.success("Paciente " + code + " creado con id " + id
                + " y usuario " + userId)
                + HtmlBuilder.info(
                    "Contraseña generada y guardada con BCrypt; no se envía por correo."
                );
        });
    }

    private static String updatePatient(ParsedCommand command, DataBase db)
        throws SQLException {
        requirePairs(command, "UPDPAC[\"id\",\"campo\",\"valor\",...]");
        long id = positiveId(param(command, 0), "El id de paciente");
        Map<String, String> changes = pairs(command, 1);
        requireChanges(changes);
        SqlResult current = requirePatient(db, id);
        String userId = value(current, 0, 1);
        boolean hasUser = !userId.isEmpty();

        List<Object> values = new ArrayList<>();
        StringBuilder sql = new StringBuilder("UPDATE patients SET ");
        for (Map.Entry<String, String> entry : changes.entrySet()) {
            String field = entry.getKey();
            if (!PATIENT_FIELDS.contains(field)) {
                throw new IllegalArgumentException("Campo no permitido: " + field);
            }
            if (sql.length() > "UPDATE patients SET ".length()) sql.append(", ");
            sql.append(field).append(" = ?");
            if ("email".equals(field)) {
                String email = email(entry.getValue(), "El email", 255, !hasUser);
                if (!email.isEmpty()) {
                    checkEmailAvailable(db, email,
                        hasUser ? Long.parseLong(userId) : 0, id);
                }
                values.add(email.isEmpty() ? null : email);
            } else if ("active".equals(field)) {
                values.add(booleanValue(entry.getValue(), "El estado"));
            } else {
                values.add(optional(entry.getValue(), "El campo " + field, 4000));
            }
        }
        sql.append(", updated_at = NOW() WHERE id = ?");
        values.add(id);

        return db.transaction(() -> {
            if (hasUser && wantsDeactivation(changes)) {
                ensureDeactivationAllowed(db, Long.parseLong(userId));
            }
            int affected = db.update(sql.toString(), values.toArray());
            if (affected == 0) {
                throw new IllegalArgumentException("No existe el paciente " + id);
            }
            if (hasUser && changes.containsKey("email")) {
                String email = email(changes.get("email"), "El email", 255, false);
                db.update("UPDATE users SET email = ?, updated_at = NOW() WHERE id = ?",
                    email, Long.parseLong(userId));
            }
            if (hasUser && changes.containsKey("active")) {
                db.update("UPDATE users SET active = ?, updated_at = NOW() WHERE id = ?",
                    booleanValue(changes.get("active"), "El estado"),
                    Long.parseLong(userId));
            }
            return HtmlBuilder.success("Paciente " + id + " actualizado");
        });
    }

    private static String deletePatient(ParsedCommand command, DataBase db)
        throws SQLException {
        requireOne(command, "DELPAC[\"id\"]", "El id de paciente");
        long id = positiveId(command.params().get(0), "El id de paciente");
        SqlResult current = requirePatient(db, id);
        String userId = value(current, 0, 1);

        return db.transaction(() -> {
            if (!userId.isEmpty()) {
                ensureDeactivationAllowed(db, Long.parseLong(userId));
            }
            db.update(
                "UPDATE patients SET active = false, updated_at = NOW() WHERE id = ?", id
            );
            if (!userId.isEmpty()) {
                db.update(
                    "UPDATE users SET active = false, updated_at = NOW() WHERE id = ?",
                    Long.parseLong(userId)
                );
            }
            return HtmlBuilder.success("Paciente " + id + " dado de baja");
        });
    }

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

    private static void requireParams(
        ParsedCommand command, int min, int max, String usage
    ) {
        if (command.paramCount() < min || command.paramCount() > max) {
            throw new IllegalArgumentException("Uso: " + usage);
        }
    }

    private static void requirePairs(ParsedCommand command, String usage) {
        if (command.paramCount() < 3 || (command.paramCount() - 1) % 2 != 0) {
            throw new IllegalArgumentException("Uso: " + usage);
        }
    }

    private static Map<String, String> pairs(ParsedCommand command, int start) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = start; i + 1 < command.paramCount(); i += 2) {
            map.put(
                command.params().get(i).trim().toLowerCase(Locale.ROOT),
                command.params().get(i + 1)
            );
        }
        return map;
    }

    private static void requireChanges(Map<String, String> changes) {
        if (changes.isEmpty()) {
            throw new IllegalArgumentException("Indica al menos un campo a actualizar");
        }
    }

    private static String param(ParsedCommand command, int index) {
        return index < command.paramCount() ? command.params().get(index) : null;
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

    private static String required(String value, String label, int maxLength) {
        String text = optional(value, label, maxLength);
        if (text == null) throw new IllegalArgumentException(label + " es obligatorio");
        return text;
    }

    private static String optional(String value, String label, int maxLength) {
        if (value == null || value.trim().isEmpty()) return null;
        String text = value.trim();
        if (text.length() > maxLength) {
            throw new IllegalArgumentException(
                label + " supera " + maxLength + " caracteres"
            );
        }
        return text;
    }

    private static String email(String value, String label, int maxLength, boolean allowEmpty) {
        String text = optional(value, label, maxLength);
        if (text == null) {
            if (allowEmpty) return "";
            throw new IllegalArgumentException(label + " es obligatorio");
        }
        if (!text.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) {
            throw new IllegalArgumentException(label + " inválido: " + value);
        }
        return text;
    }

    private static Date date(String value, String label) {
        if (value == null || value.trim().isEmpty()) return null;
        LocalDate day = ReportData.date(value, label);
        if (day.isAfter(LocalDate.now())) {
            throw new IllegalArgumentException(label + " no puede ser futura: " + value);
        }
        return Date.valueOf(day);
    }

    private static String gender(String value) {
        String text = value == null ? "" : value.trim();
        if (text.isEmpty()) return null;
        String normalized = text.toLowerCase(Locale.ROOT);
        if ("f".equals(normalized)) return "Femenino";
        if ("m".equals(normalized)) return "Masculino";
        if (!GENDERS.contains(normalized)) {
            throw new IllegalArgumentException(
                "El género debe ser Femenino o Masculino: " + value
            );
        }
        return normalized.equals("femenino") ? "Femenino" : "Masculino";
    }

    private static boolean booleanValue(String value, String label) {
        String text = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
        return switch (text) {
            case "true", "sí", "si", "1" -> true;
            case "false", "no", "0" -> false;
            default -> throw new IllegalArgumentException(
                label + " debe ser true/false, sí/no o 1/0: " + value
            );
        };
    }

    private static Object userValue(String field, String value) {
        return switch (field) {
            case "name" -> required(value, "El nombre", 255);
            case "phone" -> optional(value, "El teléfono", 30);
            case "active" -> booleanValue(value, "El estado");
            default -> throw new IllegalArgumentException("Campo no permitido: " + field);
        };
    }

    /** Indica si el cambio solicita dejar inactivo al usuario/paciente. */
    private static boolean wantsDeactivation(Map<String, String> changes) {
        return changes.containsKey("active")
            && !booleanValue(changes.get("active"), "El estado");
    }

    /**
     * Impide desactivar al último usuario activo con rol administrador o
     * encargado. Se usa en todas las vías de baja lógica, no solo en DELUSR.
     */
    private static void ensureDeactivationAllowed(DataBase db, long userId)
        throws SQLException {
        SqlResult current = db.query(
            "SELECT active::text FROM users WHERE id = ?", userId
        );
        if (current.isEmpty() || !"true".equalsIgnoreCase(value(current, 0, 0))) {
            return;
        }
        SqlResult roles = db.query(
            "SELECT r.name FROM roles r " +
            "JOIN model_has_roles m ON m.role_id = r.id " +
            "WHERE m.model_type = ? AND m.model_id = ?",
            MODEL_TYPE, userId
        );
        for (List<String> row : roles.rows()) {
            String role = value(row, 0).toLowerCase(Locale.ROOT);
            if ("administrador".equals(role) || "encargado".equals(role)) {
                SqlResult active = db.query(
                    "SELECT COUNT(*) FROM users u " +
                    "JOIN model_has_roles m ON m.model_id = u.id " +
                    "JOIN roles r ON r.id = m.role_id " +
                    "WHERE m.model_type = ? AND lower(r.name) = ? " +
                    "AND u.active = true AND u.id <> ?",
                    MODEL_TYPE, role, userId
                );
                if (Long.parseLong(value(active, 0, 0)) == 0) {
                    throw new IllegalArgumentException(
                        "No se puede dar de baja al último " + role + " activo"
                    );
                }
            }
        }
    }

    private static long requireRole(DataBase db, String role) throws SQLException {
        SqlResult row = db.query(
            "SELECT id FROM roles WHERE lower(name) = lower(?) AND guard_name = ?",
            role, GUARD_NAME
        );
        if (row.isEmpty()) {
            throw new IllegalArgumentException("No existe el rol " + role);
        }
        return Long.parseLong(value(row, 0, 0));
    }

    private static SqlResult requireUser(DataBase db, long id) throws SQLException {
        SqlResult row = db.query(
            "SELECT id::text, email FROM users WHERE id = ?", id
        );
        if (row.isEmpty()) throw new IllegalArgumentException("No existe el usuario " + id);
        return row;
    }

    private static long patientIdForUser(DataBase db, long userId) throws SQLException {
        SqlResult row = db.query("SELECT id FROM patients WHERE user_id = ?", userId);
        return row.isEmpty() ? 0 : Long.parseLong(value(row, 0, 0));
    }

    private static SqlResult requirePatient(DataBase db, long id) throws SQLException {
        SqlResult row = db.query(
            "SELECT id::text, COALESCE(user_id::text,'') FROM patients WHERE id = ?", id
        );
        if (row.isEmpty()) throw new IllegalArgumentException("No existe el paciente " + id);
        return row;
    }

    private static void checkEmailAvailable(
        DataBase db, String email, long excludeUserId, long excludePatientId
    ) throws SQLException {
        if (email == null || email.isEmpty()) return;
        if (!db.query(
            "SELECT id FROM users WHERE lower(email) = lower(?) AND id <> ?",
            email, excludeUserId
        ).isEmpty()) {
            throw new IllegalArgumentException("Ya existe un usuario con el email " + email);
        }
        if (!db.query(
            "SELECT id FROM patients WHERE lower(email) = lower(?) AND id <> ?",
            email, excludePatientId
        ).isEmpty()) {
            throw new IllegalArgumentException("Ya existe un paciente con el email " + email);
        }
    }

    private static void checkCiAvailable(DataBase db, String ci, long excludeId)
        throws SQLException {
        if (!db.query(
            "SELECT id FROM patients WHERE ci = ? AND id <> ?", ci, excludeId
        ).isEmpty()) {
            throw new IllegalArgumentException("Ya existe un paciente con el CI " + ci);
        }
    }

    private static String nextPatientCode(DataBase db) throws SQLException {
        SqlResult row = db.query(
            "SELECT COALESCE(MAX(NULLIF(regexp_replace(code,'[^0-9]','','g'),'')::int),0) + 1 " +
            "FROM patients"
        );
        return String.format(Locale.ROOT, "PAC-%04d", Integer.parseInt(value(row, 0, 0)));
    }

    private static String value(SqlResult result, int row, int column) {
        return ReportData.cell(result, row, column);
    }

    private static String value(List<String> row, int column) {
        return column < row.size() && row.get(column) != null ? row.get(column).trim() : "";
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
