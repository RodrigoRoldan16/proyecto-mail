package org.example;

import java.util.*;

public class POP3 {

	private SocketServer server;
	private String usuario = "grupo05cc";
	String contrasena = "grup005grup005*";

	public POP3() {
		server = new SocketServer(110);
	}

	public void connect() {
		server.executeCommand("USER " + this.usuario);
		server.readLine();
		server.executeCommand("PASS " + this.contrasena);
		server.readLine();
	}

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

	public List<String> fetchAllMessages() {
		List<Integer> ids = listMessages();
		List<String> messages = new ArrayList<>();
		if (ids == null || ids.isEmpty()) return messages;
		for (int id : ids) {
			String content = retrieveMessage(id);
			if (content != null) messages.add(content);
		}
		return messages;
	}

	private List<Integer> listMessages() {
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
					// skip
				}
			}
		}
		return ids;
	}

	private String retrieveMessage(int id) {
		server.executeCommand("RETR " + id);
		String line = server.readLine();
		if (line == null || line.startsWith("-ERR")) {
			System.out.println("[!]: Error al recuperar mensaje " + id);
			return null;
		}
		return server.getMultiline();
	}
}
