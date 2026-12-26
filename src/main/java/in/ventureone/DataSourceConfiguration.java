package in.ventureone;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.core.env.Environment;

import javax.sql.DataSource;
import java.net.URI;

@Configuration
public class DataSourceConfiguration {
    @Bean
    @Primary
    public DataSource dataSource(Environment environment) {
        HikariConfig config = new HikariConfig();
        config.setJdbcUrl(normalizeJdbcUrl(environment.getRequiredProperty("DB_URL")));
        config.setDriverClassName("org.postgresql.Driver");
        config.setUsername(environment.getRequiredProperty("DB_USERNAME"));
        config.setPassword(environment.getRequiredProperty("DB_PASSWORD"));
        return new HikariDataSource(config);
    }

    static String normalizeJdbcUrl(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("DB_URL must not be blank");
        }
        if (value.startsWith("jdbc:postgresql://")) {
            return value;
        }
        if (!value.startsWith("postgresql://")) {
            return value;
        }

        try {
            URI uri = URI.create(value);
            if (uri.getHost() == null || uri.getRawPath() == null || uri.getRawPath().isBlank()) {
                throw new IllegalArgumentException("DB_URL must include a PostgreSQL host and database");
            }
            String host = uri.getHost();
            if (host.indexOf(':') >= 0 && !host.startsWith("[")) {
                host = "[" + host + "]";
            }
            String port = uri.getPort() < 0 ? "" : ":" + uri.getPort();
            String query = uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery();
            // Credentials are supplied separately through DB_USERNAME and DB_PASSWORD.
            return "jdbc:postgresql://" + host + port + uri.getRawPath() + query;
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("DB_URL must be a valid PostgreSQL connection URI");
        }
    }
}
