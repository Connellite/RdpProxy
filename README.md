# RdpProxy

RdpProxy accepts TCP connections from a Remote Desktop client and forwards them through the SOCKS5 proxy server to the RDP server you choose. The JavaFX window follows the layout of [WinProxy](https://github.com/lowphpcom/winproxy).

## Connect to a remote desktop

1. Enable SOCKS5 in Proxy. If both applications run on the same computer, use `127.0.0.1` and port `1080`.
2. In RdpProxy, choose a local address and an available port. The default is `127.0.0.1:13389`.
3. Enter the remote computer's hostname or IP address and RDP port (usually `3389`). Proxy must be able to reach this address.
4. Enter the SOCKS5 address and port. If Proxy requires authentication, fill in both the SOCKS5 username and password using ASCII characters. Enter your Windows credentials in the Remote Desktop client.
5. Click **Start**. The **Running** status means RdpProxy is listening on the local port. Run `mstsc /v:127.0.0.1:13389` if you kept the defaults. RdpProxy sends a SOCKS5 CONNECT request for each new client.
6. Click **Stop** to close all connections and release the port. You can switch languages without interrupting active connections.

Keep the listener on `127.0.0.1` if you only connect from this computer. If you bind it to a network interface, other computers that can reach the port can use the tunnel.

## Settings

RdpProxy creates the SQLite database at `data/rdpproxy.db` relative to the working directory. To change the directory, pass `--rdpproxy.data-dir=C:\RdpProxyData` when launching the application. RdpProxy saves settings when you start the proxy, change the language, or close the window.

**The database stores the SOCKS5 password in plain text.** Restrict access to the data directory and exclude the database when sharing logs.


## Build and run on the JVM

Set `JAVA_HOME` to your JDK 21 directory. Run these commands in PowerShell from the project root.

```powershell
.\mvnw.cmd clean package
& "$env:JAVA_HOME/bin/java.exe" -jar target/rdpproxy-1.0.0.jar
```

### Portable Windows package

After building the JAR, run `.\installer\package-runtime.ps1` to create a Windows package with a bundled JVM. Extract the entire `target/RdpProxy-windows.zip` archive to a writable folder and run `RdpProxy\RdpProxy.exe`. Keep the `app` and `runtime` folders alongside the executable.

## GraalVM Native Image

Spring Boot 4 [requires GraalVM JDK 25 or newer](https://docs.spring.io/spring-boot/4.0/system-requirements.html#system-requirements.graal) for Native Image. The Java 21 compiler target applies to JVM bytecode. A native executable built with GraalVM 24 must be rebuilt.

Use Windows x64, GraalVM JDK 25 with `native-image`, MSVC, and the Windows SDK. Open an x64 developer shell, point `JAVA_HOME` and `GRAALVM_HOME` to the same GraalVM installation, and put its `bin` directory first on `PATH`. If building in IntelliJ IDEA, select that JDK for the Maven runner. Run these commands from the project root with an interactive Windows desktop.

```powershell
.\mvnw.cmd -version
native-image.cmd --version
.\mvnw.cmd clean package -Pnative
.\target\RdpProxy.exe
```

The native profile opens and closes the JavaFX window automatically to capture JNI calls, reflection, and resources before Spring AOT and Native Image run. The tracing JVM uses a separate database and log under `target/trace-data`. Tracing and the native executable both use software rendering.

## Diagnostics

Spring Boot writes application logs to `%LOCALAPPDATA%\RdpProxy\rdpproxy.log`. If `LOCALAPPDATA` is unset, the base directory defaults to `java.io.tmpdir`. The application package logs at DEBUG by default. To reduce verbosity, pass `--logging.level.io.github.connellite.rdpproxy=INFO`.

If the window fails to open, check the last startup sequence and any exception stack trace. If there are no new entries, the failure may have happened before Spring Boot initialized logging.
