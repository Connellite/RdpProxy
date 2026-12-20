package io.github.connellite.rdpproxy;

import io.github.connellite.rdpproxy.config.DataSourceConfig;
import io.github.connellite.rdpproxy.controller.MainController;
import io.github.connellite.rdpproxy.entity.Settings;
import io.github.connellite.rdpproxy.i18n.Messages;
import io.github.connellite.rdpproxy.repository.SettingsRepository;
import io.github.connellite.rdpproxy.service.TunnelService;
import javafx.application.Platform;
import javafx.scene.control.*;
import javafx.stage.Stage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

@Timeout(40)
class ApplicationTest {
    @TempDir Path temp;

    private SettingsRepository repository() {
        return new SettingsRepository(new DataSourceConfig().dataSource(temp.toString()));
    }

    @Test void translationsAndStorage() throws Exception {
        var keys = Messages.forLanguage("en").resources().keySet();
        for (String code : Messages.LANGUAGES) {
            var resources = Messages.forLanguage(code).resources();
            assertEquals(code, resources.getLocale().getLanguage());
            assertEquals(keys, resources.keySet());
            for (String key : keys) assertFalse(resources.getString(key).isBlank());
        }
        var config = new Settings("127.0.0.1", "13389", "компьютер.рф", "3389",
                "localhost", "1080", "test", "secret", "zh");
        assertTrue(config.valid());
        assertFalse(config.toString().contains(config.password()));
        try (var db = repository()) {
            assertEquals(Settings.defaults(), db.load().get());
            db.save(config).get();
        }
        try (var db = repository()) {
            assertEquals(config, db.load().get());
        }
    }

    @Test void databaseLockDoesNotBlockCaller() throws Exception {
        try (var db = repository()) {
            Settings s = db.load().get();
            try (var lock = new DataSourceConfig().dataSource(temp.toString()).getConnection();
                 var statement = lock.createStatement()) {
                statement.execute("BEGIN EXCLUSIVE");
                var write = db.save(s);
                assertFalse(write.isDone());
                assertThrows(ExecutionException.class, () -> write.get(4, TimeUnit.SECONDS));
                statement.execute("ROLLBACK");
            }
            db.save(s).get(4, TimeUnit.SECONDS);
        }
    }

    private static <T> T fx(Callable<T> action) throws Exception {
        var task = new FutureTask<>(action);
        Platform.runLater(task);
        return task.get(5, TimeUnit.SECONDS);
    }

    private static void awaitFx(Callable<Boolean> condition) throws Exception {
        for (int i = 0; i < 150; i++) {
            if (fx(condition)) return;
            Thread.sleep(50);
        }
        fail("Timed out waiting for JavaFX");
    }

    @Test void responsiveDuringSilentHandshake() throws Exception {
        Platform.startup(() -> Platform.setImplicitExit(false));
        try (var db = repository(); var service = new TunnelService(); var proxy = TunnelTest.listener()) {
            int port = TunnelTest.freePort();
            db.load().get();
            db.save(TunnelTest.config(port, proxy.getLocalPort(), true)).get();
            Stage stage = fx(() -> {
                var window = new Stage();
                new MainController(service, db).show(window);
                return window;
            });
            awaitFx(stage::isShowing);
            fx(() -> {
                ((Button)stage.getScene().lookup("#start")).fire();
                return null;
            });
            awaitFx(() -> ((Label)stage.getScene().lookup("#status")).getText()
                    .equals(Messages.forLanguage("ru").status(Messages.State.RUNNING)));
            try (var client = TunnelTest.socket(port); var remote = proxy.accept()) {
                remote.setSoTimeout(5000);
                assertEquals(5, remote.getInputStream().read());
                fx(() -> {
                    var scene = stage.getScene();
                    for (int index : new int[]{1, 2, 0}) {
                        ((ComboBox<?>)scene.lookup("#language")).getSelectionModel().select(index);
                        assertEquals("secret", ((PasswordField)scene.lookup("#password")).getText());
                        assertEquals(Messages.forLanguage(Messages.LANGUAGES.get(index)).status(Messages.State.RUNNING),
                                ((Label)scene.lookup("#status")).getText());
                    }
                    ((Button)scene.lookup("#stop")).fire();
                    return null;
                });
                assertEquals(-1, client.getInputStream().read());
            }
            fx(() -> { ((Button)stage.getScene().lookup("#close")).fire(); return null; });
            awaitFx(() -> !stage.isShowing());
        } finally {
            Platform.exit();
        }
    }
}
