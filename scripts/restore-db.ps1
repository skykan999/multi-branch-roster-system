param(
    [Parameter(Mandatory = $true)]
    [string]$SqlFile,
    [string]$Container = "002-mysql-1"
)

$ErrorActionPreference = "Stop"
if (-not (Test-Path $SqlFile)) {
    throw "Backup file not found: $SqlFile"
}

$resolved = (Resolve-Path $SqlFile).Path
$containerTmp = "/tmp/roster-restore.sql"

docker cp $resolved "${Container}:${containerTmp}"
docker exec $Container sh -c "mysql --default-character-set=utf8mb4 -uroot -p`"`$MYSQL_ROOT_PASSWORD`" roster < $containerTmp && rm -f $containerTmp"
if ($LASTEXITCODE -ne 0) {
    throw "Restore failed in container $Container"
}

Write-Host "Successfully restored $resolved into $Container (database: roster)."
