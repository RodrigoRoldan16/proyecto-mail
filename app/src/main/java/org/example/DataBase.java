package org.example;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * Acceso genérico a PostgreSQL mediante sentencias preparadas.
 * No contiene SQL de ningún sistema: las consultas las aporta cada handler.
 */
public class DataBase {

    private final String url;
    private final String user;
    private final String password;
    private Connection connection;

    public DataBase(Config config) {
        this(config, null);
    }

    /** Constructor de paquete para pruebas con una conexión controlada. */
    DataBase(Config config, Connection connection) {
        this.url = config.dbUrl;
        this.user = config.dbUser;
        this.password = config.dbPassword;
        this.connection = connection;
    }

    public void connect() throws SQLException {
        Log.connection(
            "Conectando a PostgreSQL en " + url + " (usuario " + user + ") ..."
        );
        try {
            connection = DriverManager.getConnection(url, user, password);
            Log.connection("Conexión exitosa a PostgreSQL (" + url + ")");
        } catch (SQLException e) {
            Log.connectionError(
                "Error al conectar a PostgreSQL (" + url + "): " + e.getMessage(), e
            );
            throw e;
        }
    }

    public boolean isConnected() {
        try {
            return connection != null && !connection.isClosed();
        } catch (SQLException e) {
            return false;
        }
    }

    /**
     * Ejecuta un SELECT con parámetros ligados (?).
     * Ejemplo: query("SELECT id, nombre FROM persona WHERE id = ?", id)
     */
    public SqlResult query(String sql, Object... params) throws SQLException {
        ensureConnected();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            bind(statement, params);
            try (ResultSet resultSet = statement.executeQuery()) {
                return read(resultSet);
            }
        }
    }

    /** Ejecuta INSERT/UPDATE/DELETE con parámetros ligados y devuelve filas afectadas. */
    public int update(String sql, Object... params) throws SQLException {
        ensureConnected();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            bind(statement, params);
            return statement.executeUpdate();
        }
    }

    /** Trabajo que se ejecuta dentro de una transacción sobre la misma conexión. */
    @FunctionalInterface
    public interface SqlFunction<T> {
        T apply() throws SQLException;
    }

    /**
     * Ejecuta {@code work} en una transacción sobre la misma conexión: confirma
     * siempre al terminar, incluso si la conexión llegó con {@code autoCommit=false},
     * y revierte ante SQLException, RuntimeException o Error. Restaura el modo
     * autoCommit original sin enmascarar el error que originó el rollback.
     */
    public <T> T transaction(SqlFunction<T> work) throws SQLException {
        ensureConnected();
        boolean autoCommit = connection.getAutoCommit();
        if (autoCommit) connection.setAutoCommit(false);
        Throwable failure = null;
        try {
            T result = work.apply();
            connection.commit();
            return result;
        } catch (SQLException | RuntimeException | Error e) {
            failure = e;
            try {
                connection.rollback();
            } catch (SQLException rollbackError) {
                e.addSuppressed(rollbackError);
            }
            throw e;
        } finally {
            if (autoCommit) {
                try {
                    connection.setAutoCommit(true);
                } catch (SQLException restoreError) {
                    if (failure == null) throw restoreError;
                    failure.addSuppressed(restoreError);
                }
            }
        }
    }

    private void bind(PreparedStatement statement, Object... params) throws SQLException {
        for (int i = 0; i < params.length; i++) {
            statement.setObject(i + 1, params[i]);
        }
    }

    private SqlResult read(ResultSet resultSet) throws SQLException {
        ResultSetMetaData meta = resultSet.getMetaData();
        int columnCount = meta.getColumnCount();
        List<String> columns = new ArrayList<>(columnCount);
        for (int i = 1; i <= columnCount; i++) {
            columns.add(meta.getColumnLabel(i));
        }
        List<List<String>> rows = new ArrayList<>();
        while (resultSet.next()) {
            List<String> row = new ArrayList<>(columnCount);
            for (int i = 1; i <= columnCount; i++) {
                String value = resultSet.getString(i);
                row.add(value == null ? "" : value);
            }
            rows.add(row);
        }
        return new SqlResult(columns, rows);
    }

    private void ensureConnected() throws SQLException {
        if (!isConnected()) {
            throw new SQLException("No hay conexión a la base de datos");
        }
    }

    public void close() {
        try {
            if (connection != null && !connection.isClosed()) {
                connection.close();
                Log.connection("Conexión a PostgreSQL cerrada");
            }
        } catch (SQLException e) {
            Log.error("Error al cerrar la conexión", e);
        }
    }
}
