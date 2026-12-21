package org.example;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Pruebas de la fase de solo lectura de CU5. */
class Cu5CommandsTest {

    private CommandDispatcher dispatcher;

    @BeforeEach
    void setUp() {
        dispatcher = new CommandDispatcher();
        Cu5Commands.register(dispatcher, 500);
    }

    @Test
    void validaParametrosYFiltros() {
        assertRechazado("LISPROV[\"x\"]", "Uso: LISPROV");
        assertRechazado("LISCAT[\"1\"]", "Uso: LISCAT");
        assertRechazado("LISPRO[\"doctor_id\",\"1\"]", "filtro de LISPRO");
        assertRechazado("VERPRO[\"abc\"]", "id del producto inválido");
        assertRechazado("LISLOT[\"1\",\"2\"]", "Uso: LISLOT");
        assertRechazado("VERLOT[\"0\"]", "id del lote inválido");
        assertRechazado("LISCOM[\"2026-13-01\",\"2026-13-02\"]", "inválida");
        assertRechazado("LISCOM[\"2026-11-20\"]", "Uso: LISCOM");
        assertRechazado("VERCOM[\"abc\"]", "id de la compra inválido");
        assertRechazado("STOCK[\"doctor_id\",\"1\"]", "filtro de STOCK");
        assertRechazado("ALERTAS[\"otro\"]", "Tipo de alerta inválido");
        assertRechazado("ALERTAS[\"vencimiento\",\"0\"]", "debe estar entre 1 y 365");
        assertRechazado("ALERTAS[\"stock\",\"30\"]", "Uso: ALERTAS");
    }

    @Test
    void listaProveedoresYCategorias() {
        FakeCu5Db db = new FakeCu5Db();

        String proveedores = dispatcher.dispatch("LISPROV[\"*\"]", db);
        assertFalse(proveedores.contains("Error de"), proveedores);
        assertTrue(proveedores.contains("Dental Supply Bolivia"), proveedores);

        String categorias = dispatcher.dispatch("LISCAT", db);
        assertFalse(categorias.contains("Error de"), categorias);
        assertTrue(categorias.contains("Medicamentos"), categorias);
        assertTrue(db.sql.get().contains("FROM product_categories pc"), db.sql.get());
    }

    @Test
    void listaProductosConCategoriaLigada() {
        FakeCu5Db db = new FakeCu5Db();

        String html = dispatcher.dispatch("LISPRO[\"tipo\",\"Medicamentos\"]", db);

        assertFalse(html.contains("Error de"), html);
        assertTrue(html.contains("Productos de la categoría Medicamentos"), html);
        assertTrue(db.sql.get().contains("lower(pc.name) = lower(?)"), db.sql.get());
        assertTrue(db.params.get().contains("Medicamentos"), "No ligó la categoría");
    }

    @Test
    void verProductoIncluyeSusLotes() {
        FakeCu5Db db = new FakeCu5Db();

        String html = dispatcher.dispatch("VERPRO[\"4\"]", db);

        assertFalse(html.contains("Error de"), html);
        assertTrue(html.contains("IBU-400"), html);
        assertTrue(html.contains("Lotes del producto"), html);
        assertTrue(html.contains("LOT-IBU-001"), html);
    }

    @Test
    void listaYVeLotes() {
        FakeCu5Db db = new FakeCu5Db();

        String listado = dispatcher.dispatch("LISLOT[\"4\"]", db);
        assertFalse(listado.contains("Error de"), listado);
        assertTrue(listado.contains("Lotes de Ibuprofeno"), listado);
        assertTrue(db.params.get().contains(4L), "No ligó el product_id");

        String detalle = dispatcher.dispatch("VERLOT[\"1\"]", db);
        assertFalse(detalle.contains("Error de"), detalle);
        assertTrue(detalle.contains("Lote LOT-GLO-001"), detalle);
        assertTrue(detalle.contains("<th>Costo unitario</th><td>1.20</td>"), detalle);
    }

    @Test
    void listaComprasPorRangoDeFechas() {
        FakeCu5Db db = new FakeCu5Db();

        String html = dispatcher.dispatch(
            "LISCOM[\"2026-11-01\",\"2026-11-30\"]", db
        );

        assertFalse(html.contains("Error de"), html);
        assertTrue(html.contains("Compras del 2026-11-01 a 2026-11-30"), html);
        assertTrue(db.sql.get().contains("c.purchased_at >= ?"), db.sql.get());
        assertEquals(3, db.params.get().size(), "Faltan los límites del rango");
    }

    @Test
    void verCompraRecalculaElSubtotal() {
        FakeCu5Db db = new FakeCu5Db();

        String html = dispatcher.dispatch("VERCOM[\"1\"]", db);

        assertFalse(html.contains("Error de"), html);
        assertTrue(html.contains("FAC-0001"), html);
        assertTrue(html.contains("subtotal calculado: 3010.00"), html);
        assertTrue(html.contains("total registrado: 3010.00"), html);
        assertTrue(html.contains("Guantes de nitrilo"), html);
    }

    @Test
    void muestraStockConEstadoYFiltraPorProducto() {
        FakeCu5Db db = new FakeCu5Db();

        String general = dispatcher.dispatch("STOCK[\"*\"]", db);
        assertFalse(general.contains("Error de"), general);
        assertTrue(general.contains("BAJO"), general);
        assertTrue(general.contains("NORMAL"), general);
        assertTrue(general.contains("proximo_vencimiento"), general);

        String filtrado = dispatcher.dispatch("STOCK[\"product_id\",\"5\"]", db);
        assertFalse(filtrado.contains("Error de"), filtrado);
        assertTrue(db.sql.get().contains("AND p.id = ?"), db.sql.get());
        assertTrue(db.params.get().contains(5L), "No ligó el product_id");
    }

    @Test
    void muestraAlertasDeStockYVencimiento() {
        FakeCu5Db db = new FakeCu5Db();

        String stock = dispatcher.dispatch("ALERTAS[\"stock\"]", db);
        assertFalse(stock.contains("Error de"), stock);
        assertTrue(stock.contains("por debajo del mínimo"), stock);
        assertTrue(db.sql.get().contains("p.stock <= p.min_stock"), db.sql.get());

        String vencimiento = dispatcher.dispatch("ALERTAS[\"vencimiento\",\"30\"]", db);
        assertFalse(vencimiento.contains("Error de"), vencimiento);
        assertTrue(vencimiento.contains("próximos 30 días"), vencimiento);
        assertTrue(vencimiento.contains("VENCIDO"), vencimiento);
        assertTrue(db.sql.get().contains("CURRENT_DATE + (? * INTERVAL '1 day')"),
            db.sql.get());
        assertTrue(db.params.get().contains(30), "No ligó los días");
    }

    @Test
    void ningunComandoEscribeNiAbreTransacciones() {
        FakeCu5Db db = new FakeCu5Db();
        String[] subjects = {
            "LISPROV[\"*\"]", "LISCAT[\"*\"]", "LISPRO[\"*\"]", "VERPRO[\"1\"]",
            "LISLOT[\"1\"]", "VERLOT[\"1\"]", "LISCOM[\"*\"]", "VERCOM[\"1\"]",
            "STOCK[\"*\"]", "ALERTAS[\"stock\"]", "ALERTAS[\"vencimiento\",\"30\"]"
        };

        for (String subject : subjects) {
            String html = dispatcher.dispatch(subject, db);
            assertFalse(html.contains("Error de"), subject + ": " + html);
        }

        assertTrue(db.consultas.get() >= subjects.length, "No se ejecutaron consultas");
        assertEquals(0, db.escrituras.get(), "CU5 no debe escribir");
    }

    private void assertRechazado(String subject, String expected) {
        String html = dispatcher.dispatch(subject, null);
        assertTrue(html.contains("Error de validación"), subject);
        assertTrue(html.contains(expected), subject + " → " + expected);
    }

    /** BD falsa con una fila representativa por cada consulta de CU5. */
    private static final class FakeCu5Db extends DataBase {

        private final AtomicReference<String> sql = new AtomicReference<>();
        private final AtomicReference<List<Object>> params = new AtomicReference<>();
        private final AtomicInteger consultas = new AtomicInteger();
        private final AtomicInteger escrituras = new AtomicInteger();

        private FakeCu5Db() {
            super(Config.fromEnvironment());
        }

        @Override
        public SqlResult query(String consulta, Object... valores) throws SQLException {
            consultas.incrementAndGet();
            sql.set(consulta);
            params.set(Arrays.asList(valores));

            if (consulta.contains("CURRENT_DATE + (? * INTERVAL '1 day')")) {
                return new SqlResult(
                    List.of("id", "lote", "sku", "producto", "vencimiento",
                            "cantidad", "plazo"),
                    List.of(List.of("4", "LOT-IBU-001", "IBU-400",
                        "Ibuprofeno 400 mg", "2026-11-25", "120", "VENCIDO"))
                );
            }
            if (consulta.contains("FROM batches b JOIN products p")) {
                return new SqlResult(
                    List.of("id", "lote", "sku", "producto", "vencimiento",
                            "cantidad", "costo", "proveedor"),
                    List.of(
                        List.of("1", "LOT-GLO-001", "GLOVES-NIT", "Guantes de nitrilo",
                            "2027-11-20", "200", "1.20", "Dental Supply Bolivia"),
                        List.of("4", "LOT-IBU-001", "IBU-400", "Ibuprofeno 400 mg",
                            "2028-05-20", "120", "3.00", "Dental Supply Bolivia")
                    )
                );
            }
            if (consulta.contains("FROM products p WHERE p.active = true")) {
                return new SqlResult(
                    List.of("id", "sku", "producto", "unidad", "stock", "minimo",
                            "estado", "lotes", "proximo_vencimiento", "precio"),
                    List.of(
                        List.of("1", "GLOVES-NIT", "Guantes de nitrilo", "caja",
                            "200", "100", "NORMAL", "1", "2027-11-20", "1.50"),
                        List.of("5", "GASAS-EST", "Gasas estériles", "paquete",
                            "40", "50", "BAJO", "1", "2028-11-20", "2.00")
                    )
                );
            }
            if (consulta.contains("SELECT sku, name FROM products WHERE id = ?")) {
                return new SqlResult(
                    List.of("sku", "name"),
                    List.of(List.of("IBU-400", "Ibuprofeno 400 mg"))
                );
            }
            if (consulta.contains("FROM product_categories pc")) {
                return new SqlResult(
                    List.of("id", "categoria", "descripcion", "productos"),
                    List.of(
                        List.of("1", "Insumos", "Material de consumo", "2"),
                        List.of("2", "Medicamentos", "Farmacia", "2")
                    )
                );
            }
            if (consulta.contains("FROM products p LEFT JOIN product_categories pc")) {
                return new SqlResult(
                    List.of("id", "sku", "nombre", "categoria", "unidad", "minimo",
                            "stock", "precio", "activo", "descripcion"),
                    List.of(
                        List.of("1", "GLOVES-NIT", "Guantes de nitrilo", "Insumos",
                            "caja", "100", "200", "1.50", "Sí", ""),
                        List.of("4", "IBU-400", "Ibuprofeno 400 mg", "Medicamentos",
                            "tableta", "30", "120", "5.00", "Sí", "Analgésico")
                    )
                );
            }
            if (consulta.contains("FROM suppliers s")) {
                return new SqlResult(
                    List.of("id", "nombre", "nit", "contacto", "telefono", "email",
                            "direccion", "activo"),
                    List.of(List.of("1", "Dental Supply Bolivia", "123", "Ana",
                        "70000001", "contacto@clinica.test", "La Paz", "Sí"))
                );
            }
            if (consulta.contains("FROM purchases c")) {
                return new SqlResult(
                    List.of("id", "factura", "fecha", "proveedor", "estado",
                            "subtotal", "impuesto", "total", "notas"),
                    List.of(List.of("1", "FAC-0001", "2026-11-17",
                        "Dental Supply Bolivia", "recibida", "3010.00", "0.00",
                        "3010.00", "Compra inicial"))
                );
            }
            if (consulta.contains("FROM purchase_items pi")) {
                return new SqlResult(
                    List.of("id", "lote", "sku", "producto", "cantidad", "costo",
                            "subtotal"),
                    List.of(
                        List.of("1", "LOT-GLO-001", "GLOVES-NIT", "Guantes de nitrilo",
                            "200", "1.20", "2650.00"),
                        List.of("2", "LOT-IBU-001", "IBU-400", "Ibuprofeno 400 mg",
                            "120", "3.00", "360.00")
                    )
                );
            }
            throw new AssertionError("SQL inesperado: " + consulta);
        }

        @Override
        public int update(String consulta, Object... valores) {
            escrituras.incrementAndGet();
            throw new AssertionError("CU5 no debe escribir: " + consulta);
        }

        @Override
        public <T> T transaction(SqlFunction<T> trabajo) throws SQLException {
            escrituras.incrementAndGet();
            throw new AssertionError("CU5 no debe abrir transacciones");
        }
    }
}
