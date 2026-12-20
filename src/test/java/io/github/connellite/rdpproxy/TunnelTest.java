package io.github.connellite.rdpproxy;

import io.github.connellite.rdpproxy.entity.Settings;
import io.github.connellite.rdpproxy.service.TunnelService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.DataInputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@Timeout(45)
class TunnelTest {
    static final String HOST = "127.0.0.1";

    static ServerSocket listener() throws IOException {
        var server = new ServerSocket(0, 10, InetAddress.getByName(HOST));
        server.setSoTimeout(5000);
        return server;
    }

    static Socket socket(int port) throws IOException {
        var socket = new Socket(HOST, port);
        socket.setSoTimeout(5000);
        return socket;
    }

    static Settings config(int local, int proxy, boolean auth) {
        return new Settings(HOST, "" + local, "desktop.test", "3389", HOST, "" + proxy,
                auth ? "user" : "", auth ? "secret" : "", "ru");
    }

    private static String readString(DataInputStream in) throws IOException {
        return new String(in.readNBytes(in.readUnsignedByte()), StandardCharsets.US_ASCII);
    }

    private static void handshake(Socket remote, boolean auth, boolean reject) throws IOException {
        remote.setSoTimeout(5000);
        var in = new DataInputStream(remote.getInputStream());
        var out = remote.getOutputStream();
        assertEquals(5, in.readUnsignedByte());
        assertArrayEquals(auth ? new byte[]{0, 2} : new byte[]{0}, in.readNBytes(in.readUnsignedByte()));
        out.write(new byte[]{5, (byte) (auth ? 2 : 0)});
        if (auth) {
            assertEquals(1, in.readUnsignedByte());
            assertEquals("user", readString(in));
            assertEquals("secret", readString(in));
            out.write(new byte[]{1, (byte) (reject ? 1 : 0)});
            if (reject) return;
        }
        assertArrayEquals(new byte[]{5, 1, 0, 3}, in.readNBytes(4));
        assertEquals("desktop.test", readString(in));
        assertEquals(3389, in.readUnsignedShort());
        out.write(new byte[]{5, (byte) (reject ? 5 : 0), 0, 1, 127, 0, 0, 1, 0, 1});
    }

    @Test void reconnectAfterRejectedPasswordOrCommand() throws Exception {
        for (boolean auth : new boolean[]{true, false}) {
            try (var socks = listener(); var service = new TunnelService()) {
                var events = new LinkedBlockingQueue<Boolean>();
                Settings cfg;
                try (var occupied = listener()) {
                    cfg = config(occupied.getLocalPort(), socks.getLocalPort(), auth);
                    assertThrows(ExecutionException.class, () -> service.start(cfg, events::add).get());
                }
                int port = service.start(cfg, events::add).get();
                try (var client = socket(port); var remote = socks.accept()) {
                    handshake(remote, auth, true);
                    assertEquals(false, events.poll(5, TimeUnit.SECONDS));
                    assertEquals(-1, client.getInputStream().read());
                }
                try (var client = socket(port); var remote = socks.accept()) {
                    client.getOutputStream().write(42);
                    handshake(remote, auth, false);
                    assertEquals(true, events.poll(5, TimeUnit.SECONDS));
                    assertEquals(42, remote.getInputStream().read());
                    remote.getOutputStream().write(91);
                    assertEquals(91, client.getInputStream().read());
                    service.stop().get();
                    assertEquals(-1, client.getInputStream().read());
                    assertEquals(-1, remote.getInputStream().read());
                }
            }
        }
    }

    static int freePort() throws IOException {
        try (var server = listener()) {
            return server.getLocalPort();
        }
    }

    @Test void stopClosesEstablishedAndPendingChannels() throws Exception {
        try (var socks = listener(); var service = new TunnelService()) {
            int port = service.start(config(freePort(), socks.getLocalPort(), false), ok -> {}).get();
            try (var first = socket(port); var a = socks.accept();
                 var second = socket(port); var b = socks.accept()) {
                handshake(a, false, false);
                a.getOutputStream().write(7);
                assertEquals(7, first.getInputStream().read());
                b.setSoTimeout(5000);
                assertArrayEquals(new byte[]{5, 1, 0}, b.getInputStream().readNBytes(3));
                service.stop().get(2, TimeUnit.SECONDS);
                for (var channel : new Socket[]{first, second, a, b}) {
                    assertEquals(-1, channel.getInputStream().read());
                }
            }
        }
    }

    @Test void twentyRestartsDuringHandshake() throws Exception {
        try (var socks = listener(); var service = new TunnelService()) {
            var cfg = config(freePort(), socks.getLocalPort(), false);
            for (int i = 0; i < 20; i++) {
                int port = service.start(cfg, ok -> {}).get();
                try (var client = socket(port); var remote = socks.accept()) {
                    remote.setSoTimeout(5000);
                    assertArrayEquals(new byte[]{5, 1, 0}, remote.getInputStream().readNBytes(3));
                    service.stop().get(2, TimeUnit.SECONDS);
                    assertEquals(-1, remote.getInputStream().read());
                    assertEquals(-1, client.getInputStream().read());
                }
            }
        }
    }
}
