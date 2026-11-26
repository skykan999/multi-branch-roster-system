param(
    [string]$Container = "002-mysql-1",
    [string]$BackupDir = (Join-Path $PSScriptRoot "..\backups"),
    [int]$KeepLatest = 14
)

# Example: schedule daily 03:00 automatic backup in Windows Task Scheduler (PowerShell):
# schtasks /Create /TN "Roster002DailyBackup" /SC DAILY /ST 03:00 /TR "powershell -ExecutionPolicy Bypass -File \"C:\Users\sky_k\Downloads\資料測試\0.0.2\scripts\backup-db.ps1\""

$ErrorActionPreference = "Stop"
New-Item -ItemType Directory -Force -Path $BackupDir | Out-Null

$stamp = Get-Date -Format "yyyyMMdd-HHmmss"
$fileName = "roster-$stamp.sql"
$targetPath = Join-Path $BackupDir $fileName
$containerTmp = "/tmp/$fileName"

docker exec $Container sh -c "mysqldump --default-character-set=utf8mb4 --single-transaction --routines --triggers -uroot -p`"`$MYSQL_ROOT_PASSWORD`" roster > $containerTmp"
if ($LASTEXITCODE -ne 0) {
    throw "mysqldump failed in container $Container"
}

docker cp "${Container}:${containerTmp}" $targetPath
docker exec $Container rm -f $containerTmp

$sizeKb = [math]::Round((Get-Item $targetPath).Length / 1KB, 1)
Write-Host "Backup created: $targetPath ($sizeKb KB)"

if ($KeepLatest -gt 0) {
    $old = Get-ChildItem -Path $BackupDir -Filter "roster-*.sql" |
        Sort-Object LastWriteTime -Descending |
        Select-Object -Skip $KeepLatest
    foreach ($file in $old) {
        Remove-Item $file.FullName -Force
        Write-Host "Pruned old backup: $($file.Name)"
    }
}
