package org.example;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * CU6 (fase de solo lectura): ventas de farmacia, pagos QR, comprobantes y
 * planes de pago.
 *
 * <p>Comandos registrados:</p>
 * <ul>
 *   <li>{@code LISVENTA}, {@code VERVENTA}</li>
 *   <li>{@code LISPG}, {@code VERPG}</li>
 *   <li>{@code LISCMP}, {@code VERCOMP}</li>
 *   <li>{@code LISPLANP}, {@code VERPLANP}</li>
 * </ul>
 *
 * <p>Este handler solo llama a {@link DataBase#query}: no confirma pagos, no
 * genera comprobantes, no abre transacciones y todos los valores van ligados.
 * Tampoco expone campos sensibles: {@code payment_methods.token},
 * {@code payments.qr_payload}, {@code payments.gateway_response},
 * {@code receipts.qr_data} ni {@code gateway_transactions.request/response}.</p>
 *
 * <p>El trigger {@code trg_payments_apply} actualiza cuotas y planes cuando un
 * pago pasa a {@code pagado}; por eso esta fase nunca inserta ni modifica
 * {@code payments}.</p>
 */
public final class Cu6Commands {

    private static final Set<String> PAYMENT_STATUSES = Set.of(
        "pendiente", "pagado", "anulado"
    );
    private static int maxRows = 500;

    private Cu6Commands() {}

    /** Registra CU6 con el límite por defecto de 500 filas. */
    public static void register(CommandDispatcher dispatcher) {
        register(dispatcher, 500);
    }

    /** Registra CU6 con el límite de filas leído de configuración. */
    public static void register(CommandDispatcher dispatcher, int maxRows) {
        Cu6Commands.maxRows = Math.max(1, maxRows);
        dispatcher
            .register("LISVENTA", "Ventas de farmacia",
                "LISVENTA[\"*\" | \"desde\",\"hasta\"]",
                "Lista ventas de farmacia en un rango de fechas (máximo 366 días).",
                Cu6Commands::listSales)
            .register("VERVENTA", "Ventas de farmacia", "VERVENTA[\"id\"]",
                "Detalle de una venta con sus productos, lotes y subtotales.",
                Cu6Commands::viewSale)
            .register("LISPG", "Pagos QR",
                "LISPG[\"*\" | \"desde\",\"hasta\" | \"status\",\"pendiente\"]",
                "Lista pagos por rango de fechas o por estado.",
                Cu6Commands::listPayments)
            .register("VERPG", "Pagos QR", "VERPG[\"id\"]",
                "Detalle de un pago y sus transacciones de pasarela, sin datos sensibles.",
                Cu6Commands::viewPayment)
            .register("LISCMP", "Comprobantes",
                "LISCMP[\"*\" | \"desde\",\"hasta\"]",
                "Lista comprobantes emitidos en un rango de fechas.",
                Cu6Commands::listReceipts)
            .register("VERCOMP", "Comprobantes", "VERCOMP[\"id\"]",
                "Detalle de un comprobante con su pago o venta asociada.",
                Cu6Commands::viewReceipt)
            .register("LISPLANP", "Planes de pago", "LISPLANP[\"patient_id\"]",
                "Lista los planes de pago de un paciente con su avance.",
                Cu6Commands::listPaymentPlans)
            .register("VERPLANP", "Planes de pago", "VERPLANP[\"id\"]",
                "Detalle de un plan de pago con sus cuotas y total pagado.",
                Cu6Commands::viewPaymentPlan);
    }

    // ------------------------------------------------------------------
    // Ventas de farmacia
    // ------------------------------------------------------------------

    private static String listSales(ParsedCommand command, DataBase db)
        throws SQLException {
        String where = "";
        String label = "Ventas de farmacia";
        List<Object> params = new ArrayList<>();
        if (command.paramCount() == 1
            && "*".equals(command.params().get(0).trim())) {
            // Sin filtro.
        } else if (command.paramCount() == 0) {
            // Sin filtro.
        } else if (command.paramCount() == 2) {
            ReportData.Range range = ReportData.range(command, 2, 0);
            where = " WHERE ps.sold_at >= ? AND ps.sold_at < ?";
            params.add(range.fromSql());
            params.add(range.toExclusive());
            label = "Ventas del " + range.label();
        } else {
            throw new IllegalArgumentException(
                "Uso: LISVENTA[\"*\" | \"desde\",\"hasta\"]"
            );
        }
        params.add(maxRows + 1);
        SqlResult rows = db.query(
            SALE_SELECT + where + " ORDER BY ps.sold_at DESC, ps.id DESC LIMIT ?",
            params.toArray()
        );
        return HtmlBuilder.info(label) + limitedTable(rows, "ventas");
    }

    private static String viewSale(ParsedCommand command, DataBase db)
        throws SQLException {
        requireParams(command, 1, 1, "VERVENTA[\"id\"]");
        long id = positiveId(param(command, 0), "El id de la venta");
        SqlResult row = db.query(SALE_SELECT + " WHERE ps.id = ?", id);
        if (row.isEmpty()) {
            return HtmlBuilder.info("No existe la venta " + id);
        }
        SqlResult allItems = db.query(
            SALE_ITEM_SELECT + " WHERE si.pharmacy_sale_id = ? "
            + "ORDER BY si.id LIMIT ?", id, maxRows + 1
        );
        SqlResult items = ReportData.limit(allItems, maxRows);
        BigDecimal calculated = ReportData.sumColumn(items, 6);
        return HtmlBuilder.detailTable(
            "Venta " + cell(row, 0, 1) + " — " + cell(row, 0, 2),
            List.of("ID", "Número", "Paciente", "Nombre paciente", "Subtotal",
                    "Descuento", "Total", "Estado", "Fecha", "Vendido por"),
            List.of(cell(row, 0, 0), cell(row, 0, 1), cell(row, 0, 2),
                    cell(row, 0, 3), cell(row, 0, 4), cell(row, 0, 5),
                    cell(row, 0, 6), cell(row, 0, 7), cell(row, 0, 8),
                    cell(row, 0, 9))
        ) + HtmlBuilder.info("Ítems: " + items.rows().size()
            + " | subtotal calculado: " + String.format(Locale.ROOT, "%.2f", calculated)
            + " | subtotal registrado: " + cell(row, 0, 4))
            + "<h3>Productos de la venta</h3>\n"
            + Tables.limited(allItems, maxRows, "productos");
    }

    private static final String SALE_SELECT =
        "SELECT ps.id::text AS id, ps.sale_number AS numero, "
        + "COALESCE(p.code,'') AS paciente, "
        + "COALESCE(p.first_name || ' ' || p.last_name,'') AS nombre_paciente, "
        + "to_char(ps.subtotal,'FM9999999990.00') AS subtotal, "
        + "to_char(ps.discount,'FM9999999990.00') AS descuento, "
        + "to_char(ps.total,'FM9999999990.00') AS total, "
        + "ps.status AS estado, "
        + "to_char(ps.sold_at,'YYYY-MM-DD HH24:MI') AS fecha, "
        + "COALESCE(u.name,'') AS vendido_por FROM pharmacy_sales ps "
        + "LEFT JOIN patients p ON p.id = ps.patient_id "
        + "LEFT JOIN users u ON u.id = ps.sold_by";

    private static final String SALE_ITEM_SELECT =
        "SELECT si.id::text AS id, COALESCE(pr.sku,'') AS sku, "
        + "COALESCE(pr.name,'') AS producto, COALESCE(b.lot_number,'') AS lote, "
        + "si.quantity::text AS cantidad, "
        + "to_char(si.unit_price,'FM9999999990.00') AS precio_unitario, "
        + "to_char(si.subtotal,'FM9999999990.00') AS subtotal "
        + "FROM pharmacy_sale_items si "
        + "JOIN products pr ON pr.id = si.product_id "
        + "LEFT JOIN batches b ON b.id = si.batch_id";

    // ------------------------------------------------------------------
    // Pagos
    // ------------------------------------------------------------------

    private static String listPayments(ParsedCommand command, DataBase db)
        throws SQLException {
        String where = "";
        String label = "Pagos registrados";
        List<Object> params = new ArrayList<>();
        if (command.paramCount() == 1
            && "*".equals(command.params().get(0).trim())) {
            // Sin filtro.
        } else if (command.paramCount() == 0) {
            // Sin filtro.
        } else if (command.paramCount() == 2
            && "status".equals(command.params().get(0).trim().toLowerCase(Locale.ROOT))) {
            String status = paymentStatus(command.params().get(1));
            where = " WHERE pg.status = ?";
            params.add(status);
            label = "Pagos en estado " + status;
        } else if (command.paramCount() == 2) {
            ReportData.Range range = ReportData.range(command, 2, 0);
            where = " WHERE pg.created_at >= ? AND pg.created_at < ?";
            params.add(range.fromSql());
            params.add(range.toExclusive());
            label = "Pagos del " + range.label();
        } else {
            throw new IllegalArgumentException(
                "Uso: LISPG[\"*\" | \"desde\",\"hasta\" | \"status\",\"pendiente\"]"
            );
        }
        params.add(maxRows + 1);
        SqlResult rows = db.query(
            PAYMENT_SELECT + where + " ORDER BY pg.id DESC LIMIT ?", params.toArray()
        );
        return HtmlBuilder.info(label) + limitedTable(rows, "pagos");
    }

    private static String viewPayment(ParsedCommand command, DataBase db)
        throws SQLException {
        requireParams(command, 1, 1, "VERPG[\"id\"]");
        long id = positiveId(param(command, 0), "El id del pago");
        SqlResult row = db.query(PAYMENT_SELECT + " WHERE pg.id = ?", id);
        if (row.isEmpty()) {
            return HtmlBuilder.info("No existe el pago " + id);
        }
        SqlResult transactions = db.query(
            "SELECT gt.id::text AS id, gt.gateway, "
            + "gt.transaction_id AS transaccion, gt.status AS estado, "
            + "to_char(gt.amount,'FM9999999990.00') AS monto, "
            + "to_char(gt.created_at,'YYYY-MM-DD HH24:MI') AS fecha "
            + "FROM gateway_transactions gt WHERE gt.payment_id = ? "
            + "ORDER BY gt.id LIMIT ?", id, maxRows + 1
        );
        return HtmlBuilder.detailTable(
            "Pago " + cell(row, 0, 1) + " — " + cell(row, 0, 10),
            List.of("ID", "Referencia", "Paciente", "Nombre paciente", "Tipo",
                    "Método", "Origen", "Id origen", "Monto", "Moneda", "Estado",
                    "Pasarela", "Ref. pasarela", "Pagado el"),
            List.of(cell(row, 0, 0), cell(row, 0, 1), cell(row, 0, 2),
                    cell(row, 0, 3), cell(row, 0, 4), cell(row, 0, 5),
                    cell(row, 0, 6), cell(row, 0, 7), cell(row, 0, 8),
                    cell(row, 0, 9), cell(row, 0, 10), cell(row, 0, 11),
                    cell(row, 0, 12), cell(row, 0, 13))
        ) + "<h3>Transacciones de pasarela</h3>\n"
            + limitedTable(transactions, "transacciones");
    }

    /** Consulta de pagos: nunca selecciona {@code qr_payload} ni respuestas. */
    private static final String PAYMENT_SELECT =
        "SELECT pg.id::text AS id, COALESCE(pg.reference,'') AS referencia, "
        + "COALESCE(p.code,'') AS paciente, "
        + "COALESCE(p.first_name || ' ' || p.last_name,'') AS nombre_paciente, "
        + "pg.type AS tipo, COALESCE(pm.provider, pm.type, '') AS metodo, "
        + "pg.payable_type AS origen, pg.payable_id::text AS id_origen, "
        + "to_char(pg.amount,'FM9999999990.00') AS monto, "
        + "pg.currency AS moneda, pg.status AS estado, "
        + "COALESCE(pg.gateway,'') AS pasarela, "
        + "COALESCE(pg.gateway_reference,'') AS ref_pasarela, "
        + "COALESCE(to_char(pg.paid_at,'YYYY-MM-DD HH24:MI'),'') AS pagado_el "
        + "FROM payments pg "
        + "LEFT JOIN patients p ON p.id = pg.patient_id "
        + "LEFT JOIN payment_methods pm ON pm.id = pg.payment_method_id";

    // ------------------------------------------------------------------
    // Comprobantes
    // ------------------------------------------------------------------

    private static String listReceipts(ParsedCommand command, DataBase db)
        throws SQLException {
        String where = "";
        String label = "Comprobantes emitidos";
        List<Object> params = new ArrayList<>();
        if (command.paramCount() == 1
            && "*".equals(command.params().get(0).trim())) {
            // Sin filtro.
        } else if (command.paramCount() == 0) {
            // Sin filtro.
        } else if (command.paramCount() == 2) {
            ReportData.Range range = ReportData.range(command, 2, 0);
            where = " WHERE rc.issued_at >= ? AND rc.issued_at < ?";
            params.add(range.fromSql());
            params.add(range.toExclusive());
            label = "Comprobantes del " + range.label();
        } else {
            throw new IllegalArgumentException(
                "Uso: LISCMP[\"*\" | \"desde\",\"hasta\"]"
            );
        }
        params.add(maxRows + 1);
        SqlResult rows = db.query(
            RECEIPT_SELECT + where + " ORDER BY rc.issued_at DESC, rc.id DESC LIMIT ?",
            params.toArray()
        );
        return HtmlBuilder.info(label) + limitedTable(rows, "comprobantes");
    }

    private static String viewReceipt(ParsedCommand command, DataBase db)
        throws SQLException {
        requireParams(command, 1, 1, "VERCOMP[\"id\"]");
        long id = positiveId(param(command, 0), "El id del comprobante");
        SqlResult row = db.query(RECEIPT_SELECT + " WHERE rc.id = ?", id);
        if (row.isEmpty()) {
            return HtmlBuilder.info("No existe el comprobante " + id);
        }
        return HtmlBuilder.detailTable(
            "Comprobante " + cell(row, 0, 1),
            List.of("ID", "Número", "Tipo", "Cliente", "NIT", "Monto",
                    "Emitido el", "Estado", "Pago", "Venta"),
            List.of(cell(row, 0, 0), cell(row, 0, 1), cell(row, 0, 2),
                    cell(row, 0, 3), cell(row, 0, 4), cell(row, 0, 5),
                    cell(row, 0, 6), cell(row, 0, 7), cell(row, 0, 8),
                    cell(row, 0, 9))
        );
    }

    /** Consulta de comprobantes: nunca selecciona {@code qr_data}. */
    private static final String RECEIPT_SELECT =
        "SELECT rc.id::text AS id, rc.number AS numero, "
        + "rc.document_type AS tipo, rc.customer_name AS cliente, "
        + "COALESCE(rc.customer_tax_id,'') AS nit, "
        + "to_char(rc.amount,'FM9999999990.00') AS monto, "
        + "to_char(rc.issued_at,'YYYY-MM-DD HH24:MI') AS emitido_el, "
        + "rc.status AS estado, COALESCE(pg.reference,'') AS pago, "
        + "COALESCE(ps.sale_number,'') AS venta FROM receipts rc "
        + "LEFT JOIN payments pg ON pg.id = rc.payment_id "
        + "LEFT JOIN pharmacy_sales ps ON ps.id = rc.pharmacy_sale_id";

    // ------------------------------------------------------------------
    // Planes de pago
    // ------------------------------------------------------------------

    private static String listPaymentPlans(ParsedCommand command, DataBase db)
        throws SQLException {
        requireParams(command, 1, 1, "LISPLANP[\"patient_id\"]");
        long patientId = positiveId(param(command, 0), "El patient_id");
        SqlResult patient = db.query(
            "SELECT code FROM patients WHERE id = ?", patientId
        );
        if (patient.isEmpty()) {
            return HtmlBuilder.info("No existe el paciente " + patientId);
        }
        SqlResult rows = db.query(
            PLAN_SELECT + " WHERE pp.patient_id = ? ORDER BY pp.id LIMIT ?",
            patientId, maxRows + 1
        );
        return HtmlBuilder.info("Planes de pago de " + cell(patient, 0, 0))
            + limitedTable(rows, "planes de pago");
    }

    private static String viewPaymentPlan(ParsedCommand command, DataBase db)
        throws SQLException {
        requireParams(command, 1, 1, "VERPLANP[\"id\"]");
        long id = positiveId(param(command, 0), "El id del plan de pago");
        SqlResult row = db.query(PLAN_SELECT + " WHERE pp.id = ?", id);
        if (row.isEmpty()) {
            return HtmlBuilder.info("No existe el plan de pago " + id);
        }
        SqlResult allInstallments = db.query(
            "SELECT i.id::text AS id, i.number::text AS numero, "
            + "to_char(i.due_date,'YYYY-MM-DD') AS vencimiento, "
            + "to_char(i.amount,'FM9999999990.00') AS monto, "
            + "to_char(i.paid_amount,'FM9999999990.00') AS pagado, "
            + "i.status AS estado, "
            + "COALESCE(to_char(i.paid_at,'YYYY-MM-DD HH24:MI'),'') AS pagado_el "
            + "FROM payment_plan_installments i WHERE i.payment_plan_id = ? "
            + "ORDER BY i.number, i.id LIMIT ?", id, maxRows + 1
        );
        SqlResult installments = ReportData.limit(allInstallments, maxRows);
        BigDecimal paid = ReportData.sumColumn(installments, 4);
        return HtmlBuilder.detailTable(
            "Plan de pago " + cell(row, 0, 0) + " — " + cell(row, 0, 3),
            List.of("ID", "Paciente", "Nombre paciente", "Concepto", "Total",
                    "Cuotas", "Frecuencia", "Inicio", "Estado", "Pagado",
                    "Plan tratamiento"),
            List.of(cell(row, 0, 0), cell(row, 0, 1), cell(row, 0, 2),
                    cell(row, 0, 3), cell(row, 0, 4), cell(row, 0, 5),
                    cell(row, 0, 6), cell(row, 0, 7), cell(row, 0, 8),
                    cell(row, 0, 9), cell(row, 0, 10))
        ) + HtmlBuilder.info("Cuotas: " + installments.rows().size()
            + " | pagado calculado: " + String.format(Locale.ROOT, "%.2f", paid)
            + " | pagado registrado: " + cell(row, 0, 9))
            + "<h3>Cuotas del plan</h3>\n"
            + Tables.limited(allInstallments, maxRows, "cuotas");
    }

    private static final String PLAN_SELECT =
        "SELECT pp.id::text AS id, COALESCE(p.code,'') AS paciente, "
        + "COALESCE(p.first_name || ' ' || p.last_name,'') AS nombre_paciente, "
        + "pp.concept AS concepto, "
        + "to_char(pp.total,'FM9999999990.00') AS total, "
        + "pp.installments_count::text AS cuotas, pp.frequency AS frecuencia, "
        + "to_char(pp.start_date,'YYYY-MM-DD') AS inicio, "
        + "pp.status AS estado, "
        + "to_char(pp.paid_amount,'FM9999999990.00') AS pagado, "
        + "COALESCE(tp.code,'') AS plan_tratamiento FROM payment_plans pp "
        + "LEFT JOIN patients p ON p.id = pp.patient_id "
        + "LEFT JOIN treatment_plans tp ON tp.id = pp.treatment_plan_id";

    // ------------------------------------------------------------------
    // Utilidades
    // ------------------------------------------------------------------

    private static String paymentStatus(String value) {
        String status = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
        if (!PAYMENT_STATUSES.contains(status)) {
            throw new IllegalArgumentException(
                "Estado de pago inválido: " + value + ". Valores: "
                + String.join(", ", PAYMENT_STATUSES)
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
