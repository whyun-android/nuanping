# 重新生成配图：pwsh -File render.ps1（在本目录运行），输出到上一级 images/
$ErrorActionPreference = 'Stop'
$edge = 'C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe'
$out = Split-Path $PSScriptRoot
$sizes = @{ 'xhs' = '1080,1440'; 'default' = '1920,1080' }
Get-ChildItem $PSScriptRoot -Filter *.html | ForEach-Object {
  $size = if ($_.BaseName -like 'xhs-*') { $sizes.xhs } else { $sizes.default }
  $png = Join-Path $out ($_.BaseName + '.png')
  $url = ([Uri]$_.FullName).AbsoluteUri
  & $edge --headless=new --disable-gpu --hide-scrollbars --force-device-scale-factor=1 "--window-size=$size" "--screenshot=$png" --virtual-time-budget=3000 $url 2>$null | Out-Null
  "{0}  {1}" -f $_.BaseName, $size
}
