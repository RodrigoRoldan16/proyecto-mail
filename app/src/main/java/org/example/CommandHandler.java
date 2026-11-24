package org.example;

/**
 * Punto de extensión de un sistema: implementa la lógica de un comando.
 *
 * <p>El handler recibe el comando ya parseado y la conexión a datos, y
 * devuelve el cuerpo HTML de la respuesta. Debe usar siempre
 * {@link DataBase#query(String, Object...)} o
 * {@link DataBase#update(String, Object...)} con parámetros ligados.</p>
 */
@FunctionalInterface
public interface CommandHandler {

    String handle(ParsedCommand command, DataBase db) throws Exception;
}
