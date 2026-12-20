# Run from the repository root after mvnw.cmd package with a Windows JDK 21.
$ErrorActionPreference = 'Stop'
$jar = Get-Item -LiteralPath 'target/rdpproxy-1.0.0.jar'
$inputDir = New-Item -ItemType Directory -Force -Path 'target/runtime-input'
Copy-Item -LiteralPath $jar.FullName -Destination $inputDir.FullName
& "$env:JAVA_HOME/bin/jpackage.exe" --type app-image --name RdpProxy --app-version 1.0.0 `
    --input $inputDir.FullName --main-jar $jar.Name --dest target/windows `
    --main-class org.springframework.boot.loader.launch.JarLauncher `
    --java-options '--enable-native-access=ALL-UNNAMED' `
    --add-modules java.base,java.desktop,java.scripting,java.logging,java.management,java.naming,java.sql,java.instrument,java.security.jgss,java.net.http,jdk.unsupported,jdk.crypto.ec,jdk.localedata,jdk.zipfs
if ($LASTEXITCODE -ne 0) { throw 'jpackage failed' }
Get-ChildItem -LiteralPath target/windows/RdpProxy -Recurse -File | ForEach-Object { $_.IsReadOnly = $false }
Compress-Archive -LiteralPath target/windows/RdpProxy -DestinationPath target/RdpProxy-windows.zip -Force
