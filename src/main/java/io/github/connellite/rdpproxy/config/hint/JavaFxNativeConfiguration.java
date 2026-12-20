package io.github.connellite.rdpproxy.config.hint;

import io.github.connellite.rdpproxy.App;
import io.github.connellite.rdpproxy.controller.MainController;
import javafx.geometry.Insets;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import org.springframework.aot.hint.ExecutableMode;
import org.springframework.aot.hint.MemberCategory;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.RuntimeHintsRegistrar;
import org.springframework.aot.hint.TypeReference;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.ImportRuntimeHints;

import java.util.List;

@Configuration(proxyBeanMethods = false)
@ImportRuntimeHints(JavaFxNativeConfiguration.Hints.class)
public class JavaFxNativeConfiguration {

    static final class Hints implements RuntimeHintsRegistrar {
        @Override
        public void registerHints(RuntimeHints hints, ClassLoader classLoader) {
            hints.reflection().registerType(App.Window.class, MemberCategory.INVOKE_PUBLIC_CONSTRUCTORS);
            hints.reflection().registerType(MainController.class, MemberCategory.DECLARED_FIELDS,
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
            registerWindowsClipboard(hints);
        }

        private static void registerWindowsClipboard(RuntimeHints hints) {
            // Glass loads this class by name and calls back through JNI, even during shutdown.
            TypeReference dnd = TypeReference.of("com.sun.glass.ui.win.WinDnDClipboard");
            hints.reflection().registerType(dnd);
            hints.jni().registerType(dnd, type -> type
                    .withMethod("getInstance", List.of(), ExecutableMode.INVOKE)
                    .withMethod("getDragButton", List.of(), ExecutableMode.INVOKE)
                    .withMethod("setDragButton", TypeReference.listOf(int.class), ExecutableMode.INVOKE)
                    .withMethod("setSourceSupportedActions", TypeReference.listOf(int.class), ExecutableMode.INVOKE));
            hints.jni().registerType(TypeReference.of("com.sun.glass.ui.win.WinSystemClipboard"), type -> type
                    .withField("ptr")
                    .withMethod("fosSerialize", TypeReference.listOf(String.class, long.class), ExecutableMode.INVOKE));
            hints.jni().registerType(TypeReference.of("com.sun.glass.ui.Clipboard"), type -> type
                    .withField("name")
                    .withMethod("contentChanged", List.of(), ExecutableMode.INVOKE)
                    .withMethod("actionPerformed", TypeReference.listOf(int.class), ExecutableMode.INVOKE));
            // Glass also queries the exception message when a native callback fails.
            hints.jni().registerType(Throwable.class, type -> type
                    .withMethod("getMessage", List.of(), ExecutableMode.INVOKE));
        }
    }

}
