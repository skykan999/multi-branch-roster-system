param(
    [string]$BaseUrl = "http://localhost:8080"
)

$ErrorActionPreference = "Stop"

# Readable entries transcribed from the 2026-11-01 through 2026-11-15
# handwritten outer-floor draft. Unclear cells are intentionally omitted.
$entries = @(
    @{ name = "黃巧涵"; date = "2026-11-01"; early = "11-15"; evening = "17-21" },
    @{ name = "黃巧涵"; date = "2026-11-02"; early = ""; evening = "17-21" },
    @{ name = "黃巧涵"; date = "2026-11-03"; early = ""; evening = "休" },
    @{ name = "黃巧涵"; date = "2026-11-04"; early = ""; evening = "17-21" },
    @{ name = "黃巧涵"; date = "2026-11-05"; early = ""; evening = "17-21" },

    @{ name = "楊少涵"; date = "2026-11-01"; early = ""; evening = "休" },
    @{ name = "楊少涵"; date = "2026-11-02"; early = ""; evening = "休" },
    @{ name = "楊少涵"; date = "2026-11-03"; early = "11-15"; evening = "17-21" },
    @{ name = "楊少涵"; date = "2026-11-04"; early = ""; evening = "休" },
    @{ name = "楊少涵"; date = "2026-11-05"; early = ""; evening = "休" },
    @{ name = "楊少涵"; date = "2026-11-06"; early = ""; evening = "17.5-21" },
    @{ name = "楊少涵"; date = "2026-11-07"; early = "11-15"; evening = "16-21" },

    @{ name = "鄧總監"; date = "2026-11-01"; early = "休"; evening = "" },
    @{ name = "鄧總監"; date = "2026-11-02"; early = "11-15"; evening = "" },

    @{ name = "林偉翔"; date = "2026-11-01"; early = "休"; evening = "休" },
    @{ name = "陳延宇"; date = "2026-11-01"; early = "11-15"; evening = "" },
    @{ name = "陳延宇"; date = "2026-11-03"; early = "休"; evening = "" },
    @{ name = "陳延宇"; date = "2026-11-04"; early = "休"; evening = "" },
    @{ name = "張宜均"; date = "2026-11-01"; early = "休"; evening = "休" },
    @{ name = "游可音"; date = "2026-11-01"; early = "休"; evening = "休" },
    @{ name = "林家妤"; date = "2026-11-01"; early = "休"; evening = "休" },

    @{ name = "游雅汝"; date = "2026-11-01"; early = ""; evening = "休" },
    @{ name = "游雅汝"; date = "2026-11-02"; early = ""; evening = "18-22" },
    @{ name = "游雅汝"; date = "2026-11-03"; early = "11-15"; evening = "休" },
    @{ name = "游雅汝"; date = "2026-11-04"; early = "11-15"; evening = "" },
    @{ name = "游雅汝"; date = "2026-11-05"; early = "11-15"; evening = "休" },
    @{ name = "游雅汝"; date = "2026-11-06"; early = "11-15"; evening = "18-21" },
    @{ name = "游雅汝"; date = "2026-11-07"; early = "11-15"; evening = "" },

    @{ name = "林文凱"; date = "2026-11-01"; early = "11-15"; evening = "17-22" },
    @{ name = "林文凱"; date = "2026-11-04"; early = "11-15"; evening = "" },
    @{ name = "林文凱"; date = "2026-11-05"; early = "休"; evening = "18-22" },
    @{ name = "林文凱"; date = "2026-11-06"; early = "11-15"; evening = "18-22" },
    @{ name = "林文凱"; date = "2026-11-07"; early = "11-15"; evening = "17-21" },

    @{ name = "張侑禎"; date = "2026-11-01"; early = ""; evening = "18-00" },
    @{ name = "張侑禎"; date = "2026-11-02"; early = ""; evening = "休" },
    @{ name = "張侑禎"; date = "2026-11-03"; early = ""; evening = "21-00" },
    @{ name = "張侑禎"; date = "2026-11-04"; early = ""; evening = "21-00" },
    @{ name = "張侑禎"; date = "2026-11-05"; early = ""; evening = "21-00" },
    @{ name = "張侑禎"; date = "2026-11-06"; early = ""; evening = "21-00" },
    @{ name = "張侑禎"; date = "2026-11-07"; early = ""; evening = "休" }
)

function ConvertTo-LocalTime([string]$Value) {
    if ($Value -match '^(\d{1,2})\.5$') {
        return "{0:D2}:30" -f [int]$Matches[1]
    }
    return "{0:D2}:00" -f [int]$Value
}

function ConvertTo-Slot([string]$Value) {
    $parts = $Value.Split('-', 2)
    return @{
        start = ConvertTo-LocalTime $parts[0]
        end = ConvertTo-LocalTime $parts[1]
    }
}

# The current test database contains only the old generated sample for this range.
# The foreign key removes each day's slots with its parent row.
$deleteSql = "DELETE FROM availability_day WHERE work_date BETWEEN '2026-11-01' AND '2026-11-15';"
$deleteSql | docker compose exec -T mysql sh -c 'mysql --default-character-set=utf8mb4 -uroot -p"$MYSQL_ROOT_PASSWORD" "$MYSQL_DATABASE"'
if ($LASTEXITCODE -ne 0) {
    throw "Could not remove the old 11/1–11/15 sample rows from MySQL."
}

foreach ($employeeGroup in ($entries | Group-Object { $_['name'] })) {
    $employeeName = [string]$employeeGroup.Group[0]['name']
    $days = @()
    foreach ($entry in ($employeeGroup.Group | Sort-Object { $_['date'] })) {
        $slots = @()
        $earlyUnavailable = $entry.early -eq "休"
        $eveningUnavailable = $entry.evening -eq "休"
        foreach ($shift in @($entry.early, $entry.evening)) {
            if ($shift -and $shift -ne "休") {
                $slots += ConvertTo-Slot $shift
            }
        }

        $status = if ($earlyUnavailable -and $eveningUnavailable) { "UNAVAILABLE" } else { "AVAILABLE" }
        $days += @{
            date = $entry.date
            jobRole = "外場"
            status = $status
            earlyUnavailable = $earlyUnavailable
            eveningUnavailable = $eveningUnavailable
            slots = $slots
        }
    }

    $payload = @{ employeeName = $employeeName; days = $days } | ConvertTo-Json -Depth 8 -Compress
    Invoke-RestMethod -Method Post -Uri "$BaseUrl/api/availability" `
        -ContentType "application/json; charset=utf-8" -Body ([System.Text.Encoding]::UTF8.GetBytes($payload)) | Out-Null
    Write-Host ("Imported readable draft entries for {0}: {1} dates" -f $employeeName, $days.Count)
}

Write-Host "Replaced the generated 11/1–11/15 sample with the readable outer-floor draft entries. Unclear cells remain blank."
