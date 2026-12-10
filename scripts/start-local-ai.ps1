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
$forwarded = $false
Push-Location -LiteralPath $projectRoot
try {
    $firebaseConfig = Get-Content -LiteralPath 'app/google-services.json' -Raw | ConvertFrom-Json
    $firebaseProject = $firebaseConfig.project_info.project_id
    $androidApp = $firebaseConfig.client | Where-Object {
        $_.client_info.android_client_info.package_name -eq 'com.thanhfaith.healthify'
    }
    if (!$firebaseProject -or !$androidApp) {
        throw 'Use the Firebase configuration for com.thanhfaith.healthify in app/google-services.json.'
    }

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

    & $adb -s $device reverse 'tcp:5001' 'tcp:5001'
    if ($LASTEXITCODE -ne 0) {
        exit $LASTEXITCODE
    }
    $forwarded = $true

    & npx.cmd --yes firebase-tools emulators:start --only functions --project $firebaseProject
    exit $LASTEXITCODE
} finally {
    if ($forwarded) {
        & $adb -s $device reverse --remove 'tcp:5001'
    }
    Pop-Location
}
