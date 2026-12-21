package org.example;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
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
            .register("REPING", "Reportes", "REPING[\"desde\",\"hasta\"]",
                "Ingresos confirmados por día y tipo (YYYY-MM-DD).",
                Cu8Commands::incomeReport)
            .register("REPPAC", "Reportes", "REPPAC[\"desde\",\"hasta\"]",
                "Pacientes nuevos por día, activos y total histórico.",
                Cu8Commands::patientReport)
            .register("REPTRA", "Reportes", "REPTRA[\"desde\",\"hasta\"]",
                "Planes de tratamiento por estado y doctor.",
                Cu8Commands::treatmentReport)
            .register("REPSTOCK", "Reportes", "REPSTOCK[\"*\"]",
                "Stock frente al mínimo, lotes y vencimientos a 30 días.",
                Cu8Commands::stockReport)
            .register("REPGEN", "Reportes", "REPGEN[\"desde\",\"hasta\"]",
                "Resumen ejecutivo: citas, ingresos, caja, planes e inventario.",
                Cu8Commands::executiveReport);
        dispatcher.registerWithAttachment(
            "EXPREP", "Exportación",
            "EXPREP[\"ingresos|pacientes|tratamientos|stock\",\"desde\",\"hasta\"]",
            "Adjunta el reporte elegido como CSV UTF-8 con separador ';'.",
            Cu8Commands::exportReport
        );
    }

    // ------------------------------------------------------------------
    // Reportes HTML
    // ------------------------------------------------------------------

    private static String incomeReport(ParsedCommand command, DataBase db)
        throws SQLException {
        ReportData.Range range = ReportData.range(command, 2, 0);
        SqlResult rows = ReportData.incomeRows(db, range, maxRows + 1);
        BigDecimal total = ReportData.sumColumn(rows, 3);
        return HtmlBuilder.info(
            "Ingresos confirmados entre " + range.label() + ". Total: " + money(total)
        ) + limitedTable(rows, "ingresos");
    }

    private static String patientReport(ParsedCommand command, DataBase db)
        throws SQLException {
        ReportData.Range range = ReportData.range(command, 2, 0);
        SqlResult summary = db.query(
            "SELECT COUNT(*) FILTER (WHERE created_at >= ? AND created_at < ?) AS nuevos, " +
            "COUNT(*) FILTER (WHERE active) AS activos, COUNT(*) AS total " +
            "FROM patients",
            range.fromSql(), range.toExclusive()
        );
        SqlResult rows = ReportData.patientRows(db, range, maxRows + 1);
        return HtmlBuilder.detailTable(
            "Pacientes",
            List.of("Nuevos en el rango", "Activos actuales", "Total histórico"),
            List.of(ReportData.cell(summary, 0, 0), ReportData.cell(summary, 0, 1), ReportData.cell(summary, 0, 2))
        ) + limitedTable(rows, "pacientes");
    }

    private static String treatmentReport(ParsedCommand command, DataBase db)
        throws SQLException {
        ReportData.Range range = ReportData.range(command, 2, 0);
        SqlResult rows = ReportData.treatmentRows(db, range, maxRows + 1);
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
        SqlResult rows = ReportData.stockRows(db, maxRows + 1);
        return HtmlBuilder.info(
            "Existencias al " + LocalDate.now(REPORT_ZONE) +
            " | vencimientos considerados a 30 días."
        ) + limitedTable(rows, "stock");
    }

    private static String executiveReport(ParsedCommand command, DataBase db)
        throws SQLException {
        ReportData.Range range = ReportData.range(command, 2, 0);
        SqlResult summary = ReportData.summary(db, range);
        SqlResult attendance = ReportData.attendanceRows(db);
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
                ReportData.cell(summary, 0, 0), ReportData.cell(summary, 0, 1), ReportData.cell(summary, 0, 2),
                ReportData.cell(summary, 0, 3), ReportData.cell(summary, 0, 4), ReportData.cell(summary, 0, 5),
                ReportData.cell(summary, 0, 6), ReportData.cell(summary, 0, 7)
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
        ReportData.Range range = ReportData.range(command, 3, 1);
        SqlResult rows = switch (type) {
            case "ingresos" -> ReportData.incomeRows(db, range, reportMaxRows + 1);
            case "pacientes" -> ReportData.patientRows(db, range, reportMaxRows + 1);
            case "tratamientos" -> ReportData.treatmentRows(db, range, reportMaxRows + 1);
            case "stock" -> ReportData.stockRows(db, reportMaxRows + 1);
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

    private static String money(BigDecimal amount) {
        return amount == null ? "0.00" : amount.toPlainString();
    }
}
