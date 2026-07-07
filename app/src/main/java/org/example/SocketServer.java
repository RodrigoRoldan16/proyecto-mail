package org.example;

import java.io.*;
import java.net.*;

/**
 * Envoltorio TCP de bajo nivel para protocolos basados en texto (POP3, SMTP).
 * Provee lectura/escritura por lineas y maneja respuestas multilinea con dot-stuffing.
 */
public class SocketServer {

	private final String host = "mail.tecnoweb.org.bo";
	private final int port;
	private Socket socket;
	private BufferedReader reader;
	private DataOutputStream writer;

	public SocketServer(int port) {
		this.port = port;
		try {
			socket = new Socket(host, port);
			reader = new BufferedReader(
				new InputStreamReader(socket.getInputStream())
			);
			writer = new DataOutputStream(socket.getOutputStream());

			if (socket != null && reader != null && writer != null) {
				System.out.println(
					"[#]: Conectado al servidor " + host + "\r\n"
				);
				// Leer el saludo del servidor (primera linea despues de conectar)
				System.out.println("[S]: " + reader.readLine() + "\r\n");
			}
		} catch (Exception e) {
			System.out.println("[E]: Error de conexion: " + e.getMessage());
		}
	}

	/**
	 * Lee una respuesta multilinea con dot-stuffing (POP3 o respuesta SMTP DATA).
	 * Las lineas que empiezan con "." se des-stuffean; un "." solitario marca el fin.
	 */
	public String getMultiline() {
		StringBuilder lines = new StringBuilder();
		try {
			while (true) {
				String line = this.reader.readLine();
				if (line == null) {
					throw new IOException("EOF");
				}
				if (line.equals(".")) {
					break;
				}
				if (line.length() > 0 && line.charAt(0) == '.') {
					line = line.substring(1);
				}
				lines.append(line).append("\n");
			}
		} catch (Exception e) {
			System.out.println("[E]: " + e.getMessage());
		}
		return lines.toString();
	}

	/** Envia un comando crudo (terminado en CRLF) al servidor. */
	public void executeCommand(String command) {
		try {
			System.out.println("[CMD]: " + command);
			writer.writeBytes(command + "\r\n");
		} catch (Exception e) {
			System.out.println("[E]: " + e.getMessage());
		}
	}

	/** Lee una linea de respuesta del servidor y la imprime. */
	public String readLine() {
		try {
			String line = this.reader.readLine();
			System.out.println("[S]: " + line);
			return line;
		} catch (Exception e) {
			System.out.println("[E]: " + e.getMessage());
			return null;
		}
	}

	/**
	 * Lee una respuesta SMTP multilinea (ej. respuesta EHLO).
	 * Continua mientras las lineas terminen con '-' (respuestas multilinea RFC 5321).
	 */
	public String readSmtpResponse() {
		StringBuilder full = new StringBuilder();
		try {
			String line;
			do {
				line = this.reader.readLine();
				if (line == null) break;
				System.out.println("[S]: " + line);
				full.append(line).append("\n");
			} while (line.length() >= 4 && line.charAt(3) == '-');
		} catch (Exception e) {
			System.out.println("[E]: " + e.getMessage());
		}
		return full.toString();
	}
}
