param(
    [string]$BaseUrl = "http://localhost:8080",
    [datetime]$StartDate = [datetime]"2026-11-01",
    [int]$DayCount = 15,
    [int]$Seed = 0
)

$ErrorActionPreference = "Stop"
$random = if ($Seed -eq 0) { [System.Random]::new() } else { [System.Random]::new($Seed) }

function Select-One($Items, [System.Random]$Generator) {
    return $Items[$Generator.Next(0, $Items.Count)]
}

function New-EarlySlot([datetime]$Date, [System.Random]$Generator) {
    if ($Date.DayOfWeek -in @([DayOfWeek]::Saturday, [DayOfWeek]::Sunday)) {
        $choices = @(
            @{ start = "11:00"; end = "15:00" },
            @{ start = "11:00"; end = "15:00" },
            @{ start = "11:30"; end = "15:00" },
            @{ start = "12:00"; end = "16:00" },
            @{ start = "11:00"; end = "16:00" }
        )
    } else {
        $choices = @(
            @{ start = "11:00"; end = "15:00" },
            @{ start = "11:00"; end = "15:00" },
            @{ start = "11:30"; end = "15:00" }
        )
    }
    return Select-One $choices $Generator
}

function New-EveningSlot([datetime]$Date, [System.Random]$Generator) {
    if ($Date.DayOfWeek -in @([DayOfWeek]::Saturday, [DayOfWeek]::Sunday)) {
        $choices = @(
            @{ start = "16:00"; end = "21:00" },
            @{ start = "17:00"; end = "21:00" },
            @{ start = "17:30"; end = "22:00" },
            @{ start = "18:00"; end = "22:00" },
            @{ start = "18:00"; end = "00:00" },
            @{ start = "20:00"; end = "00:00" },
            @{ start = "21:00"; end = "00:00" }
        )
    } else {
        $choices = @(
            @{ start = "17:00"; end = "21:00" },
            @{ start = "17:30"; end = "21:00" },
            @{ start = "18:00"; end = "22:00" },
            @{ start = "18:00"; end = "00:00" },
            @{ start = "20:00"; end = "00:00" },
            @{ start = "21:00"; end = "00:00" }
        )
    }
    return Select-One $choices $Generator
}

$employees = @()
1..10 | ForEach-Object {
    $mode = if ($_ -le 2) { "evening-only" } elseif ($_ -le 4) { "early-only" } else { "mixed" }
    $employees += @{ name = "示範內場{0:D2}" -f $_; role = "內場"; mode = $mode }
}
1..10 | ForEach-Object {
    $mode = if ($_ -le 2) { "evening-only" } elseif ($_ -le 4) { "early-only" } else { "mixed" }
    $employees += @{ name = "示範外場{0:D2}" -f $_; role = "外場"; mode = $mode }
}

foreach ($employee in $employees) {
    $restDays = [System.Collections.Generic.HashSet[int]]::new()
    $restCount = 2 + $random.Next(0, 2)
    while ($restDays.Count -lt $restCount) {
        [void]$restDays.Add($random.Next(0, $DayCount))
    }

    $days = @()
    for ($offset = 0; $offset -lt $DayCount; $offset++) {
        $date = $StartDate.Date.AddDays($offset)
        if ($restDays.Contains($offset)) {
            $days += @{
                date = $date.ToString("yyyy-MM-dd")
                jobRole = $employee.role
                status = "UNAVAILABLE"
                earlyUnavailable = $false
                eveningUnavailable = $false
                slots = @()
            }
            continue
        }

        $slots = @()
        $earlyUnavailable = $employee.mode -eq "evening-only"
        $eveningUnavailable = $employee.mode -eq "early-only"
        $hasEarly = if ($earlyUnavailable) { $false } elseif ($eveningUnavailable) { $true } else { $random.Next(100) -lt 78 }
        $hasEvening = if ($eveningUnavailable) { $false } elseif ($earlyUnavailable) { $true } else { $random.Next(100) -lt 88 }
        if (-not $hasEarly -and -not $hasEvening) {
            if ($random.Next(2) -eq 0) { $hasEarly = $true } else { $hasEvening = $true }
        }
        if ($hasEarly) { $slots += New-EarlySlot $date $random }
        if ($hasEvening) { $slots += New-EveningSlot $date $random }

        $days += @{
            date = $date.ToString("yyyy-MM-dd")
            jobRole = $employee.role
            status = "AVAILABLE"
            earlyUnavailable = $earlyUnavailable
            eveningUnavailable = $eveningUnavailable
            slots = $slots
        }
    }

    $payload = @{ employeeName = $employee.name; days = $days } | ConvertTo-Json -Depth 8 -Compress
    try {
        $response = Invoke-RestMethod -Method Post -Uri "$BaseUrl/api/availability" `
            -ContentType "application/json; charset=utf-8" -Body ([System.Text.Encoding]::UTF8.GetBytes($payload))
    } catch {
        $httpResponse = $_.Exception.Response
        if ($null -ne $httpResponse) {
            if ($httpResponse -is [System.Net.Http.HttpResponseMessage]) {
                $responseBody = $_.ErrorDetails.Message
                $statusCode = [int]$httpResponse.StatusCode
            } else {
                $reader = [System.IO.StreamReader]::new($httpResponse.GetResponseStream())
                $responseBody = $reader.ReadToEnd()
                $reader.Dispose()
                $statusCode = [int]$httpResponse.StatusCode
            }
            throw ("API rejected {0} (HTTP {1}): {2}" -f $employee.name, $statusCode, $responseBody)
        }
        throw
    }
    Write-Host ("Saved {0}: {1} days" -f $employee.name, $response.savedDays)
}

Write-Host ("Generated {0} demo employees for {1:yyyy-MM-dd} through {2:yyyy-MM-dd}." -f `
    $employees.Count, $StartDate.Date, $StartDate.Date.AddDays($DayCount - 1))
