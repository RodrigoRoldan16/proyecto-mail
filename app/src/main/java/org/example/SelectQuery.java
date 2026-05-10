package org.example;

import java.util.*;

public class SelectQuery {

	private static final String[] TEXT_FIELDS = {
		"per_cod",
		"per_nom",
		"per_appm",
		"per_prof",
		"per_telf",
		"per_cel",
		"per_email",
		"per_dir",
		"per_lnac",
	};

	DataBase db;
	POP3 pop;

	public SelectQuery() {
		db = new DataBase();
		pop = new POP3();
		db.connect();
		pop.connect();
	}

	public void run() {
		List<String> messages = pop.fetchAllMessages();
		if (messages.isEmpty()) {
			System.out.println("[!]: No hay mensajes en el buzón");
			return;
		}

		for (String msg : messages) {
			String searchTerm = extractSubject(msg);
			if (searchTerm == null) continue;

			System.out.println(
				"\n[SQ]: Subject detectado -> \"" + searchTerm + "\""
			);
			String sql = buildQuery(searchTerm);
			System.out.println("[SQ]: " + sql);
			String result = db.executeSQLWithResult(sql);
			System.out.print(result);

			String from = extractFrom(msg);
			if (from != null && !result.contains("(sin resultados)")) {
				System.out.println("[SQ]: Enviando resultados a " + from);
				SMTPSend smtp = new SMTPSend();
				smtp.send("grupo01cc@tecnoweb.org.bo", from, "RE: " + searchTerm, "Resultados de la consulta:\n\n" + result);
			}
		}

		db.close();
	}

	private String extractFrom(String message) {
		String[] lines = message.split("\n");
		for (String line : lines) {
			if (line.toUpperCase().startsWith("FROM:")) {
				String value = line.substring("FROM:".length()).trim();
				if (!value.isEmpty()) return value;
			}
		}
		return null;
	}

	private String extractSubject(String message) {
		String[] lines = message.split("\n");
		for (String line : lines) {
			if (line.toUpperCase().startsWith("SUBJECT:")) {
				String value = line.substring("SUBJECT:".length()).trim();
				if (!value.isEmpty()) return value;
			}
		}
		return null;
	}

	private String buildQuery(String text) {
		StringBuilder sql = new StringBuilder();
		sql.append("SELECT * FROM persona WHERE ");
		for (int i = 0; i < TEXT_FIELDS.length; i++) {
			if (i > 0) sql.append(" OR ");
			sql
				.append(TEXT_FIELDS[i])
				.append(" LIKE '%")
				.append(escapeLike(text))
				.append("%'");
		}
		return sql.toString();
	}

	private String escapeLike(String s) {
		return s.replace("'", "''").replace("\\", "\\\\");
	}
}
