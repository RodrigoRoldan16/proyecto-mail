package org.example;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/** Registro simple de auditoría: access.log y error.log en el directorio logs. */
public final class Log {

    private static final Path DIRECTORY = Path.of("logs");
    private static final DateTimeFormatter TIME =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private Log() {}

    public static synchronized void info(String message) {
        write("access.log", "INFO  ", message);
    }

    /** Eventos de conexión: iniciando, conectado, error, cierre. */
    public static synchronized void connection(String message) {
        write("access.log", "INFO  ", "[CONEXION] " + message);
    }

    /** Errores de conexión, además del detalle en error.log. */
    public static synchronized void connectionError(String message, Throwable error) {
        error("[CONEXION] " + message, error);
    }

    /** Llamadas y resultados del analizador de mensajes. */
    public static synchronized void analyzer(String message) {
        write("access.log", "INFO  ", "[ANALIZADOR] " + message);
    }

    /** Errores de sintaxis o de ejecución del analizador. */
    public static synchronized void analyzerError(String message) {
        error("[ANALIZADOR] " + message);
    }

    /** Enmascara correos, números largos, parámetros y secretos antes de loguear. */
    public static String redact(String value) {
        return Redaction.all(value);
    }

    private static synchronized void write(String file, String level, String message) {
        String line = timestamp() + " " + level + message;
        if ("ERROR".equals(level.trim())) {
            System.err.println(line);
            append("error.log", line);
        } else {
            System.out.println(line);
            append(file, line);
        }
    }

    public static synchronized void error(String message) {
        error(message, null);
    }

    public static synchronized void error(String message, Throwable error) {
        String line = timestamp() + " ERROR " + message +
            (error == null ? "" : " | " + error);
        System.err.println(line);
        append("error.log", line);
        if (error != null) {
            StringBuilder trace = new StringBuilder();
            for (StackTraceElement element : error.getStackTrace()) {
                trace.append("\n    at ").append(element);
            }
            append("error.log", timestamp() + " ERROR " + trace);
        }
    }

    private static String timestamp() {
        return LocalDateTime.now().format(TIME);
    }

    private static void append(String filename, String line) {
        try {
            Files.createDirectories(DIRECTORY);
            Files.writeString(
                DIRECTORY.resolve(filename),
                line + System.lineSeparator(),
                StandardOpenOption.CREATE,
                StandardOpenOption.APPEND
            );
        } catch (IOException e) {
            System.err.println("[!] No se pudo escribir en logs/" + filename + ": " + e);
        }
    }
}
