package org.example;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class HtmlBuilderTest {

    @AfterEach
    void restableceTema() {
        HtmlBuilder.setTheme("");
        HtmlBuilder.setHighContrast(false);
    }

    @Test
    void incluyeLosTokensDelTema() {
        String page = HtmlBuilder.page("Titulo", "cuerpo");
        assertTrue(page.contains("--font-sans: 'Instrument Sans'"),
            "No usa la tipografía de la aplicación");
        assertTrue(page.contains("--radius: 10px"), "No usa el radio de la aplicación");
        assertTrue(page.contains("--primary: #171717"), "No usa el primary del tema");
        assertTrue(page.contains("max-width: 720px"), "No limita el ancho de lectura");
        assertTrue(page.contains("prefers-reduced-motion"),
            "No respeta prefers-reduced-motion");
    }

    @Test
    void incluyeEstilosDeIndicadoresYOcupacion() {
        String page = HtmlBuilder.page("Titulo", "cuerpo");
        assertTrue(page.contains("table.metrics"), "No alinea los indicadores");
        assertTrue(page.contains("table.occupancy"), "No estiliza la ocupación");
        assertTrue(page.contains(".meter-on") && page.contains(".meter-off"),
            "No define la barra de ocupación");
        assertTrue(page.contains("font-variant-numeric: tabular-nums"),
            "No usa números tabulares");
    }

    @Test
    void dibujaOcupacionConMedidorYEscape() {
        SqlResult result = new SqlResult(
            List.of("Doctor", "Citas", "Franjas", "Libres", "Ocupación"),
            List.of(
                List.of("Dra. <Sofía>", "3", "1008", "1005", "50"),
                List.of("Sin franjas", "0", "0", "0", "")
            )
        );
        String html = HtmlBuilder.table(result, "occupancy", 4);
        assertTrue(html.contains("<table class='occupancy'>"), "Falta la clase de la tabla");
        assertTrue(html.contains("Dra. &lt;Sofía&gt;"), "No escapó el nombre");
        assertTrue(html.contains("class='meter-cell'"), "Falta la celda de la barra");
        assertEquals(6, count(html, "class='meter-on'>█</span>"), "Bloques ocupados");
        assertEquals(6, count(html, "class='meter-off'>░</span>"), "Bloques libres");
        assertTrue(html.contains("class='meter-value'>50%</span>"), "Falta el porcentaje");
        assertTrue(html.contains("class='meter-empty'>&mdash;</span>"),
            "Un doctor sin franjas no debe mostrar 0%");
    }

    @Test
    void sectionTitleEscapaElTitulo() {
        assertEquals(
            "<h3 class='section-title'>Ocupación &amp; citas</h3>\n",
            HtmlBuilder.sectionTitle("Ocupación & citas")
        );
    }

    @Test
    void aplicaSegmentoYAltoContraste() {
        HtmlBuilder.setTheme("ninos");
        HtmlBuilder.setHighContrast(true);
        String page = HtmlBuilder.page("Agenda", "cuerpo");
        assertTrue(page.contains("data-segment='ninos'"), "No aplica el tema niños");
        assertTrue(page.contains("data-contrast='high'"), "No aplica alto contraste");
    }

    @Test
    void aplicaTemaOscuro() {
        HtmlBuilder.setTheme("dark");
        String page = HtmlBuilder.page("Ayuda", "cuerpo");
        assertTrue(page.contains("data-theme='dark'"), "No aplica el tema oscuro");
    }

    private static int count(String text, String needle) {
        int total = 0;
        int from = 0;
        while ((from = text.indexOf(needle, from)) >= 0) {
            total++;
            from += needle.length();
        }
        return total;
    }
}
