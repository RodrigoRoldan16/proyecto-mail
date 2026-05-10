package org.example;

public class SMTPSend {

	private SocketServer server;

	public SMTPSend() {
		server = new SocketServer(25);
	}

	public void send(String from, String to, String subject, String body) {
		server.executeCommand("HELO mail.tecnoweb.org.bo");
		server.readLine();
		server.executeCommand("MAIL FROM:<" + from + ">");
		server.readLine();
		server.executeCommand("RCPT TO:<" + to + ">");
		server.readLine();
		server.executeCommand("DATA");
		server.readLine();
		server.executeCommand("Subject: " + subject);
		server.executeCommand("");
		for (String line : body.split("\n")) {
			server.executeCommand(line);
		}
		server.executeCommand(".");
		server.executeCommand("QUIT");
		System.out.println("[#]: Correo enviado a " + to);
	}
}
