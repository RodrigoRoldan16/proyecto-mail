package org.example;

/** Renderizado de tablas de detalle respetando el límite de filas por correo. */
final class Tables {

    private Tables() {}

    /**
     * Muestra como máximo {@code maxRows} filas y avisa si el resultado traía
     * más. La consulta puede pedir {@code maxRows + 1} filas solo para detectar
     * el exceso; esas filas extras nunca se envían.
     */
    static String limited(SqlResult result, int maxRows, String label) {
        boolean truncated = result.rows().size() > maxRows;
        String html = HtmlBuilder.table(ReportData.limit(result, maxRows));
        if (truncated) {
            html += HtmlBuilder.info(
                "Se muestran solo las primeras " + maxRows + " filas de " + label +
                ". El total calculado corresponde a esas filas."
            );
        }
        return html;
    }
}
