param(
    [Parameter(Mandatory = $true)][string]$LaunchInput,
    [switch]$AcceptEula,
    [switch]$PrepareOnly,
    [switch]$ClientOnly,
    [string]$PreparedRoot,
    [int]$TimeoutSeconds = 360
)

$ErrorActionPreference = 'Stop'
$projectDirectory = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$launch = Get-Content -LiteralPath $LaunchInput -Raw -Encoding UTF8 | ConvertFrom-Json
$utf8 = New-Object System.Text.UTF8Encoding($false)
$cache = Join-Path $projectDirectory 'run/production-cache'
[IO.Directory]::CreateDirectory($cache) | Out-Null
$processes = New-Object System.Collections.Generic.List[System.Diagnostics.Process]
$outputReaders = @{}
$root = $null
. (Join-Path $PSScriptRoot 'production/log-checks.ps1')

function Write-Utf8([string]$Path, [string]$Text) {
    [IO.Directory]::CreateDirectory((Split-Path -Parent $Path)) | Out-Null
    [IO.File]::WriteAllText($Path, $Text, $utf8)
}

function Get-Download([string]$Url, [string]$Path, [string]$Sha1) {
    if (Test-Path -LiteralPath $Path) {
        if (!$Sha1 -or (Get-FileHash -LiteralPath $Path -Algorithm SHA1).Hash -ieq $Sha1) { return }
        throw "Cached download hash mismatch: $Path"
    }
    [IO.Directory]::CreateDirectory((Split-Path -Parent $Path)) | Out-Null
    $temporary = Join-Path $cache "$([Guid]::NewGuid().ToString('N')).tmp"
    Invoke-WebRequest -UseBasicParsing -Uri $Url -OutFile $temporary
    if ($Sha1 -and (Get-FileHash -LiteralPath $temporary -Algorithm SHA1).Hash -ine $Sha1) {
        throw "Download hash mismatch: $Url"
    }
    Move-Item -LiteralPath $temporary -Destination $Path
}

function Start-Java([string]$Directory, [string[]]$JavaArguments, [string]$Name, [string]$InstalledArgs) {
    $argFile = Join-Path $Directory "$Name.args"
    $escaped = $JavaArguments | ForEach-Object { '"' + $_.Replace('\', '\\').Replace('"', '\"') + '"' }
    Write-Utf8 $argFile ($escaped -join "`n")
    $info = New-Object System.Diagnostics.ProcessStartInfo
    $info.FileName = $launch.java
    $info.Arguments = '"@' + $argFile + '"'
    if ($InstalledArgs) { $info.Arguments += ' "@' + $InstalledArgs + '" --nogui' }
    $info.WorkingDirectory = $Directory
    $info.UseShellExecute = $false
    $info.CreateNoWindow = $true
    $info.WindowStyle = [Diagnostics.ProcessWindowStyle]::Hidden
    $info.RedirectStandardInput = $true
    $info.RedirectStandardOutput = $true
    $info.RedirectStandardError = $true
    $process = New-Object System.Diagnostics.Process
    $process.StartInfo = $info
    if (!$process.Start()) { throw "Cannot start $Name" }
    $outputReaders[$process.Id] = @($process.StandardOutput.ReadToEndAsync(), $process.StandardError.ReadToEndAsync(), $Directory, $Name)
    $processes.Add($process)
    return $process
}

function Wait-Exit([System.Diagnostics.Process]$Process, [int]$Seconds, [string]$Name) {
    if (!$Process.WaitForExit($Seconds * 1000)) { throw "$Name timed out; see $root" }
    $Process.Refresh()
    Save-Output $Process
    if ($Process.ExitCode -ne 0) { throw "$Name failed (exit $($Process.ExitCode)); see $root" }
}

function Save-Output([System.Diagnostics.Process]$Process) {
    $readers = $outputReaders[$Process.Id]
    if ($readers -and $Process.HasExited) {
        Write-Utf8 (Join-Path $readers[2] "$($readers[3]).stdout.log") $readers[0].GetAwaiter().GetResult()
        Write-Utf8 (Join-Path $readers[2] "$($readers[3]).stderr.log") $readers[1].GetAwaiter().GetResult()
    }
}

function Wait-Condition([scriptblock]$Condition, [System.Diagnostics.Process[]]$Running, [string]$Name) {
    $deadline = [DateTime]::UtcNow.AddSeconds($TimeoutSeconds)
    while ([DateTime]::UtcNow -lt $deadline) {
        if (Test-Path -LiteralPath (Join-Path $root 'results/failed')) { throw 'Production probe failed' }
        if (& $Condition) { return }
        foreach ($process in $Running) {
            if ($process.HasExited) { throw "$Name exited prematurely; see $root" }
        }
        Start-Sleep -Milliseconds 500
    }
    throw "$Name timed out; see $root"
}

function Test-LibraryRules($Library) {
    if (!$Library.rules) { return $true }
    $allowed = $false
    foreach ($rule in $Library.rules) {
        $matchesOs = !$rule.os -or ((!$rule.os.name -or $rule.os.name -eq 'windows') -and (!$rule.os.arch -or $rule.os.arch -eq 'x86_64'))
        if ($matchesOs -and !$rule.features) { $allowed = $rule.action -eq 'allow' }
    }
    return $allowed
}

function Prepare-Installation {
    Write-Host 'Preparing official NeoForge installations in isolated directories.'
    $manifest = Invoke-RestMethod 'https://piston-meta.mojang.com/mc/game/version_manifest_v2.json'
    $entry = $manifest.versions | Where-Object id -eq $launch.minecraft | Select-Object -First 1
    if (!$entry) { throw "Minecraft version not found: $($launch.minecraft)" }
    $versionFile = Join-Path $cache "$($launch.minecraft).json"
    Get-Download $entry.url $versionFile $entry.sha1
    $vanilla = Get-Content -LiteralPath $versionFile -Raw -Encoding UTF8 | ConvertFrom-Json
    $clientRoot = Join-Path $root 'c'
    $serverRoot = Join-Path $root 's'
    [IO.Directory]::CreateDirectory($serverRoot) | Out-Null
    $vanillaDirectory = Join-Path $clientRoot "versions/$($launch.minecraft)"
    [IO.Directory]::CreateDirectory($vanillaDirectory) | Out-Null
    Copy-Item -LiteralPath $versionFile -Destination (Join-Path $vanillaDirectory "$($launch.minecraft).json")
    $clientJar = Join-Path $cache "$($launch.minecraft)-client.jar"
    Get-Download $vanilla.downloads.client.url $clientJar $vanilla.downloads.client.sha1
    Copy-Item -LiteralPath $clientJar -Destination (Join-Path $vanillaDirectory "$($launch.minecraft).jar")
    Write-Utf8 (Join-Path $clientRoot 'launcher_profiles.json') '{"profiles":{}}'
    $installer = Join-Path $root 'neoforge-installer.jar'
    Copy-Item -LiteralPath $launch.installer -Destination $installer
    $clientInstall = Start-Java $root @('-jar', $installer, '--installClient', $clientRoot) 'install-client'
    Wait-Exit $clientInstall 900 'NeoForge client installation'
    $serverInstall = Start-Java $root @('-jar', $installer, '--installServer', $serverRoot) 'install-server'
    Wait-Exit $serverInstall 900 'NeoForge server installation'
    Copy-Item -LiteralPath $versionFile -Destination (Join-Path $root 'vanilla.json')
}

function Get-ClientArguments([string]$GameDirectory, [int]$Port, [bool]$Probe) {
    $vanilla = Get-Content -LiteralPath (Join-Path $root 'vanilla.json') -Raw -Encoding UTF8 | ConvertFrom-Json
    $install = Join-Path $root 'c'
    $profile = Get-Content -LiteralPath (Join-Path $install "versions/neoforge-$($launch.neoforge)/neoforge-$($launch.neoforge).json") -Raw -Encoding UTF8 | ConvertFrom-Json
    $libraryRoot = Join-Path $install 'libraries'
    $natives = Join-Path $GameDirectory 'natives'
    [IO.Directory]::CreateDirectory($natives) | Out-Null
    $classpath = New-Object System.Collections.Generic.List[string]
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    foreach ($library in @($vanilla.libraries) + @($profile.libraries)) {
        if (!(Test-LibraryRules $library)) { continue }
        $artifact = $library.downloads.artifact
        if (!$artifact) { continue }
        $path = Join-Path $libraryRoot $artifact.path
        $cached = Join-Path $cache ('libraries/' + $artifact.path)
        if (!(Test-Path -LiteralPath $path)) {
            Get-Download $artifact.url $cached $artifact.sha1
            [IO.Directory]::CreateDirectory((Split-Path -Parent $path)) | Out-Null
            Copy-Item -LiteralPath $cached -Destination $path
        } elseif ($artifact.sha1 -and (Get-FileHash -LiteralPath $path -Algorithm SHA1).Hash -ine $artifact.sha1) {
            throw "Installed library hash mismatch: $path"
        }
        if (!$classpath.Contains($path)) { $classpath.Add($path) }
        if ($artifact.path -match 'natives-windows(?:-x86_64)?\.jar$') {
            $zip = [IO.Compression.ZipFile]::OpenRead($path)
            try {
                foreach ($native in $zip.Entries | Where-Object { $_.Name -like '*.dll' }) {
                    $destination = Join-Path $natives $native.Name
                    if (!(Test-Path -LiteralPath $destination)) { [IO.Compression.ZipFileExtensions]::ExtractToFile($native, $destination) }
                }
            } finally { $zip.Dispose() }
        }
    }
    $classpath.Add((Join-Path $install "versions/$($launch.minecraft)/$($launch.minecraft).jar"))
    $assetIndex = $vanilla.assetIndex
    $assets = Join-Path $cache 'assets'
    $devAssets = Join-Path $env:USERPROFILE '.gradle/caches/neoformruntime/assets'
    if (Test-Path -LiteralPath (Join-Path $devAssets "indexes/$($assetIndex.id).json")) {
        $assets = $devAssets
    } else {
        $indexPath = Join-Path $assets "indexes/$($assetIndex.id).json"
        Get-Download $assetIndex.url $indexPath $assetIndex.sha1
        $index = Get-Content -LiteralPath $indexPath -Raw -Encoding UTF8 | ConvertFrom-Json
        foreach ($object in $index.objects.PSObject.Properties.Value) {
            $prefix = $object.hash.Substring(0, 2)
            Get-Download "https://resources.download.minecraft.net/$prefix/$($object.hash)" (Join-Path $assets "objects/$prefix/$($object.hash)") $object.hash
        }
    }
    $arguments = New-Object System.Collections.Generic.List[string]
    $arguments.Add('-Xmx3G')
    $arguments.Add("-Djava.library.path=$natives")
    if ($Probe) { $arguments.Add("-Dapparel.production.results=$root/results") }
    if ($Probe -and $Port -eq 0) { $arguments.Add('-Dapparel.production.titleSmoke=true') }
    $replacements = @{
        '${library_directory}' = $libraryRoot
        '${classpath_separator}' = ';'
        '${version_name}' = "neoforge-$($launch.neoforge)"
    }
    foreach ($arg in $profile.arguments.jvm) {
        if ($arg -isnot [string]) { throw 'Unsupported NeoForge JVM argument rule' }
        foreach ($key in $replacements.Keys) { $arg = $arg.Replace($key, $replacements[$key]) }
        if ($arg.StartsWith('-DignoreList=')) { $arg += ",$($launch.minecraft).jar" }
        $arguments.Add($arg)
    }
    $arguments.Add('-cp'); $arguments.Add(($classpath -join ';')); $arguments.Add($profile.mainClass)
    foreach ($arg in $profile.arguments.game) {
        if ($arg -isnot [string]) { throw 'Unsupported NeoForge game argument rule' }
        $arguments.Add($arg)
    }
    foreach ($arg in @('--username', 'ApparelQA', '--uuid', '00000000000000000000000000000011', '--accessToken', '0',
        '--version', "neoforge-$($launch.neoforge)", '--gameDir', $GameDirectory, '--assetsDir', $assets,
        '--assetIndex', [string]$assetIndex.id, '--userType', 'legacy', '--versionType', 'release',
        '--width', '854', '--height', '480')) { $arguments.Add($arg) }
    if ($Port -gt 0) { $arguments.Add('--quickPlayMultiplayer'); $arguments.Add("127.0.0.1:$Port") }
    return $arguments.ToArray()
}

function Run-ClientSmoke([string]$Name, [bool]$Probe) {
    $directory = Join-Path $root $Name
    if (Test-Path -LiteralPath $directory) { throw "Client smoke directory already exists: $directory" }
    $mods = Join-Path $directory 'mods'
    [IO.Directory]::CreateDirectory($mods) | Out-Null
    foreach ($mod in @($launch.jar) + @($launch.mods)) { Copy-Item -LiteralPath $mod -Destination $mods }
    if ($Probe) { Copy-Item -LiteralPath $launch.probe -Destination $mods }
    Write-Utf8 (Join-Path $directory 'options.txt') "onboardAccessibility:false`nrenderDistance:2`nmaxFps:30`npauseOnLostFocus:false`n"
    $client = Start-Java $directory (Get-ClientArguments $directory 0 $Probe) $Name
    if ($Probe) {
        Wait-Condition { Test-Path "$root/results/client-title-passed" } @($client) 'Production client title screen'
        Wait-Exit $client 60 'Production client title probe'
    } else {
        Wait-Condition { (Test-Path "$directory/logs/latest.log") -and ((Get-Content "$directory/logs/latest.log" -Raw) -match 'Created: .*gui.png-atlas') } @($client) 'Minimal production client resources'
        Start-Sleep -Seconds 10
        if ($client.HasExited) { throw 'Minimal client exited after resource loading' }
        if (!$client.CloseMainWindow() -or !$client.WaitForExit(30000)) { throw 'Minimal client did not close normally' }
        Wait-Exit $client 10 'Minimal production client'
    }
    Assert-ProductionLogs $directory
    Write-Utf8 (Join-Path $directory 'passed.txt') "$Name client startup passed"
    Write-Host "$Name client startup passed: $directory"
}

function Run-Scenario([string]$Name, [bool]$Probe) {
    $directory = Join-Path $root $Name
    $serverDirectory = Join-Path $root 's'
    $clientDirectory = Join-Path $directory 'client'
    foreach ($game in @($serverDirectory, $clientDirectory)) {
        $mods = Join-Path $game 'mods'
        [IO.Directory]::CreateDirectory($mods) | Out-Null
        foreach ($mod in @($launch.jar) + @($launch.mods)) { Copy-Item -LiteralPath $mod -Destination $mods }
        if ($Probe) { Copy-Item -LiteralPath $launch.probe -Destination $mods }
    }
    $listener = New-Object System.Net.Sockets.TcpListener([Net.IPAddress]::Loopback, 0)
    $listener.Start(); $port = $listener.LocalEndpoint.Port; $listener.Stop()
    Write-Utf8 (Join-Path $serverDirectory 'server.properties') "server-ip=127.0.0.1`nserver-port=$port`nonline-mode=false`nenforce-secure-profile=false`nlevel-name=world-$Name`nlevel-type=minecraft:flat`ngenerator-settings={`"layers`": [{`"block`":`"minecraft:bedrock`",`"height`":1}],`"biome`":`"minecraft:plains`"}`ngenerate-structures=false`nview-distance=2`nsimulation-distance=2`nmax-tick-time=0`n"
    Write-Utf8 (Join-Path $serverDirectory 'eula.txt') "eula=true`n"
    Write-Utf8 (Join-Path $clientDirectory 'options.txt') "onboardAccessibility:false`nrenderDistance:2`nsimulationDistance:5`nmaxFps:30`npauseOnLostFocus:false`n"
    $serverArgs = @('-Xmx3G')
    if ($Probe) { $serverArgs += "-Dapparel.production.results=$root/results" }
    $server = Start-Java $serverDirectory $serverArgs $Name (Join-Path $serverDirectory "libraries/net/neoforged/neoforge/$($launch.neoforge)/win_args.txt")
    Wait-Condition { (Test-Path "$serverDirectory/logs/latest.log") -and ((Get-Content "$serverDirectory/logs/latest.log" -Raw) -match 'Done \(') } @($server) "$Name server startup"
    $clientArgs = Get-ClientArguments $clientDirectory $port $Probe
    $client = Start-Java $clientDirectory $clientArgs $Name
    if ($Probe) {
        Wait-Condition { (Test-Path "$root/results/server-passed") -and (Test-Path "$root/results/client-passed") } @($server) 'Production connection and Mixin regression probe'
        Wait-Exit $client 60 'Production probe client'
    } else {
        Wait-Condition { (Get-Content "$serverDirectory/logs/latest.log" -Raw) -match 'ApparelQA joined the game' } @($server, $client) 'Minimal distribution client connection'
        Start-Sleep -Seconds 5
        if ($client.HasExited -or $server.HasExited) { throw 'Minimal distribution exited after login' }
        if (!$client.CloseMainWindow() -or !$client.WaitForExit(30000)) { throw 'Minimal connected client did not close normally' }
        Wait-Exit $client 10 'Minimal connected client'
    }
    $server.StandardInput.WriteLine('stop')
    Wait-Exit $server 60 'Production dedicated server shutdown'
    Save-Output $client
    Assert-ProductionLogs $clientDirectory
    Assert-ProductionLogs $serverDirectory
    Move-Item -LiteralPath "$serverDirectory/logs/latest.log" -Destination (Join-Path $directory 'server-latest.log')
    Write-Utf8 (Join-Path $directory 'passed.txt') "$Name startup and connection passed`n"
    Write-Host "$Name passed: $directory"
}

function Verify-InstalledTargets {
    $input = Get-Content -LiteralPath $launch.audit -Raw -Encoding UTF8 | ConvertFrom-Json
    $libraries = Join-Path $root 'c/libraries'
    $minecraft = @(Get-ChildItem -LiteralPath (Join-Path $libraries 'net/minecraft/client') -Recurse -Filter '*-srg.jar' | Select-Object -ExpandProperty FullName)
    $neoforge = Join-Path $libraries "net/neoforged/neoforge/$($launch.neoforge)/neoforge-$($launch.neoforge)-universal.jar"
    $patchedMinecraft = Join-Path $libraries "net/neoforged/neoforge/$($launch.neoforge)/neoforge-$($launch.neoforge)-client.jar"
    if ($minecraft.Count -ne 1 -or !(Test-Path -LiteralPath $neoforge) -or !(Test-Path -LiteralPath $patchedMinecraft)) { throw 'Expected installed production Minecraft/NeoForge bytecode was not found' }
    $input.classpath = @($patchedMinecraft) + @($minecraft) + @($neoforge) + @($launch.mods) + @($launch.optionalTargets) +
        @(Get-ChildItem -LiteralPath $libraries -Recurse -Filter '*.jar' | Select-Object -ExpandProperty FullName)
    $installedInput = Join-Path $root 'installed-audit-input.json'
    Write-Utf8 $installedInput ($input | ConvertTo-Json -Depth 15)
    $verifier = Start-Java $root @('-cp', $launch.verifierClasspath, 'com.rexhub.createapparel.validation.ProductionMixinVerifier', $launch.jar, $installedInput) 'installed-audit'
    Wait-Exit $verifier 60 'Installed production bytecode Mixin audit'
}

try {
    if ($PreparedRoot) {
        $root = [IO.Path]::GetFullPath($PreparedRoot)
        $expected = [IO.Path]::GetFullPath((Join-Path $projectDirectory 'run/production-tests')) + [IO.Path]::DirectorySeparatorChar
        if (!$root.StartsWith($expected, [StringComparison]::OrdinalIgnoreCase) -or !(Test-Path "$root/prepared.txt")) { throw 'PreparedRoot is not an owned prepared production environment' }
        if ((Test-Path "$root/minimal") -or (Test-Path "$root/probe")) { throw 'This production environment has already been used' }
    } else {
        $root = Join-Path $projectDirectory ('run/production-tests/' + [Guid]::NewGuid().ToString('N').Substring(0, 12))
        [IO.Directory]::CreateDirectory($root) | Out-Null
        Write-Host "Production test root: $root"
        Prepare-Installation
        Write-Utf8 (Join-Path $root 'prepared.txt') ((Get-FileHash -LiteralPath $launch.jar -Algorithm SHA256).Hash)
    }
    Verify-InstalledTargets
    if ($PrepareOnly) { Write-Host "Prepared normal NeoForge environment: $root"; exit 0 }
    [IO.Directory]::CreateDirectory((Join-Path $root 'results')) | Out-Null
    if ($ClientOnly) {
        Run-ClientSmoke 'minimal-client' $false
        Run-ClientSmoke 'probe-client' $true
        Write-Host "Normal NeoForge client startup passed: $root"
        exit 0
    }
    if (!$AcceptEula) { throw 'Minecraft EULA acceptance is required: use -PproductionAcceptEula=true after accepting https://aka.ms/MinecraftEULA' }
    Run-Scenario 'minimal' $false
    Run-Scenario 'probe' $true
    Write-Utf8 (Join-Path $root 'passed.txt') 'Normal NeoForge minimal startup, connection and Mixin regression probes passed.'
    Write-Host "Production validation passed: $root"
} finally {
    foreach ($process in $processes) {
        if (!$process.HasExited) { Stop-Process -Id $process.Id -Force -ErrorAction SilentlyContinue }
        $process.WaitForExit()
        Save-Output $process
        $process.Dispose()
    }
    if ($root) { Write-Host "Logs retained at: $root" }
}
