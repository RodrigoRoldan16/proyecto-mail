package org.example;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * CU4 (fase de solo lectura): catálogo de tratamientos, planes, historial
 * clínico y recetas.
 *
 * <p>Comandos registrados:</p>
 * <ul>
 *   <li>{@code LISTRA}, {@code VERTRA}</li>
 *   <li>{@code LISPLA}, {@code VERPLA}, {@code LISITE}</li>
 *   <li>{@code LISHIS}, {@code VERHIS}</li>
 *   <li>{@code LISREC}, {@code VERREC}</li>
 * </ul>
 *
 * <p>El historial se compone de {@code consultations} + {@code treatment_plans}
 * + {@code prescriptions}; no se crea ninguna tabla nueva. Este handler solo
 * llama a {@link DataBase#query}: no escribe, no abre transacciones y todos los
 * valores van ligados. Los nombres de campo dinámicos salen de listas blancas.</p>
 */
public final class Cu4Commands {

    private static final Set<String> PLAN_STATUSES = Set.of(
        "borrador", "aprobado", "en_progreso", "completado", "cancelado"
    );
    private static final Set<String> RECORD_FILTERS = Set.of(
        "patient_id", "consultation_id"
    );
    private static int maxRows = 500;

    private Cu4Commands() {}

    /** Registra CU4 con el límite por defecto de 500 filas. */
    public static void register(CommandDispatcher dispatcher) {
        register(dispatcher, 500);
    }

    /** Registra CU4 con el límite de filas leído de configuración. */
    public static void register(CommandDispatcher dispatcher, int maxRows) {
        Cu4Commands.maxRows = Math.max(1, maxRows);
        dispatcher
            .register("LISTRA", "Tratamientos",
                "LISTRA[\"*\" | \"categoria\",\"nombre\"]",
                "Lista el catálogo de tratamientos; el filtro por categoría es opcional.",
                Cu4Commands::listTreatments)
            .register("VERTRA", "Tratamientos", "VERTRA[\"id\"]",
                "Detalle de un tratamiento del catálogo.",
                Cu4Commands::viewTreatment)
            .register("LISPLA", "Planes de tratamiento",
                "LISPLA[\"*\" | \"patient_id\",\"id\" | \"status\",\"estado\"]",
                "Lista planes por paciente o estado (activo = en_progreso).",
                Cu4Commands::listPlans)
            .register("VERPLA", "Planes de tratamiento", "VERPLA[\"id\"]",
                "Detalle de un plan con sus ítems y el total recalculado.",
                Cu4Commands::viewPlan)
            .register("LISITE", "Planes de tratamiento", "LISITE[\"treatment_plan_id\"]",
                "Lista los procedimientos de un plan con piezas FDI y subtotales.",
                Cu4Commands::listPlanItems)
            .register("LISHIS", "Historial y recetas", "LISHIS[\"patient_id\"]",
                "Historial clínico del paciente: consultas, planes y recetas.",
                Cu4Commands::listHistory)
            .register("VERHIS", "Historial y recetas", "VERHIS[\"consultation_id\"]",
                "Detalle de una consulta con odontograma, planes y recetas.",
                Cu4Commands::viewHistory)
            .register("LISREC", "Historial y recetas",
                "LISREC[\"patient_id\",\"id\" | \"consultation_id\",\"id\"]",
                "Lista recetas por paciente o por consulta.",
                Cu4Commands::listPrescriptions)
            .register("VERREC", "Historial y recetas", "VERREC[\"id\"]",
                "Receta lista para impresión con todos sus medicamentos.",
                Cu4Commands::viewPrescription);
    }

    // ------------------------------------------------------------------
    // Catálogo de tratamientos
    // ------------------------------------------------------------------

    private static String listTreatments(ParsedCommand command, DataBase db)
        throws SQLException {
        String where = "";
        String label = "Catálogo de tratamientos";
        List<Object> params = new ArrayList<>();
        if (command.paramCount() == 1
            && "*".equals(command.params().get(0).trim())) {
            // Sin filtro.
        } else if (command.paramCount() == 2
            && "categoria".equals(command.params().get(0).trim().toLowerCase(Locale.ROOT))) {
            String category = required(command.params().get(1), "La categoría", 60);
            where = " WHERE lower(t.category) = lower(?)";
            params.add(category);
            label = "Tratamientos de la categoría " + category;
        } else if (command.paramCount() != 0) {
            throw new IllegalArgumentException(
                "Uso: LISTRA[\"*\" | \"categoria\",\"nombre\"]"
            );
        }
        params.add(maxRows + 1);
        SqlResult rows = db.query(
            TREATMENT_SELECT + where + " ORDER BY t.id LIMIT ?", params.toArray()
        );
        return HtmlBuilder.info(label) + limitedTable(rows, "tratamientos");
    }

    private static String viewTreatment(ParsedCommand command, DataBase db)
        throws SQLException {
        requireParams(command, 1, 1, "VERTRA[\"id\"]");
        long id = positiveId(param(command, 0), "El id del tratamiento");
        SqlResult row = db.query(
            "SELECT t.id::text AS id, t.code, t.name AS nombre, " +
            "COALESCE(t.category,'') AS categoria, " +
            "to_char(t.price,'FM9999999990.00') AS precio, " +
            "t.duration_minutes::text AS minutos, " +
            "CASE WHEN t.active THEN 'Sí' ELSE 'No' END AS activo, " +
            "COALESCE(t.description,'') AS descripcion " +
            "FROM treatments t WHERE t.id = ?", id
        );
        if (row.isEmpty()) {
            return HtmlBuilder.info("No existe el tratamiento " + id);
        }
        return HtmlBuilder.detailTable(
            "Tratamiento " + cell(row, 0, 1) + " — " + cell(row, 0, 2),
            List.of("ID", "Código", "Nombre", "Categoría", "Precio", "Duración (min)",
                    "Activo", "Descripción"),
            List.of(cell(row, 0, 0), cell(row, 0, 1), cell(row, 0, 2),
                    cell(row, 0, 3), cell(row, 0, 4), cell(row, 0, 5),
                    cell(row, 0, 6), cell(row, 0, 7))
        );
    }

    private static final String TREATMENT_SELECT =
        "SELECT t.id::text AS id, t.code, t.name AS nombre, " +
        "COALESCE(t.category,'') AS categoria, " +
        "to_char(t.price,'FM9999999990.00') AS precio, " +
        "t.duration_minutes::text AS minutos, " +
        "CASE WHEN t.active THEN 'Sí' ELSE 'No' END AS activo FROM treatments t";

    // ------------------------------------------------------------------
    // Planes de tratamiento e ítems
    // ------------------------------------------------------------------

    private static String listPlans(ParsedCommand command, DataBase db)
        throws SQLException {
        String where = "";
        String label = "Planes de tratamiento";
        List<Object> params = new ArrayList<>();
        if (command.paramCount() == 1
            && "*".equals(command.params().get(0).trim())) {
            // Sin filtro.
        } else if (command.paramCount() == 0) {
            // Sin filtro.
        } else if (command.paramCount() == 2) {
            String field = command.params().get(0).trim().toLowerCase(Locale.ROOT);
            if ("patient_id".equals(field)) {
                long patientId = positiveId(command.params().get(1), "El patient_id");
                where = " WHERE tp.patient_id = ?";
                params.add(patientId);
                label = "Planes del paciente " + patientId;
            } else if ("status".equals(field)) {
                String status = planStatus(command.params().get(1));
                where = " WHERE tp.status = ?";
                params.add(status);
                label = "Planes en estado " + status;
            } else {
                throw new IllegalArgumentException(
                    "El filtro de LISPLA debe ser \"patient_id\" o \"status\": "
                    + command.params().get(0)
                );
            }
        } else {
            throw new IllegalArgumentException(
                "Uso: LISPLA[\"*\" | \"patient_id\",\"id\" | \"status\",\"estado\"]"
            );
        }
        params.add(maxRows + 1);
        SqlResult rows = db.query(
            PLAN_SELECT + where + " ORDER BY tp.id LIMIT ?", params.toArray()
        );
        return HtmlBuilder.info(label) + limitedTable(rows, "planes");
    }

    private static String viewPlan(ParsedCommand command, DataBase db)
        throws SQLException {
        requireParams(command, 1, 1, "VERPLA[\"id\"]");
        long id = positiveId(param(command, 0), "El id del plan");
        SqlResult row = db.query(PLAN_SELECT + " WHERE tp.id = ?", id);
        if (row.isEmpty()) {
            return HtmlBuilder.info("No existe el plan de tratamiento " + id);
        }
        SqlResult allItems = planItems(db, id);
        SqlResult items = ReportData.limit(allItems, maxRows);
        BigDecimal calculated = ReportData.sumColumn(items, 6);
        String info = "Ítems: " + items.rows().size()
            + " | total registrado: " + cell(row, 0, 9)
            + " | total calculado: " + String.format(Locale.ROOT, "%.2f", calculated);
        return HtmlBuilder.detailTable(
            "Plan " + cell(row, 0, 1) + " — " + cell(row, 0, 2),
            List.of("ID", "Código", "Paciente", "Nombre paciente", "Doctor",
                    "Consulta", "Estado", "Inicio", "Fin", "Total", "Notas"),
            List.of(cell(row, 0, 0), cell(row, 0, 1), cell(row, 0, 2),
                    cell(row, 0, 3), cell(row, 0, 4), cell(row, 0, 5),
                    cell(row, 0, 6), cell(row, 0, 7), cell(row, 0, 8),
                    cell(row, 0, 9), cell(row, 0, 11))
        ) + HtmlBuilder.info(info) + "<h3>Procedimientos del plan</h3>\n"
            + Tables.limited(allItems, maxRows, "procedimientos");
    }

    private static String listPlanItems(ParsedCommand command, DataBase db)
        throws SQLException {
        requireParams(command, 1, 1, "LISITE[\"treatment_plan_id\"]");
        long planId = positiveId(param(command, 0), "El treatment_plan_id");
        SqlResult plan = db.query(
            "SELECT code FROM treatment_plans WHERE id = ?", planId
        );
        if (plan.isEmpty()) {
            return HtmlBuilder.info("No existe el plan de tratamiento " + planId);
        }
        return HtmlBuilder.info("Procedimientos del plan "
            + cell(plan, 0, 0) + " (id " + planId + ")")
            + Tables.limited(planItems(db, planId), maxRows, "procedimientos");
    }

    private static SqlResult planItems(DataBase db, long planId) throws SQLException {
        return db.query(
            ITEM_SELECT + " WHERE i.treatment_plan_id = ? ORDER BY i.id LIMIT ?",
            planId, maxRows + 1
        );
    }

    private static final String PLAN_SELECT =
        "SELECT tp.id::text AS id, COALESCE(tp.code,'') AS codigo, p.code AS paciente, " +
        "COALESCE(p.first_name || ' ' || p.last_name,'') AS nombre_paciente, " +
        "u.name AS doctor, COALESCE(c.code,'') AS consulta, tp.status AS estado, " +
        "COALESCE(to_char(tp.start_date,'YYYY-MM-DD'),'') AS inicio, " +
        "COALESCE(to_char(tp.end_date,'YYYY-MM-DD'),'') AS fin, " +
        "to_char(tp.total,'FM9999999990.00') AS total, " +
        "(SELECT COUNT(*) FROM treatment_plan_items i " +
        " WHERE i.treatment_plan_id = tp.id) AS items, " +
        "COALESCE(tp.notes,'') AS notas FROM treatment_plans tp " +
        "JOIN patients p ON p.id = tp.patient_id " +
        "JOIN doctors d ON d.id = tp.doctor_id " +
        "JOIN users u ON u.id = d.user_id " +
        "LEFT JOIN consultations c ON c.id = tp.consultation_id";

    private static final String ITEM_SELECT =
        "SELECT i.id::text AS id, COALESCE(t.code,'') AS codigo_tratamiento, " +
        "COALESCE(t.name,'Procedimiento sin catálogo') AS tratamiento, " +
        "COALESCE(i.tooth::text,'') AS pieza_fdi, " +
        "i.quantity::text AS cantidad, " +
        "to_char(i.unit_price,'FM9999999990.00') AS precio_unitario, " +
        "to_char(i.subtotal,'FM9999999990.00') AS subtotal, " +
        "i.status AS estado, i.sessions_planned::text AS sesiones_planificadas, " +
        "i.sessions_done::text AS sesiones_realizadas, " +
        "COALESCE(i.notes,'') AS notas FROM treatment_plan_items i " +
        "LEFT JOIN treatments t ON t.id = i.treatment_id";

    // ------------------------------------------------------------------
    // Historial clínico
    // ------------------------------------------------------------------

    private static String listHistory(ParsedCommand command, DataBase db)
        throws SQLException {
        requireParams(command, 1, 1, "LISHIS[\"patient_id\"]");
        long patientId = positiveId(param(command, 0), "El patient_id");
        SqlResult patient = db.query(
            "SELECT p.code, COALESCE(p.first_name || ' ' || p.last_name,'') " +
            "FROM patients p WHERE p.id = ?", patientId
        );
        if (patient.isEmpty()) {
            return HtmlBuilder.info("No existe el paciente " + patientId);
        }
        SqlResult rows = db.query(
            HISTORY_SELECT, patientId, patientId, patientId, maxRows + 1
        );
        return HtmlBuilder.info("Historial clínico de " + cell(patient, 0, 0)
            + " — " + cell(patient, 0, 1))
            + limitedTable(rows, "eventos del historial");
    }

    private static String viewHistory(ParsedCommand command, DataBase db)
        throws SQLException {
        requireParams(command, 1, 1, "VERHIS[\"consultation_id\"]");
        long id = positiveId(param(command, 0), "El consultation_id");
        SqlResult row = db.query(
            "SELECT c.id::text, COALESCE(c.code,''), p.code, u.name, " +
            "to_char(c.consulted_at,'YYYY-MM-DD HH24:MI'), c.status, " +
            "COALESCE(c.reason,''), COALESCE(c.diagnosis,''), " +
            "COALESCE(c.observations,'') FROM consultations c " +
            "JOIN patients p ON p.id = c.patient_id " +
            "JOIN doctors d ON d.id = c.doctor_id " +
            "JOIN users u ON u.id = d.user_id WHERE c.id = ?", id
        );
        if (row.isEmpty()) {
            return HtmlBuilder.info("No existe la consulta " + id);
        }
        String code = cell(row, 0, 1);
        SqlResult entries = db.query(
            "SELECT tooth::text, COALESCE(surface,''), condition, " +
            "COALESCE(notes,'') FROM odontogram_entries " +
            "WHERE consultation_id = ? ORDER BY tooth, surface, id", id
        );
        SqlResult plans = db.query(
            "SELECT id::text, COALESCE(code,'') AS codigo, status AS estado, " +
            "to_char(total,'FM9999999990.00') AS total FROM treatment_plans " +
            "WHERE consultation_id = ? ORDER BY id LIMIT ?", id, maxRows + 1
        );
        SqlResult recipes = db.query(
            "SELECT id::text, COALESCE(code,'') AS codigo, " +
            "to_char(issued_at,'YYYY-MM-DD HH24:MI') AS fecha " +
            "FROM prescriptions WHERE consultation_id = ? " +
            "ORDER BY issued_at DESC, id DESC LIMIT ?", id, maxRows + 1
        );
        StringBuilder html = new StringBuilder(HtmlBuilder.detailTable(
            "Consulta " + code + " — " + cell(row, 0, 2),
            List.of("ID", "Código", "Paciente", "Doctor", "Fecha", "Estado",
                    "Motivo", "Diagnóstico", "Observaciones"),
            List.of(cell(row, 0, 0), code, cell(row, 0, 2), cell(row, 0, 3),
                    cell(row, 0, 4), cell(row, 0, 5), cell(row, 0, 6),
                    cell(row, 0, 7), cell(row, 0, 8))
        ));
        html.append("<h3>Planes de tratamiento</h3>\n")
            .append(limitedTable(plans, "planes"))
            .append("<h3>Recetas</h3>\n")
            .append(limitedTable(recipes, "recetas"));
        if (entries.rows().size() > maxRows) {
            html.append(HtmlBuilder.info(
                "El odontograma supera el máximo de " + maxRows + " hallazgos por correo"
            ));
        } else {
            html.append(OdontogramaHtml.render(
                "Odontograma FDI — Consulta " + code, entries
            ));
        }
        return html.toString();
    }

    private static final String HISTORY_SELECT =
        "SELECT to_char(fecha,'YYYY-MM-DD HH24:MI') AS fecha, tipo, codigo, " +
        "detalle, estado FROM (" +
        "SELECT c.consulted_at AS fecha, 'Consulta'::text AS tipo, " +
        "COALESCE(c.code,'') AS codigo, " +
        "left(COALESCE(NULLIF(c.diagnosis,''), c.reason, ''), 140) AS detalle, " +
        "c.status AS estado FROM consultations c WHERE c.patient_id = ? " +
        "UNION ALL " +
        "SELECT tp.created_at, 'Plan'::text, COALESCE(tp.code,''), " +
        "left(COALESCE(tp.notes,''), 140), tp.status " +
        "FROM treatment_plans tp WHERE tp.patient_id = ? " +
        "UNION ALL " +
        "SELECT pr.issued_at, 'Receta'::text, COALESCE(pr.code,''), " +
        "left(COALESCE(pr.notes,''), 140), " +
        "CASE WHEN EXISTS (SELECT 1 FROM prescription_items pi " +
        " WHERE pi.prescription_id = pr.id) THEN 'con ítems' ELSE 'sin ítems' END " +
        "FROM prescriptions pr WHERE pr.patient_id = ?" +
        ") historial ORDER BY fecha DESC, codigo LIMIT ?";

    // ------------------------------------------------------------------
    // Recetas
    // ------------------------------------------------------------------

    private static String listPrescriptions(ParsedCommand command, DataBase db)
        throws SQLException {
        requireParams(command, 2, 2,
            "LISREC[\"patient_id\",\"id\" | \"consultation_id\",\"id\"]");
        String field = command.params().get(0).trim().toLowerCase(Locale.ROOT);
        if (!RECORD_FILTERS.contains(field)) {
            throw new IllegalArgumentException(
                "El filtro de LISREC debe ser \"patient_id\" o \"consultation_id\": "
                + command.params().get(0)
            );
        }
        long id = positiveId(command.params().get(1), "El " + field);
        SqlResult rows = db.query(
            PRESCRIPTION_SELECT + " WHERE pr." + field + " = ? " +
            "ORDER BY pr.issued_at DESC, pr.id DESC LIMIT ?", id, maxRows + 1
        );
        return HtmlBuilder.info("Recetas por " + field + " " + id)
            + limitedTable(rows, "recetas");
    }

    private static String viewPrescription(ParsedCommand command, DataBase db)
        throws SQLException {
        requireParams(command, 1, 1, "VERREC[\"id\"]");
        long id = positiveId(param(command, 0), "El id de la receta");
        SqlResult row = db.query(PRESCRIPTION_SELECT + " WHERE pr.id = ?", id);
        if (row.isEmpty()) {
            return HtmlBuilder.info("No existe la receta " + id);
        }
        SqlResult items = db.query(
            "SELECT pi.id::text, pi.medication, COALESCE(pi.presentation,''), " +
            "COALESCE(pi.dose,''), COALESCE(pi.frequency,''), " +
            "COALESCE(pi.duration,''), pi.quantity::text, " +
            "COALESCE(pi.instructions,'') FROM prescription_items pi " +
            "WHERE pi.prescription_id = ? ORDER BY pi.id LIMIT ?", id, maxRows + 1
        );
        StringBuilder html = new StringBuilder(HtmlBuilder.detailTable(
            "Receta " + cell(row, 0, 1) + " — " + cell(row, 0, 3),
            List.of("ID", "Código", "Fecha", "Paciente", "Doctor", "Consulta",
                    "Medicamentos", "Notas"),
            List.of(cell(row, 0, 0), cell(row, 0, 1), cell(row, 0, 2),
                    cell(row, 0, 4) + " (" + cell(row, 0, 3) + ")",
                    cell(row, 0, 5), cell(row, 0, 6), cell(row, 0, 7),
                    cell(row, 0, 8))
        ));
        html.append("<h3>Medicamentos</h3>\n")
            .append(Tables.limited(items, maxRows, "medicamentos"));
        if (items.isEmpty()) {
            html.append(HtmlBuilder.info(
                "La receta no tiene medicamentos; no se considera completa."
            ));
        }
        return html.toString();
    }

    private static final String PRESCRIPTION_SELECT =
        "SELECT pr.id::text AS id, COALESCE(pr.code,'') AS codigo, " +
        "to_char(pr.issued_at,'YYYY-MM-DD HH24:MI') AS fecha, p.code AS paciente, " +
        "COALESCE(p.first_name || ' ' || p.last_name,'') AS nombre_paciente, " +
        "u.name AS doctor, COALESCE(c.code,'') AS consulta, " +
        "(SELECT COUNT(*) FROM prescription_items pi " +
        " WHERE pi.prescription_id = pr.id) AS items, " +
        "COALESCE(pr.notes,'') AS notas FROM prescriptions pr " +
        "JOIN patients p ON p.id = pr.patient_id " +
        "JOIN doctors d ON d.id = pr.doctor_id " +
        "JOIN users u ON u.id = d.user_id " +
        "LEFT JOIN consultations c ON c.id = pr.consultation_id";

    // ------------------------------------------------------------------
    // Utilidades
    // ------------------------------------------------------------------

    private static String planStatus(String value) {
        String status = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
        if ("activo".equals(status)) {
            status = "en_progreso";
        }
        if (!PLAN_STATUSES.contains(status)) {
            throw new IllegalArgumentException(
                "Estado de plan inválido: " + value + ". Valores: "
                + String.join(", ", PLAN_STATUSES)
            );
        }
        return status;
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
