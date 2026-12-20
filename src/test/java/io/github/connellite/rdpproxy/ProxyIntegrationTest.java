package io.github.connellite.rdpproxy;

import io.github.connellite.rdpproxy.entity.Settings;
import io.github.connellite.rdpproxy.service.TunnelService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;

import java.net.ConnectException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;
import java.util.concurrent.TimeUnit;

import static io.github.connellite.rdpproxy.TunnelTest.*;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named = "proxy.jar", matches = ".+")
class ProxyIntegrationTest {
    @Test @Timeout(100)
    void roundTripThroughProxy(@TempDir Path temp) throws Exception {
        try (var target = listener(); var service = new TunnelService()) {
            int port = freePort();
            var process = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                    "-jar", Path.of(System.getProperty("proxy.jar")).toAbsolutePath().toString(),
                    "--server.address=127.0.0.1", "--server.port=0", "--proxy.data-dir=" + temp.resolve("data"),
                    "--proxy.socks5.enabled=true", "--proxy.socks5.bind-host=127.0.0.1",
                    "--proxy.socks5.port=" + port, "--proxy.socks-auth-required=false")
                    .directory(temp.toFile()).redirectErrorStream(true)
                    .redirectOutput(temp.resolve("proxy.log").toFile()).start();
            try {
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(70);
                while (process.isAlive()) {
                    assertTrue(System.nanoTime() < deadline, "Proxy startup timed out");
                    try (var probe = socket(port)) {
                        break;
                    } catch (ConnectException waiting) {
                        Thread.sleep(250);
                    }
                }
                assertTrue(process.isAlive(), "Proxy exited during startup");
                var cfg = new Settings(HOST, "" + freePort(), HOST, "" + target.getLocalPort(),
                        HOST, "" + port, "", "", "en");
                try (var client = socket(service.start(cfg, ok -> {}).get());
                     var desktop = target.accept()) {
                    desktop.setSoTimeout(5000);
                    byte[] data = new byte[256 * 1024];
                    new Random(1).nextBytes(data);
                    client.getOutputStream().write(data);
                    assertArrayEquals(data, desktop.getInputStream().readNBytes(data.length));
                    desktop.getOutputStream().write(data);
                    assertArrayEquals(data, client.getInputStream().readNBytes(data.length));
                }
            } finally {
                process.destroy();
                if (!process.waitFor(5, TimeUnit.SECONDS)) process.destroyForcibly().waitFor();
                // Windows can retain SQLite's shared-memory mapping briefly after exit.
                Path shm = temp.resolve("data/proxy.db-shm");
                for (int attempt = 0; attempt < 30; attempt++) {
                    try {
                        Files.deleteIfExists(shm);
                        break;
                    } catch (FileSystemException busy) {
                        Thread.sleep(100);
                    }
                }
            }
        }
    }
}
