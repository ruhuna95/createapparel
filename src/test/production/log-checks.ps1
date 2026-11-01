function Assert-ProductionLogs([string]$Directory) {
    $pattern = '(?im)(Mixin apply .*failed|\[(?:mixin|[^\r\n\]]*Mixin[^\r\n\]]*)/?(?:ERROR|FATAL)\]|(?:ERROR|FATAL)[^\r\n]*\[mixin|InvalidMixinException|InvalidInjectionException|InjectionError|MixinTransformerError|MixinApplyError|Critical injection failure|@Shadow[^\r\n]*(?:not located|not found|Cannot resolve)|PRODUCTION_PROBE_FAILED)'
    foreach ($file in Get-ChildItem -LiteralPath $Directory -Recurse -File -Filter '*.log') {
        $content = Get-Content -LiteralPath $file.FullName -Raw -Encoding UTF8
        if ($content -match $pattern) { throw "Mixin/probe error in $($file.FullName): $($Matches[0])" }
    }
    if (Test-Path -LiteralPath (Join-Path $Directory 'crash-reports')) { throw "Crash report created in $Directory" }
}
