package org.example;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.SQLException;
import java.sql.Time;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * CU2: gestión de especialidades, doctores y horarios.
 *
 * <p>Comandos registrados:</p>
 * <ul>
 *   <li>{@code LISESP["*"]}, {@code INSESP[...]}, {@code UPDESP[...]}, {@code DELESP["id"]}</li>
 *   <li>{@code LISDOC["*"]}, {@code VERDOC["id"]}, {@code INSDOC[...]}, {@code UPDDOC[...]}</li>
 *   <li>{@code LISHOR["doctor_id"]}, {@code INSHOR[...]}, {@code UPDHOR[...]}, {@code DELHOR["id"]}</li>
 *   <li>{@code AGENDA["doctor_id","YYYY-MM-DD"]}</li>
 * </ul>
 *
 * <p>No incluye autorización por rol: eso queda para la Fase 0. Todas las
 * sentencias usan parámetros ligados y los nombres de columna se validan
 * contra listas blancas antes de construir el SQL dinámico.</p>
 */
public final class Cu2Commands {

    private static final Set<String> SPECIALTY_FIELDS = Set.of(
        "name", "description", "color", "active"
    );
    private static final Set<String> DOCTOR_FIELDS = Set.of(
        "specialty_id", "license_number", "hire_date", "commission_rate",
        "color", "notes", "active"
    );
    private static final Set<String> SCHEDULE_FIELDS = Set.of(
        "doctor_id", "weekday", "start_time", "end_time", "slot_minutes",
        "room", "active"
    );
    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter H_MM_INPUT = DateTimeFormatter.ofPattern("H:mm");

    private static int maxRows = 500;

    private Cu2Commands() {}

    /** Registra todos los comandos de CU2 con el límite por defecto de 500 filas. */
    public static void register(CommandDispatcher dispatcher) {
        register(dispatcher, 500);
    }

    /** Registra CU2 con el límite de filas leído de configuración. */
    public static void register(CommandDispatcher dispatcher, int maxRows) {
        Cu2Commands.maxRows = Math.max(1, maxRows);
        dispatcher
            .register("LISESP", "Especialidades", "LISESP[\"*\" | \"texto\"]",
                "Lista especialidades; el filtro es opcional.",
                Cu2Commands::listSpecialties)
            .register("INSESP", "Especialidades", "INSESP[\"nombre\",\"descripción\",\"color\"]",
                "Crea una especialidad; el nombre es único.",
                Cu2Commands::insertSpecialty)
            .register("UPDESP", "Especialidades", "UPDESP[\"id\",\"campo\",\"valor\",...]",
                "Actualiza name, description, color o active.",
                Cu2Commands::updateSpecialty)
            .register("DELESP", "Especialidades", "DELESP[\"id\"]",
                "Desactiva una especialidad (baja lógica).",
                Cu2Commands::deleteSpecialty)
            .register("LISDOC", "Doctores", "LISDOC[\"*\" | \"texto\"]",
                "Lista doctores con su especialidad; el filtro es opcional.",
                Cu2Commands::listDoctors)
            .register("VERDOC", "Doctores", "VERDOC[\"id\"]",
                "Muestra el detalle de un doctor.",
                Cu2Commands::viewDoctor)
            .register("INSDOC", "Doctores",
                "INSDOC[\"user_id\",\"specialty_id\",\"matrícula\",\"comisión\",\"color\",\"notas\"]",
                "Crea el perfil de doctor para un usuario existente.",
                Cu2Commands::insertDoctor)
            .register("UPDDOC", "Doctores", "UPDDOC[\"id\",\"campo\",\"valor\",...]",
                "Actualiza specialty_id, license_number, hire_date, commission_rate, color, notes o active.",
                Cu2Commands::updateDoctor)
            .register("LISHOR", "Horarios y agenda", "LISHOR[\"doctor_id\"]",
                "Lista los horarios de un doctor.",
                Cu2Commands::listSchedules)
            .register("INSHOR", "Horarios y agenda",
                "INSHOR[\"doctor_id\",\"weekday\",\"inicio\",\"fin\",\"slot_minutes\",\"consultorio\"]",
                "Crea un bloque de horario; weekday 1-7 y horas HH:MM.",
                Cu2Commands::insertSchedule)
            .register("UPDHOR", "Horarios y agenda", "UPDHOR[\"id\",\"campo\",\"valor\",...]",
                "Actualiza cualquier campo de un horario.",
                Cu2Commands::updateSchedule)
            .register("DELHOR", "Horarios y agenda", "DELHOR[\"id\"]",
                "Desactiva un horario (baja lógica).",
                Cu2Commands::deleteSchedule)
            .register("AGENDA", "Horarios y agenda", "AGENDA[\"doctor_id\",\"YYYY-MM-DD\"]",
                "Muestra las franjas del día con citas y espacios libres.",
                Cu2Commands::agenda);
    }

    // ------------------------------------------------------------------
    // CU2.1 Especialidades
    // ------------------------------------------------------------------

    private static String listSpecialties(ParsedCommand command, DataBase db)
        throws SQLException {
        String filter = command.paramCount() == 0
            ? "*"
            : command.params().get(0).trim();
        String select =
            "SELECT id, name AS nombre, COALESCE(description,'') AS descripcion, " +
            "COALESCE(color,'') AS color, active AS activo FROM specialties";
        if (filter.isEmpty() || filter.equals("*")) {
            return limitedTable(
                db.query(select + " ORDER BY name LIMIT ?", maxRows + 1),
                "especialidades"
            );
        }
        String like = ReportData.likePattern(filter);
        return limitedTable(db.query(
            select + " WHERE name ILIKE ? ESCAPE '\\' " +
            "OR COALESCE(description,'') ILIKE ? ESCAPE '\\' " +
            "ORDER BY name LIMIT ?", like, like, maxRows + 1
        ), "especialidades");
    }

    private static String insertSpecialty(ParsedCommand command, DataBase db)
        throws SQLException {
        requireParams(command, 2, 3,
            "INSESP[\"nombre\",\"descripción\",\"color\"]");
        String name = required(param(command, 0), "El nombre", 255);
        String description = optional(param(command, 1), "La descripción", 2000);
        String color = optional(param(command, 2), "El color", 20);

        if (!db.query(
            "SELECT id FROM specialties WHERE lower(name) = lower(?)", name
        ).isEmpty()) {
            throw new IllegalArgumentException(
                "Ya existe una especialidad con el nombre " + name
            );
        }

        SqlResult inserted = db.query(
            "INSERT INTO specialties " +
            "(name, description, color, active, created_at, updated_at) " +
            "VALUES (?, ?, ?, true, NOW(), NOW()) RETURNING id",
            name, description, color
        );
        String id = inserted.rows().get(0).get(0);
        return HtmlBuilder.success("Especialidad creada con id " + id) +
            HtmlBuilder.info("Nombre: " + name);
    }

    private static String updateSpecialty(ParsedCommand command, DataBase db)
        throws SQLException {
        requirePairs(command, "UPDESP[\"id\",\"campo\",\"valor\",...]");
        long id = id(param(command, 0), "El id");
        Map<String, String> changes = pairs(command, 1);
        if (changes.isEmpty()) {
            throw new IllegalArgumentException("Indica al menos un campo a actualizar");
        }
        requireSpecialty(db, id);

        if (changes.containsKey("name")) {
            String newName = required(changes.get("name"), "El nombre", 255);
            if (!db.query(
                "SELECT id FROM specialties " +
                "WHERE lower(name) = lower(?) AND id <> ?", newName, id
            ).isEmpty()) {
                throw new IllegalArgumentException(
                    "Ya existe otra especialidad con el nombre " + newName
                );
            }
        }

        List<Object> values = new ArrayList<>();
        StringBuilder sql = new StringBuilder("UPDATE specialties SET ");
        boolean first = true;
        for (Map.Entry<String, String> entry : changes.entrySet()) {
            String field = entry.getKey();
            if (!SPECIALTY_FIELDS.contains(field)) {
                throw new IllegalArgumentException("Campo no permitido: " + field);
            }
            if (!first) sql.append(", ");
            sql.append(field).append(" = ?");
            values.add(specialtyValue(field, entry.getValue()));
            first = false;
        }
        sql.append(", updated_at = NOW() WHERE id = ?");
        values.add(id);
        db.update(sql.toString(), values.toArray());
        return HtmlBuilder.success("Especialidad " + id + " actualizada");
    }

    private static String deleteSpecialty(ParsedCommand command, DataBase db)
        throws SQLException {
        requireParams(command, 1, 1, "DELESP[\"id\"]");
        long id = id(param(command, 0), "El id");
        int rows = db.update(
            "UPDATE specialties SET active = false, updated_at = NOW() WHERE id = ?",
            id
        );
        if (rows == 0) {
            throw new IllegalArgumentException("No existe la especialidad " + id);
        }
        return HtmlBuilder.success("Especialidad " + id + " desactivada");
    }

    // ------------------------------------------------------------------
    // CU2.2 Doctores
    // ------------------------------------------------------------------

    private static String listDoctors(ParsedCommand command, DataBase db)
        throws SQLException {
        String filter = command.paramCount() == 0
            ? "*"
            : command.params().get(0).trim();
        String select =
            "SELECT d.id, u.name AS doctor, u.email, " +
            "COALESCE(s.name,'') AS especialidad, " +
            "COALESCE(d.license_number,'') AS matricula, " +
            "d.commission_rate AS comision, d.active AS activo " +
            "FROM doctors d JOIN users u ON u.id = d.user_id " +
            "LEFT JOIN specialties s ON s.id = d.specialty_id";
        if (filter.isEmpty() || filter.equals("*")) {
            return limitedTable(
                db.query(select + " ORDER BY u.name LIMIT ?", maxRows + 1),
                "doctores"
            );
        }
        String like = ReportData.likePattern(filter);
        return limitedTable(db.query(
            select + " WHERE u.name ILIKE ? ESCAPE '\\' " +
            "OR u.email ILIKE ? ESCAPE '\\' " +
            "OR COALESCE(d.license_number,'') ILIKE ? ESCAPE '\\' " +
            "ORDER BY u.name LIMIT ?", like, like, like, maxRows + 1
        ), "doctores");
    }

    private static String viewDoctor(ParsedCommand command, DataBase db)
        throws SQLException {
        requireParams(command, 1, 1, "VERDOC[\"id\"]");
        long id = id(param(command, 0), "El id");
        SqlResult result = db.query(
            "SELECT d.id, u.name AS doctor, u.email, " +
            "COALESCE(s.name,'') AS especialidad, " +
            "COALESCE(d.license_number,'') AS matricula, " +
            "COALESCE(d.hire_date::text,'') AS ingreso, " +
            "d.commission_rate AS comision, COALESCE(d.color,'') AS color, " +
            "COALESCE(d.notes,'') AS notas, d.active AS activo " +
            "FROM doctors d JOIN users u ON u.id = d.user_id " +
            "LEFT JOIN specialties s ON s.id = d.specialty_id " +
            "WHERE d.id = ?", id
        );
        if (result.isEmpty()) {
            throw new IllegalArgumentException("No existe el doctor " + id);
        }
        return HtmlBuilder.table(result);
    }

    private static String insertDoctor(ParsedCommand command, DataBase db)
        throws SQLException {
        requireParams(command, 1, 6,
            "INSDOC[\"user_id\",\"specialty_id\",\"matrícula\",\"comisión\",\"color\",\"notas\"]");
        long userId = id(param(command, 0), "El user_id");
        Long specialtyId = optionalId(param(command, 1), "El specialty_id");
        String license = optional(param(command, 2), "La matrícula", 255);
        BigDecimal commission = decimal(param(command, 3), "La comisión", BigDecimal.ZERO);
        String color = optional(param(command, 4), "El color", 20);
        String notes = optional(param(command, 5), "Las notas", 2000);

        if (db.query("SELECT 1 FROM users WHERE id = ?", userId).isEmpty()) {
            throw new IllegalArgumentException("No existe el usuario " + userId);
        }
        if (specialtyId != null) requireSpecialty(db, specialtyId);
        if (license != null && !db.query(
            "SELECT 1 FROM doctors WHERE license_number = ?", license
        ).isEmpty()) {
            throw new IllegalArgumentException(
                "Ya existe un doctor con la matrícula " + license
            );
        }

        SqlResult inserted = db.query(
            "INSERT INTO doctors " +
            "(user_id, specialty_id, license_number, commission_rate, color, " +
            "notes, active, created_at, updated_at) " +
            "VALUES (?, ?, ?, ?, ?, ?, true, NOW(), NOW()) RETURNING id",
            userId, specialtyId, license, commission, color, notes
        );
        String id = inserted.rows().get(0).get(0);
        return HtmlBuilder.success("Doctor creado con id " + id) +
            HtmlBuilder.info("Usuario " + userId);
    }

    private static String updateDoctor(ParsedCommand command, DataBase db)
        throws SQLException {
        requirePairs(command, "UPDDOC[\"id\",\"campo\",\"valor\",...]");
        long id = id(param(command, 0), "El id");
        Map<String, String> changes = pairs(command, 1);
        if (changes.isEmpty()) {
            throw new IllegalArgumentException("Indica al menos un campo a actualizar");
        }
        if (db.query("SELECT 1 FROM doctors WHERE id = ?", id).isEmpty()) {
            throw new IllegalArgumentException("No existe el doctor " + id);
        }

        if (changes.containsKey("license_number")) {
            String license = optional(
                changes.get("license_number"), "La matrícula", 255
            );
            if (license != null && !db.query(
                "SELECT 1 FROM doctors WHERE license_number = ? AND id <> ?",
                license, id
            ).isEmpty()) {
                throw new IllegalArgumentException(
                    "Ya existe otro doctor con la matrícula " + license
                );
            }
        }

        List<Object> values = new ArrayList<>();
        StringBuilder sql = new StringBuilder("UPDATE doctors SET ");
        boolean first = true;
        for (Map.Entry<String, String> entry : changes.entrySet()) {
            String field = entry.getKey();
            if (!DOCTOR_FIELDS.contains(field)) {
                throw new IllegalArgumentException("Campo no permitido: " + field);
            }
            if (!first) sql.append(", ");
            sql.append(field).append(" = ?");
            values.add(doctorValue(db, field, entry.getValue()));
            first = false;
        }
        sql.append(", updated_at = NOW() WHERE id = ?");
        values.add(id);
        db.update(sql.toString(), values.toArray());
        return HtmlBuilder.success("Doctor " + id + " actualizado");
    }

    // ------------------------------------------------------------------
    // CU2.3 Horarios
    // ------------------------------------------------------------------

    private static String listSchedules(ParsedCommand command, DataBase db)
        throws SQLException {
        requireParams(command, 1, 1, "LISHOR[\"doctor_id\"]");
        long doctorId = id(param(command, 0), "El doctor_id");
        requireDoctor(db, doctorId);
        SqlResult result = db.query(
            "SELECT h.id, u.name AS doctor, h.weekday AS dia, " +
            "to_char(h.start_time,'HH24:MI') AS inicio, " +
            "to_char(h.end_time,'HH24:MI') AS fin, " +
            "h.slot_minutes AS duracion, COALESCE(h.room,'') AS consultorio, " +
            "h.active AS activo " +
            "FROM doctor_schedules h " +
            "JOIN doctors d ON d.id = h.doctor_id " +
            "JOIN users u ON u.id = d.user_id " +
            "WHERE h.doctor_id = ? ORDER BY h.weekday, h.start_time",
            doctorId
        );
        return HtmlBuilder.table(result);
    }

    private static String insertSchedule(ParsedCommand command, DataBase db)
        throws SQLException {
        requireParams(command, 5, 6,
            "INSHOR[\"doctor_id\",\"weekday\",\"inicio\",\"fin\",\"slot_minutes\",\"consultorio\"]");
        long doctorId = id(param(command, 0), "El doctor_id");
        int weekday = integer(param(command, 1), "El weekday", 1, 7);
        LocalTime start = time(param(command, 2), "La hora de inicio");
        LocalTime end = time(param(command, 3), "La hora de fin");
        int slot = integer(param(command, 4), "slot_minutes", 1, 480);
        String room = optional(param(command, 5), "El consultorio", 40);
        validateBlock(start, end);
        requireDoctor(db, doctorId);
        ensureNoOverlap(db, doctorId, weekday, start, end, null);

        SqlResult inserted = db.query(
            "INSERT INTO doctor_schedules " +
            "(doctor_id, weekday, start_time, end_time, slot_minutes, room, " +
            "active, created_at, updated_at) " +
            "VALUES (?, ?, ?, ?, ?, ?, true, NOW(), NOW()) RETURNING id",
            doctorId, weekday, Time.valueOf(start), Time.valueOf(end), slot, room
        );
        String id = inserted.rows().get(0).get(0);
        return HtmlBuilder.success("Horario creado con id " + id) +
            HtmlBuilder.info(
                "Doctor " + doctorId + ", día " + weekday + ", " +
                HH_MM.format(start) + "–" + HH_MM.format(end)
            );
    }

    private static String updateSchedule(ParsedCommand command, DataBase db)
        throws SQLException {
        requirePairs(command, "UPDHOR[\"id\",\"campo\",\"valor\",...]");
        long id = id(param(command, 0), "El id");
        Map<String, String> changes = pairs(command, 1);
        if (changes.isEmpty()) {
            throw new IllegalArgumentException("Indica al menos un campo a actualizar");
        }
        for (String field : changes.keySet()) {
            if (!SCHEDULE_FIELDS.contains(field)) {
                throw new IllegalArgumentException("Campo no permitido: " + field);
            }
        }

        SqlResult current = db.query(
            "SELECT doctor_id, weekday, start_time, end_time, slot_minutes, " +
            "COALESCE(room,''), active FROM doctor_schedules WHERE id = ?", id
        );
        if (current.isEmpty()) {
            throw new IllegalArgumentException("No existe el horario " + id);
        }
        List<String> row = current.rows().get(0);
        long doctorId = Long.parseLong(row.get(0));
        int weekday = Integer.parseInt(row.get(1));
        LocalTime start = LocalTime.parse(row.get(2));
        LocalTime end = LocalTime.parse(row.get(3));
        int slot = Integer.parseInt(row.get(4));
        String room = row.get(5).isEmpty() ? null : row.get(5);
        boolean active = parseBoolean(row.get(6));

        List<Object> values = new ArrayList<>();
        StringBuilder sql = new StringBuilder("UPDATE doctor_schedules SET ");
        boolean first = true;
        for (Map.Entry<String, String> entry : changes.entrySet()) {
            String field = entry.getKey();
            Object value;
            switch (field) {
                case "doctor_id" -> {
                    doctorId = id(entry.getValue(), "El doctor_id");
                    value = doctorId;
                }
                case "weekday" -> {
                    weekday = integer(entry.getValue(), "El weekday", 1, 7);
                    value = weekday;
                }
                case "start_time" -> {
                    start = time(entry.getValue(), "La hora de inicio");
                    value = Time.valueOf(start);
                }
                case "end_time" -> {
                    end = time(entry.getValue(), "La hora de fin");
                    value = Time.valueOf(end);
                }
                case "slot_minutes" -> {
                    slot = integer(entry.getValue(), "slot_minutes", 1, 480);
                    value = slot;
                }
                case "room" -> {
                    room = optional(entry.getValue(), "El consultorio", 40);
                    value = room;
                }
                case "active" -> {
                    active = bool(entry.getValue(), "El campo active");
                    value = active;
                }
                default -> throw new IllegalArgumentException(
                    "Campo no permitido: " + field
                );
            }
            if (!first) sql.append(", ");
            sql.append(field).append(" = ?");
            values.add(value);
            first = false;
        }

        validateBlock(start, end);
        requireDoctor(db, doctorId);
        if (active) ensureNoOverlap(db, doctorId, weekday, start, end, id);

        sql.append(", updated_at = NOW() WHERE id = ?");
        values.add(id);
        db.update(sql.toString(), values.toArray());
        return HtmlBuilder.success("Horario " + id + " actualizado");
    }

    private static String deleteSchedule(ParsedCommand command, DataBase db)
        throws SQLException {
        requireParams(command, 1, 1, "DELHOR[\"id\"]");
        long id = id(param(command, 0), "El id");
        int rows = db.update(
            "UPDATE doctor_schedules SET active = false, updated_at = NOW() " +
            "WHERE id = ?", id
        );
        if (rows == 0) {
            throw new IllegalArgumentException("No existe el horario " + id);
        }
        return HtmlBuilder.success("Horario " + id + " desactivado");
    }

    // ------------------------------------------------------------------
    // CU2.4 Agenda
    // ------------------------------------------------------------------

    private static String agenda(ParsedCommand command, DataBase db)
        throws SQLException {
        requireParams(command, 2, 2, "AGENDA[\"doctor_id\",\"YYYY-MM-DD\"]");
        long doctorId = id(param(command, 0), "El doctor_id");
        LocalDate date = date(param(command, 1), "La fecha");
        requireDoctor(db, doctorId);

        int weekday = date.getDayOfWeek().getValue();
        SqlResult blocks = db.query(
            "SELECT to_char(start_time,'HH24:MI') AS inicio, " +
            "to_char(end_time,'HH24:MI') AS fin, slot_minutes, " +
            "COALESCE(room,'') AS consultorio " +
            "FROM doctor_schedules " +
            "WHERE doctor_id = ? AND weekday = ? AND active " +
            "ORDER BY start_time", doctorId, weekday
        );
        if (blocks.isEmpty()) {
            return HtmlBuilder.info(
                "El doctor " + doctorId + " no tiene horario activo para " +
                date + " (día " + weekday + ")"
            );
        }

        SqlResult appointments = db.query(
            "SELECT to_char(a.scheduled_at,'HH24:MI') AS hora, " +
            "a.duration_minutes, COALESCE(a.reason,'') AS motivo, " +
            "COALESCE(p.first_name || ' ' || p.last_name,'') AS paciente, " +
            "a.status " +
            "FROM appointments a JOIN patients p ON p.id = a.patient_id " +
            "WHERE a.doctor_id = ? AND a.scheduled_at::date = ? " +
            "AND a.status <> 'cancelada' ORDER BY a.scheduled_at",
            doctorId, Date.valueOf(date)
        );
        List<Appointment> list = new ArrayList<>();
        for (List<String> row : appointments.rows()) {
            list.add(new Appointment(
                LocalTime.parse(row.get(0)),
                Integer.parseInt(row.get(1)),
                row.get(3),
                row.get(2),
                row.get(4)
            ));
        }

        List<List<String>> rows = new ArrayList<>();
        int free = 0;
        int busy = 0;
        for (List<String> block : blocks.rows()) {
            LocalTime cursor = LocalTime.parse(block.get(0));
            LocalTime end = LocalTime.parse(block.get(1));
            int slot = Integer.parseInt(block.get(2));
            if (slot <= 0) {
                throw new IllegalArgumentException(
                    "El intervalo del horario debe ser mayor que cero"
                );
            }
            String room = block.get(3);
            // Minutos desde medianoche: LocalTime.plusMinutes da la vuelta
            // a las 00:00 y provocaría un bucle infinito al llegar a medianoche.
            int cursorMinutes = cursor.getHour() * 60 + cursor.getMinute();
            int endMinutes = end.getHour() * 60 + end.getMinute();
            while (cursorMinutes + slot <= endMinutes) {
                LocalTime slotEnd = cursor.plusMinutes(slot);
                Appointment overlap = findOverlap(list, cursor, slotEnd);
                if (overlap == null) {
                    free++;
                    rows.add(List.of(
                        HH_MM.format(cursor), HH_MM.format(slotEnd),
                        "libre", "", "", room
                    ));
                } else {
                    busy++;
                    rows.add(List.of(
                        HH_MM.format(cursor), HH_MM.format(slotEnd),
                        "ocupado", overlap.patient(), overlap.reason(), room
                    ));
                }
                cursorMinutes += slot;
                cursor = slotEnd;
            }
        }

        SqlResult slots = new SqlResult(
            List.of("Inicio", "Fin", "Estado", "Paciente", "Motivo", "Consultorio"),
            rows
        );
        return HtmlBuilder.info(
            "Agenda " + date + " — " + free + " libre(s), " +
            busy + " ocupado(s)"
        ) + HtmlBuilder.table(slots);
    }

    // ------------------------------------------------------------------
    // Validaciones y conversiones
    // ------------------------------------------------------------------

    private static String param(ParsedCommand command, int index) {
        return index < command.paramCount() ? command.params().get(index) : null;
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

    private static long id(String value, String label) {
        try {
            long number = Long.parseLong(value == null ? "" : value.trim());
            if (number <= 0) throw new NumberFormatException();
            return number;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(label + " inválido: " + value);
        }
    }

    private static Long optionalId(String value, String label) {
        if (value == null || value.isBlank()) return null;
        return id(value, label);
    }

    private static int integer(String value, String label, int min, int max) {
        try {
            int number = Integer.parseInt(value == null ? "" : value.trim());
            if (number < min || number > max) throw new NumberFormatException();
            return number;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(
                label + " debe estar entre " + min + " y " + max + ": " + value
            );
        }
    }

    private static LocalTime time(String value, String label) {
        String text = value == null ? "" : value.trim();
        try {
            return LocalTime.parse(text);
        } catch (DateTimeParseException ignored) {
            try {
                return LocalTime.parse(text, H_MM_INPUT);
            } catch (DateTimeParseException e) {
                throw new IllegalArgumentException(
                    label + " inválida (usa HH:MM): " + value
                );
            }
        }
    }

    private static LocalDate date(String value, String label) {
        try {
            return LocalDate.parse(value == null ? "" : value.trim());
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException(
                label + " inválida (usa YYYY-MM-DD): " + value
            );
        }
    }

    private static BigDecimal decimal(
        String value, String label, BigDecimal fallback
    ) {
        if (value == null || value.isBlank()) return fallback;
        try {
            BigDecimal number = new BigDecimal(value.trim());
            if (number.signum() < 0 || number.compareTo(new BigDecimal("100")) > 0) {
                throw new NumberFormatException();
            }
            return number;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(
                label + " debe ser un número entre 0 y 100: " + value
            );
        }
    }

    private static boolean bool(String value, String label) {
        String text = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
        return switch (text) {
            case "true", "1", "si", "sí", "activo" -> true;
            case "false", "0", "no", "inactivo" -> false;
            default -> throw new IllegalArgumentException(
                label + " debe ser true/false: " + value
            );
        };
    }

    private static boolean parseBoolean(String value) {
        return "t".equalsIgnoreCase(value) || "true".equalsIgnoreCase(value) ||
            "1".equals(value);
    }

    private static String required(String value, String label, int maxLength) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException(label + " es obligatorio");
        }
        String text = value.trim();
        if (text.length() > maxLength) {
            throw new IllegalArgumentException(
                label + " supera " + maxLength + " caracteres"
            );
        }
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

    private static Object specialtyValue(String field, String value) {
        return switch (field) {
            case "name" -> required(value, "El nombre", 255);
            case "description" -> optional(value, "La descripción", 2000);
            case "color" -> optional(value, "El color", 20);
            case "active" -> bool(value, "El campo active");
            default -> throw new IllegalArgumentException(
                "Campo no permitido: " + field
            );
        };
    }

    private static Object doctorValue(DataBase db, String field, String value)
        throws SQLException {
        return switch (field) {
            case "specialty_id" -> {
                Long specialtyId = optionalId(value, "El specialty_id");
                if (specialtyId != null) requireSpecialty(db, specialtyId);
                yield specialtyId;
            }
            case "license_number" -> optional(value, "La matrícula", 255);
            case "hire_date" -> value == null || value.isBlank()
                ? null
                : date(value, "La fecha de ingreso");
            case "commission_rate" -> decimal(
                value, "La comisión", BigDecimal.ZERO
            );
            case "color" -> optional(value, "El color", 20);
            case "notes" -> optional(value, "Las notas", 2000);
            case "active" -> bool(value, "El campo active");
            default -> throw new IllegalArgumentException(
                "Campo no permitido: " + field
            );
        };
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

    private static void validateBlock(LocalTime start, LocalTime end) {
        if (!start.isBefore(end)) {
            throw new IllegalArgumentException(
                "La hora de inicio debe ser menor que la hora de fin"
            );
        }
    }

    private static void requireDoctor(DataBase db, long id) throws SQLException {
        if (db.query("SELECT 1 FROM doctors WHERE id = ?", id).isEmpty()) {
            throw new IllegalArgumentException("No existe el doctor " + id);
        }
    }

    private static void requireSpecialty(DataBase db, long id) throws SQLException {
        if (db.query("SELECT 1 FROM specialties WHERE id = ?", id).isEmpty()) {
            throw new IllegalArgumentException("No existe la especialidad " + id);
        }
    }

    private static void ensureNoOverlap(
        DataBase db, long doctorId, int weekday, LocalTime start,
        LocalTime end, Long excludeId
    ) throws SQLException {
        String sql =
            "SELECT id FROM doctor_schedules WHERE doctor_id = ? AND weekday = ? " +
            "AND active AND start_time < ? AND end_time > ?";
        List<Object> params = new ArrayList<>();
        params.add(doctorId);
        params.add(weekday);
        params.add(Time.valueOf(end));
        params.add(Time.valueOf(start));
        if (excludeId != null) {
            sql += " AND id <> ?";
            params.add(excludeId);
        }
        SqlResult overlap = db.query(sql, params.toArray());
        if (!overlap.isEmpty()) {
            throw new IllegalArgumentException(
                "El horario se solapa con el bloque activo " +
                overlap.rows().get(0).get(0)
            );
        }
    }

    private static Appointment findOverlap(
        List<Appointment> appointments, LocalTime start, LocalTime end
    ) {
        for (Appointment appointment : appointments) {
            LocalTime appointmentEnd = appointment.start()
                .plusMinutes(appointment.durationMinutes());
            if (appointment.start().isBefore(end) &&
                appointmentEnd.isAfter(start)) {
                return appointment;
            }
        }
        return null;
    }

    private record Appointment(
        LocalTime start,
        int durationMinutes,
        String patient,
        String reason,
        String status
    ) {}
}
