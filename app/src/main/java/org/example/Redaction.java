package org.example;

import java.util.regex.Pattern;

/**
 * Enmascaramiento centralizado de datos sensibles en logs y respuestas.
 *
 * <p>No intenta ser un parser JSON completo: cubre los patrones que aparecen
 * en {@code activity_log.properties}, {@code attribute_changes}, asuntos de
 * correo y líneas de protocolo, sin exponer el contenido original.</p>
 */
final class Redaction {

    private static final Pattern EMAIL = Pattern.compile(
        "[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}"
    );
    private static final Pattern LONG_NUMBER = Pattern.compile("\\d{6,}");
    private static final Pattern QUOTED = Pattern.compile("\"(?:\\\\.|[^\"\\\\])*\"");
    private static final Pattern SENSITIVE_JSON = Pattern.compile(
        "\"(password|password_confirmation|token|secret|two_factor_secret|" +
        "two_factor_recovery_codes|qr_payload)\"\\s*:\\s*" +
        "(\"(?:\\\\.|[^\"\\\\])*\"|-?\\d+(?:\\.\\d+)?|true|false|null|" +
        "\\[[^\\]]*\\]|\\{[^{}]*\\})",
        Pattern.CASE_INSENSITIVE
    );

    private Redaction() {}

    /** Enmascara correos y cadenas largas de dígitos. */
    static String basic(String value) {
        if (value == null || value.isEmpty()) return "";
        String safe = EMAIL.matcher(value).replaceAll("***@***");
        return LONG_NUMBER.matcher(safe).replaceAll("***");
    }

    /** Enmascara el valor de claves sensibles en JSON, cualquier tipo de valor. */
    static String json(String value) {
        if (value == null || value.isEmpty()) return "";
        return SENSITIVE_JSON.matcher(value).replaceAll("\"$1\":\"***\"");
    }

    /** Enmascara además los parámetros entre comillas de un asunto de correo. */
    static String subject(String value) {
        if (value == null || value.isEmpty()) return "";
        return basic(QUOTED.matcher(value).replaceAll("\"***\""));
    }

    /** Sanitización usada en logs: JSON, comillas, correos y números largos. */
    static String all(String value) {
        if (value == null || value.isEmpty()) return "";
        return basic(subject(json(value)));
    }
}
