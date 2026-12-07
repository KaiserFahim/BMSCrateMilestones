param(
  [Parameter(Mandatory=$true)][string]$DependencyDirectory,
  [string]$JavaHome = 'C:\Program Files\Java\jdk-25.0.2'
)
$ErrorActionPreference = 'Stop'
$taskRoot = $PSScriptRoot
$taskBuild = Join-Path $taskRoot 'build'
$taskClasses = Join-Path $taskBuild 'classes'
New-Item -ItemType Directory -Path $taskClasses -Force | Out-Null
$taskDependencies = Get-ChildItem -LiteralPath $DependencyDirectory -Recurse -File -Filter '*.jar'
if (!$taskDependencies) { throw 'No dependency JARs found.' }
$taskClasspath = ($taskDependencies.FullName -join ';').Replace('\','/')
$taskSource = Get-ChildItem -LiteralPath (Join-Path $taskRoot 'src\main\java') -Recurse -File -Filter '*.java'
$taskArguments = @('-encoding UTF-8', '--release 21')
$taskArguments += ('-classpath "'+$taskClasspath+'"')
$taskArguments += ('-d "'+$taskClasses.Replace('\','/')+'"')
$taskArguments += $taskSource.FullName | ForEach-Object { '"'+$_.Replace('\','/')+'"' }
$taskArgFile = Join-Path $taskBuild 'javac.args'
[IO.File]::WriteAllLines($taskArgFile,$taskArguments,[Text.UTF8Encoding]::new($false))
& (Join-Path $JavaHome 'bin\javac.exe') ('@'+$taskArgFile)
if ($LASTEXITCODE -ne 0) { throw 'Compilation failed.' }
Copy-Item -Path (Join-Path $taskRoot 'src\main\resources\*') -Destination $taskClasses -Recurse -Force
$taskVersionLine = (Select-String -LiteralPath (Join-Path $taskRoot 'src\main\resources\plugin.yml') -Pattern '^version:\s*(.+)$').Matches.Groups[1].Value.Trim()
$taskVersion = $taskVersionLine.Trim("'").Trim('"')
$taskJar = Join-Path $taskBuild ('BMSCrateMilestones-'+$taskVersion+'.jar')
& (Join-Path $JavaHome 'bin\jar.exe') --create --file $taskJar -C $taskClasses .
if ($LASTEXITCODE -ne 0) { throw 'JAR creation failed.' }
Write-Output $taskJar
