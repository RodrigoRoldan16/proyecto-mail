package org.example;

/**
 * Configuración del sistema, cargada desde variables de entorno
 * (o propiedades del JVM con el mismo nombre).
 *
 * <p>No contiene credenciales reales: los valores por defecto son marcadores
 * que deben sobrescribirse en el despliegue. Consulta {@code .env.example}.</p>
 */
public final class Config {

    public final String appName;
    public final String mailHost;
    public final int pop3Port;
    public final int smtpPort;
    public final String mailUser;
    public final String mailPassword;
    public final String fromAddress;
    public final String dbUrl;
    public final String dbUser;
    public final String dbPassword;
    public final long pollIntervalMillis;
    public final boolean deleteAfterProcessing;

    private Config(
        String appName,
        String mailHost,
        int pop3Port,
        int smtpPort,
        String mailUser,
        String mailPassword,
        String fromAddress,
        String dbUrl,
        String dbUser,
        String dbPassword,
        long pollIntervalMillis,
        boolean deleteAfterProcessing
    ) {
        this.appName = appName;
        this.mailHost = mailHost;
        this.pop3Port = pop3Port;
        this.smtpPort = smtpPort;
        this.mailUser = mailUser;
        this.mailPassword = mailPassword;
        this.fromAddress = fromAddress;
        this.dbUrl = dbUrl;
        this.dbUser = dbUser;
        this.dbPassword = dbPassword;
        this.pollIntervalMillis = pollIntervalMillis;
        this.deleteAfterProcessing = deleteAfterProcessing;
    }

    public static Config fromEnvironment() {
        return new Config(
            get("APP_NAME", "Sistema vía Correo"),
            get("MAIL_HOST", "mail.tecnoweb.org.bo"),
            getInt("MAIL_POP3_PORT", 110),
            getInt("MAIL_SMTP_PORT", 25),
            get("MAIL_USER", "grupoXXsa"),
            get("MAIL_PASSWORD", "CAMBIAR"),
            get("MAIL_FROM", "grupoXXsa@tecnoweb.org.bo"),
            get("DB_URL", "jdbc:postgresql://db.tecnoweb.org.bo:5432/db_grupoXXsa"),
            get("DB_USER", "grupoXXsa"),
            get("DB_PASSWORD", "CAMBIAR"),
            getLong("POLL_INTERVAL_MS", 15_000L),
            getBool("DELETE_AFTER_PROCESSING", true)
        );
    }

    private static String get(String key, String fallback) {
        String value = System.getenv(key);
        if (value == null || value.isBlank()) {
            value = System.getProperty(key);
        }
        return (value == null || value.isBlank()) ? fallback : value.trim();
    }

    private static int getInt(String key, int fallback) {
        try {
            return Integer.parseInt(get(key, Integer.toString(fallback)));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(key + " debe ser un entero", e);
        }
    }

    private static long getLong(String key, long fallback) {
        try {
            return Long.parseLong(get(key, Long.toString(fallback)));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(key + " debe ser un entero", e);
        }
    }

    private static boolean getBool(String key, boolean fallback) {
        String value = get(key, Boolean.toString(fallback));
        if (value.equalsIgnoreCase("true") || value.equals("1")) return true;
        if (value.equalsIgnoreCase("false") || value.equals("0")) return false;
        throw new IllegalArgumentException(key + " debe ser true o false");
    }
}
