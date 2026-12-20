package io.github.connellite.rdpproxy.controller;

import io.github.connellite.rdpproxy.i18n.Messages;
import io.github.connellite.rdpproxy.entity.Settings;
import io.github.connellite.rdpproxy.repository.SettingsRepository;
import io.github.connellite.rdpproxy.service.TunnelService;
import javafx.application.Platform;
import javafx.css.PseudoClass;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import org.springframework.stereotype.Controller;

import java.io.IOException;
import java.io.UncheckedIOException;

import io.github.connellite.rdpproxy.i18n.Messages.Error;
import io.github.connellite.rdpproxy.i18n.Messages.State;

@Controller
public final class MainController {
    private final TunnelService tunnel;
    private final SettingsRepository store;
    private Stage stage;
    private State state = State.STOPPED;
    private Error problem;
    private Messages messages;
    private long generation;
    private boolean writable;

    @FXML private VBox fields;
    @FXML private TextField local, localPort, target, targetPort, proxy, proxyPort, user;
    @FXML private PasswordField password;
    @FXML private ComboBox<String> language;
    @FXML private Button start, stop, close;
    @FXML private Label status, error;

    public MainController(TunnelService tunnel, SettingsRepository store) {
        this.tunnel = tunnel;
        this.store = store;
    }

    public void show(Stage window) {
        stage = window;
        stage.setResizable(false);
        stage.setOnCloseRequest(event -> {
            event.consume();
            close();
        });
        store.load().whenCompleteAsync((settings, failure) -> {
            writable = failure == null;
            if (!writable) problem = Error.DATABASE;
            try {
                render(writable ? settings : Settings.defaults());
                stage.show();
            } catch (RuntimeException | LinkageError error) {
                System.getLogger(MainController.class.getName()).log(System.Logger.Level.ERROR, "FXML", error);
                Platform.exit();
            }
        }, Platform::runLater);
    }

    private void render(Settings s) {
        messages = Messages.forLanguage(s.language());
        var loader = new FXMLLoader(getClass().getResource("/fxml/MainWindow.fxml"), messages.resources());
        loader.setController(this);
        Parent view;
        try {
            view = loader.load();
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
        local.setText(s.local());
        localPort.setText(s.localPort());
        target.setText(s.target());
        targetPort.setText(s.targetPort());
        proxy.setText(s.proxy());
        proxyPort.setText(s.proxyPort());
        user.setText(s.user());
        password.setText(s.password());
        language.getItems().setAll(Messages.LANGUAGES.stream().map(messages::language).toList());
        language.getSelectionModel().select(Math.max(0, Messages.LANGUAGES.indexOf(s.language())));
        language.setOnAction(event -> {
            Settings updated = snapshot();
            render(updated);
            save(updated);
        });
        stage.setTitle(messages.title());
        if (stage.getScene() == null) stage.setScene(new Scene(view));
        else stage.getScene().setRoot(view);
        update();
    }

    private Settings snapshot() {
        return new Settings(local.getText().strip(), localPort.getText().strip(),
            target.getText().strip(), targetPort.getText().strip(),
            proxy.getText().strip(), proxyPort.getText().strip(), user.getText(), password.getText(),
            Messages.LANGUAGES.get(language.getSelectionModel().getSelectedIndex()));
    }

    private void update() {
        fields.setDisable(state != State.STOPPED);
        start.setDisable(state != State.STOPPED);
        stop.setDisable(state != State.STARTING && state != State.RUNNING);
        close.setDisable(state == State.CLOSING);
        language.setDisable(state == State.CLOSING);
        status.setText(messages.status(state));
        status.pseudoClassStateChanged(PseudoClass.getPseudoClass("running"), state == State.RUNNING);
        error.setText(messages.error(problem));
        stage.sizeToScene();
    }

    private void save(Settings settings) {
        if (!writable) return;
        store.save(settings).whenCompleteAsync((ignored, failure) -> {
            if (failure != null) {
                problem = Error.DATABASE;
                update();
            }
        }, Platform::runLater);
    }

    @FXML private void start() {
        Settings s = snapshot();
        if (!s.valid()) {
            problem = Error.INVALID;
            update();
            return;
        }
        long id = ++generation;
        problem = writable ? null : Error.DATABASE;
        state = State.STARTING;
        update();
        save(s);
        tunnel.start(s, success -> Platform.runLater(() -> {
            if (id != generation) return;
            if (problem != Error.DATABASE) problem = success ? null : Error.SESSION;
            update();
        })).whenCompleteAsync((port, failure) -> {
            if (id != generation) return;
            state = failure == null ? State.RUNNING : State.STOPPED;
            if (failure != null) problem = Error.BIND;
            update();
        }, Platform::runLater);
    }

    @FXML private void stop() {
        long id = ++generation;
        state = State.STOPPING;
        update();
        tunnel.stop().whenCompleteAsync((ignored, failure) -> {
            if (id != generation) return;
            state = State.STOPPED;
            problem = failure == null ? null : Error.STOP;
            update();
        }, Platform::runLater);
    }

    @FXML private void close() {
        if (state == State.CLOSING) return;
        ++generation;
        state = State.CLOSING;
        update();
        Settings snapshotForClose = snapshot();
        tunnel.stop().thenCompose(ignored -> writable ? store.save(snapshotForClose)
                : java.util.concurrent.CompletableFuture.<Void>failedFuture(new IOException()))
            .whenCompleteAsync((ignored, failure) -> {
                if (failure != null) {
                    var discard = new ButtonType(messages.close(), ButtonBar.ButtonData.OK_DONE);
                    var cancel = new ButtonType(messages.cancel(), ButtonBar.ButtonData.CANCEL_CLOSE);
                    var alert = new Alert(Alert.AlertType.WARNING, messages.saveFailed(), discard, cancel);
                    alert.initOwner(stage);
                    alert.setTitle(messages.title());
                    alert.setHeaderText(null);
                    if (alert.showAndWait().orElse(cancel) != discard) {
                        state = State.STOPPED;
                        problem = Error.DATABASE;
                        update();
                        return;
                    }
                }
                stage.hide();
            }, Platform::runLater);
    }
}
