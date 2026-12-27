param(
    [Parameter(Mandatory)] [string] $Jdk,
    [Parameter(Mandatory)] [string] $JavaFx,
    [string] $SqliteJar = (Join-Path $PSScriptRoot 'out/sqlite/sqlite-jdbc-3.55.0.0.jar')
)

$ErrorActionPreference = 'Stop'
$jdkBin = Join-Path (Resolve-Path -LiteralPath $Jdk) 'bin'
$fxLib = (Resolve-Path -LiteralPath $JavaFx).Path
$driver = (Resolve-Path -LiteralPath $SqliteJar).Path
$driverName = 'sqlite-jdbc-3.55.0.0.jar'
$driverHash = 'E3C658125A6FAF6399BAA84BB4418C739F4EAB8266BE9648C0C1A0DF97EC2C0F'
if ((Get-FileHash -LiteralPath $driver).Hash -ne $driverHash) {
    throw "Expected the verified SQLite JDBC $driverName."
}

$build = Join-Path $PSScriptRoot "out/windows-$([guid]::NewGuid().ToString('N'))"
$classes = Join-Path $build 'classes'
$inputFiles = Join-Path $build 'input'
$inputFx = Join-Path $inputFiles 'fx'
$output = Join-Path $build 'package'
New-Item -ItemType Directory -Path $classes, $inputFx, $output | Out-Null
$fxJars = Get-ChildItem -LiteralPath $fxLib -Filter 'javafx*.jar' -File
if (!$fxJars) { throw 'Provide the lib folder from a Windows JavaFX SDK.' }
Copy-Item -LiteralPath $fxJars.FullName -Destination $inputFx
$fxNative = Get-ChildItem -LiteralPath $fxLib -Filter '*.dll' -File
if ($fxNative) { Copy-Item -LiteralPath $fxNative.FullName -Destination $inputFx }
Copy-Item -LiteralPath $driver -Destination (Join-Path $inputFiles $driverName)

$sources = (Get-ChildItem -LiteralPath (Join-Path $PSScriptRoot 'src') -Filter '*.java' -File -Recurse).FullName
& "$jdkBin/javac.exe" --release 21 -encoding UTF-8 --module-path $inputFx --add-modules javafx.controls -d $classes $sources
if ($LASTEXITCODE -ne 0) { throw 'Java compilation failed.' }

$resources = Join-Path $PSScriptRoot 'src/mltrack/gui'
Copy-Item -LiteralPath @(
    (Join-Path $resources 'sit.css')
    (Join-Path $resources 'Poppins-Regular.ttf')
    (Join-Path $resources 'Poppins-Bold.ttf')
    (Join-Path $resources 'Poppins-OFL.txt')
) -Destination (Join-Path $classes 'mltrack/gui')
$exampleFiles = @(
    (Join-Path $PSScriptRoot 'examples/decision-tree-examples.csv')
    (Join-Path $PSScriptRoot 'examples/neural-network-examples.csv')
    (Join-Path $PSScriptRoot 'examples/EXAMPLE-SOURCES.md')
)
$exampleResources = Join-Path $classes 'mltrack/examples'
New-Item -ItemType Directory -Path $exampleResources | Out-Null
Copy-Item -LiteralPath $exampleFiles -Destination $exampleResources
$manifest = Join-Path $build 'manifest.mf'
Set-Content -LiteralPath $manifest -Encoding ascii -Value "Class-Path: $driverName"
& "$jdkBin/jar.exe" --create --file (Join-Path $inputFiles 'mltrack.jar') --manifest $manifest -C $classes .
if ($LASTEXITCODE -ne 0) { throw 'Could not create the application JAR.' }

$modules = 'java.desktop,java.sql,java.management,java.naming,jdk.unsupported,jdk.unsupported.desktop,jdk.crypto.ec'
$packageOptions = @(
    '--type', 'app-image', '--name', 'MLTrack', '--input', $inputFiles, '--dest', $output
    '--main-jar', 'mltrack.jar', '--main-class', 'mltrack.gui.MlTrackApp', '--add-modules', $modules
    '--java-options', '--module-path=$APPDIR/fx'
    '--java-options', '-Djava.library.path=$APPDIR/fx'
    '--java-options', '--add-modules=javafx.controls'
    '--java-options', '--enable-native-access=ALL-UNNAMED,javafx.graphics'
)
& "$jdkBin/jpackage.exe" @packageOptions
if ($LASTEXITCODE -ne 0) { throw 'Could not create the portable Windows app.' }

$image = Join-Path $output 'MLTrack'
$examples = Join-Path $image 'examples'
New-Item -ItemType Directory -Path $examples | Out-Null
Copy-Item -LiteralPath $exampleFiles -Destination $examples
Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'examples/reproduce-benchmarks.cjs') -Destination $examples
Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'README.md') -Destination $image

$zip = Join-Path $build 'MLTrack-Windows.zip'
Compress-Archive -LiteralPath $image -DestinationPath $zip
Write-Output $zip
