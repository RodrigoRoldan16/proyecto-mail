package org.example;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Odontograma HTML en notación FDI estándar.
 *
 * <p>Dos arcadas completas, con el cuadrante derecho del paciente a la
 * izquierda de quien lee (18→11 y 48→41) y el izquierdo a la derecha
 * (21→28 y 31→38). Cada pieza muestra una abreviatura de su condición;
 * debajo se lista el detalle por cara.</p>
 */
public final class OdontogramaHtml {

    private static final List<Integer> UPPER = List.of(
        18, 17, 16, 15, 14, 13, 12, 11, 21, 22, 23, 24, 25, 26, 27, 28
    );
    private static final List<Integer> LOWER = List.of(
        48, 47, 46, 45, 44, 43, 42, 41, 31, 32, 33, 34, 35, 36, 37, 38
    );
    private static final List<String> CONDITIONS = List.of(
        "ausente", "implante", "endodoncia", "corona", "caries",
        "obturado", "sano"
    );
    private static final Map<String, String> ABBREVIATIONS = Map.of(
        "sano", "S",
        "caries", "C",
        "obturado", "O",
        "corona", "COR",
        "ausente", "X",
        "endodoncia", "END",
        "implante", "IMP"
    );

    private OdontogramaHtml() {}

    /** Registro de un hallazgo: pieza, cara, condición y notas. */
    private record Finding(String tooth, String surface, String condition, String notes) {}

    /**
     * Genera el odontograma a partir de un {@link SqlResult} con columnas
     * {@code tooth}, {@code surface}, {@code condition} y {@code notes}.
     */
    public static String render(String title, SqlResult entries) {
        Map<Integer, List<Finding>> byTooth = new HashMap<>();
        List<Finding> all = new ArrayList<>();
        for (List<String> row : entries.rows()) {
            String tooth = cell(row, 0);
            String surface = cell(row, 1);
            String condition = cell(row, 2);
            String notes = cell(row, 3);
            if (tooth.isEmpty() && condition.isEmpty()) continue;
            Finding finding = new Finding(tooth, surface, condition, notes);
            all.add(finding);
            try {
                byTooth.computeIfAbsent(Integer.parseInt(tooth), key -> new ArrayList<>())
                    .add(finding);
            } catch (NumberFormatException ignored) {
                // Pieza fuera del catálogo FDI: se muestra solo en el detalle.
            }
        }

        StringBuilder html = new StringBuilder();
        if (title != null && !title.isBlank()) {
            html.append("<h3>").append(HtmlBuilder.escapeHtml(title)).append("</h3>\n");
        }
        html.append(arch("Arcada superior", "Superior derecho (11–18)",
            "Superior izquierdo (21–28)", UPPER, byTooth));
        html.append(arch("Arcada inferior", "Inferior derecho (41–48)",
            "Inferior izquierdo (31–38)", LOWER, byTooth));
        html.append(legend());
        html.append(detail(all));
        return html.toString();
    }

    private static String arch(
        String caption, String leftLabel, String rightLabel,
        List<Integer> teeth, Map<Integer, List<Finding>> byTooth
    ) {
        StringBuilder html = new StringBuilder();
        html.append("<table class='odo'>\n<caption>")
            .append(HtmlBuilder.escapeHtml(caption)).append("</caption>\n");
        html.append("<thead><tr><th colspan='8'>")
            .append(HtmlBuilder.escapeHtml(leftLabel))
            .append("</th><th colspan='8'>")
            .append(HtmlBuilder.escapeHtml(rightLabel))
            .append("</th></tr>\n<tr>");
        for (int tooth : teeth) {
            html.append("<th class='odo-num'>").append(tooth).append("</th>");
        }
        html.append("</tr></thead>\n<tbody><tr>");
        for (int tooth : teeth) {
            html.append(toothCell(tooth, byTooth.getOrDefault(tooth, List.of())));
        }
        return html.append("</tr></tbody>\n</table>\n").toString();
    }

    private static String toothCell(int tooth, List<Finding> findings) {
        if (findings.isEmpty()) {
            return "<td class='odo-tooth odo-none'>—</td>";
        }
        Set<String> conditions = new LinkedHashSet<>();
        for (Finding finding : findings) {
            if (!finding.condition().isEmpty()) conditions.add(finding.condition());
        }
        String main = conditions.stream()
            .min((a, b) -> Integer.compare(rank(a), rank(b)))
            .orElse("sano");
        StringBuilder classes = new StringBuilder("odo-tooth ").append(style(main));
        for (String condition : conditions) {
            classes.append(' ').append(style(condition));
        }
        StringBuilder text = new StringBuilder();
        for (String condition : conditions) {
            if (text.length() > 0) text.append('+');
            text.append(ABBREVIATIONS.getOrDefault(condition, "?"));
        }
        return "<td class='" + classes.toString() + "'>"
            + HtmlBuilder.escapeHtml(text.toString()) + "</td>";
    }

    /** Orden de severidad: lo más relevante manda en el color de la pieza. */
    private static int rank(String condition) {
        int index = CONDITIONS.indexOf(condition);
        return index < 0 ? CONDITIONS.size() : index;
    }

    private static String style(String condition) {
        return "odo-" + HtmlBuilder.escapeHtml(
            condition.replaceAll("[^a-z]", "")
        );
    }

    private static String legend() {
        StringBuilder html = new StringBuilder("<p class='odo-legend'><strong>Leyenda:</strong> ");
        for (String condition : CONDITIONS) {
            html.append("<span class='odo-swatch ").append(style(condition))
                .append("'></span> ")
                .append(ABBREVIATIONS.get(condition)).append(" = ")
                .append(condition).append(". ");
        }
        return html.append("</p>\n").toString();
    }

    private static String detail(List<Finding> findings) {
        if (findings.isEmpty()) {
            return "<p class='odo-legend'>Sin hallazgos registrados.</p>\n";
        }
        List<List<String>> rows = new ArrayList<>();
        for (Finding finding : findings) {
            rows.add(List.of(
                finding.tooth().isEmpty() ? "—" : finding.tooth(),
                finding.surface().isEmpty() ? "—" : finding.surface(),
                finding.condition(),
                finding.notes()
            ));
        }
        return "<h3>Detalle por pieza y cara</h3>\n" + HtmlBuilder.table(
            new SqlResult(
                List.of("Pieza FDI", "Cara", "Condición", "Notas"), rows
            )
        );
    }

    private static String cell(List<String> row, int index) {
        return index < row.size() && row.get(index) != null ? row.get(index).trim() : "";
    }
}
