package org.example;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Envoltorio ligero para PostgreSQL (base de datos de tesis).
 * Provee ejecucion de consultas que devuelve texto separado por pipes para
 * conversion facil a tabla HTML.
 */
public class DataBase {

	private Connection connection;
	private final String url =
		"jdbc:postgresql://softproject.qzz.io:5432/repofichdb";
	private final String user = "postgres";
	private final String password = "Admin123#";

	/** Abre una conexion a la base de datos. Debe llamarse antes de cualquier consulta. */
	public void connect() {
		try {
			connection = DriverManager.getConnection(url, user, password);
			System.out.println("Conexion exitosa a PostgreSQL");
		} catch (SQLException e) {
			System.err.println("Error de conexion: " + e.getMessage());
		}
	}

	/** Ejecuta SQL e imprime resultados en stdout (para depuracion). */
	public void executeSQL(String sql) {
		if (connection == null) {
			System.out.println("No hay conexion a la base de datos");
			return;
		}

		try (Statement stmt = connection.createStatement()) {
			boolean isQuery = sql.trim().toUpperCase().startsWith("SELECT");
			if (isQuery) {
				ResultSet rs = stmt.executeQuery(sql);
				System.out.println("Resultado de la consulta:");
				int columnCount = rs.getMetaData().getColumnCount();
				while (rs.next()) {
					StringBuilder row = new StringBuilder();
					for (int i = 1; i <= columnCount; i++) {
						row.append(rs.getString(i)).append(" | ");
					}
					System.out.println(row);
				}
				rs.close();
			} else {
				int affected = stmt.executeUpdate(sql);
				System.out.println("Filas afectadas: " + affected);
			}
		} catch (SQLException e) {
			System.err.println("Error al ejecutar SQL: " + e.getMessage());
		}
	}

	/**
	 * Ejecuta SQL y devuelve resultados como texto separado por pipes.
	 * La primera linea contiene los encabezados de columna; las siguientes son filas.
	 */
	public String executeSQLWithResult(String sql) {
		if (connection == null) {
			return "Error: No hay conexion a la base de datos";
		}
		StringBuilder result = new StringBuilder();
		try (Statement stmt = connection.createStatement()) {
			boolean isQuery = sql.trim().toUpperCase().startsWith("SELECT");
			if (isQuery) {
				ResultSet rs = stmt.executeQuery(sql);
				int columnCount = rs.getMetaData().getColumnCount();
				// Fila de encabezados
				for (int i = 1; i <= columnCount; i++) {
					result.append(rs.getMetaData().getColumnName(i));
					if (i < columnCount) result.append(" | ");
				}
				result.append("\n");
				// Filas de datos
				while (rs.next()) {
					for (int i = 1; i <= columnCount; i++) {
						String val = rs.getString(i);
						result.append(val != null ? val : "");
						if (i < columnCount) result.append(" | ");
					}
					result.append("\n");
				}
				rs.close();
				if (result.toString().strip().isEmpty()) {
					result = new StringBuilder("(sin resultados)\n");
				}
			} else {
				int affected = stmt.executeUpdate(sql);
				result
					.append("Filas afectadas: ")
					.append(affected)
					.append("\n");
			}
		} catch (SQLException e) {
			return "Error SQL: " + e.getMessage();
		}
		return result.toString();
	}

	/** Escape SQL basico: duplica comillas simples y backslashes. */
	public static String sanitize(String s) {
		return s.replace("'", "''").replace("\\", "\\\\");
	}

	/** Cierra la conexion a la base de datos. */
	public void close() {
		try {
			if (connection != null) {
				connection.close();
				System.out.println("Conexion cerrada");
			}
		} catch (SQLException e) {
			System.err.println("Error al cerrar conexion: " + e.getMessage());
		}
	}
}
