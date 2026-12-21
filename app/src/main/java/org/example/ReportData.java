package org.example;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * Consultas agregadas compartidas por CU7 (indicadores) y CU8 (reportes).
 * Solo lectura y siempre con parámetros ligados.
 */
final class ReportData {

    private ReportData() {}

    /** Rango inclusivo de fechas con conversión a SQL. */
    record Range(LocalDate from, LocalDate to) {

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

    /** Rango de un solo día, útil para filtros de fecha sin rango explícito. */
    static Range rangeFromDate(LocalDate day) {
        return new Range(day, day);
    }

    /** Valida cantidad de parámetros, fechas ISO y el máximo de 366 días. */
    static Range range(ParsedCommand command, int expected, int offset) {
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

    static LocalDate date(String value, String label) {
        try {
            return LocalDate.parse(value == null ? "" : value.trim());
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException(
                label + " inválida (usa YYYY-MM-DD): " + value
            );
        }
    }

    static SqlResult incomeRows(DataBase db, Range range, int limit)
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

    static SqlResult patientRows(DataBase db, Range range, int limit)
        throws SQLException {
        return db.query(
            "SELECT fecha, nuevos, SUM(nuevos) OVER (ORDER BY fecha) AS acumulados " +
            "FROM (SELECT to_char(created_at,'YYYY-MM-DD') AS fecha, COUNT(*) AS nuevos " +
            "FROM patients WHERE created_at >= ? AND created_at < ? " +
            "GROUP BY 1) d ORDER BY fecha LIMIT ?",
            range.fromSql(), range.toExclusive(), limit
        );
    }

    static SqlResult treatmentRows(DataBase db, Range range, int limit)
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

    static SqlResult stockRows(DataBase db, int limit) throws SQLException {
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

    static SqlResult attendanceRows(DataBase db) throws SQLException {
        return db.query(
            "SELECT status AS estado, COUNT(*) AS citas, " +
            "to_char(ROUND(100.0 * COUNT(*) / NULLIF(SUM(COUNT(*)) OVER (),0),1), " +
            "'FM9990.0') AS porcentaje " +
            "FROM appointments GROUP BY status ORDER BY status"
        );
    }

    /**
     * Ocupación por doctor dentro del rango. Cada cita no cancelada ocupa una
     * franja teórica de los horarios activos de ese doctor en esos días.
     */
    static SqlResult doctorOccupancyRows(DataBase db, Range range, int limit)
        throws SQLException {
        return db.query(
            "SELECT u.name AS doctor, COUNT(a.id) AS citas, " +
            "COALESCE(SUM(cupos.total),0) AS franjas, " +
            "GREATEST(COALESCE(SUM(cupos.total),0) - COUNT(a.id),0) AS libres, " +
            "CASE WHEN COALESCE(SUM(cupos.total),0) = 0 THEN '' " +
            "ELSE to_char(ROUND(100.0 * COUNT(a.id) / SUM(cupos.total),1),'FM9990.0') " +
            "END AS porcentaje " +
            "FROM doctors d JOIN users u ON u.id = d.user_id " +
            "LEFT JOIN appointments a ON a.doctor_id = d.id " +
            "AND a.scheduled_at >= ? AND a.scheduled_at < ? " +
            "AND a.status <> 'cancelada' " +
            "LEFT JOIN LATERAL (" +
            "SELECT SUM(FLOOR(EXTRACT(EPOCH FROM (s.end_time - s.start_time))/60 " +
            "/ NULLIF(s.slot_minutes,0))::int) AS total " +
            "FROM generate_series(?::date, (?::date - 1), interval '1 day') AS g(day) " +
            "JOIN doctor_schedules s ON s.doctor_id = d.id AND s.active " +
            "AND s.weekday = EXTRACT(ISODOW FROM g.day)::int" +
            ") cupos ON TRUE " +
            "GROUP BY d.id, u.name ORDER BY u.name LIMIT ?",
            range.fromSql(), range.toExclusive(),
            range.fromSql(), range.toExclusive(), limit
        );
    }

    /** Escalares usados por REPGEN y por los indicadores de CU7. */
    static SqlResult summary(DataBase db, Range range) throws SQLException {
        return db.query(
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
    }

    static String cell(SqlResult result, int row, int column) {
        if (result == null || row < 0 || row >= result.rows().size() ||
            column < 0 || column >= result.columns().size()) {
            return "";
        }
        return result.rows().get(row).get(column);
    }

    static BigDecimal sumColumn(SqlResult result, int column) {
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

    /** Patrón ILIKE con comodines del usuario escapados (ESCAPE '\'). */
    static String likePattern(String text) {
        String safe = text == null ? "" : text;
        return "%" + safe.replace("\\", "\\\\").replace("%", "\\%")
            .replace("_", "\\_") + "%";
    }

    /** Recorta un resultado consultado con LIMIT maxRows+1 a maxRows filas. */
    static SqlResult limit(SqlResult result, int maxRows) {
        if (result == null || result.rows().size() <= maxRows) return result;
        return new SqlResult(result.columns(), result.rows().subList(0, maxRows));
    }
}
