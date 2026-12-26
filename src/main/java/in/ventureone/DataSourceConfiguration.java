package in.ventureone;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.core.env.Environment;

import javax.sql.DataSource;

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
        return value.startsWith("postgresql://") ? "jdbc:" + value : value;
    }
}
