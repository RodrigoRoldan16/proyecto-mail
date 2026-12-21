package org.example;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import org.junit.jupiter.api.Test;

class LexerTest {

    @Test
    void tokenizaConEspaciosComillasEscapadasYBarrasInvertidas() {
        String subject = "  LISPER [ \"a\\\"b\" , \"c\\\\d\" ]  ";
        List<Lexer.Token> tokens = new Lexer(subject).tokenize();

        assertEquals(Lexer.Token.Type.COMMAND, tokens.get(0).type);
        assertEquals("LISPER", tokens.get(0).value);
        assertEquals(Lexer.Token.Type.LBRACKET, tokens.get(1).type);
        assertEquals(Lexer.Token.Type.STRING, tokens.get(2).type);
        assertEquals("a\"b", tokens.get(2).value);
        assertEquals("c\\d", tokens.get(4).value);
        assertEquals(Lexer.Token.Type.RBRACKET, tokens.get(5).type);
        assertEquals(Lexer.Token.Type.EOF, tokens.get(6).type);
    }

    @Test
    void rechazaCadenaSinCerrar() {
        assertThrows(
            Lexer.LexException.class,
            () -> new Lexer("LISPER[\"abc]").tokenize()
        );
    }

    @Test
    void rechazaCaracteresFueraDeLaGramatica() {
        assertThrows(Lexer.LexException.class, () -> new Lexer("LISPER#").tokenize());
    }
}
