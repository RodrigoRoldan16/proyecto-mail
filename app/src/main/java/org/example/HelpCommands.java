package org.example;

/** Comandos de ayuda general del sistema. */
public final class HelpCommands {

    private HelpCommands() {}

    /** Registra {@code AYUDA} y su alias {@code HELP}. */
    public static void register(CommandDispatcher dispatcher) {
        CommandHandler help = (command, db) -> command.paramCount() == 0
            ? dispatcher.helpBody()
            : dispatcher.helpFor(command.params().get(0));

        dispatcher
            .register("AYUDA", "Ayuda", "AYUDA[\"*\" | \"COMANDO\"]",
                "Muestra todos los comandos o el detalle de uno.", help)
            .register("HELP", "Ayuda", "HELP[\"*\" | \"COMANDO\"]",
                "Alias de AYUDA.", help);
    }
}
