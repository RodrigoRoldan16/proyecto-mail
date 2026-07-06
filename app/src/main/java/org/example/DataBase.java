package org.example;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.ResultSet;

public class DataBase {

    private Connection conexion;
    private String url = "jdbc:postgresql://mail.tecnoweb.org.bo:5432/db_agenda";
    private String usuario = "agenda";
    private String contrasena = "agendaagenda";

    public DataBase() {}

    public void connect() {
        try {
            conexion = DriverManager.getConnection(url, usuario, contrasena);
            System.out.println("Conexión exitosa a PostgreSQL");
        } catch (SQLException e) {
            System.err.println("Error de conexión: " + e.getMessage());
        }
    }

    public void executeSQL(String sql) {
        if (conexion == null) {
            System.out.println("No hay conexión a la base de datos");
            return;
        }

        try (Statement stmt = conexion.createStatement()) {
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

    public String executeSQLWithResult(String sql) {
        if (conexion == null) {
            return "[!]: No hay conexión a la base de datos";
        }
        StringBuilder result = new StringBuilder();
        try (Statement stmt = conexion.createStatement()) {
            boolean isQuery = sql.trim().toUpperCase().startsWith("SELECT");
            if (isQuery) {
                ResultSet rs = stmt.executeQuery(sql);
                int columnCount = rs.getMetaData().getColumnCount();
                while (rs.next()) {
                    StringBuilder row = new StringBuilder();
                    for (int i = 1; i <= columnCount; i++) {
                        row.append(rs.getString(i)).append(" | ");
                    }
                    result.append(row).append("\n");
                }
                rs.close();
                if (result.length() == 0) result.append("(sin resultados)\n");
            } else {
                int affected = stmt.executeUpdate(sql);
                result.append("Filas afectadas: ").append(affected).append("\n");
            }
        } catch (SQLException e) {
            return "Error SQL: " + e.getMessage();
        }
        return result.toString();
    }

    public static String sanitize(String s) {
        return s.replace("'", "''").replace("\\", "\\\\");
    }

    public void close() {
        try {
            if (conexion != null) {
                conexion.close();
                System.out.println("Conexión cerrada");
            }
        } catch (SQLException e) {
            System.err.println("Error al cerrar conexión: " + e.getMessage());
        }
    }
}
