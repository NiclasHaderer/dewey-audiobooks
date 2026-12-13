# Installs the dewey CLI on Windows:
#   irm https://raw.githubusercontent.com/NiclasHaderer/dewey-audiobooks/main/install.ps1 | iex
# $env:DEWEY_VERSION installs that release instead of the latest, $env:DEWEY_INSTALL_DIR into that directory instead of
# %LOCALAPPDATA%\Programs\dewey, and $env:DEWEY_NO_SHELL_SETUP=1 leaves PATH and the PowerShell profiles alone. Later
# updates go through dewey update.
$ErrorActionPreference = 'Stop'
# Windows PowerShell 5 downloads many times slower while it draws the progress bar
$ProgressPreference = 'SilentlyContinue'

$releases = 'https://github.com/NiclasHaderer/dewey-audiobooks/releases'
$download = if ($env:DEWEY_VERSION) { "$releases/download/$env:DEWEY_VERSION" } else { "$releases/latest/download" }
$dir = if ($env:DEWEY_INSTALL_DIR) { $env:DEWEY_INSTALL_DIR } else { Join-Path $env:LOCALAPPDATA 'Programs\dewey' }
$arch = switch ($env:PROCESSOR_ARCHITECTURE) {
    'AMD64' { 'amd64' }
    'ARM64' { 'arm64' }
    default { throw "There is no dewey build for $env:PROCESSOR_ARCHITECTURE, the releases are listed at $releases" }
}
$name = "dewey-windows-$arch.exe"
$exe = Join-Path $dir 'dewey.exe'

$tmp = Join-Path ([IO.Path]::GetTempPath()) ([IO.Path]::GetRandomFileName())
New-Item -ItemType Directory $tmp | Out-Null
try {
    foreach ($file in $name, 'SHA256SUMS') {
        try {
            Invoke-WebRequest "$download/$file" -OutFile (Join-Path $tmp $file) -UseBasicParsing
        } catch {
            throw "Could not download $download/$file, the releases are listed at $releases"
        }
    }
    $line = Get-Content (Join-Path $tmp 'SHA256SUMS') | Where-Object { $_.EndsWith("  $name") }
    $hash = (Get-FileHash (Join-Path $tmp $name) -Algorithm SHA256).Hash.ToLower()
    if (-not $line -or $line.Split(' ')[0] -ne $hash) {
        throw "The download of $name does not match its checksum, so nothing was installed"
    }
    New-Item -ItemType Directory -Force $dir | Out-Null
    Move-Item -Force (Join-Path $tmp $name) $exe
} finally {
    Remove-Item -Recurse -Force $tmp
}

Write-Host "Installed $(& $exe --version) to $exe"
if ($env:DEWEY_NO_SHELL_SETUP -eq '1') {
    Write-Host 'For tab completion, see dewey completion powershell --help'
    return
}

# [Environment]::GetEnvironmentVariable expands entries like %USERPROFILE%\..., and writing them back that way would pin
# them to today's values, so the registry value is read and written unexpanded
$environment = [Microsoft.Win32.Registry]::CurrentUser.OpenSubKey('Environment', $true)
$path = @("$($environment.GetValue('Path', '', 'DoNotExpandEnvironmentNames'))" -split ';' | Where-Object { $_ })
if ($path -notcontains $dir) {
    $environment.SetValue('Path', (($path + $dir) -join ';'), 'ExpandString')
    # Only SetEnvironmentVariable tells Explorer that the environment changed, so terminals it starts see the new PATH
    [Environment]::SetEnvironmentVariable('DEWEY_INSTALLER', '1', 'User')
    [Environment]::SetEnvironmentVariable('DEWEY_INSTALLER', $null, 'User')
    Write-Host "Added $dir to your PATH"
}
$environment.Close()

# The profiles source a file instead of running dewey completion, which would start dewey with every PowerShell
$completion = Join-Path $dir 'completion.ps1'
& $exe completion powershell | Set-Content -Encoding utf8 $completion
$marker = '# Added by the dewey installer'
$documents = [Environment]::GetFolderPath('MyDocuments')
# PowerShell 7 and Windows PowerShell 5 each read their own profile
foreach ($profilePath in (Join-Path $documents 'PowerShell\profile.ps1'), (Join-Path $documents 'WindowsPowerShell\profile.ps1')) {
    if ((Test-Path $profilePath) -and (Select-String -Quiet -SimpleMatch $marker $profilePath)) { continue }
    $quoted = "'" + $completion.Replace("'", "''") + "'"
    $lines = "`n$marker`nif (Test-Path $quoted) { . $quoted }"
    try {
        New-Item -ItemType Directory -Force (Split-Path $profilePath) | Out-Null
        Add-Content $profilePath $lines
        Write-Host "Added dewey completion to $profilePath"
    } catch {
        Write-Host "Could not write $profilePath, add this to it yourself:$lines"
    }
}
if ((Get-ExecutionPolicy) -in 'Restricted', 'AllSigned') {
    Write-Host 'PowerShell does not run your profile under the current execution policy, so tab completion only lasts for this session. Allow it with: Set-ExecutionPolicy -Scope CurrentUser RemoteSigned'
}

if (($env:Path -split ';') -notcontains $dir) { $env:Path += ";$dir" }
# The completer calls functions the completion script defines, which would go with this script's scope when it runs as
# a file. A module keeps them for as long as the session.
New-Module -Name dewey-completion -ScriptBlock ([scriptblock]::Create((Get-Content -Raw $completion))) |
    Import-Module -Global
Write-Host 'dewey and its tab completion are ready in this PowerShell, other terminals need a restart'
