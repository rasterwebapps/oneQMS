# Windows 11 IoT MSI Packaging Script for oneqms-device-agent (WiX Toolset v4+)
param(
    [string]$Version = "1.0.0"
)
$ErrorActionPreference = "Stop"
$AgentRoot = Split-Path -Parent $PSScriptRoot
$DistDir = Join-Path $AgentRoot "dist\msi"
New-Item -ItemType Directory -Force -Path $DistDir | Out-Null

$WxsPath = Join-Path $DistDir "oneqms-device-agent.wxs"
@"
<Wix xmlns="http://wixtoolset.org/schemas/v4/wxs">
  <Package Name="oneQMS Device Agent" Manufacturer="oneQMS" Version="$Version"
           UpgradeCode="7B2E6C1E-4A9F-4C6E-8F2D-1E5A9B0C3D4E">
    <StandardDirectory Id="ProgramFiles64Folder">
      <Directory Id="INSTALLFOLDER" Name="oneQMSDeviceAgent">
        <Component Id="AgentFiles" Guid="B8C4E9D2-3F1A-4D7E-9A5B-2C8D0E4F6A1B">
          <File Source="$AgentRoot\package.json" />
          <File Source="$AgentRoot\src\server.mjs" />
          <File Source="$AgentRoot\src\escpos-encoder.mjs" />
          <File Source="$AgentRoot\src\legacy-bridge.mjs" />
          <File Source="$AgentRoot\src\telemetry-poller.mjs" />
        </Component>
      </Directory>
    </StandardDirectory>
  </Package>
</Wix>
"@ | Set-Content -Path $WxsPath -Encoding UTF8

Write-Host "Generated WiX MSI definition at $WxsPath. Run 'wix build $WxsPath -o oneqms-device-agent-$Version.msi' on Windows build server."
