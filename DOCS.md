# DOCS - Sistema de Comandos por Correo Electrónico

## Rama: `feature/command-system`

## Arquitectura

### Componentes

```
┌─────────────┐     ┌──────────────────┐     ┌──────────────┐
│   POP3      │────▶│  MailProcessor   │────▶│ CommandParser │
│  (recibir)  │     │  (orquestador)   │     │ (analex +    │
│             │     │                  │     │  comandos)   │
└─────────────┘     └──────────────────┘     └──────┬───────┘
                           │                         │ usa
                           ▼                         ▼
                     ┌────────────┐          ┌────────────┐
                     │ SMTPSend   │          │   Lexer    │
                     │ (responder)│          │(analex puro)│
                     └────────────┘          └────────────┘
```

### Flujo de procesamiento

1. `POP3.fetchAllMessages()` — descarga correos del buzón
2. Por cada mensaje:
   - `extractFrom()` — obtiene el remitente
   - `extractSubject()` — obtiene el asunto
   - `CommandParser.execute(subject, db)` → resultado String
     - Internamente: `Lexer.tokenize()` → tokens → parsea nombre y params → switch de comandos → SQL
   - `SMTPSend.send(from, respuesta)` — envía respuesta

## Archivos

### `Lexer.java` (Analex puro)
- Tokeniza el string de entrada en tokens: `COMMAND`, `LBRACKET`, `RBRACKET`, `STRING`, `COMMA`, `EOF`
- Ignora espacios en blanco
- Soporta strings escapados con `\"`

### `CommandParser.java`
- Único punto de entrada: `execute(String subject, DataBase db) → String`
- Usa el Lexer internamente para tokenizar
- Parsea los tokens: `COMMAND [ STRING ( , STRING )* ]`
- Según el nombre del comando (switch), ejecuta la SQL correspondiente
- Contiene la lógica de todos los comandos como métodos privados

### Comandos implementados

| Comando | Método | SQL |
|---|---|---|
| LISTES | `listar()` | `SELECT * FROM tesis` |
| INSTES | `insertar()` | `INSERT INTO tesis (col1, ...) VALUES (val1, ...)` |
| DELTES | `eliminar()` | `DELETE FROM tesis WHERE tes_cod = ...` |
| UPPERTES | `actualizar()` | `UPDATE tesis SET col1 = val1, ... WHERE tes_cod = ...` |

Para agregar un comando nuevo:
1. Agregar un `case "NUEVO" -> metodoNuevo(params, db)` en el switch de `execute()`
2. Crear el método privado correspondiente en `CommandParser.java`


