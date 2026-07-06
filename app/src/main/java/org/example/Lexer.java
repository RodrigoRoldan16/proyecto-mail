package org.example;

import java.util.ArrayList;
import java.util.List;

public class Lexer {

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
        this.input = input;
        this.pos = 0;
    }

    public List<Token> tokenize() {
        List<Token> tokens = new ArrayList<>();
        while (pos < input.length()) {
            char c = input.charAt(pos);

            if (c == '[') {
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
            } else if (c == '\\') {
                pos++;
                if (pos < input.length()) pos++;
            } else if (Character.isWhitespace(c)) {
                pos++;
            } else if (Character.isLetter(c) || c == '_') {
                tokens.add(readCommand());
            } else {
                pos++;
            }
        }
        tokens.add(new Token(Token.Type.EOF));
        return tokens;
    }

    private Token readCommand() {
        int start = pos;
        while (pos < input.length() && (Character.isLetterOrDigit(input.charAt(pos)) || input.charAt(pos) == '_')) {
            pos++;
        }
        return new Token(Token.Type.COMMAND, input.substring(start, pos));
    }

    private Token readString() {
        pos++;
        StringBuilder sb = new StringBuilder();
        while (pos < input.length()) {
            char c = input.charAt(pos);
            if (c == '"') {
                pos++;
                return new Token(Token.Type.STRING, sb.toString());
            }
            if (c == '\\') {
                pos++;
                if (pos < input.length()) {
                    sb.append(input.charAt(pos));
                    pos++;
                }
                continue;
            }
            sb.append(c);
            pos++;
        }
        return new Token(Token.Type.STRING, sb.toString());
    }
}
