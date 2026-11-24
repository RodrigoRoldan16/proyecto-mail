package org.example;

import java.util.ArrayList;
import java.util.List;

/** Parser genérico de asuntos: convierte texto en {@link ParsedCommand}. */
public final class CommandParser {

    public static class ParseException extends RuntimeException {
        public ParseException(String message) {
            super(message);
        }
    }

    private CommandParser() {}

    public static ParsedCommand parse(String subject) {
        if (subject == null || subject.isBlank()) {
            throw new ParseException("Asunto vacío");
        }

        List<Lexer.Token> tokens = new Lexer(subject).tokenize();
        int i = 0;
        if (tokens.get(i).type != Lexer.Token.Type.COMMAND) {
            throw new ParseException("Se esperaba un comando al inicio del asunto");
        }
        String name = tokens.get(i++).value;
        List<String> params = new ArrayList<>();

        if (tokens.get(i).type == Lexer.Token.Type.LBRACKET) {
            i++;
            boolean waitingForParam = false;
            while (i < tokens.size() && tokens.get(i).type == Lexer.Token.Type.STRING) {
                params.add(tokens.get(i++).value);
                if (i < tokens.size() && tokens.get(i).type == Lexer.Token.Type.COMMA) {
                    i++;
                    waitingForParam = true;
                } else {
                    waitingForParam = false;
                    break;
                }
            }
            if (waitingForParam) {
                throw new ParseException("Se esperaba un parámetro después de ','");
            }
            if (i >= tokens.size() || tokens.get(i).type != Lexer.Token.Type.RBRACKET) {
                throw new ParseException("Se esperaba ']' para cerrar los parámetros");
            }
            i++;
        }

        if (tokens.get(i).type != Lexer.Token.Type.EOF) {
            throw new ParseException("Contenido inesperado: " + tokens.get(i));
        }
        return new ParsedCommand(name, params);
    }
}
