package org.example;

import java.util.List;

/** Comando ya validado sintácticamente, sin lógica de negocio asociada. */
public record ParsedCommand(String name, List<String> params) {

    public ParsedCommand {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("El nombre del comando no puede estar vacío");
        }
        params = params == null ? List.of() : List.copyOf(params);
    }

    public int paramCount() {
        return params.size();
    }
}
