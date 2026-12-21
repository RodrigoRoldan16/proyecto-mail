package org.example;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.util.Base64;
import java.util.Locale;

/**
 * Orquestador del ciclo: POP3 → parseo/despacho → SMTP → espera → repetir.
 * No contiene comandos: delega todo en {@link CommandDispatcher}.
 */
public class MailProcessor {

    private final Config config;
    private final CommandDispatcher dispatcher;
    private final DataBase db;

    public MailProcessor(Config config, CommandDispatcher dispatcher) {
        this.config = config;
        this.dispatcher = dispatcher;
        this.db = new DataBase(config);
    }

    /** Ciclo continuo con reconexión automática ante errores. */
    public void start() {
        try {
            db.connect();
        } catch (Exception e) {
            Log.error("No se pudo conectar a la base de datos", e);
            return;
        }
        Runtime.getRuntime().addShutdownHook(new Thread(db::close));

        while (!Thread.currentThread().isInterrupted()) {
            try {
                runOnce();
                Thread.sleep(config.pollIntervalMillis);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (Exception e) {
                Log.error("Error en el ciclo de procesamiento", e);
                try {
                    Thread.sleep(config.pollIntervalMillis);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }
        db.close();
    }

    /** Procesa un lote completo de correos (útil también con cron: App --once). */
    public void runOnce() throws Exception {
        if (!db.isConnected()) db.connect();
        POP3 pop = new POP3(config);
        try {
            pop.connect();
            for (int id : pop.fetchMessageIds()) {
                try {
                    processMessage(pop, id);
                } catch (Exception e) {
                    Log.error("Error al procesar el mensaje " + id, e);
                }
            }
        } finally {
            try {
                pop.disconnect();
            } catch (IOException e) {
                Log.error("Error al cerrar la sesión POP3", e);
            }
        }
    }

    private void processMessage(POP3 pop, int id) throws IOException {
        String raw = pop.getMessageContent(id);
        if (raw == null) return;

        // El mensaje ya se leyó: se marca para borrar de inmediato,
        // aunque el envío de la respuesta falle.
        try {
            pop.deleteMessage(id);
            Log.analyzer("Mensaje " + id + " marcado para borrado tras su lectura");
        } catch (IOException e) {
            Log.error("No se pudo marcar para borrar el mensaje " + id, e);
        }

        String from = header(raw, "From:");
        String subject = header(raw, "Subject:");
        if (from == null || subject == null) {
            Log.error("Mensaje " + id + " sin From o Subject; se omite");
            return;
        }

        Log.analyzer(Log.redact(
            "Llamada al analizador de mensajes [mensaje " + id + "] " +
            "from=" + extractAddress(from) + " | asunto=" + subject
        ));
        CommandDispatcher.CommandResult result = dispatcher.dispatchWithResult(subject, db);
        String response = result.html();
        Log.analyzer(Log.redact(
            "Respuesta del analizador [mensaje " + id + "] para " +
            extractAddress(from) + " (" + response.length() + " caracteres, " +
            result.attachments().size() + " adjunto(s))"
        ));

        SMTPSend smtp = new SMTPSend(config);
        String recipient = extractAddress(from);
        if (result.attachments().isEmpty()) {
            smtp.send(config.fromAddress, recipient, "RE: " + subject, response);
        } else {
            smtp.sendWithAttachment(
                config.fromAddress, recipient, "RE: " + subject, response,
                result.attachments()
            );
        }
    }

    /** Extrae un cabecar (con plegado RFC 5322) y decodifica RFC 2047. */
    public static String header(String rawMessage, String name) {
        if (rawMessage == null) return null;
        String prefix = name.toLowerCase(Locale.ROOT);
        String[] lines = rawMessage.split("\\R", -1);
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            if (!line.toLowerCase(Locale.ROOT).startsWith(prefix)) continue;
            StringBuilder value = new StringBuilder(line.substring(name.length()).trim());
            while (i + 1 < lines.length && isFolded(lines[i + 1])) {
                value.append(' ').append(lines[++i].trim());
            }
            if (!value.isEmpty()) return decodeRFC2047(value.toString());
        }
        return null;
    }

    private static boolean isFolded(String line) {
        return !line.isBlank() && (line.charAt(0) == ' ' || line.charAt(0) == '\t');
    }

    /** Extrae la dirección de un cabecar tipo "Nombre &lt;correo@dominio&gt;". */
    public static String extractAddress(String headerValue) {
        if (headerValue == null) return "";
        int lt = headerValue.indexOf('<');
        int gt = headerValue.indexOf('>', lt + 1);
        return lt >= 0 && gt > lt
            ? headerValue.substring(lt + 1, gt).trim()
            : headerValue.trim();
    }

    /** Decodifica palabras codificadas RFC 2047 en asuntos (B y Q). */
    public static String decodeRFC2047(String text) {
        StringBuilder result = new StringBuilder();
        int i = 0;
        while (i < text.length()) {
            int start = text.indexOf("=?", i);
            if (start == -1) {
                result.append(text.substring(i));
                break;
            }
            result.append(text.substring(i, start));
            int end = text.indexOf("?=", start + 2);
            if (end == -1) {
                result.append(text.substring(start));
                break;
            }
            result.append(decodeEncodedWord(text.substring(start, end + 2)));
            i = end + 2;
            // RFC 2047: el espacio entre palabras codificadas consecutivas se ignora.
            while (i < text.length() && Character.isWhitespace(text.charAt(i)) &&
                text.startsWith("=?", i + 1)) {
                i++;
            }
        }
        return result.toString();
    }

    private static String decodeEncodedWord(String word) {
        try {
            String[] parts = word.substring(2, word.length() - 2).split("\\?");
            if (parts.length < 3) return word;
            String encoding = parts[1].toUpperCase(Locale.ROOT);
            byte[] bytes = "B".equals(encoding)
                ? Base64.getDecoder().decode(parts[2])
                : decodeQuotedPrintable(parts[2]);
            return new String(bytes, Charset.forName(parts[0]));
        } catch (Exception e) {
            return word;
        }
    }

    private static byte[] decodeQuotedPrintable(String text) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '_') {
                bytes.write(' ');
            } else if (c == '=' && i + 2 < text.length()) {
                int high = Character.digit(text.charAt(i + 1), 16);
                int low = Character.digit(text.charAt(i + 2), 16);
                if (high >= 0 && low >= 0) {
                    bytes.write((high << 4) | low);
                    i += 2;
                } else {
                    bytes.write(c);
                }
            } else {
                bytes.write(c);
            }
        }
        return bytes.toByteArray();
    }
}
