# Plantilla Java para sistemas vía correo (Email-Driven)

Infraestructura lista para implementar **cualquier sistema gobernado por comandos en el Asunto**
de un correo. Incluye conexiones POP3/SMTP sobre sockets, ejecución PostgreSQL con sentencias
preparadas, lexer/parser del asunto, orquestación, respuestas HTML y logging.

**No incluye ningún comando ni esquema de un sistema anterior**: el registro de comandos arranca
vacío y cada proyecto registra los suyos.

## Arquitectura

```
[Remitente] --Subject: COMANDO["p1","p2"]--> [Buzón POP3]
                                                  │
                                                  ▼
                                           MailProcessor
                                     (lee, extrae From/Subject,
                                      decodifica RFC 2047)
                                                  │
                                                  ▼
                                        CommandDispatcher
                                     ┌────────────┴────────────┐
                                     ▼                         ▼
                        CommandParser + Lexer        CommandHandler registrado
                        (sintaxis genérica)          (lógica + DataBase.query/update)
                                     │                         │
                                     └────────────┬────────────┘
                                                  ▼
                                            HtmlBuilder
                                                  │
                                                  ▼
                                        SMTP (respuesta al From)
```

## Flujo del analizador

```
Subject crudo
   → decodificar RFC 2047 (B/Q)
   → Lexer: COMMAND [ STRING , STRING ... ] EOF   (espacios, UTF-8, \" y \\)
   → CommandParser: ParsedCommand(nombre, parámetros)
   → CommandDispatcher: buscar handler registrado
       ├─ no existe / sintaxis inválida → correo de ERROR
       ├─ excepción del handler         → correo de ERROR con detalle
       └─ éxito                         → correo de CONFIRMACIÓN / datos
```

## Documentación del sistema a implementar

- `docs/PLAN_IMPLEMENTACION_CASOS_USO.md`: plan detallado de CU1–CU8, comandos, permisos, tablas reales, fases y pruebas.
- `docs/casos de uso.jpg`: imagen con los casos de uso aprobados.

La base local (`laravel`) ya contiene el esquema y los datos de la clínica: usuarios, roles/permisos,
pacientes, doctores, citas, consultas, odontograma, tratamientos, planes, recetas, inventario, caja y auditoría.

## Estructura

| Archivo | Responsabilidad |
|---|---|
| `App.java` | Arranque; aquí se registran los comandos del sistema |
| `Config.java` | Configuración por variables de entorno (sin credenciales en el código) |
| `MailProcessor.java` | Ciclo POP3 → despacho → SMTP, cabeceras y RFC 2047 |
| `POP3.java`, `SMTPSend.java`, `SocketServer.java` | Protocolos sobre sockets TCP, UTF-8 |
| `Lexer.java`, `CommandParser.java`, `ParsedCommand.java` | Gramática del asunto |
| `CommandHandler.java`, `CommandDispatcher.java` | Punto de extensión y despacho |
| `DataBase.java`, `SqlResult.java` | PostgreSQL con `PreparedStatement` |
| `HtmlBuilder.java`, `style.css` | Respuestas HTML genéricas |
| `Log.java` | `logs/access.log` y `logs/error.log` |

## Instalación y ejecución

Requiere JDK 21+ (el wrapper usa Gradle 9).

```bash
git clone <este-repositorio>
cd mail_telnet_java
cp .env.example .env      # edita credenciales y host
set -a; source .env; set +a

./gradlew test            # pruebas del lexer/parser/despacho (sin red ni BD)
./gradlew run             # demonio:lee correos cada POLL_INTERVAL_MS
./gradlew run --args="--once"   # una sola pasada (ideal para cron)
```

Variables principales: `MAIL_HOST`, `MAIL_POP3_PORT`, `MAIL_SMTP_PORT`, `MAIL_USER`,
`MAIL_PASSWORD`, `MAIL_FROM`, `DB_URL`, `DB_USER`, `DB_PASSWORD`, `POLL_INTERVAL_MS`,
`DELETE_AFTER_PROCESSING`, `APP_NAME`. Ver `.env.example`.

Desarrollo local: PostgreSQL en Docker con usuario `postgres` y base `laravel`; el
`.env` local define `DB_URL=jdbc:postgresql://localhost:5432/laravel` y la contraseña
del contenedor. Si tu base tiene otro nombre, cambia solo `DB_URL`.

## Implementar un sistema nuevo

Todo se reduce a registrar comandos en `App.java`; el resto de la tubería ya existe:

```java
CommandDispatcher dispatcher = new CommandDispatcher();

dispatcher.register("LISPER", (command, db) -> {
    SqlResult result = db.query(
        "SELECT id, nombre, carrera FROM persona WHERE carrera = ? LIMIT 50",
        command.params().get(0)
    );
    return HtmlBuilder.table(result);
});

dispatcher.register("INSPER", (command, db) -> {
    if (command.paramCount() != 7) {
        return HtmlBuilder.error("Se requieren 7 parámetros");
    }
    int affected = db.update(
        "INSERT INTO persona (ci, nombre, apellido, tipo, telefono, celular, correo) " +
        "VALUES (?, ?, ?, ?, ?, ?, ?)",
        command.params().toArray()
    );
    return HtmlBuilder.success("Registro insertado correctamente (" + affected + ")");
});

dispatcher.register("AYUDA", (command, db) -> dispatcher.helpBody());
```

Reglas para los handlers:

1. Usar siempre `db.query(sql, params)` o `db.update(sql, params)` con marcadores `?`.
   **Nunca concatenar parámetros en SQL**; `DataBase` no expone escape de cadenas.
2. Validar cantidad y tipo de parámetros antes de ejecutar.
3. Devolver un fragmento HTML (`HtmlBuilder.success/error/info/table/detailTable`);
   el dispatcher lo envuelve en la plantilla de correo.
4. Las excepciones se registran en `logs/error.log` y se responden al remitente.

## Seguridad y operación

- Sentencias preparadas en todo acceso a datos.
- Credenciales y host fuera del código, por entorno.
- Sanitización de cabeceras SMTP (evita inyección por CRLF) y escape HTML en respuestas.
- Logs de auditoría por correo procesado, comando ejecutado y excepción.
- Sin comandos, tablas ni textos de sistemas anteriores en el código.

Los detalles de extensión están en `DOCS.md`.
