package io.github.connellite.rdpproxy.i18n;

import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;

public record Messages(ResourceBundle resources) {
    public static final List<String> LANGUAGES = List.of("ru", "en", "zh");

    public enum State {STOPPED, STARTING, RUNNING, STOPPING, CLOSING}

    public enum Error {INVALID, BIND, SESSION, DATABASE, STOP}

    public static Messages forLanguage(String code) {
        String tag = LANGUAGES.contains(code) ? code : "en";
        return new Messages(ResourceBundle.getBundle("i18n.messages", Locale.forLanguageTag(tag)));
    }

    public String title() {
        return resources.getString("title");
    }

    public String status(State state) {
        return resources.getString(state.name());
    }

    public String error(Error error) {
        return error == null ? "" : resources.getString(error.name());
    }

    public String language(String code) {
        return resources.getString(code);
    }

    public String saveFailed() {
        return resources.getString("saveFailed");
    }

    public String cancel() {
        return resources.getString("cancel");
    }

    public String close() {
        return resources.getString("close");
    }
}
