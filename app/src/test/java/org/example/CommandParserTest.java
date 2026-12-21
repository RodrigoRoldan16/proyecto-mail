package org.example;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import org.junit.jupiter.api.Test;

class CommandParserTest {

    @Test
    void parseaComandoSinParametros() {
        ParsedCommand command = CommandParser.parse("AYUDA");
        assertEquals("AYUDA", command.name());
        assertEquals(List.of(), command.params());
    }

    @Test
    void parseaComandoConParametrosYEscapes() {
        ParsedCommand command = CommandParser.parse("LISPER[\"*\", \"a\\\"b\"]");
        assertEquals("LISPER", command.name());
        assertEquals(List.of("*", "a\"b"), command.params());
    }

    @Test
    void rechazaFormatoInvalido() {
        assertThrows(CommandParser.ParseException.class, () -> CommandParser.parse(""));
        assertThrows(CommandParser.ParseException.class, () -> CommandParser.parse("LISPER[\"a\""));
        assertThrows(CommandParser.ParseException.class, () -> CommandParser.parse("LISPER[\"a\",]"));
        assertThrows(CommandParser.ParseException.class, () -> CommandParser.parse("[\"a\"]"));
    }
}
