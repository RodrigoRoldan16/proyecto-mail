package org.example;

import static org.junit.jupiter.api.Assertions.assertTrue;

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
}
