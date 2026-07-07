package org.example;

import java.io.ByteArrayOutputStream;
import java.util.*;
import java.util.Base64;

/**
 * Orquestador principal: obtiene correos via POP3, parsea comandos del asunto,
 * los ejecuta contra la base de datos y responde con resultados HTML via SMTP.
 * Se ejecuta en un ciclo continuo con reconexion automatica.
 */
public class MailProcessor {

    private final DataBase db;

    public MailProcessor() {
        this.db = new DataBase();
        this.db.connect();
    }

    /** Inicia el ciclo infinito de escucha: POP3 → procesar → SMTP → esperar → repetir. */
    public void start() {
        while (true) {
            try {
                processBatch();
                Thread.sleep(15000);
            } catch (InterruptedException e) {
                System.out.println("[!]: Ciclo interrumpido");
                break;
            } catch (Exception e) {
                System.err.println("[!]: Error en ciclo: " + e.getMessage());
                try { Thread.sleep(30000); } catch (InterruptedException ie) { break; }
            }
        }
        db.close();
    }

    /** Conecta POP3, procesa todos los mensajes y los elimina del buzón. */
    private void processBatch() {
        POP3 pop = new POP3();
        pop.connect();

        List<Integer> ids = pop.fetchMessageIds();
        if (ids == null || ids.isEmpty()) {
            System.out.println("[!]: No hay mensajes en el buzon");
            pop.disconnect();
            return;
        }

        for (int id : ids) {
            try {
                String msg = pop.getMessageContent(id);
                if (msg == null) continue;

                String from = extractFrom(msg);
                String subject = extractSubject(msg);

                if (from == null || subject == null) {
                    System.out.println("[!]: Mensaje sin remitente o asunto, se omite");
                    pop.deleteMessage(id);
                    continue;
                }

                System.out.println("\n[MP]: Procesando mensaje de " + from);
                System.out.println("[MP]: Asunto: " + subject);

                String result = CommandParser.execute(subject, db);
                System.out.println("[MP]: Resultado:\n" + result);

                SMTPSend smtp = new SMTPSend();
                smtp.send("grupo06cc@tecnoweb.org.bo", from, "RE: " + subject, result);

                pop.deleteMessage(id);
            } catch (Exception e) {
                System.err.println("[!]: Error procesando mensaje " + id + ": " + e.getMessage());
            }
        }

        pop.disconnect();
    }

    /** Extrae el valor del cabezal From: de un correo crudo. */
    private String extractFrom(String message) {
        String[] lines = message.split("\n");
        for (String line : lines) {
            if (line.toUpperCase().startsWith("FROM:")) {
                String value = line.substring("FROM:".length()).trim();
                if (!value.isEmpty()) return value;
            }
        }
        return null;
    }

    /** Extrae el valor del cabezal Subject:, con decodificacion RFC 2047. */
    private String extractSubject(String message) {
        String[] lines = message.split("\n");
        for (String line : lines) {
            if (line.toUpperCase().startsWith("SUBJECT:")) {
                String value = line.substring("SUBJECT:".length()).trim();
                if (!value.isEmpty()) return decodeRFC2047(value);
            }
        }
        return null;
    }

    /**
     * Decodifica palabras codificadas RFC 2047 (ej. =?UTF-8?B?base64?= o =?ISO-8859-1?Q?QP?=)
     * que aparecen en cabezales Subject de correos.
     */
    private String decodeRFC2047(String text) {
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
            String encoded = text.substring(start, end + 2);
            result.append(decodeEncodedWord(encoded));
            i = end + 2;
        }
        return result.toString();
    }

    /** Decodifica una sola palabra codificada =?charset?encoding?data?=. */
    private String decodeEncodedWord(String encodedWord) {
        try {
            String inner = encodedWord.substring(2, encodedWord.length() - 2);
            String[] parts = inner.split("\\?");
            if (parts.length < 3) return encodedWord;
            String charset = parts[0];
            String encoding = parts[1].toUpperCase();
            String data = parts[2];
            byte[] bytes;
            if ("B".equals(encoding)) {
                bytes = Base64.getDecoder().decode(data);
            } else {
                bytes = decodeQP(data);
            }
            return new String(bytes, charset);
        } catch (Exception e) {
            return encodedWord;
        }
    }

    /** Decodifica texto codificado en Quoted-Printable (codificacion Q de RFC 2047). */
    private byte[] decodeQP(String s) {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '_') {
                baos.write(' ');
            } else if (c == '=' && i + 2 < s.length()) {
                int hi = Character.digit(s.charAt(i + 1), 16);
                int lo = Character.digit(s.charAt(i + 2), 16);
                if (hi >= 0 && lo >= 0) {
                    baos.write((hi << 4) | lo);
                    i += 2;
                } else {
                    baos.write(c);
                }
            } else {
                baos.write(c);
            }
        }
        return baos.toByteArray();
    }
}
