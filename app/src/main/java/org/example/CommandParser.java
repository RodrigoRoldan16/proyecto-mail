package org.example;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Parsea las lineas de asunto de correo como comandos (ej. LISTES["*"]),
 * los despacha al manejador adecuado, construye consultas SQL y devuelve
 * una pagina HTML de respuesta.
 */
public class CommandParser {

	public static class ParseException extends RuntimeException {

		public ParseException(String message) {
			super(message);
		}
	}

	private static final String HELP_CONTENT = loadResource("ayuda.html");

	private static String loadResource(String name) {
		try (InputStream is = CommandParser.class.getResourceAsStream(name)) {
			if (is == null) return "";
			return new String(is.readAllBytes(), StandardCharsets.UTF_8);
		} catch (Exception e) {
			System.err.println(
				"[!] No se pudo cargar " + name + ": " + e.getMessage()
			);
			return "";
		}
	}

	/** Punto de entrada: parsea un asunto y devuelve una respuesta HTML. */
	public static String execute(String subject, DataBase db) {
		if (subject == null || subject.isBlank()) {
			return HtmlBuilder.page("Error", HtmlBuilder.error("Asunto vacío"));
		}

		try {
			String cmdName = parseCommandName(subject);
			List<String> params = parseParams(subject);

			return switch (cmdName) {
				case "LISTES" -> listThesis(params, db);
				case "VERTES" -> viewThesis(params, db);
				case "BUSCAR" -> searchThesis(params, db);
				case "CREATES" -> createThesis(params, db);
				case "DELTES" -> deleteThesis(params, db);
				case "EDIT" -> editThesis(params, db);
				case "ARCHIVOS" -> listFiles(params, db);
				case "AYUDA", "HELP" -> help();
				default -> HtmlBuilder.page(
					"Error",
					HtmlBuilder.error("Comando desconocido \"" + cmdName + "\"")
				);
			};
		} catch (ParseException e) {
			return HtmlBuilder.page(
				"Error",
				HtmlBuilder.error("Formato invalido: " + e.getMessage())
			);
		} catch (Exception e) {
			return HtmlBuilder.page(
				"Error",
				HtmlBuilder.error("Error interno: " + e.getMessage())
			);
		}
	}

	// --- Funciones auxiliares del lexer ---

	private static String parseCommandName(String subject) {
		Lexer lexer = new Lexer(subject);
		List<Lexer.Token> tokens = lexer.tokenize();
		if (
			tokens.isEmpty() || tokens.get(0).type != Lexer.Token.Type.COMMAND
		) {
			throw new ParseException("Se esperaba un comando");
		}
		return tokens.get(0).value;
	}

	private static List<String> parseParams(String subject) {
		Lexer lexer = new Lexer(subject);
		List<Lexer.Token> tokens = lexer.tokenize();
		List<String> params = new ArrayList<>();
		int i = 0;
		if (
			i >= tokens.size() || tokens.get(i).type != Lexer.Token.Type.COMMAND
		) {
			throw new ParseException("Se esperaba un comando");
		}
		i++;
		if (
			i < tokens.size() && tokens.get(i).type == Lexer.Token.Type.LBRACKET
		) {
			i++;
			while (
				i < tokens.size() &&
				tokens.get(i).type == Lexer.Token.Type.STRING
			) {
				params.add(tokens.get(i).value);
				i++;
				if (
					i < tokens.size() &&
					tokens.get(i).type == Lexer.Token.Type.COMMA
				) {
					i++;
				}
			}
			if (
				i >= tokens.size() ||
				tokens.get(i).type != Lexer.Token.Type.RBRACKET
			) {
				throw new ParseException("Se esperaba ']'");
			}
		}
		return params;
	}

	// --- Manejadores de comandos ---

	/** LISTES["*"] o LISTES["career_id","5"] o LISTES["user_id","3"] */
	private static String listThesis(List<String> params, DataBase db) {
		String sql =
			"SELECT id, title, tutor, status, user_id, category_id, career_id FROM theses";
		if (params.size() == 2 && params.get(0).equalsIgnoreCase("career_id")) {
			sql +=
				" WHERE career_id = '" + DataBase.sanitize(params.get(1)) + "'";
		} else if (
			params.size() == 2 && params.get(0).equalsIgnoreCase("user_id")
		) {
			sql +=
				" WHERE user_id = '" + DataBase.sanitize(params.get(1)) + "'";
		}
		sql += " ORDER BY id DESC LIMIT 50";
		String result = db.executeSQLWithResult(sql);
		return HtmlBuilder.page(
			"Listado de Tesis",
			HtmlBuilder.tableFromResult(result)
		);
	}

	/** VERTES["id"] — detalle de una tesis */
	private static String viewThesis(List<String> params, DataBase db) {
		if (params.isEmpty()) {
			return HtmlBuilder.page(
				"Error",
				HtmlBuilder.error("Se requiere el ID de la tesis")
			);
		}
		String id = DataBase.sanitize(params.get(0));
		String sql = "SELECT * FROM theses WHERE id = '" + id + "'";
		String result = db.executeSQLWithResult(sql);
		if (
			result.contains("(sin resultados)") || result.contains("Error SQL")
		) {
			return HtmlBuilder.page(
				"Tesis no encontrada",
				HtmlBuilder.error("No existe tesis con ID " + id)
			);
		}
		return HtmlBuilder.page(
			"Tesis #" + id,
			HtmlBuilder.tableFromResult(result)
		);
	}

	/** BUSCAR["term"] — busqueda de texto completo en titulo/resumen */
	private static String searchThesis(List<String> params, DataBase db) {
		if (params.isEmpty()) {
			return HtmlBuilder.page(
				"Error",
				HtmlBuilder.error("Se requiere un termino de busqueda")
			);
		}
		String term = DataBase.sanitize(params.get(0));
		String sql =
			"SELECT id, title, tutor, status FROM theses" +
			" WHERE title ILIKE '%" +
			term +
			"%'" +
			" OR abstract ILIKE '%" +
			term +
			"%'" +
			" ORDER BY id DESC LIMIT 20";
		String result = db.executeSQLWithResult(sql);
		return HtmlBuilder.page(
			"Resultados: " + params.get(0),
			HtmlBuilder.tableFromResult(result)
		);
	}

	/** CREATES["title","abstract","tutor","user_id","category_id","career_id",...] */
	private static String createThesis(List<String> params, DataBase db) {
		if (params.size() < 5) {
			return HtmlBuilder.page(
				"Error",
				HtmlBuilder.error(
					"Se requieren al menos: title, abstract, tutor, user_id, category_id. " +
					"Formato: CREATES[\"title\",\"abstract\",\"tutor\",\"user_id\",\"category_id\",\"career_id\",\"repo_url\",\"demo_url\",\"type\"]"
				)
			);
		}

		String[] cols = {
			"title",
			"abstract",
			"tutor",
			"user_id",
			"category_id",
			"career_id",
			"repo_url",
			"demo_url",
			"type",
		};

		StringBuilder col = new StringBuilder();
		StringBuilder val = new StringBuilder();
		int n = Math.min(params.size(), cols.length);

		for (int i = 0; i < n; i++) {
			if (i > 0) {
				col.append(", ");
				val.append(", ");
			}
			col.append(cols[i]);
			val.append("'")
				.append(DataBase.sanitize(params.get(i)))
				.append("'");
		}

		String sql =
			"INSERT INTO theses (" +
			col +
			", created_at, updated_at, status)" +
			" VALUES (" +
			val +
			", NOW(), NOW(), 'borrador')";
		String result = db.executeSQLWithResult(sql);
		if (result.startsWith("Error SQL")) {
			return HtmlBuilder.page(
				"Error al crear tesis",
				HtmlBuilder.error(result)
			);
		}
		return HtmlBuilder.page(
			"Tesis Creada",
			HtmlBuilder.success(
				"Tesis creada correctamente en estado 'borrador'"
			) + HtmlBuilder.info(result)
		);
	}

	/** DELTES["id"] — elimina una tesis por ID */
	private static String deleteThesis(List<String> params, DataBase db) {
		if (params.isEmpty()) {
			return HtmlBuilder.page(
				"Error",
				HtmlBuilder.error("Se requiere el ID de la tesis")
			);
		}
		String id = DataBase.sanitize(params.get(0));
		String sql = "DELETE FROM theses WHERE id = '" + id + "'";
		String result = db.executeSQLWithResult(sql);
		if (result.startsWith("Error SQL")) {
			return HtmlBuilder.page(
				"Error al eliminar",
				HtmlBuilder.error("No se pudo eliminar la tesis " + id)
			);
		}
		return HtmlBuilder.page(
			"Tesis Eliminada",
			HtmlBuilder.success("Tesis #" + id + " eliminada correctamente")
		);
	}

	/** EDIT["id","campo1","val1","campo2","val2",...] — actualiza campos de una tesis */
	private static String editThesis(List<String> params, DataBase db) {
		if (params.size() < 3) {
			return HtmlBuilder.page(
				"Error",
				HtmlBuilder.error("Se requieren al menos: id, campo, valor")
			);
		}
		String id = DataBase.sanitize(params.get(0));
		StringBuilder sets = new StringBuilder();
		for (int i = 1; i < params.size() - 1; i += 2) {
			if (sets.length() > 0) sets.append(", ");
			sets.append(DataBase.sanitize(params.get(i)))
				.append(" = '")
				.append(DataBase.sanitize(params.get(i + 1)))
				.append("'");
		}
		String sql =
			"UPDATE theses SET " +
			sets +
			", updated_at = NOW() WHERE id = '" +
			id +
			"'";
		String result = db.executeSQLWithResult(sql);
		if (result.startsWith("Error SQL")) {
			return HtmlBuilder.page(
				"Error al actualizar",
				HtmlBuilder.error("No se pudo actualizar la tesis " + id)
			);
		}
		return HtmlBuilder.page(
			"Tesis Actualizada",
			HtmlBuilder.success("Tesis #" + id + " actualizada correctamente") +
				HtmlBuilder.info(result)
		);
	}

	/** ARCHIVOS["id"] — lista los archivos adjuntos de una tesis */
	private static String listFiles(List<String> params, DataBase db) {
		if (params.isEmpty()) {
			return HtmlBuilder.page(
				"Error",
				HtmlBuilder.error("Se requiere el ID de la tesis")
			);
		}
		String id = DataBase.sanitize(params.get(0));
		String sql =
			"SELECT id, file_path, is_primary FROM thesis_files WHERE thesis_id = '" +
			id +
			"'";
		String result = db.executeSQLWithResult(sql);
		if (result.contains("(sin resultados)")) {
			return HtmlBuilder.page(
				"Archivos",
				HtmlBuilder.info(
					"La tesis #" + id + " no tiene archivos registrados"
				)
			);
		}
		if (result.startsWith("Error SQL")) {
			return HtmlBuilder.page("Error", HtmlBuilder.error(result));
		}
		return HtmlBuilder.page(
			"Archivos de Tesis #" + id,
			HtmlBuilder.tableFromResult(result)
		);
	}

	/** AYUDA o HELP — pagina de ayuda estatica cargada desde archivo de recursos */
	private static String help() {
		return HtmlBuilder.page("Ayuda - Comandos Disponibles", HELP_CONTENT);
	}
}
