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
| `DataBase.transaction` | `<T> T transaction(SqlFunction<T> work)` | Operaciones que abarcan varias sentencias |
| `HtmlBuilder` | `page/error/success/info/table/detailTable`, `setTheme`, `setHighContrast`, `setCommandMailbox`, `commandLink` | Dar formato a la respuesta, aplicar el tema y crear enlaces `mailto:` |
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
- `DataBase`: `connect`, `isConnected`, `query`, `update`, `transaction`, `close`. Sin SQL propio.
  `transaction` desactiva `autoCommit`, confirma al terminar y revierte ante
  `SQLException` o `RuntimeException`, restaurando el modo anterior.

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

## CU1: usuarios y pacientes

`Cu1Commands` cubre once comandos sobre `users`, `patients`, `roles` y
`model_has_roles`: cinco de solo lectura y seis de escritura.

| Parte | Comandos |
|---|---|
| Lectura | `LISUSR`, `VERUSR`, `BUSUSR`, `LISPAC`, `VERPAC` |
| Escritura | `INSUSR`, `UPDUSR`, `DELUSR`, `INSPAC`, `UPDPAC`, `DELPAC` |

Lectura:

- `LISUSR` acepta `LISUSR["*"]` o `LISUSR["rol","nombre"]`. El rol se compara
  con `lower(r.name) = lower(?)`; el `model_type` `App\Models\User` viaja como
  parámetro ligado, no concatenado.
- `VERUSR` selecciona explícitamente las columnas visibles; `password`,
  `remember_token` y `two_factor_*` nunca entran en el `SELECT`.
- `BUSUSR` usa `ILIKE` sobre nombre, email y teléfono con el texto ligado y
  comodines del usuario escapados (`ReportData.likePattern` + `ESCAPE '\'`);
  exige al menos 2 caracteres.
- `LISPAC` filtra por `doctor_id` con `EXISTS` sobre `appointments`, porque
  `patients` no tiene columna de doctor.
- `VERPAC` muestra el perfil completo del paciente y el nombre/email de su
  usuario (`LEFT JOIN users`). Un id inexistente responde con un aviso, no con
  un error de ejecución.
- Los listados usan `LIMIT ?` con `MAX_ROWS + 1`; si se excede el límite se
  devuelve un aviso en lugar de una tabla gigante.

Escritura:

- `INSUSR` valida email único y rol existente (`guard_name='web'`), crea el
  usuario con `BCrypt.hashpw(UUID.randomUUID(), BCrypt.gensalt())` y asigna el
  rol en `model_has_roles`. El hash nunca se devuelve al correo.
- `UPDUSR` y `UPDPAC` reciben pares `campo, valor`; el nombre de columna se
  compara con una lista blanca. El email se valida con una expresión simple y
  se comprueba contra `users` y `patients` excluyendo el registro editado.
- `DELUSR` hace baja lógica y consulta los roles del usuario. Si tiene
  `administrador` o `encargado` y no queda otro activo con ese rol, rechaza la
  operación. La misma guardia (`ensureDeactivationAllowed`) se aplica cuando
  `UPDUSR` o `UPDPAC` cambian `active` a `false` y cuando `DELPAC` desactiva al
  usuario vinculado. La comprobación de "no desactivarse a sí mismo" depende del
  contexto de correo y sigue diferida hasta la fase de permisos.
- `INSPAC` es atómico: calcula `PAC-####` con `MAX+1`, inserta `users`, el rol
  `paciente` y `patients`, validando antes y dentro de la transacción que el
  email y el CI no estén repetidos.
- `UPDPAC` sincroniza `email` y `active` con el usuario vinculado; `DELPAC`
  desactiva paciente y usuario en la misma transacción.
- `booleanValue` acepta `true/false`, `sí/no` y `1/0`; `gender` normaliza
  `Femenino`/`Masculino` (también `F`/`M`) y `birth_date` usa `YYYY-MM-DD` sin
  fechas futuras.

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
  una cita no cancelada. El avance se hace en minutos desde medianoche (no con
  `LocalTime.plusMinutes`) para no envolver a `00:00` ni entrar en bucle; el
  intervalo debe ser positivo.
- Las bajas son lógicas (`active=false`) para no perder referencias históricas.
- Las validaciones lanzan `IllegalArgumentException`; `CommandDispatcher` las
  convierte en un correo «Error de validación» sin registrar traza de error.

## CU3: citas, consultas y odontograma FDI

`Cu3Commands` trabaja sobre `appointments`, `consultations` y
`odontogram_entries`. Doce comandos en tres categorías de ayuda:

| Categoría | Comandos | Tabla principal |
|---|---|---|
| Citas | `LISCIT`, `INSCIT`, `UPDCIT`, `DELCIT` | `appointments` |
| Consultas | `LISCON`, `VERCON`, `INSCON`, `UPDCON` | `consultations` |
| Odontograma | `REGODO`, `VERODO`, `UPDODO`, `DELODO` | `odontogram_entries` |

Detalles de implementación:

- `LISCIT` y `LISCON` aceptan un filtro de día o tres parámetros
  (`"doctor_id"`, id, fecha). El id viaja ligado como `long`; la fecha se valida
  con `ReportData.date` y se convierte a `Timestamp` para el rango del día.
- `INSCIT` comprueba primero que existan paciente y doctor y después descarta
  solapes con citas activas del mismo doctor **o** del mismo paciente. Repite la
  comprobación dentro de `DataBase.transaction` antes del `INSERT` para cerrar
  la ventana de carrera.
- `INSCON` lee `patient_id` y `doctor_id` de la cita, calcula el siguiente
  `CON-####` con `MAX+1`, inserta la consulta y pone la cita `atendida` en la
  misma transacción. Rechaza citas canceladas, inasistentes y duplicados.
- `REGODO` exige consulta abierta; `UPDODO` y `DELODO` operan por id de hallazgo.
  Los nombres de columna de los `UPD*` se comparan con listas blancas y los
  valores se normalizan antes de ligarlos.
- `OdontogramaHtml.render` recibe un `SqlResult` con `tooth`, `surface`,
  `condition` y `notes`. Ordena la arcada superior como `18..11 | 21..28` y la
  inferior como `48..41 | 31..38`, marca cada pieza con la abreviatura de su
  condición (`S`, `C`, `O`, `COR`, `X`, `END`, `IMP`), añade leyenda y detalle por
  cara. El HTML se escapa con `HtmlBuilder.escapeHtml`.
- El CSS del odontograma usa los tokens existentes (`--border`, `--muted`,
  `--muted-foreground`) y tiene variantes para `data-theme='dark'`.

## CU4 (solo lectura): planes, historial y recetas

`Cu4Commands` cubre nueve comandos repartidos en tres categorías de ayuda:

| Categoría | Comandos | Tablas |
|---|---|---|
| Tratamientos | `LISTRA`, `VERTRA` | `treatments` |
| Planes de tratamiento | `LISPLA`, `VERPLA`, `LISITE` | `treatment_plans`, `treatment_plan_items` |
| Historial y recetas | `LISHIS`, `VERHIS`, `LISREC`, `VERREC` | `consultations`, `prescriptions`, `prescription_items` |

Detalles de implementación:

- Es un handler de solo lectura: únicamente invoca `DataBase.query`. No hay
  `update`, `INSERT` ni `DataBase.transaction`; una BD falsa que lanza error en
  esos métodos verifica la regla en `Cu4CommandsTest`.
- `LISTRA` admite `LISTRA["*"]`, sin parámetros o `LISTRA["categoria","nombre"]`.
  La categoría se compara con `lower(t.category) = lower(?)`.
- `LISPLA` acepta `patient_id` o `status` como filtro. El alias `activo` se
  normaliza a `en_progreso` antes de ligarlo; cualquier otro estado se valida
  contra `borrador`, `aprobado`, `en_progreso`, `completado` y `cancelado`.
- `VERPLA` reutiliza el `SELECT` de ítems y calcula el total en Java con
  `ReportData.sumColumn` sobre la columna `subtotal`. Así se pueden comparar el
  total registrado en la cabecera y la suma real de procedimientos.
- `LISHIS` compone el historial con un `UNION ALL` de `consultations`,
  `treatment_plans` y `prescriptions`, con tres parámetros ligados (el mismo
  `patient_id`) y un `LIMIT ?`. Cada evento lleva fecha, tipo, código, detalle
  recortado a 140 caracteres y estado; una receta se marca `con ítems` o
  `sin ítems` según `prescription_items`.
- `VERHIS` reutiliza `OdontogramaHtml.render` con el `SqlResult` de
  `odontogram_entries`, y añade tablas cortas de planes y recetas de esa
  consulta. Si el odontograma supera `MAX_ROWS`, avisa en vez de enviarlo.
- `LISREC` construye el nombre de columna dinámico desde un conjunto blanco
  (`patient_id`, `consultation_id`); el valor del filtro siempre viaja ligado.
  `VERREC` muestra la cabecera, los medicamentos y avisa si la receta está
  incompleta (sin `prescription_items`).
- Los listados usan `LIMIT ?` con `MAX_ROWS + 1` y avisan cuando se excede el
  límite. Los id positivos y las longitudes se validan antes de consultar.

La fase de escritura de CU4 (catálogo, planes, ítems, recetas, totales y
transacciones) sigue pendiente; tampoco hay autorización por rol.

## CU5 (solo lectura): inventario

`Cu5Commands` cubre diez comandos en tres categorías de ayuda:

| Categoría | Comandos | Tablas |
|---|---|---|
| Proveedores y catálogo | `LISPROV`, `LISCAT`, `LISPRO`, `VERPRO` | `suppliers`, `product_categories`, `products` |
| Lotes y compras | `LISLOT`, `VERLOT`, `LISCOM`, `VERCOM` | `batches`, `purchases`, `purchase_items` |
| Stock y alertas | `STOCK`, `ALERTAS` | `products`, `batches` |

Detalles de implementación:

- Es solo lectura: únicamente `DataBase.query`. El trigger
  `trg_stock_movements_after_insert` es el único que modifica `products.stock`
  cuando se inserte un `stock_movements`. La fase de escritura de CU5 sigue
  pendiente y no hay autorización por rol.
- `LISPRO` filtra por `lower(pc.name) = lower(?)` sobre `product_categories`
  mediante `LEFT JOIN`; acepta `"tipo"` y `"categoria"` como nombres de filtro.
  El nombre se toma de una lista blanca y el valor viaja ligado.
- `VERPRO` reutiliza el `SELECT` de lotes de `LISLOT`, con `JOIN products` y
  `LEFT JOIN suppliers`, para mostrar las existencias por lote.
- `LISCOM` acepta `LISCOM["*"]` o un rango validado con `ReportData.range`
  (máximo 366 días). `purchased_at` es `date`, así que el rango usa
  `>= fromSql()` y `< toExclusive()`.
- `VERCOM` calcula el subtotal con `ReportData.sumColumn` sobre los
  `purchase_items` y lo muestra junto al subtotal/total de la cabecera.
- `STOCK` calcula `BAJO`/`NORMAL` en SQL con `stock <= min_stock`, cuenta los
  lotes y obtiene el menor `expiry_date` con una subconsulta agregada.
- `ALERTAS["stock"]` añade `p.stock <= p.min_stock` a la consulta de stock.
  `ALERTAS["vencimiento","días"]` exige 1–365, liga los días en
  `CURRENT_DATE + (? * INTERVAL '1 day')`, incluye lotes ya vencidos y marca el
  plazo con `VENCIDO` o el número de días restantes.
- Los listados usan `LIMIT ?` con `MAX_ROWS + 1`; si se excede el límite se
  devuelve un aviso. Una BD falsa verifica que ningún comando llama a `update`
  ni a `DataBase.transaction`.

## CU6 (solo lectura): pagos QR y comprobantes

`Cu6Commands` cubre ocho comandos en cuatro categorías de ayuda:

| Categoría | Comandos | Tablas |
|---|---|---|
| Ventas de farmacia | `LISVENTA`, `VERVENTA` | `pharmacy_sales`, `pharmacy_sale_items` |
| Pagos QR | `LISPG`, `VERPG` | `payments`, `payment_methods`, `gateway_transactions` |
| Comprobantes | `LISCMP`, `VERCOMP` | `receipts` |
| Planes de pago | `LISPLANP`, `VERPLANP` | `payment_plans`, `payment_plan_installments` |

Detalles de implementación:

- Es solo lectura: únicamente `DataBase.query`. `trg_payments_apply` modifica
  cuotas y planes cuando un pago se marca `pagado`, por lo que esta fase nunca
  inserta ni actualiza `payments`. Una BD falsa verifica que no se llama a
  `update` ni a `DataBase.transaction`.
- `LISVENTA` y `LISCMP` filtran por `sold_at` e `issued_at` con
  `ReportData.range` (máximo 366 días), usando `>= desde` y `< hasta+1`.
  Ambos aceptan `*` o sin parámetros para ver todo.
- `LISPG` acepta `LISPG["status","estado"]` con estados validados contra
  `pendiente`, `pagado` y `anulado`, o un rango sobre `created_at` (para no
  perder pagos pendientes, que tienen `paid_at` nulo).
- `VERVENTA` suma los subtotales de `pharmacy_sale_items` con
  `ReportData.sumColumn` y los compara con el subtotal de la cabecera.
  `VERPLANP` suma `paid_amount` de las cuotas y lo compara con
  `payment_plans.paid_amount`.
- `VERPG` lista las transacciones de la pasarela con id, pasarela,
  `transaction_id`, estado, monto y fecha. Ninguna consulta selecciona
  `qr_payload`, `gateway_response`, `payment_methods.token`,
  `gateway_transactions.request/response` ni `receipts.qr_data`.
- `VERCOMP` es distinto de `VERCOM` (CU5): muestra el comprobante con la
  referencia del pago y el número de venta cuando existen.
- `LISPLANP` exige un `patient_id` positivo y comprueba que el paciente existe;
  `VERPLANP` ordena las cuotas por `number` y avisa si supera `MAX_ROWS`.

La fase de escritura de CU6 (`INSVENTA`, `ADDVENTA`, `CERRVENTA`, `INSPG`,
`CONFPG`, `ANUPG`, `COMPROB`) y la generación/verificación del QR siguen
pendientes; tampoco hay autorización por rol.

## CU7 (solo lectura): auditoría e indicadores

`Cu7Commands` no escribe en la base: solo consulta `activity_log` y reutiliza
`ReportData`, la clase donde ahora viven las agregaciones que antes estaban en
`Cu8Commands`. Así `REPIND` y `REPGEN` ven exactamente los mismos números.

| Comando | Consulta principal |
|---|---|
| `LISAUD` | `activity_log` + `users` (causer), con filtro opcional por `causer_id` |
| `VERAUD` | `activity_log` por id; `properties` y `attribute_changes` se enmascaran |
| `LISIND` / `REPIND` | `ReportData.summary`, `attendanceRows`, `doctorOccupancyRows` y conteo de `activity_log` |
| `REPIND` | además reutiliza `incomeRows`, `patientRows`, `treatmentRows` y `stockRows` |

Detalles:

- `LISAUD` acepta 2 parámetros de fecha o 3 con usuario; `*` en el usuario
  equivale a no filtrar. `VERAUD` valida id positivo y responde «sin registro»
  si no existe.
- El enmascaramiento usa `Redaction` y cubre `password`, `token`, `secret`,
  `two_factor_*` y `qr_payload` con valores de cualquier tipo (texto, número,
  booleano, `null`, objeto o arreglo). También enmascara correos y números largos
  en `description`, tanto en `LISAUD` como en `VERAUD`.
- Los eventos vacíos de los datos de demo se muestran como `registro`.
- `doctorOccupancyRows` agrupa las citas no canceladas del rango por doctor y
  calcula las franjas teóricas con `doctor_schedules.active`, `weekday` y
  `slot_minutes`. `libres = franjas - citas` y `porcentaje = citas / franjas`;
  sin franjas el porcentaje queda vacío y la barra muestra `—`. La consulta usa
  parámetros ligados y el mismo `LIMIT maxRows + 1` que los otros bloques.
- La fase completa (auditoría automática por comando, `Message-ID` e
  idempotencia con `email_messages`) sigue pendiente porque requiere el
  contexto del correo y resolución de usuario.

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
- `CsvExporter` usa `;`, CRLF, cabecera, comillas dobles y BOM UTF-8; las celdas
  que empiezan con `=`, `+`, `@` o `-` (salvo números) se fuerzan a texto para
  evitar fórmulas al abrirlo en Excel. El nombre del adjunto incluye tipo y rango.
  `CommandDispatcher.CommandResult` transporta el archivo hasta `MailProcessor`,
  que invoca `SMTPSend.sendWithAttachment`.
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

Para CU7, `HtmlBuilder.sectionTitle()` emite `<h3 class='section-title'>` con una
regla superior fina; `table(result, "metrics")` alinea los valores a la derecha y
`table(result, "occupancy", 4)` convierte la última columna en una barra de 12
bloques (`█` ocupados, `░` libres) más el porcentaje. La barra usa `primary` sobre
`border` y hereda las variantes `dark`, de segmento y de alto contraste: no añade
colores ni tipografías nuevas.

## Ayuda generada

Cada `register(nombre, categoría, uso, descripción, handler)` almacena un
`CommandInfo`. Las sobrecargas sin categoría usan `General`. `helpBody()` agrupa
los comandos por categoría en un `LinkedHashMap` (orden de registro) y emite un
`<h3>` con una tabla por cada una; `helpFor(nombre)` añade la categoría al detalle.
El orden actual es: Usuarios, Pacientes, Citas, Consultas, Odontograma,
Especialidades, Doctores, Horarios y agenda, Auditoría, Indicadores, Reportes,
Exportación y Ayuda:

```text
AYUDA            → tablas por categoría: comando, uso y descripción
AYUDA["AGENDA"]  → detalle de AGENDA con su categoría
HELP["INSHOR"]   → alias de AYUDA
```

`HtmlBuilder.commandLink(usage, label)` genera los enlaces de la ayuda:

```html
<a href='mailto:grupo04cc@tecnoweb.org.bo?subject=...'><code>LISESP</code></a>
```

El asunto se codifica con `URLEncoder` y los espacios se convierten en `%20`,
así que `LISESP["*"]` queda como
`mailto:grupo04cc@tecnoweb.org.bo?subject=LISESP%5B%22*%22%5D`.
`App.main` llama a `HtmlBuilder.setCommandMailbox(config.fromAddress)` para
rellenar el destinatario; sin configurar, el `mailto:` queda sin buzón.

Si el nombre no existe, `helpFor` devuelve un error seguido del listado general.
La ayuda se construye desde el registro, por lo que no hay textos duplicados
que mantener a mano.

## Notas

- Cada mensaje se marca para borrado (`DELE`) en cuanto se lee, aunque falle el envío de la respuesta.
- `--once` permite sustituir el bucle interno por una tarea programada (`cron`).
- `DataBase.transaction` confirma al terminar incluso si la conexión llegó con
  `autoCommit=false`, revierte ante `SQLException`, `RuntimeException` o `Error`
  y restaura el modo original sin tapar la excepción con un fallo al restaurar.
- Los logs pasan por `Redaction`: no se registran asuntos completos, cuerpos HTML
  ni líneas base64; los errores de ejecución se devuelven al correo de forma genérica.
- Las consultas de detalle traen `MAX_ROWS + 1` filas solo para detectar el
  desbordamiento; `Tables.limited` y `ReportData.limit` evitan enviar la fila extra
  y los totales se calculan únicamente sobre lo mostrado.
