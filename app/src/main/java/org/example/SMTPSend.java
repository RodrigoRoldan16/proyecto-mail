package org.example;

import java.util.Base64;
import java.util.List;

/**
 * Cliente SMTP que envia correos HTML con adjuntos opcionales.
 * Usa EHLO + BODY=8BITMIME para soporte correcto de UTF-8.
 */
public class SMTPSend {

    private final SocketServer server;

    public SMTPSend() {
        server = new SocketServer(25);
    }

    /**
     * Envia un correo HTML simple.
     * El cuerpo se divide por \n para que cada linea no supere el limite SMTP de 998 caracteres.
     */
    public void send(String from, String to, String subject, String body) {
        sendEnvelope(from, to);
        server.executeCommand("Subject: " + subject);
        server.executeCommand("MIME-Version: 1.0");
        server.executeCommand("Content-Type: text/html; charset=UTF-8");
        server.executeCommand("Content-Transfer-Encoding: 8bit");
        server.executeCommand("");
        for (String line : body.split("\n")) {
            server.executeCommand(dotEscape(line));
        }
        server.executeCommand(".");
        server.executeCommand("QUIT");
        System.out.println("[#]: Correo enviado a " + to);
    }

    /**
     * Envia un correo multipart con cuerpo HTML y archivos adjuntos.
     * Los adjuntos se codifican en base64.
     */
    public void sendWithAttachment(String from, String to, String subject,
            String body, List<Attachment> attachments) {
        String boundary = "===" + System.currentTimeMillis() + "===";

        sendEnvelope(from, to);
        server.executeCommand("Subject: " + subject);
        server.executeCommand("MIME-Version: 1.0");
        server.executeCommand("Content-Type: multipart/mixed; boundary=\"" + boundary + "\"");
        server.executeCommand("");
        server.executeCommand("--" + boundary);
        server.executeCommand("Content-Type: text/html; charset=UTF-8");
        server.executeCommand("Content-Transfer-Encoding: 8bit");
        server.executeCommand("");
        for (String line : body.split("\n")) {
            server.executeCommand(dotEscape(line));
        }
        for (Attachment att : attachments) {
            server.executeCommand("--" + boundary);
            server.executeCommand("Content-Type: " + att.mimeType);
            server.executeCommand("Content-Disposition: attachment; filename=\"" + att.filename + "\"");
            server.executeCommand("Content-Transfer-Encoding: base64");
            server.executeCommand("");
            String encoded = Base64.getMimeEncoder().encodeToString(att.data);
            int maxLen = 76;
            for (int i = 0; i < encoded.length(); i += maxLen) {
                int end = Math.min(i + maxLen, encoded.length());
                server.executeCommand(encoded.substring(i, end));
            }
        }
        server.executeCommand("--" + boundary + "--");
        server.executeCommand(".");
        server.executeCommand("QUIT");
        System.out.println("[#]: Correo con adjuntos enviado a " + to);
    }

    /**
     * Envoltorio SMTP comun: EHLO → MAIL FROM (con 8BITMIME) → RCPT TO → DATA.
     * EHLO es necesario para que el servidor anuncie soporte 8BITMIME.
     * Sin BODY=8BITMIME el servidor puede distorsionar caracteres acentuados.
     */
    private void sendEnvelope(String from, String to) {
        server.executeCommand("EHLO mail.tecnoweb.org.bo");
        server.readSmtpResponse();
        server.executeCommand("MAIL FROM:<" + from + "> BODY=8BITMIME");
        server.readLine();
        server.executeCommand("RCPT TO:<" + to + ">");
        server.readLine();
        server.executeCommand("DATA");
        server.readLine();
    }

    /** Dot-stuffing SMTP: las lineas que empiezan con "." reciben un "." adicional al inicio. */
    private String dotEscape(String line) {
        if (line.startsWith(".")) {
            return "." + line;
        }
        return line;
    }

    public static class Attachment {
        public final String filename;
        public final String mimeType;
        public final byte[] data;

        public Attachment(String filename, String mimeType, byte[] data) {
            this.filename = filename;
            this.mimeType = mimeType;
            this.data = data;
        }
    }
}
