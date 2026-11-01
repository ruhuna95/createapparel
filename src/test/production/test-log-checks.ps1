$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'log-checks.ps1')
$projectDirectory = Split-Path -Parent (Split-Path -Parent (Split-Path -Parent $PSScriptRoot))
$testDirectory = Join-Path $projectDirectory ('build/production-tests/log-checks/' + [Guid]::NewGuid().ToString('N'))
[IO.Directory]::CreateDirectory($testDirectory) | Out-Null
$utf8 = New-Object System.Text.UTF8Encoding($false)
$cases = @(
    @{ text = '[main/INFO] [mixin/]: Compatibility level set to JAVA_21'; fail = $false },
    @{ text = '[main/WARN] [mixin/]: Error loading class: org/jetbrains/annotations/ApiStatus$ScheduledForRemoval'; fail = $false },
    @{ text = '[main/WARN] [mixin/]: Reference map ponder.refmap.json could not be read'; fail = $false },
    @{ text = '[main/ERROR] [mixin/]: Failed applying example'; fail = $true },
    @{ text = '[main/FATAL] [mixin/]: Failed applying example'; fail = $true },
    @{ text = 'Mixin apply for example failed'; fail = $true },
    @{ text = 'org.spongepowered.asm.mixin.throwables.InvalidMixinException: missing field'; fail = $true },
    @{ text = 'org.spongepowered.asm.mixin.injection.throwables.InjectionError: failure'; fail = $true },
    @{ text = '@Shadow field player was not located in target class'; fail = $true },
    @{ text = 'PRODUCTION_PROBE_FAILED'; fail = $true }
)
foreach ($case in $cases) {
    [IO.File]::WriteAllText((Join-Path $testDirectory 'latest.log'), $case.text, $utf8)
    $failed = $false
    try { Assert-ProductionLogs $testDirectory } catch { $failed = $true }
    if ($failed -ne $case.fail) { throw "Unexpected log classification: $($case.text)" }
}
Write-Host "Production log checks passed: $($cases.Count) cases."
