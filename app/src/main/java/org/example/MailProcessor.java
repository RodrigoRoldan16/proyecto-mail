package org.example;

import java.util.*;

public class MailProcessor {

    private final DataBase db;
    private final POP3 pop;

    public MailProcessor() {
        this.db = new DataBase();
        this.pop = new POP3();
        this.db.connect();
        this.pop.connect();
    }

    public void run() {
        List<String> messages = pop.fetchAllMessages();
        if (messages.isEmpty()) {
            System.out.println("[!]: No hay mensajes en el buzón");
            db.close();
            return;
        }

        for (String msg : messages) {
            String from = extractFrom(msg);
            String subject = extractSubject(msg);

            if (from == null || subject == null) {
                System.out.println("[!]: Mensaje sin remitente o asunto, se omite");
                continue;
            }

            System.out.println("\n[MP]: Procesando mensaje de " + from);
            System.out.println("[MP]: Asunto: " + subject);

            String result = processCommand(subject);
            System.out.println("[MP]: Resultado:\n" + result);

            SMTPSend smtp = new SMTPSend();
            smtp.send("grupo06cc@tecnoweb.org.bo", from, "RE: " + subject, result);
        }

        db.close();
    }

    private String processCommand(String subject) {
        return CommandParser.execute(subject, db);
    }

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

    private String extractSubject(String message) {
        String[] lines = message.split("\n");
        for (String line : lines) {
            if (line.toUpperCase().startsWith("SUBJECT:")) {
                String value = line.substring("SUBJECT:".length()).trim();
                if (!value.isEmpty()) return value;
            }
        }
        return null;
    }
}
