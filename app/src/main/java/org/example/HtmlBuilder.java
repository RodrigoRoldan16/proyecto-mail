package org.example;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Genera paginas HTML completas para correo con cabecera, pie y componentes con estilo.
 * El CSS se carga desde un archivo externo para facilitar la edicion.
 */
public class HtmlBuilder {

	private static final String STYLE = loadResource("style.css");

	private static String loadResource(String name) {
		try (InputStream is = HtmlBuilder.class.getResourceAsStream(name)) {
			if (is == null) return "";
			return new String(is.readAllBytes(), StandardCharsets.UTF_8);
		} catch (Exception e) {
			System.err.println(
				"[!] No se pudo cargar " + name + ": " + e.getMessage()
			);
			return "";
		}
	}

	/** Envuelve el contenido del cuerpo en un documento HTML completo con cabecera y pie. */
	public static String page(String title, String body) {
		return (
			"" +
			"<!DOCTYPE html>\n" +
			"<html><head><meta charset='UTF-8'>\n" +
			"<meta http-equiv='Content-Type' content='text/html; charset=UTF-8'>\n" +
			"<style>" +
			STYLE +
			"</style>\n" +
			"<title>" +
			escapeHtml(title) +
			"</title>\n" +
			"</head><body>\n" +
			"<div class='header'>\n" +
			"<img class='logo-img' src='https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcS9AjHvNv9bafoBt_gs--WoczZXviSLmhcLzlwUrWNtwA&s' alt='Logo FICH'>\n" +
			"<div>\n" +
			"<h1>Repositorio Institucional</h1>\n" +
			"<h2>Facultad Integral del Chaco</h2>\n" +
			"<p>Universidad Autonoma Gabriel Rene Moreno</p>\n" +
			"</div>\n" +
			"</div>\n" +
			"<div class='content'>\n" +
			"<h2>" +
			escapeHtml(title) +
			"</h2>\n" +
			body +
			"</div>\n" +
			"<div class='footer'>Repositorio Institucional &mdash; Facultad Integral del Chaco &mdash; UAGRM</div>\n" +
			"</body></html>\n"
		);
	}

	/** Caja de alerta roja para errores. */
	public static String error(String message) {
		return (
			"<div class='alert-error'><strong>Error:</strong> " +
			escapeHtml(message) +
			"</div>\n"
		);
	}

	/** Caja de alerta verde para exito. */
	public static String success(String message) {
		return (
			"<div class='alert-success'><strong>Exito:</strong> " +
			escapeHtml(message) +
			"</div>\n"
		);
	}

	/** Caja de alerta azul para informacion. */
	public static String info(String message) {
		return "<div class='alert-info'>" + escapeHtml(message) + "</div>\n";
	}

	/**
	 * Convierte la salida de una consulta (separada por pipes) en una tabla HTML.
	 * La primera linea se usa como encabezados de columna; las siguientes como filas.
	 */
	public static String tableFromResult(String rawText) {
		if (rawText == null || rawText.isBlank()) {
			return info("Sin resultados");
		}

		String[] lines = rawText.split("\n");
		if (lines.length == 0) return info("Sin resultados");

		String headerLine = lines[0].trim();
		if (headerLine.isEmpty()) return info("Sin resultados");

		String[] headers = headerLine.split("\\s*\\|\\s*");
		StringBuilder html = new StringBuilder();
		html.append("<table>\n<thead><tr>\n");
		for (String h : headers) {
			html.append("<th>").append(escapeHtml(h)).append("</th>\n");
		}
		html.append("</tr>\n</thead><tbody>\n");

		boolean hasData = false;
		for (int i = 1; i < lines.length; i++) {
			String line = lines[i].trim();
			if (line.isEmpty()) continue;
			String[] cols = line.split("\\s*\\|\\s*");
			html.append("<tr>\n");
			for (String c : cols) {
				html.append("<td>").append(escapeHtml(c)).append("</td>\n");
			}
			html.append("</tr>\n");
			hasData = true;
		}

		if (!hasData) {
			html.append("<tr>\n<td colspan='")
				.append(headers.length)
				.append(
					"' style='text-align:center;color:#777;'>Sin registros</td>\n</tr>\n"
				);
		}

		html.append("</tbody>\n</table>\n");
		return html.toString();
	}

	/** Tabla de detalle clave-valor con un titulo. */
	public static String detailTable(
		String title,
		List<String> fields,
		List<String> values
	) {
		StringBuilder html = new StringBuilder();
		if (title != null) {
			html.append("<h2>").append(escapeHtml(title)).append("</h2>\n");
		}
		html.append("<table>\n");
		int n = Math.min(fields.size(), values.size());
		for (int i = 0; i < n; i++) {
			html.append("<tr>\n")
				.append(
					"<th style='width:180px;background:#efefef;color:#1f2933;font-family:Open Sans,Arial,sans-serif;'>"
				)
				.append(escapeHtml(fields.get(i)))
				.append("</th>\n")
				.append("<td>")
				.append(escapeHtml(values.get(i)))
				.append("</td>\n")
				.append("</tr>\n");
		}
		html.append("</table>\n");
		return html.toString();
	}

	/**
	 * Escapa texto para inclusion segura en HTML: convierte caracteres especiales
	 * HTML y letras acentuadas del espanol a sus entidades nombradas.
	 */
	private static String escapeHtml(String s) {
		if (s == null) return "";
		return s
			.replace("&", "&amp;")
			.replace("á", "&aacute;")
			.replace("é", "&eacute;")
			.replace("í", "&iacute;")
			.replace("ó", "&oacute;")
			.replace("ú", "&uacute;")
			.replace("ü", "&uuml;")
			.replace("ñ", "&ntilde;")
			.replace("Á", "&Aacute;")
			.replace("É", "&Eacute;")
			.replace("Í", "&Iacute;")
			.replace("Ó", "&Oacute;")
			.replace("Ú", "&Uacute;")
			.replace("Ü", "&Uuml;")
			.replace("Ñ", "&Ntilde;")
			.replace("<", "&lt;")
			.replace(">", "&gt;")
			.replace("\"", "&quot;");
	}
}
