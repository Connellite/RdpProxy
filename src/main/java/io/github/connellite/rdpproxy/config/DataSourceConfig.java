package io.github.connellite.rdpproxy.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.sqlite.SQLiteConfig;
import org.sqlite.SQLiteDataSource;

import javax.sql.DataSource;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;

@Configuration(proxyBeanMethods = false)
public class DataSourceConfig {
    @Bean
    public DataSource dataSource(@Value("${rdpproxy.data-dir:data}") String dataDir) {
        Path directory = Path.of(dataDir).toAbsolutePath();
        SQLiteConfig config = new SQLiteConfig();
        config.setBusyTimeout(1500);
        // Defer filesystem access to the repository worker so the UI can report failures.
        SQLiteDataSource source = new SQLiteDataSource(config) {
            @Override
            public Connection getConnection() throws SQLException {
                try {
                    Files.createDirectories(directory);
                } catch (IOException ex) {
                    throw new SQLException(ex);
                }
                return super.getConnection();
            }
        };
        source.setUrl("jdbc:sqlite:" + directory.resolve("rdpproxy.db"));
        return source;
    }
}
