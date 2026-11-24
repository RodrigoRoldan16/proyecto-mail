package org.example;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class HelpCommandsTest {

    @Test
    void ayudaGeneralListaComandosConUsoYDescripcion() {
        CommandDispatcher dispatcher = new CommandDispatcher();
        Cu2Commands.register(dispatcher);
        HelpCommands.register(dispatcher);

        String help = dispatcher.dispatch("AYUDA", null);
        assertTrue(help.contains("LISESP"), "No lista LISESP");
        assertTrue(help.contains("LISESP[&quot;*&quot; | &quot;texto&quot;]"),
            "No muestra el uso escapado");
        assertTrue(help.contains("Lista especialidades"), "No muestra la descripción");
        assertTrue(help.contains("AGENDA"), "No lista AGENDA");
        assertTrue(help.contains("AYUDA"), "No lista AYUDA");
    }

    @Test
    void ayudaPorComandoMuestraDetalle() {
        CommandDispatcher dispatcher = new CommandDispatcher();
        Cu2Commands.register(dispatcher);
        HelpCommands.register(dispatcher);

        String detail = dispatcher.dispatch("AYUDA[\"agenda\"]", null);
        assertTrue(detail.contains("AGENDA[\"doctor_id\",\"YYYY-MM-DD\"]")
            || detail.contains("AGENDA[&quot;doctor_id&quot;,&quot;YYYY-MM-DD&quot;]"),
            "No muestra el uso de AGENDA: " + detail);
        assertTrue(detail.contains("Muestra las franjas del día"), "No muestra la descripción");
        assertTrue(!detail.contains("LISESP"), "No debería listar todos los comandos");
    }

    @Test
    void helpEsAliasYComandoDesconocidoDaError() {
        CommandDispatcher dispatcher = new CommandDispatcher();
        Cu2Commands.register(dispatcher);
        HelpCommands.register(dispatcher);

        assertTrue(dispatcher.dispatch("HELP[\"INSESP\"]", null)
            .contains("Crea una especialidad"), "HELP no muestra el detalle");
        assertTrue(dispatcher.dispatch("HELP", null).contains("LISESP"),
            "HELP no muestra la ayuda general");
        assertTrue(dispatcher.dispatch("AYUDA[\"NOEXISTE\"]", null)
            .contains("no existe"), "No avisa de comando inexistente");
    }
}
