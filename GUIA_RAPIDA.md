# Guía rápida: sistema vía correo

Referencia corta para entender el sistema sin leer todo el README/DOCS.
Para detalle completo: `README.md` y `DOCS.md`.

---

## 1. Idea en una frase

El **asunto** del correo es un comando (`LISPAC["*"]`, `AGENDA["1","2026-11-25"]`).
El sistema lo lee por POP3, lo ejecuta contra PostgreSQL y responde por SMTP con HTML.

---

## 2. Arquitectura

```text
Remitente
   │  Asunto: COMANDO["p1","p2"]
   ▼
POP3 → MailProcessor → Lexer + Parser → CommandDispatcher
                                             │
                                             ▼
                                  Handler registrado (Cu*Commands)
                                             │
                                   DataBase / ReportData
                                             │
                                        HtmlBuilder
                                             │
                                            SMTP
```

| Pieza | Papel |
|---|---|
| `App.java` | Arranca y registra todos los comandos |
| `MailProcessor.java` | Ciclo POP3 → despacho → SMTP |
| `Lexer` / `CommandParser` | Convierten el asunto en `nombre + parámetros` |
| `CommandDispatcher.java` | Busca el handler, produce HTML o error y genera la ayuda |
| `Cu1…Cu8Commands.java` | Lógica de cada caso de uso |
| `DataBase.java` | `query`, `update` y `transaction` con SQL ligado |
| `ReportData.java` | Agregaciones compartidas por CU7 y CU8 |
| `HtmlBuilder.java` + `style.css` | Tablas, alertas, tema visual y enlaces `mailto:` |
| `Config.java` | Configuración por variables de entorno |
| `Log.java` | `logs/access.log` y `logs/error.log` (`[CONEXION]`, `[ANALIZADOR]`) |

---

## 3. Cómo funciona

1. `MailProcessor` conecta a POP3 y lee cada mensaje.
2. **Borra el correo apenas lo lee**, aunque luego falle el SMTP. Todavía no hay idempotencia.
3. Extrae `From` y `Subject` (decodifica RFC 2047) y llama al analizador.
4. El parser produce `ParsedCommand(nombre, parámetros)`.
5. El despachador ejecuta el handler registrado en `App.java`.
6. El handler consulta o escribe en PostgreSQL y devuelve HTML.
7. `HtmlBuilder` aplica el tema de `app.css` y SMTP responde al remitente.
8. Si el resultado trae adjunto (solo `EXPREP`), se usa `sendWithAttachment`.

Modos de ejecución:

```bash
./gradlew run                   # demonio: revisa el buzón cada POLL_INTERVAL_MS
./gradlew run --args="--once"   # una sola pasada, ideal para cron
```

Gramática del asunto:

```text
COMANDO["parámetro1","parámetro2"]
```

- Comillas dobles obligatorias en parámetros; `\"` escapa una comilla.
- UTF-8; `*` se usa como «todos» en varios listados.
- Un error de sintaxis, validación o ejecución se responde como correo de error; no rompe el ciclo.

---

## 4. Convenciones rápidas

| Prefijo / patrón | Significado |
|---|---|
| `LIS…` | Listar registros |
| `VER…` | Ver el detalle de uno por id |
| `INS…` | Crear registro |
| `UPD…` | Actualizar: `["id","campo","valor",…]` |
| `DEL…`, `DELCIT` | Baja lógica o cancelación |
| `REP…` | Reporte agregado |
| `EXPREP` | Reporte en CSV adjunto |
| `AYUDA` / `HELP` | Ayuda general o por comando |

Reglas comunes:

- Fechas: `YYYY-MM-DD`. Rangos inclusivos, máximo **366 días**.
- Límites: `MAX_ROWS=500` en HTML, `REPORT_MAX_ROWS=5000` en CSV.
- Los id se validan como positivos; los campos editables salen de listas blancas.
- Contraseñas generadas: BCrypt y **nunca se devuelven en el correo**.
- Todavía **no hay autorización por rol**.
- CU4, CU5, CU6 y CU7 son de solo lectura; CU8 también, salvo el CSV.

---

## 5. Comandos

La forma más rápida de descubrirlos es `AYUDA["*"]` o `AYUDA["NOMBRE"]`.

### CU1 — usuarios y pacientes

| Consulta | Escritura |
|---|---|
| `LISUSR["*"]`, `LISUSR["rol","paciente"]` | `INSUSR["name","email","phone","rol"]` |
| `VERUSR["id"]`, `BUSUSR["texto"]` | `UPDUSR["id","campo","valor",…]`, `DELUSR["id"]` |
| `LISPAC["*"]`, `LISPAC["doctor_id","3"]`, `VERPAC["id"]` | `INSPAC[…9 datos…]`, `UPDPAC[…]`, `DELPAC["id"]` |

### CU2 — especialidades, doctores y agenda

| Consulta | Escritura |
|---|---|
| `LISESP["*"]`, `LISDOC["*"]`, `VERDOC["id"]`, `LISHOR["doctor_id"]` | `INSESP[…]`, `UPDESP[…]`, `DELESP["id"]` |
| `AGENDA["doctor_id","YYYY-MM-DD"]` → franjas libres/ocupadas | `INSDOC[…]`, `UPDDOC[…]`, `INSHOR[…]`, `UPDHOR[…]`, `DELHOR["id"]` |

### CU3 — citas, consultas y odontograma

| Consulta | Escritura |
|---|---|
| `LISCIT["fecha"]`, `LISCIT["doctor_id","3","2026-11-20"]` | `INSCIT["patient_id","doctor_id","YYYY-MM-DD HH:MM","minutos","motivo"]` |
| `LISCON["patient_id"]`, `VERCON["id"]`, `VERODO["consultation_id"]` | `UPDCIT[…]`, `DELCIT["id"]`, `INSCON[…]`, `UPDCON[…]` |
| — | `REGODO[…]`, `UPDODO[…]`, `DELODO["id"]` |

> `DELODO` todavía elimina físicamente el hallazgo; falta pasar la baja a lógica.

### CU4 — tratamientos (solo lectura)

`LISTRA`, `VERTRA`, `LISPLA`, `VERPLA`, `LISITE`, `LISHIS`, `VERHIS`, `LISREC`, `VERREC`.

Ejemplos: `LISPLA["patient_id","1"]`, `LISREC["consultation_id","1"]`.

### CU5 — inventario (solo lectura)

`LISPROV["*"]`, `LISCAT["*"]`, `LISPRO["*"]`, `VERPRO["id"]`, `LISLOT["product_id"]`,
`VERLOT["id"]`, `LISCOM["*"]`, `VERCOM["id"]`, `STOCK["*"]`,
`ALERTAS["stock"]`, `ALERTAS["vencimiento","30"]`.

### CU6 — pagos QR y comprobantes (solo lectura)

`LISVENTA["*"]`, `VERVENTA["id"]`, `LISPG["*"]`, `VERPG["id"]`, `LISCMP["*"]`,
`VERCOMP["id"]`, `LISPLANP["patient_id"]`, `VERPLANP["id"]`.

### CU7 — auditoría e indicadores (solo lectura)

| Comando | Resultado |
|---|---|
| `LISAUD["desde","hasta"]` | Auditoría del rango |
| `LISAUD["user_id","desde","hasta"]` | Auditoría filtrada por usuario (`*` = todos) |
| `VERAUD["id"]` | Detalle con secretos enmascarados |
| `LISIND["desde","hasta"]` | Indicadores + ocupación por doctor |
| `REPIND["desde","hasta"]` | Reporte completo con ocupación por doctor |

Ocupación: `citas / franjas` sobre horarios activos; columnas
`Doctor | Citas | Franjas | Libres | Ocupación`, con barra monocroma de 12 bloques.

### CU8 — reportes y exportación

| Comando | Resultado |
|---|---|
| `REPING["desde","hasta"]` | Ingresos por día y tipo |
| `REPPAC["desde","hasta"]` | Pacientes nuevos por día |
| `REPTRA["desde","hasta"]` | Planes por estado y doctor |
| `REPSTOCK["*"]` | Stock, mínimos y vencimientos |
| `REPGEN["desde","hasta"]` | Resumen ejecutivo |
| `EXPREP["tipo","desde","hasta"]` | CSV adjunto: `ingresos`, `pacientes`, `tratamientos` o `stock` |

### Ayuda

```text
AYUDA["*"]        → todos los comandos por categoría
AYUDA["AGENDA"]   → detalle de un comando
HELP["LISIND"]    → alias de AYUDA
```

---

## 6. Estado actual y pendientes

**Listo:** infraestructura de correo, parser, dispatcher, HTML con tema de la app,
CU1–CU3 completos, CU4–CU7 de solo lectura, CU8 con CSV.

**Pendiente:** permisos por rol, auditoría automática por comando, idempotencia por
`Message-ID`, fases de escritura de CU4/CU5/CU6, QR real y baja lógica de `DELODO`.

---

## 7. Añadir un comando

1. Crear el handler en el `Cu*Commands.java` correspondiente.
2. Registrarlo en `App.java` con `dispatcher.register("NOMBRE", ...)`.
3. Usar `db.query` / `db.update` / `db.transaction` y devolver HTML con `HtmlBuilder`.
4. Documentar el asunto y añadir un test en `app/src/test/java/org/example/`.
5. La ayuda se genera sola a partir de los metadatos del registro.
