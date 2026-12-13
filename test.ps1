$ErrorActionPreference = 'Stop'
$projectDir = (Resolve-Path -LiteralPath $PSScriptRoot).Path
Push-Location $projectDir
try {
    foreach ($test in Get-ChildItem -LiteralPath 'tests' -Filter '*.cjs') {
        & node $test.FullName
        if ($LASTEXITCODE -ne 0) { throw "JavaScript test failed: $($test.Name)" }
    }
    $testDir = Join-Path $projectDir 'qa-output\unit'
    New-Item -ItemType Directory -Path $testDir -Force | Out-Null
    $sourceDir = Join-Path $projectDir 'src\ru\local\lentacashback'
    $sources = @('CashbackPeriod', 'ProductMatcher', 'CatalogProduct', 'CatalogMerchandise', 'MagnitProductCategories', 'PurchaseTotals', 'PyaterochkaHistoryWindow', 'SelectionResult', 'CategoryOptimizer', 'CashbackRules', 'AnalysisWindow', 'ReceiptRewardModel', 'CappedCategoryOptimizer') | ForEach-Object { Join-Path $sourceDir "${_}.java" }
    $testFiles = @(Get-ChildItem -LiteralPath 'tests\ru\local\lentacashback' -Filter '*Test.java' | ForEach-Object FullName)
    & javac -encoding UTF-8 --release 8 -d $testDir $sources $testFiles
    if ($LASTEXITCODE -ne 0) { throw 'Java test compilation failed' }
    foreach ($test in $testFiles) {
        & java -cp $testDir "ru.local.lentacashback.$([System.IO.Path]::GetFileNameWithoutExtension($test))"
        if ($LASTEXITCODE -ne 0) { throw "Java test failed: $test" }
    }
} finally { Pop-Location }
