package org.example;

import java.sql.SQLException;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * CU7 (fase de solo lectura): auditoría consultable e indicadores.
 *
 * <p>Comandos registrados:</p>
 * <ul>
 *   <li>{@code LISAUD["desde","hasta"]} y {@code LISAUD["user_id","desde","hasta"]}</li>
 *   <li>{@code VERAUD["id"]}</li>
 *   <li>{@code LISIND["desde","hasta"]} (incluye ocupación por doctor)</li>
 *   <li>{@code REPIND["desde","hasta"]} (incluye ocupación por doctor)</li>
 * </ul>
 *
 * <p>No escribe en `activity_log` ni crea la tabla `email_messages` de
 * idempotencia: eso queda para la fase completa de CU7, que necesita el
 * contexto del correo y resolución de usuario. Reutiliza las consultas de
 * {@link ReportData} y los mismos límites de filas que CU8.</p>
 */
public final class Cu7Commands {

    private static final ZoneId REPORT_ZONE = ZoneId.of("America/La_Paz");
    private static int maxRows = 500;

    private Cu7Commands() {}

    /** Registra CU7 con el límite por defecto de 500 filas. */
    public static void register(CommandDispatcher dispatcher) {
        register(dispatcher, 500);
    }

    /** Registra CU7 con el límite de filas leído de configuración. */
    public static void register(CommandDispatcher dispatcher, int maxRows) {
        Cu7Commands.maxRows = Math.max(1, maxRows);
        dispatcher
            .register("LISAUD", "Auditoría",
                "LISAUD[\"desde\",\"hasta\"] | LISAUD[\"*\"|\"user_id\",\"desde\",\"hasta\"]",
                "Lista la auditoría del rango; el usuario es opcional.",
                Cu7Commands::listAudit)
            .register("VERAUD", "Auditoría", "VERAUD[\"id\"]",
                "Detalle de un registro de auditoría, con datos sensibles enmascarados.",
                Cu7Commands::viewAudit)
            .register("LISIND", "Indicadores", "LISIND[\"desde\",\"hasta\"]",
                "Indicadores del rango y ocupación de la agenda por doctor.",
                Cu7Commands::listIndicators)
            .register("REPIND", "Indicadores", "REPIND[\"desde\",\"hasta\"]",
                "Reporte con ocupación por doctor, citas, ingresos, planes e inventario.",
                Cu7Commands::indicatorReport);
    }

    // ------------------------------------------------------------------
    // Auditoría
    // ------------------------------------------------------------------

    private static String listAudit(ParsedCommand command, DataBase db)
        throws SQLException {
        if (command.paramCount() != 2 && command.paramCount() != 3) {
            throw new IllegalArgumentException(
                "LISAUD acepta 2 parámetros (fechas) o 3 (usuario, desde, hasta)"
            );
        }
        boolean byUser = command.paramCount() == 3;
        ReportData.Range range = ReportData.range(command, byUser ? 3 : 2, byUser ? 1 : 0);
        String userFilter = "";
        if (byUser) {
            String user = command.params().get(0).trim();
            if (!"*".equals(user)) {
                userFilter = " AND a.causer_id = ?";
            }
        }
        List<Object> params = new ArrayList<>();
        params.add(range.fromSql());
        params.add(range.toExclusive());
        if (byUser && !"*".equals(command.params().get(0).trim())) {
            params.add(positiveId(command.params().get(0), "El user_id"));
        }
        params.add(maxRows + 1);

        SqlResult rows = db.query(
            "SELECT a.id::text AS id, " +
            "to_char(a.created_at,'YYYY-MM-DD HH24:MI') AS fecha, " +
            "COALESCE(NULLIF(a.event,''),'registro') AS evento, " +
            "a.description AS descripcion, " +
            "COALESCE(NULLIF(a.log_name,''),'clinica') AS log, " +
            "COALESCE(u.name,'sistema') AS usuario, " +
            "COALESCE(a.subject_type,'') AS sujeto, " +
            "COALESCE(a.subject_id::text,'') AS sujeto_id " +
            "FROM activity_log a LEFT JOIN users u ON u.id = a.causer_id " +
            "WHERE a.created_at >= ? AND a.created_at < ?" + userFilter + " " +
            "ORDER BY a.created_at DESC, a.id DESC LIMIT ?",
            params.toArray()
        );
        return HtmlBuilder.info(
            "Auditoría registrada entre " + range.label() +
            (byUser ? " | usuario " + command.params().get(0).trim() : "")
        ) + limitedTable(masked(rows, 3), "auditoría");
    }

    private static String viewAudit(ParsedCommand command, DataBase db)
        throws SQLException {
        if (command.paramCount() != 1) {
            throw new IllegalArgumentException("VERAUD requiere el id de auditoría");
        }
        long id = positiveId(command.params().get(0), "El id de auditoría");
        SqlResult row = db.query(
            "SELECT a.id::text AS id, " +
            "to_char(a.created_at,'YYYY-MM-DD HH24:MI:SS') AS fecha, " +
            "COALESCE(NULLIF(a.log_name,''),'clinica') AS log, " +
            "COALESCE(NULLIF(a.event,''),'registro') AS evento, " +
            "a.description AS descripcion, " +
            "COALESCE(u.name,'sistema') AS usuario, " +
            "COALESCE(a.causer_type,'') AS tipo_usuario, " +
            "COALESCE(a.subject_type,'') AS sujeto, " +
            "COALESCE(a.subject_id::text,'') AS sujeto_id, " +
            "COALESCE(a.properties::text,'{}') AS propiedades, " +
            "COALESCE(a.attribute_changes::text,'{}') AS cambios " +
            "FROM activity_log a LEFT JOIN users u ON u.id = a.causer_id " +
            "WHERE a.id = ?",
            id
        );
        if (row.isEmpty()) {
            return HtmlBuilder.info("No existe un registro de auditoría con id " + id);
        }
        return HtmlBuilder.detailTable(
            "Auditoría #" + id,
            List.of("ID", "Fecha", "Log", "Evento", "Descripción", "Usuario",
                    "Tipo de usuario", "Sujeto", "Sujeto ID", "Propiedades", "Cambios"),
            List.of(
                value(row, 0, 0), value(row, 0, 1), value(row, 0, 2),
                value(row, 0, 3), mask(value(row, 0, 4)), value(row, 0, 5),
                value(row, 0, 6), value(row, 0, 7), value(row, 0, 8),
                mask(value(row, 0, 9)), mask(value(row, 0, 10))
            )
        );
    }

    // ------------------------------------------------------------------
    // Indicadores
    // ------------------------------------------------------------------

    private static String listIndicators(ParsedCommand command, DataBase db)
        throws SQLException {
        ReportData.Range range = ReportData.range(command, 2, 0);
        List<List<String>> rows = indicatorValues(db, range);
        return HtmlBuilder.info(
            "Indicadores entre " + range.label() +
            " | zona horaria " + REPORT_ZONE
        ) + HtmlBuilder.table(
            new SqlResult(List.of("Indicador", "Valor"), rows), "metrics"
        ) + occupancySection(db, range);
    }

    private static String indicatorReport(ParsedCommand command, DataBase db)
        throws SQLException {
        ReportData.Range range = ReportData.range(command, 2, 0);
        SqlResult summary = ReportData.summary(db, range);
        SqlResult attendance = ReportData.attendanceRows(db);
        String generated = ZonedDateTime.now(REPORT_ZONE)
            .toLocalDateTime().toString().substring(0, 16).replace('T', ' ');
        StringBuilder body = new StringBuilder();
        body.append(HtmlBuilder.info(
            "Reporte de indicadores " + range.label() + " | generado " + generated +
            " (" + REPORT_ZONE + ")"
        ));
        body.append(HtmlBuilder.detailTable(
            "Indicadores",
            List.of(
                "Ingresos confirmados", "Pacientes nuevos", "Pagos pendientes",
                "Planes en progreso", "Productos con stock bajo",
                "Lotes por vencer (30 días)", "Comprobantes emitidos",
                "Asistencia a citas (%)", "Registros de auditoría"
            ),
            List.of(
                ReportData.cell(summary, 0, 0), ReportData.cell(summary, 0, 1),
                ReportData.cell(summary, 0, 2), ReportData.cell(summary, 0, 3),
                ReportData.cell(summary, 0, 4), ReportData.cell(summary, 0, 5),
                ReportData.cell(summary, 0, 6), ReportData.cell(summary, 0, 7),
                auditCount(db, range)
            )
        ));
        body.append(HtmlBuilder.sectionTitle("Citas por estado"))
            .append(HtmlBuilder.table(attendance));
        body.append(occupancySection(db, range));
        body.append(HtmlBuilder.sectionTitle("Ingresos por día y tipo"))
            .append(limitedTable(
                ReportData.incomeRows(db, range, maxRows + 1), "ingresos"
            ));
        body.append(HtmlBuilder.sectionTitle("Pacientes nuevos por día"))
            .append(limitedTable(
                ReportData.patientRows(db, range, maxRows + 1), "pacientes"
            ));
        body.append(HtmlBuilder.sectionTitle("Planes por estado y doctor"))
            .append(limitedTable(
                ReportData.treatmentRows(db, range, maxRows + 1), "tratamientos"
            ));
        body.append(HtmlBuilder.sectionTitle("Stock y vencimientos"))
            .append(limitedTable(
                ReportData.stockRows(db, maxRows + 1), "stock"
            ));
        return body.toString();
    }

    /** Filas indicador/valor compartidas por LISIND y el conteo de auditoría. */
    private static List<List<String>> indicatorValues(DataBase db, ReportData.Range range)
        throws SQLException {
        SqlResult summary = ReportData.summary(db, range);
        SqlResult attendance = ReportData.attendanceRows(db);
        List<List<String>> rows = new ArrayList<>();
        rows.add(List.of("Ingresos confirmados", ReportData.cell(summary, 0, 0)));
        rows.add(List.of("Pacientes nuevos", ReportData.cell(summary, 0, 1)));
        rows.add(List.of("Pagos pendientes", ReportData.cell(summary, 0, 2)));
        rows.add(List.of("Planes en progreso", ReportData.cell(summary, 0, 3)));
        rows.add(List.of("Productos con stock bajo", ReportData.cell(summary, 0, 4)));
        rows.add(List.of("Lotes por vencer (30 días)", ReportData.cell(summary, 0, 5)));
        rows.add(List.of("Comprobantes emitidos", ReportData.cell(summary, 0, 6)));
        rows.add(List.of("Asistencia a citas (%)", ReportData.cell(summary, 0, 7)));
        rows.add(List.of("Registros de auditoría", auditCount(db, range)));
        for (List<String> status : attendance.rows()) {
            String estado = status.size() > 0 ? status.get(0) : "";
            String citas = status.size() > 1 ? status.get(1) : "";
            String porcentaje = status.size() > 2 ? status.get(2) : "";
            rows.add(List.of("Citas " + estado, citas + " (" + porcentaje + "%)"));
        }
        return rows;
    }

    private static String auditCount(DataBase db, ReportData.Range range)
        throws SQLException {
        SqlResult result = db.query(
            "SELECT COUNT(*) AS total FROM activity_log " +
            "WHERE created_at >= ? AND created_at < ?",
            range.fromSql(), range.toExclusive()
        );
        return ReportData.cell(result, 0, 0);
    }

    // ------------------------------------------------------------------
    // Utilidades
    // ------------------------------------------------------------------

    /** Tabla de ocupación por doctor, con la barra en la última columna. */
    private static String occupancySection(DataBase db, ReportData.Range range)
        throws SQLException {
        SqlResult rows = ReportData.doctorOccupancyRows(db, range, maxRows + 1);
        if (rows.rows().size() > maxRows) {
            return HtmlBuilder.sectionTitle("Ocupación por doctor") + HtmlBuilder.info(
                "La ocupación supera el máximo de " + maxRows +
                " doctores por correo. Acota el rango."
            );
        }
        return HtmlBuilder.sectionTitle("Ocupación por doctor")
            + HtmlBuilder.table(rows, "occupancy", 4);
    }

    private static String limitedTable(SqlResult result, String report) {
        if (result.rows().size() > maxRows) {
            return HtmlBuilder.info(
                "El bloque de " + report + " supera el máximo de " + maxRows +
                " filas por correo. Acota el rango o usa EXPREP de CU8 " +
                "para descargar el CSV."
            );
        }
        return HtmlBuilder.table(result);
    }

    private static String value(SqlResult result, int row, int column) {
        return ReportData.cell(result, row, column);
    }

    /** Devuelve el resultado con una columna enmascarada. */
    private static SqlResult masked(SqlResult result, int column) {
        List<List<String>> rows = new ArrayList<>();
        for (List<String> row : result.rows()) {
            List<String> copy = new ArrayList<>(row);
            if (column < copy.size()) copy.set(column, mask(copy.get(column)));
            rows.add(copy);
        }
        return new SqlResult(result.columns(), rows);
    }

    /** Enmascara secretos en JSON y datos personales en texto plano. */
    private static String mask(String value) {
        if (value == null || value.isEmpty()) return "";
        return Redaction.basic(Redaction.json(value));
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
}
