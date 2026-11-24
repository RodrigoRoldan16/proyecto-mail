package org.example;

import java.util.ArrayList;
import java.util.List;

/**
 * Analizador léxico de asuntos con la gramática:
 *
 * <pre>
 * COMANDO [ "parámetro" , "parámetro" , ... ]
 * </pre>
 *
 * <p>Soporta espacios en cualquier posición, UTF-8 y escape de comillas
 * ({@code \"}), barras invertidas y caracteres de control dentro de los
 * parámetros. Es independiente del significado de los comandos.</p>
 */
public final class Lexer {

    public static class LexException extends RuntimeException {
        public LexException(String message) {
            super(message);
        }
    }

    public static class Token {
        public enum Type { COMMAND, LBRACKET, RBRACKET, STRING, COMMA, EOF }

        public final Type type;
        public final String value;

        public Token(Type type, String value) {
            this.type = type;
            this.value = value;
        }

        public Token(Type type) {
            this(type, null);
        }

        @Override
        public String toString() {
            return value != null ? type + "(" + value + ")" : type.toString();
        }
    }

    private final String input;
    private int pos;

    public Lexer(String input) {
        if (input == null) throw new LexException("Entrada nula");
        this.input = input;
    }

    public List<Token> tokenize() {
        List<Token> tokens = new ArrayList<>();
        while (pos < input.length()) {
            char c = input.charAt(pos);
            if (Character.isWhitespace(c)) {
                pos++;
            } else if (c == '[') {
                tokens.add(new Token(Token.Type.LBRACKET, "["));
                pos++;
            } else if (c == ']') {
                tokens.add(new Token(Token.Type.RBRACKET, "]"));
                pos++;
            } else if (c == ',') {
                tokens.add(new Token(Token.Type.COMMA, ","));
                pos++;
            } else if (c == '"') {
                tokens.add(readString());
            } else if (Character.isLetter(c) || c == '_') {
                tokens.add(readCommand());
            } else {
                throw new LexException(
                    "Carácter inesperado '" + c + "' en la posición " + pos
                );
            }
        }
        tokens.add(new Token(Token.Type.EOF));
        return tokens;
    }

    private Token readCommand() {
        int start = pos;
        while (pos < input.length() && (
            Character.isLetterOrDigit(input.charAt(pos)) || input.charAt(pos) == '_'
        )) {
            pos++;
        }
        return new Token(Token.Type.COMMAND, input.substring(start, pos));
    }

    private Token readString() {
        pos++; // comilla de apertura
        StringBuilder value = new StringBuilder();
        while (pos < input.length()) {
            char c = input.charAt(pos++);
            if (c == '"') return new Token(Token.Type.STRING, value.toString());
            if (c == '\\') {
                if (pos >= input.length()) {
                    throw new LexException("Escape incompleto al final del asunto");
                }
                char escaped = input.charAt(pos++);
                value.append(switch (escaped) {
                    case 'n' -> '\n';
                    case 'r' -> '\r';
                    case 't' -> '\t';
                    default -> escaped; // \" y \\ conservan el carácter literal
                });
                continue;
            }
            value.append(c);
        }
        throw new LexException("Cadena sin cerrar (falta \")");
    }
}
