param(
    [Parameter(Mandatory = $true)][string]$Jar,
    [string]$MinecraftDirectory = "$env:APPDATA/.minecraft",
    [string]$RunDirectory,
    [string]$ServerAddress
)

$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression.FileSystem
$projectDirectory = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$jarPath = (Resolve-Path -LiteralPath $Jar).Path
if (!$RunDirectory) {
    $RunDirectory = Join-Path $projectDirectory ('run/release-tests/client-' + (Get-Date -Format 'yyyyMMdd-HHmmss'))
}
$runPath = [IO.Path]::GetFullPath($RunDirectory)
if (Test-Path -LiteralPath $runPath) { throw "Use a new test directory: $runPath" }
New-Item -ItemType Directory -Path (Join-Path $runPath 'mods') -Force | Out-Null
Copy-Item -LiteralPath $jarPath -Destination (Join-Path $runPath 'mods')

$dependencies = @(
    @('com.simibubi.create/create-1.20.1/6.0.8-289', '*-slim.jar'),
    @('com.tterrag.registrate/Registrate/MC1.20-1.3.3', '*.jar'),
    @('net.createmod.ponder/Ponder-Forge-1.20.1/1.0.91', '*.jar'),
    @('dev.engine-room.flywheel/flywheel-forge-1.20.1/1.0.5', '*.jar'),
    @('io.github.llamalad7/mixinextras-forge/0.4.1', '*.jar')
)
$cache = if ($env:GRADLE_USER_HOME) { $env:GRADLE_USER_HOME } else { Join-Path $env:USERPROFILE '.gradle' }
foreach ($dependency in $dependencies) {
    $folder = Join-Path $cache ('caches/modules-2/files-2.1/' + $dependency[0])
    $artifact = Get-ChildItem -LiteralPath $folder -Recurse -Filter $dependency[1] |
        Where-Object { $_.Name -notmatch '-(sources|javadoc|api)\.jar$' } | Select-Object -First 1
    if (!$artifact) { throw "Missing production dependency: $($dependency[0])" }
    Copy-Item -LiteralPath $artifact.FullName -Destination (Join-Path $runPath 'mods')
}

$forgeId = '1.20.1-forge-47.4.10'
$vanilla = Get-Content -Raw -Encoding UTF8 (Join-Path $MinecraftDirectory 'versions/1.20.1/1.20.1.json') | ConvertFrom-Json
$forge = Get-Content -Raw -Encoding UTF8 (Join-Path $MinecraftDirectory "versions/$forgeId/$forgeId.json") | ConvertFrom-Json
function Test-Rules($entry) {
    if (!$entry.rules) { return $true }
    $allowed = $false
    foreach ($rule in $entry.rules) {
        if ($rule.features) { continue }
        if ($rule.os.name -and $rule.os.name -ne 'windows') { continue }
        if ($rule.os.arch -and $rule.os.arch -ne 'amd64' -and $rule.os.arch -ne 'x86_64') { continue }
        if ($rule.os.version -and [Environment]::OSVersion.Version.ToString() -notmatch $rule.os.version) { continue }
        $allowed = $rule.action -eq 'allow'
    }
    return $allowed
}
$libraryDirectory = Join-Path $MinecraftDirectory 'libraries'
$libraries = [ordered]@{}
foreach ($library in @($vanilla.libraries) + @($forge.libraries)) {
    if (!(Test-Rules $library)) { continue }
    $coordinate = $library.name.Split(':')
    $key = $coordinate[0] + ':' + $coordinate[1] + ':' + $coordinate[3]
    $path = $library.downloads.artifact.path
    if (!$path) {
        $path = $coordinate[0].Replace('.', '/') + '/' + $coordinate[1] + '/' + $coordinate[2] + '/' +
            $coordinate[1] + '-' + $coordinate[2] + '.jar'
    }
    $file = Join-Path $libraryDirectory $path
    if (!(Test-Path -LiteralPath $file)) { throw "Missing launcher library: $file" }
    $libraries[$key] = $file
}
$gameJar = Join-Path $MinecraftDirectory "versions/$forgeId/$forgeId.jar"
if (!(Test-Path -LiteralPath $gameJar)) { throw "Missing Forge launcher jar: $gameJar" }
$classpath = (@($libraries.Values) + $gameJar) -join ';'
$natives = Join-Path $runPath 'natives'
New-Item -ItemType Directory -Path $natives | Out-Null
$tokens = @{
    library_directory = $libraryDirectory; classpath_separator = ';'; classpath = $classpath
    natives_directory = $natives; launcher_name = 'release-jar-validation'; launcher_version = '1'
    auth_player_name = 'ReleaseTest'; version_name = $forgeId; game_directory = $runPath
    assets_root = (Join-Path $MinecraftDirectory 'assets'); assets_index_name = $vanilla.assetIndex.id
    auth_uuid = '00000000000000000000000000000111'; auth_access_token = '0'; clientid = '0'
    auth_xuid = '0'; user_type = 'legacy'; version_type = 'release'
}
function Expand-Arguments($entries) {
    foreach ($entry in $entries) {
        $values = if ($entry -is [string]) { @($entry) } elseif (Test-Rules $entry) { @($entry.value) } else { @() }
        foreach ($value in $values) {
            foreach ($key in $tokens.Keys) { $value = $value.Replace('${' + $key + '}', [string]$tokens[$key]) }
            $value
        }
    }
}
$arguments = @('-Xmx3G') + @(Expand-Arguments $vanilla.arguments.jvm) + @(Expand-Arguments $forge.arguments.jvm) +
    @($forge.mainClass) + @(Expand-Arguments $vanilla.arguments.game) + @(Expand-Arguments $forge.arguments.game)
if ($ServerAddress) { $arguments += @('--quickPlayMultiplayer', $ServerAddress) }
$argumentFile = Join-Path $runPath 'client-args.txt'
$quotedArguments = $arguments | ForEach-Object { '"' + $_.Replace('\', '/').Replace('"', '\"') + '"' }
[IO.File]::WriteAllLines($argumentFile, $quotedArguments, [Text.UTF8Encoding]::new($false))
$javaPath = (Get-Command java.exe).Source
$launchPath = [Environment]::GetEnvironmentVariable('Path', 'Process')
[Environment]::SetEnvironmentVariable('PATH', $null, 'Process')
[Environment]::SetEnvironmentVariable('Path', $launchPath, 'Process')
$process = Start-Process -FilePath $javaPath -ArgumentList ('@"' + $argumentFile + '"') -WorkingDirectory $runPath -WindowStyle Hidden `
    -RedirectStandardOutput (Join-Path $runPath 'stdout.log') -RedirectStandardError (Join-Path $runPath 'stderr.log') -PassThru
[pscustomobject]@{ ProcessId = $process.Id; Directory = $runPath; Jar = $jarPath }
