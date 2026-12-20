package io.github.connellite.rdpproxy.config.hint;

import io.github.connellite.rdpproxy.App;
import io.github.connellite.rdpproxy.controller.MainController;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import org.springframework.aot.hint.MemberCategory;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.RuntimeHintsRegistrar;
import org.springframework.aot.hint.TypeReference;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.ImportRuntimeHints;

@Configuration(proxyBeanMethods = false)
@ImportRuntimeHints(JavaFxNativeConfiguration.Hints.class)
public class JavaFxNativeConfiguration {

    static final class Hints implements RuntimeHintsRegistrar {
        private static final MemberCategory[] CATEGORIES = {
                MemberCategory.INVOKE_PUBLIC_CONSTRUCTORS,
                MemberCategory.INVOKE_DECLARED_CONSTRUCTORS,
                MemberCategory.INVOKE_PUBLIC_METHODS,
                MemberCategory.INVOKE_DECLARED_METHODS,
                MemberCategory.DECLARED_FIELDS
        };

        @Override
        public void registerHints(RuntimeHints hints, ClassLoader classLoader) {
            hints.reflection().registerType(App.Window.class, CATEGORIES);
            hints.reflection().registerType(MainController.class, CATEGORIES);
            // FXMLLoader constructs these types and resolves their properties by name.
            for (Class<?> type : new Class<?>[] {
                    VBox.class, HBox.class, StackPane.class, Pane.class, Region.class, Insets.class, Pos.class,
                    Label.class, Labeled.class, TextField.class, PasswordField.class, TextInputControl.class,
                    Button.class, ButtonBase.class, ComboBox.class, ComboBoxBase.class, Control.class,
                    // Close shows this dialog when settings cannot be saved.
                    Alert.class, Alert.AlertType.class, Dialog.class, DialogPane.class,
                    ButtonType.class, ButtonBar.class, ButtonBar.ButtonData.class
            }) {
                hints.reflection().registerType(type, CATEGORIES);
            }
            NativeHintScanner scanner = new NativeHintScanner(classLoader);
            // FXML button handlers invoke controller methods through Trampoline.
            for (String root : new String[] {
                    "com.sun.javafx.reflect", "com.sun.javafx.fxml", "javafx.fxml"
            }) {
                for (String name : scanner.findImplementations(root, Object.class)) {
                    hints.reflection().registerType(TypeReference.of(name), CATEGORIES);
                }
            }
            hints.reflection().registerType(TypeReference.of("com.sun.javafx.reflect.Trampoline"), CATEGORIES);
            // Software Prism loads Decora peers by name, including ComboBox drop shadows.
            for (String root : new String[] {
                    "com.sun.scenario.effect.impl.sw", "com.sun.scenario.effect.impl.prism"
            }) {
                for (String name : scanner.findImplementations(root, Object.class)) {
                    TypeReference type = TypeReference.of(name);
                    hints.reflection().registerType(type, CATEGORIES);
                    hints.jni().registerType(type, CATEGORIES);
                }
            }
            hints.resources().registerPattern("fxml/*.fxml");
            hints.resources().registerPattern("css/*.css");
            hints.resources().registerPattern("icons/*.png");
            // JavaFX extracts its Windows libraries from the classpath at runtime.
            hints.resources().registerPattern("*.dll");
            // JavaFX 22 MethodUtil reads this class as bytes through its own class loader.
            hints.resources().registerPattern("com/sun/javafx/reflect/Trampoline.class");
            registerWindowsClipboard(hints);
        }

        private static void registerWindowsClipboard(RuntimeHints hints) {
            // Glass loads this class by name and calls back through JNI, even during shutdown.
            TypeReference dnd = TypeReference.of("com.sun.glass.ui.win.WinDnDClipboard");
            hints.reflection().registerType(dnd, CATEGORIES);
            hints.jni().registerType(dnd, CATEGORIES);
            hints.jni().registerType(TypeReference.of("com.sun.glass.ui.win.WinSystemClipboard"), CATEGORIES);
            hints.reflection().registerType(TypeReference.of("com.sun.glass.ui.win.WinSystemClipboard"), CATEGORIES);
            hints.jni().registerType(TypeReference.of("com.sun.glass.ui.Clipboard"), CATEGORIES);
            hints.reflection().registerType(TypeReference.of("com.sun.glass.ui.Clipboard"), CATEGORIES);
            // Glass also queries the exception message when a native callback fails.
            hints.jni().registerType(Throwable.class, CATEGORIES);
            hints.reflection().registerType(Throwable.class, CATEGORIES);
        }
    }

}
