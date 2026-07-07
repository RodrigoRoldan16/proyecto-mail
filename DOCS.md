# DOCS - Sistema de Comandos por Correo Electrónico

## Rama: `feature/command-system`

## Base de datos

Esquema utilizado (tablas originales: `theses`, `thesis_files`, `users`, `careers`):

### `theses`
| Columna | Tipo |
|---|---|
| id | BIGINT PK |
| title | VARCHAR(255) |
| abstract | TEXT |
| tutor | TEXT |
| repo_url | VARCHAR(255) |
| demo_url | VARCHAR(255) |
| user_id | BIGINT |
| category_id | BIGINT |
| career_id | BIGINT |
| type | VARCHAR(100) |
| status | VARCHAR(30) |
| featured | BOOLEAN |
| created_at | TIMESTAMP |
| updated_at | TIMESTAMP |

### `thesis_files`
| Columna | Tipo |
|---|---|
| id | BIGINT PK |
| thesis_id | BIGINT |
| file_path | VARCHAR(255) |
| is_primary | BOOLEAN |

## Arquitectura

```
POP3 ──▶ MailProcessor ──▶ CommandParser ──▶ HtmlBuilder
              │                  │
              ▼                  ▼
         SMTPSend            Lexer
        (responder)       (analex puro)
```

### Flujo

1. `POP3.fetchAllMessages()` — descarga correos
2. Por cada mensaje:
   - Extrae `from` y `subject`
   - `CommandParser.execute(subject, db)` → HTML con `HtmlBuilder`
   - `SMTPSend.send(from, respuesta HTML)` — responde con `Content-Type: text/html`

## Archivos

### `Lexer.java` (Analex puro)
Tokeniza: `COMMAND`, `LBRACKET`, `RBRACKET`, `STRING`, `COMMA`, `EOF`

### `CommandParser.java`
`execute(String subject, DataBase db) → String HTML`
- Lexer → tokens → parsea nombre + params → switch de comandos
- Cada método envuelve su resultado en `HtmlBuilder.page()` o `HtmlBuilder.error()`

### `HtmlBuilder.java`
Genera HTML consistente para todas las respuestas:
- `page(title, body)` — documento HTML completo con estilo CSS
- `error(msg)` — caja roja de error
- `success(msg)` — caja verde de éxito
- `info(msg)` — caja azul informativa
- `tableFromResult(rawText)` — convierte texto `col | col \n val | val` en `<table>`
- `detailTable(title, fields, values)` — tabla clave/valor para un registro
- Escape automático de HTML (`<`, `>`, `&`, `"`)

### `SMTPSend.java`
- `send(from, to, subject, body)` — HTML (`Content-Type: text/html`)
- `sendWithAttachment(...)` — MIME multipart con adjuntos base64

### `DataBase.java`
- `executeSQLWithResult()` ahora incluye nombres de columna como primera línea

## Comandos

| Comando | Uso | Respuesta HTML |
|---|---|---|
| LISTES | `LISTES["*"]` | Tabla con listado |
| LISTES | `LISTES["career_id","5"]` | Tabla filtrada por carrera |
| LISTES | `LISTES["user_id","3"]` | Tabla filtrada por usuario |
| VERTES | `VERTES["42"]` | Tabla detalle de la tesis |
| BUSCAR | `BUSCAR["machine learning"]` | Tabla con resultados |
| CREATES | `CREATES["title","abstract","tutor","user_id","category_id","career_id"]` | Mensaje de éxito |
| DELTES | `DELTES["42"]` | Mensaje de confirmación |
| UPPERTES | `UPPERTES["42","title","Nuevo","status","aprobado"]` | Mensaje de confirmación |
| ARCHIVOS | `ARCHIVOS["42"]` | Tabla con archivos |
| AYUDA | `AYUDA` o `HELP` | Lista todos los comandos con formato y descripción |

## Agregar comando nuevo

1. Agregar `case "NUEVO" -> metodo(params, db)` en el switch de `execute()`
2. Crear el método privado en `CommandParser.java`
3. Usar `HtmlBuilder.page()` para envolver el resultado
