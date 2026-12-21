package org.example;

import java.util.Locale;

/** Punto de entrada. Aquí se registran los comandos del sistema a implementar. */
public class App {

    public static void main(String[] args) {
        Config config = Config.fromEnvironment();
        HtmlBuilder.setAppName(config.appName);
        HtmlBuilder.setTheme(config.appTheme);
        HtmlBuilder.setHighContrast(config.appHighContrast);
        HtmlBuilder.setCommandMailbox(config.fromAddress);

        CommandDispatcher dispatcher = new CommandDispatcher();
        // Registra aquí los comandos del nuevo sistema, por ejemplo:
        // dispatcher.register("LISPER", (command, db) -> {
        //     SqlResult result = db.query("SELECT id, nombre FROM persona WHERE ... = ?",
        //                                 command.params().get(0));
        //     return HtmlBuilder.table(result);
        // });
        // dispatcher.register("AYUDA", (command, db) -> dispatcher.helpBody());

        // CU1: consulta y escritura de usuarios y pacientes.
        Cu1Commands.register(dispatcher, config.maxRows);

        // CU3: citas, consultas y odontograma FDI.
        Cu3Commands.register(dispatcher, config.maxRows);

        // CU4 (solo lectura): tratamientos, planes, historial y recetas.
        Cu4Commands.register(dispatcher, config.maxRows);

        // CU5 (solo lectura): proveedores, catálogo, lotes, compras y stock.
        Cu5Commands.register(dispatcher, config.maxRows);

        // CU6 (solo lectura): ventas, pagos QR, comprobantes y planes de pago.
        Cu6Commands.register(dispatcher, config.maxRows);

        // CU2: especialidades, doctores, horarios y agenda.
        Cu2Commands.register(dispatcher, config.maxRows);

        // CU7 (solo lectura): auditoría consultable e indicadores.
        Cu7Commands.register(dispatcher, config.maxRows);

        // CU8: reportes agregados y exportación CSV.
        Cu8Commands.register(dispatcher, config.maxRows, config.reportMaxRows);

        // Ayuda: AYUDA["*"] o AYUDA["COMANDO"] (HELP es alias).
        HelpCommands.register(dispatcher);

        Log.info(
            "Iniciando " + config.appName +
            " | POP3 " + config.mailHost + ":" + config.pop3Port +
            " | SMTP " + config.mailHost + ":" + config.smtpPort +
            " | PostgreSQL " + config.dbUrl
        );
        Log.info("Comandos registrados: " + dispatcher.commandNames());

        MailProcessor processor = new MailProcessor(config, dispatcher);
        try {
            if (args.length > 0 && "--once".equals(args[0].toLowerCase(Locale.ROOT))) {
                processor.runOnce(); // una sola pasada, pensado para cron
            } else {
                processor.start();   // demonio con ciclo periódico
            }
        } catch (Exception e) {
            Log.error("Ejecución terminada con errores", e);
        }
    }
}
