package io.github.connellite.rdpproxy;

import io.github.connellite.rdpproxy.controller.MainController;
import javafx.animation.PauseTransition;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.stage.Stage;
import javafx.stage.WindowEvent;
import javafx.util.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.NativeDetector;

@SpringBootApplication(proxyBeanMethods = false)
public class App {
    private static final Logger log = LoggerFactory.getLogger(App.class);
    private static ConfigurableApplicationContext context;
    private static volatile Throwable startupFailure;

    public static void main(String[] args) {
        // Use the same software renderer when tracing and running without a GPU.
        if (Boolean.getBoolean("rdpproxy.trace") || NativeDetector.inNativeImage()) {
            System.setProperty("prism.order", "sw");
        }
        // Spring's AOT processor intercepts run() on the main thread.
        context = SpringApplication.run(App.class, args);
        try {
            log.debug("Starting JavaFX, native image={}, Prism order={}",
                NativeDetector.inNativeImage(), System.getProperty("prism.order", "default"));
            Application.launch(Window.class, args);
            if (startupFailure != null) {
                throw new IllegalStateException("Could not display the main window", startupFailure);
            }
        } catch (RuntimeException | Error failure) {
            log.error("JavaFX startup failed", failure);
            throw failure;
        } finally {
            log.debug("Closing Spring context");
            context.close();
        }
    }

    public static class Window extends Application {
        @Override public void start(Stage stage) {
            log.debug("JavaFX stage created, initializing controller");
            Thread.currentThread().setUncaughtExceptionHandler((thread, error) ->
                log.error("Unhandled JavaFX exception", error));
            context.getBean(MainController.class).show(stage).whenComplete((ignored, failure) -> {
                if (failure != null) {
                    startupFailure = failure;
                    Platform.exit();
                    return;
                }
                log.debug("Main window shown");
                if (Boolean.getBoolean("rdpproxy.trace")) {
                    // Allow the renderer to paint the window before the tracing JVM exits.
                    var delay = new PauseTransition(Duration.seconds(1));
                    delay.setOnFinished(event -> stage.fireEvent(
                            new WindowEvent(stage, WindowEvent.WINDOW_CLOSE_REQUEST)));
                    delay.play();
                }
            });
        }
    }
}
