package io.github.connellite.rdpproxy.config.hint;

import io.github.connellite.rdpproxy.App;
import io.github.connellite.rdpproxy.controller.MainController;
import javafx.geometry.Insets;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import org.springframework.aot.hint.MemberCategory;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.RuntimeHintsRegistrar;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.ImportRuntimeHints;

@Configuration(proxyBeanMethods = false)
@ImportRuntimeHints(JavaFxNativeConfiguration.Hints.class)
public class JavaFxNativeConfiguration {

    static final class Hints implements RuntimeHintsRegistrar {
        @Override
        public void registerHints(RuntimeHints hints, ClassLoader classLoader) {
            hints.reflection().registerType(App.Window.class, MemberCategory.INVOKE_PUBLIC_CONSTRUCTORS);
            hints.reflection().registerType(MainController.class, MemberCategory.ACCESS_DECLARED_FIELDS,
                    MemberCategory.INVOKE_DECLARED_METHODS);
            // FXMLLoader constructs these types and resolves their properties by name.
            for (Class<?> type : new Class<?>[] {
                    VBox.class, HBox.class, StackPane.class, Region.class, Insets.class,
                    Label.class, TextField.class, PasswordField.class, Button.class, ComboBox.class
            }) {
                hints.reflection().registerType(type, MemberCategory.INVOKE_PUBLIC_CONSTRUCTORS,
                        MemberCategory.INVOKE_PUBLIC_METHODS);
            }
            hints.resources().registerPattern("fxml/*.fxml");
            hints.resources().registerPattern("css/*.css");
            // JavaFX extracts its Windows libraries from the classpath at runtime.
            hints.resources().registerPattern("*.dll");
            // JavaFX 22 MethodUtil reads this class as bytes through its own class loader.
            hints.resources().registerPattern("com/sun/javafx/reflect/Trampoline.class");
        }
    }

}
