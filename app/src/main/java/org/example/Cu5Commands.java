package org.example;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * CU5 (fase de solo lectura): proveedores, catálogo, lotes, compras, stock y
 * alertas de inventario.
 *
 * <p>Comandos registrados:</p>
 * <ul>
 *   <li>{@code LISPROV}, {@code LISCAT}, {@code LISPRO}, {@code VERPRO}</li>
 *   <li>{@code LISLOT}, {@code VERLOT}, {@code LISCOM}, {@code VERCOM}</li>
 *   <li>{@code STOCK}, {@code ALERTAS}</li>
 * </ul>
 *
 * <p>{@code stock_movements} ya mantiene {@code products.stock} mediante el
 * trigger {@code trg_stock_movements_after_insert}. Este handler solo llama a
 * {@link DataBase#query}: no modifica existencias, no abre transacciones y
 * todos los valores van ligados. Los nombres de campo dinámicos salen de
 * listas blancas.</p>
 */
public final class Cu5Commands {

    private static final Set<String> PRODUCT_FILTERS = Set.of("tipo", "categoria");
    private static final Set<String> ALERT_TYPES = Set.of("stock", "vencimiento");
    private static int maxRows = 500;

    private Cu5Commands() {}

    /** Registra CU5 con el límite por defecto de 500 filas. */
    public static void register(CommandDispatcher dispatcher) {
        register(dispatcher, 500);
    }

    /** Registra CU5 con el límite de filas leído de configuración. */
    public static void register(CommandDispatcher dispatcher, int maxRows) {
        Cu5Commands.maxRows = Math.max(1, maxRows);
        dispatcher
            .register("LISPROV", "Proveedores y catálogo", "LISPROV[\"*\"]",
                "Lista proveedores con contacto, NIT y estado.",
                Cu5Commands::listSuppliers)
            .register("LISCAT", "Proveedores y catálogo", "LISCAT[\"*\"]",
                "Lista categorías de productos con su cantidad de productos.",
                Cu5Commands::listCategories)
            .register("LISPRO", "Proveedores y catálogo",
                "LISPRO[\"*\" | \"tipo\",\"categoría\"]",
                "Lista productos; el filtro por categoría es opcional.",
                Cu5Commands::listProducts)
            .register("VERPRO", "Proveedores y catálogo", "VERPRO[\"id\"]",
                "Detalle de un producto con sus lotes.",
                Cu5Commands::viewProduct)
            .register("LISLOT", "Lotes y compras", "LISLOT[\"product_id\"]",
                "Lotes de un producto con vencimiento, cantidad y costo.",
                Cu5Commands::listBatches)
            .register("VERLOT", "Lotes y compras", "VERLOT[\"id\"]",
                "Detalle de un lote.",
                Cu5Commands::viewBatch)
            .register("LISCOM", "Lotes y compras",
                "LISCOM[\"*\" | \"desde\",\"hasta\"]",
                "Lista compras en un rango de fechas (máximo 366 días).",
                Cu5Commands::listPurchases)
            .register("VERCOM", "Lotes y compras", "VERCOM[\"id\"]",
                "Detalle de una compra con sus ítems y subtotal calculado.",
                Cu5Commands::viewPurchase)
            .register("STOCK", "Stock y alertas",
                "STOCK[\"*\" | \"product_id\",\"id\"]",
                "Existencias, mínimos, estado y próximo vencimiento.",
                Cu5Commands::stock)
            .register("ALERTAS", "Stock y alertas",
                "ALERTAS[\"stock\" | \"vencimiento\",\"días\"]",
                "Productos bajo mínimo o lotes vencidos/próximos a vencer.",
                Cu5Commands::alerts);
    }

    // ------------------------------------------------------------------
    // Proveedores y catálogo
    // ------------------------------------------------------------------

    private static String listSuppliers(ParsedCommand command, DataBase db)
        throws SQLException {
        requireWildcardOrEmpty(command, "LISPROV[\"*\"]");
        SqlResult rows = db.query(
            SUPPLIER_SELECT + " ORDER BY s.id LIMIT ?", maxRows + 1
        );
        return HtmlBuilder.info("Proveedores") + limitedTable(rows, "proveedores");
    }

    private static String listCategories(ParsedCommand command, DataBase db)
        throws SQLException {
        requireWildcardOrEmpty(command, "LISCAT[\"*\"]");
        SqlResult rows = db.query(
            "SELECT pc.id::text AS id, pc.name AS categoria, " +
            "COALESCE(pc.description,'') AS descripcion, " +
            "(SELECT COUNT(*) FROM products p WHERE p.category_id = pc.id) " +
            "AS productos FROM product_categories pc ORDER BY pc.id LIMIT ?",
            maxRows + 1
        );
        return HtmlBuilder.info("Categorías de productos")
            + limitedTable(rows, "categorías");
    }

    private static String listProducts(ParsedCommand command, DataBase db)
        throws SQLException {
        String where = "";
        String label = "Productos del inventario";
        List<Object> params = new ArrayList<>();
        if (command.paramCount() == 1
            && "*".equals(command.params().get(0).trim())) {
            // Sin filtro.
        } else if (command.paramCount() == 2) {
            String field = command.params().get(0).trim().toLowerCase(Locale.ROOT);
            if (!PRODUCT_FILTERS.contains(field)) {
                throw new IllegalArgumentException(
                    "El filtro de LISPRO debe ser \"tipo\" o \"categoria\": "
                    + command.params().get(0)
                );
            }
            String category = required(command.params().get(1), "La categoría", 255);
            where = " WHERE lower(pc.name) = lower(?)";
            params.add(category);
            label = "Productos de la categoría " + category;
        } else if (command.paramCount() != 0) {
            throw new IllegalArgumentException("Uso: LISPRO[\"*\" | \"tipo\",\"categoría\"]");
        }
        params.add(maxRows + 1);
        SqlResult rows = db.query(
            PRODUCT_SELECT + where + " ORDER BY p.id LIMIT ?", params.toArray()
        );
        return HtmlBuilder.info(label) + limitedTable(rows, "productos");
    }

    private static String viewProduct(ParsedCommand command, DataBase db)
        throws SQLException {
        requireParams(command, 1, 1, "VERPRO[\"id\"]");
        long id = positiveId(param(command, 0), "El id del producto");
        SqlResult row = db.query(PRODUCT_SELECT + " WHERE p.id = ?", id);
        if (row.isEmpty()) {
            return HtmlBuilder.info("No existe el producto " + id);
        }
        SqlResult batches = db.query(
            BATCH_SELECT + " WHERE b.product_id = ? ORDER BY b.expiry_date, b.id LIMIT ?",
            id, maxRows + 1
        );
        return HtmlBuilder.detailTable(
            "Producto " + cell(row, 0, 1) + " — " + cell(row, 0, 2),
            List.of("ID", "SKU", "Nombre", "Categoría", "Unidad", "Mínimo",
                    "Stock", "Precio venta", "Activo", "Descripción"),
            List.of(cell(row, 0, 0), cell(row, 0, 1), cell(row, 0, 2),
                    cell(row, 0, 3), cell(row, 0, 4), cell(row, 0, 5),
                    cell(row, 0, 6), cell(row, 0, 7), cell(row, 0, 8),
                    cell(row, 0, 9))
        ) + "<h3>Lotes del producto</h3>\n" + limitedTable(batches, "lotes");
    }

    private static final String SUPPLIER_SELECT =
        "SELECT s.id::text AS id, s.name, COALESCE(s.tax_id,'') AS nit, " +
        "COALESCE(s.contact_name,'') AS contacto, COALESCE(s.phone,'') AS telefono, " +
        "COALESCE(s.email,'') AS email, COALESCE(s.address,'') AS direccion, " +
        "CASE WHEN s.active THEN 'Sí' ELSE 'No' END AS activo FROM suppliers s";

    private static final String PRODUCT_SELECT =
        "SELECT p.id::text AS id, p.sku, p.name, " +
        "COALESCE(pc.name,'Sin categoría') AS categoria, p.unit AS unidad, " +
        "p.min_stock::text AS minimo, p.stock::text AS stock, " +
        "to_char(p.sale_price,'FM9999999990.00') AS precio, " +
        "CASE WHEN p.active THEN 'Sí' ELSE 'No' END AS activo, " +
        "COALESCE(p.description,'') AS descripcion FROM products p " +
        "LEFT JOIN product_categories pc ON pc.id = p.category_id";

    // ------------------------------------------------------------------
    // Lotes y compras
    // ------------------------------------------------------------------

    private static String listBatches(ParsedCommand command, DataBase db)
        throws SQLException {
        requireParams(command, 1, 1, "LISLOT[\"product_id\"]");
        long productId = positiveId(param(command, 0), "El product_id");
        SqlResult product = db.query(
            "SELECT sku, name FROM products WHERE id = ?", productId
        );
        if (product.isEmpty()) {
            return HtmlBuilder.info("No existe el producto " + productId);
        }
        SqlResult rows = db.query(
            BATCH_SELECT + " WHERE b.product_id = ? " +
            "ORDER BY b.expiry_date, b.id LIMIT ?", productId, maxRows + 1
        );
        return HtmlBuilder.info("Lotes de " + cell(product, 0, 1)
            + " (" + cell(product, 0, 0) + ")")
            + limitedTable(rows, "lotes");
    }

    private static String viewBatch(ParsedCommand command, DataBase db)
        throws SQLException {
        requireParams(command, 1, 1, "VERLOT[\"id\"]");
        long id = positiveId(param(command, 0), "El id del lote");
        SqlResult row = db.query(BATCH_SELECT + " WHERE b.id = ?", id);
        if (row.isEmpty()) {
            return HtmlBuilder.info("No existe el lote " + id);
        }
        return HtmlBuilder.detailTable(
            "Lote " + cell(row, 0, 1) + " — " + cell(row, 0, 3),
            List.of("ID", "Lote", "SKU", "Producto", "Vencimiento", "Cantidad",
                    "Costo unitario", "Proveedor"),
            List.of(cell(row, 0, 0), cell(row, 0, 1), cell(row, 0, 2),
                    cell(row, 0, 3), cell(row, 0, 4), cell(row, 0, 5),
                    cell(row, 0, 6), cell(row, 0, 7))
        );
    }

    private static final String BATCH_SELECT =
        "SELECT b.id::text AS id, b.lot_number AS lote, COALESCE(p.sku,'') AS sku, " +
        "COALESCE(p.name,'') AS producto, " +
        "COALESCE(to_char(b.expiry_date,'YYYY-MM-DD'),'') AS vencimiento, " +
        "b.quantity::text AS cantidad, " +
        "to_char(b.unit_cost,'FM9999999990.00') AS costo, " +
        "COALESCE(s.name,'') AS proveedor FROM batches b " +
        "JOIN products p ON p.id = b.product_id " +
        "LEFT JOIN suppliers s ON s.id = b.supplier_id";

    private static String listPurchases(ParsedCommand command, DataBase db)
        throws SQLException {
        String where = "";
        String label = "Compras registradas";
        List<Object> params = new ArrayList<>();
        if (command.paramCount() == 1
            && "*".equals(command.params().get(0).trim())) {
            // Sin filtro.
        } else if (command.paramCount() == 0) {
            // Sin filtro.
        } else if (command.paramCount() == 2) {
            ReportData.Range range = ReportData.range(command, 2, 0);
            where = " WHERE c.purchased_at >= ? AND c.purchased_at < ?";
            params.add(range.fromSql());
            params.add(range.toExclusive());
            label = "Compras del " + range.label();
        } else {
            throw new IllegalArgumentException(
                "Uso: LISCOM[\"*\" | \"desde\",\"hasta\"]"
            );
        }
        params.add(maxRows + 1);
        SqlResult rows = db.query(
            PURCHASE_SELECT + where + " ORDER BY c.purchased_at DESC, c.id DESC LIMIT ?",
            params.toArray()
        );
        return HtmlBuilder.info(label) + limitedTable(rows, "compras");
    }

    private static String viewPurchase(ParsedCommand command, DataBase db)
        throws SQLException {
        requireParams(command, 1, 1, "VERCOM[\"id\"]");
        long id = positiveId(param(command, 0), "El id de la compra");
        SqlResult row = db.query(PURCHASE_SELECT + " WHERE c.id = ?", id);
        if (row.isEmpty()) {
            return HtmlBuilder.info("No existe la compra " + id);
        }
        SqlResult allItems = db.query(
            "SELECT pi.id::text AS id, COALESCE(pi.lot_number,'') AS lote, " +
            "COALESCE(p.sku,'') AS sku, COALESCE(p.name,'') AS producto, " +
            "pi.quantity::text AS cantidad, " +
            "to_char(pi.unit_cost,'FM9999999990.00') AS costo, " +
            "to_char(pi.subtotal,'FM9999999990.00') AS subtotal " +
            "FROM purchase_items pi JOIN products p ON p.id = pi.product_id " +
            "WHERE pi.purchase_id = ? ORDER BY pi.id LIMIT ?", id, maxRows + 1
        );
        SqlResult items = ReportData.limit(allItems, maxRows);
        BigDecimal calculated = ReportData.sumColumn(items, 6);
        return HtmlBuilder.detailTable(
            "Compra " + cell(row, 0, 1) + " — " + cell(row, 0, 3),
            List.of("ID", "Factura", "Fecha", "Proveedor", "Estado", "Subtotal",
                    "Impuesto", "Total", "Notas"),
            List.of(cell(row, 0, 0), cell(row, 0, 1), cell(row, 0, 2),
                    cell(row, 0, 3), cell(row, 0, 4), cell(row, 0, 5),
                    cell(row, 0, 6), cell(row, 0, 7), cell(row, 0, 8))
        ) + HtmlBuilder.info("Ítems: " + items.rows().size()
            + " | subtotal calculado: " + String.format(Locale.ROOT, "%.2f", calculated)
            + " | total registrado: " + cell(row, 0, 7))
            + "<h3>Ítems de la compra</h3>\n"
            + Tables.limited(allItems, maxRows, "ítems");
    }

    private static final String PURCHASE_SELECT =
        "SELECT c.id::text AS id, COALESCE(c.invoice_number,'') AS factura, " +
        "to_char(c.purchased_at,'YYYY-MM-DD') AS fecha, " +
        "COALESCE(s.name,'') AS proveedor, c.status AS estado, " +
        "to_char(c.subtotal,'FM9999999990.00') AS subtotal, " +
        "to_char(c.tax,'FM9999999990.00') AS impuesto, " +
        "to_char(c.total,'FM9999999990.00') AS total, " +
        "COALESCE(c.notes,'') AS notas FROM purchases c " +
        "LEFT JOIN suppliers s ON s.id = c.supplier_id";

    // ------------------------------------------------------------------
    // Stock y alertas
    // ------------------------------------------------------------------

    private static String stock(ParsedCommand command, DataBase db)
        throws SQLException {
        String where = "";
        String label = "Existencias de productos activos";
        List<Object> params = new ArrayList<>();
        if (command.paramCount() == 1
            && "*".equals(command.params().get(0).trim())) {
            // Sin filtro.
        } else if (command.paramCount() == 2) {
            String field = command.params().get(0).trim().toLowerCase(Locale.ROOT);
            if (!"product_id".equals(field)) {
                throw new IllegalArgumentException(
                    "El filtro de STOCK debe ser \"product_id\": "
                    + command.params().get(0)
                );
            }
            long productId = positiveId(command.params().get(1), "El product_id");
            where = " AND p.id = ?";
            params.add(productId);
            label = "Existencias del producto " + productId;
        } else if (command.paramCount() != 0) {
            throw new IllegalArgumentException("Uso: STOCK[\"*\" | \"product_id\",\"id\"]");
        }
        params.add(maxRows + 1);
        SqlResult rows = db.query(
            STOCK_SELECT + where + " ORDER BY estado DESC, p.name LIMIT ?",
            params.toArray()
        );
        return HtmlBuilder.info(label) + limitedTable(rows, "productos");
    }

    private static String alerts(ParsedCommand command, DataBase db)
        throws SQLException {
        requireParams(command, 1, 2,
            "ALERTAS[\"stock\" | \"vencimiento\",\"días\"]");
        String type = command.params().get(0).trim().toLowerCase(Locale.ROOT);
        if (!ALERT_TYPES.contains(type)) {
            throw new IllegalArgumentException(
                "Tipo de alerta inválido: " + command.params().get(0)
                + ". Valores: " + String.join(", ", ALERT_TYPES)
            );
        }
        if ("stock".equals(type)) {
            if (command.paramCount() != 1) {
                throw new IllegalArgumentException("Uso: ALERTAS[\"stock\"]");
            }
            SqlResult rows = db.query(
                STOCK_SELECT + " AND p.stock <= p.min_stock " +
                "ORDER BY p.stock, p.name LIMIT ?", maxRows + 1
            );
            return HtmlBuilder.info("Productos con stock en o por debajo del mínimo")
                + limitedTable(rows, "productos");
        }
        requireParams(command, 2, 2, "ALERTAS[\"vencimiento\",\"días\"]");
        int days = integer(command.params().get(1), "Los días", 1, 365);
        SqlResult rows = db.query(
            "SELECT b.id::text AS id, b.lot_number AS lote, COALESCE(p.sku,'') AS sku, " +
            "COALESCE(p.name,'') AS producto, " +
            "to_char(b.expiry_date,'YYYY-MM-DD') AS vencimiento, " +
            "b.quantity::text AS cantidad, " +
            "CASE WHEN b.expiry_date < CURRENT_DATE THEN 'VENCIDO' " +
            "ELSE (b.expiry_date - CURRENT_DATE)::text || ' días' END AS plazo " +
            "FROM batches b JOIN products p ON p.id = b.product_id " +
            "WHERE b.expiry_date <= CURRENT_DATE + (? * INTERVAL '1 day') " +
            "AND b.quantity > 0 ORDER BY b.expiry_date, b.id LIMIT ?",
            days, maxRows + 1
        );
        return HtmlBuilder.info("Lotes que vencen en los próximos " + days + " días")
            + limitedTable(rows, "lotes");
    }

    private static final String STOCK_SELECT =
        "SELECT p.id::text AS id, p.sku, p.name AS producto, p.unit AS unidad, " +
        "p.stock::text AS stock, p.min_stock::text AS minimo, " +
        "CASE WHEN p.stock <= p.min_stock THEN 'BAJO' ELSE 'NORMAL' END AS estado, " +
        "(SELECT COUNT(*) FROM batches b WHERE b.product_id = p.id) AS lotes, " +
        "COALESCE((SELECT to_char(MIN(b.expiry_date),'YYYY-MM-DD') " +
        "FROM batches b WHERE b.product_id = p.id),'') AS proximo_vencimiento, " +
        "to_char(p.sale_price,'FM9999999990.00') AS precio " +
        "FROM products p WHERE p.active = true";

    // ------------------------------------------------------------------
    // Utilidades
    // ------------------------------------------------------------------

    private static void requireWildcardOrEmpty(ParsedCommand command, String usage) {
        if (command.paramCount() > 1
            || (command.paramCount() == 1
                && !"*".equals(command.params().get(0).trim()))) {
            throw new IllegalArgumentException("Uso: " + usage);
        }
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
