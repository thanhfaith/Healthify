$ErrorActionPreference = 'Stop'
$adb = (Get-Command adb.exe -ErrorAction SilentlyContinue).Source
if (!$adb) {
    $sdkFolders = @($env:ANDROID_HOME, $env:ANDROID_SDK_ROOT, (Join-Path $env:LOCALAPPDATA 'Android/Sdk'))
    foreach ($sdk in $sdkFolders) {
        if ($sdk) {
            $candidate = Join-Path $sdk 'platform-tools/adb.exe'
            if (Test-Path -LiteralPath $candidate) {
                $adb = $candidate
                break
            }
        }
    }
}
if (!$adb) {
    throw 'Android ADB was not found. Set ANDROID_HOME to your Android SDK directory.'
}
$devices = @(& $adb devices | ForEach-Object {
    if ($_ -match '^(emulator-\d+)\s+device\s*$') { $Matches[1] }
})
if ($LASTEXITCODE -ne 0 -or $devices.Count -ne 1) {
    throw 'Start one Android Emulator in Android Studio and try again.'
}

$projectRoot = Split-Path -Parent $PSScriptRoot
$device = $devices[0]
$forwardedPorts = @()
Push-Location -LiteralPath $projectRoot
try {
    $secretFile = Join-Path $projectRoot 'functions/.secret.local'
    if (!(Test-Path -LiteralPath $secretFile)) {
        $secret = Read-Host 'Gemini API key (hidden)' -AsSecureString
        try {
            if ($secret.Length -eq 0) {
                throw 'A Gemini API key is required to start local AI.'
            }
            $value = [System.Net.NetworkCredential]::new('', $secret).Password
            [IO.File]::WriteAllText($secretFile, "GEMINI_API_KEY=$value`n")
        } finally {
            $secret.Dispose()
            Remove-Variable -Name value -ErrorAction SilentlyContinue
        }
    }

    if (!(Test-Path -LiteralPath 'functions/node_modules/firebase-functions/package.json')) {
        & npm.cmd --prefix functions ci
        if ($LASTEXITCODE -ne 0) {
            exit $LASTEXITCODE
        }
    }

    foreach ($port in 9099, 5001) {
        & $adb -s $device reverse "tcp:$port" "tcp:$port"
        if ($LASTEXITCODE -ne 0) {
            exit $LASTEXITCODE
        }
        $forwardedPorts += $port
    }

    $dataPath = '.firebase/local-ai'
    $firebaseArgs = @('--yes', 'firebase-tools', 'emulators:start', '--only', 'auth,functions',
        '--project', 'demo-healthify', "--export-on-exit=$dataPath")
    if (Test-Path -LiteralPath "$dataPath/firebase-export-metadata.json") {
        $firebaseArgs += "--import=$dataPath"
    }
    & npx.cmd @firebaseArgs
    exit $LASTEXITCODE
} finally {
    foreach ($port in $forwardedPorts) {
        & $adb -s $device reverse --remove "tcp:$port"
    }
    Pop-Location
}
