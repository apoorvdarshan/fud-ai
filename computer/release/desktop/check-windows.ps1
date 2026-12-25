# Runs the finished setup on a real Windows and checks what it does and what it leaves behind.
# It installs and uninstalls Fud AI, so it is for a throwaway computer such as GitHub's.
#   check-windows.ps1 SETUP VERSION PICTURES
param(
    [Parameter(Mandatory)] [string] $Setup,
    [Parameter(Mandatory)] [string] $Version,
    [Parameter(Mandatory)] [string] $Pictures
)
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
Add-Type -AssemblyName System.Drawing, System.Windows.Forms
Add-Type -Namespace Fud -Name Windows -MemberDefinition @'
[DllImport("user32.dll")] public static extern bool PostMessage(IntPtr window, uint message, IntPtr first, IntPtr second);
[DllImport("user32.dll", CharSet = CharSet.Unicode)] public static extern int GetDlgItemText(IntPtr window, int id, System.Text.StringBuilder text, int length);
'@

$folder = "$env:LOCALAPPDATA\Programs\Fud AI"
$program = "$folder\fud-ai-desktop.exe"
$entry = 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Uninstall\Fud AI'
$diary = "$env:APPDATA\fud-ai"
$link = "$env:APPDATA\Microsoft\Windows\Start Menu\Programs\Fud AI.lnk"
$hello = '{"jsonrpc":"2.0","id":1,"method":"initialize","params":{}}'

function Assert($Fine, [string] $Problem) { if (-not $Fine) { throw $Problem } }

function Wait-For([string] $What, [int] $Seconds, [scriptblock] $Test) {
    $end = (Get-Date).AddSeconds($Seconds)
    while ((Get-Date) -lt $end) {
        $found = & $Test
        if ($found) { return $found }
        Start-Sleep -Milliseconds 300
    }
    Save-Picture "failed"
    throw "$What didn't happen in $Seconds seconds"
}

# Start-Process -Wait would also wait for everything the program started.
function Invoke-Program([string] $File, [string] $Arguments, [int] $Seconds) {
    $process = Start-Process $File -ArgumentList $Arguments -PassThru
    $null = $process.Handle # without this the exit code is lost
    if (-not $process.WaitForExit($Seconds * 1000)) { Save-Picture "failed"; throw "$File $Arguments took longer than $Seconds seconds" }
    $process.ExitCode
}

function Start-WithPipes([string] $Arguments) {
    $start = [Diagnostics.ProcessStartInfo]::new($program, $Arguments)
    $start.UseShellExecute = $false
    $start.RedirectStandardInput = $true
    $start.RedirectStandardOutput = $true
    [Diagnostics.Process]::Start($start)
}

function Read-Line($Process) {
    $line = $Process.StandardOutput.ReadLineAsync()
    Assert $line.Wait(30000) 'The program wrote nothing for 30 seconds'
    $line.Result
}

function Save-Picture([string] $Name) {
    $size = [Windows.Forms.SystemInformation]::VirtualScreen
    $picture = [Drawing.Bitmap]::new($size.Width, $size.Height)
    [Drawing.Graphics]::FromImage($picture).CopyFromScreen($size.Location, [Drawing.Point]::Empty, $size.Size)
    $picture.Save((Join-Path $Pictures "$Name.png"))
}

function Get-Window([string] $Title) {
    Get-Process | Where-Object { $_.MainWindowHandle -ne 0 -and $_.MainWindowTitle -like $Title } | Select-Object -First 1 -ExpandProperty MainWindowHandle
}
function Get-App { Get-Process fud-ai-desktop -ErrorAction Ignore | Where-Object { $_.MainWindowHandle -ne 0 } | Select-Object -First 1 }

# The button of setup that goes on. It has the number 1 on every page.
function Test-Button($Window, [string] $Text) {
    $found = [Text.StringBuilder]::new(100)
    $null = [Fud.Windows]::GetDlgItemText($Window, 1, $found, 100)
    $found.ToString() -eq $Text
}
function Push-Button($Window) { Assert ([Fud.Windows]::PostMessage($Window, 0x111, 1, 0)) "The button couldn't be pushed" }

function Assert-Installed {
    Assert (Test-Path $program) 'The program is missing'
    $bytes = [IO.File]::ReadAllBytes($program)
    $machine = [BitConverter]::ToUInt16($bytes, [BitConverter]::ToInt32($bytes, 0x3c) + 4)
    $expected = if ([Runtime.InteropServices.RuntimeInformation]::OSArchitecture -eq 'Arm64') { 0xAA64 } else { 0x8664 }
    Assert ($machine -eq $expected) ('The program is for processor {0:X}, not {1:X}' -f $machine, $expected)
    $about = Get-ItemProperty $entry
    Assert ($about.DisplayName -eq 'Fud AI' -and $about.DisplayVersion -eq $Version -and $about.Publisher -eq 'Apoorv Darshan') "Wrong entry in Installed apps: $about"
    Assert ($about.EstimatedSize -gt 1000 -and (Test-Path $about.DisplayIcon)) "No size or icon in Installed apps: $about"
    Assert ($about.UninstallString -eq "`"$folder\Uninstall.exe`"" -and (Test-Path "$folder\Uninstall.exe")) 'No way to uninstall'
    Assert ((New-Object -ComObject WScript.Shell).CreateShortcut($link).TargetPath -eq $program) 'The Start menu entry is wrong'
}

Assert (-not (Test-Path $program) -and -not (Test-Path $diary)) 'Somebody uses Fud AI on this computer'
$Setup = (Resolve-Path $Setup).Path
$Pictures = (New-Item $Pictures -ItemType Directory -Force).FullName
$env:FUD_AI_NO_UPDATE_CHECK = '1'
$env:FUD_AI_NO_DISCOVERY = '1'

$about = (Get-Item $Setup).VersionInfo
Assert ($about.ProductName.Trim() -eq 'Fud AI' -and $about.ProductVersion.Trim() -eq $Version) "Setup says it is $($about.ProductName) $($about.ProductVersion)"
$webView = 'Microsoft\EdgeUpdate\Clients\{F3017226-FE2A-4295-8BDF-00C3A9A7E4C5}'
$before = Get-ItemProperty "HKLM:\SOFTWARE\WOW6432Node\$webView", "HKCU:\Software\$webView" -ErrorAction Ignore | Select-Object -ExpandProperty pv
"WebView2 before: $(if ($before) { $before } else { 'none, so setup has to get it' })"

'Installing without a window'
Assert ((Invoke-Program $Setup '/S' 600) -eq 0) 'Setup failed'
Assert-Installed

'Version'
$process = Start-WithPipes '--version'
$line = Read-Line $process
Assert ($line -eq "fud-ai-desktop $Version") "It says it is $line"

'The page draws'
$fresh = Join-Path ([IO.Path]::GetTempPath()) "fud-ai-check-$PID"
$report = "$fresh.txt"
$env:FUD_AI_HOME = $fresh
$code = Invoke-Program $program "--check `"$report`"" 120
if (Test-Path $report) { Get-Content $report }
if ($code -ne 0) { Save-Picture 'failed' }
Assert ($code -eq 0) "--check ended with $code"
# From here on everything is where a person has it.
Remove-Item Env:FUD_AI_HOME
Remove-Item $report, $fresh -Recurse -Force -ErrorAction Ignore

'Open it, and use it from an AI app at the same time'
$null = Start-Process $program -PassThru
$app = Wait-For 'A window' 60 { Get-App }
Start-Sleep 8
Save-Picture 'app'
Assert (Test-Path "$env:LOCALAPPDATA\Fud AI\WebView") 'The web view keeps its data somewhere else'
Assert (Test-Path "$diary\*") 'The diary is somewhere else'
$server = Start-WithPipes 'mcp'
$server.StandardInput.WriteLine($hello)
$line = Read-Line $server
Assert ($line -like '*"name":"fud-ai"*') "No answer as an MCP server: $line"

'Installing again while both run'
$old = $app.Id
Assert ((Invoke-Program $Setup '/S' 120) -eq 0) 'Setup failed over a running app'
Assert-Installed
Assert (-not (Get-Process -Id $old -ErrorAction Ignore)) 'The old window is still open'
Assert (-not $server.HasExited) 'Setup ended the MCP server'
$server.StandardInput.WriteLine($hello)
Assert ((Read-Line $server) -like '*"name":"fud-ai"*') 'The old MCP server stopped answering'
$server.StandardInput.Close()
Assert $server.WaitForExit(30000) 'The MCP server stays after its AI app has gone'

'Installing with a window'
$null = Start-Process $Setup -PassThru
$window = Wait-For 'The window of setup' 60 { Get-Window 'Fud AI Setup*' }
$null = Wait-For 'The first page' 20 { Test-Button $window 'Install' }
Start-Sleep 1
Save-Picture 'setup-1'
Push-Button $window
$null = Wait-For 'The last page' 120 { Test-Button $window 'Done' }
Start-Sleep 1
Save-Picture 'setup-2'
Push-Button $window
$null = Wait-For 'Opening the app from setup' 60 { Get-App }

'Looking at the first page of the uninstaller'
$null = Start-Process "$folder\Uninstall.exe" -PassThru
$window = Wait-For 'The window of the uninstaller' 60 { Get-Window 'Fud AI Uninstall*' }
$null = Wait-For 'Its first page' 20 { Test-Button $window 'Uninstall' }
Start-Sleep 1
Save-Picture 'uninstall'
$null = [Fud.Windows]::PostMessage($window, 0x10, 0, 0)
$null = Wait-For 'Closing the uninstaller' 20 { -not (Get-Window 'Fud AI Uninstall*') }
Assert-Installed

'Uninstalling without a window while the app is open'
Assert (Get-App) 'The app should still be open here'
$null = Invoke-Program "$folder\Uninstall.exe" '/S' 60
# The uninstaller goes on from a copy of itself, because it deletes itself.
$null = Wait-For 'Uninstalling' 60 { -not (Test-Path $entry) -and -not (Test-Path $folder) -and -not (Test-Path "$env:LOCALAPPDATA\Fud AI") }
Assert (-not (Get-Process fud-ai-desktop -ErrorAction Ignore)) 'The app is still running'
Assert (-not (Test-Path $link)) 'The Start menu entry is still there'
Assert (Test-Path "$diary\*") 'Uninstalling deleted the diary'
Get-ChildItem $diary | Select-Object Name, Length
'Everything works'
