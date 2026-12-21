package org.example;

import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * CU3: gestión de consulta odontológica y odontograma digital.
 *
 * <p>Comandos registrados:</p>
 * <ul>
 *   <li>{@code LISCIT}, {@code INSCIT}, {@code UPDCIT}, {@code DELCIT}</li>
 *   <li>{@code LISCON}, {@code VERCON}, {@code INSCON}, {@code UPDCON}</li>
 *   <li>{@code REGODO}, {@code VERODO}, {@code UPDODO}, {@code DELODO}</li>
 * </ul>
 *
 * <p>El odontograma se genera con {@link OdontogramaHtml} en notación FDI.
 * No hay autorización por rol todavía. Las operaciones que tocan más de una
 * tabla usan {@link DataBase#transaction} y todas las sentencias llevan
 * parámetros ligados; los nombres de campo dinámicos se validan contra listas
 * blancas.</p>
 */
public final class Cu3Commands {

    private static final Set<String> APPOINTMENT_FIELDS = Set.of(
        "status", "scheduled_at", "duration_minutes", "reason", "notes"
    );
    private static final Set<String> CONSULTATION_FIELDS = Set.of(
        "status", "consulted_at", "reason", "diagnosis", "observations"
    );
    private static final Set<String> APPOINTMENT_STATUS = Set.of(
        "programada", "confirmada", "atendida", "no_asistio", "cancelada"
    );
    private static final Set<String> CONSULTATION_STATUS = Set.of("abierta", "cerrada");
    private static final Set<String> CONDITIONS = Set.of(
        "sano", "caries", "obturado", "corona", "ausente", "endodoncia", "implante"
    );
    private static final Set<String> SURFACES = Set.of(
        "oclusal", "mesial", "distal", "vestibular", "lingual", "palatina"
    );
    private static int maxRows = 500;

    private Cu3Commands() {}

    /** Registra CU3 con el límite por defecto de 500 filas. */
    public static void register(CommandDispatcher dispatcher) {
        register(dispatcher, 500);
    }

    /** Registra CU3 con el límite de filas leído de configuración. */
    public static void register(CommandDispatcher dispatcher, int maxRows) {
        Cu3Commands.maxRows = Math.max(1, maxRows);
        dispatcher
            .register("LISCIT", "Citas",
                "LISCIT[\"fecha\"] | LISCIT[\"doctor_id\",\"id\",\"fecha\"]",
                "Lista las citas de un día, opcionalmente de un doctor.",
                Cu3Commands::listAppointments)
            .register("INSCIT", "Citas",
                "INSCIT[\"patient_id\",\"doctor_id\",\"YYYY-MM-DD HH:MM\",\"minutos\",\"motivo\"]",
                "Agenda una cita validando solapes del doctor y del paciente.",
                Cu3Commands::insertAppointment)
            .register("UPDCIT", "Citas", "UPDCIT[\"id\",\"campo\",\"valor\",...]",
                "Actualiza estado, fecha, duración, motivo o notas de una cita.",
                Cu3Commands::updateAppointment)
            .register("DELCIT", "Citas", "DELCIT[\"id\"]",
                "Cancela una cita (baja lógica).",
                Cu3Commands::cancelAppointment)
            .register("LISCON", "Consultas",
                "LISCON[\"patient_id\"] | LISCON[\"doctor_id\",\"id\",\"fecha\"]",
                "Lista consultas por paciente o por doctor y fecha.",
                Cu3Commands::listConsultations)
            .register("VERCON", "Consultas", "VERCON[\"id\"]",
                "Detalle de una consulta con su odontograma.",
                Cu3Commands::viewConsultation)
            .register("INSCON", "Consultas",
                "INSCON[\"appointment_id\",\"motivo\",\"diagnóstico\",\"observaciones\"]",
                "Crea la consulta desde una cita y la marca atendida.",
                Cu3Commands::insertConsultation)
            .register("UPDCON", "Consultas", "UPDCON[\"id\",\"campo\",\"valor\",...]",
                "Actualiza estado, diagnóstico, observaciones, motivo o fecha.",
                Cu3Commands::updateConsultation)
            .register("REGODO", "Odontograma",
                "REGODO[\"consultation_id\",\"tooth\",\"surface\",\"condition\",\"notes\"]",
                "Registra un hallazgo en una pieza FDI de una consulta abierta.",
                Cu3Commands::registerFinding)
            .register("VERODO", "Odontograma", "VERODO[\"consultation_id\"]",
                "Muestra el odontograma FDI completo de una consulta.",
                Cu3Commands::viewOdontogram)
            .register("UPDODO", "Odontograma", "UPDODO[\"id\",\"campo\",\"valor\",...]",
                "Actualiza condición, cara o notas de un hallazgo.",
                Cu3Commands::updateFinding)
            .register("DELODO", "Odontograma", "DELODO[\"id\"]",
                "Elimina un hallazgo del odontograma.",
                Cu3Commands::deleteFinding);
    }

    // ------------------------------------------------------------------
    // CU3.1 Citas
    // ------------------------------------------------------------------

    private static String listAppointments(ParsedCommand command, DataBase db)
        throws SQLException {
        String dateValue;
        Long doctorId = null;
        if (command.paramCount() == 1) {
            dateValue = command.params().get(0);
        } else if (command.paramCount() == 3) {
            if (!"doctor_id".equals(command.params().get(0).trim().toLowerCase(Locale.ROOT))) {
                throw new IllegalArgumentException(
                    "El filtro de LISCIT debe ser \"doctor_id\": " + command.params().get(0)
                );
            }
            doctorId = positiveId(command.params().get(1), "El doctor_id");
            dateValue = command.params().get(2);
        } else {
            throw new IllegalArgumentException(
                "Uso: LISCIT[\"fecha\"] | LISCIT[\"doctor_id\",\"id\",\"fecha\"]"
            );
        }
        ReportData.Range range = singleDay(dateValue);
        List<Object> params = new ArrayList<>();
        params.add(Timestamp.valueOf(range.from().atStartOfDay()));
        params.add(Timestamp.valueOf(range.to().plusDays(1).atStartOfDay()));
        if (doctorId != null) params.add(doctorId);
        params.add(maxRows + 1);

        SqlResult rows = db.query(
            "SELECT a.id::text AS id, " +
            "to_char(a.scheduled_at,'YYYY-MM-DD HH24:MI') AS fecha, " +
            "a.duration_minutes::text AS minutos, a.status AS estado, " +
            "p.code AS paciente, " +
            "COALESCE(p.first_name || ' ' || p.last_name,'') AS nombre_paciente, " +
            "u.name AS doctor, COALESCE(a.reason,'') AS motivo " +
            "FROM appointments a " +
            "JOIN patients p ON p.id = a.patient_id " +
            "JOIN doctors d ON d.id = a.doctor_id " +
            "JOIN users u ON u.id = d.user_id " +
            "WHERE a.scheduled_at >= ? AND a.scheduled_at < ?" +
            (doctorId == null ? "" : " AND a.doctor_id = ?") +
            " ORDER BY a.scheduled_at, a.id LIMIT ?",
            params.toArray()
        );
        return HtmlBuilder.info("Citas del " + range.from()
            + (doctorId == null ? "" : " | doctor " + doctorId))
            + limitedTable(rows, "citas");
    }

    private static String insertAppointment(ParsedCommand command, DataBase db)
        throws SQLException {
        requireParams(command, 5, 5,
            "INSCIT[\"patient_id\",\"doctor_id\",\"YYYY-MM-DD HH:MM\",\"minutos\",\"motivo\"]");
        long patientId = positiveId(param(command, 0), "El patient_id");
        long doctorId = positiveId(param(command, 1), "El doctor_id");
        LocalDateTime start = timestamp(param(command, 2), "La fecha de la cita");
        int duration = integer(param(command, 3), "La duración", 5, 480);
        String reason = required(param(command, 4), "El motivo", 2000);

        requireEntity(db, "patients", patientId, "paciente");
        requireEntity(db, "doctors", doctorId, "doctor");
        LocalDateTime end = start.plusMinutes(duration);
        checkOverlap(db, patientId, doctorId, start, end, null);

        return db.transaction(() -> {
            checkOverlap(db, patientId, doctorId, start, end, null);
            SqlResult inserted = db.query(
                "INSERT INTO appointments " +
                "(patient_id, doctor_id, scheduled_at, duration_minutes, status, " +
                "reason, created_at, updated_at) " +
                "VALUES (?, ?, ?, ?, 'programada', ?, NOW(), NOW()) RETURNING id",
                patientId, doctorId, Timestamp.valueOf(start), duration, reason
            );
            return HtmlBuilder.success("Cita creada con id " + cell(inserted, 0, 0))
                + HtmlBuilder.info(
                    start + " | " + duration + " min | paciente " + patientId +
                    " | doctor " + doctorId
                );
        });
    }

    private static String updateAppointment(ParsedCommand command, DataBase db)
        throws SQLException {
        requirePairs(command, "UPDCIT[\"id\",\"campo\",\"valor\",...]");
        long id = positiveId(param(command, 0), "El id de la cita");
        Map<String, String> changes = pairs(command, 1);
        requireChanges(changes);
        SqlResult current = requireAppointment(db, id);
        long patientId = Long.parseLong(cell(current, 0, 1));
        long doctorId = Long.parseLong(cell(current, 0, 2));
        LocalDateTime start = timestamp(cell(current, 0, 3), "La fecha de la cita");
        int duration = Integer.parseInt(cell(current, 0, 4));

        for (Map.Entry<String, String> entry : changes.entrySet()) {
            String field = entry.getKey();
            if (!APPOINTMENT_FIELDS.contains(field)) {
                throw new IllegalArgumentException("Campo no permitido: " + field);
            }
            switch (field) {
                case "status" -> oneOf(entry.getValue(), "El estado", APPOINTMENT_STATUS, false);
                case "scheduled_at" -> start = timestamp(entry.getValue(), "La fecha de la cita");
                case "duration_minutes" -> duration = integer(
                    entry.getValue(), "La duración", 5, 480
                );
                case "reason" -> required(entry.getValue(), "El motivo", 2000);
                default -> optional(entry.getValue(), "Las notas", 2000);
            }
        }
        checkOverlap(db, patientId, doctorId, start, start.plusMinutes(duration), id);

        List<Object> values = new ArrayList<>();
        StringBuilder sql = new StringBuilder("UPDATE appointments SET ");
        for (Map.Entry<String, String> entry : changes.entrySet()) {
            if (sql.length() > "UPDATE appointments SET ".length()) sql.append(", ");
            sql.append(entry.getKey()).append(" = ?");
            values.add(appointmentValue(entry.getKey(), entry.getValue()));
        }
        sql.append(", updated_at = NOW() WHERE id = ?");
        values.add(id);
        db.update(sql.toString(), values.toArray());
        return HtmlBuilder.success("Cita " + id + " actualizada");
    }

    private static String cancelAppointment(ParsedCommand command, DataBase db)
        throws SQLException {
        requireParams(command, 1, 1, "DELCIT[\"id\"]");
        long id = positiveId(param(command, 0), "El id de la cita");
        int rows = db.update(
            "UPDATE appointments SET status = 'cancelada', updated_at = NOW() " +
            "WHERE id = ? AND status <> 'cancelada'", id
        );
        if (rows == 0) requireAppointment(db, id);
        return HtmlBuilder.success("Cita " + id + " cancelada");
    }

    // ------------------------------------------------------------------
    // CU3.2 Consultas
    // ------------------------------------------------------------------

    private static String listConsultations(ParsedCommand command, DataBase db)
        throws SQLException {
        List<Object> params = new ArrayList<>();
        String where;
        String label;
        if (command.paramCount() == 1) {
            long patientId = positiveId(param(command, 0), "El patient_id");
            where = " WHERE c.patient_id = ?";
            params.add(patientId);
            label = "consultas del paciente " + patientId;
        } else if (command.paramCount() == 3) {
            if (!"doctor_id".equals(command.params().get(0).trim().toLowerCase(Locale.ROOT))) {
                throw new IllegalArgumentException(
                    "El filtro de LISCON debe ser \"doctor_id\": " + command.params().get(0)
                );
            }
            long doctorId = positiveId(command.params().get(1), "El doctor_id");
            ReportData.Range range = singleDay(command.params().get(2));
            where = " WHERE c.doctor_id = ? AND c.consulted_at >= ? "
                + "AND c.consulted_at < ?";
            params.add(doctorId);
            params.add(Timestamp.valueOf(range.from().atStartOfDay()));
            params.add(Timestamp.valueOf(range.to().plusDays(1).atStartOfDay()));
            label = "consultas del doctor " + doctorId + " el " + range.from();
        } else {
            throw new IllegalArgumentException(
                "Uso: LISCON[\"patient_id\"] | LISCON[\"doctor_id\",\"id\",\"fecha\"]"
            );
        }
        params.add(maxRows + 1);
        SqlResult rows = db.query(
            "SELECT c.id::text AS id, c.code, " +
            "to_char(c.consulted_at,'YYYY-MM-DD HH24:MI') AS fecha, " +
            "p.code AS paciente, u.name AS doctor, c.status AS estado, " +
            "COALESCE(c.reason,'') AS motivo " +
            "FROM consultations c " +
            "JOIN patients p ON p.id = c.patient_id " +
            "JOIN doctors d ON d.id = c.doctor_id " +
            "JOIN users u ON u.id = d.user_id" + where +
            " ORDER BY c.consulted_at DESC, c.id DESC LIMIT ?",
            params.toArray()
        );
        return HtmlBuilder.info(label) + limitedTable(rows, "consultas");
    }

    private static String viewConsultation(ParsedCommand command, DataBase db)
        throws SQLException {
        requireParams(command, 1, 1, "VERCON[\"id\"]");
        long id = positiveId(param(command, 0), "El id de consulta");
        SqlResult row = db.query(
            "SELECT c.id::text AS id, c.code, " +
            "to_char(c.consulted_at,'YYYY-MM-DD HH24:MI') AS fecha, " +
            "p.code AS paciente, u.name AS doctor, c.status AS estado, " +
            "c.reason AS motivo, COALESCE(c.diagnosis,'') AS diagnostico, " +
            "COALESCE(c.observations,'') AS observaciones, " +
            "COALESCE(a.id::text,'') AS cita " +
            "FROM consultations c " +
            "JOIN patients p ON p.id = c.patient_id " +
            "JOIN doctors d ON d.id = c.doctor_id " +
            "JOIN users u ON u.id = d.user_id " +
            "LEFT JOIN appointments a ON a.id = c.appointment_id " +
            "WHERE c.id = ?", id
        );
        if (row.isEmpty()) {
            return HtmlBuilder.info("No existe la consulta " + id);
        }
        String title = "Consulta " + cell(row, 0, 1) + " — " + cell(row, 0, 3);
        return HtmlBuilder.detailTable(
            title,
            List.of("ID", "Código", "Fecha", "Paciente", "Doctor", "Estado",
                    "Motivo", "Diagnóstico", "Observaciones", "Cita"),
            List.of(
                cell(row, 0, 0), cell(row, 0, 1), cell(row, 0, 2),
                cell(row, 0, 3), cell(row, 0, 4), cell(row, 0, 5),
                cell(row, 0, 6), cell(row, 0, 7), cell(row, 0, 8), cell(row, 0, 9)
            )
        ) + odontogram(db, id, title);
    }

    private static String insertConsultation(ParsedCommand command, DataBase db)
        throws SQLException {
        requireParams(command, 4, 4,
            "INSCON[\"appointment_id\",\"motivo\",\"diagnóstico\",\"observaciones\"]");
        long appointmentId = positiveId(param(command, 0), "El appointment_id");
        String reason = required(param(command, 1), "El motivo", 2000);
        String diagnosis = optional(param(command, 2), "El diagnóstico", 4000);
        String observations = optional(param(command, 3), "Las observaciones", 4000);

        SqlResult appointment = requireAppointment(db, appointmentId);
        String status = cell(appointment, 0, 5);
        if ("cancelada".equals(status) || "no_asistio".equals(status)) {
            throw new IllegalArgumentException(
                "No se puede crear una consulta desde una cita " + status
            );
        }
        if (!db.query("SELECT id FROM consultations WHERE appointment_id = ?",
            appointmentId).isEmpty()) {
            throw new IllegalArgumentException(
                "Ya existe una consulta para la cita " + appointmentId
            );
        }
        long patientId = Long.parseLong(cell(appointment, 0, 1));
        long doctorId = Long.parseLong(cell(appointment, 0, 2));

        return db.transaction(() -> {
            String code = nextCode(db);
            SqlResult inserted = db.query(
                "INSERT INTO consultations " +
                "(code, patient_id, doctor_id, appointment_id, consulted_at, " +
                "reason, diagnosis, observations, status, created_at, updated_at) " +
                "VALUES (?, ?, ?, ?, NOW(), ?, ?, ?, 'abierta', NOW(), NOW()) " +
                "RETURNING id",
                code, patientId, doctorId, appointmentId, reason, diagnosis, observations
            );
            String id = cell(inserted, 0, 0);
            db.update(
                "UPDATE appointments SET status = 'atendida', updated_at = NOW() " +
                "WHERE id = ?", appointmentId
            );
            return HtmlBuilder.success("Consulta " + code + " creada con id " + id)
                + HtmlBuilder.info("Cita " + appointmentId + " marcada como atendida");
        });
    }

    private static String updateConsultation(ParsedCommand command, DataBase db)
        throws SQLException {
        requirePairs(command, "UPDCON[\"id\",\"campo\",\"valor\",...]");
        long id = positiveId(param(command, 0), "El id de consulta");
        Map<String, String> changes = pairs(command, 1);
        requireChanges(changes);
        for (Map.Entry<String, String> entry : changes.entrySet()) {
            String field = entry.getKey();
            if (!CONSULTATION_FIELDS.contains(field)) {
                throw new IllegalArgumentException("Campo no permitido: " + field);
            }
            switch (field) {
                case "status" -> oneOf(entry.getValue(), "El estado", CONSULTATION_STATUS, false);
                case "consulted_at" -> timestamp(entry.getValue(), "La fecha de la consulta");
                case "reason" -> required(entry.getValue(), "El motivo", 2000);
                case "diagnosis" -> optional(entry.getValue(), "El diagnóstico", 4000);
                default -> optional(entry.getValue(), "Las observaciones", 4000);
            }
        }
        List<Object> values = new ArrayList<>();
        StringBuilder sql = new StringBuilder("UPDATE consultations SET ");
        for (Map.Entry<String, String> entry : changes.entrySet()) {
            if (sql.length() > "UPDATE consultations SET ".length()) sql.append(", ");
            sql.append(entry.getKey()).append(" = ?");
            values.add(consultationValue(entry.getKey(), entry.getValue()));
        }
        sql.append(", updated_at = NOW() WHERE id = ?");
        values.add(id);
        int rows = db.update(sql.toString(), values.toArray());
        if (rows == 0) throw new IllegalArgumentException("No existe la consulta " + id);
        return HtmlBuilder.success("Consulta " + id + " actualizada");
    }

    // ------------------------------------------------------------------
    // CU3.3 Odontograma
    // ------------------------------------------------------------------

    private static String registerFinding(ParsedCommand command, DataBase db)
        throws SQLException {
        requireParams(command, 5, 5,
            "REGODO[\"consultation_id\",\"tooth\",\"surface\",\"condition\",\"notes\"]");
        long consultationId = positiveId(param(command, 0), "El consultation_id");
        String tooth = tooth(param(command, 1));
        String surface = oneOf(param(command, 2), "La cara", SURFACES, true);
        String condition = oneOf(param(command, 3), "La condición", CONDITIONS, false);
        String notes = optional(param(command, 4), "Las notas", 2000);

        SqlResult consultation = db.query(
            "SELECT patient_id::text, code, status FROM consultations WHERE id = ?",
            consultationId
        );
        if (consultation.isEmpty()) {
            throw new IllegalArgumentException("No existe la consulta " + consultationId);
        }
        if ("cerrada".equals(cell(consultation, 0, 2))) {
            throw new IllegalArgumentException(
                "No se pueden agregar hallazgos a una consulta cerrada"
            );
        }
        long patientId = Long.parseLong(cell(consultation, 0, 0));
        SqlResult inserted = db.query(
            "INSERT INTO odontogram_entries " +
            "(patient_id, consultation_id, tooth, surface, condition, notes, recorded_at) " +
            "VALUES (?, ?, ?, ?, ?, ?, NOW()) RETURNING id",
            patientId, consultationId, Integer.parseInt(tooth), surface, condition, notes
        );
        return HtmlBuilder.success("Hallazgo " + cell(inserted, 0, 0)
            + " registrado en la pieza " + tooth)
            + odontogram(db, consultationId, "Consulta " + cell(consultation, 0, 1));
    }

    private static String viewOdontogram(ParsedCommand command, DataBase db)
        throws SQLException {
        requireParams(command, 1, 1, "VERODO[\"consultation_id\"]");
        long consultationId = positiveId(param(command, 0), "El consultation_id");
        SqlResult consultation = db.query(
            "SELECT code FROM consultations WHERE id = ?", consultationId
        );
        if (consultation.isEmpty()) {
            return HtmlBuilder.info("No existe la consulta " + consultationId);
        }
        String title = "Odontograma FDI — Consulta " + cell(consultation, 0, 0);
        return odontogram(db, consultationId, title);
    }

    private static String updateFinding(ParsedCommand command, DataBase db)
        throws SQLException {
        requirePairs(command, "UPDODO[\"id\",\"campo\",\"valor\",...]");
        long id = positiveId(param(command, 0), "El id del hallazgo");
        Map<String, String> changes = pairs(command, 1);
        requireChanges(changes);
        for (Map.Entry<String, String> entry : changes.entrySet()) {
            switch (entry.getKey()) {
                case "condition" -> oneOf(entry.getValue(), "La condición", CONDITIONS, false);
                case "surface" -> oneOf(entry.getValue(), "La cara", SURFACES, true);
                case "notes" -> optional(entry.getValue(), "Las notas", 2000);
                default -> throw new IllegalArgumentException(
                    "Campo no permitido: " + entry.getKey()
                );
            }
        }
        List<Object> values = new ArrayList<>();
        StringBuilder sql = new StringBuilder("UPDATE odontogram_entries SET ");
        for (Map.Entry<String, String> entry : changes.entrySet()) {
            if (sql.length() > "UPDATE odontogram_entries SET ".length()) sql.append(", ");
            sql.append(entry.getKey()).append(" = ?");
            values.add(findingValue(entry.getKey(), entry.getValue()));
        }
        sql.append(", updated_at = NOW() WHERE id = ?");
        values.add(id);
        int rows = db.update(sql.toString(), values.toArray());
        if (rows == 0) throw new IllegalArgumentException("No existe el hallazgo " + id);
        return HtmlBuilder.success("Hallazgo " + id + " actualizado");
    }

    private static String deleteFinding(ParsedCommand command, DataBase db)
        throws SQLException {
        requireParams(command, 1, 1, "DELODO[\"id\"]");
        long id = positiveId(param(command, 0), "El id del hallazgo");
        int rows = db.update("DELETE FROM odontogram_entries WHERE id = ?", id);
        if (rows == 0) throw new IllegalArgumentException("No existe el hallazgo " + id);
        return HtmlBuilder.success("Hallazgo " + id + " eliminado");
    }

    // ------------------------------------------------------------------
    // Utilidades
    // ------------------------------------------------------------------

    private static String odontogram(DataBase db, long consultationId, String title)
        throws SQLException {
        SqlResult entries = db.query(
            "SELECT tooth::text, COALESCE(surface,''), condition, COALESCE(notes,'') " +
            "FROM odontogram_entries WHERE consultation_id = ? " +
            "ORDER BY tooth, surface, id LIMIT ?", consultationId, maxRows + 1
        );
        if (entries.rows().size() > maxRows) {
            return HtmlBuilder.info(
                "El odontograma supera el máximo de " + maxRows + " hallazgos por correo"
            );
        }
        return OdontogramaHtml.render(title, entries);
    }

    private static void checkOverlap(
        DataBase db, long patientId, long doctorId,
        LocalDateTime start, LocalDateTime end, Long excludeId
    ) throws SQLException {
        List<Object> params = new ArrayList<>();
        params.add(Timestamp.valueOf(end));
        params.add(Timestamp.valueOf(start));
        params.add(doctorId);
        params.add(patientId);
        String sql = "SELECT id FROM appointments WHERE status NOT IN "
            + "('cancelada', 'no_asistio') "
            + "AND scheduled_at < ? "
            + "AND scheduled_at + duration_minutes * INTERVAL '1 minute' > ? "
            + "AND (doctor_id = ? OR patient_id = ?)";
        if (excludeId != null) {
            sql += " AND id <> ?";
            params.add(excludeId);
        }
        sql += " LIMIT 1";
        if (!db.query(sql, params.toArray()).isEmpty()) {
            throw new IllegalArgumentException(
                "La cita se solapa con otra existente del doctor o del paciente"
            );
        }
    }

    private static SqlResult requireAppointment(DataBase db, long id)
        throws SQLException {
        SqlResult row = db.query(
            "SELECT id::text, patient_id::text, doctor_id::text, " +
            "to_char(scheduled_at,'YYYY-MM-DD HH24:MI'), " +
            "duration_minutes::text, status FROM appointments WHERE id = ?", id
        );
        if (row.isEmpty()) throw new IllegalArgumentException("No existe la cita " + id);
        return row;
    }

    private static void requireEntity(DataBase db, String table, long id, String label)
        throws SQLException {
        if (!Set.of("patients", "doctors").contains(table)) {
            throw new IllegalArgumentException("Tabla no permitida: " + table);
        }
        if (db.query("SELECT id FROM " + table + " WHERE id = ?", id).isEmpty()) {
            throw new IllegalArgumentException("No existe el " + label + " " + id);
        }
    }

    private static String nextCode(DataBase db) throws SQLException {
        SqlResult row = db.query(
            "SELECT COALESCE(MAX(NULLIF(regexp_replace(code,'[^0-9]','','g'),'')::int),0) + 1 " +
            "FROM consultations"
        );
        int next = Integer.parseInt(cell(row, 0, 0));
        return String.format(Locale.ROOT, "CON-%04d", next);
    }

    private static ReportData.Range singleDay(String value) {
        return ReportData.rangeFromDate(ReportData.date(value, "La fecha"));
    }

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

    private static void requireChanges(Map<String, String> changes) {
        if (changes.isEmpty()) {
            throw new IllegalArgumentException("Indica al menos un campo a actualizar");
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

    private static LocalDateTime timestamp(String value, String label) {
        String text = value == null ? "" : value.trim();
        try {
            return LocalDateTime.parse(text.replace(' ', 'T'));
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException(
                label + " inválida (usa YYYY-MM-DD HH:MM): " + value
            );
        }
    }

    private static String oneOf(
        String value, String label, Set<String> allowed, boolean allowEmpty
    ) {
        String text = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
        if (text.isEmpty() && allowEmpty) return "";
        if (!allowed.contains(text)) {
            throw new IllegalArgumentException(
                label + " inválido. Valores: " + String.join(", ", allowed)
            );
        }
        return text;
    }

    private static String tooth(String value) {
        try {
            int number = Integer.parseInt(value == null ? "" : value.trim());
            if (number < 11 || number > 48) throw new NumberFormatException();
            return String.valueOf(number);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(
                "La pieza FDI debe estar entre 11 y 48: " + value
            );
        }
    }

    private static String required(String value, String label, int maxLength) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException(label + " es obligatorio");
        }
        return optional(value, label, maxLength);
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

    private static Object appointmentValue(String field, String value) {
        return switch (field) {
            case "status" -> oneOf(value, "El estado", APPOINTMENT_STATUS, false);
            case "scheduled_at" -> Timestamp.valueOf(timestamp(value, "La fecha de la cita"));
            case "duration_minutes" -> integer(value, "La duración", 5, 480);
            case "reason" -> required(value, "El motivo", 2000);
            case "notes" -> optional(value, "Las notas", 2000);
            default -> throw new IllegalArgumentException("Campo no permitido: " + field);
        };
    }

    private static Object consultationValue(String field, String value) {
        return switch (field) {
            case "status" -> oneOf(value, "El estado", CONSULTATION_STATUS, false);
            case "consulted_at" -> Timestamp.valueOf(timestamp(value, "La fecha de la consulta"));
            case "reason" -> required(value, "El motivo", 2000);
            case "diagnosis" -> optional(value, "El diagnóstico", 4000);
            case "observations" -> optional(value, "Las observaciones", 4000);
            default -> throw new IllegalArgumentException("Campo no permitido: " + field);
        };
    }

    private static Object findingValue(String field, String value) {
        return switch (field) {
            case "condition" -> oneOf(value, "La condición", CONDITIONS, false);
            case "surface" -> oneOf(value, "La cara", SURFACES, true);
            case "notes" -> optional(value, "Las notas", 2000);
            default -> throw new IllegalArgumentException("Campo no permitido: " + field);
        };
    }

    private static String cell(SqlResult result, int row, int column) {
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
