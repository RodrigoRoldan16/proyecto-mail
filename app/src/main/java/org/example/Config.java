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
    /** Tema visual: ninos, jovenes, dark o vacío. */
    public final String appTheme;
    public final boolean appHighContrast;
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
    /** Máximo de filas mostradas en un reporte HTML. */
    public final int maxRows;
    /** Máximo de filas exportadas a CSV. */
    public final int reportMaxRows;

    private Config(
        String appName,
        String appTheme,
        boolean appHighContrast,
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
        int maxRows,
        int reportMaxRows
    ) {
        this.appName = appName;
        this.appTheme = appTheme;
        this.appHighContrast = appHighContrast;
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
        this.maxRows = maxRows;
        this.reportMaxRows = reportMaxRows;
    }

    public static Config fromEnvironment() {
        return new Config(
            get("APP_NAME", "Sistema vía Correo"),
            get("APP_THEME", ""),
            getBool("APP_HIGH_CONTRAST", false),
            get("MAIL_HOST", "tecnoweb.org.bo"),
            getInt("MAIL_POP3_PORT", 110),
            getInt("MAIL_SMTP_PORT", 25),
            get("MAIL_USER", "grupoXXsa"),
            get("MAIL_PASSWORD", "CAMBIAR"),
            get("MAIL_FROM", "grupoXXsa@tecnoweb.org.bo"),
            get("DB_URL", "jdbc:postgresql://localhost:5432/laravel"),
            get("DB_USER", "postgres"),
            get("DB_PASSWORD", "CAMBIAR"),
            getLong("POLL_INTERVAL_MS", 15_000L),
            getInt("MAX_ROWS", 500),
            getInt("REPORT_MAX_ROWS", 5_000)
        );
    }

    private static String get(String key, String fallback) {
        String value = System.getenv(key);
        if (value == null || value.isBlank()) {
            value = System.getProperty(key);
        }
        return (value == null || value.isBlank()) ? fallback : value.trim();
    }

    private static boolean getBool(String key, boolean fallback) {
        String value = get(key, Boolean.toString(fallback));
        return Boolean.parseBoolean(value);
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

}
