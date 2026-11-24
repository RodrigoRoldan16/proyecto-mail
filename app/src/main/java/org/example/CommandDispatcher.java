package org.example;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Registro de comandos y punto de entrada de ejecución.
 *
 * <p>Arranca vacío: cada sistema registra aquí sus comandos con
 * {@link #register(String, CommandHandler)}. Toda la estructura de
 * correo, parseo, ejecución y respuesta ya está resuelta.</p>
 */
public final class CommandDispatcher {

    private final Map<String, CommandHandler> handlers = new LinkedHashMap<>();

    /** Registra un comando (no distingue mayúsculas/minúsculas). */
    public CommandDispatcher register(String name, CommandHandler handler) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("El nombre del comando no puede estar vacío");
        }
        if (handler == null) {
            throw new IllegalArgumentException("El handler no puede ser nulo");
        }
        handlers.put(name.trim().toUpperCase(Locale.ROOT), handler);
        return this;
    }

    /** Nombres de comandos registrados, en orden de registro. */
    public Set<String> commandNames() {
        return Collections.unmodifiableSet(handlers.keySet());
    }

    /**
     * Parsea el asunto, ejecuta el handler correspondiente y devuelve
     * la página HTML completa que se enviará como respuesta.
     */
    public String dispatch(String subject, DataBase db) {
        Log.analyzer("Analizando asunto: " + subject);
        try {
            ParsedCommand command = CommandParser.parse(subject);
            Log.analyzer(
                "Comando detectado: " + command.name() +
                " | parámetros: " + command.paramCount()
            );
            CommandHandler handler = handlers.get(
                command.name().toUpperCase(Locale.ROOT)
            );
            if (handler == null) {
                Log.analyzer("Comando no registrado: " + command.name());
                return HtmlBuilder.page(
                    "Comando desconocido",
                    HtmlBuilder.error(
                        "El comando \"" + command.name() + "\" no está registrado"
                    ) + helpBody()
                );
            }
            String body;
            long start = System.nanoTime();
            try {
                body = handler.handle(command, db);
            } catch (IllegalArgumentException e) {
                Log.analyzerError(
                    "Validación fallida en " + command.name() + ": " + e.getMessage()
                );
                return HtmlBuilder.page(
                    "Error de validación",
                    HtmlBuilder.error(e.getMessage())
                );
            } catch (Exception e) {
                Log.analyzerError(
                    "Error al ejecutar " + command.name() + ": " + e.getMessage()
                );
                return HtmlBuilder.page(
                    "Error de ejecución",
                    HtmlBuilder.error(
                        "No se pudo ejecutar " + command.name() + ": " + e.getMessage()
                    )
                );
            }
            long millis = (System.nanoTime() - start) / 1_000_000;
            Log.analyzer(
                "Comando " + command.name() + " ejecutado en " + millis + " ms"
            );
            return HtmlBuilder.page(command.name(), body == null ? "" : body);
        } catch (CommandParser.ParseException | Lexer.LexException e) {
            Log.analyzerError(
                "Formato de asunto inválido: " + subject + " → " + e.getMessage()
            );
            return HtmlBuilder.page(
                "Error de sintaxis",
                HtmlBuilder.error("Formato inválido: " + e.getMessage()) + helpBody()
            );
        }
    }

    /** Página de ayuda generada automáticamente desde el registro. */
    public String help() {
        return HtmlBuilder.page("Ayuda - Comandos disponibles", helpBody());
    }

    /** Fragmento de ayuda para usar dentro del cuerpo de cualquier respuesta. */
    public String helpBody() {
        if (handlers.isEmpty()) {
            return HtmlBuilder.info(
                "No hay comandos registrados. Regístralos con dispatcher.register(...)."
            );
        }
        StringBuilder body = new StringBuilder("<h3>Comandos disponibles</h3>\n<ul>\n");
        for (String name : handlers.keySet()) {
            body.append("<li><code>").append(HtmlBuilder.escapeHtml(name))
                .append("[\"param1\",\"param2\",...]</code></li>\n");
        }
        return body.append("</ul>\n").toString();
    }
}
