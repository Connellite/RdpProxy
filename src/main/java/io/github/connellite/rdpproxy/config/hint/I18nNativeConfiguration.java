package io.github.connellite.rdpproxy.config.hint;

import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.RuntimeHintsRegistrar;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.ImportRuntimeHints;

@Configuration(proxyBeanMethods = false)
@ImportRuntimeHints(I18nNativeConfiguration.Hints.class)
public class I18nNativeConfiguration {

    static final class Hints implements RuntimeHintsRegistrar {
        @Override
        public void registerHints(RuntimeHints hints, ClassLoader classLoader) {
            // GraalVM 24 expects a glob for every resource. The native profile registers the bundle.
            // hints.resources().registerResourceBundle("i18n.messages");
            hints.resources().registerPattern("i18n/*.properties");
        }
    }

}
