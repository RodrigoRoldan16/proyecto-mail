package org.example;

import java.util.List;
import java.util.StringJoiner;

/** Resultado genérico de una consulta: nombres de columnas y filas de texto. */
public record SqlResult(List<String> columns, List<List<String>> rows) {

    public SqlResult {
        columns = List.copyOf(columns);
        rows = rows.stream().map(List::copyOf).toList();
    }

    public boolean isEmpty() {
        return rows.isEmpty();
    }

    /** Representación "columna | columna" para convertir a tabla HTML. */
    public String asText() {
        StringJoiner text = new StringJoiner("\n");
        text.add(String.join(" | ", columns));
        for (List<String> row : rows) {
            text.add(String.join(" | ", row));
        }
        return text.toString();
    }
}
