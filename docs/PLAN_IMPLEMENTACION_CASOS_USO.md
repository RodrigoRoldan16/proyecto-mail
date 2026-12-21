# Plan de implementación — Sistema de gestión odontológica vía correo

**Proyecto:** INF513 — Tecnología Web / 2026-2  
**Base:** plantilla Email-Driven de este repositorio  
**Casos de uso aprobados:** CU1 a CU8 (`docs/casos de uso.jpg`)  
**Estado:** propuesta de implementación  
**Base de datos local:** PostgreSQL en Docker, base `laravel`, usuario `postgres`, contraseña definida en `.env` (`admin123` en el entorno actual).  
**Esquema:** ya existe (52 tablas, datos de demo, roles/permisos y triggers). **No se deben crear tablas duplicadas.**

---

## 1. Alcance

Implementar los ocho casos de uso aprobados usando el correo electrónico como única interfaz de negocio:

```
Cliente ── Subject: COMANDO["p1","p2"] ──► Buzón POP3
                                               │
                                               ▼
                    MailProcessor (conexión, cabeceras, RFC 2047)
                                               │
                                               ▼
              CommandDispatcher (permisos + auditoría + handler)
                                               │
                                               ▼
              CommandHandler ──► PostgreSQL (PreparedStatement)
                                               │
                                               ▼
                 HtmlBuilder / CSV ──► SMTP (respuesta al remitente)
```

**Fuera de alcance inicial:** interfaz web, app móvil, conciliación bancaria real, firma digital y facturación fiscal. Se integran después como servicios externos.

**Supuestos:**

- Un correo contiene un solo comando en el `Subject`; el cuerpo se ignora.
- El remitente se identifica por `From:` y debe existir como `users.email` activo.
- Fechas `YYYY-MM-DD`, horas `HH:MM`, marcas de tiempo `YYYY-MM-DD HH:MM`, dinero decimal con punto.
- Las respuestas son HTML; los reportes grandes pueden llevar un CSV adjunto.
- Los datos de demo existentes (`@clinica.test`) se reemplazan por correos reales para la defensa o se mapean con una tabla de alias.

---

## 2. Convenciones

### 2.1 Nombres de comandos

| Prefijo | Acción | Ejemplo |
|---|---|---|
| `LIS` | Listar | `LISPAC["*"]` |
| `VER` | Ver detalle | `VERPAC["12"]` |
| `INS` | Insertar cabecera | `INSPAC[...]` |
| `ADD` | Agregar detalle | `ADDREC[...]` |
| `UPD` | Actualizar campos | `UPDUSR["5","phone","70000000"]` |
| `DEL` | Baja lógica / anulación | `DELUSR["5"]` |
| `BUS` | Búsqueda textual | `BUSPAC["ana"]` |
| `REG` | Registrar sub-entidad | `REGODO[...]` |
| `CONF` | Confirmar estado | `CONFPG["9","QR-123"]` |
| `ANU` | Anular | `ANUPG["9","motivo"]` |
| `REP` | Reporte | `REPING["2026-01-01","2026-01-31"]` |
| `EXP` | Exportar adjunto | `EXPREP["ingresos","2026-01-01","2026-01-31"]` |

Sufijos: `USR`, `PAC`, `DOC`, `ESP`, `HOR`, `CIT`, `CON`, `ODO`, `TRA`, `PLA`, `ITE`, `HIS`, `REC`, `PRO`, `PRV`, `CAT`, `LOT`, `COM`, `AJE`, `DIS`, `VTA`, `PAG`, `CMP`, `AUD`, `IND`.

### 2.2 Roles y permisos existentes

La base ya usa el paquete de roles/permisos de Laravel:

| Rol | Permisos actuales |
|---|---|
| `administrador` | 44 (todos) |
| `encargado` | 44 (todos) |
| `doctor` | 18 (agenda, consultas, odontograma, planes, recetas, reportes) |
| `secretaria` | 19 (pacientes, agenda, caja, inventario de lectura, reportes) |
| `paciente` | 5 (portal: citas, historial, pagos, recetas) |

Permisos relevantes ya creados: `users.view/manage`, `patients.view/create/update/delete`, `appointments.view/create/update/delete`, `consultations.view/create/update`, `odontogram.view/manage`, `treatment_plans.view/manage`, `treatments.view/create/update/delete`, `prescriptions.view/create`, `inventory.view/manage`, `payments.view/create/manage`, `reports.view`, `audit.view`, `portal.*`.

**Permisos nuevos sugeridos:** `inventory.dispense` (para que doctor/secretaria despachen recetas) y `receipts.manage` (comprobantes), asignados a `encargado`, `secretaria` y `doctor` según corresponda. Si se prefiere no tocar permisos, usar `inventory.manage` y `payments.manage`.

### 2.3 Reglas de datos

- Tablas y columnas en inglés (ya existen); estados en español según los datos actuales.
- No actualizar `products.stock` directamente: lo hace el trigger `update_product_stock()` al insertar en `stock_movements`.
- No duplicar la lógica de cuotas: el trigger `apply_payment_to_installment()` actualiza `payment_plan_installments` y `payment_plans` cuando el pago pasa a `pagado`.
- Bajas lógicas con `active=false`; no borrar datos clínicos.
- Toda operación multi-tabla va en transacción.
- Fechas de auditoría `created_at`/`updated_at`; zona horaria de reportes `America/La_Paz`.
- Ningún dato clínico completo en `access.log`; la auditoría va a `activity_log`.

### 2.4 Estados observados en la base

| Tabla | Estados |
|---|---|
| `appointments.status` | `programada`, `confirmada`, `atendida`, `no_asistio`, `cancelada` |
| `consultations.status` | `abierta`, `cerrada` |
| `treatment_plans.status` | `borrador`, `aprobado`, `en_progreso`, `completado`, `cancelado` |
| `treatment_plan_items.status` | `pendiente`, `en_progreso`, `completado`, `cancelado` |
| `purchases.status` | `borrador`, `recibida`, `anulada` |
| `payments.status` | `pendiente`, `pagado`, `anulado` |
| `payments.type` | `cuota`, `farmacia`, `tratamiento`, `abono`, `otro` |
| `payment_plans.status` | `activo`, `pagado`, `cancelado` |
| `payment_plan_installments.status` | `pendiente`, `pagado` |
| `pharmacy_sales.status` | `borrador`, `completada`, `anulada` |
| `receipts.status` | `emitido`, `anulado` |
| `stock_movements.type` | `compra`, `venta`, `dispensacion`, `ajuste_entrada`, `ajuste_salida`, `perdida`, `vencimiento` |
| `odontogram_entries.condition` | `sano`, `caries`, `obturado`, `corona`, `ausente`, `endodoncia`, `implante` |

---

## 3. Casos de uso: análisis y flujo

La imagen solo enumera los CU; el detalle siguiente propone actores, flujo y validaciones usando el esquema existente.

### CU1. Gestión de Usuarios (Encargado, Doctor, Pacientes, Secretaria)

**Objetivo:** alta, consulta, actualización y baja lógica de usuarios y perfiles.

**Tablas:** `users`, `patients`, `doctors`, `roles`, `model_has_roles`, `permissions`.

**Flujo típico:**

1. `INSUSR[...]` crea el `users` y asigna rol en `model_has_roles`.
2. Para pacientes, `INSPAC[...]` crea `users` (rol `paciente`) + `patients` en una transacción y genera `code` (`PAC-0001`).
3. `LISUSR`/`LISPAC` consultan con paginación; `UPD*` actualiza campos permitidos.
4. `DEL*` pone `active=false`; un usuario no puede desactivarse a sí mismo.

**Validaciones:** email único, CI única, rol existente, no dejar el sistema sin `encargado`/`administrador` activo, paciente debe tener `first_name`/`last_name`, no exponer `password` ni `two_factor_*`.

**Comandos propuestos:**

| Comando | Parámetros (columnas) | Permiso |
|---|---|---|
| `LISUSR["*"]` / `LISUSR["rol","doctor"]` | filtro por rol | `users.view` |
| `VERUSR["id"]` | id | `users.view` |
| `INSUSR["name","email","phone","rol"]` | 4 | `users.manage` |
| `UPDUSR["id","campo","valor",...]` | `name`, `email`, `phone`, `active` | `users.manage` |
| `DELUSR["id"]` | id | `users.manage` |
| `BUSUSR["texto"]` | nombre/email | `users.view` |
| `LISPAC["*"]` / `LISPAC["doctor_id","3"]` | filtro | `patients.view` |
| `INSPAC["first_name","last_name","ci","birth_date","gender","phone","email","allergies","medical_notes"]` | 9 | `patients.create` |
| `VERPAC["id"]` | id | `patients.view` + propio si es paciente |
| `UPDPAC["id","campo","valor",...]` | `phone`, `email`, `address`, `allergies`, `medical_notes`, `active` | `patients.update` |
| `DELPAC["id"]` | id | `patients.delete` |

**Nota:** `users.password` es `NOT NULL`; el handler genera una contraseña aleatoria con BCrypt y no la envía por correo. El acceso real será por correo hasta que exista portal web.

---

### CU2. Gestión de Especialidades y Horarios

**Objetivo:** catálogo de especialidades, perfil de doctor y disponibilidad semanal.

**Tablas:** `specialties`, `doctors`, `doctor_schedules`.

**Flujo típico:** se registra la especialidad, se asigna al doctor (`specialty_id`) y se cargan bloques horarios. `AGENDA["doctor_id","fecha"]` calcula cupos libres y ocupados combinando `doctor_schedules` con `appointments`.

**Validaciones:** `specialties.name` único; `weekday` 1–7 (1=lunes); `start_time < end_time`; `slot_minutes > 0`; sin solapamiento del mismo doctor; único `(doctor_id, weekday, start_time)` ya impuesto por la base; no modificar horarios con citas futuras sin confirmación.

**Comandos propuestos:**

| Comando | Parámetros | Permiso |
|---|---|---|
| `LISESP["*"]` | — | `specialties.view` |
| `INSESP["name","description","color"]` | 3 | `specialties.manage` |
| `UPDESP["id","campo","valor",...]` | `name`, `description`, `color`, `active` | `specialties.manage` |
| `DELESP["id"]` | id | `specialties.manage` |
| `LISDOC["*"]` / `VERDOC["id"]` | — / id | `users.view` |
| `INSDOC["user_id","specialty_id","license_number","commission_rate","color","notes"]` | 6 | `users.manage` |
| `UPDDOC["id","campo","valor",...]` | perfil doctor | `users.manage` |
| `LISHOR["doctor_id"]` | doctor | `appointments.view` |
| `INSHOR["doctor_id","weekday","start_time","end_time","slot_minutes","room"]` | 6 | `specialties.manage` |
| `UPDHOR["id","campo","valor",...]` | id + pares | `specialties.manage` |
| `DELHOR["id"]` | id | `specialties.manage` |
| `AGENDA["doctor_id","fecha"]` | 2 | `appointments.view` |

---

### CU3. Gestión de Consulta Odontológica (Odontograma Digital)

**Objetivo:** agendar citas, registrar la consulta y dibujar el odontograma por pieza/cara.

**Tablas:** `appointments`, `consultations`, `odontogram_entries`.

**Flujo típico:**

1. `INSCIT` agenda una cita validando horario y solapamiento (`scheduled_at`, `duration_minutes`).
2. Al atenderse, `INSCON["appointment_id",...]` crea la consulta (deriva `patient_id`/`doctor_id` de la cita), genera `code` (`CON-0001`) y marca la cita `atendida`.
3. `REGODO` registra hallazgos por pieza y cara.
4. `VERODO["consultation_id"]` devuelve el odontograma HTML en notación FDI, con
   las dos arcadas, abreviaturas por pieza, leyenda y detalle por cara.

**Validaciones:** cita existente y no cancelada; una consulta por cita; pieza FDI válida (11–48); `surface` en `{oclusal, mesial, distal, vestibular, lingual, palatina}` (puede ser vacía para `sano`); `condition` del catálogo; `consulted_at` no futura; al cerrar la consulta no se agregan hallazgos.

**Comandos propuestos:**

| Comando | Parámetros | Permiso |
|---|---|---|
| `LISCIT["fecha"]` / `LISCIT["doctor_id","id","fecha"]` | filtros | `appointments.view` |
| `INSCIT["patient_id","doctor_id","scheduled_at","duration_minutes","reason"]` | 5 | `appointments.create` |
| `UPDCIT["id","campo","valor",...]` | `status`, `scheduled_at`, `notes` | `appointments.update` |
| `DELCIT["id"]` | id → `cancelada` | `appointments.delete` |
| `LISCON["patient_id"]` / `LISCON["doctor_id","id","fecha"]` | filtros | `consultations.view` |
| `VERCON["id"]` | id | `consultations.view` |
| `INSCON["appointment_id","reason","diagnosis","observations"]` | 4 | `consultations.create` |
| `UPDCON["id","campo","valor",...]` | `status`, `diagnosis`, `observations` | `consultations.update` |
| `REGODO["consultation_id","tooth","surface","condition","notes"]` | 5 | `odontogram.manage` |
| `VERODO["consultation_id"]` | consulta | `odontogram.view` |
| `UPDODO["id","campo","valor",...]` | `condition`, `surface`, `notes` | `odontogram.manage` |
| `DELODO["id"]` | id | `odontogram.manage` |

**Entregable adicional:** `OdontogramaHtml` con arcadas FDI (`18..11 | 21..28` y
`48..41 | 31..38`), abreviaturas por condición, leyenda y detalle por pieza/cara.

---

### CU4. Gestión de Planes de Tratamiento (Historial y Recetas)

**Objetivo:** catálogo de tratamientos, planes con ítems, historial clínico y recetas con varios medicamentos.

**Tablas:** `treatments`, `treatment_plans`, `treatment_plan_items`, `prescriptions`, `prescription_items`; el historial se compone de `consultations` + planes + recetas (no se crea tabla nueva).

**Flujo típico:**

1. `INSPLA` crea el plan (`code` `TP-0001`, estado `borrador`, total 0).
2. `INSITE` agrega procedimientos desde `treatments`; `subtotal = quantity * unit_price` y se recalcula `treatment_plans.total`.
3. `UPDPLA["id","status","aprobado"]` activa el plan; `LISHIS` arma el historial del paciente.
4. `INSREC` crea la cabecera (`code` `RX-0001`) y `ADDREC` agrega medicamentos.
5. `VERREC` devuelve la receta formateada para impresión.

**Validaciones:** plan del paciente; `end_date >= start_date`; `quantity > 0`; costo ≥ 0; no agregar ítems a planes `completado`/`cancelado`; receta requiere al menos un `prescription_items` para considerarse completa; no borrar recetas con dispensación (`dispensations`), solo anular.

**Comandos propuestos:**

| Comando | Parámetros | Permiso |
|---|---|---|
| `LISTRA["*"]` / `VERTRA["id"]` | catálogo | `treatments.view` |
| `INSTRA["code","name","category","description","price","duration_minutes"]` | 6 | `treatments.create` |
| `UPDTRA["id","campo","valor",...]` | catálogo | `treatments.update` |
| `DELTRA["id"]` | id → `active=false` | `treatments.delete` |
| `LISPLA["patient_id"]` / `LISPLA["status","activo"]` | filtros | `treatment_plans.view` |
| `VERPLA["id"]` | id | `treatment_plans.view` |
| `INSPLA["patient_id","doctor_id","consultation_id","start_date","end_date","notes"]` | 6 | `treatment_plans.manage` |
| `UPDPLA["id","campo","valor",...]` | `status`, fechas, notas | `treatment_plans.manage` |
| `DELPLA["id","motivo"]` | 2 | `treatment_plans.manage` |
| `LISITE["treatment_plan_id"]` | plan | `treatment_plans.view` |
| `INSITE["treatment_plan_id","treatment_id","tooth","quantity","unit_price","sessions_planned","notes"]` | 7 | `treatment_plans.manage` |
| `UPDITE["id","campo","valor",...]` | ítem | `treatment_plans.manage` |
| `DELITE["id"]` | id | `treatment_plans.manage` |
| `LISHIS["patient_id"]` | paciente | `consultations.view` / `portal.history` |
| `VERHIS["consultation_id"]` | consulta | `consultations.view` / `portal.history` |
| `LISREC["patient_id"]` / `LISREC["consultation_id"]` | filtro | `prescriptions.view` / `portal.prescriptions` |
| `VERREC["id"]` | id | `prescriptions.view` / `portal.prescriptions` |
| `INSREC["consultation_id","notes"]` | 2 | `prescriptions.create` |
| `ADDREC["prescription_id","medication","presentation","dose","frequency","duration","quantity","instructions"]` | 8 | `prescriptions.create` |
| `DELREC["id"]` | receta | `prescriptions.create` |

**Nota:** `prescriptions` no tiene estado; si se requiere anulación formal, agregar `status` en migración o registrar la anulación en `activity_log` y bloquear si hay dispensación.

---

### CU5. Gestión de Inventario (Lotes, Proveedores, Compras, Ajustes y Dispensación)

**Objetivo:** controlar productos, lotes, compras, ajustes, stock y entrega de medicamentos.

**Tablas:** `suppliers`, `product_categories`, `products`, `batches`, `purchases`, `purchase_items`, `stock_movements`, `dispensations`, `dispensation_items`.

**Automatización existente:** el trigger `trg_stock_movements_after_insert` ejecuta `update_product_stock()` y hace `products.stock = stock + quantity`. Por eso:

- Compra/entrada → `stock_movements.quantity` positiva, `type='compra'` o `ajuste_entrada`.
- Venta/dispensación/pérdida → `stock_movements.quantity` negativa, `type='venta'`, `dispensacion`, `ajuste_salida`, `perdida` o `vencimiento`.
- **Nunca** hacer `UPDATE products SET stock = ...` desde el handler.

**Flujo típico:**

1. `INSPROV` y `INSPRO` crean catálogos.
2. `INSCOM` crea la compra; `ADDCOM` agrega producto/lote, crea/actualiza `batches`, inserta `purchase_items` y `stock_movements` positivo.
3. `AJUSTE` corrige stock con motivo y auditoría.
4. `DISPCAB` + `ADDISP` descuentan stock desde una receta y registran `dispensations`/`dispensation_items` + movimientos negativos.
5. `STOCK` y `ALERTAS` muestran existencias críticas y vencimientos.

**Validaciones:** cantidades > 0; stock suficiente antes de descontar; lote vigente y del producto correcto; `lot_number` único por producto (ya existe); compra `recibida` no editable; dispensación no supera lo recetado; FIFO por `expiry_date`.

**Comandos propuestos:**

| Comando | Parámetros | Permiso |
|---|---|---|
| `LISPROV["*"]` | — | `inventory.view` |
| `INSPROV["name","tax_id","contact_name","phone","email","address"]` | 6 | `inventory.manage` |
| `UPDPROV["id","campo","valor",...]` | proveedor | `inventory.manage` |
| `LISCAT["*"]` / `INSCAT["name","description"]` | categorías | `inventory.view` / `inventory.manage` |
| `LISPRO["*"]` / `LISPRO["tipo","medicamento"]` | filtro | `inventory.view` |
| `VERPRO["id"]` | id | `inventory.view` |
| `INSPRO["category_id","sku","name","description","unit","min_stock","sale_price"]` | 7 | `inventory.manage` |
| `UPDPRO["id","campo","valor",...]` | `category_id`, `sku`, `name`, `min_stock`, `sale_price`, `active` | `inventory.manage` |
| `LISLOT["product_id"]` | producto | `inventory.view` |
| `INSLOT["product_id","supplier_id","lot_number","expiry_date","quantity","unit_cost"]` | 6 | `inventory.manage` |
| `VERLOT["id"]` | id | `inventory.view` |
| `LISCOM["desde","hasta"]` | rango | `inventory.view` |
| `VERCOM["id"]` | id | `inventory.view` |
| `INSCOM["supplier_id","invoice_number","purchased_at","notes"]` | 4 | `inventory.manage` |
| `ADDCOM["purchase_id","product_id","lot_number","expiry_date","quantity","unit_cost"]` | 6 | `inventory.manage` |
| `CERRCOM["purchase_id"]` | compra → `recibida` | `inventory.manage` |
| `AJUSTE["product_id","batch_id","type","quantity","reason"]` | 5 | `inventory.manage` |
| `DISPCAB["prescription_id","notes"]` | 2 | `inventory.dispense` |
| `ADDISP["dispensation_id","product_id","batch_id","quantity"]` | 4 | `inventory.dispense` |
| `STOCK["product_id"]` / `STOCK["*"]` | filtro | `inventory.view` |
| `ALERTAS["stock"]` / `ALERTAS["vencimiento","30"]` | tipo | `inventory.view` |

---

### CU6. Gestión de Pagos QR (Tratamientos, Ventas de Farmacia, Comprobantes)

**Objetivo:** registrar ventas de farmacia, generar pagos QR pendientes, confirmarlos y emitir comprobantes.

**Tablas:** `pharmacy_sales`, `pharmacy_sale_items`, `payments`, `payment_methods`, `payment_plans`, `payment_plan_installments`, `receipts`, `gateway_transactions`.

**Automatización existente:** el trigger `trg_payments_apply` ejecuta `apply_payment_to_installment()`:

- Si `payments.status='pagado'` y `payable_type='installment'`, suma `amount` a la cuota `payable_id`, la marca `pagado` y actualiza el plan.
- Si el pago se anula/elimina, revierte el monto.
- Para pagos de farmacia usar `payable_type='pharmacy_sale'` (el trigger lo ignora, la venta se marca por separado).

**Flujo típico:**

1. `INSVENTA` crea la venta (`sale_number` `VEN-0001`, `status='borrador'`); `ADDVENTA` agrega productos/lotes, calcula totales y descuenta stock con `stock_movements` negativos.
2. `CERRVENTA` pasa la venta a `completada`.
3. `INSPG` registra un pago `pendiente` con `reference` única (`PAY-0001`) y `qr_payload`/`gateway` si se conoce.
4. `CONFPG` confirma (`status='pagado'`, `paid_at=NOW()`); el trigger aplica la cuota si corresponde.
5. `COMPROB` emite `receipts` (`number` `REC-0001`, `status='emitido'`); `VERCOMP` lo muestra.
6. `ANUPG` anula pagos no confirmados con motivo y auditoría.

**Validaciones:** monto > 0 y coincide con la cuota/venta esperada; `reference` única; no confirmar dos veces; no anular pagos con comprobante `emitido`; transiciones permitidas; toda operación de caja auditada.

**Comandos propuestos:**

| Comando | Parámetros | Permiso |
|---|---|---|
| `LISVENTA["desde","hasta"]` | rango | `payments.view` |
| `VERVENTA["id"]` | id | `payments.view` |
| `INSVENTA["patient_id","notes"]` | 2 | `payments.create` |
| `ADDVENTA["pharmacy_sale_id","product_id","batch_id","quantity"]` | 4 | `payments.manage` |
| `CERRVENTA["pharmacy_sale_id"]` | venta → `completada` | `payments.manage` |
| `LISPG["desde","hasta"]` / `LISPG["status","pendiente"]` | filtro | `payments.view` / `portal.payments` |
| `VERPG["id"]` | id | `payments.view` / `portal.payments` |
| `INSPG["patient_id","type","payable_type","payable_id","amount","reference"]` | 6 | `payments.create` |
| `CONFPG["payment_id","gateway_reference"]` | 2 | `payments.manage` |
| `ANUPG["payment_id","motivo"]` | 2 | `payments.manage` |
| `COMPROB["payment_id"]` / `COMPROB["venta","pharmacy_sale_id"]` | 1–2 | `receipts.manage` |
| `VERCOMP["id"]` | id | `payments.view` / `portal.payments` |
| `LISCMP["desde","hasta"]` | rango | `payments.view` |
| `LISPLANP["patient_id"]` | paciente | `payments.view` |
| `VERPLANP["id"]` | plan | `payments.view` |

**Integración QR:** esta fase registra la referencia y confirma con el comprobante del proveedor. La generación de imagen QR (ZXing) y la verificación por API quedan para la fase 5.

---

### CU7. Gestión de Indicadores de Gestión y Auditoría de Acciones

**Objetivo:** medir la operación y dejar trazabilidad de cada comando ejecutado.

**Tablas:** `activity_log` (auditoría), `access_logs`/`visits` (solo referencia web) y nueva `email_messages` para idempotencia.

**Auditoría:** cada `dispatch` registra en `activity_log`:

- `log_name='email'`, `event='command'`.
- `description`: `COMANDO ejecutado` / `COMANDO rechazado`.
- `subject_type`/`subject_id`: entidad afectada (ej. `App\Models\Patient`, id).
- `causer_type='App\\Models\\User'`, `causer_id=usuario`.
- `properties` JSON: `message_id`, `command`, `params` (enmascarados), `success`, `duration_ms`, `error_code`, `sender`.
- `attribute_changes` solo si aplica.

**Indicadores mínimos:**

- Citas por estado y porcentaje de asistencia (`appointments`).
- Ingresos confirmados por día/tipo (`payments.paid_at`, `status='pagado'`).
- Pacientes nuevos (`patients.created_at`).
- Tratamientos por estado y monto (`treatment_plans`, `treatment_plan_items`).
- Stock bajo mínimo (`products.stock <= products.min_stock`) y lotes por vencer (`batches.expiry_date`).
- Pagos pendientes (`payments.status='pendiente'`) y comprobantes emitidos (`receipts`).
- Ocupación por doctor (`appointments` vs `doctor_schedules`).

**Comandos propuestos:**

| Comando | Parámetros | Permiso |
|---|---|---|
| `LISAUD["desde","hasta"]` | rango | `audit.view` |
| `LISAUD["user_id","desde","hasta"]` | filtros | `audit.view` |
| `VERAUD["id"]` | id | `audit.view` |
| `LISIND["desde","hasta"]` | rango | `reports.view` |
| `REPIND["desde","hasta"]` | rango | `reports.view` |

**Idempotencia:** nueva tabla `email_messages`:

| Columna | Tipo | Nota |
|---|---|---|
| `id` | bigserial PK | |
| `message_id` | varchar unique | cabecera `Message-ID` |
| `from_address` | varchar | remitente |
| `subject` | text | asunto |
| `command` | varchar | comando detectado |
| `status` | varchar | `procesado`, `error`, `ignorado` |
| `error` | text | detalle |
| `duration_ms` | integer | |
| `processed_at` | timestamp | |

---

### CU8. Reportes y Estadísticas

**Objetivo:** responder con tablas resumidas y permitir exportar CSV adjunto al correo.

**Tablas:** consultas agregadas sobre `appointments`, `patients`, `treatment_plans`, `products`, `batches`, `payments`, `receipts`, `activity_log`.

**Comandos propuestos:**

| Comando | Contenido | Permiso |
|---|---|---|
| `REPING["desde","hasta"]` | ingresos por día/tipo | `reports.view` |
| `REPPAC["desde","hasta"]` | pacientes nuevos y activos | `reports.view` |
| `REPTRA["desde","hasta"]` | tratamientos por estado y doctor | `reports.view` |
| `REPSTOCK["*"]` | stock, mínimos y vencimientos | `reports.view` |
| `REPGEN["desde","hasta"]` | resumen ejecutivo | `reports.view` |
| `EXPREP["reporte","desde","hasta"]` | CSV adjunto (`ingresos`, `pacientes`, `tratamientos`, `stock`) | `reports.view` |

**Reglas:** rango máximo de 366 días; límite de 500 filas por respuesta HTML; si se supera, responder resumen y pedir acotar; CSV UTF-8 con separador `;`; nombre `reporte_<tipo>_<desde>_<hasta>.csv`; usar `SMTPSend.sendWithAttachment`.

---

## 4. Cambios técnicos previos (Fase 0)

### 4.1 Contexto, permisos y auditoría

```java
public record MailContext(long messageId, String fromAddress,
                          String subject, Instant receivedAt) {}

public record CommandResult(String html, boolean success,
                            List<SMTPSend.Attachment> attachments) {}

@FunctionalInterface
public interface CommandHandler {
    CommandResult handle(MailContext context, ParsedCommand command, DataBase db)
        throws Exception;
}
```

- `CommandDefinition`: handler + permiso requerido + uso/descripción + si audita.
- `CommandDispatcher.register("LISPAC", "patients.view", "LISPAC[\"*\"]", handler)`.
- `dispatch(MailContext, DataBase)` resuelve el usuario:
  - busca `users.email` activo (o alias);
  - obtiene permisos vía `model_has_roles` → `role_has_permissions` → `permissions`;
  - verifica el permiso del comando;
  - para `paciente`, agrega filtro de pertenencia (`patients.user_id = usuario.id`);
  - para `doctor`, filtra por `doctors.user_id = usuario.id`.
- `AuditoriaService.registrar(...)` escribe en `activity_log` y en `logs/access.log`; enmascara contraseñas y datos sensibles.
- `IdempotenciaService` consulta/inserta `email_messages` por `Message-ID` antes de ejecutar.

**Matriz inicial de acceso (permiso ya existente):**

| CU | Comando | Permiso | Roles con permiso |
|---|---|---|---|
| CU1 | `LISUSR`, `INSUSR`, ... | `users.view/manage` | administrador, encargado |
| CU1 | `LISPAC`, `INSPAC`, ... | `patients.*` | administrador, encargado, doctor (view/update), secretaria |
| CU2 | `LISESP`, `INSESP`, ... | `specialties.*` | administrador, encargado; doctor/secretaria view |
| CU2 | `LISHOR`, `AGENDA` | `appointments.view` | administrador, encargado, doctor, secretaria |
| CU3 | `LISCIT`, `INSCIT`, ... | `appointments.*` | administrador, encargado, doctor, secretaria |
| CU3 | `LISCON`, `INSCON`, ... | `consultations.*` | administrador, encargado, doctor; secretaria view |
| CU3 | `REGODO`, `VERODO` | `odontogram.*` | administrador, encargado, doctor |
| CU4 | `LISTRA`, `INSTRA`, ... | `treatments.*` | administrador, encargado; doctor/secretaria view |
| CU4 | `LISPLA`, `INSPLA`, ... | `treatment_plans.*` | administrador, encargado, doctor; secretaria view |
| CU4 | `LISREC`, `INSREC`, ... | `prescriptions.*` | administrador, encargado, doctor; secretaria view |
| CU5 | `LISPRO`, `INSPRO`, `AJUSTE` | `inventory.*` | administrador, encargado; doctor/secretaria view |
| CU5 | `DISPCAB`, `ADDISP` | `inventory.dispense` (nuevo) | administrador, encargado, doctor, secretaria |
| CU6 | `LISPG`, `INSPG`, `CONFPG` | `payments.*` | administrador, encargado, secretaria; doctor view; paciente portal |
| CU6 | `COMPROB`, `VERCOMP` | `receipts.manage` (nuevo) | administrador, encargado, secretaria |
| CU7 | `LISAUD` | `audit.view` | administrador, encargado |
| CU8 | `REP*`, `EXPREP` | `reports.view` | administrador, encargado, doctor, secretaria |

### 4.2 Acceso a datos transaccional

Añadir a `DataBase`:

```java
public <T> T transaction(SqlFunction<T> work) throws SQLException;
public long insertReturning(String sql, Object... params) throws SQLException;
```

`query`/`update` actuales se mantienen; dentro de una transacción los handlers usan el mismo `Connection` para que compra + lote + stock, venta + ítems + stock, pago + comprobante y consulta + odontograma sean atómicos.

### 4.3 Utilidades

- `Validation`: entero, decimal, fecha ISO, timestamp, hora, email, enum, requerido, rango, pieza FDI.
- `OdontogramaHtml`: vista por cuadrantes y leyenda.
- `CsvExporter`: adjuntos para CU8.
- `Pagination`: `LIMIT` y conteo; evita correos gigantes.
- `CodeGenerator`: códigos `PAC-0001`, `CON-0001`, `TP-0001`, `RX-0001`, `VEN-0001`, `PAY-0001`, `REC-0001` de forma segura (secuencia o `MAX+1` en transacción).

### 4.4 Configuración

- `.env` local: `DB_URL=jdbc:postgresql://localhost:5432/laravel`, `DB_USER=postgres`, `DB_PASSWORD` del contenedor.
- Nuevas variables: `AUTH_REQUIRED=true`, `MAX_ROWS=500`, `REPORT_MAX_ROWS=5000`, `AUDIT_ENABLED=true`, `EMAIL_DOMAIN` (si se usan alias).
- No se requieren migraciones de las tablas de negocio: ya existen. Solo `V007__email_messages.sql` y permisos nuevos si se aceptan.

### 4.5 Logging (implementado en esta iteración)

`Log` expone categorías:

- `Log.connection(...)` → `[CONEXION]` en `logs/access.log`.
- `Log.connectionError(...)` → `[CONEXION]` en `logs/error.log` con traza.
- `Log.analyzer(...)` → `[ANALIZADOR]` en `logs/access.log`.
- `Log.analyzerError(...)` → `[ANALIZADOR]` en `logs/error.log`.

Eventos registrados actualmente:

| Evento | Ejemplo |
|---|---|
| Inicio de conexión | `[CONEXION] Conectando a mail.tecnoweb.org.bo:110 ...` |
| Conexión exitosa | `[CONEXION] Conectado a mail.tecnoweb.org.bo:110 | saludo: +OK ...` |
| Error de conexión | `[CONEXION] Error al conectar a ...: Connection refused` |
| Autenticación POP3 | `[CONEXION] Autenticando en POP3 como grupo02cc ...` |
| Conexión PostgreSQL | `[CONEXION] Conectando a PostgreSQL en jdbc:postgresql://localhost:5432/laravel ...` |
| Llamada al analizador | `[ANALIZADOR] Llamada al analizador de mensajes [mensaje 7] from=... asunto=...` |
| Parseo | `[ANALIZADOR] Comando detectado: LISPAC | parámetros: 1` |
| Ejecución | `[ANALIZADOR] Comando LISPAC ejecutado en 43 ms` |
| Error de sintaxis/handler | `[ANALIZADOR] Formato de asunto inválido: ...` |

En Fase 0 se agregan `[ANALIZADOR] Permiso denegado`, `[ANALIZADOR] Auditoría registrada`, `[CONEXION] Enviando respuesta SMTP ...`. No se registran contraseñas; `PASS` ya se enmascara.

---

## 5. Modelo de datos real

### 5.1 Estado actual

La base `laravel` ya contiene **52 tablas** y datos de demostración: 6 usuarios, 5 roles, 44 permisos, 3 pacientes, 2 doctores, 4 citas, 2 consultas, 3 hallazgos de odontograma, 8 tratamientos, 4 planes, 2 recetas, 5 productos, 5 lotes, 1 compra, 1 venta de farmacia, 5 pagos y 4 comprobantes. **No crear las tablas de negocio otra vez.**

### 5.2 Diagrama entidad-relación (tablas existentes)

```mermaid
erDiagram
    ROLES ||--o{ MODEL_HAS_ROLES : asigna
    USERS ||--o{ MODEL_HAS_ROLES : tiene
    USERS ||--o| PATIENTS : perfil
    USERS ||--o| DOCTORS : perfil
    SPECIALTIES ||--o{ DOCTORS : clasifica
    DOCTORS ||--o{ DOCTOR_SCHEDULES : agenda
    PATIENTS ||--o{ APPOINTMENTS : agenda
    DOCTORS ||--o{ APPOINTMENTS : atiende
    APPOINTMENTS ||--o| CONSULTATIONS : genera
    PATIENTS ||--o{ CONSULTATIONS : recibe
    DOCTORS ||--o{ CONSULTATIONS : realiza
    CONSULTATIONS ||--o{ ODONTOGRAM_ENTRIES : registra
    PATIENTS ||--o{ TREATMENT_PLANS : posee
    DOCTORS ||--o{ TREATMENT_PLANS : define
    TREATMENT_PLANS ||--o{ TREATMENT_PLAN_ITEMS : contiene
    TREATMENTS ||--o{ TREATMENT_PLAN_ITEMS : catalogo
    CONSULTATIONS ||--o{ PRESCRIPTIONS : emite
    PRESCRIPTIONS ||--o{ PRESCRIPTION_ITEMS : contiene
    SUPPLIERS ||--o{ BATCHES : suministra
    PRODUCTS ||--o{ BATCHES : identifica
    SUPPLIERS ||--o{ PURCHASES : vende
    PURCHASES ||--o{ PURCHASE_ITEMS : contiene
    PRODUCTS ||--o{ PURCHASE_ITEMS : incluye
    PRODUCTS ||--o{ STOCK_MOVEMENTS : mueve
    BATCHES ||--o{ STOCK_MOVEMENTS : afecta
    PRESCRIPTIONS ||--o{ DISPENSATIONS : surte
    DISPENSATIONS ||--o{ DISPENSATION_ITEMS : contiene
    PRODUCTS ||--o{ DISPENSATION_ITEMS : entrega
    PATIENTS ||--o{ PHARMACY_SALES : compra
    PHARMACY_SALES ||--o{ PHARMACY_SALE_ITEMS : contiene
    PRODUCTS ||--o{ PHARMACY_SALE_ITEMS : vende
    PATIENTS ||--o{ PAYMENTS : realiza
    PAYMENTS ||--o| RECEIPTS : genera
    PHARMACY_SALES ||--o| RECEIPTS : genera
    TREATMENT_PLANS ||--o{ PAYMENT_PLANS : financia
    PAYMENT_PLANS ||--o{ PAYMENT_PLAN_INSTALLMENTS : divide
    PAYMENTS ||--o{ GATEWAY_TRANSACTIONS : registra
    USERS ||--o{ ACTIVITY_LOG : ejecuta
```

### 5.3 Diccionario por CU

| CU | Tablas | Columnas clave / restricciones |
|---|---|---|
| CU1 | `users`, `patients`, `doctors`, `roles`, `model_has_roles` | `users.email` único; `patients.code`/`ci`/`user_id` únicos; perfil `patients.*`; rol en `model_has_roles` |
| CU2 | `specialties`, `doctors`, `doctor_schedules` | `specialties.name` único; `doctor_schedules (doctor_id,weekday,start_time)` único; `weekday` 1–7 |
| CU3 | `appointments`, `consultations`, `odontogram_entries` | `consultations.code` único; `appointment_id` FK; `tooth` 11–48; estados y superficies válidos |
| CU4 | `treatments`, `treatment_plans`, `treatment_plan_items`, `prescriptions`, `prescription_items` | `treatments.code` único; `treatment_plans.code` único; `prescriptions.code` único; `unit_price`, `subtotal`, `total` ≥ 0 |
| CU5 | `suppliers`, `product_categories`, `products`, `batches`, `purchases`, `purchase_items`, `stock_movements`, `dispensations`, `dispensation_items` | `products.sku` único; `batches (product_id,lot_number)` único; `stock` cambia por trigger; `quantity` firmada en movimientos |
| CU6 | `pharmacy_sales`, `pharmacy_sale_items`, `payments`, `payment_methods`, `payment_plans`, `payment_plan_installments`, `receipts`, `gateway_transactions` | `pharmacy_sales.sale_number` único; `payments.reference` único; `receipts.number` único; trigger de cuotas |
| CU7 | `activity_log`, `email_messages`, `access_logs` | `activity_log.properties` JSON; `email_messages.message_id` único |
| CU8 | consultas sobre las tablas anteriores | límites de filas y rango; `reports.view` |

### 5.4 Triggers existentes (usar, no duplicar)

| Trigger | Función | Efecto |
|---|---|---|
| `trg_stock_movements_after_insert` | `update_product_stock()` | `products.stock += stock_movements.quantity` |
| `trg_payments_apply` | `apply_payment_to_installment()` | Aplica/revierte pagos `pagado` sobre cuotas y planes |
| `trg_payments_reverse_on_delete` | `apply_payment_to_installment()` | Revierte al eliminar un pago |
| `trg_visits_counter` | `increment_page_visit_counter()` | Contador web (no aplica al correo) |

### 5.5 Nueva migración mínima

`V007__email_messages.sql`:

- Tabla `email_messages` (sección CU7) con `message_id` único e índices `(status, processed_at)`.
- Permisos nuevos si se aprueban: `inventory.dispense`, `receipts.manage`.
- Opcional: índice único parcial para evitar duplicados de odontograma en la misma consulta/pieza/cara, solo si se confirma que no se requiere historial múltiple en la misma consulta.

---

## 6. Plan por fases

| Fase | Alcance | Entregables | Estimación |
|---|---|---|---|
| **F0. Adaptación a la base existente** | `MailContext`, permisos Spatie, auditoría `activity_log`, `email_messages`, transacciones, validadores, códigos, logging adicional | Cambios en `CommandHandler`, `CommandDispatcher`, `DataBase`; `V007`; pruebas | 3–4 días |
| **F1. CU1 + CU2** | Usuarios/perfiles, especialidades, doctores, horarios y agenda | Handlers, comandos, HTML, pruebas de permisos | 4–5 días |
| **F2. CU3 + CU4** | Citas, consultas, odontograma, tratamientos, planes, historial y recetas | `OdontogramaHtml`, transacciones, pruebas | 5–6 días |
| **F3. CU5 + CU6** | Inventario, compras, lotes, ajustes, dispensación, ventas, pagos y comprobantes | Handlers que usan los triggers existentes, pruebas de stock/caja | 5–6 días |
| **F4. CU7 + CU8** | Auditoría, indicadores, reportes y exportación CSV | `AuditoriaService` sobre `activity_log`, consultas agregadas, `CsvExporter` | 4 días |
| **F5. Cierre** | Seguridad, rendimiento, datos de demo, documentación y ensayo | README/PUDS, seed/alias de correos, guion de defensa, `.tar.gz` | 3 días |

**Total estimado:** 24–28 días de trabajo efectivo (4–5 semanas calendario con dedicación parcial).

**Dependencias:** F1–F4 dependen de F0; CU7 se alimenta de todos los CU; CU8 se implementa al final para usar datos reales.

---

## 7. Estrategia de pruebas

### 7.1 Unitarias

- `Lexer`, `CommandParser`, validadores, generador de códigos y matriz de permisos.
- Casos límite: comillas escapadas, UTF-8, fechas/horas inválidas, montos negativos, piezas dentales fuera de rango, IDs inexistentes.
- Cada comando: parámetros válidos, faltantes, sobrantes y tipos incorrectos.

### 7.2 Integración

- PostgreSQL real en Docker (o Testcontainers) con el esquema y datos existentes.
- Handlers que escriben: commit, rollback, stock (trigger) y cuotas (trigger).
- Aislamiento: cada prueba usa una transacción que se revierte o un esquema de prueba.
- Verificar que no se duplique stock ni cuotas al reintentar.

### 7.3 End-to-end

- Buzón de prueba: enviar correo real con asunto y verificar respuesta SMTP.
- Flujo completo por CU (alta → consulta → actualización → baja).
- Reintento: si falla el SMTP de respuesta, comprobar idempotencia por `Message-ID`.

### 7.4 Seguridad

- Inyección SQL en todos los parámetros (debe fallar por prepared statements).
- Remitente no registrado / rol insuficiente → error sin filtrar datos.
- Inyección de cabeceras CRLF en asunto/respuesta.
- Acceso de un paciente a datos de otro.
- Correos gigantes, comandos repetidos y adjuntos malformados.

### 7.5 Rendimiento y operación

- Lote de 100 correos sin degradación.
- Reportes con límite de filas y tiempo de respuesta < 10 s.
- Rotación de logs y tamaño máximo de correo.

---

## 8. Entorno local y despliegue

### 8.1 PostgreSQL en Docker

Configuración actual del `.env`:

```dotenv
DB_URL=jdbc:postgresql://localhost:5432/laravel
DB_USER=postgres
DB_PASSWORD=<contraseña del contenedor>
```

Verificación:

```bash
docker ps
PGPASSWORD=admin123 psql -h localhost -U postgres -d laravel -c '\dt'
```

El esquema ya está cargado. Si se levanta desde cero, importar el dump de la aplicación Laravel; **no** ejecutar las migraciones de negocio propuestas en versiones anteriores de este plan.

### 8.2 Migración adicional

- `V007__email_messages.sql`: tabla de idempotencia y permisos nuevos.
- `seed` opcional: alias de correos reales, paciente/doctor adicional y datos de demostración.

### 8.3 Correos de prueba

La base tiene usuarios de demostración (`admin@clinica.test`, `encargado@clinica.test`, `doctor@clinica.test`, `doctor2@clinica.test`, `secretaria@clinica.test`, `paciente@clinica.test`). Para la defensa:

1. Actualizar `users.email` con correos reales, o
2. Crear `email_aliases` (nueva tabla) `email → user_id` y resolver por alias, o
3. Mantener los `.test` y usar un buzón de pruebas que reescriba el remitente.

La opción 1 es la más simple; la 2 conserva los datos de demo.

### 8.4 Ejecución

```bash
set -a; source .env; set +a
./gradlew test
./gradlew run                 # demonio
./gradlew run --args="--once" # cron
```

En el laboratorio, usar `cron` o `systemd` con `--once`; el modo demonio sirve para pruebas.

---

## 9. Riesgos y decisiones abiertas

| Riesgo | Impacto | Mitigación |
|---|---|---|
| El correo no autentica realmente al usuario | Suplantación de remitente | Whitelist, auditoría, confirmación para operaciones sensibles |
| Correos de demo `@clinica.test` | No pueden enviar/recibir | Actualizar emails o tabla de alias |
| Datos clínicos en correos | Privacidad | Respuestas mínimas, IDs, no incluir diagnósticos completos salvo al doctor/paciente |
| QR sin proveedor real | No se valida pago automáticamente | Registrar referencia y confirmar manualmente; fase posterior con API |
| Correos duplicados o reenvíos | Doble inserción/cobro | `email_messages` por `Message-ID`; claves únicas |
| Stock actualizado dos veces | Inventario inconsistente | Usar solo `stock_movements`; nunca `UPDATE products.stock` |
| Cuotas actualizadas dos veces | Caja inconsistente | Usar el trigger de pagos y evitar lógica duplicada |
| Correos grandes | Límite SMTP y lentitud | Paginación, límite de filas, CSV adjunto |
| Zona horaria | Fechas de citas/pagos | Guardar hora local del laboratorio y reportar en `America/La_Paz` |
| Esquema en evolución | Pérdida de datos | Migraciones versionadas y backups del volumen Docker |

**Decisiones pendientes con el equipo:**

1. Correos reales para los 6 usuarios de demo (o tabla de alias).
2. Si el paciente puede agendar por correo o solo consultar.
3. Si se implementará generación de QR (ZXing) o solo registro/confirmación.
4. Política de retención de auditoría y datos clínicos.
5. Formato del comprobante (HTML/PDF) y numeración.

---

## 10. Criterios de aceptación y Definition of Done

Un CU se considera terminado cuando:

- Todos sus comandos están registrados, documentados y con ejemplos.
- Permiso y pertenencia verificados con pruebas (paciente solo sus datos; doctor solo sus pacientes).
- Validaciones de tipos, rangos, estados y unicidad implementadas.
- Operaciones multi-tabla usan transacción y rollback probado.
- Se usan los triggers existentes para stock y cuotas.
- Respuesta HTML clara en éxito y error (con código de error).
- Logs `[CONEXION]` y `[ANALIZADOR]` presentes; auditoría en `activity_log`.
- Pruebas unitarias e integración en verde.
- README/Manual de comandos actualizado.
- Demo reproducible con los datos de la base.

---

## 11. Entregables del proyecto

- Código fuente con handlers de CU1–CU8.
- `docs/PLAN_IMPLEMENTACION_CASOS_USO.md` (este documento).
- Manual de comandos por CU con ejemplos de asunto.
- Diagrama MER y diccionario de datos (basado en el esquema real).
- `V007__email_messages.sql` y permisos nuevos.
- Datos de demo/alias de correos.
- Documento técnico PUDS y presentación de defensa.
- Archivo `2026-2_INF513-P1_grupoXXsa.tar.gz` y repositorio GitHub actualizado.

---

## Anexo A. Gramática y ejemplos

```
asunto := COMANDO [ "[" parametro ( "," parametro )* "]" ]
parametro := '"' texto escapado '"'
```

Ejemplos válidos:

```text
LISPAC["*"]
VERPAC["1"]
INSPAC["María","López","12345678","1992-04-18","Femenino","70000000","maria@example.com","Penicilina",""]
INSCIT["1","1","2026-11-25 09:00","30","Dolor molar"]
LISCIT["2026-11-25"]
REPING["2026-11-01","2026-11-30"]
EXPREP["ingresos","2026-11-01","2026-11-30"]
```

Errores esperados:

```text
LISPAC[        → Error de sintaxis: se esperaba ']'
INSPAC["a",]   → Error de sintaxis: parámetro vacío tras coma
VERPAC["abc"]  → Error de validación: id debe ser entero
REGODO["1","99","oclusal","caries",""] → Error: pieza FDI inválida
```

## Anexo B. Orden sugerido de implementación

1. F0: contexto, permisos, auditoría, `email_messages`, transacciones, códigos.
2. CU1 (usuarios) y CU2 (especialidades/horarios): habilitan pacientes/doctores y agenda.
3. CU3 (citas/consulta/odontograma) y CU4 (tratamientos/planes/recetas): núcleo clínico.
4. CU5 (inventario) y CU6 (caja/pagos): núcleo operativo, usando triggers.
5. CU7 (auditoría/indicadores) y CU8 (reportes/exportación): cierre analítico.
6. F5: seguridad, datos demo, documentación y ensayo de defensa.
