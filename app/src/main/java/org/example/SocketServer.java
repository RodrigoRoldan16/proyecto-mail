package org.example;

import java.io.*;
import java.net.*;

public class SocketServer {

	private String servidor = "mail.tecnoweb.org.bo";
	private int puerto;
	private Socket socket;
	private BufferedReader entrada;
	private DataOutputStream salida;

	public SocketServer(int puerto) {
		this.puerto = puerto;
		try {
			socket = new Socket(servidor, puerto);

			entrada = new BufferedReader(
				new InputStreamReader(socket.getInputStream())
			);

			salida = new DataOutputStream(socket.getOutputStream());

			if (socket != null && entrada != null && salida != null) {
				System.out.println(
					"[#]: Conectado al servidor " + servidor + "\r\n"
				);
				System.out.println("[S]: " + entrada.readLine() + "\r\n");
			}
		} catch (Exception e) {
			System.out.println("[E]: Error in conecct: " + e.getMessage());
		}
	}

	public String getMultiline() {
		String lines = "";
		try {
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
		} catch (Exception e) {
			System.out.println("[E]: " + e.getMessage());
		}
		return lines;
	}

	public void executeCommand(String command) {
		try {
			System.out.println("[CMD]: " + command);
			salida.writeBytes(command + "\r\n");
		} catch (Exception e) {
			System.out.println("[E]: " + e.getMessage());
		}
	}

	public String readLine() {
		try {
			String line = this.entrada.readLine();
			System.out.println("[S]: " + line);
			return line;
		} catch (Exception e) {
			System.out.println("[E]: " + e.getMessage());
			return null;
		}
	}
}
