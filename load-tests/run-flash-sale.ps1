
param(
    [ValidateRange(1, 10000)]
    [int]$Customers = 100,

    [ValidateRange(0, 100000)]
    [int]$Stock = 3,

    [ValidateRange(0, 60000)]
    [int]$StaggerMs = 0
)

$ErrorActionPreference = "Stop"

$baseUrl = "http://localhost:8080"

$scriptPath = Join-Path $PSScriptRoot "flash-sale.js"

$runId = [Guid]::NewGuid().ToString("N")

Write-Host ""
Write-Host "===== PREPARING FLASH SALE ====="

# ========================================
# CREATE A NEW BENCHMARK PRODUCT
# ========================================

$productBody = @{

    name = "K6-FlashSale-$Customers-$runId"

    price = 799.99

    stockQuantity = $Stock

} | ConvertTo-Json

$product = Invoke-RestMethod `
    -Uri "$baseUrl/api/products" `
    -Method Post `
    -ContentType "application/json" `
    -Body $productBody

$productId = [int]$product.id

if ($productId -le 0) {
    throw "Failed to create benchmark product"
}

$expectedSuccess = [Math]::Min(
    $Customers,
    $Stock
)

$expectedRemaining = $Stock - $expectedSuccess

Write-Host "Product ID: $productId"
Write-Host "Customers: $Customers"
Write-Host "Initial stock: $Stock"

Write-Host "Stagger: $StaggerMs ms"

# ========================================
# RUN K6 AND CAPTURE DIAGNOSTIC LOGS
# ========================================

$logDirectory = Join-Path $PSScriptRoot "../logs"

New-Item `
    -ItemType Directory `
    -Force `
    -Path $logDirectory | Out-Null

$k6LogFile = "logs/k6-$Customers-$runId.log"

$previousErrorActionPreference = $ErrorActionPreference

try {

    $ErrorActionPreference = "Continue"

    & k6 run `
        --log-output "file=$k6LogFile" `
        -e "BASE_URL=$baseUrl" `
        -e "PRODUCT_ID=$productId" `
        -e "CUSTOMERS=$Customers" `
        -e "INITIAL_STOCK=$Stock" `
        -e "STAGGER_MS=$StaggerMs" `
        $scriptPath

    $k6ExitCode = $LASTEXITCODE

} finally {

    $ErrorActionPreference = $previousErrorActionPreference
}

Write-Host "k6 exit code: $k6ExitCode"
Write-Host "k6 log file: $k6LogFile"


# ========================================
# VERIFY DATABASE CONSISTENCY
# ========================================

$sql = @"
SELECT
    p.stock_quantity,
    COUNT(DISTINCT oi.order_id),
    COALESCE(SUM(oi.quantity), 0)
FROM products p
LEFT JOIN order_items oi
    ON p.id = oi.product_id
WHERE p.id = $productId
GROUP BY p.id, p.stock_quantity;
"@

$databaseResult = docker compose exec -T postgres `
    psql -X `
    -U shopapi_user `
    -d shopapi `
    -A -t `
    -F "|" `
    -v ON_ERROR_STOP=1 `
    -c $sql

if ($LASTEXITCODE -ne 0) {
    throw "PostgreSQL verification failed"
}

$databaseResult = ($databaseResult | Out-String).Trim()

$columns = $databaseResult.Split("|")

if ($columns.Count -ne 3) {
    throw "Unexpected PostgreSQL result"
}

$remaining = [long]$columns[0]

$persistedOrders = [long]$columns[1]

$soldQuantity = [long]$columns[2]

$oversold = [Math]::Max(
    0,
    $soldQuantity - $Stock
)

$accountedInventory = $remaining + $soldQuantity

Write-Host ""
Write-Host "===== DATABASE VERIFICATION ====="

Write-Host "Product ID: $productId"
Write-Host "Initial stock: $Stock"
Write-Host "Remaining stock: $remaining"
Write-Host "Persisted orders: $persistedOrders"
Write-Host "Sold quantity: $soldQuantity"
Write-Host "Oversold units: $oversold"
Write-Host "Accounted inventory: $accountedInventory"

$databasePassed = (

    $remaining -eq $expectedRemaining -and

    $persistedOrders -eq $expectedSuccess -and

    $soldQuantity -eq $expectedSuccess -and

    $oversold -eq 0 -and

    $accountedInventory -eq $Stock
)

if ($k6ExitCode -ne 0 -or -not $databasePassed) {

    throw "Flash Sale benchmark failed"
}

Write-Host ""
Write-Host "FLASH SALE BENCHMARK PASSED" `
    -ForegroundColor Green
