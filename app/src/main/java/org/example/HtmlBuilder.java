package org.example;

import java.io.InputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

/** Genera el HTML de las respuestas de correo, sin contenido de ningún sistema. */
public final class HtmlBuilder {

    private static final String STYLE = loadResource("style.css");
    private static String appName = "Sistema vía Correo";
    private static String theme = "";
    private static boolean highContrast = false;
    private static String commandMailbox = "";

    private HtmlBuilder() {}

    /** Nombre del sistema mostrado en la cabecera y el pie de cada correo. */
    public static void setAppName(String name) {
        if (name != null && !name.isBlank()) appName = name;
    }

    /**
     * Tema visual, con los mismos valores que la aplicación web:
     * {@code ninos}, {@code jovenes}, {@code dark} o vacío (neutro).
     */
    public static void setTheme(String value) {
        String name = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
        theme = switch (name) {
            case "ninos", "nino", "kids" -> "ninos";
            case "jovenes", "joven", "youth" -> "jovenes";
            case "dark", "oscuro" -> "dark";
            default -> "";
        };
    }

    /** Activa el modo de alto contraste del tema. */
    public static void setHighContrast(boolean value) {
        highContrast = value;
    }

    /** Buzón que recibe los comandos al pulsar un enlace de la ayuda. */
    public static void setCommandMailbox(String address) {
        commandMailbox = address == null ? "" : address.trim();
    }

    /**
     * Enlace que abre el correo con el asunto ya rellenado. Si no se configuró
     * buzón, {@code mailto:} queda sin destinatario y el cliente pide uno.
     */
    public static String commandLink(String usage) {
        return commandLink(usage, usage);
    }

    /** Variante con texto visible distinto al asunto (por ejemplo, el nombre). */
    public static String commandLink(String usage, String label) {
        String subject = usage == null ? "" : usage.trim();
        String encoded = URLEncoder.encode(subject, StandardCharsets.UTF_8)
            .replace("+", "%20");
        String href = "mailto:" + commandMailbox + "?subject=" + encoded;
        return "<a href='" + escapeHtml(href) + "'><code>" +
            escapeHtml(label == null ? subject : label) + "</code></a>";
    }

    private static String loadResource(String name) {
        try (InputStream is = HtmlBuilder.class.getResourceAsStream(name)) {
            if (is == null) return "";
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            Log.error("No se pudo cargar el recurso " + name, e);
            return "";
        }
    }

    /** Envuelve el cuerpo en un documento HTML completo. */
    public static String page(String title, String body) {
        StringBuilder attributes = new StringBuilder(" lang='es'");
        if (theme.equals("ninos") || theme.equals("jovenes")) {
            attributes.append(" data-segment='").append(theme).append("'");
        }
        if (theme.equals("dark")) attributes.append(" data-theme='dark'");
        if (highContrast) attributes.append(" data-contrast='high'");

        return "<!DOCTYPE html>\n" +
            "<html" + attributes + "><head><meta charset='UTF-8'>" +
            "<meta http-equiv='Content-Type' content='text/html; charset=UTF-8'>" +
            "<style>" + STYLE + "</style>" +
            "<title>" + escapeHtml(title) + "</title></head><body>\n" +
            "<div class='header'><h1>" + escapeHtml(appName) + "</h1></div>\n" +
            "<div class='content'><h2>" + escapeHtml(title) + "</h2>\n" +
            (body == null ? "" : body) +
            "</div>\n" +
            "<div class='footer'>" + escapeHtml(appName) +
            " &mdash; respuesta automática</div>\n" +
            "</body></html>\n";
    }

    public static String error(String message) {
        return "<div class='alert-error'><strong>Error:</strong> " +
            escapeHtml(message) + "</div>\n";
    }

    public static String success(String message) {
        return "<div class='alert-success'><strong>Éxito:</strong> " +
            escapeHtml(message) + "</div>\n";
    }

    public static String info(String message) {
        return "<div class='alert-info'>" + escapeHtml(message) + "</div>\n";
    }

    /** Título de sección dentro de un reporte. */
    public static String sectionTitle(String title) {
        return "<h3 class='section-title'>" + escapeHtml(title) + "</h3>\n";
    }

    /** Convierte un {@link SqlResult} en tabla HTML. */
    public static String table(SqlResult result) {
        return table(result, "", -1);
    }

    /** Variante con una clase CSS para dar jerarquía a la tabla. */
    public static String table(SqlResult result, String cssClass) {
        return table(result, cssClass, -1);
    }

    /**
     * Variante con clase CSS y una columna dibujada como barra proporcional.
     * El resto de celdas se escapan como siempre.
     */
    public static String table(SqlResult result, String cssClass, int meterColumn) {
        String className = cssClass == null || cssClass.isBlank()
            ? "" : " class='" + escapeHtml(cssClass) + "'";
        StringBuilder html = new StringBuilder();
        html.append("<table").append(className).append(">\n<thead><tr>\n");
        for (String column : result.columns()) {
            html.append("<th>").append(escapeHtml(column)).append("</th>\n");
        }
        html.append("</tr>\n</thead><tbody>\n");
        if (result.isEmpty()) {
            html.append("<tr><td colspan='").append(result.columns().size())
                .append("' class='empty'>Sin registros</td></tr>\n");
        } else {
            for (List<String> row : result.rows()) {
                html.append("<tr>\n");
                for (int column = 0; column < row.size(); column++) {
                    String value = row.get(column);
                    if (column == meterColumn) {
                        html.append("<td class='meter-cell'>")
                            .append(meter(value)).append("</td>\n");
                    } else {
                        html.append("<td>").append(escapeHtml(value)).append("</td>\n");
                    }
                }
                html.append("</tr>\n");
            }
        }
        return html.append("</tbody>\n</table>\n").toString();
    }

    /** Barra de 12 bloques que representa un porcentaje 0–100. */
    private static String meter(String percent) {
        String text = percent == null ? "" : percent.trim();
        double value;
        try {
            value = Double.parseDouble(text);
        } catch (NumberFormatException e) {
            return "<span class='meter-empty'>&mdash;</span>";
        }
        int blocks = 12;
        int filled = (int) Math.round(
            Math.max(0, Math.min(100, value)) / 100.0 * blocks
        );
        StringBuilder html = new StringBuilder("<span class='meter'>");
        for (int i = 0; i < blocks; i++) {
            boolean on = i < filled;
            html.append("<span class='").append(on ? "meter-on" : "meter-off")
                .append("'>").append(on ? "█" : "░").append("</span>");
        }
        return html.append("</span> <span class='meter-value'>")
            .append(escapeHtml(text)).append("%</span>").toString();
    }

    /** Convierte texto "col | col \n val | val" en tabla (compatibilidad). */
    public static String tableFromResult(String rawText) {
        if (rawText == null || rawText.isBlank()) return info("Sin resultados");
        String[] lines = rawText.split("\n");
        String[] headers = lines[0].trim().split("\\s*\\|\\s*");
        List<List<String>> rows = new java.util.ArrayList<>();
        for (int i = 1; i < lines.length; i++) {
            if (lines[i].isBlank()) continue;
            rows.add(List.of(lines[i].trim().split("\\s*\\|\\s*")));
        }
        return table(new SqlResult(List.of(headers), rows));
    }

    /** Tabla clave/valor para el detalle de un registro. */
    public static String detailTable(
        String title, List<String> fields, List<String> values
    ) {
        StringBuilder html = new StringBuilder();
        if (title != null) {
            html.append("<h3>").append(escapeHtml(title)).append("</h3>\n");
        }
        html.append("<table>\n");
        int count = Math.min(fields.size(), values.size());
        for (int i = 0; i < count; i++) {
            html.append("<tr><th>").append(escapeHtml(fields.get(i)))
                .append("</th><td>").append(escapeHtml(values.get(i)))
                .append("</td></tr>\n");
        }
        return html.append("</table>\n").toString();
    }

    /** Escapa texto para inclusión segura en HTML. */
    public static String escapeHtml(String value) {
        if (value == null) return "";
        return value
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;");
    }
}
