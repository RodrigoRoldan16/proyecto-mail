package org.example;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class HelpCommandsTest {

    @BeforeEach
    void setUp() {
        HtmlBuilder.setCommandMailbox("grupo04cc@tecnoweb.org.bo");
    }

    @AfterEach
    void tearDown() {
        HtmlBuilder.setCommandMailbox("");
    }

    @Test
    void ayudaGeneralListaComandosConUsoYDescripcion() {
        String help = dispatchGeneral();

        assertTrue(help.contains("LISESP"), "No lista LISESP");
        assertTrue(help.contains("LISESP[&quot;*&quot; | &quot;texto&quot;]"),
            "No muestra el uso escapado");
        assertTrue(help.contains("Lista especialidades"), "No muestra la descripción");
        assertTrue(help.contains("AGENDA"), "No lista AGENDA");
        assertTrue(help.contains("AYUDA"), "No lista AYUDA");
    }

    @Test
    void ayudaAgrupaComandosPorCategoria() {
        String help = dispatchGeneral();
        for (String category : new String[] {
            "Especialidades", "Doctores", "Horarios y agenda", "Ayuda"
        }) {
            assertTrue(help.contains("<h3>" + category + "</h3>"),
                "Falta la categoría " + category);
        }
        assertTrue(help.indexOf("Especialidades") < help.indexOf("Doctores"),
            "El orden de categorías no es el de registro");
        assertTrue(help.indexOf("Doctores") < help.indexOf("Horarios y agenda"),
            "El orden de categorías no es el de registro");
    }

    @Test
    void ayudaCreaEnlacesMailtoConAsuntoCodificado() {
        String help = dispatchGeneral();
        assertTrue(help.contains(
            "mailto:grupo04cc@tecnoweb.org.bo?subject=LISESP%5B%22*%22%20%7C%20%22texto%22%5D"
        ), "El asunto del mailto no está codificado: " + help);
        assertTrue(help.contains(
            "<a href='mailto:grupo04cc@tecnoweb.org.bo?subject=AGENDA%5B%22doctor_id%22%2C%22YYYY-MM-DD%22%5D'>"
        ), "Falta el enlace de AGENDA");
        assertTrue(help.contains("Pulsa un comando"), "No explica los enlaces");
    }

    @Test
    void ayudaPorComandoMuestraDetalle() {
        CommandDispatcher dispatcher = dispatcher();
        String detail = dispatcher.dispatch("AYUDA[\"agenda\"]", null);

        assertTrue(detail.contains("AGENDA[\"doctor_id\",\"YYYY-MM-DD\"]")
            || detail.contains("AGENDA[&quot;doctor_id&quot;,&quot;YYYY-MM-DD&quot;]"),
            "No muestra el uso de AGENDA: " + detail);
        assertTrue(detail.contains("Muestra las franjas del día"), "No muestra la descripción");
        assertTrue(detail.contains("<th>Categoría</th><td>Horarios y agenda</td>"),
            "No muestra la categoría");
        assertTrue(detail.contains(
            "mailto:grupo04cc@tecnoweb.org.bo?subject=AGENDA%5B%22doctor_id%22%2C%22YYYY-MM-DD%22%5D"
        ), "El detalle no permite redactar el comando");
        assertTrue(!detail.contains("LISESP"), "No debería listar todos los comandos");
    }

    @Test
    void comandosSinCategoriaVanAGeneral() {
        CommandDispatcher dispatcher = new CommandDispatcher();
        dispatcher.register("PRUEBA", "PRUEBA[\"x\"]", "Comando de prueba",
            (command, db) -> "ok");
        HelpCommands.register(dispatcher);

        String help = dispatcher.dispatch("AYUDA", null);
        assertTrue(help.contains("<h3>General</h3>"), "Falta la categoría por defecto");
        assertTrue(help.contains("Comando de prueba"), "Falta el comando registrado");
    }

    @Test
    void helpEsAliasYComandoDesconocidoDaError() {
        CommandDispatcher dispatcher = dispatcher();

        assertTrue(dispatcher.dispatch("HELP[\"INSESP\"]", null)
            .contains("Crea una especialidad"), "HELP no muestra el detalle");
        assertTrue(dispatcher.dispatch("HELP", null).contains("LISESP"),
            "HELP no muestra la ayuda general");
        assertTrue(dispatcher.dispatch("AYUDA[\"NOEXISTE\"]", null)
            .contains("no existe"), "No avisa de comando inexistente");
    }

    private static String dispatchGeneral() {
        return dispatcher().dispatch("AYUDA", null);
    }

    private static CommandDispatcher dispatcher() {
        CommandDispatcher dispatcher = new CommandDispatcher();
        Cu2Commands.register(dispatcher);
        HelpCommands.register(dispatcher);
        return dispatcher;
    }
}
