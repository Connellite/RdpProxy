package io.github.connellite.rdpproxy.repository;

import io.github.connellite.rdpproxy.entity.Settings;

import javax.sql.DataSource;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Repository;

import java.sql.*;
import java.util.concurrent.*;

@Repository
public final class SettingsRepository implements AutoCloseable {
    private static final Logger log = LoggerFactory.getLogger(SettingsRepository.class);
    private final DataSource dataSource;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();

    public SettingsRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public CompletableFuture<Settings> load() {
        return CompletableFuture.supplyAsync(() -> {
            log.debug("Opening SQLite settings database");
            try (var db = dataSource.getConnection(); var sql = db.createStatement()) {
                sql.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS settings (
                      id INTEGER PRIMARY KEY CHECK(id=1), local TEXT NOT NULL, localPort TEXT NOT NULL,
                      target TEXT NOT NULL, targetPort TEXT NOT NULL, proxy TEXT NOT NULL,
                      proxyPort TEXT NOT NULL, username TEXT NOT NULL, password TEXT NOT NULL, language TEXT NOT NULL)
                    """);
                try (var row = sql.executeQuery("SELECT * FROM settings WHERE id=1")) {
                    log.debug("Settings table ready");
                    if (!row.next()) return Settings.defaults();
                    return new Settings(row.getString("local"), row.getString("localPort"),
                        row.getString("target"), row.getString("targetPort"),
                        row.getString("proxy"), row.getString("proxyPort"),
                        row.getString("username"), row.getString("password"), row.getString("language"));
                }
            } catch (SQLException ex) {
                throw new CompletionException(ex);
            }
        }, worker);
    }

    public CompletableFuture<Void> save(Settings s) {
        return CompletableFuture.runAsync(() -> {
            log.debug("Saving settings");
            try (var db = dataSource.getConnection(); var sql = db.prepareStatement("""
                INSERT OR REPLACE INTO settings
                (id,local,localPort,target,targetPort,proxy,proxyPort,username,password,language)
                VALUES(1,?,?,?,?,?,?,?,?,?)
                """)) {
                int i = 1;
                for (String value : new String[]{s.local(), s.localPort(), s.target(), s.targetPort(),
                    s.proxy(), s.proxyPort(), s.user(), s.password(), s.language()}) {
                    sql.setString(i++, value);
                }
                sql.executeUpdate();
                log.debug("Settings saved");
            } catch (SQLException ex) {
                log.warn("SQLite write failed, code={}", ex.getErrorCode());
                throw new CompletionException(ex);
            }
        }, worker);
    }

    @Override public void close() {
        worker.close();
    }
}
