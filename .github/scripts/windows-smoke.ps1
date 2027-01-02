# Starts the program the way Prism does, through the bridge; closes its window once and kills Java once.
param(
    [Parameter(Mandatory)][string]$Jar,
    [Parameter(Mandatory)][string]$Binary
)
$ErrorActionPreference = 'Stop'

$work = Join-Path $env:RUNNER_TEMP 'smoke pasta ç'
$dev = Join-Path $work 'dev'
New-Item -ItemType Directory -Force (Join-Path $dev 'native') | Out-Null
Copy-Item $Jar (Join-Path $dev 'crows-app.jar')
Copy-Item $Binary (Join-Path $dev 'native/crows.exe')

function Start-Program {
    $info = [System.Diagnostics.ProcessStartInfo]::new((Join-Path $env:JAVA_HOME 'bin/java.exe'))
    foreach ($argument in '-cp', (Join-Path $dev 'crows-app.jar'), 'com.birblabs.crows.app.AppMain') {
        $info.ArgumentList.Add($argument)
    }
    $info.RedirectStandardOutput = $true
    $info.Environment['CROWS_HOME'] = Join-Path $work 'home'
    $process = [System.Diagnostics.Process]::Start($info)

    $deadline = [DateTime]::Now.AddSeconds(60)
    while ($true) {
        $line = $process.StandardOutput.ReadLineAsync()
        $left = [Math]::Max(0, ($deadline - [DateTime]::Now).TotalMilliseconds)
        if (-not $line.Wait([int]$left)) { throw 'No CROWS_READY in 60 s' }
        if ($null -eq $line.Result) { throw 'The program ended before it was ready' }
        if ($line.Result -eq 'CROWS_READY') { return $process }
    }
}

function Get-Window {
    $deadline = [DateTime]::Now.AddSeconds(20)
    while ([DateTime]::Now -lt $deadline) {
        $found = Get-Process crows -ErrorAction SilentlyContinue | Where-Object { $_.MainWindowHandle -ne 0 }
        if ($found) { return $found }
        Start-Sleep -Milliseconds 200
    }
    throw 'No window of the program'
}

function Assert-NoneLeft([string]$when) {
    $deadline = [DateTime]::Now.AddSeconds(10)
    while (Get-Process crows -ErrorAction SilentlyContinue) {
        if ([DateTime]::Now -gt $deadline) { throw "crows.exe still running $when" }
        Start-Sleep -Milliseconds 200
    }
}

try {
    $process = Start-Program
    if (-not (Get-Window).CloseMainWindow()) { throw 'The window did not take the close request' }
    if (-not $process.WaitForExit(20000)) { throw 'Java still running after the window was closed' }
    if ($process.ExitCode -ne 0) { throw "Exit code $($process.ExitCode) after closing the window" }
    Assert-NoneLeft 'after closing the window'
    Write-Host 'Closed by the window: ok'

    $process = Start-Program
    Get-Window | Out-Null
    $process.Kill()
    Assert-NoneLeft 'after Java was killed'
    Write-Host 'Java killed: ok'
}
finally {
    Get-Process crows -ErrorAction SilentlyContinue | Stop-Process -Force
}
