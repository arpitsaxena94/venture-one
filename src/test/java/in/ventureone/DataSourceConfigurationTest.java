package in.ventureone;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DataSourceConfigurationTest {
    @Test
    void convertsNeonUriAndRemovesEmbeddedCredentials() {
        assertEquals("jdbc:postgresql://host:5432/db?sslmode=require",
                DataSourceConfiguration.normalizeJdbcUrl(
                        "postgresql://user:secret@host:5432/db?sslmode=require"));
    }

    @Test
    void convertsNeonUriWithoutCredentials() {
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

    @Test
    void rejectsMalformedPostgresUriWithoutLeakingIt() {
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> DataSourceConfiguration.normalizeJdbcUrl("postgresql://not a uri"));
        assertEquals("DB_URL must be a valid PostgreSQL connection URI", exception.getMessage());
    }
}
