param(
    [ValidateSet("Lifepro","Jido","Both")]
    [string]$Project = "Both",
    [ValidateSet("release","debug")]
    [string]$BuildType = "release"
)
$ErrorActionPreference = "Stop"
$LifeproRoot = "D:\Projects\8. Lifepro SmartVOICE"
$JidoRoot = "D:\Projects\JIDO Drive"
function Get-VersionName([string]$gradlePath) {
    $t = Get-Content $gradlePath -Raw
    if ($t -match 'versionName\s*=\s*"([^"]+)"') { return $Matches[1] }
    throw "Khong tim thay versionName trong $gradlePath"
}
function Archive-One([string]$root, [string]$prefix, [string]$archiveDir) {
    $gradle = Join-Path $root "app\build.gradle.kts"
    $ver = Get-VersionName $gradle
    $fileName = "${prefix}_v${ver}_${BuildType}.apk"
    $src = Join-Path $root "app\build\outputs\apk\$BuildType\app-${BuildType}.apk"
    if (-not (Test-Path $src)) { Write-Warning "Khong thay $src - chua build $BuildType ?"; return }
    New-Item -ItemType Directory -Force -Path $archiveDir | Out-Null
    $dst = Join-Path $archiveDir $fileName
    Copy-Item $src $dst -Force
    $sizeMB = [math]::Round((Get-Item $dst).Length / 1MB, 2)
    Write-Host ("  -> $dst ($sizeMB MB)  version=$ver") -ForegroundColor Green
}
if ($Project -in @("Lifepro","Both")) {
    Write-Host "[Lifepro SmartVOICE]" -ForegroundColor Yellow
    Archive-One $LifeproRoot "SmartVOICE" (Join-Path $LifeproRoot "App_Build")
}
if ($Project -in @("Jido","Both")) {
    Write-Host "[JIDO Drive]" -ForegroundColor Yellow
    Archive-One $JidoRoot "JIDO_Drive" (Join-Path $JidoRoot "App_Build")
}
Write-Host "Xong." -ForegroundColor Cyan
