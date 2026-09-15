param(
    [string]$Studio = 'D:\Android Studio',
    [string]$WorkDirectory = ''
)
$ErrorActionPreference = 'Stop'
$project = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
if (!$WorkDirectory) { $WorkDirectory = Join-Path $project 'build\tests' }
New-Item -ItemType Directory -Force -Path $WorkDirectory | Out-Null
$env:JAVA_HOME = Join-Path $Studio 'jbr'
$jar = Join-Path $WorkDirectory 'core-tests.jar'
& (Join-Path $Studio 'plugins\Kotlin\kotlinc\bin\kotlinc.bat') `
    (Join-Path $project 'app\src\main\kotlin\org\feedpause\app\core\TimeRules.kt') `
    (Join-Path $project 'tests\CoreTests.kt') '-jvm-target' '17' '-include-runtime' '-d' $jar
if ($LASTEXITCODE -ne 0) { throw 'Test compilation failed.' }
& (Join-Path $Studio 'jbr\bin\java.exe') '-jar' $jar
if ($LASTEXITCODE -ne 0) { throw 'Core tests failed.' }
