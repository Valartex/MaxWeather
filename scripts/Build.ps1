param(
    [switch]$Debug,
    [switch]$Check,
    [string]$ArtifactRoot = 'E:\Codex\artifacts\MaxWeather'
)

$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path $PSScriptRoot -Parent
$cacheRoot = 'E:\Codex\build-cache\MaxWeather'
New-Item -ItemType Directory -Force "$cacheRoot\temp", $ArtifactRoot | Out-Null

if (-not $env:JAVA_HOME) { $env:JAVA_HOME = 'D:\Projects\Hop\.tools\jdk17' }
if (-not $env:ANDROID_HOME) { $env:ANDROID_HOME = "$env:LOCALAPPDATA\MaxCallTools\sdk" }
if (-not (Test-Path "$env:JAVA_HOME\bin\java.exe")) { throw 'Укажите JAVA_HOME с JDK 17.' }
if (-not (Test-Path "$env:ANDROID_HOME\platforms\android-35\android.jar")) { throw 'Укажите ANDROID_HOME с Android SDK 35.' }
if (-not $env:GRADLE_USER_HOME) { $env:GRADLE_USER_HOME = "$cacheRoot\gradle" }
if (-not $env:ANDROID_USER_HOME) { $env:ANDROID_USER_HOME = "$cacheRoot\android-user" }
New-Item -ItemType Directory -Force $env:ANDROID_USER_HOME | Out-Null
$env:TEMP = "$cacheRoot\temp"
$env:TMP = $env:TEMP

try {
    if (-not $Debug) {
        $signingRoot = 'E:\Codex\signing\MaxWeather'
        New-Item -ItemType Directory -Force $signingRoot | Out-Null
        $keyPath = "$signingRoot\maxweather.p12"
        $passwordPath = "$signingRoot\password.dpapi"
        if (-not (Test-Path $passwordPath)) {
            if (Test-Path $keyPath) { throw 'Пароль существующего ключа подписи отсутствует. Не создавайте новый ключ поверх него.' }
            $randomBytes = [byte[]]::new(32)
            [Security.Cryptography.RandomNumberGenerator]::Fill($randomBytes)
            $password = [Convert]::ToBase64String($randomBytes) | ConvertTo-SecureString -AsPlainText -Force
            $password | ConvertFrom-SecureString | Set-Content $passwordPath -Encoding ascii
        }
        $secret = (Get-Content $passwordPath -Raw).Trim() | ConvertTo-SecureString
        $env:MAX_WEATHER_STORE_PASSWORD = [Net.NetworkCredential]::new('', $secret).Password
        $env:MAX_WEATHER_KEYSTORE = $keyPath
        if (-not (Test-Path $keyPath)) {
            & "$env:JAVA_HOME\bin\keytool.exe" -genkeypair -keystore $keyPath -storetype PKCS12 `
                -alias maxweather -keyalg RSA -keysize 3072 -validity 10000 `
                -dname 'CN=Max Weather' -storepass:env MAX_WEATHER_STORE_PASSWORD -keypass:env MAX_WEATHER_STORE_PASSWORD
            if ($LASTEXITCODE -ne 0) { throw 'Не удалось создать ключ подписи.' }
        }
    }
    Push-Location $projectRoot
    try {
        $tasks = @($(if ($Debug) { 'assembleDebug' } else { 'assembleRelease' }))
        if ($Check) { $tasks += @('testDebugUnitTest', 'lintRelease') }
        & .\gradlew.bat --project-cache-dir "$cacheRoot\project-cache" @tasks --console plain
        if ($LASTEXITCODE -ne 0) { throw 'Сборка или проверка завершилась ошибкой.' }
        $variant = if ($Debug) { 'debug' } else { 'release' }
        $apkDirectory = Join-Path $(if ($env:MAX_WEATHER_BUILD_DIR) { $env:MAX_WEATHER_BUILD_DIR } else { "$cacheRoot\build" }) "outputs\apk\$variant"
        $metadata = Get-Content (Join-Path $apkDirectory 'output-metadata.json') -Raw | ConvertFrom-Json
        $version = $metadata.elements[0].versionName
        $apk = Join-Path $apkDirectory $metadata.elements[0].outputFile
        $destination = Join-Path $ArtifactRoot $(if ($Debug) { "MaxWeather-$version-debug.apk" } else { "MaxWeather-$version.apk" })
        Copy-Item -LiteralPath $apk -Destination $destination -Force
        Get-Item -LiteralPath $destination | Select-Object FullName, Length
        Get-FileHash -LiteralPath $destination -Algorithm SHA256
    } finally { Pop-Location }
} finally {
    Remove-Item Env:MAX_WEATHER_STORE_PASSWORD, Env:MAX_WEATHER_KEYSTORE -ErrorAction SilentlyContinue
}
