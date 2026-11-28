# Ejecutar el proyecto (Windows y Fedora)

Requisitos comunes: **JDK 21+**, PostgreSQL accesible (por defecto `localhost:5432/laravel`) y credenciales POP3/SMTP. Gradle 9 se descarga solo con `gradlew`. Las pruebas no necesitan red ni base de datos.

## Windows (PowerShell)

```powershell
cd mail_telnet_java
Copy-Item .env.example .env      # edita .env con tus credenciales

# Cargar .env en la sesión actual
Get-Content .env | ForEach-Object {
  if ($_ -match '^\s*([\w_]+)=(.*)$') {
    [Environment]::SetEnvironmentVariable($matches[1], $matches[2].Trim('"'))
  }
}

.\gradlew.bat test
.\gradlew.bat run --args="--once"   # una sola pasada
.\gradlew.bat run                   # demonio (cada POLL_INTERVAL_MS)
```

Si no tienes JDK 21: `winget install EclipseAdoptium.Temurin.21.JDK` y abre una PowerShell nueva.

## Fedora

```bash
sudo dnf install java-21-openjdk git
cd mail_telnet_java
cp .env.example .env        # edita .env con tus credenciales
set -a; source .env; set +a

./gradlew test
./gradlew run --args="--once"   # una sola pasada
./gradlew run                   # demonio (cada POLL_INTERVAL_MS)
```

Si la base es local con Docker: `sudo dnf install docker && sudo systemctl enable --now docker`, y arranca un PostgreSQL con usuario `postgres`, base `laravel` y la contraseña de `.env`.

## Notas

- El asunto del correo es el comando: `AYUDA["*"]`, `LISPAC["*"]`, etc.
- Salidas y errores: `logs/access.log` y `logs/error.log`.
- No subas `.env` al repositorio.
