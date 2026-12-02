param(
    [string]$BaseUrl = $(if ($env:BASE_URL) { $env:BASE_URL } else { "http://localhost:8080" }),
    [string]$AdminUser = $(if ($env:BOOTSTRAP_ADMIN_USERNAME) { $env:BOOTSTRAP_ADMIN_USERNAME } else { "admin" }),
    [string]$AdminPass = $(if ($env:BOOTSTRAP_ADMIN_PASSWORD) { $env:BOOTSTRAP_ADMIN_PASSWORD } else { "admin-dev-password" })
)

$ErrorActionPreference = "Stop"

function Invoke-Api {
    param(
        [string]$Method,
        [string]$Path,
        [hashtable]$Headers = @{},
        [object]$Body = $null
    )
    $uri = "$BaseUrl$Path"
    $params = @{
        Method  = $Method
        Uri     = $uri
        Headers = $Headers
    }
    if ($null -ne $Body) {
        $params.ContentType = "application/json"
        $params.Body = ($Body | ConvertTo-Json -Depth 10 -Compress)
    }
    return Invoke-RestMethod @params
}

Write-Host "1) Checking API health at $BaseUrl/actuator/health ..."
$health = Invoke-Api -Method GET -Path "/actuator/health"
if ($health.status -ne "UP") {
    throw "API is not UP: $($health | ConvertTo-Json -Compress)"
}
Write-Host "   OK: API is UP"

Write-Host "2) Logging in as '$AdminUser' ..."
$login = Invoke-Api -Method POST -Path "/api/v1/auth/login" -Body @{
    username = $AdminUser
    password = $AdminPass
}
$authHeaders = @{ Authorization = "Bearer $($login.accessToken)" }
Write-Host "   OK: acquired JWT (expiresInSeconds=$($login.expiresInSeconds))"

$seedItems = @(
    @{ sku = "BLT-M8-001"; name = "Stainless Hex Bolt M8x40";     unit = "pcs";  reorderLevel = 20; opening = 100; outQty = 15; outReason = "Order #SO-1001" },
    @{ sku = "NUT-M8-002"; name = "Hex Lock Nut M8";              unit = "pcs";  reorderLevel = 25; opening = 80;  outQty = 60; outReason = "Order #SO-1002 (triggers low stock)" },
    @{ sku = "WSH-M8-003"; name = "Flat Washer M8 Zinc";          unit = "pcs";  reorderLevel = 30; opening = 50;  outQty = 25; outReason = "Order #SO-1003 (triggers low stock)" },
    @{ sku = "CBL-USB-004"; name = "USB-C Braided Cable 2m";      unit = "pcs";  reorderLevel = 10; opening = 45;  outQty = 5;  outReason = "Order #SO-1004" },
    @{ sku = "BOX-A4-005"; name = "Corrugated Shipping Box A4";   unit = "box";  reorderLevel = 15; opening = 40;  outQty = 28; outReason = "Packing batch #PK-12 (triggers low stock)" },
    @{ sku = "TPE-CLR-006"; name = "Clear Packing Tape 48mm";     unit = "roll"; reorderLevel = 12; opening = 36;  outQty = 6;  outReason = "Packing station restock" },
    @{ sku = "LBL-3X8-007"; name = "A4 Adhesive Label Sheet 3x8"; unit = "pack"; reorderLevel = 5;  opening = 20;  outQty = 2;  outReason = "Warehouse labeling" },
    @{ sku = "GLV-NIT-008"; name = "Nitrile Work Gloves Large";   unit = "pair"; reorderLevel = 10; opening = 30;  outQty = 4;  outReason = "Staff issue" },
    @{ sku = "WRN-13M-009"; name = "Combination Wrench 13mm";     unit = "pcs";  reorderLevel = 3;  opening = 12;  outQty = 0;  outReason = "" },
    @{ sku = "LEG-OLD-010"; name = "Legacy Brass Fitting (EOS)";  unit = "pcs";  reorderLevel = 0;  opening = 5;   outQty = 0;  outReason = "" }
)

Write-Host "3) Creating 10 warehouse items and applying idempotent movements ..."
$itemIds = @{}
foreach ($item in $seedItems) {
    $created = $null
    try {
        $created = Invoke-Api -Method POST -Path "/api/v1/items" -Headers $authHeaders -Body @{
            sku          = $item.sku
            name         = $item.name
            unit         = $item.unit
            reorderLevel = $item.reorderLevel
        }
    } catch {
        # Safe re-run: if SKU already exists (409), look it up
        $search = Invoke-Api -Method GET -Path "/api/v1/items?q=$($item.sku)" -Headers $authHeaders
        $created = $search.items | Where-Object { $_.sku -eq $item.sku } | Select-Object -First 1
        if ($null -eq $created) { throw }
    }
    $id = $created.id
    $itemIds[$item.sku] = $id

    # Opening balance (idempotent)
    if ($item.opening -gt 0) {
        $inHeaders = @{
            Authorization     = $authHeaders.Authorization
            "Idempotency-Key" = "seed-open-$($item.sku.ToLower())"
        }
        Invoke-Api -Method POST -Path "/api/v1/items/$id/movements" -Headers $inHeaders -Body @{
            type      = "IN"
            quantity  = $item.opening
            reason    = "Opening balance"
            reference = "PO-2026-001"
        } | Out-Null
    }

    # Sample OUT movement (idempotent)
    if ($item.outQty -gt 0) {
        $outHeaders = @{
            Authorization     = $authHeaders.Authorization
            "Idempotency-Key" = "seed-out-$($item.sku.ToLower())"
        }
        Invoke-Api -Method POST -Path "/api/v1/items/$id/movements" -Headers $outHeaders -Body @{
            type      = "OUT"
            quantity  = $item.outQty
            reason    = $item.outReason
            reference = "SO-2026-001"
        } | Out-Null
    }
}
Write-Host "   OK: seeded $($itemIds.Count) items with opening balances and sales"

Write-Host "4) Creating sample audit diff (PATCH) and soft-deactivation ..."
$boltId = $itemIds["BLT-M8-001"]
Invoke-Api -Method PATCH -Path "/api/v1/items/$boltId" -Headers $authHeaders -Body @{
    name = "Stainless Hex Bolt M8x40 (Grade A2)"
} | Out-Null

$legacyId = $itemIds["LEG-OLD-010"]
Invoke-Api -Method POST -Path "/api/v1/items/$legacyId/deactivate" -Headers $authHeaders | Out-Null
Write-Host "   OK: updated BLT-M8-001 (audited) and deactivated LEG-OLD-010"

Write-Host "5) Acknowledging one low-stock alert (leaving others OPEN) ..."
$openAlerts = Invoke-Api -Method GET -Path "/api/v1/alerts?status=open" -Headers $authHeaders
if ($openAlerts.items.Count -gt 0) {
    $firstAlertId = $openAlerts.items[0].id
    Invoke-Api -Method POST -Path "/api/v1/alerts/$firstAlertId/acknowledge" -Headers $authHeaders | Out-Null
    Write-Host "   OK: acknowledged alert id=$firstAlertId (remaining open: $($openAlerts.items.Count - 1))"
}

Write-Host "6) Creating a sample OPEN stock opname session with 2 counted lines ..."
$existingSessions = Invoke-Api -Method GET -Path "/api/v1/opname/sessions?limit=10" -Headers $authHeaders
$openSession = $existingSessions.items | Where-Object { $_.status -eq "OPEN" } | Select-Object -First 1
if ($null -eq $openSession) {
    $openSession = Invoke-Api -Method POST -Path "/api/v1/opname/sessions" -Headers $authHeaders -Body @{
        name = "Weekly Spot Check (Seed)"
    }
}
$cableId = $itemIds["CBL-USB-004"]
$tapeId = $itemIds["TPE-CLR-006"]
Invoke-Api -Method PUT -Path "/api/v1/opname/sessions/$($openSession.id)/counts/$cableId" -Headers $authHeaders -Body @{ countedQty = 38 } | Out-Null
Invoke-Api -Method PUT -Path "/api/v1/opname/sessions/$($openSession.id)/counts/$tapeId" -Headers $authHeaders -Body @{ countedQty = 32 } | Out-Null
Write-Host "   OK: opname session id=$($openSession.id) is OPEN with 2 counted lines (ready to preview/complete)"

Write-Host "7) Generating sample label PDF -> target/seed-labels.pdf ..."
$pdfIds = "$boltId,$cableId,$tapeId"
$pdfOut = Join-Path (Get-Location) "target\seed-labels.pdf"
New-Item -ItemType Directory -Force -Path (Split-Path $pdfOut) | Out-Null
Invoke-WebRequest -Uri "$BaseUrl/api/v1/labels/pdf?itemIds=$pdfIds&copies=2&type=CODE128" -Headers $authHeaders -OutFile $pdfOut -UseBasicParsing
Write-Host "   OK: saved $pdfOut ($((Get-Item $pdfOut).Length) bytes)"

Write-Host ""
Write-Host "Seed complete! Open Swagger UI at $BaseUrl/swagger-ui.html"
