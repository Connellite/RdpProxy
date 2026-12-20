package io.github.connellite.rdpproxy;

import io.github.connellite.rdpproxy.controller.MainController;
import javafx.application.Application;
import javafx.stage.Stage;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.ConfigurableApplicationContext;

@SpringBootApplication(proxyBeanMethods = false)
public class App {
    private static ConfigurableApplicationContext context;

    public static void main(String[] args) {
        // Spring's AOT processor intercepts run() on the main thread.
        context = SpringApplication.run(App.class, args);
        try {
            Application.launch(Window.class, args);
        } finally {
            context.close();
        }
    }

    public static class Window extends Application {
        @Override public void start(Stage stage) {
            context.getBean(MainController.class).show(stage);
        }
    }
}
