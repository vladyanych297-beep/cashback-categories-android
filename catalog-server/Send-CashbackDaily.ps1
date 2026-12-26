[CmdletBinding()]
param([switch]$Preview, [switch]$SendSample)

$ErrorActionPreference = 'Stop'
$utf8 = [Text.UTF8Encoding]::new($false)
$root = Join-Path $env:LOCALAPPDATA 'ESI.Company\CashbackDaily'
[IO.Directory]::CreateDirectory($root) | Out-Null
$sender = Join-Path $env:USERPROFILE '.codex\telegram-notify\Send-Telegram.ps1'
$state = Join-Path $root 'last-day.txt'
$lock = [IO.File]::Open((Join-Path $root 'delivery.lock'), 'OpenOrCreate','ReadWrite','None')
try {
    $now = [DateTimeOffset]::UtcNow.ToOffset([TimeSpan]::FromHours(3))
    $today = $now.Date
    $last = $today.AddDays(-1)
    if ($now.Hour -lt 9) { $last = $last.AddDays(-1) }
    $day = [datetime]::ParseExact([IO.File]::ReadAllText((Join-Path $root 'start-day.txt'),$utf8).Trim(),'yyyy-MM-dd',$null)
    if (Test-Path -LiteralPath $state) {
        $day = [datetime]::ParseExact([IO.File]::ReadAllText($state,$utf8).Trim(),'yyyy-MM-dd',$null).AddDays(1)
    }
    if ($Preview -or $SendSample) { $day = $today; $last = $today }
    for ($i=0; $i -lt 7 -and $day -le $last; $i++) {
        $iso = $day.ToString('yyyy-MM-dd')
        $info = [Diagnostics.ProcessStartInfo]::new()
        $info.FileName = "$env:WINDIR\System32\OpenSSH\ssh.exe"
        $info.Arguments = '-o BatchMode=yes -o ConnectTimeout=12 -o ServerAliveInterval=10 -o ServerAliveCountMax=2 leo "cd CashbackCatalog && venv\Scripts\python.exe -B daily_stats.py '+$iso+'"'
        $info.UseShellExecute = $false
        $info.CreateNoWindow = $true
        $info.RedirectStandardOutput = $true
        $info.StandardOutputEncoding = $utf8
        $p = [Diagnostics.Process]::Start($info)
        $report = $p.StandardOutput.ReadToEnd().Trim()
        $p.WaitForExit()
        if ($p.ExitCode -ne 0 -or !$report.Contains($day.ToString('dd.MM.yyyy')) -or $report.Length -gt 3600) {
            throw 'Daily report unavailable'
        }
        if ($Preview) { Write-Output $report; return }
        if ($SendSample) { $report = "TEST 1.4.27 | $($now.ToString('HH:mm')) MSK" + [Environment]::NewLine + $report }
        & $sender -ThreadId 'cashback-daily-personal' -Message $report
        if ($SendSample) { return }
        $tmp = $state + '.new'
        [IO.File]::WriteAllText($tmp,$iso,$utf8)
        if ([IO.File]::Exists($state)) { [IO.File]::Replace($tmp,$state,($state+'.bak')) }
        else { [IO.File]::Move($tmp,$state) }
        $day = $day.AddDays(1)
    }
} finally { $lock.Dispose() }
