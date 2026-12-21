# Proyecto #1 — Sistemas vía Mail (Básico)

INF513 - Tecnología Web · Gestión 2026-2 · UAGRM

Este README cuenta cómo armamos el sistema, por qué está hecho así y cómo levantarlo. Para ver los comandos rápido, mirá `GUIA_RAPIDA.md`; para el detalle completo, `DOCS.md`.

---

## 1. La idea

La consigna pide un backend que se maneje por correo. En vez de tener una API o un formulario, el usuario escribe el comando en el **asunto** y lo envía a la casilla del grupo. El tema es así de simple:

```text
Asunto: COMANDO["parámetro1","parámetro2"]
```

El sistema lee ese correo por POP3, valida el comando, ejecuta la consulta en PostgreSQL y devuelve la respuesta por SMTP al remitente. Si algo sale mal, también responde por correo, pero con el error. No se queda callado.

Trabajamos sobre la base de una clínica odontológica, así que la mayoría de los comandos son de pacientes, citas, tratamientos, inventario, pagos y reportes. Los ejemplos `LISPER` e `INSPER` de la consigna están más abajo para referencia.

---

## 2. Cómo se procesa un correo

El flujo que seguimos es el del enunciado, con el parser y el despachador en el medio:

```text
[Remitente]
     │  Asunto: COMANDO["p1","p2"]
     ▼
[Buzón del grupo en tecnoweb.org.bo]
     │  lectura periódica por POP3
     ▼
[MailProcessor]
     │  extrae From y Subject, decodifica RFC 2047
     ▼
[Lexer + CommandParser]
     ├─ sintaxis inválida ──────────► [correo de error]
     ▼
[CommandDispatcher]
     ├─ comando desconocido ────────► [correo de error + ayuda]
     ▼
[Cu*Commands + PostgreSQL]
     ├─ fallo al ejecutar ──────────► [correo con el error]
     └─ todo bien ──────────────────► [HtmlBuilder → SMTP → correo al remitente]
```

El analizador del asunto va por este camino:

```text
Subject crudo
  → decodificar B/Q (RFC 2047)
  → Lexer: COMANDO [ "texto" , "texto" ... ] EOF
  → CommandParser: ParsedCommand(nombre, parámetros)
  → CommandDispatcher: busca el handler registrado en App.java
  → respuesta HTML (éxito, datos o error)
```

El lexer aguanta espacios de más, UTF-8 y comillas escapadas dentro de los parámetros (`\"`). Un asunto mal escrito no rompe el demonio: se convierte en un correo de error y se sigue con el siguiente mensaje.

Hay dos formas de correrlo:

- `./gradlew run`: se queda vivo y revisa el buzón cada `POLL_INTERVAL_MS` (15 s por defecto).
- `./gradlew run --args="--once"`: hace una sola pasada. Esta es la que usaríamos desde un `cron`.

---

## 3. Comandos

### Los ejemplos de la consigna

Estos son los dos casos que pide el documento. Sirven para explicar el formato; **no están registrados** en el `App.java` actual porque el despachador quedó cargado con los comandos de la clínica.

**Caso 1 — consultar**

```text
De:       luirfer.camacho@gmail.com
Para:     grupoXXsa@tecnoweb.org.bo
Asunto:   LISPER["*"]
Cuerpo:   (vacío)
```

Se valida que `LISPER` exista, se hace el `SELECT` sobre `persona` y vuelve un correo con el listado. Si falla la conexión o la consulta, vuelve un `Error: ...`.

**Caso 2 — insertar**

```text
De:       luirfer.camacho@gmail.com
Para:     grupoXXsa@tecnoweb.org.bo
Asunto:   INSPER["4715292","Juan Carlos","Perez Seras","Estudiante","33554433","71055123","juanperez@uagrm.edu.bo"]
Cuerpo:   (vacío)
```

Acá se revisa que sean exactamente 7 parámetros. Si falta una comilla, un parámetro o se repite la clave primaria, la respuesta es `Error: [descripción del fallo]`. Si sale bien: `Éxito: Registro insertado correctamente`.

Si queremos ver cómo se agregaría al código, el patrón es este:

```java
dispatcher.register("LISPER", (command, db) -> {
    SqlResult result = db.query(
        "SELECT ci, nombre, apellido, carrera FROM persona LIMIT 50"
    );
    return HtmlBuilder.table(result);
});

dispatcher.register("INSPER", (command, db) -> {
    if (command.paramCount() != 7) {
        return HtmlBuilder.error("Se requieren 7 parámetros");
    }
    db.update(
        "INSERT INTO persona (ci, nombre, apellido, tipo, telefono, celular, correo) " +
        "VALUES (?, ?, ?, ?, ?, ?, ?)",
        command.params().toArray()
    );
    return HtmlBuilder.success("Registro insertado correctamente");
});
```

### Lo que sí responde hoy

Los comandos reales están registrados en `App.java` y agrupados por caso de uso:

| Grupo | Ejemplos |
|---|---|
| Usuarios y pacientes | `LISUSR["*"]`, `INSUSR[...]`, `LISPAC["*"]`, `INSPAC[...]`, `VERPAC["1"]` |
| Especialidades y agenda | `LISESP["*"]`, `LISDOC["*"]`, `AGENDA["1","2026-11-25"]` |
| Citas y odontograma | `LISCIT["2026-11-25"]`, `INSCIT[...]`, `VERODO["1"]` |
| Tratamientos e inventario | `LISPLA["patient_id","1"]`, `STOCK["*"]`, `ALERTAS["vencimiento","30"]` |
| Pagos y comprobantes | `LISPG["*"]`, `VERPLANP["1"]` |
| Auditoría y reportes | `LISAUD["2026-11-01","2026-11-30"]`, `REPING[...]`, `EXPREP["ingresos",...]` |
| Ayuda | `AYUDA["*"]`, `AYUDA["AGENDA"]`, `HELP["LISIND"]` |

La forma más fácil de descubrirlos es mandar `AYUDA["*"]`. La respuesta viene con enlaces `mailto:` listos para hacer clic y rellenar el asunto. El listado completo, con parámetros y reglas, está en `GUIA_RAPIDA.md`.

Algunas reglas que se repiten en todos los comandos: fechas `YYYY-MM-DD`, rangos de hasta 366 días, id positivos y campos editables validados contra listas blancas. Los listados se cortan en `MAX_ROWS` (500) y los CSV en `REPORT_MAX_ROWS` (5000).

---

## 4. Base de datos

En la máquina local usamos PostgreSQL en Docker con la base `laravel`, usuario `postgres` y los datos de la clínica ya cargados. En el laboratorio la consigna indica:

| Dato | Valor del enunciado |
|---|---|
| Servidor web | `https://www.tecnoweb.org.bo/inf513/grupoXXsa` |
| Servidor de correo | `grupoXXsa@tecnoweb.org.bo` (POP3/SMTP) |
| Gestor | `db.tecnoweb.org.bo` (PostgreSQL) |
| Base | `db_grupoXXsa` |
| Usuario | `grupoXXsa` |

`XX` se cambia por el número de grupo. Ninguna credencial real vive en el repositorio: todo sale de `.env` (ver `.env.example`). Si tu base local se llama de otra forma, cambiás solo `DB_URL`.

Las tablas que maneja el sistema están repartidas así:

- **Personas:** `users`, `roles`, `model_has_roles`, `patients`, `doctors`, `specialties`.
- **Agenda y consultas:** `appointments`, `consultations`, `schedules`, odontograma y recetas.
- **Tratamientos:** `treatments`, `treatment_plans`, `treatment_plan_items`, `prescriptions`.
- **Inventario y caja:** `suppliers`, `products`, `batches`, `purchases`, `stock_movements`, `pharmacy_sales`, `payments`, `receipts`, `payment_plans`.
- **Auditoría:** `activity_log`.

El detalle del modelo y la implementación de casos de uso están en `DOCS.md` y en `docs/PLAN_IMPLEMENTACION_CASOS_USO.md`. Los casos de uso dibujados están en <docs/casos de uso.jpg>.

---

## 5. Estructura del proyecto

| Archivo | Para qué sirve |
|---|---|
| `App.java` | Arranque y registro de comandos |
| `MailProcessor.java` | Ciclo POP3 → despacho → SMTP |
| `POP3.java`, `SMTPSend.java` | Protocolos sobre sockets TCP |
| `Lexer.java`, `CommandParser.java`, `ParsedCommand.java` | Gramática del asunto |
| `CommandDispatcher.java`, `CommandHandler.java` | Buscar y ejecutar el handler |
| `Cu1Commands.java` … `Cu8Commands.java` | Lógica de cada caso de uso |
| `DataBase.java`, `SqlResult.java` | Acceso a PostgreSQL con sentencias preparadas |
| `HtmlBuilder.java`, `style.css` | Armado de los correos en HTML |
| `CsvExporter.java`, `ReportData.java` | Adjuntos CSV y agregaciones compartidas |
| `Config.java` | Lectura de variables de entorno |
| `Log.java` | `logs/access.log` y `logs/error.log` |

---

## 6. Cómo ejecutarlo

Necesitamos JDK 21 o más. Gradle 9 se baja solo con el wrapper y las dependencias (`postgresql`, `jbcrypt`, JUnit) vienen de Maven Central.

```bash
git clone <este-repositorio>
cd mail_telnet_java
cp .env.example .env          # editar con los datos reales
set -a; source .env; set +a #para tener las credenciales en el entorno 

./gradlew test                        # pruebas, sin red ni base
./gradlew run --args="--once"         # una pasada
./gradlew run                         # demonio
```

En Windows los pasos son los mismos pero con `.\gradlew.bat` y cargando `.env` desde PowerShell; están en `TUTORIAL_EJECUCION.md`.

Variables principales: `MAIL_HOST`, `MAIL_POP3_PORT`, `MAIL_SMTP_PORT`, `MAIL_USER`, `MAIL_PASSWORD`, `MAIL_FROM`, `DB_URL`, `DB_USER`, `DB_PASSWORD`, `POLL_INTERVAL_MS`, `APP_NAME`, `APP_THEME`, `APP_HIGH_CONTRAST`, `MAX_ROWS` y `REPORT_MAX_ROWS`.

Los correos salen con el tema de la app (`APP_THEME` acepta `ninos`, `jovenes`, `dark` o vacío). Lo que pasa durante la ejecución queda en `logs/access.log` y `logs/error.log`.

---

## 7. Cuidados que tuvimos en cuenta

- Todo acceso a datos usa `PreparedStatement`. No concatenamos parámetros en el SQL.
- Antes de ejecutar, validamos cantidad y tipo de parámetros; los nombres de campo dinámicos salen de listas blancas.
- Las contraseñas nuevas se guardan con BCrypt y nunca se devuelven en el correo.
- Los errores internos se escriben en `error.log`; al usuario le llega un mensaje claro sin traza SQL.
- `Redaction` enmascara asuntos, correos y secretos en los logs.
- Las transacciones confirman o revierten y siempre restauran `autoCommit`.
- Los reportes grandes se cortan o se mandan como CSV con BOM UTF-8.

Queda pendiente la autorización por rol completa, la idempotencia por `Message-ID` (hoy el correo se borra apenas se lee), la fase de escritura de CU4/CU5/CU6, el QR real y pasar `DELODO` a baja lógica. Está marcado así para no decir que está más de lo que está.

---
