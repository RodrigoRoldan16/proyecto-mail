package org.example;

import java.util.ArrayList;
import java.util.List;

public class CommandParser {

    public static class ParseException extends RuntimeException {
        public ParseException(String message) {
            super(message);
        }
    }

    public static String execute(String subject, DataBase db) {
        if (subject == null || subject.isBlank()) {
            return "Error: Asunto vacío";
        }

        try {
            String cmdName = parseCommandName(subject);
            List<String> params = parseParams(subject);

            return switch (cmdName) {
                case "LISTES" -> listar(params, db);
                case "INSTES" -> insertar(params, db);
                case "DELTES" -> eliminar(params, db);
                case "UPPERTES" -> actualizar(params, db);
                default -> "Error: Comando desconocido \"" + cmdName + "\"";
            };

        } catch (ParseException e) {
            return "Error: Formato inválido - " + e.getMessage();
        } catch (Exception e) {
            return "Error interno: " + e.getMessage();
        }
    }

    private static String parseCommandName(String subject) {
        Lexer lexer = new Lexer(subject);
        List<Lexer.Token> tokens = lexer.tokenize();

        if (tokens.isEmpty() || tokens.get(0).type != Lexer.Token.Type.COMMAND) {
            throw new ParseException("Se esperaba un comando");
        }
        return tokens.get(0).value;
    }

    private static List<String> parseParams(String subject) {
        Lexer lexer = new Lexer(subject);
        List<Lexer.Token> tokens = lexer.tokenize();
        List<String> params = new ArrayList<>();
        int i = 0;

        if (i >= tokens.size() || tokens.get(i).type != Lexer.Token.Type.COMMAND) {
            throw new ParseException("Se esperaba un comando");
        }
        i++;

        if (i < tokens.size() && tokens.get(i).type == Lexer.Token.Type.LBRACKET) {
            i++;
            while (i < tokens.size() && tokens.get(i).type == Lexer.Token.Type.STRING) {
                params.add(tokens.get(i).value);
                i++;
                if (i < tokens.size() && tokens.get(i).type == Lexer.Token.Type.COMMA) {
                    i++;
                }
            }
            if (i >= tokens.size() || tokens.get(i).type != Lexer.Token.Type.RBRACKET) {
                throw new ParseException("Se esperaba ']'");
            }
        }

        return params;
    }

    private static String listar(List<String> params, DataBase db) {
        return db.executeSQLWithResult("SELECT * FROM tesis");
    }

    private static String insertar(List<String> params, DataBase db) {
        if (params.isEmpty()) {
            return "Error: se requieren parámetros para INSERT";
        }

        String[] columnas = {
            "tes_cod", "tes_nom", "tes_desc", "tes_aut", "tes_fec",
            "tes_telf", "tes_cel", "tes_email", "tes_dir", "tes_prof"
        };

        StringBuilder cols = new StringBuilder();
        StringBuilder vals = new StringBuilder();
        int n = Math.min(params.size(), columnas.length);

        for (int i = 0; i < n; i++) {
            if (i > 0) {
                cols.append(", ");
                vals.append(", ");
            }
            cols.append(columnas[i]);
            vals.append("'").append(DataBase.sanitize(params.get(i))).append("'");
        }

        String sql = "INSERT INTO tesis (" + cols + ") VALUES (" + vals + ")";
        return db.executeSQLWithResult(sql);
    }

    private static String eliminar(List<String> params, DataBase db) {
        if (params.isEmpty()) {
            return "Error: se requiere el código de la tesis";
        }
        String sql = "DELETE FROM tesis WHERE tes_cod = '"
            + DataBase.sanitize(params.get(0)) + "'";
        return db.executeSQLWithResult(sql);
    }

    private static String actualizar(List<String> params, DataBase db) {
        if (params.size() < 2) {
            return "Error: se requieren al menos código y un campo a actualizar";
        }

        String[] columnas = {
            "tes_nom", "tes_desc", "tes_aut", "tes_fec",
            "tes_telf", "tes_cel", "tes_email", "tes_dir", "tes_prof"
        };

        String codigo = DataBase.sanitize(params.get(0));
        StringBuilder sets = new StringBuilder();
        int n = Math.min(params.size() - 1, columnas.length);

        for (int i = 0; i < n; i++) {
            if (i > 0) sets.append(", ");
            sets.append(columnas[i])
                .append(" = '")
                .append(DataBase.sanitize(params.get(i + 1)))
                .append("'");
        }

        String sql = "UPDATE tesis SET " + sets + " WHERE tes_cod = '" + codigo + "'";
        return db.executeSQLWithResult(sql);
    }
}
