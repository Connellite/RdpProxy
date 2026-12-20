package io.github.connellite.rdpproxy.entity;

import java.net.IDN;
import java.util.Locale;
import java.nio.charset.StandardCharsets;

import io.netty.util.NetUtil;

public record Settings(String local, String localPort, String target, String targetPort,
                       String proxy, String proxyPort, String user, String password, String language) {
    public static Settings defaults() {
        String lang = Locale.getDefault().getLanguage();
        return new Settings("127.0.0.1", "13389", "", "3389", "127.0.0.1", "1080",
            "", "", switch (lang) {
            case "ru", "zh" -> lang;
            default -> "en";
        });
    }

    private static boolean port(String value) {
        return value.matches("[0-9]{1,5}") && Integer.parseInt(value) >= 1 && Integer.parseInt(value) <= 65535;
    }

    public static String host(String name) {
        if (NetUtil.isValidIpV6Address(name)) return name.replace("[", "").replace("]", "");
        String ascii = IDN.toASCII(name, IDN.USE_STD3_ASCII_RULES);
        if (ascii.isBlank() || ascii.length() > 253 || ascii.equals(".")) throw new IllegalArgumentException();
        return ascii;
    }

    @SuppressWarnings("BooleanMethodIsAlwaysInverted")
    public boolean valid() {
        try {
            host(local);
            host(target);
            host(proxy);
            return port(localPort) && port(targetPort) && port(proxyPort)
                && user.isEmpty() == password.isEmpty()
                && StandardCharsets.US_ASCII.newEncoder().canEncode(user + password)
                && user.length() <= 255 && password.length() <= 255;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    @Override public String toString() {
        return "Settings[redacted]";
    }
}
