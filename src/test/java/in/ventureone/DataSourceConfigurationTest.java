package in.ventureone;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DataSourceConfigurationTest {
    @Test
    void prefixesNeonPostgresUriForJdbc() {
        assertEquals("jdbc:postgresql://host/db?sslmode=require",
                DataSourceConfiguration.normalizeJdbcUrl("postgresql://host/db?sslmode=require"));
    }

    @Test
    void keepsAlreadyPrefixedJdbcUri() {
        assertEquals("jdbc:postgresql://host/db",
                DataSourceConfiguration.normalizeJdbcUrl("jdbc:postgresql://host/db"));
    }

    @Test
    void rejectsBlankDatabaseUrl() {
        assertThrows(IllegalArgumentException.class,
                () -> DataSourceConfiguration.normalizeJdbcUrl(" "));
    }
}
