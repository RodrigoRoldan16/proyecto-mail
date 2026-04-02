package org.example;

import java.io.*;
import java.net.*;
import java.util.regex.*;

public class Server {

    private String servidor = "mail.tecnoweb.org.bo";
    private int puerto = 110;

    String usuario = "grupo01cc";
    String contrasena = "grup001grup001*";
    private Socket socket;
    private BufferedReader entrada;
    private DataOutputStream salida;

    public void connect() {
        try {
            socket = new Socket(servidor, puerto);

            entrada = new BufferedReader(
                new InputStreamReader(socket.getInputStream())
            );

            salida = new DataOutputStream(socket.getOutputStream());

            if (socket != null && entrada != null && salida != null) {
                entrada.readLine();
                this.salida.writeBytes("USER " + usuario + "\r\n");
                this.salida.writeBytes("PASS " + contrasena + "\r\n");
                System.out.println("S : " + entrada.readLine() + "\r\n");
            }
        } catch (Exception e) {
            System.out.println(e);
        }
    }

    public void listMessages() {
        try {
            salida.writeBytes("LIST\r\n");
            System.out.println("S : " + this.getMultiline());
        } catch (Exception e) {
            System.out.println("No se pudo listas mensajes");
        }
    }

    public void getMessages(int id) {
        try {
            this.salida.writeBytes("RETR " + id + "\r\n");
            System.out.println("S : " + this.getMultiline());
        } catch (Exception e) {
            System.out.println("No se pudo obtener el mensaje " + id);
        }
    }

    public String getMultiline() throws IOException {
        String lines = "";
        while (true) {
            String line = this.entrada.readLine();
            if (line == null) {
                throw new IOException("EOF");
            }
            if (line.equals(".")) {
                break;
            }
            if ((line.length() > 0) && (line.charAt(0) == '.')) {
                line = line.substring(1);
            }
            lines = lines + line + "\n";
        }
        return lines;
    }

    public void readAndExecuteSQL(DataBase db) {
        try {
            salida.writeBytes("LIST\r\n");
            String listResponse = this.getMultiline();
            String[] lines = listResponse.split("\n");

            for (String line : lines) {
                if (line.matches("\\d+\\s+\\d+")) {
                    int msgId = Integer.parseInt(line.split("\\s+")[0]);
                    String content = getMessageContent(msgId);
                    String sql = extractSQLFromSubject(content);

                    if (sql != null) {
                        System.out.println("SQL detectado en mensaje " + msgId + ": " + sql);
                        db.executeSQL(sql);
                    }
                }
            }
        } catch (Exception e) {
            System.out.println(
                "Error al leer y ejecutar SQL: " + e.getMessage()
            );
        }
    }

    private String getMessageContent(int id) {
        try {
            this.salida.writeBytes("RETR " + id + "\r\n");
            return this.getMultiline();
        } catch (Exception e) {
            return "";
        }
    }

    private String extractSQLFromSubject(String content) {
        String[] messageLines = content.split("\n");
        
        for (String line : messageLines) {
            line = line.trim();
            if (line.matches("(?i)^(SELECT|INSERT|UPDATE|DELETE|CREATE|DROP|ALTER|TRUNCATE).*")) {
                return line;
            }
        }
        return null;
    }
}
