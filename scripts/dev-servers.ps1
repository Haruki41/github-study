<#
.SYNOPSIS
  開発サーバー（API・画面）を、必ず決められたポートで起動・停止・確認する。

.DESCRIPTION
  ポートが他のプロセスに使われていたら、その持ち主を停止してから起動する。
  別ポートで起動することはしない。
    バックエンド（Spring Boot） : 8080
    フロントエンド（Vite）      : 5173
  ポート番号を変えるときは、この表・application.properties・vite.config.ts・CLAUDE.md を一緒に直す。

  自動で停止しない持ち主（報告して終了する）：
    - Windows のシステム（PID 4 以下）
    - Docker・WSL 関連のプロセス（止めると Docker 全体が落ちるため）

.EXAMPLE
  powershell -NoProfile -ExecutionPolicy Bypass -File scripts/dev-servers.ps1 -Action start
  powershell -NoProfile -ExecutionPolicy Bypass -File scripts/dev-servers.ps1 -Action stop
  powershell -NoProfile -ExecutionPolicy Bypass -File scripts/dev-servers.ps1 -Action status
#>
param(
  [ValidateSet('start', 'stop', 'status')][string]$Action = 'status',
  [ValidateSet('all', 'backend', 'frontend')][string]$Target = 'all'
)

$ErrorActionPreference = 'Stop'
$Root = Split-Path -Parent $PSScriptRoot
$NodeDir = 'C:\Program Files\nodejs'

$Servers = @(
  [pscustomobject]@{ Name = 'backend'; Port = 8080; Dir = (Join-Path $Root 'backend');  ReadyUrl = 'http://localhost:8080/hello'; TimeoutSec = 300 }
  [pscustomobject]@{ Name = 'frontend'; Port = 5173; Dir = (Join-Path $Root 'frontend'); ReadyUrl = 'http://localhost:5173/';      TimeoutSec = 90 }
)
if ($Target -ne 'all') { $Servers = @($Servers | Where-Object { $_.Name -eq $Target }) }

# 自動では停止しないプロセス名（Docker・WSL 関連）
$ProtectedNames = '^(com\.docker|docker|Docker Desktop|wslrelay|wslhost|wsl|vpnkit|vmmem|vmwp)'

# 起動・停止の履歴（原因不明の停止を調べるため）。スクリプトを通した起動・停止は、ここに必ず残る。
# 「起動」の記録しかないのにポートが空いていれば、スクリプトを通さずに止まったことが分かる。
$HistoryLog = Join-Path $env:TEMP 'taskboard-history.log'

function Write-History([int]$Port, [string]$Message) {
  $line = '{0} [{1}] {2}' -f (Get-Date -Format 'yyyy-MM-dd HH:mm:ss'), $Port, $Message
  try { Add-Content -Path $HistoryLog -Value $line -Encoding UTF8 } catch { }   # 記録に失敗しても本来の処理は止めない
}

function Get-PortOwners([int]$Port) {
  @(Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue |
      Select-Object -ExpandProperty OwningProcess -Unique)
}

function Stop-PortOwners([int]$Port) {
  $owners = Get-PortOwners $Port
  foreach ($ownerPid in $owners) {
    if ($ownerPid -le 4) {
      throw "ポート $Port はシステム（PID $ownerPid）が使用中です。自動では停止しません。ユーザーに確認してください。"
    }
    $proc = Get-Process -Id $ownerPid -ErrorAction SilentlyContinue
    $name = if ($proc) { $proc.ProcessName } else { '(不明)' }
    if ($name -match $ProtectedNames) {
      throw "ポート $Port は $name（PID $ownerPid）が使用中です。Docker・WSL 関連のため自動では停止しません。ユーザーに確認してください。"
    }
    Write-Host "[停止] ポート $Port を使用中の $name（PID $ownerPid）を停止します"
    Write-History $Port ("stop {0} pid={1}（スクリプトの -Action {2} による）" -f $name, $ownerPid, $Action)
    & taskkill.exe /PID $ownerPid /T /F | Out-Null
  }
  # 解放されるまで待つ
  for ($i = 0; $i -lt 30; $i++) {
    if ((Get-PortOwners $Port).Count -eq 0) { return }
    Start-Sleep -Milliseconds 500
  }
  throw "ポート $Port を解放できませんでした。使用中のプロセスを確認してください。"
}

function Show-Status($Server) {
  $owners = Get-PortOwners $Server.Port
  if ($owners.Count -eq 0) {
    Write-Host ("[{0}] ポート {1}: 空き（停止中）" -f $Server.Name, $Server.Port)
  } else {
    foreach ($ownerPid in $owners) {
      $proc = Get-Process -Id $ownerPid -ErrorAction SilentlyContinue
      $name = if ($proc) { $proc.ProcessName } else { '(不明)' }
      Write-Host ("[{0}] ポート {1}: 使用中 {2}（PID {3}）" -f $Server.Name, $Server.Port, $name, $ownerPid)
    }
  }
}

function Start-Server($Server) {
  Stop-PortOwners $Server.Port   # 競合していれば、持ち主を停止して必ず空ける

  # 前回の起動用 cmd が入力待ちなどで残っていると、ログファイルを握ったままになり、起動に失敗する。
  # ポートの持ち主ではないので、ここで探して終了する。
  $stale = @(Get-CimInstance Win32_Process -Filter "Name='cmd.exe'" -ErrorAction SilentlyContinue |
      Where-Object { $_.CommandLine -like ("*taskboard-start-{0}.cmd*" -f $Server.Name) })
  foreach ($p in $stale) {
    Write-Host ("[停止] 前回の起動用 cmd（PID {0}）が残っていたので停止します" -f $p.ProcessId)
    Write-History $Server.Port ("stop leftover launcher cmd pid={0}（残っていた起動用 cmd）" -f $p.ProcessId)
    & taskkill.exe /PID $p.ProcessId /T /F | Out-Null
  }

  $log = Join-Path $env:TEMP ("taskboard-{0}.log" -f $Server.Name)
  $err = Join-Path $env:TEMP ("taskboard-{0}.err" -f $Server.Name)
  # 前回のログは消さず、.prev として残す（止まった原因の手がかりになる）
  foreach ($f in @($log, $err)) {
    if (Test-Path $f) { Move-Item -Path $f -Destination "$f.prev" -Force -ErrorAction SilentlyContinue }
  }

  if (Test-Path $NodeDir) { $env:Path = "$NodeDir;$env:Path" }
  if ($Server.Name -eq 'backend') {
    $command = '"' + (Join-Path $Server.Dir 'gradlew.bat') + '" bootRun'
  } else {
    if (-not (Test-Path (Join-Path $Server.Dir 'node_modules'))) {
      Write-Host '[準備] npm install を実行します'
      Push-Location $Server.Dir
      try { & npm.cmd install | Out-Null } finally { Pop-Location }
    }
    $command = 'npm.cmd run dev'
  }

  # 呼び出し元の出力パイプを引き継がないよう、WMI で独立したプロセスとして起動する
  # （Start-Process だと、サーバーが終わるまで呼び出し側が待たされることがある）。
  # PATH は WMI 側に渡らないため、ラッパーの .cmd に明示する。
  $wrapper = Join-Path $env:TEMP ("taskboard-start-{0}.cmd" -f $Server.Name)
  $lines = @(
    '@echo off',
    ('set "PATH={0}"' -f $env:Path),
    ('cd /d "{0}"' -f $Server.Dir),
    ('{0} > "{1}" 2> "{2}"' -f $command, $log, $err)
  )
  [IO.File]::WriteAllLines($wrapper, $lines, [Text.Encoding]::Default)

  Write-Host ("[起動] {0}（ポート {1}）" -f $Server.Name, $Server.Port)
  # ウィンドウを隠して起動する（ShowWindow = 0）。
  # 隠さないと、Windows の「既定のターミナル」が Windows Terminal の場合、サーバーのコンソールが
  # 見えるウィンドウになり、そこで押された Ctrl+C（コピーの癖を含む）でサーバーが止まる。
  # 試して使えなかった指定：CREATE_NO_WINDOW（WMI が受け付けない。戻り値 21）、
  # CREATE_NEW_PROCESS_GROUP（起動直後に「バッチ ジョブを終了しますか」が出て失敗する）。
  $startup = New-CimInstance -ClassName Win32_ProcessStartup -ClientOnly -Property @{ ShowWindow = [uint16]0 }
  $created = Invoke-CimMethod -ClassName Win32_Process -MethodName Create `
    -Arguments @{ CommandLine = ('cmd.exe /c "{0}"' -f $wrapper); CurrentDirectory = $Server.Dir; ProcessStartupInformation = $startup }
  if ($created.ReturnValue -ne 0) { throw ("{0} の起動に失敗しました（WMI コード {1}）" -f $Server.Name, $created.ReturnValue) }
  $launcherPid = $created.ProcessId

  $deadline = (Get-Date).AddSeconds($Server.TimeoutSec)
  while ((Get-Date) -lt $deadline) {
    Start-Sleep -Seconds 3
    try {
      $res = Invoke-WebRequest $Server.ReadyUrl -UseBasicParsing -TimeoutSec 3
      if ($res.StatusCode -eq 200 -and (Get-PortOwners $Server.Port).Count -gt 0) {
        Write-Host ("[OK] {0} が http://localhost:{1} で起動しました" -f $Server.Name, $Server.Port)
        $ownerPid = (Get-PortOwners $Server.Port | Select-Object -First 1)
        Write-History $Server.Port ("start {0} ok pid={1} launcher={2}" -f $Server.Name, $ownerPid, $launcherPid)
        return
      }
    } catch { }
    if (-not (Get-Process -Id $launcherPid -ErrorAction SilentlyContinue)) { break }   # 起動に失敗して終了した
  }
  Write-History $Server.Port ("start {0} failed（起動できなかった）" -f $Server.Name)
  Write-Host "---- ログ（末尾）----"
  if (Test-Path $log) { Get-Content $log -Tail 20 }
  if (Test-Path $err) { Get-Content $err -Tail 20 }
  throw ("{0} がポート {1} で起動できませんでした。別ポートでの起動はしません。ログを確認してください。" -f $Server.Name, $Server.Port)
}

switch ($Action) {
  'status' {
    foreach ($s in $Servers) { Show-Status $s }
    if (Test-Path $HistoryLog) {
      $history = @(Get-Content $HistoryLog -Encoding UTF8)
      Write-Host "---- 起動・停止の履歴（直近 6 件。$HistoryLog）----"
      $history | Select-Object -Last 6 | ForEach-Object { Write-Host $_ }
      foreach ($s in $Servers) {
        if ((Get-PortOwners $s.Port).Count -gt 0) { continue }
        $last = $history | Where-Object { $_ -match ('\[{0}\]' -f $s.Port) } | Select-Object -Last 1
        if ($last -and $last -match ' start .* ok ') {
          Write-Host ("[警告] {0}（ポート {1}）は、最後の記録が『起動』のままなのに停止しています。スクリプトを通さずに止まった可能性があります。前回のログ：{2}\taskboard-{0}.log(.prev)" -f $s.Name, $s.Port, $env:TEMP)
        }
      }
    }
  }
  'stop'   { foreach ($s in $Servers) { Stop-PortOwners $s.Port; Write-Host ("[停止済み] {0}（ポート {1}）" -f $s.Name, $s.Port) } }
  'start'  { foreach ($s in $Servers) { Start-Server $s } }
}
