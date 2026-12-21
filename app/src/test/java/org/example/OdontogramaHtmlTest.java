package org.example;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class OdontogramaHtmlTest {

    @Test
    void usaNotacionFdiYOrdenDeCuadrantes() {
        SqlResult entries = new SqlResult(
            List.of("tooth", "surface", "condition", "notes"),
            List.of(
                List.of("18", "oclusal", "caries", "Caries profunda"),
                List.of("21", "", "sano", ""),
                List.of("48", "mesial", "obturado", "Resina"),
                List.of("31", "", "ausente", "")
            )
        );

        String html = OdontogramaHtml.render("Odontograma FDI", entries);

        assertTrue(html.contains("<h3>Odontograma FDI</h3>"), html);
        assertTrue(html.contains("Arcada superior"), html);
        assertTrue(html.contains("Arcada inferior"), html);
        assertTrue(html.contains("Superior derecho (11–18)"), html);
        assertTrue(html.contains("Superior izquierdo (21–28)"), html);
        assertTrue(html.contains("Inferior derecho (41–48)"), html);
        assertTrue(html.contains("Inferior izquierdo (31–38)"), html);

        assertTrue(order(html, ">18</th>", ">11</th>", ">21</th>", ">28</th>"),
            "La arcada superior no sigue 18→11 | 21→28");
        assertTrue(order(html, ">48</th>", ">41</th>", ">31</th>", ">38</th>"),
            "La arcada inferior no sigue 48→41 | 31→38");
    }

    @Test
    void muestraLeyendaYDetallePorCara() {
        SqlResult entries = new SqlResult(
            List.of("tooth", "surface", "condition", "notes"),
            List.of(List.of("16", "mesial", "caries", "Caries"))
        );

        String html = OdontogramaHtml.render("Consulta CON-0001", entries);

        assertTrue(html.contains("Leyenda:"), html);
        assertTrue(html.contains("C = caries"), html);
        assertTrue(html.contains("S = sano"), html);
        assertTrue(html.contains("X = ausente"), html);
        assertTrue(html.contains("Detalle por pieza y cara"), html);
        assertTrue(html.contains("Pieza FDI"), html);
        assertTrue(html.contains("mesial"), html);
        assertTrue(html.contains("odo-caries"), html);
    }

    @Test
    void escapaNotasYRespondaSinHallazgos() {
        SqlResult entries = new SqlResult(
            List.of("tooth", "surface", "condition", "notes"),
            List.of(List.of("16", "oclusal", "caries", "<script>alert(1)</script>"))
        );

        String html = OdontogramaHtml.render("Prueba", entries);
        assertFalse(html.contains("<script>"), html);
        assertTrue(html.contains("&lt;script&gt;"), html);

        String empty = OdontogramaHtml.render(
            "Vacío",
            new SqlResult(List.of("tooth", "surface", "condition", "notes"), List.of())
        );
        assertTrue(empty.contains("Sin hallazgos registrados."), empty);
    }

    private static boolean order(String html, String... tokens) {
        int previous = -1;
        for (String token : tokens) {
            int index = html.indexOf(token);
            if (index < 0 || index <= previous) return false;
            previous = index;
        }
        return true;
    }
}
