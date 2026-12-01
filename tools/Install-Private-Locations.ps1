param(
    [string]$List = (Join-Path $PSScriptRoot "Server List.txt"),
    [switch]$Fdroid
)
$ErrorActionPreference = "Stop"

try {
    if (!(Test-Path -LiteralPath $List -PathType Leaf)) {
        throw "Place Server List.txt next to this script, or specify its path with -List."
    }
    $command = Get-Command adb.exe -ErrorAction SilentlyContinue
    $adb = if ($command) { $command.Source } else {
        Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
    }
    if (!(Test-Path -LiteralPath $adb)) {
        throw "Install Android SDK Platform-Tools or add adb to PATH."
    }
    $package = if ($Fdroid) { "com.ligh7ning.pattngbase.fdroid" } else { "com.ligh7ning.pattngbase" }
    & $adb get-state | Out-Null
    if ($LASTEXITCODE -ne 0) {
        throw "Connect one Android device and allow USB debugging."
    }
    & $adb shell am force-stop $package | Out-Null
    $start = New-Object System.Diagnostics.ProcessStartInfo
    $start.FileName = $adb
    $start.Arguments = "shell -T ""run-as $package sh -c 'umask 077; mkdir -p no_backup && cat > no_backup/locations.tmp && mv no_backup/locations.tmp no_backup/ligh7ning-locations.txt'"""
    $start.UseShellExecute = $false
    $start.RedirectStandardInput = $true
    $process = [System.Diagnostics.Process]::Start($start)
    $file = [System.IO.File]::OpenRead((Resolve-Path -LiteralPath $List).Path)
    try {
        $file.CopyTo($process.StandardInput.BaseStream)
        $process.StandardInput.Close()
        $process.WaitForExit()
        if ($process.ExitCode -ne 0) {
            throw "Install the matching LIGH7NING test APK before loading the private file."
        }
    } finally {
        $file.Dispose()
        $process.Dispose()
    }
    & $adb shell am start -n "$package/com.v2ray.ang.ui.mobile.main.MainActivity" | Out-Null
    Write-Host "Private locations installed. Open Select location in LIGH7NING." -ForegroundColor Green
} catch {
    Write-Error $_.Exception.Message
    exit 1
}
