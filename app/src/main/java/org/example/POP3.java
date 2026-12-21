package org.example;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Cliente POP3 mínimo para recuperar correos de un buzón.
 * No conoce comandos ni esquemas: solo habla el protocolo.
 */
public class POP3 {

    private final SocketServer server;
    private final String user;
    private final String password;

    public POP3(Config config) {
        this.user = config.mailUser;
        this.password = config.mailPassword;
        this.server = new SocketServer(config.mailHost, config.pop3Port);
    }

    /** Autentica con USER/PASS; lanza IOException si el servidor responde -ERR. */
    public void connect() throws IOException {
        Log.connection("Autenticando en POP3 como " + user + " ...");
        try {
            expectOk(server.command("USER " + user), "USER");
            expectOk(server.command("PASS " + password, true), "PASS");
            Log.connection("Autenticación POP3 correcta para " + user);
        } catch (IOException e) {
            Log.connectionError(
                "Error al autenticar en POP3 como " + user + ": " + e.getMessage(), e
            );
            throw e;
        }
    }

    /** Devuelve el contenido crudo de todos los mensajes (útil para depuración). */
    public List<String> fetchAllMessages() throws IOException {
        List<String> messages = new ArrayList<>();
        for (int id : fetchMessageIds()) {
            String content = getMessageContent(id);
            if (content != null) messages.add(content);
        }
        return messages;
    }

    /** Parsea la respuesta LIST y devuelve los IDs numéricos de los mensajes. */
    public List<Integer> fetchMessageIds() throws IOException {
        String response = server.command("LIST");
        expectOk(response, "LIST");
        List<Integer> ids = new ArrayList<>();
        for (String line : server.getMultiline().split("\n")) {
            String[] parts = line.trim().split("\\s+");
            if (parts.length == 0 || parts[0].isBlank()) continue;
            try {
                ids.add(Integer.parseInt(parts[0]));
            } catch (NumberFormatException e) {
                Log.error("ID de mensaje ignorado: " + parts[0]);
            }
        }
        return ids;
    }

    /** Recupera un mensaje individual por ID mediante RETR. */
    public String getMessageContent(int id) throws IOException {
        expectOk(server.command("RETR " + id), "RETR " + id);
        return server.getMultiline();
    }

    /** Marca un mensaje para borrado (se aplica al enviar QUIT). */
    public void deleteMessage(int id) throws IOException {
        expectOk(server.command("DELE " + id), "DELE " + id);
    }

    /** Cierra la sesión y aplica los borrados pendientes. */
    public void disconnect() throws IOException {
        Log.connection("Cerrando sesión POP3 de " + user + " ...");
        server.command("QUIT");
        Log.connection("Sesión POP3 cerrada");
    }

    private void expectOk(String response, String stage) throws IOException {
        if (response == null || !response.startsWith("+OK")) {
            throw new IOException("POP3 rechazó " + stage + ": " + response);
        }
    }
}
