package org.example;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class CommandDispatcherTest {

    @Test
    void despachaSoloComandosRegistrados() {
        CommandDispatcher dispatcher = new CommandDispatcher()
            .register("ECHO", (command, db) ->
                HtmlBuilder.success(String.join(",", command.params())));

        assertTrue(dispatcher.dispatch("echo[\"hola\",\"mundo\"]", null).contains("hola,mundo"));
        assertTrue(dispatcher.dispatch("DESCONOCIDO", null).contains("Comando desconocido"));
        assertTrue(dispatcher.dispatch("ECHO[\"hola\"", null).contains("Formato inválido"));
        assertFalse(dispatcher.commandNames().isEmpty());
    }

    @Test
    void arrancaSinComandosPropios() {
        CommandDispatcher dispatcher = new CommandDispatcher();
        assertTrue(dispatcher.commandNames().isEmpty());
        assertTrue(dispatcher.help().contains("No hay comandos registrados"));
    }
}
