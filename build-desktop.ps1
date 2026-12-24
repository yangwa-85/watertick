# 本地构建桌面端产物（不打 zip）
#
#   输出：
#     composeApp\build\compose\binaries\main\exe\WaterTick-<ver>.exe   安装包，双击安装
#     dist\WaterTick-win-x64\                                         便携目录，双击 WaterTick.exe 直接用
#
#   -SkipInstaller  只更新便携目录（改代码后想快速试一下时用，省掉打 exe 的时间）
#
# 说明：工程必须放在纯 ASCII 路径下，否则 jlink / jpackage 的 argfile
# 会按 GBK 解析 UTF-8 内容，中文路径变成乱码导致打包失败。

param(
    [switch]$SkipInstaller
)

$ErrorActionPreference = 'Stop'

$root = $PSScriptRoot
$dist = Join-Path $root 'dist'
$appOut = Join-Path $root 'composeApp\build\compose\binaries\main\app\WaterTick'
$exeOut = Join-Path $root 'composeApp\build\compose\binaries\main\exe'
$portable = Join-Path $dist 'WaterTick-win-x64'

# 工程路径含中文时直接报错，避免又踩 argfile 编码坑
if ($root -match '[^\x00-\x7F]') {
    Write-Host "工程路径含非 ASCII 字符，jpackage 会失败：" -ForegroundColor Red
    Write-Host "  $root" -ForegroundColor Red
    Write-Host "请把工程移到纯英文路径后再构建。" -ForegroundColor Red
    exit 1
}

$env:JAVA_HOME = Join-Path $root '.tools\jdk-17'
$env:ANDROID_HOME = Join-Path $root '.tools\android-sdk'
$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
$env:GRADLE_USER_HOME = Join-Path $root '.tools\gradle-home'

# compose 插件首次打包要从 GitHub 拉 wix311.zip；这里给个兜底代理，
# 直连能通时也不影响（已经缓存到 gradle-home 后就不会再下载了）
$proxy = 'http://10.10.68.2:12345'
$env:GRADLE_OPTS = "-Dhttp.proxyHost=10.10.68.2 -Dhttp.proxyPort=12345 -Dhttps.proxyHost=10.10.68.2 -Dhttps.proxyPort=12345"

if (-not (Test-Path (Join-Path $env:JAVA_HOME 'bin\java.exe'))) {
    Write-Host "找不到 JDK：$env:JAVA_HOME" -ForegroundColor Red
    exit 1
}

Set-Location $root

if ($SkipInstaller) {
    # 只生成运行时镜像，跳过 jpackage 打 exe。
    # 注意不能省掉这一步：app 目录是 jpackage 的中间产物，
    # 不重新生成就 robocopy 的话，同步出去的永远是上一次编译的 jar。
    Write-Host "==> 生成应用镜像（createDistributable，跳过打 exe）" -ForegroundColor Cyan
    & .\gradlew.bat :composeApp:createDistributable --offline --no-configuration-cache --console=plain
    if ($LASTEXITCODE -ne 0) {
        Write-Host "构建失败，exit=$LASTEXITCODE" -ForegroundColor Red
        exit $LASTEXITCODE
    }
} else {
    Write-Host "==> 打包安装包（jpackage，约 1 分钟）" -ForegroundColor Cyan
    # packageDistributionForCurrentOS 只负责打安装包，不会刷新 app 目录；
    # 便携版依赖 app 目录，必须同时执行 createDistributable，否则同步出去的仍是上一次的 exe/jar
    & .\gradlew.bat :composeApp:packageDistributionForCurrentOS :composeApp:createDistributable --offline --no-configuration-cache --console=plain
    if ($LASTEXITCODE -ne 0) {
        Write-Host "打包失败，exit=$LASTEXITCODE" -ForegroundColor Red
        exit $LASTEXITCODE
    }
}

if (-not (Test-Path (Join-Path $appOut 'WaterTick.exe'))) {
    Write-Host "没有找到 app 目录，无法同步便携版：$appOut" -ForegroundColor Red
    exit 1
}

# 便携目录用 robocopy 镜像，避免一次性删几百个文件
#
# 复制前先关掉正在运行的便携版：jar / exe 被占用时 robocopy 会跳过部分文件，
# 留下一个"新代码 + 旧代码"混在一起的目录，比直接失败更难排查。
# 只处理本目录下的进程，安装版（Program Files）不动。
$runningPortable = @(Get-Process WaterTick -ErrorAction SilentlyContinue | ForEach-Object {
    $exePath = $null
    try { $exePath = $_.Path } catch { }
    if ($exePath -and $exePath.StartsWith($portable, [System.StringComparison]::OrdinalIgnoreCase)) { $_ }
})
if ($runningPortable.Count -gt 0) {
    Write-Host ("==> 先关闭正在运行的便携版进程：" + (($runningPortable | ForEach-Object { $_.Id }) -join ', ')) -ForegroundColor Yellow
    $runningPortable | ForEach-Object { Stop-Process -Id $_.Id -Force -ErrorAction SilentlyContinue }
    Start-Sleep -Milliseconds 800
}

Write-Host "==> 同步便携目录 dist\WaterTick-win-x64（免解压）" -ForegroundColor Cyan
New-Item -ItemType Directory -Force -Path $portable | Out-Null
robocopy $appOut $portable /MIR /NFL /NDL /NJH /NJS /R:1 /W:1 | Out-Null
if ($LASTEXITCODE -ge 8) {
    Write-Host "robocopy 失败，exit=$LASTEXITCODE（多半是有文件被占用，请先退出 WaterTick 再试）" -ForegroundColor Red
    exit $LASTEXITCODE
}

$sizeMB = [math]::Round(((Get-ChildItem $portable -Recurse -File | Measure-Object Length -Sum).Sum / 1MB), 0)

Write-Host ""
Write-Host "==> 完成" -ForegroundColor Green
if (-not $SkipInstaller) {
    Get-ChildItem $exeOut -Filter *.exe -ErrorAction SilentlyContinue | ForEach-Object {
        Write-Host ("  安装包   " + $_.FullName + "   " + [math]::Round($_.Length / 1MB) + "MB")
    }
}
Write-Host ("  便携目录 " + $portable + "   " + $sizeMB + "MB  （双击 WaterTick.exe 即可运行）")
Write-Host ""
Write-Host "注：便携目录与安装版共用同一份数据（~\.heshui\heshui.db），可任选其一使用。" -ForegroundColor DarkGray
