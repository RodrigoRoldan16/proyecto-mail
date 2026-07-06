---
title: "Sistema de Ejecución Remota de Comandos SQL vía Correo Electrónico utilizando Sockets en Java"
author:
  - "Grupo 01CC"
date: "2026"
keywords: [sockets, POP3, SQL, Java, correo electrónico, base de datos]
abstract: |
  El presente proyecto desarrolla un sistema basado en sockets TCP/IP en Java
  que integra los protocolos POP3 y SMTP con una base de datos PostgreSQL.
  La aplicación se conecta a un servidor de correo, autentica credenciales,
  recupera mensajes, extrae términos de búsqueda del asunto (Subject) para
  construir y ejecutar consultas SQL, y envía los resultados al remitente
  mediante SMTP.
lang: es
---
\newpage

<!-- ================================================================ -->
<!-- NIVEL 1: Centrado, Negrita (APA 7)                                -->
<!-- ================================================================ -->

# I. Introducción

El presente proyecto consiste en el desarrollo de un sistema que integra
los protocolos POP3 (*Post Office Protocol v3*) y SMTP (*Simple Mail
Transfer Protocol*) con el lenguaje Java y una base de datos PostgreSQL,
con el objetivo de permitir la ejecución remota de consultas SQL a
través del correo electrónico. La aplicación se conecta a un servidor
POP3, autentica credenciales, recupera los mensajes disponibles,
extrae términos de búsqueda desde los asuntos (*Subject*) de los
correos para construir y ejecutar consultas SQL sobre una base de datos
remota, y finalmente envía los resultados al remitente mediante SMTP.

\newpage

# II. Antecedentes y Justificación

El proyecto se enmarca en la asignatura Tecnología Web, cuyo objetivo
es el aprendizaje práctico de la comunicación en red mediante sockets
TCP/IP en Java. Los protocolos SMTP, POP3 y Telnet, junto con la
conectividad a bases de datos PostgreSQL, constituyen el eje temático
para comprender cómo operan los protocolos de la capa de aplicación
sobre una conexión orientada a flujo.

La justificación de este proyecto radica en su carácter formativo:
permite integrar conceptos fundamentales de redes —como handshakes,
comandos de protocolo, manejo de flujos de entrada/salida y parsing de
respuestas— en una aplicación concreta que combina varios servicios.
Al implementar un cliente POP3 desde cero y conectarlo con una base de
datos PostgreSQL mediante JDBC, se consolida la comprensión de cómo
interoperan sistemas heterogéneos a través de una red, competencia
esencial en la formación en ingeniería de computación y
telecomunicaciones.

\newpage

# III. El Problema

## Situación Problemática

En el proceso de aprendizaje de protocolos de comunicación en red, los
estudiantes enfrentan la dificultad de integrar múltiples servicios
(SMTP, POP3, bases de datos) en una sola aplicación práctica. Los
ejemplos aislados no permiten comprender cómo estos protocolos
interoperan en un escenario real, limitando la asimilación de conceptos
como handshakes, comandos de protocolo, manejo de flujos y parsing de
respuestas.

## Formulación del Problema

¿Cómo desarrollar una aplicación basada en sockets TCP/IP en Java que
integre los protocolos SMTP y POP3 con una base de datos PostgreSQL,
permitiendo ejecutar consultas SQL a través del correo electrónico,
como herramienta para el aprendizaje práctico de protocolos de
comunicación en la asignatura Tecnología Web?

\newpage

# IV. Objetivos

## Objetivo General

Comprender el funcionamiento de los protocolos SMTP y POP3 mediante la
implementación de una aplicación Java basada en sockets TCP/IP que
integre el envío y recepción de correos electrónicos con una base de
datos PostgreSQL, estableciendo una base sólida para el desarrollo de
sistemas de comunicación en red.

## Objetivos Específicos

1. Implementar un cliente POP3 en Java que permita la autenticación,
   listado y recuperación de mensajes desde un servidor de correo.
2. Implementar un cliente SMTP en Java que permita el envío de correos
   electrónicos a través de sockets TCP/IP.
3. Desarrollar una capa de conexión a base de datos PostgreSQL mediante
   JDBC para la ejecución de consultas SQL.
4. Integrar los módulos POP3 y SMTP con la base de datos para ejecutar
   consultas extraídas del asunto de los correos y enviar los resultados
   de vuelta al remitente.
5. Aplicar los conceptos de handshake, comandos de protocolo, flujos de
   entrada/salida y parsing de respuestas en un proyecto integrador.

\newpage

# V. Metodología

El proyecto se desarrolló siguiendo un enfoque práctico e incremental,
basado en la implementación progresiva de módulos independientes que
luego se integraron en una aplicación final. Se utilizó el lenguaje
Java 21 con el gestor de dependencias Gradle.

Las etapas del desarrollo fueron:

1. **Estudio de los protocolos**: Análisis de los comandos y respuestas
   de los protocolos SMTP (puerto 25) y POP3 (puerto 110) mediante
   conexiones manuales con Telnet.
2. **Implementación de SocketServer**: Clase genérica para manejar la
   conexión TCP/IP, flujos de entrada/salida y lectura multilínea.
3. **Implementación del cliente POP3**: Conexión, autenticación
   (USER/PASS), listado de mensajes (LIST) y recuperación (RETR).
4. **Implementación del cliente SMTP**: Conexión y comandos de
   protocolo (HELO, MAIL FROM, RCPT TO, DATA) para envío de correos.
5. **Implementación de la capa de base de datos**: Conexión JDBC a
   PostgreSQL y ejecución de consultas SQL.
6. **Integración**: Módulo SelectQuery que orquesta la recuperación de
   mensajes, extracción del asunto y el remitente, ejecución de
   consultas SQL y envío de resultados por SMTP.
7. **Pruebas**: Verificación de cada módulo de forma individual y en
   conjunto contra el servidor mail.tecnoweb.org.bo.

\newpage

# VI. Marco Teórico

### Sockets TCP/IP

Un socket es un punto de comunicación bidireccional entre procesos a
través de una red. Definido originalmente por Berkeley Software
Distribution (BSD), proporciona una interfaz de programación que
permite a las aplicaciones enviar y recibir datos utilizando los
protocolos TCP (orientado a conexión) o UDP (sin conexión). En Java,
la clase `java.net.Socket` implementa un socket cliente TCP/IP,
mientras que `java.net.ServerSocket` implementa el lado servidor
(RFC 147).

### Protocolo SMTP (RFC 5321)

SMTP (*Simple Mail Transfer Protocol*) es el protocolo estándar para
la transferencia de correo electrónico entre servidores. Opera sobre
TCP en el puerto 25 (o 587 para *submission*). Utiliza comandos en
texto plano como `EHLO`, `MAIL FROM`, `RCPT TO`, `DATA` y `QUIT`.
Cada comando genera una respuesta de tres dígitos. El protocolo puede
probarse manualmente mediante Telnet para comprender el handshake y
el intercambio de comandos.

### Protocolo POP3 (RFC 1939)

POP3 (*Post Office Protocol v3*) permite a un cliente recuperar
correos electrónicos desde un servidor. Opera sobre TCP en el puerto
110. Las transacciones siguen tres fases: autorización (`USER`, `PASS`),
transacción (`STAT`, `LIST`, `RETR`, `DELE`) y actualización (`QUIT`).
Las respuestas multilínea finalizan con un punto (`.`) en una línea
independiente. Al igual que SMTP, puede explorarse directamente con
Telnet para fines de aprendizaje.

### Telnet como herramienta de aprendizaje (RFC 854)

Telnet es un protocolo de terminal remota que permite establecer
conexiones TCP/IP interactivas. En el contexto de este proyecto, se
utilizó Telnet para conectarse manualmente a los puertos 25 (SMTP) y
110 (POP3) del servidor `mail.tecnoweb.org.bo`, escribiendo comandos
de protocolo directamente y observando las respuestas del servidor,
lo que facilitó la comprensión del diálogo cliente-servidor antes de
implementarlo en Java.

### JDBC y PostgreSQL

JDBC (*Java Database Connectivity*) es la API estándar de Java para
la conexión con bases de datos relacionales. PostgreSQL es un sistema
de gestión de bases de datos objeto-relacional de código abierto. La
combinación de ambos permite ejecutar consultas SQL desde la
aplicación Java utilizando el driver `org.postgresql.Driver`.

\newpage

# VII. Desarrollo

### Arquitectura del Sistema

El sistema se compone de cinco módulos principales que interactúan
entre sí:

- **SocketServer**: Capa de abstracción para la conexión TCP/IP,
  manejo de flujos de entrada/salida y lectura de respuestas multilínea.
- **POP3**: Cliente del protocolo POP3 que utiliza SocketServer para
  autenticarse, listar y recuperar mensajes del servidor.
- **SMTPSend**: Cliente del protocolo SMTP que utiliza SocketServer
  para el envío de correos electrónicos.
- **DataBase**: Conexión JDBC a PostgreSQL para ejecución de consultas
  SQL.
- **SelectQuery**: Módulo orquestador que coordina la recuperación de
  mensajes vía POP3, extrae el asunto y el remitente del correo,
  ejecuta consultas SQL y envía los resultados vía SMTP.

![Figura 1: Diagrama de arquitectura del sistema](ruta_diagrama_arquitectura.png)

### Conexión TCP/IP con SocketServer

La clase `SocketServer` encapsula la creación de un socket TCP/IP, la
obtención de los flujos de entrada (`BufferedReader`) y salida
(`DataOutputStream`), y la lectura de respuestas multilínea del
servidor. El método `getMultiline()` lee líneas hasta encontrar un
punto (`.`) en una línea independiente, que es la convención utilizada
por POP3 para delimitar respuestas multilínea.

```java
public String getMultiline() {
    String lines = "";
    while (true) {
        String line = this.entrada.readLine();
        if (line == null) throw new IOException("EOF");
        if (line.equals(".")) break;
        if (line.length() > 0 && line.charAt(0) == '.')
            line = line.substring(1);
        lines = lines + line + "\n";
    }
    return lines;
}
```

![Figura 2: Diagrama de secuencia de conexión SocketServer](ruta_diagrama_conexion.png)

### Implementación del Cliente POP3

El cliente POP3 se implementó en la clase `POP3`, que establece
conexión con el servidor `mail.tecnoweb.org.bo:110`, se autentica
mediante los comandos `USER` y `PASS`, y proporciona métodos para
listar (`LIST`) y recuperar (`RETR`) mensajes.

Las credenciales se envían en texto plano siguiendo el RFC 1939. El
método `fetchAllMessages()` obtiene todos los mensajes del buzón
iterando sobre los IDs devueltos por `LIST` y llamando a `RETR` para
cada uno.

![Figura 3: Handshake POP3 capturado con Telnet](ruta_handshake_pop3.png)

### Implementación del Cliente SMTP

La clase `SMTPSend` implementa un cliente SMTP básico para el envío de
correos electrónicos. Se conecta al puerto 25 del servidor
`mail.tecnoweb.org.bo` y sigue la secuencia de comandos: `HELO`,
`MAIL FROM`, `RCPT TO`, `DATA`, cuerpo del mensaje y `QUIT`. Este
módulo se utiliza para responder al remitente con los resultados de
las consultas SQL ejecutadas.

![Figura 4: Handshake SMTP capturado con Telnet](ruta_handshake_smtp.png)

### Implementación de la Capa de Base de Datos

La clase `DataBase` establece una conexión JDBC con PostgreSQL en la
URL `jdbc:postgresql://mail.tecnoweb.org.bo:5432/db_agenda`. Proporciona
dos métodos: `executeSQL()` para salida por consola y
`executeSQLWithResult()` que retorna una cadena con los resultados
para ser enviada por correo. Ambos diferencian entre consultas
`SELECT` (que devuelven un `ResultSet`) y sentencias DML/DDL (que
devuelven filas afectadas).

```java
public String executeSQLWithResult(String sql) {
    StringBuilder result = new StringBuilder();
    try (Statement stmt = conexion.createStatement()) {
        boolean isQuery = sql.trim().toUpperCase().startsWith("SELECT");
        if (isQuery) {
            ResultSet rs = stmt.executeQuery(sql);
            int columnCount = rs.getMetaData().getColumnCount();
            while (rs.next()) {
                StringBuilder row = new StringBuilder();
                for (int i = 1; i <= columnCount; i++) {
                    row.append(rs.getString(i)).append(" | ");
                }
                result.append(row).append("\n");
            }
            rs.close();
        } else {
            int affected = stmt.executeUpdate(sql);
            result.append("Filas afectadas: ").append(affected).append("\n");
        }
    } catch (SQLException e) {
        return "Error SQL: " + e.getMessage();
    }
    return result.toString();
}
```

### Integración: Módulo SelectQuery

La clase `SelectQuery` coordina el flujo completo:

1. Conecta a la base de datos y al servidor POP3.
2. Recupera todos los mensajes del buzón mediante `pop.fetchAllMessages()`.
3. Extrae el asunto (`Subject`) y el remitente (`From`) de cada mensaje.
4. Construye una consulta SQL dinámica de la forma:
   `SELECT * FROM persona WHERE campo LIKE '%termino%'`.
5. Ejecuta la consulta contra PostgreSQL mediante
   `db.executeSQLWithResult()`.
6. Envía los resultados al remitente original mediante `SMTPSend`,
   con el asunto `RE: <asunto original>`.

![Figura 5: Diagrama de flujo del proceso SelectQuery](ruta_diagrama_flujo.png)

### Pruebas

Las pruebas se realizaron contra el servidor `mail.tecnoweb.org.bo`
en los puertos 110 (POP3), 25 (SMTP) y 5432 (PostgreSQL). Se
verificó:

- Autenticación exitosa en POP3 con credenciales del grupo.
- Listado y recuperación de mensajes del buzón.
- Extracción correcta del asunto (`Subject`) y remitente (`From`).
- Construcción y ejecución de consultas SQL en PostgreSQL.
- Envío de resultados por SMTP al remitente original.
- Manejo de errores (credenciales incorrectas, buzón vacío, etc.).

![Figura 6: Captura de pantalla de la ejecución](ruta_captura_ejecucion.png)

\newpage

# VIII. Resultados

Se implementó un sistema funcional compuesto por los siguientes
módulos:

- **SocketServer**: Clase genérica de conexión TCP/IP que abstrae la
  creación del socket, los flujos de entrada/salida y la lectura de
  respuestas multilínea, reutilizable para cualquier protocolo basado
  en texto.
- **POP3**: Cliente del protocolo POP3 que autentica, lista y recupera
  mensajes del servidor `mail.tecnoweb.org.bo:110`.
- **SMTPSend**: Cliente del protocolo SMTP que envía correos
  electrónicos al servidor `mail.tecnoweb.org.bo:25`.
- **DataBase**: Capa de conexión JDBC a PostgreSQL que ejecuta
  consultas `SELECT` y sentencias DML sobre la base de datos remota.
- **SelectQuery**: Módulo integrador que extrae términos de búsqueda
  del asunto de los correos, construye consultas SQL dinámicas, las
  ejecuta contra la base de datos y envía los resultados al remitente.

El sistema demostró la capacidad de recuperar mensajes de un buzón
POP3, procesar sus asuntos, realizar consultas en tiempo real sobre
PostgreSQL y responder automáticamente por SMTP, validando la
integración de los protocolos de comunicación con el motor de base de
datos en una sola aplicación Java.

\newpage

# IX. Conclusiones

El proyecto permitió comprender en profundidad el funcionamiento de los
protocolos SMTP y POP3 mediante su implementación práctica con sockets
TCP/IP en Java. Se logró integrar exitosamente la recuperación de
correos electrónicos con la ejecución de consultas SQL en PostgreSQL,
demostrando la viabilidad de utilizar el correo como canal de
comunicación para comandos de base de datos.

La implementación incremental —desde el estudio con Telnet hasta la
integración final de módulos— facilitó la asimilación de conceptos
clave como handshakes, comandos de protocolo, manejo de flujos y
parsing de respuestas, cumpliendo con los objetivos formativos de la
asignatura Tecnología Web.

\newpage

# X. Recomendaciones

Se recomienda implementar cifrado TLS/SSL para las conexiones (POP3S
en puerto 995, SMTPS en puerto 465) y fortalecer el mecanismo de
logging y manejo de errores. Adicionalmente, sería beneficioso
explorar el soporte para otros formatos de correo (MIME, adjuntos)
que permitan ampliar el tipo de comandos transmisibles, así como
incorporar un mecanismo de autenticación más seguro que evite el
envío de credenciales en texto plano.

\newpage

# XI. Bibliografía Citada

Klensin, J. (2008). *Simple Mail Transfer Protocol* (RFC 5321).
https://doi.org/10.17487/RFC5321

Myers, J., & Rose, M. (1996). *Post Office Protocol — Version 3*
(RFC 1939). https://doi.org/10.17487/RFC1939

PostgreSQL Global Development Group. (2024). *PostgreSQL documentation*.
https://www.postgresql.org/docs/

Oracle Corporation. (2024). *Java documentation: Socket*.
https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/net/Socket.html

Postel, J., & Reynolds, J. (1983). *Telnet Protocol Specification*
(RFC 854). https://doi.org/10.17487/RFC0854

Roman, S. (1994). *The design of the Post Office Protocol* (RFC 1739).
https://doi.org/10.17487/RFC1739

Stevens, W. R. (2004). *UNIX network programming: The sockets
networking API* (Vol. 1, 3rd ed.). Addison-Wesley.

Tanenbaum, A. S., & Wetherall, D. J. (2011). *Redes de computadoras*
(5.ª ed.). Pearson Educación.

\newpage

# XII. Anexos

### Anexo A: Código Fuente de POP3.java

*[Insertar código fuente de POP3.java]*

### Anexo B: Código Fuente de SMTPSend.java

*[Insertar código fuente de SMTPSend.java]*

### Anexo C: Código Fuente de SocketServer.java

*[Insertar código fuente de SocketServer.java]*

### Anexo D: Código Fuente de DataBase.java

*[Insertar código fuente de DataBase.java]*

### Anexo E: Código Fuente de SelectQuery.java

*[Insertar código fuente de SelectQuery.java]*

### Anexo F: Capturas de Pantalla

*[Insertar capturas de la ejecución del sistema]*
