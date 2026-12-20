# Resolve the repository root from this script so the command works from any directory.
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$jar = Get-Item -LiteralPath (Join-Path $root 'target/rdpproxy-1.0.0.jar')
$inputDir = New-Item -ItemType Directory -Force -Path (Join-Path $root 'target/runtime-input')
Copy-Item -LiteralPath $jar.FullName -Destination $inputDir.FullName
$icon = Join-Path $PSScriptRoot 'assets/logo.ico'
$dest = Join-Path $root 'target/windows'
$appImage = Join-Path $dest 'RdpProxy'
if (Test-Path -LiteralPath $appImage) { Remove-Item -LiteralPath $appImage -Recurse -Force }
& "$env:JAVA_HOME/bin/jpackage.exe" --type app-image --name RdpProxy --app-version 1.0.0 `
    --input $inputDir.FullName --main-jar $jar.Name --dest $dest `
    --main-class org.springframework.boot.loader.launch.JarLauncher `
    --icon $icon `
    --java-options '--enable-native-access=ALL-UNNAMED' `
    --add-modules java.base,java.desktop,java.scripting,java.logging,java.management,java.naming,java.sql,java.instrument,java.security.jgss,java.net.http,jdk.unsupported,jdk.crypto.ec,jdk.localedata,jdk.zipfs
if ($LASTEXITCODE -ne 0) { throw 'jpackage failed' }
Get-ChildItem -LiteralPath (Join-Path $root 'target/windows/RdpProxy') -Recurse -File | ForEach-Object { $_.IsReadOnly = $false }
Compress-Archive -LiteralPath (Join-Path $root 'target/windows/RdpProxy') -DestinationPath (Join-Path $root 'target/RdpProxy-windows.zip') -Force
