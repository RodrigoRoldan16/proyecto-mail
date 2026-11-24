package org.example;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

/** Convierte resultados SQL en archivos CSV UTF-8 con separador ';'. */
public final class CsvExporter {

    private CsvExporter() {}

    /**
     * Genera el adjunto named {@code reporte_<tipo>_<desde>_<hasta>.csv}.
     * Los campos que contienen ';', comillas o saltos de línea se entrecomillan
     * y las comillas internas se duplican. El archivo lleva BOM UTF-8 y las
     * celdas que empiezan con operadores de fórmula se fuerzan a texto.
     */
    public static SMTPSend.Attachment attachment(
        String type, LocalDate from, LocalDate to, SqlResult result
    ) {
        String filename = "reporte_" + type + "_" + from + "_" + to + ".csv";
        return new SMTPSend.Attachment(
            filename, "text/csv; charset=UTF-8", toCsv(result)
        );
    }

    /**
     * Serializa cabecera y filas, terminando cada línea en CRLF. Incluye BOM
     * UTF-8 para que Excel respete los acentos.
     */
    public static byte[] toCsv(SqlResult result) {
        StringBuilder csv = new StringBuilder("\uFEFF");
        appendRow(csv, result.columns());
        for (var row : result.rows()) {
            appendRow(csv, row);
        }
        return csv.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static void appendRow(StringBuilder csv, java.util.List<String> values) {
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) csv.append(';');
            csv.append(escape(values.get(i)));
        }
        csv.append("\r\n");
    }

    private static String escape(String value) {
        String text = value == null ? "" : value;
        // Neutraliza fórmulas al abrir el CSV en hojas de cálculo.
        char first = text.isEmpty() ? '\0' : text.charAt(0);
        boolean formula = first == '=' || first == '+' || first == '@'
            || first == '\t' || first == '\r'
            || (first == '-' && !text.matches("-\\d+(?:\\.\\d+)?"));
        if (formula) text = "'" + text;
        if (text.contains(";") || text.contains("\"") ||
            text.contains("\r") || text.contains("\n")) {
            return "\"" + text.replace("\"", "\"\"") + "\"";
        }
        return text;
    }
}
