package org.example;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/** Registro simple de auditoría: access.log y error.log en el directoriologs. */
public final class Log {

    private static final Path DIRECTORY = Path.of("logs");
    private static final DateTimeFormatter TIME =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private Log() {}

    public static synchronized void info(String message) {
        String line = timestamp() + " INFO  " + message;
        System.out.println(line);
        append("access.log", line);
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
