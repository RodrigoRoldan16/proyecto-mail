package org.example;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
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

    /** Resultado de un comando: página HTML y archivos a adjuntar. */
    public record CommandResult(String html, List<SMTPSend.Attachment> attachments) {

        public CommandResult {
            attachments = attachments == null ? List.of() : List.copyOf(attachments);
        }

        /** Resultado sin adjuntos, para los handlers habituales. */
        public static CommandResult of(String html) {
            return new CommandResult(html, List.of());
        }
    }

    /** Handler que produce, además del HTML, uno o más adjuntos. */
    @FunctionalInterface
    public interface AttachmentHandler {
        CommandResult handle(ParsedCommand command, DataBase db) throws Exception;
    }

    /** Metadatos de un comando: categoría, uso y descripción para la ayuda. */
    public record CommandInfo(
        String name, String usage, String description, String category,
        CommandHandler handler, AttachmentHandler attachmentHandler
    ) {}

    private static final String DEFAULT_CATEGORY = "General";
    private final Map<String, CommandInfo> commands = new LinkedHashMap<>();

    /** Registra un comando sin metadatos de ayuda. */
    public CommandDispatcher register(String name, CommandHandler handler) {
        return register(name, DEFAULT_CATEGORY, null, null, handler);
    }

    /**
     * Registra un comando con su uso y descripción (no distingue
     * mayúsculas/minúsculas). La ayuda se genera con estos datos.
     */
    public CommandDispatcher register(
        String name, String usage, String description, CommandHandler handler
    ) {
        return register(name, DEFAULT_CATEGORY, usage, description, handler);
    }

    /** Registra un comando indicando la categoría bajo la que aparece en la ayuda. */
    public CommandDispatcher register(
        String name, String category, String usage, String description,
        CommandHandler handler
    ) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("El nombre del comando no puede estar vacío");
        }
        if (handler == null) {
            throw new IllegalArgumentException("El handler no puede ser nulo");
        }
        String key = name.trim().toUpperCase(Locale.ROOT);
        commands.put(key, new CommandInfo(
            key,
            usage == null || usage.isBlank() ? key : usage.trim(),
            description == null ? "" : description.trim(),
            category == null || category.isBlank() ? DEFAULT_CATEGORY : category.trim(),
            handler,
            null
        ));
        return this;
    }

    /** Registra un comando que responde con HTML y adjuntos (por ejemplo, CSV). */
    public CommandDispatcher registerWithAttachment(
        String name, String usage, String description, AttachmentHandler handler
    ) {
        return registerWithAttachment(name, DEFAULT_CATEGORY, usage, description, handler);
    }

    /** Registra un comando con adjuntos dentro de una categoría de la ayuda. */
    public CommandDispatcher registerWithAttachment(
        String name, String category, String usage, String description,
        AttachmentHandler handler
    ) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("El nombre del comando no puede estar vacío");
        }
        if (handler == null) {
            throw new IllegalArgumentException("El handler no puede ser nulo");
        }
        String key = name.trim().toUpperCase(Locale.ROOT);
        commands.put(key, new CommandInfo(
            key,
            usage == null || usage.isBlank() ? key : usage.trim(),
            description == null ? "" : description.trim(),
            category == null || category.isBlank() ? DEFAULT_CATEGORY : category.trim(),
            null,
            handler
        ));
        return this;
    }

    /** Nombres de comandos registrados, en orden de registro. */
    public Set<String> commandNames() {
        return Collections.unmodifiableSet(commands.keySet());
    }

    /**
     * Parsea el asunto, ejecuta el handler correspondiente y devuelve
     * la página HTML completa que se enviará como respuesta.
     */
    public String dispatch(String subject, DataBase db) {
        return dispatchWithResult(subject, db).html();
    }

    /** Igual que {@link #dispatch(String, DataBase)} pero conserva los adjuntos. */
    public CommandResult dispatchWithResult(String subject, DataBase db) {
        Log.analyzer("Analizando asunto (" +
            (subject == null ? 0 : subject.length()) + " caracteres)");
        try {
            ParsedCommand command = CommandParser.parse(subject);
            Log.analyzer(
                "Comando detectado: " + command.name() +
                " | parámetros: " + command.paramCount()
            );
            CommandInfo info = commands.get(
                command.name().toUpperCase(Locale.ROOT)
            );
            if (info == null) {
                Log.analyzer("Comando no registrado: " + command.name());
                return CommandResult.of(HtmlBuilder.page(
                    "Comando desconocido",
                    HtmlBuilder.error(
                        "El comando \"" + command.name() + "\" no está registrado"
                    ) + helpBody()
                ));
            }
            CommandResult result;
            long start = System.nanoTime();
            try {
                if (info.attachmentHandler() != null) {
                    result = info.attachmentHandler().handle(command, db);
                } else {
                    String body = info.handler().handle(command, db);
                    result = CommandResult.of(body == null ? "" : body);
                }
            } catch (IllegalArgumentException e) {
                Log.analyzerError(Log.redact(
                    "Validación fallida en " + command.name() + ": " + e.getMessage()
                ));
                return CommandResult.of(HtmlBuilder.page(
                    "Error de validación",
                    HtmlBuilder.error(e.getMessage())
                ));
            } catch (Exception e) {
                Log.analyzerError(Log.redact(
                    "Error al ejecutar " + command.name() + ": " + e.getMessage()
                ));
                return CommandResult.of(HtmlBuilder.page(
                    "Error de ejecución",
                    HtmlBuilder.error(
                        "No se pudo ejecutar " + command.name() +
                        ". Revisa los logs del sistema."
                    )
                ));
            }
            long millis = (System.nanoTime() - start) / 1_000_000;
            Log.analyzer(
                "Comando " + command.name() + " ejecutado en " + millis + " ms"
            );
            if (result == null) {
                result = CommandResult.of("");
            }
            return new CommandResult(
                HtmlBuilder.page(command.name(), result.html()),
                result.attachments()
            );
        } catch (CommandParser.ParseException | Lexer.LexException e) {
            Log.analyzerError(Log.redact(
                "Formato de asunto inválido: " + subject + " → " + e.getMessage()
            ));
            return CommandResult.of(HtmlBuilder.page(
                "Error de sintaxis",
                HtmlBuilder.error("Formato inválido: " + e.getMessage()) + helpBody()
            ));
        }
    }

    /** Página de ayuda generada automáticamente desde el registro. */
    public String help() {
        return HtmlBuilder.page("Ayuda - Comandos disponibles", helpBody());
    }

    /** Fragmento de ayuda para usar dentro del cuerpo de cualquier respuesta. */
    public String helpBody() {
        if (commands.isEmpty()) {
            return HtmlBuilder.info(
                "No hay comandos registrados. Regístralos con dispatcher.register(...)."
            );
        }
        StringBuilder body = new StringBuilder();
        body.append("<p>Escribe el comando en el <strong>asunto</strong> del correo, ")
            .append("con los parámetros entre corchetes y comillas dobles. ")
            .append("Ejemplo: <code>LISESP[\"*\"]</code>.</p>\n");
        body.append("<p><strong>Pulsa un comando</strong> para abrir un correo ")
            .append("con el asunto ya rellenado. Para ver el detalle de uno, ")
            .append("envía AYUDA[\"COMANDO\"].</p>\n");

        Map<String, List<CommandInfo>> grouped = new LinkedHashMap<>();
        for (CommandInfo info : commands.values()) {
            grouped.computeIfAbsent(info.category(), key -> new ArrayList<>()).add(info);
        }
        for (Map.Entry<String, List<CommandInfo>> category : grouped.entrySet()) {
            body.append("<h3>").append(HtmlBuilder.escapeHtml(category.getKey()))
                .append("</h3>\n");
            body.append("<table>\n<thead><tr><th>Comando</th><th>Uso</th>")
                .append("<th>Descripción</th></tr></thead>\n<tbody>\n");
            for (CommandInfo info : category.getValue()) {
                body.append("<tr><td>")
                    .append(HtmlBuilder.commandLink(info.usage(), info.name()))
                    .append("</td><td>")
                    .append(HtmlBuilder.commandLink(info.usage()))
                    .append("</td><td>")
                    .append(HtmlBuilder.escapeHtml(info.description()))
                    .append("</td></tr>\n");
            }
            body.append("</tbody>\n</table>\n");
        }
        return body.toString();
    }

    /**
     * Detalle de un comando concreto. Si no existe, devuelve un error con
     * los nombres disponibles.
     */
    public String helpFor(String name) {
        if (name == null || name.isBlank() || "*".equals(name.trim())) {
            return helpBody();
        }
        CommandInfo info = commands.get(name.trim().toUpperCase(Locale.ROOT));
        if (info == null) {
            return HtmlBuilder.error(
                "El comando \"" + name.trim() + "\" no existe"
            ) + helpBody();
        }
        StringBuilder body = new StringBuilder();
        body.append("<h3>").append(HtmlBuilder.escapeHtml(info.name())).append("</h3>\n");
        body.append("<table>\n")
            .append("<tr><th>Categoría</th><td>")
            .append(HtmlBuilder.escapeHtml(info.category())).append("</td></tr>\n")
            .append("<tr><th>Uso</th><td>")
            .append(HtmlBuilder.commandLink(info.usage())).append("</td></tr>\n")
            .append("<tr><th>Descripción</th><td>")
            .append(HtmlBuilder.escapeHtml(info.description())).append("</td></tr>\n")
            .append("</table>\n");
        return body.append(HtmlBuilder.info(
            "Envía AYUDA[\"*\"] para ver todos los comandos."
        )).toString();
    }
}
