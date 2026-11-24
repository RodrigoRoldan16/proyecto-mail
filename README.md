# Plantilla Java para sistemas vía correo (Email-Driven)

Infraestructura lista para implementar **cualquier sistema gobernado por comandos en el Asunto**
de un correo. Incluye conexiones POP3/SMTP sobre sockets, ejecución PostgreSQL con sentencias
preparadas, lexer/parser del asunto, orquestación, respuestas HTML y logging.

Para una lectura rápida de arquitectura, flujo y comandos: **`GUIA_RAPIDA.md`**.

El despachador arranca vacío: el proyecto registra los comandos en `App.java`.
Los scripts de ejemplo (`LISPER`, `INSPER`) al final de este documento son
ilustrativos y **no** están registrados en la aplicación.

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
       ├─ excepción del handler         → correo de ERROR genérico (detalle en logs)
       └─ éxito                         → correo de CONFIRMACIÓN / datos
```

## Documentación del sistema a implementar

- `docs/PLAN_IMPLEMENTACION_CASOS_USO.md`: plan detallado de CU1–CU8, comandos, permisos, tablas reales, fases y pruebas.
- `docs/casos de uso.jpg`: imagen con los casos de uso aprobados.

La base local (`laravel`) ya contiene el esquema y los datos de la clínica: usuarios, roles/permisos,
pacientes, doctores, citas, consultas, odontograma, tratamientos, planes, recetas, inventario, caja y auditoría.

## Casos de uso implementados

### CU1: usuarios y pacientes

`Cu1Commands.java` cubre la consulta y la escritura de `users`, `patients`,
`roles` y `model_has_roles`. La autorización por rol sigue diferida; la única
regla de rol aplicada es la protección del último `administrador`/`encargado`
activo.

| Comando | Parámetros | Descripción |
|---|---|---|
| `LISUSR` / `LISUSR["*"]` | — | Lista usuarios con sus roles y perfil de paciente/doctor |
| `LISUSR["rol","paciente"]` | 2 | Filtra por rol (sin distinción de mayúsculas) |
| `VERUSR["id"]` | 1 | Detalle del usuario; nunca incluye `password`, `remember_token` ni `two_factor_*` |
| `INSUSR["name","email","phone","rol"]` | 4 | Crea usuario con contraseña BCrypt y asigna el rol |
| `UPDUSR["id","campo","valor",...]` | id + pares | Actualiza `name`, `email`, `phone` o `active` |
| `DELUSR["id"]` | id | Baja lógica (`active=false`) |
| `BUSUSR["texto"]` | 1 | Busca por nombre, email o teléfono (mínimo 2 caracteres) |
| `LISPAC` / `LISPAC["*"]` | — | Lista pacientes con su usuario asociado |
| `LISPAC["doctor_id","3"]` | 2 | Pacientes con cita con ese doctor |
| `VERPAC["id"]` | 1 | Detalle del paciente: código, datos de contacto, alergias y notas |
| `INSPAC["first_name","last_name","ci","birth_date","gender","phone","email","allergies","medical_notes"]` | 9 | Crea usuario, rol `paciente` y ficha `PAC-####` en transacción |
| `UPDPAC["id","campo","valor",...]` | id + pares | Actualiza `phone`, `email`, `address`, `allergies`, `medical_notes` o `active` |
| `DELPAC["id"]` | id | Baja lógica del paciente y de su usuario |

Reglas:

- Email único en `users` y `patients`; CI único en `patients`. El email se
  compara sin distinguir mayúsculas.
- `INSUSR` e `INSPAC` generan una contraseña aleatoria, la guardan con BCrypt
  y **no la incluyen en la respuesta**.
- `INSPAC` deriva el nombre del usuario de `first_name + last_name`, normaliza
  el género a `Femenino`/`Masculino`, valida `birth_date` ISO no futura y
  genera el código con `MAX+1` dentro de la transacción.
- `UPDPAC` sincroniza `email` y `active` con el usuario vinculado; `DELPAC`
  desactiva ambos registros.
- La baja del último `administrador` o `encargado` activo se rechaza en todas
  las vías: `DELUSR`, `UPDUSR[... "active","false"]`, `UPDPAC` y `DELPAC`.
- Los campos de `UPD*` se validan contra listas blancas.
- `BUSUSR` escapa `%` y `_` antes de armar el `ILIKE`, así que un comodín en el
  texto buscado no devuelve toda la tabla.

Los roles se obtienen con `string_agg` sobre `model_has_roles`, usando el
`model_type` `App\Models\User` como parámetro ligado. El campo `active` se
muestra como `Sí`/`No`. Los listados respetan `MAX_ROWS` (500 por defecto).

### CU2: especialidades, doctores y horarios

`Cu2Commands.java` implementa CU2 completo y se registra en `App.main` con
`Cu2Commands.register(dispatcher, config.maxRows)`. No incluye autorización por
rol todavía. `LISESP` y `LISDOC` respetan `MAX_ROWS`, y `AGENDA` calcula las
franjas en minutos para no dar la vuelta a medianoche.

| Comando | Parámetros | Descripción |
|---|---|---|
| `LISESP["*"]` / `LISESP["texto"]` | filtro opcional | Lista especialidades (id, nombre, descripción, color, activo) |
| `INSESP["nombre","descripción","color"]` | 2–3 | Crea una especialidad; el nombre es único |
| `UPDESP["id","campo","valor",...]` | id + pares | Actualiza `name`, `description`, `color` o `active` |
| `DELESP["id"]` | id | Baja lógica (`active=false`) |
| `LISDOC["*"]` / `LISDOC["texto"]` | filtro opcional | Lista doctores con su especialidad |
| `VERDOC["id"]` | id | Detalle de un doctor |
| `INSDOC["user_id","specialty_id","matrícula","comisión","color","notas"]` | 1–6 | Crea el perfil de doctor para un usuario existente |
| `UPDDOC["id","campo","valor",...]` | id + pares | Actualiza `specialty_id`, `license_number`, `hire_date`, `commission_rate`, `color`, `notes`, `active` |
| `LISHOR["doctor_id"]` | doctor_id | Horarios del doctor |
| `INSHOR["doctor_id","weekday","inicio","fin","slot_minutes","consultorio"]` | 5–6 | Crea un bloque; `weekday` 1–7, horas `HH:MM` |
| `UPDHOR["id","campo","valor",...]` | id + pares | Actualiza cualquier campo del horario |
| `DELHOR["id"]` | id | Baja lógica del horario |
| `AGENDA["doctor_id","YYYY-MM-DD"]` | 2 | Franjas del día según horario y citas existentes |

Reglas de validación:

- Nombre de especialidad y matrícula son únicos (comparación sin distinguir mayúsculas en el nombre).
- `weekday` entre 1 (lunes) y 7 (domingo); `start_time < end_time`; `slot_minutes` entre 1 y 480.
- No se permiten bloques activos solapados para el mismo doctor y día.
- Los campos de `UPD*` se validan contra una lista blanca; un campo desconocido devuelve
  «Error de validación».
- `DEL*` nunca borra filas: desactiva (`active=false`) para conservar el historial.
- Para dar de baja un doctor: `UPDDOC["id","active","false"]`.

Ejemplo de correo:

```text
Para:      grupo04cc@tecnoweb.org.bo
Asunto:    AGENDA["1","2026-11-25"]
Cuerpo:    (vacío)
```

Respuesta: tabla con cada franja del miércoles, indicando `libre` u `ocupado`,
el paciente y el motivo de la cita.

### CU3: citas, consultas y odontograma FDI

`Cu3Commands.java` implementa el ciclo completo de citas, consultas y odontograma.
Se registra en `App.main` con `Cu3Commands.register(dispatcher, config.maxRows)`.
Todavía no hay autorización por rol.

| Comando | Parámetros | Descripción |
|---|---|---|
| `LISCIT["fecha"]` | 1 | Citas de un día |
| `LISCIT["doctor_id","3","2026-11-20"]` | 3 | Citas de un doctor en un día |
| `INSCIT["patient_id","doctor_id","YYYY-MM-DD HH:MM","minutos","motivo"]` | 5 | Agenda una cita; valida solapes del doctor y del paciente |
| `UPDCIT["id","campo","valor",...]` | id + pares | Actualiza `status`, `scheduled_at`, `duration_minutes`, `reason` o `notes` |
| `DELCIT["id"]` | id | Cancela la cita (baja lógica a `cancelada`) |
| `LISCON["patient_id"]` | 1 | Consultas del paciente |
| `LISCON["doctor_id","3","2026-11-20"]` | 3 | Consultas de un doctor en un día |
| `VERCON["id"]` | id | Detalle de la consulta con su odontograma |
| `INSCON["appointment_id","motivo","diagnóstico","observaciones"]` | 4 | Crea la consulta desde la cita y la marca `atendida` |
| `UPDCON["id","campo","valor",...]` | id + pares | Actualiza `status`, `consulted_at`, `reason`, `diagnosis` u `observations` |
| `REGODO["consultation_id","tooth","surface","condition","notes"]` | 5 | Registra un hallazgo en una consulta abierta |
| `VERODO["consultation_id"]` | id | Odontograma FDI completo de la consulta |
| `UPDODO["id","campo","valor",...]` | id + pares | Actualiza `condition`, `surface` o `notes` de un hallazgo |
| `DELODO["id"]` | id | Elimina un hallazgo |

Reglas:

- El filtro por doctor usa **tres parámetros**: `"doctor_id"`, el id y la fecha.
  Con dos parámetros se responde «Error de validación».
- Estados de cita: `programada`, `confirmada`, `atendida`, `no_asistio`, `cancelada`.
  Estados de consulta: `abierta`, `cerrada`. No se pueden agregar hallazgos a una
  consulta cerrada.
- Caras: `oclusal`, `mesial`, `distal`, `vestibular`, `lingual`, `palatina`
  (también se admite vacía). Condiciones: `sano`, `caries`, `obturado`, `corona`,
  `ausente`, `endodoncia`, `implante`. La pieza FDI va de `11` a `48`.
- `INSCON` deriva paciente y doctor de la cita, genera `CON-0001` con `MAX+1`,
  inserta la consulta y marca la cita atendida dentro de una transacción.
  `DataBase.transaction` confirma o revierte y restaura `autoCommit`.
- Los campos de `UPD*` se validan contra listas blancas antes de construir el SQL.

El odontograma se genera en **notación FDI estándar** con `OdontogramaHtml`:
arcada superior `18 17 16 15 14 13 12 11 | 21 22 ... 28` e inferior
`48 47 46 45 44 43 42 41 | 31 32 ... 38`, abreviaturas por pieza, leyenda de
condiciones y detalle por pieza/cara. Los colores y la tipografía salen de los
mismos tokens que el resto de correos.

Ejemplo:

```text
Asunto: VERODO["1"]
```

### CU4 (solo lectura): planes, historial y recetas

`Cu4Commands.java` implementa nueve comandos de consulta sobre `treatments`,
`treatment_plans`, `treatment_plan_items`, `consultations`, `prescriptions` y
`prescription_items`. No escribe en la base: las altas, bajas y actualizaciones
(`INSTRA`, `INSPLA`, `INSITE`, `INSREC`, `ADDREC`, …) quedan para la fase de
escritura de CU4. Se registra con `Cu4Commands.register(dispatcher, config.maxRows)`.

| Comando | Parámetros | Descripción |
|---|---|---|
| `LISTRA` / `LISTRA["*"]` | — | Catálogo de tratamientos con precio, duración y estado |
| `LISTRA["categoria","Prevención"]` | 2 | Tratamientos de una categoría |
| `VERTRA["id"]` | id | Detalle de un tratamiento |
| `LISPLA` / `LISPLA["*"]` | — | Todos los planes de tratamiento |
| `LISPLA["patient_id","1"]` | 2 | Planes de un paciente |
| `LISPLA["status","en_progreso"]` | 2 | Planes por estado (`activo` es alias de `en_progreso`) |
| `VERPLA["id"]` | id | Cabecera del plan, ítems y total recalculado |
| `LISITE["treatment_plan_id"]` | id | Procedimientos del plan con pieza FDI y subtotal |
| `LISHIS["patient_id"]` | id | Historial clínico: consultas + planes + recetas |
| `VERHIS["consultation_id"]` | id | Consulta con odontograma, planes y recetas |
| `LISREC["patient_id","1"]` | 2 | Recetas de un paciente |
| `LISREC["consultation_id","1"]` | 2 | Recetas de una consulta |
| `VERREC["id"]` | id | Receta lista para imprimir con sus medicamentos |

Reglas:

- Estados de plan: `borrador`, `aprobado`, `en_progreso`, `completado` y
  `cancelado`. El alias `activo` se convierte a `en_progreso`.
- Las piezas de los ítems se muestran en notación FDI (por ejemplo `46`).
- `LISHIS` usa un `UNION ALL` de las tres fuentes, ordenado por fecha, con
  hasta 140 caracteres de detalle por evento.
- `VERPLA` suma los subtotales de sus ítems y muestra el total calculado
  junto al total registrado.
- `VERREC` avisa si la receta no tiene medicamentos: no se considera completa.
- Los filtros y los id van ligados; los nombres de campo dinámicos salen de
  listas blancas. Ningún comando escribe ni abre transacciones.

Ejemplo:

```text
Asunto: LISHIS["1"]
```

### CU5 (solo lectura): inventario

`Cu5Commands.java` implementa diez comandos de consulta sobre `suppliers`,
`product_categories`, `products`, `batches`, `purchases`, `purchase_items` y
`stock_movements`. No escribe en la base: el trigger
`trg_stock_movements_after_insert` ya mantiene `products.stock`, y las altas,
compras, ajustes y dispensaciones quedan para la fase de escritura de CU5.

| Comando | Parámetros | Descripción |
|---|---|---|
| `LISPROV["*"]` | — | Proveedores con NIT, contacto y estado |
| `LISCAT["*"]` | — | Categorías con su cantidad de productos |
| `LISPRO` / `LISPRO["*"]` | — | Catálogo de productos con stock y precio |
| `LISPRO["tipo","Medicamentos"]` | 2 | Productos filtrados por categoría |
| `VERPRO["id"]` | id | Detalle del producto con sus lotes |
| `LISLOT["product_id"]` | id | Lotes del producto con vencimiento y costo |
| `VERLOT["id"]` | id | Detalle de un lote |
| `LISCOM` / `LISCOM["*"]` | — | Todas las compras |
| `LISCOM["desde","hasta"]` | 2 | Compras por rango de fechas (máximo 366 días) |
| `VERCOM["id"]` | id | Compra con ítems y subtotal recalculado |
| `STOCK` / `STOCK["*"]` | — | Existencias, mínimos, estado y próximo vencimiento |
| `STOCK["product_id","5"]` | 2 | Existencias de un producto |
| `ALERTAS["stock"]` | 1 | Productos en o por debajo del mínimo |
| `ALERTAS["vencimiento","30"]` | 2 | Lotes vencidos o que vencen en esos días (1–365) |

Reglas:

- `LISPRO` admite `"tipo"` y `"categoria"` como filtros; ambos comparan el
  nombre de la categoría sin distinguir mayúsculas.
- `STOCK` marca `BAJO` cuando `stock <= min_stock`. `ALERTAS` reutiliza esa
  consulta y añade los lotes vencidos o próximos a vencer.
- `VERCOM` suma los subtotales de `purchase_items` y los compara con el total
  registrado en la cabecera.
- Ningún comando actualiza `products.stock` ni abre transacciones; los valores
  de filtros van ligados y los campos dinámicos salen de listas blancas.

Ejemplo:

```text
Asunto: ALERTAS["vencimiento","30"]
```

### CU6 (solo lectura): pagos QR y comprobantes

`Cu6Commands.java` implementa ocho comandos de consulta sobre `pharmacy_sales`,
`pharmacy_sale_items`, `payments`, `payment_methods`, `receipts`, `gateway_transactions`,
`payment_plans` y `payment_plan_installments`. No confirma pagos, no emite
comprobantes ni abre transacciones: el trigger `trg_payments_apply` se encarga
de aplicar los pagos a las cuotas. La fase de escritura y la generación de la
imagen QR quedan pendientes.

| Comando | Parámetros | Descripción |
|---|---|---|
| `LISVENTA` / `LISVENTA["*"]` | — | Ventas de farmacia |
| `LISVENTA["desde","hasta"]` | 2 | Ventas por rango de fechas (máximo 366 días) |
| `VERVENTA["id"]` | id | Venta con productos, lotes y subtotal recalculado |
| `LISPG` / `LISPG["*"]` | — | Todos los pagos |
| `LISPG["desde","hasta"]` | 2 | Pagos por fecha de registro |
| `LISPG["status","pendiente"]` | 2 | Pagos por estado (`pendiente`, `pagado`, `anulado`) |
| `VERPG["id"]` | id | Pago con sus transacciones de pasarela |
| `LISCMP` / `LISCMP["*"]` | — | Comprobantes emitidos |
| `LISCMP["desde","hasta"]` | 2 | Comprobantes por rango de fechas |
| `VERCOMP["id"]` | id | Comprobante con su pago o venta asociada |
| `LISPLANP["patient_id"]` | id | Planes de pago del paciente con su avance |
| `VERPLANP["id"]` | id | Plan de pago con cuotas y total pagado |

Reglas de privacidad: nunca se muestran `payment_methods.token`,
`payments.qr_payload`, `payments.gateway_response`, `receipts.qr_data` ni
`gateway_transactions.request/response`. Las transacciones de pasarela solo
exponen id, pasarela, id de transacción, estado, monto y fecha.

Reglas adicionales:

- `VERVENTA` suma los subtotales de `pharmacy_sale_items` y los compara con el
  subtotal de la cabecera; `VERPLANP` hace lo propio con `paid_amount`.
- Los filtros van ligados, los id se validan como positivos y los estados salen
  de listas blancas. Ningún comando escribe ni abre transacciones.

Ejemplo:

```text
Asunto: VERPG["1"]
```

### CU7 (solo lectura): auditoría e indicadores

`Cu7Commands.java` consulta `activity_log` y reutiliza las agregaciones de
`ReportData` (las mismas de CU8). No escribe en la base ni crea la tabla
`email_messages` de idempotencia: esa parte queda para la fase completa de CU7.

| Comando | Parámetros | Descripción |
|---|---|---|
| `LISAUD["desde","hasta"]` | 2 | Auditoría del rango, ordenada por fecha |
| `LISAUD["user_id","desde","hasta"]` | 3 | Filtra por usuario; `*` significa todos |
| `VERAUD["id"]` | 1 | Detalle de un registro, con contraseñas/tokens enmascarados |
| `LISIND["desde","hasta"]` | 2 | Indicadores del rango y ocupación por doctor |
| `REPIND["desde","hasta"]` | 2 | Reporte con ocupación, citas, ingresos, planes, stock y auditoría |

Indicadores incluidos: ingresos confirmados, pacientes nuevos, pagos pendientes,
planes en progreso, stock bajo, lotes por vencer, comprobantes emitidos,
asistencia a citas y registros de auditoría. `LISIND` y `REPIND` añaden una tabla
**Ocupación por doctor** con `Doctor | Citas | Franjas | Libres | Ocupación`: cada
cita no cancelada del rango ocupa una franja teórica de los horarios activos de
ese doctor, y el porcentaje es `citas / franjas`. La barra de 12 bloques es
monócroma y codifica ese mismo porcentaje. Los rangos y límites son los mismos
que CU8; si un bloque supera `MAX_ROWS`, se pide acotar o usar `EXPREP`.

### CU8: reportes y estadísticas

`Cu8Commands.java` implementa los reportes agregados y la exportación CSV. Es de
solo lectura: no crea tablas, no usa transacciones y todavía no aplica permisos
por rol. Se registra en `App.main` con los límites de configuración:

```java
Cu8Commands.register(dispatcher, config.maxRows, config.reportMaxRows);
```

| Comando | Parámetros | Descripción |
|---|---|---|
| `REPING["desde","hasta"]` | 2 | Ingresos confirmados por día y tipo, con total |
| `REPPAC["desde","hasta"]` | 2 | Pacientes nuevos por día, activos y total histórico |
| `REPTRA["desde","hasta"]` | 2 | Planes de tratamiento por estado y doctor |
| `REPSTOCK["*"]` | 0–1 | Stock frente al mínimo, lotes y vencimientos a 30 días |
| `REPGEN["desde","hasta"]` | 2 | Resumen ejecutivo con citas, caja, planes e inventario |
| `EXPREP["tipo","desde","hasta"]` | 3 | CSV adjunto: `ingresos`, `pacientes`, `tratamientos` o `stock` |

Reglas:

- Fechas `YYYY-MM-DD`; `desde <= hasta` y rango máximo de **366 días**.
- `REPSTOCK` ignora el rango: siempre evalúa el stock actual y los vencimientos
  a 30 días desde la fecha de la zona `America/La_Paz`.
- Un reporte HTML con más de `MAX_ROWS` filas (500 por defecto) no se envía como
  tabla: la respuesta pide acotar el rango o usar `EXPREP`.
- `REPORT_MAX_ROWS` (5000 por defecto) limita las filas del CSV; si se supera,
  el adjunto contiene solo las primeras y el correo lo advierte.
- El CSV es UTF-8 con separador `;`, cabecera incluida y comillas dobles para
  escapar separadores/comillas. Nombre: `reporte_<tipo>_<desde>_<hasta>.csv`.

Ejemplo:

```text
Asunto: EXPREP["ingresos","2026-11-01","2026-11-30"]
```

La respuesta incluye una vista previa de hasta 10 filas y el CSV adjunto.
`MailProcessor` elige `SMTPSend.sendWithAttachment` cuando el comando devuelve
archivos; los demás comandos siguen usando `send`.

## Ayuda por correo

`HelpCommands.java` registra los comandos de ayuda, disponibles sin parámetros
o con el nombre de un comando:

| Comando | Descripción |
|---|---|
| `AYUDA` / `AYUDA["*"]` | Comandos agrupados por categoría, con uso y descripción |
| `AYUDA["AGENDA"]` | Categoría, uso y descripción de un comando concreto |
| `HELP` / `HELP["AGENDA"]` | Alias de `AYUDA` |

Ejemplos:

```text
Asunto: AYUDA
Asunto: AYUDA["INSHOR"]
Asunto: HELP["AGENDA"]
```

La ayuda se genera desde los metadatos que cada comando registra con
`dispatcher.register(nombre, categoría, uso, descripción, handler)`, así que
nunca queda desactualizada. Las categorías usadas son: Usuarios, Pacientes,
Citas, Consultas, Odontograma, Especialidades, Doctores, Horarios y agenda,
Auditoría, Indicadores, Reportes, Exportación y Ayuda.

**Clic para redactar:** el nombre y el uso de cada comando son enlaces
`mailto:` al buzón configurado en `MAIL_FROM`, con el `subject` rellenado con
el comando completo. Por ejemplo, pulsar `LISESP["*"]` abre un correo hacia
`grupo04cc@tecnoweb.org.bo` con asunto `LISESP["*"]`; el usuario solo debe
enviarlo. El detalle de un comando (`AYUDA["COMANDO"]`) ofrece el mismo enlace.

Si el comando no existe, se responde con un error y el listado de comandos
disponibles. Los correos con comandos desconocidos también incluyen la ayuda
general.

## Estructura

| Archivo | Responsabilidad |
|---|---|
| `App.java` | Arranque; aquí se registran los comandos del sistema |
| `Cu1Commands.java` | CU1: consulta y escritura de usuarios y pacientes |
| `Cu2Commands.java` | CU2: especialidades, doctores, horarios y agenda |
| `Cu3Commands.java` | CU3: citas, consultas y odontograma FDI |
| `Cu4Commands.java` | CU4 (solo lectura): tratamientos, planes, historial y recetas |
| `Cu5Commands.java` | CU5 (solo lectura): proveedores, catálogo, lotes, compras y stock |
| `Cu6Commands.java` | CU6 (solo lectura): ventas, pagos QR, comprobantes y planes de pago |
| `OdontogramaHtml.java` | Renderizador FDI del odontograma (arcadas, leyenda y detalle) |
| `Cu7Commands.java` | CU7 (solo lectura): auditoría e indicadores |
| `Cu8Commands.java` | CU8: reportes agregados y exportación CSV |
| `ReportData.java` | Consultas agregadas, ocupación por doctor y validación de rangos compartidas por CU7/CU8 |
| `CsvExporter.java` | Serialización CSV UTF-8 y nombre del adjunto |
| `HelpCommands.java` | `AYUDA` / `HELP`, generados desde los metadatos del registro |
| `Config.java` | Configuración por variables de entorno (sin credenciales en el código) |
| `MailProcessor.java` | Ciclo POP3 → despacho → SMTP (con o sin adjuntos), cabeceras y RFC 2047 |
| `POP3.java`, `SMTPSend.java`, `SocketServer.java` | Protocolos sobre sockets TCP, UTF-8 |
| `Lexer.java`, `CommandParser.java`, `ParsedCommand.java` | Gramática del asunto |
| `CommandHandler.java`, `CommandDispatcher.java` | Punto de extensión y despacho |
| `DataBase.java`, `SqlResult.java` | PostgreSQL con `PreparedStatement` |
| `HtmlBuilder.java`, `style.css` | Respuestas HTML genéricas |
| `Log.java` | `logs/access.log` y `logs/error.log` |

## Instalación y ejecución

Requiere JDK 21+ (el wrapper usa Gradle 9). Las dependencias (`postgresql`,
`jbcrypt` y JUnit) se resuelven desde Maven Central.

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
`APP_NAME`, `APP_THEME`, `APP_HIGH_CONTRAST`, `MAX_ROWS`, `REPORT_MAX_ROWS`.
Ver `.env.example`.

El estilo de los correos replica el tema de `clinicaOdontologica` (Instrument Sans,
radio de 10px, paleta neutra con `primary` casi negro y tablas con separadores
solo horizontales). Los títulos de sección se separan con una regla fina, los
números usan `tabular-nums` y la ocupación se lee con una barra de 12 bloques en
`primary`/`border`, sin colores nuevos. `APP_THEME` admite `ninos`, `jovenes` y
`dark`; si se deja vacío se usa el tema neutro. `APP_HIGH_CONTRAST=true` activa
la variante de alto contraste.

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
4. Las excepciones se registran en `logs/error.log`; el correo de ejecución es
   genérico para no filtrar SQL ni columnas. Los errores de validación sí devuelven
   el mensaje al remitente.

## Seguridad y operación

- Sentencias preparadas en todo acceso a datos.
- Credenciales y host fuera del código, por entorno.
- Cabeceras SMTP sin caracteres de control y escape HTML en respuestas.
- `Redaction` enmascara asuntos, correos, números largos y secretos en logs y en
  la auditoría de CU7; el cuerpo del correo y el base64 de adjuntos no se loguean.
- `DataBase.transaction` confirma o revierte siempre y restaura `autoCommit` sin
  ocultar el error original.
- Las tablas de detalle cortan la fila extra de `MAX_ROWS + 1` y calculan totales
  solo sobre las filas mostradas; los CSV llevan BOM UTF-8 y neutralizan fórmulas.
- Logs de auditoría por correo procesado, comando ejecutado y excepción.

Los detalles de extensión están en `DOCS.md`.
