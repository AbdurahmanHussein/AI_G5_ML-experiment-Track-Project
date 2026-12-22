@echo off
setlocal
set "MLTRACK_SQLITE_VERSION=3.55.0.0"
set "MLTRACK_SQLITE_SHA256=E3C658125A6FAF6399BAA84BB4418C739F4EAB8266BE9648C0C1A0DF97EC2C0F"
set "MLTRACK_SQLITE_BUILD=%~dp0out\sqlite"
set "MLTRACK_SQLITE_JAR=%MLTRACK_SQLITE_BUILD%\sqlite-jdbc-%MLTRACK_SQLITE_VERSION%.jar"
set "MLTRACK_SQLITE_DATABASE=%~1"
if not defined MLTRACK_SQLITE_DATABASE set "MLTRACK_SQLITE_DATABASE=%~dp0experiments.sqlite"

powershell -NoProfile -Command ^
    "$ErrorActionPreference='Stop';" ^
    "function Get-DriverDigest($path) { $sha=[Security.Cryptography.SHA256]::Create(); try { [BitConverter]::ToString($sha.ComputeHash([IO.File]::ReadAllBytes($path))).Replace('-','') } finally { $sha.Dispose() } };" ^
    "$jar=$env:MLTRACK_SQLITE_JAR; $hash=$env:MLTRACK_SQLITE_SHA256;" ^
    "if (!(Test-Path -LiteralPath $jar)) {" ^
    "    New-Item -ItemType Directory -Path $env:MLTRACK_SQLITE_BUILD -Force | Out-Null;" ^
    "    $download=$jar+'.download'; $version=$env:MLTRACK_SQLITE_VERSION;" ^
    "    Invoke-WebRequest -UseBasicParsing -Uri ('https://repo.maven.apache.org/maven2/org/xerial/sqlite-jdbc/'+$version+'/sqlite-jdbc-'+$version+'.jar') -OutFile $download;" ^
    "    if ((Get-DriverDigest $download) -ne $hash) { throw 'Downloaded SQLite driver failed its SHA-256 check.' };" ^
    "    Move-Item -LiteralPath $download -Destination $jar" ^
    "}; if ((Get-DriverDigest $jar) -ne $hash) { throw ('Cached SQLite driver failed its SHA-256 check. Remove this file and try again: '+$jar) }"
if errorlevel 1 exit /b 1

javac --release 21 -sourcepath "%~dp0src" -d "%MLTRACK_SQLITE_BUILD%" "%~dp0src\mltrack\storage\SqliteArchive.java"
if errorlevel 1 exit /b 1
java --enable-native-access=ALL-UNNAMED -cp "%MLTRACK_SQLITE_BUILD%;%MLTRACK_SQLITE_JAR%" mltrack.storage.SqliteArchive "%MLTRACK_SQLITE_DATABASE%"
exit /b %errorlevel%
