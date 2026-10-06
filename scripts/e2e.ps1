# One command E2E run. Starts the emulator if needed, pushes the corpus, runs the tests, pulls artifacts.
# Usage: scripts/e2e.ps1 [-Api 36|31] [-Class dev.lalogo.psstext.ShareE2ETest]
param([int]$Api = 36, [string]$Class = '')
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
$sdk = 'C:\Android\sdk'
$adb = "$sdk\platform-tools\adb.exe"
$avd = "psstext_api$Api"
if (-not $env:JAVA_HOME) { $env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr' }
$env:ANDROID_HOME = $sdk

# Only an emulator that runs this AVD. Never a physical phone, never an emulator of another project.
function Get-Emulator {
    foreach ($line in (& $adb devices | Select-String '^(emulator-\d+)\s+device$')) {
        $s = $line.Matches[0].Groups[1].Value
        if ((& $adb -s $s emu avd name | Select-Object -First 1).Trim() -eq $avd) { return $s }
    }
}

$serial = Get-Emulator
if (-not $serial) {
    # Cold boot with the software GPU: the host Vulkan path stops the boot on this machine.
    Start-Process "$sdk\emulator\emulator.exe" -ArgumentList '-avd', $avd, '-no-snapshot-save', '-no-boot-anim', '-no-window', '-no-audio', '-gpu', 'swiftshader_indirect' -WindowStyle Hidden
    $end = (Get-Date).AddMinutes(10)
    while (-not $serial -and (Get-Date) -lt $end) { Start-Sleep 3; $serial = Get-Emulator }
    if (-not $serial) { throw 'Emulator did not appear.' }
}
& $adb -s $serial wait-for-device
$end = (Get-Date).AddMinutes(10)
while ((& $adb -s $serial shell getprop sys.boot_completed).Trim() -ne '1') {
    if ((Get-Date) -gt $end) { throw 'Boot timeout.' }
    Start-Sleep 3
}
& $adb -s $serial shell input keyevent 82
& $adb -s $serial shell settings put global window_animation_scale 0
& $adb -s $serial shell settings put global transition_animation_scale 0
& $adb -s $serial shell settings put global animator_duration_scale 0
& $adb -s $serial shell settings put system screen_off_timeout 1800000

& $adb -s $serial shell rm -rf /data/local/tmp/psstext-e2e
$env:ANDROID_SERIAL = $serial
$gradleArgs = @('connectedDebugAndroidTest', '--console=plain')
if ($Class) { $gradleArgs += "-Pandroid.testInstrumentationRunnerArguments.class=$Class" }
$ErrorActionPreference = 'Continue'
Push-Location $root
try { & "$root\gradlew.bat" @gradleArgs; $code = $LASTEXITCODE } finally { Pop-Location }

$out = Join-Path $root ("e2e-artifacts\" + (Get-Date -Format 'yyyyMMdd-HHmmss') + "-api$Api")
New-Item -ItemType Directory -Force $out | Out-Null
& $adb -s $serial pull /data/local/tmp/psstext-e2e/. $out | Out-Null
Copy-Item -Recurse -Force "$root\app\build\reports\androidTests\connected" "$out\gradle-report" -ErrorAction SilentlyContinue
Write-Host "Artifacts: $out"
exit $code
