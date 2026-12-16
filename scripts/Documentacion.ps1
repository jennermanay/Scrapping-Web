$ErrorActionPreference='Stop'
$taskRoot=Split-Path -Parent $PSScriptRoot
Set-Location -LiteralPath $taskRoot
if(Test-Path -LiteralPath 'C:/Program Files/Java/jdk-21.0.12.1'){$env:JAVA_HOME='C:/Program Files/Java/jdk-21.0.12.1'}
$env:Path="$env:JAVA_HOME/bin;$env:Path"
& mvn.cmd -B -ntp javadoc:javadoc
if($LASTEXITCODE -ne 0){throw 'No se pudo generar Javadoc.'}
Write-Output 'Documentación generada en docs/api/index.html'
