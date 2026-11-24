package org.example;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * CU8: reportes y estadísticas.
 *
 * <p>Comandos registrados:</p>
 * <ul>
 *   <li>{@code REPING["desde","hasta"]} — ingresos confirmados por día y tipo</li>
 *   <li>{@code REPPAC["desde","hasta"]} — pacientes nuevos y activos</li>
 *   <li>{@code REPTRA["desde","hasta"]} — planes por estado y doctor</li>
 *   <li>{@code REPSTOCK["*"]} — stock, mínimos y vencimientos</li>
 *   <li>{@code REPGEN["desde","hasta"]} — resumen ejecutivo</li>
 *   <li>{@code EXPREP["tipo","desde","hasta"]} — CSV adjunto</li>
 * </ul>
 *
 * <p>Solo lectura: no hay transacciones ni tablas nuevas. Los rangos se limitan
 * a 366 días y el SQL siempre usa parámetros ligados. La autorización por rol
 * queda para la Fase 0, igual que en CU2 y la ayuda.</p>
 */
public final class Cu8Commands {

    private static final Map<String, String> EXPORT_TYPES = Map.of(
        "ingresos", "ingresos por día y tipo",
        "pacientes", "pacientes nuevos por día",
        "tratamientos", "planes por estado y doctor",
        "stock", "stock mínimo y vencimientos"
    );
    private static final ZoneId REPORT_ZONE = ZoneId.of("America/La_Paz");

    private static int maxRows = 500;
    private static int reportMaxRows = 5_000;

    private Cu8Commands() {}

    /** Registra CU8 con los límites por defecto (500 filas HTML / 5000 CSV). */
    public static void register(CommandDispatcher dispatcher) {
        register(dispatcher, 500, 5_000);
    }

    /** Registra CU8 con los límites leídos de configuración. */
    public static void register(
        CommandDispatcher dispatcher, int maxRows, int reportMaxRows
    ) {
        Cu8Commands.maxRows = Math.max(1, maxRows);
        Cu8Commands.reportMaxRows = Math.max(1, reportMaxRows);
        dispatcher
            .register("REPING", "REPING[\"desde\",\"hasta\"]",
                "Ingresos confirmados por día y tipo (YYYY-MM-DD).",
                Cu8Commands::incomeReport)
            .register("REPPAC", "REPPAC[\"desde\",\"hasta\"]",
                "Pacientes nuevos por día, activos y total histórico.",
                Cu8Commands::patientReport)
            .register("REPTRA", "REPTRA[\"desde\",\"hasta\"]",
                "Planes de tratamiento por estado y doctor.",
                Cu8Commands::treatmentReport)
            .register("REPSTOCK", "REPSTOCK[\"*\"]",
                "Stock frente al mínimo, lotes y vencimientos a 30 días.",
                Cu8Commands::stockReport)
            .register("REPGEN", "REPGEN[\"desde\",\"hasta\"]",
                "Resumen ejecutivo: citas, ingresos, caja, planes e inventario.",
                Cu8Commands::executiveReport);
        dispatcher.registerWithAttachment(
            "EXPREP", "EXPREP[\"ingresos|pacientes|tratamientos|stock\",\"desde\",\"hasta\"]",
            "Adjunta el reporte elegido como CSV UTF-8 con separador ';'.",
            Cu8Commands::exportReport
        );
    }

    // ------------------------------------------------------------------
    // Reportes HTML
    // ------------------------------------------------------------------

    private static String incomeReport(ParsedCommand command, DataBase db)
        throws SQLException {
        Range range = requireRange(command, 2);
        SqlResult rows = incomeRows(db, range, maxRows + 1);
        BigDecimal total = sumColumn(rows, 3);
        return HtmlBuilder.info(
            "Ingresos confirmados entre " + range.label() + ". Total: " + money(total)
        ) + limitedTable(rows, "ingresos");
    }

    private static String patientReport(ParsedCommand command, DataBase db)
        throws SQLException {
        Range range = requireRange(command, 2);
        SqlResult summary = db.query(
            "SELECT COUNT(*) FILTER (WHERE created_at >= ? AND created_at < ?) AS nuevos, " +
            "COUNT(*) FILTER (WHERE active) AS activos, COUNT(*) AS total " +
            "FROM patients",
            range.fromSql(), range.toExclusive()
        );
        SqlResult rows = patientRows(db, range, maxRows + 1);
        return HtmlBuilder.detailTable(
            "Pacientes",
            List.of("Nuevos en el rango", "Activos actuales", "Total histórico"),
            List.of(cell(summary, 0, 0), cell(summary, 0, 1), cell(summary, 0, 2))
        ) + limitedTable(rows, "pacientes");
    }

    private static String treatmentReport(ParsedCommand command, DataBase db)
        throws SQLException {
        Range range = requireRange(command, 2);
        SqlResult rows = treatmentRows(db, range, maxRows + 1);
        return HtmlBuilder.info(
            "Planes creados entre " + range.label() +
            ". Los totales son los registrados en cada plan."
        ) + limitedTable(rows, "tratamientos");
    }

    private static String stockReport(ParsedCommand command, DataBase db)
        throws SQLException {
        if (command.paramCount() > 1 ||
            (command.paramCount() == 1 &&
             !"*".equals(command.params().get(0).trim()))) {
            throw new IllegalArgumentException("REPSTOCK acepta únicamente \"*\"");
        }
        SqlResult rows = stockRows(db, maxRows + 1);
        return HtmlBuilder.info(
            "Existencias al " + LocalDate.now(REPORT_ZONE) +
            " | vencimientos considerados a 30 días."
        ) + limitedTable(rows, "stock");
    }

    private static String executiveReport(ParsedCommand command, DataBase db)
        throws SQLException {
        Range range = requireRange(command, 2);
        SqlResult summary = db.query(
            "SELECT " +
            "(SELECT COALESCE(SUM(amount),0) FROM payments " +
            " WHERE status='pagado' AND paid_at >= ? AND paid_at < ?) AS ingresos, " +
            "(SELECT COUNT(*) FROM patients " +
            " WHERE created_at >= ? AND created_at < ?) AS nuevos, " +
            "(SELECT COUNT(*) FROM payments WHERE status='pendiente') AS pendientes, " +
            "(SELECT COUNT(*) FROM treatment_plans WHERE status='en_progreso') AS en_progreso, " +
            "(SELECT COUNT(*) FROM products WHERE active AND stock <= min_stock) AS stock_bajo, " +
            "(SELECT COUNT(*) FROM batches " +
            " WHERE expiry_date <= CURRENT_DATE + INTERVAL '30 days') AS por_vencer, " +
            "(SELECT COUNT(*) FROM receipts WHERE status='emitido') AS comprobantes, " +
            "(SELECT ROUND(100.0 * COUNT(*) FILTER (WHERE status='atendida') " +
            " / NULLIF(COUNT(*),0),1) FROM appointments) AS asistencia",
            range.fromSql(), range.toExclusive(),
            range.fromSql(), range.toExclusive()
        );
        SqlResult attendance = db.query(
            "SELECT status AS estado, COUNT(*) AS citas, " +
            "to_char(ROUND(100.0 * COUNT(*) / NULLIF(SUM(COUNT(*)) OVER (),0),1), " +
            "'FM9990.0') AS porcentaje " +
            "FROM appointments GROUP BY status ORDER BY status"
        );
        String generated = ZonedDateTime.now(REPORT_ZONE)
            .toLocalDateTime().toString().substring(0, 16).replace('T', ' ');
        return HtmlBuilder.info(
            "Resumen ejecutivo " + range.label() + " | generado " + generated +
            " (" + REPORT_ZONE + ")"
        ) + HtmlBuilder.detailTable(
            "Indicadores",
            List.of(
                "Ingresos confirmados", "Pacientes nuevos", "Pagos pendientes",
                "Planes en progreso", "Productos con stock bajo",
                "Lotes por vencer (30 días)", "Comprobantes emitidos",
                "Asistencia a citas (%)"
            ),
            List.of(
                cell(summary, 0, 0), cell(summary, 0, 1), cell(summary, 0, 2),
                cell(summary, 0, 3), cell(summary, 0, 4), cell(summary, 0, 5),
                cell(summary, 0, 6), cell(summary, 0, 7)
            )
        ) + HtmlBuilder.table(attendance);
    }

    // ------------------------------------------------------------------
    // Exportación CSV
    // ------------------------------------------------------------------

    private static CommandDispatcher.CommandResult exportReport(
        ParsedCommand command, DataBase db
    ) throws SQLException {
        if (command.paramCount() != 3) {
            throw new IllegalArgumentException(
                "EXPREP requiere tipo, desde y hasta: " +
                "EXPREP[\"ingresos\",\"2026-01-01\",\"2026-01-31\"]"
            );
        }
        String type = command.params().get(0).trim().toLowerCase(Locale.ROOT);
        if (!EXPORT_TYPES.containsKey(type)) {
            throw new IllegalArgumentException(
                "Tipo de reporte no válido: " + type +
                ". Usa ingresos, pacientes, tratamientos o stock"
            );
        }
        Range range = requireRange(command, 3, 1);
        SqlResult rows = switch (type) {
            case "ingresos" -> incomeRows(db, range, reportMaxRows + 1);
            case "pacientes" -> patientRows(db, range, reportMaxRows + 1);
            case "tratamientos" -> treatmentRows(db, range, reportMaxRows + 1);
            case "stock" -> stockRows(db, reportMaxRows + 1);
            default -> throw new IllegalArgumentException("Tipo no soportado: " + type);
        };
        boolean truncated = rows.rows().size() > reportMaxRows;
        SqlResult export = truncated
            ? new SqlResult(rows.columns(), rows.rows().subList(0, reportMaxRows))
            : rows;
        SMTPSend.Attachment attachment =
            CsvExporter.attachment(type, range.from(), range.to(), export);

        StringBuilder body = new StringBuilder();
        body.append(HtmlBuilder.success(
            "Reporte " + EXPORT_TYPES.get(type) + " exportado a " +
            attachment.filename()
        ));
        body.append(HtmlBuilder.info(
            "Rango " + range.label() + " | " + export.rows().size() +
            " filas | CSV UTF-8 con separador ';'."
        ));
        if (truncated) {
            body.append(HtmlBuilder.info(
                "El reporte superó el límite de " + reportMaxRows +
                " filas; el CSV contiene solo las primeras " + reportMaxRows + "."
            ));
        }
        int preview = Math.min(10, export.rows().size());
        body.append("<h3>Vista previa</h3>\n");
        body.append(HtmlBuilder.table(
            new SqlResult(export.columns(), export.rows().subList(0, preview))
        ));
        return new CommandDispatcher.CommandResult(body.toString(), List.of(attachment));
    }

    // ------------------------------------------------------------------
    // Consultas compartidas por HTML y CSV
    // ------------------------------------------------------------------

    private static SqlResult incomeRows(DataBase db, Range range, int limit)
        throws SQLException {
        return db.query(
            "SELECT to_char(paid_at,'YYYY-MM-DD') AS dia, " +
            "COALESCE(type,'otro') AS tipo, COUNT(*) AS pagos, " +
            "to_char(COALESCE(SUM(amount),0),'FM9999999990.00') AS total " +
            "FROM payments WHERE status='pagado' " +
            "AND paid_at >= ? AND paid_at < ? " +
            "GROUP BY 1,2 ORDER BY 1,2 LIMIT ?",
            range.fromSql(), range.toExclusive(), limit
        );
    }

    private static SqlResult patientRows(DataBase db, Range range, int limit)
        throws SQLException {
        return db.query(
            "SELECT fecha, nuevos, SUM(nuevos) OVER (ORDER BY fecha) AS acumulados " +
            "FROM (SELECT to_char(created_at,'YYYY-MM-DD') AS fecha, COUNT(*) AS nuevos " +
            "FROM patients WHERE created_at >= ? AND created_at < ? " +
            "GROUP BY 1) d ORDER BY fecha LIMIT ?",
            range.fromSql(), range.toExclusive(), limit
        );
    }

    private static SqlResult treatmentRows(DataBase db, Range range, int limit)
        throws SQLException {
        return db.query(
            "SELECT tp.status AS estado, COALESCE(u.name,'sin doctor') AS doctor, " +
            "COUNT(*) AS planes, " +
            "to_char(COALESCE(SUM(tp.total),0),'FM9999999990.00') AS total " +
            "FROM treatment_plans tp " +
            "LEFT JOIN doctors d ON d.id = tp.doctor_id " +
            "LEFT JOIN users u ON u.id = d.user_id " +
            "WHERE tp.created_at >= ? AND tp.created_at < ? " +
            "GROUP BY 1,2 ORDER BY 1,2 LIMIT ?",
            range.fromSql(), range.toExclusive(), limit
        );
    }

    private static SqlResult stockRows(DataBase db, int limit) throws SQLException {
        return db.query(
            "SELECT p.sku AS sku, p.name AS producto, p.stock::text AS stock, " +
            "p.min_stock::text AS minimo, " +
            "CASE WHEN p.stock <= p.min_stock THEN 'BAJO' ELSE 'NORMAL' END AS estado, " +
            "COUNT(b.id) AS lotes, " +
            "COALESCE(to_char(MIN(b.expiry_date),'YYYY-MM-DD'),'') AS proximo_vencimiento, " +
            "COUNT(b.id) FILTER (WHERE b.expiry_date <= CURRENT_DATE + INTERVAL '30 days') " +
            "AS por_vencer " +
            "FROM products p LEFT JOIN batches b ON b.product_id = p.id " +
            "WHERE p.active = true " +
            "GROUP BY p.id, p.sku, p.name, p.stock, p.min_stock " +
            "ORDER BY estado DESC, p.name LIMIT ?",
            limit
        );
    }

    // ------------------------------------------------------------------
    // Utilidades
    // ------------------------------------------------------------------

    private static String limitedTable(SqlResult result, String report) {
        if (result.rows().size() > maxRows) {
            return HtmlBuilder.info(
                "El reporte de " + report + " supera el máximo de " + maxRows +
                " filas por correo. Acota el rango o usa " +
                "EXPREP[\"" + report + "\",\"desde\",\"hasta\"] para descargar el CSV."
            );
        }
        return HtmlBuilder.table(result);
    }

    private static Range requireRange(ParsedCommand command, int expected) {
        return requireRange(command, expected, 0);
    }

    private static Range requireRange(ParsedCommand command, int expected, int offset) {
        if (command.paramCount() != expected) {
            throw new IllegalArgumentException(
                command.name() + " requiere " + expected + " parámetros"
            );
        }
        LocalDate from = date(command.params().get(offset), "La fecha desde");
        LocalDate to = date(command.params().get(offset + 1), "La fecha hasta");
        if (from.isAfter(to)) {
            throw new IllegalArgumentException(
                "La fecha desde no puede ser posterior a la fecha hasta"
            );
        }
        if (ChronoUnit.DAYS.between(from, to) > 365) {
            throw new IllegalArgumentException("El rango máximo es de 366 días");
        }
        return new Range(from, to);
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

    private static String cell(SqlResult result, int row, int column) {
        if (result == null || row < 0 || row >= result.rows().size() ||
            column < 0 || column >= result.columns().size()) {
            return "";
        }
        return result.rows().get(row).get(column);
    }

    private static BigDecimal sumColumn(SqlResult result, int column) {
        BigDecimal sum = BigDecimal.ZERO;
        for (List<String> row : result.rows()) {
            if (column >= row.size()) continue;
            try {
                sum = sum.add(new BigDecimal(row.get(column).trim()));
            } catch (NumberFormatException ignored) {
                // Un valor inesperado no debe romper el reporte.
            }
        }
        return sum;
    }

    private static String money(BigDecimal amount) {
        return amount == null ? "0.00" : amount.toPlainString();
    }

    /** Rango inclusivo de fechas, con conversión a SQL y límites de consulta. */
    private record Range(LocalDate from, LocalDate to) {

        Date fromSql() {
            return Date.valueOf(from);
        }

        Date toExclusive() {
            return Date.valueOf(to.plusDays(1));
        }

        String label() {
            return from + " a " + to;
        }
    }
}
