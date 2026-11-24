# Referencia técnica de la plantilla

## Gramática del asunto

```
asunto   := COMANDO [ "[" parametro ( "," parametro )* "]" ]
parametro:= '"' ( cualquier-caracter | '"' | '\\' | '\n' | '\t' | '\r' )* '"'
COMANDO  := [A-Za-z_][A-Za-z0-9_]*
```

- Los espacios en blanco se ignoran entre tokens.
- UTF-8 en asuntos y cuerpo; `MailProcessor` decodifica palabras RFC 2047 (`B` y `Q`).
- Comillas escapadas dentro de parámetros: `COMANDO["dice \"hola\""]`.
- Errores léxicos (cadena sin cerrar, carácter inválido) y sintácticos (falta `]`,
  coma sin parámetro, texto sobrante) producen un correo de error.

## Puntos de extensión

| Componente | Contrato | Cuándo tocarlo |
|---|---|---|
| `CommandHandler` | `String handle(ParsedCommand, DataBase)` | Por cada comando del sistema |
| `CommandDispatcher.register` | nombre → handler y metadatos de ayuda | En `App.main`, al arrancar |
| `CommandDispatcher.registerWithAttachment` | nombre → handler que devuelve `CommandResult` | Comandos que adjuntan archivos |
| `CommandDispatcher.helpBody` / `helpFor` | HTML de ayuda general / por comando | Comandos `AYUDA` y `HELP` |
| `DataBase.query` | `SqlResult query(String sql, Object... params)` | Consultas SELECT |
| `DataBase.update` | `int update(String sql, Object... params)` | INSERT/UPDATE/DELETE |
| `HtmlBuilder` | `page/error/success/info/table/detailTable`, `setTheme`, `setHighContrast` | Dar formato a la respuesta y aplicar el tema |
| `Config` | variables de entorno | Cambiar hosts, puertos, intervalos |

No hace falta modificar `Lexer`, `CommandParser`, `MailProcessor`, `POP3`, `SMTPSend`
ni `SocketServer` para añadir comandos: la comunicación y la ejecución son genéricas.

## Contratos internos

- `Lexer.tokenize()` → tokens `COMMAND, LBRACKET, RBRACKET, STRING, COMMA, EOF`.
  Lanza `LexException` ante entradas fuera de la gramática.
- `CommandParser.parse(subject)` → `ParsedCommand(nombre, List<String> params)`.
  Lanza `ParseException` si la estructura está incompleta.
- `CommandDispatcher.dispatch(subject, db)` → HTML completo. Nunca lanza:
  convierte errores de sintaxis, errores de validación, comandos desconocidos y
  excepciones en correos de error. Los comandos desconocidos incluyen la ayuda.
- `CommandDispatcher.dispatchWithResult(subject, db)` → `CommandResult(html, attachments)`;
  `dispatch` es `dispatchWithResult(...).html()`. Los errores nunca producen adjuntos.
- `POP3`: `connect`, `fetchMessageIds`, `getMessageContent`, `deleteMessage`,
  `disconnect`. Verifica respuestas `+OK`.
- `SMTPSend`: `send` y `sendWithAttachment`. Verifica códigos SMTP y cierra la conexión.
  `MailProcessor` usa el segundo cuando `CommandResult.attachments()` no está vacío.
- `SocketServer`: E/S por líneas UTF-8, dot-stuffing y respuestas multilinea.
- `DataBase`: `connect`, `isConnected`, `query`, `update`, `close`. Sin SQL propio.

## Diseño de un nuevo sistema

1. Definir el esquema y crear las tablas en la BD asignada.
2. Escribir un `CommandHandler` por operación (consulta, inserción, borrado...).
3. Registrar cada handler en `App.main` con `dispatcher.register("NOMBRE", ...)`.
4. Documentar el formato de cada comando en el README del proyecto (la ayuda se
   genera automáticamente con los nombres registrados).
5. Configurar `.env` con buzón, SMTP y PostgreSQL del laboratorio.
6. Ejecutar `./gradlew test` y luego `./gradlew run` (o `--once` desde cron).

## Ejemplo de respuesta

Asunto: `LISPER["*"]`

```html
<!DOCTYPE html> ... <h2>LISPER</h2>
<table><thead><tr><th>id</th><th>nombre</th></tr></thead>
<tbody><tr><td>1</td><td>Ana</td></tr></tbody></table>
```

## Logging de conexión y analizador

`Log` escribe en `logs/access.log` y `logs/error.log` con categorías:

- `[CONEXION]`: conectando, conectado, autenticando, error y cierre de POP3, SMTP y PostgreSQL.
- `[ANALIZADOR]`: llamada al analizador, asunto, comando detectado, permisos, tiempo de ejecución y errores.

Ejemplo:

```text
2026-11-23 21:05:59 INFO  [CONEXION] Conectando a PostgreSQL en jdbc:postgresql://localhost:5432/laravel (usuario postgres) ...
2026-11-23 21:05:59 INFO  [CONEXION] Conexión exitosa a PostgreSQL (jdbc:postgresql://localhost:5432/laravel)
2026-11-23 21:05:59 INFO  [ANALIZADOR] Llamada al analizador de mensajes [mensaje 7] from=... asunto=LISPAC["*"]
```

## Base local y plan de casos de uso

- PostgreSQL local en Docker: base `laravel`, usuario `postgres`, contraseña en `.env`.
- El esquema de la clínica ya existe; no crear tablas de negocio duplicadas.
- Plan completo de CU1–CU8: `docs/PLAN_IMPLEMENTACION_CASOS_USO.md`.

## CU2: especialidades, doctores y horarios

`Cu2Commands` es el primer caso de uso implementado. Usa tres tablas del esquema
existente: `specialties`, `doctors` (con `users`) y `doctor_schedules`, más
`appointments`/`patients` para calcular la agenda.

| Comando | SQL principal |
|---|---|
| `LISESP`, `INSESP`, `UPDESP`, `DELESP` | `specialties` |
| `LISDOC`, `VERDOC`, `INSDOC`, `UPDDOC` | `doctors` + `users` + `specialties` |
| `LISHOR`, `INSHOR`, `UPDHOR`, `DELHOR` | `doctor_schedules` |
| `AGENDA` | `doctor_schedules` + `appointments` + `patients` |

Detalles de implementación:

- Las actualizaciones parciales reciben pares `campo, valor`; el nombre de la
  columna se compara con una lista blanca antes de entrar al SQL dinámico.
- `AGENDA` calcula el día de la semana con `LocalDate.getDayOfWeek()` y divide
  cada bloque activo en franjas de `slot_minutes`, marcando las que se cruzan con
  una cita no cancelada.
- Las bajas son lógicas (`active=false`) para no perder referencias históricas.
- Las validaciones lanzan `IllegalArgumentException`; `CommandDispatcher` las
  convierte en un correo «Error de validación» sin registrar traza de error.

## CU8: reportes y exportación CSV

`Cu8Commands` consulta solo tablas existentes: `payments`, `patients`,
`treatment_plans` + `doctors` + `users`, `products` + `batches` y `appointments`.
No hay escrituras, transacciones ni tablas nuevas.

| Comando | Consulta principal |
|---|---|
| `REPING` | `payments` con `status='pagado'` y `paid_at` en el rango |
| `REPPAC` | `patients` por `created_at`, más totales de activos |
| `REPTRA` | `treatment_plans` agrupado por estado y doctor |
| `REPSTOCK` | `products` con `batches`, mínimos y vencimientos a 30 días |
| `REPGEN` | escalares de caja/pacientes/inventario + citas por estado |
| `EXPREP` | reutiliza las mismas consultas y adjunta el CSV |

Detalles:

- `Range` valida `YYYY-MM-DD`, `desde <= hasta` y 366 días como máximo.
  Para `EXPREP` las fechas son los parámetros 1 y 2 (el 0 es el tipo).
- `MAX_ROWS` y `REPORT_MAX_ROWS` llegan desde `Config` al registrar los comandos.
  El SQL añade `LIMIT ?` con un fila extra para detectar el desbordamiento.
- `CsvExporter` usa `;`, CRLF, cabecera y comillas dobles; el nombre del adjunto
  incluye tipo y rango. `CommandDispatcher.CommandResult` transporta el archivo
  hasta `MailProcessor`, que invoca `SMTPSend.sendWithAttachment`.
- El tipo de exportación se valida contra un mapa blanco; el nombre del archivo
  no se construye con texto del usuario sin validar.

## Tema visual de las respuestas

`style.css` adapta los tokens de `clinicaOdontologica/resources/css/app.css` a correo:
mismos nombres semánticos (`background`, `foreground`, `primary`, `muted`, `border`),
Instrument Sans, radio de `0.625rem` (10px) y variantes `dark`, `ninos`, `jovenes`
y alto contraste. Los tokens se convierten a hexadecimal para funcionar en clientes
que no interpretan `oklch()` ni variables CSS.

`App.main` aplica la configuración con `HtmlBuilder.setTheme(config.appTheme)` y
`HtmlBuilder.setHighContrast(config.appHighContrast)`. `HtmlBuilder.page()` escribe
los atributos `data-segment`, `data-theme` y `data-contrast` en `<html>`.

## Ayuda generada

Cada `register(nombre, uso, descripción, handler)` almacena un `CommandInfo`.
`helpBody()` genera la tabla de comandos y `helpFor(nombre)` el detalle de uno:

```text
AYUDA            → tabla con comando, uso y descripción
AYUDA["AGENDA"]  → detalle de AGENDA
HELP["INSHOR"]   → alias de AYUDA
```

Si el nombre no existe, `helpFor` devuelve un error seguido del listado general.
La ayuda se construye desde el registro, por lo que no hay textos duplicados
que mantener a mano.

## Notas

- Cada mensaje se marca para borrado (`DELE`) en cuanto se lee, aunque falle el envío de la respuesta.
- `--once` permite sustituir el bucle interno por una tarea programada (`cron`).
