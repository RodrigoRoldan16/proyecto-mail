package org.example;

import java.util.*;

/**
 * Cliente POP3 minimo para obtener correos de un buzón remoto.
 * Maneja respuestas multilinea con dot-stuffing via SocketServer.getMultiline().
 */
public class POP3 {

    private final SocketServer server;
    private final String user = "grupo02cc";
    private final String password = "grup002grup002*";

    public POP3() {
        server = new SocketServer(110);
    }

    /** Autentica con el servidor POP3 usando USER/PASS. */
    public void connect() {
        server.executeCommand("USER " + this.user);
        server.readLine();
        server.executeCommand("PASS " + this.password);
        server.readLine();
    }

    /** Obtiene e imprime todos los mensajes en stdout (para depuracion). */
    public void readMessages() {
        List<String> messages = fetchAllMessages();
        if (messages.isEmpty()) {
            System.out.println("[!]: No hay mensajes");
            return;
        }
        for (int i = 0; i < messages.size(); i++) {
            System.out.println(
                "\n========== MENSAJE " + (i + 1) + " =========="
            );
            System.out.print(messages.get(i));
            System.out.println("===================================");
        }
    }

    /** Devuelve una lista con el contenido crudo de los mensajes del buzón. */
    public List<String> fetchAllMessages() {
        List<Integer> ids = fetchMessageIds();
        List<String> messages = new ArrayList<>();
        if (ids == null || ids.isEmpty()) return messages;
        for (int id : ids) {
            String content = getMessageContent(id);
            if (content != null) messages.add(content);
        }
        return messages;
    }

    /** Parsea la respuesta LIST para extraer los IDs numericos de los mensajes. */
    public List<Integer> fetchMessageIds() {
        server.executeCommand("LIST");
        String line = server.readLine();
        if (line == null || line.startsWith("-ERR")) {
            System.out.println("[!]: Error al listar mensajes");
            return null;
        }
        String multi = server.getMultiline();
        List<Integer> ids = new ArrayList<>();
        for (String s : multi.split("\n")) {
            s = s.trim();
            if (s.isEmpty()) continue;
            String[] parts = s.split("\\s+");
            if (parts.length >= 1) {
                try {
                    ids.add(Integer.parseInt(parts[0]));
                } catch (NumberFormatException e) {
                    // ignorar lineas malformadas
                }
            }
        }
        return ids;
    }

    /** Recupera un mensaje individual por ID numerico via RETR. */
    public String getMessageContent(int id) {
        server.executeCommand("RETR " + id);
        String line = server.readLine();
        if (line == null || line.startsWith("-ERR")) {
            System.out.println("[!]: Error al recuperar mensaje " + id);
            return null;
        }
        return server.getMultiline();
    }

    /** Marca un mensaje para eliminacion via DELE (se borra al hacer QUIT). */
    public void deleteMessage(int id) {
        server.executeCommand("DELE " + id);
        server.readLine();
    }

    /** Envia QUIT para cerrar la conexion y efectuar las eliminaciones. */
    public void disconnect() {
        server.executeCommand("QUIT");
        server.readLine();
    }
}
