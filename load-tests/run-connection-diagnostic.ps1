
param(
    [int]$Customers = 500,
    [int]$Repeats = 3
)

$ErrorActionPreference = "Stop"

$scriptPath = Join-Path `
    $PSScriptRoot "connection-diagnostic.js"

$logDirectory = Join-Path `
    $PSScriptRoot "../logs"

New-Item `
    -ItemType Directory `
    -Force `
    -Path $logDirectory | Out-Null

$results = @()

$experiments = @(
    @{
        Name = "static"
        Endpoint = "/diagnostic.txt"
    },
    @{
        Name = "product"
        Endpoint = "/api/products/3"
    }
)

foreach ($run in 1..$Repeats) {

    foreach ($experiment in $experiments) {

        $name = $experiment.Name
        $endpoint = $experiment.Endpoint

        $timestamp = Get-Date `
            -Format "yyyyMMdd-HHmmss-fff"

        $logFile = Join-Path $logDirectory `
            "$name-$Customers-run$run-$timestamp.log"

        Write-Host ""
        Write-Host "===== EXPERIMENT ====="
        Write-Host "Endpoint: $endpoint"
        Write-Host "Customers: $Customers"
        Write-Host "Run: $run"

        $previousPreference = $ErrorActionPreference

        try {

            $ErrorActionPreference = "Continue"

            & k6 run `
                --log-output "file=$logFile" `
                -e "CUSTOMERS=$Customers" `
                -e "ENDPOINT=$endpoint" `
                $scriptPath 2>&1 |
                Tee-Object -FilePath "$logFile.summary.txt"

            $exitCode = $LASTEXITCODE

        } finally {

            $ErrorActionPreference = $previousPreference
        }

        $passed = $exitCode -eq 0

        $results += [PSCustomObject]@{
            Experiment = $name
            Endpoint = $endpoint
            Customers = $Customers
            Run = $run
            ExitCode = $exitCode
            Passed = $passed
            LogFile = $logFile
        }

        Start-Sleep -Seconds 3
    }
}

Write-Host ""
Write-Host "===== FINAL RESULTS ====="

$results |
    Format-Table Experiment, Customers, Run, ExitCode, Passed

$csvPath = Join-Path $logDirectory `
    "connection-diagnostic-results.csv"

$results | Export-Csv `
    -Path $csvPath `
    -NoTypeInformation

$failed = @(
    $results | Where-Object {
        -not $_.Passed
    }
).Count

Write-Host "Total experiments: $($results.Count)"
Write-Host "Failed experiments: $failed"
Write-Host "Results saved to: $csvPath"

if ($failed -gt 0) {
    throw "Some diagnostic experiments failed"
}

Write-Host "ALL DIAGNOSTIC EXPERIMENTS PASSED" `
    -ForegroundColor Green
