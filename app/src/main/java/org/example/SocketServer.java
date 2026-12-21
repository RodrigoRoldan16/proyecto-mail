package org.example;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Writer;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/**
 * Envoltorio TCP de bajo nivel para protocolos de texto (POP3, SMTP).
 * Provee lectura/escritura por líneas en UTF-8 y respuestas multilinea
 * con dot-stuffing. Es independiente de cualquier sistema de comandos.
 */
public class SocketServer {

    private final String host;
    private final int port;
    private final String greeting;
    private final Socket socket;
    private final BufferedReader reader;
    private final Writer writer;

    public SocketServer(String host, int port) {
        this.host = host;
        this.port = port;
        Log.connection("Conectando a " + host + ":" + port + " ...");
        try {
            socket = new Socket(host, port);
            reader = new BufferedReader(
                new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8)
            );
            writer = new java.io.OutputStreamWriter(
                socket.getOutputStream(), StandardCharsets.UTF_8
            );
            greeting = reader.readLine();
            Log.connection("Conectado a " + host + ":" + port + " | saludo: " + greeting);
        } catch (IOException e) {
            Log.connectionError(
                "Error al conectar a " + host + ":" + port + ": " + e.getMessage(), e
            );
            throw new IllegalStateException(
                "No se pudo conectar a " + host + ":" + port, e
            );
        }
    }

    public String getGreeting() {
        return greeting;
    }

    public boolean isOpen() {
        return socket != null && socket.isConnected() && !socket.isClosed();
    }

    /** Envía una línea terminada en CRLF y devuelve la respuesta del servidor. */
    public String command(String command) throws IOException {
        return command(command, false);
    }

    /** Igual que command(String), pero oculta el contenido en los logs. */
    public String command(String command, boolean hideInLog) throws IOException {
        executeCommand(command, hideInLog);
        return readLine();
    }

    /** Envía un comando crudo (terminado en CRLF) al servidor. */
    public void executeCommand(String command) throws IOException {
        executeCommand(command, false);
    }

    private void executeCommand(String command, boolean hideInLog) throws IOException {
        Log.info("[CMD] " + (hideInLog ? "(credenciales ocultas)" : Log.redact(command)));
        writeLine(command);
    }

    /**
     * Escribe una línea sin registrarla: se usa para el cuerpo del correo y
     * los datos en base64, que pueden contener información del paciente.
     */
    public void writeLine(String line) throws IOException {
        writer.write(line + "\r\n");
        writer.flush();
    }

    /** Lee una línea de respuesta del servidor. */
    public String readLine() throws IOException {
        String line = reader.readLine();
        Log.info("[S] " + line);
        return line;
    }

    /**
     * Lee una respuesta multilinea con dot-stuffing (POP3 o DATA de SMTP):
     * un "." solitario marca el final y se eliminan los puntos de escape.
     */
    public String getMultiline() throws IOException {
        StringBuilder lines = new StringBuilder();
        while (true) {
            String line = reader.readLine();
            if (line == null) throw new IOException("EOF inesperado del servidor");
            if (line.equals(".")) break;
            if (line.startsWith(".")) line = line.substring(1);
            lines.append(line).append('\n');
        }
        return lines.toString();
    }

    /** Lee una respuesta SMTP multilinea (por ejemplo, EHLO). */
    public String readSmtpResponse() throws IOException {
        StringBuilder response = new StringBuilder();
        String line;
        do {
            line = readLine();
            if (line == null) break;
            response.append(line).append('\n');
        } while (line.length() >= 4 && line.charAt(3) == '-');
        return response.toString();
    }

    /** Cierra la conexión. En POP3, QUIT debe enviarse antes para aplicar DELE. */
    public void close() {
        try {
            if (reader != null) reader.close();
        } catch (IOException e) { Log.error("Error al cerrar lector", e); }
        try {
            if (writer != null) writer.close();
        } catch (IOException e) { Log.error("Error al cerrar escritor", e); }
        try {
            if (socket != null && !socket.isClosed()) socket.close();
        } catch (IOException e) { Log.error("Error al cerrar socket", e); }
        Log.connection("Conexión cerrada con " + host + ":" + port);
    }
}
