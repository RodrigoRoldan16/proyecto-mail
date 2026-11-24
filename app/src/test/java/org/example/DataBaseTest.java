package org.example;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/** Pruebas de la capa transaccional con una conexión controlada. */
class DataBaseTest {

    @Test
    void confirmaInclusoSiLaConexionLlegaConAutoCommitFalse() throws Exception {
        FakeConnection connection = new FakeConnection(false);
        DataBase db = new DataBase(Config.fromEnvironment(), connection.proxy());

        String result = db.transaction(() -> "ok");

        assertEquals("ok", result);
        assertEquals(1, connection.commits.get());
        assertEquals(0, connection.rollbacks.get());
        assertFalse(connection.autoCommit.get(), "No debió cambiar el modo original");
    }

    @Test
    void restauraAutoCommitDespuesDeConfirmar() throws Exception {
        FakeConnection connection = new FakeConnection(true);
        DataBase db = new DataBase(Config.fromEnvironment(), connection.proxy());

        db.transaction(() -> "ok");

        assertEquals(1, connection.commits.get());
        assertTrue(connection.autoCommit.get(), "Debió restaurar autoCommit");
    }

    @Test
    void revierteYPropagaUnaExcepcionDelHandler() throws Exception {
        FakeConnection connection = new FakeConnection(true);
        DataBase db = new DataBase(Config.fromEnvironment(), connection.proxy());

        IllegalStateException thrown = assertThrows(IllegalStateException.class,
            () -> db.transaction(() -> {
                throw new IllegalStateException("falló el trabajo");
            })
        );

        assertEquals("falló el trabajo", thrown.getMessage());
        assertEquals(0, connection.commits.get());
        assertEquals(1, connection.rollbacks.get());
        assertTrue(connection.autoCommit.get(), "Debió restaurar autoCommit");
    }

    /** Connection mínima para observar commit/rollback sin PostgreSQL. */
    private static final class FakeConnection {

        private final AtomicInteger commits = new AtomicInteger();
        private final AtomicInteger rollbacks = new AtomicInteger();
        private final AtomicInteger changes = new AtomicInteger();
        private final AtomicBoolean autoCommit;

        private FakeConnection(boolean autoCommit) {
            this.autoCommit = new AtomicBoolean(autoCommit);
        }

        private Connection proxy() {
            return (Connection) Proxy.newProxyInstance(
                Connection.class.getClassLoader(),
                new Class<?>[] {Connection.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "isClosed" -> false;
                    case "getAutoCommit" -> autoCommit.get();
                    case "setAutoCommit" -> {
                        autoCommit.set((Boolean) args[0]);
                        changes.incrementAndGet();
                        yield null;
                    }
                    case "commit" -> {
                        commits.incrementAndGet();
                        yield null;
                    }
                    case "rollback" -> {
                        rollbacks.incrementAndGet();
                        yield null;
                    }
                    default -> null;
                }
            );
        }
    }
}
