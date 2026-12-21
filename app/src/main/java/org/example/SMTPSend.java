package org.example;

import java.io.IOException;
import java.util.Base64;
import java.util.List;

/** Cliente SMTP genérico: envía HTML UTF-8 y, opcionalmente, adjuntos. */
public class SMTPSend {

    private final Config config;
    private final SocketServer server;
    private boolean finished;

    public SMTPSend(Config config) {
        this.config = config;
        this.server = new SocketServer(config.mailHost, config.smtpPort);
    }

    /** Envía un correo HTML simple. El cuerpo se divide por líneas (máx. 998 chars). */
    public void send(String from, String to, String subject, String body)
        throws IOException {
        try {
            Log.info(Log.redact(
                "Enviando correo de " + from + " a " + to + " | asunto: " + subject
            ));
            sendEnvelope(from, to);
            server.executeCommand("Subject: " + header(subject));
            server.executeCommand("MIME-Version: 1.0");
            server.executeCommand("Content-Type: text/html; charset=UTF-8");
            server.executeCommand("Content-Transfer-Encoding: 8bit");
            server.executeCommand("");
            sendBody(body);
            finish();
            Log.info("Correo enviado a " + to);
        } finally {
            close();
        }
    }

    /** Envía un correo multipart con cuerpo HTML y adjuntos codificados en base64. */
    public void sendWithAttachment(
        String from, String to, String subject, String body,
        List<Attachment> attachments
    ) throws IOException {
        try {
            Log.info(Log.redact("Enviando correo con adjuntos de " + from + " a " + to +
                " | asunto: " + subject));
            String boundary = "===" + System.currentTimeMillis() + "===";
            sendEnvelope(from, to);
            server.executeCommand("Subject: " + header(subject));
            server.executeCommand("MIME-Version: 1.0");
            server.executeCommand(
                "Content-Type: multipart/mixed; boundary=\"" + boundary + "\""
            );
            server.executeCommand("");
            server.executeCommand("--" + boundary);
            server.executeCommand("Content-Type: text/html; charset=UTF-8");
            server.executeCommand("Content-Transfer-Encoding: 8bit");
            server.executeCommand("");
            sendBody(body);
            for (Attachment attachment : attachments) {
                server.executeCommand("--" + boundary);
                server.executeCommand("Content-Type: " + attachment.mimeType());
                server.executeCommand(
                    "Content-Disposition: attachment; filename=\"" +
                    header(attachment.filename()) + "\""
                );
                server.executeCommand("Content-Transfer-Encoding: base64");
                server.executeCommand("");
                String encoded = Base64.getMimeEncoder().encodeToString(attachment.data());
                for (int i = 0; i < encoded.length(); i += 76) {
                    server.writeLine(encoded.substring(i, Math.min(i + 76, encoded.length())));
                }
            }
            server.executeCommand("--" + boundary + "--");
            finish();
            Log.info("Correo con " + attachments.size() + " adjunto(s) enviado a " + to);
        } finally {
            close();
        }
    }

    /** EHLO → MAIL FROM (8BITMIME) → RCPT TO → DATA. */
    private void sendEnvelope(String from, String to) throws IOException {
        server.executeCommand("EHLO localhost");
        String hello = server.readSmtpResponse();
        if (!hello.startsWith("250")) {
            throw new IOException("SMTP rechazó EHLO: " + hello.strip());
        }
        expect(server.command("MAIL FROM:<" + header(from) + "> BODY=8BITMIME"), 250, "MAIL FROM");
        expect(server.command("RCPT TO:<" + header(to) + ">"), 250, "RCPT TO");
        expect(server.command("DATA"), 354, "DATA");
    }

    private void sendBody(String body) throws IOException {
        for (String line : body.split("\\R", -1)) {
            server.writeLine(dotEscape(line));
        }
        server.executeCommand(".");
    }

    private void finish() throws IOException {
        expect(server.readLine(), 250, "fin de DATA");
        server.executeCommand("QUIT");
        finished = true;
    }

    private void expect(String response, int code, String stage) throws IOException {
        if (response == null || !response.startsWith(Integer.toString(code))) {
            throw new IOException("SMTP rechazó " + stage + ": " + response);
        }
    }

    /** Dot-stuffing SMTP: las líneas que empiezan con "." reciben otro ".". */
    private String dotEscape(String line) {
        return line.startsWith(".") ? "." + line : line;
    }

    /** Evita inyección de cabeceras mediante caracteres de control en Subject/From/To. */
    private String header(String value) {
        if (value == null) return "";
        StringBuilder clean = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c >= 0x20 && c != 0x7f) clean.append(c);
        }
        return clean.toString();
    }

    /** Cierra la conexión (DataOutputStream no queda abierta). */
    public void close() {
        if (!finished) {
            try { server.command("QUIT"); } catch (IOException ignored) { /* conexión caída */ }
        }
        server.close();
    }

    public record Attachment(String filename, String mimeType, byte[] data) {}
}
